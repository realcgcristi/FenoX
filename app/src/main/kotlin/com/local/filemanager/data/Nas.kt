package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.core.database.sqlite.transaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.transfer.ServerCopy
import com.local.filemanager.transfer.RemoteCopies
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

private fun ByteArray.encoded() = Base64.encodeToString(this, Base64.NO_WRAP)
private fun Remote.account() = when {
  address.startsWith("sftp:", true) -> "key:" + account.encoded()
  address.startsWith("cloud:", true) -> account.encoded()
  else -> MessageDigest.getInstance("SHA-256").digest(username.toByteArray()).encoded()
}

internal data class NasPair(
  val id: String, val local: String, val identity: String, val address: String, val path: List<String>, val user: String,
  val hours: Int = 0, val automatic: Boolean = false, val charging: Boolean = true, val login: String = "",
  val last: Long = 0L, val copied: Int = 0, val pending: Int = 0, val failed: Boolean = false, val reviewed: Boolean = false,
) {
  val target get() = address.trimEnd('/') + "/" + path.joinToString("/")
  val site get() = MessageDigest.getInstance("SHA-256")
    .digest(JSONArray(path).put(address).put(user).toString().toByteArray()).encoded()
  private val bound by lazy {
    if (!address.startsWith("sftp:", true) || user.startsWith("key:")) user
    else if (login.isEmpty()) null
    else runCatching { (Offline.source(place()) as Location.Server).client.account() }.getOrNull()
  }
  fun matches(server: Location.Server) =
    address == server.client.address && path == server.path && bound == server.client.account()
  fun place() = ConnectedPlace(id, "NAS", address, path, login = login)
}

internal class NasChange(
  val relative: String, val local: LinkedItem?, val remote: LinkedItem?, val left: String?, val right: String?,
  val last: String?, val blocked: Boolean,
) {
  val fresh = !blocked && last == null && (local == null || remote == null)
  val conflict = !fresh && (blocked || local == null || remote == null || last == null || left != last && right != last)
  val backup = if (local == null || remote == null || blocked) null else {
    val index = local.name.lastIndexOf('.').takeIf { it > 0 } ?: local.name.length
    local.name.take(index) + " (FenoX " + UUID.randomUUID().toString().take(8) + ")" + local.name.drop(index)
  }
  val recommended = when {
    blocked -> null
    fresh -> local != null
    conflict -> null
    else -> right == last
  }
  fun can(upload: Boolean) = !blocked && if (upload)
    local != null && (remote == null || remote.remote?.revision != null) else remote != null
}

internal class NasPlan(
  val pair: NasPair, val server: Location.Server, val rows: List<NasChange>, val matched: Map<String, String>,
  val interrupted: List<NasReplacement> = emptyList(),
)
internal data class NasReplacement(
  val path: String, val upload: Boolean, val backup: String, val original: String, val incoming: String,
)
internal class NasResult(val copied: Int, val skipped: Int, val failed: Int, val retry: Boolean = false)

internal class Nas private constructor(private val context: Context) {
  private val db by lazy {
    SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "nas-v1.db"), null).apply {
      enableWriteAheadLogging()
      execSQL("""CREATE TABLE IF NOT EXISTS pairs (
        id TEXT PRIMARY KEY, local TEXT, serial TEXT, address TEXT, path TEXT, account TEXT, hours INTEGER,
        automatic INTEGER, charging INTEGER, login TEXT, last INTEGER, copied INTEGER, pending INTEGER,
        failed INTEGER, reviewed INTEGER, UNIQUE(local,address,path,account))""")
      execSQL("""CREATE TABLE IF NOT EXISTS scans (
        site TEXT, path TEXT, version TEXT, hash TEXT, saved INTEGER, PRIMARY KEY(site,path))""")
      execSQL("CREATE TABLE IF NOT EXISTS matches (pair TEXT, path TEXT, hash TEXT, PRIMARY KEY(pair,path))")
      execSQL("""CREATE TABLE IF NOT EXISTS replacements (
        site TEXT, local TEXT, serial TEXT, path TEXT, upload INTEGER, backup TEXT, original TEXT, incoming TEXT,
        PRIMARY KEY(site,local,path))""")
    }
  }
  private val mutex = Mutex()
  private val changes = MutableStateFlow(0)
  val revision = changes.asStateFlow()
  private val work get() = WorkManager.getInstance(context)
  private val previous = Regex(""".* \(FenoX [a-f0-9]{8}\)(\.[^.]*)?""")

  fun pairs(): List<NasPair> = db.rawQuery("SELECT * FROM pairs ORDER BY last DESC", null).use { rows ->
    buildList {
      while (rows.moveToNext()) {
        val path = JSONArray(rows.getString(4))
        add(NasPair(rows.getString(0), rows.getString(1), rows.getString(2), rows.getString(3),
          List(path.length()) { path.getString(it) }, rows.getString(5), rows.getInt(6),
          rows.getInt(7) != 0, rows.getInt(8) != 0, rows.getString(9), rows.getLong(10),
          rows.getInt(11), rows.getInt(12), rows.getInt(13) != 0, rows.getInt(14) != 0))
      }
    }
  }

  private fun current(pair: NasPair) = pairs().firstOrNull { it.id == pair.id }

  fun interrupted(server: Location.Server): List<String> {
    val site = NasPair("", "", "", server.client.address, server.path, server.client.account()).site
    val sites = pairs().filter { it.matches(server) }.mapTo(mutableSetOf(site)) { it.site }
    return sites.flatMap { key ->
      db.rawQuery("SELECT DISTINCT local FROM replacements WHERE site=?", arrayOf(key)).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
      }
    }.distinct()
  }

  private fun pending(pair: NasPair) = db.rawQuery(
    "SELECT path,upload,backup,original,incoming,serial FROM replacements WHERE site=? AND local=?",
    arrayOf(pair.site, pair.local)).use { rows ->
    buildList {
      while (rows.moveToNext()) {
        check(rows.getString(5) == pair.identity)
        add(NasReplacement(rows.getString(0), rows.getInt(1) != 0, rows.getString(2), rows.getString(3), rows.getString(4)))
      }
    }
  }

  private fun resolved(pair: NasPair, row: NasReplacement) {
    check(db.delete("replacements", "site=? AND local=? AND path=? AND backup=?",
      arrayOf(pair.site, pair.local, row.path, row.backup)) == 1)
    changes.update { it + 1 }
  }

  private suspend fun recover(pair: NasPair, target: Location, row: NasReplacement) {
    val name = row.path.substringAfterLast('/')
    val items = target.listing(context).items
    val file = items.singleOrNull { it.name == name }
    val saved = items.singleOrNull { it.name == row.backup }
    if (file != null) {
      val value = hash(target, file)
      check(value == row.original || value == row.incoming)
      if (value == row.incoming && current(pair) != null) record(pair, mapOf(row.path to value))
    } else {
      check(saved != null && previous.matches(saved.name) && hash(target, saved) == row.original)
      target.change(context, saved, target, name)
      val restored = target.listing(context).items.single { it.name == name }
      check(hash(target, restored) == row.original)
    }
    resolved(pair, row)
  }

  suspend fun recover(plan: NasPlan, row: NasReplacement, keep: Boolean) = mutex.withLock {
    val pair = plan.pair
    val local = File(pair.local)
    check(identity(local) == pair.identity && plan.server.writable && pair.matches(plan.server))
    check(row in pending(pair))
    if (keep) resolved(pair, row) else {
      val path = row.path.split('/')
      check(path.all { FileOperations.isValidName(it) })
      val target = directory(if (row.upload) plan.server else Location.Local(local), path, false)
      recover(pair, target, row)
    }
  }
  private fun identity(folder: File): String {
    val repository = FileRepository(context)
    check(folder != repository.root && folder.startsWith(repository.root) && folder.canonicalFile == folder)
    check(repository.hasStorageAccess() && folder.isDirectory && folder.canRead() && folder.canWrite())
    check(!Trash.reserved(folder.path) && !FileOperations.staging(folder.path))
    return checkNotNull(stamp(folder.path, true))
  }

  private fun schedule(pair: NasPair) {
    val name = "nas/" + pair.id
    if (pair.hours == 0) {
      work.cancelUniqueWork(name).result.get()
      return
    }
    val request = PeriodicWorkRequestBuilder<NasWorker>(pair.hours.toLong(), TimeUnit.HOURS)
      .setInitialDelay(pair.hours.toLong(), TimeUnit.HOURS)
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
        .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).setRequiresCharging(pair.charging).build())
      .setInputData(workDataOf("pair" to pair.id)).build()
    work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request).result.get()
  }

  private fun write(pair: NasPair) {
    with(pair) {
      db.execSQL("INSERT OR REPLACE INTO pairs VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any>(
        id, local, identity, address, JSONArray(path).toString(), user, hours, automatic, charging, login,
        last, copied, pending, failed, reviewed))
    }
    changes.update { it + 1 }
  }

  private fun record(pair: NasPair, hashes: Map<String, String>) {
    db.transaction(exclusive = false) {
      db.compileStatement("INSERT OR REPLACE INTO matches VALUES(?,?,?)").use { insert ->
        for ((path, hash) in hashes) {
          insert.bindString(1, pair.id)
          insert.bindString(2, path)
          insert.bindString(3, hash)
          insert.executeInsert()
        }
      }
    }
  }

  suspend fun save(plan: NasPlan, hours: Int, auto: Boolean, charging: Boolean): NasPlan = mutex.withLock {
    val pair = plan.pair
    check(pending(pair).isEmpty())
    require(hours in listOf(0, 1, 24) && pair.matches(plan.server))
    check(identity(File(pair.local)) == pair.identity && plan.server.writable)
    val login = if (hours == 0) "" else plan.server.client.offline(pair.place())
    val saved = pair.copy(user = plan.server.client.account(), hours = hours, automatic = auto && hours > 0, charging = charging, login = login,
      last = System.currentTimeMillis(), copied = 0, pending = plan.rows.size, failed = false, reviewed = false)
    synchronized(this) {
      val existing = pairs().firstOrNull { it.local == pair.local && it.matches(plan.server) }
      check(existing == null && pair.last == 0L || existing == pair)
      write(saved)
      try {
        record(saved, plan.matched)
        schedule(saved)
      } catch (e: Exception) {
        write(saved.copy(hours = 0, automatic = false, login = "", failed = true))
        throw e
      }
    }
    NasPlan(saved, plan.server, plan.rows, plan.matched)
  }

  @Synchronized
  fun stop(pair: NasPair, forget: Boolean) {
    if (forget) db.transaction(exclusive = false) {
      delete("matches", "pair=?", arrayOf(pair.id))
      delete("scans", "site=?", arrayOf(pair.site))
      delete("pairs", "id=?", arrayOf(pair.id))
    } else db.execSQL("UPDATE pairs SET hours=0, automatic=0, login='' WHERE id=?", arrayOf(pair.id))
    changes.update { it + 1 }
    work.cancelUniqueWork("nas/" + pair.id).result.get()
  }

  private suspend fun hash(location: Location, item: LinkedItem, buffer: ByteArray = ByteArray(128 * 1024)): String {
    val job = currentCoroutineContext()
    val digest = MessageDigest.getInstance("SHA-256")
    var bytes = 0L
    location.read(context, item) { stream ->
      while (true) {
        job.ensureActive()
        val n = stream.read(buffer)
        if (n < 0) break
        check(n > 0)
        digest.update(buffer, 0, n)
        bytes += n
      }
    }
    check(item.bytes < 0 || item.bytes == bytes)
    if (location is Location.Local) location.current(context, item)
    return digest.digest().encoded()
  }

  suspend fun preview(folder: File, server: Location.Server, full: Boolean = false,
    progress: (String) -> Unit,
  ): NasPlan = mutex.withLock {
    check(server.client.streams && server.writable)
    val serial = identity(folder)
    val pair = pairs().firstOrNull { it.matches(server) && it.local == folder.path }
      ?: NasPair(UUID.randomUUID().toString(), folder.path, serial, server.client.address, server.path, server.client.account())
    check(pair.identity == serial)
    val unresolved = pending(pair)
    if (unresolved.isNotEmpty()) return@withLock NasPlan(pair, server, emptyList(), emptyMap(), unresolved)
    val job = currentCoroutineContext()
    val matched = mutableMapOf<String, String>()
    val rows = mutableListOf<NasChange>()
    val buffer = ByteArray(128 * 1024)
    // only strong webdav etags can stand in for a fresh read
    val reusable = server.client.address.startsWith("https:", true)
    val site = pair.site
    val pending = mutableMapOf<String, Pair<String, String>>()
    val now = System.currentTimeMillis()
    db.delete("scans", "saved < ?", arrayOf((now - 604_800_000L).toString()))
    fun checkpoint() {
      if (pending.isEmpty()) return
      db.transaction(exclusive = false) {
        db.compileStatement("INSERT OR REPLACE INTO scans VALUES(?,?,?,?,?)").use { insert ->
          for ((name, value) in pending) {
            insert.bindString(1, site)
            insert.bindString(2, name)
            insert.bindString(3, value.first)
            insert.bindString(4, value.second)
            insert.bindLong(5, now)
            insert.executeInsert()
          }
        }
      }
      pending.clear()
    }
    var tick = 0L
    fun children(location: Location?): List<LinkedItem> {
      val items = location?.listing(context, false)?.items.orEmpty().filterNot {
        previous.matches(it.name) || location?.excluded(it.name) == true
      }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
      for (i in 1 until items.size) check(!items[i].name.equals(items[i - 1].name, true))
      return items
    }
    fun merge(first: List<LinkedItem>, second: List<LinkedItem>) = sequence<Pair<LinkedItem?, LinkedItem?>> {
      var i = 0
      var j = 0
      while (i < first.size || j < second.size) {
        val a = first.getOrNull(i)
        val b = second.getOrNull(j)
        val order = when {
          b == null -> -1
          a == null -> 1
          else -> a.name.compareTo(b.name, true)
        }
        yield((if (order <= 0) first[i++] else null) to (if (order >= 0) second[j++] else null))
      }
    }
    suspend fun visit(a: Location?, b: Location?, parent: String, depth: Int) {
      job.ensureActive()
      require(depth < 75)
      for (page in merge(children(a), children(b)).chunked(256)) {
        job.ensureActive()
        val names = page.map { parent + checkNotNull(it.first ?: it.second).name }
        val slots = names.joinToString(",") { "?" }
        val old = db.rawQuery("SELECT path,hash FROM matches WHERE pair=? AND path IN ($slots)",
          (listOf(pair.id) + names).toTypedArray()).use { history ->
          buildMap { while (history.moveToNext()) put(history.getString(0), history.getString(1)) }
        }
        val saved = if (!reusable || full) emptyMap() else db.rawQuery(
          "SELECT path,version,hash FROM scans WHERE site=? AND path IN ($slots)",
          (listOf(site) + names).toTypedArray()).use { data ->
          buildMap { while (data.moveToNext()) put(data.getString(0), data.getString(1) to data.getString(2)) }
        }
        for ((i, entry) in page.withIndex()) {
          job.ensureActive()
          val (local, remote) = entry
          val file = checkNotNull(local ?: remote)
          require(FileOperations.isValidName(file.name))
          val name = names[i]
          val time = android.os.SystemClock.elapsedRealtime()
          if (time - tick > 120L) {
            progress(name)
            tick = time
          }
          val before = old[name]
          val blocked = local != null && remote != null && (local.name != remote.name || local.folder != remote.folder)
          if (blocked) {
            rows.add(NasChange(name, local, remote, null, null, before, true))
          } else if (file.folder) {
            val start = rows.size
            visit(local?.let { a?.child(it) }, remote?.let { b?.child(it) }, "$name/", depth + 1)
            if (start == rows.size && (local == null || remote == null)) rows.add(NasChange(name, local, remote, null, null, before, false))
          } else if (!full && (local == null || remote == null)) {
            rows.add(NasChange(name, local, remote, null, null, before, false))
          } else {
            val left = local?.let { hash(checkNotNull(a), it, buffer) }
            val right = remote?.let { item ->
              val version = item.remote?.revision?.takeIf { reusable }?.let { tag -> "${item.bytes}:$tag" }
              saved[name]?.takeIf { it.first == version }?.second ?: hash(checkNotNull(b), item, buffer).also {
                if (version != null) pending[name] = version to it
              }
            }
            if (left != null && left == right) matched[name] = left
            else rows.add(NasChange(name, local, remote, left, right, before, false))
          }
          if (pending.size >= 32) checkpoint()
        }
      }
    }
    try {
      visit(Location.Local(folder), server, "", 0)
    } finally {
      checkpoint()
    }
    NasPlan(pair, server, rows, matched)
  }

  private fun directory(root: Location, path: List<String>, create: Boolean): Location {
    var parent = root
    for (name in path.dropLast(1)) {
      val item = parent.listing(context, false).items.singleOrNull { it.name == name }
      parent = if (item != null) parent.child(item) else {
        check(create)
        parent.create(context, name)
      }
    }
    return parent
  }

  private suspend fun transfer(plan: NasPlan, row: NasChange, upload: Boolean): String {
    check(row.can(upload))
    check(plan.server.writable && plan.pair.matches(plan.server))
    val local = Location.Local(File(plan.pair.local))
    if (upload) check(!SettingsStore.get(context).conceals(File(local.directory, row.relative)))
    val path = row.relative.split('/')
    val from = directory(if (upload) local else plan.server, path, false)
    val to = directory(if (upload) plan.server else local, path, true)
    val source = checkNotNull(if (upload) row.local else row.remote)
    val previous = if (upload) row.remote else row.local
    val job = currentCoroutineContext()
    val file = File(local.directory, row.relative)
    check(file.canonicalFile == file && file.startsWith(local.directory) && !TransferService.inUse(file.path))
    from.current(context, source)
    val expected = if (source.folder) null else hash(from, source)
    val preview = if (upload) row.left else row.right
    if (previous != null || preview != null) check(expected == preview)
    val existing = to.listing(context).items.filter { it.name.equals(source.name, true) }
    check(existing == listOfNotNull(previous))
    if (source.folder) {
      to.create(context, source.name)
      return "directory"
    }
    val replacement = previous?.let {
      val original = checkNotNull(if (upload) row.right else row.left)
      check(hash(to, it) == original)
      NasReplacement(row.relative, upload, checkNotNull(row.backup), original, checkNotNull(expected))
    }
    if (replacement != null) {
      job.ensureActive()
      val pair = plan.pair
      db.execSQL("INSERT INTO replacements VALUES(?,?,?,?,?,?,?,?)", arrayOf<Any>(
        pair.site, pair.local, pair.identity, replacement.path, upload, replacement.backup, replacement.original, replacement.incoming))
      changes.update { it + 1 }
    }
    try {
      if (replacement != null) to.change(context, checkNotNull(previous), to, replacement.backup)
      val operation = ServerCopy(from, to, listOf(source), plan.pair.target)
      val result = operation.execute(context, { !job.isActive }) { }
      operation.failure?.let { throw it }
      check(result.pastedCount == 1 && result.verified)
      val copied = to.listing(context).items.single { it.name == source.name }
      check(hash(to, copied) == expected)
      if (replacement != null) {
        if (current(plan.pair) != null) record(plan.pair, mapOf(row.relative to replacement.incoming))
        resolved(plan.pair, replacement)
      }
      return checkNotNull(expected)
    } catch (e: Exception) {
      if (replacement != null) withContext(NonCancellable) {
        runCatching { recover(plan.pair, to, replacement) }
      }
      throw e
    }
  }

  suspend fun apply(plan: NasPlan, choices: Map<String, Boolean>, scheduled: Boolean,
    progress: (String) -> Unit,
  ): NasResult = mutex.withLock {
    val pair = plan.pair
    val job = currentCoroutineContext()
    val known = current(pair)
    check(plan.interrupted.isEmpty() && pending(pair).isEmpty())
    check(known == pair || known == null && pair.last == 0L && !scheduled)
    val hashes = mutableMapOf<String, String>()
    var failed = 0
    var retry = false
    var complete = false
    try {
      for (row in plan.rows) {
        val upload = choices[row.relative] ?: continue
        job.ensureActive()
        if (scheduled) check(row.fresh && pair.automatic && pair.reviewed && pair.hours > 0)
        check(identity(File(pair.local)) == pair.identity && (known == null || current(pair) == known))
        progress(row.relative)
        try {
          hashes[row.relative] = transfer(plan, row, upload)
        } catch (e: Exception) {
          job.ensureActive()
          if (RemoteCopies.transient(e)) retry = true
          failed++
        }
      }
      job.ensureActive()
      complete = true
    } finally {
      if (known != null) synchronized(this) {
        if (current(pair) == known) {
          if (complete) {
            record(pair, plan.matched + hashes)
            write(pair.copy(last = System.currentTimeMillis(), copied = hashes.size, pending = plan.rows.size - hashes.size,
              failed = failed != 0, reviewed = scheduled || pair.reviewed))
          } else if (hashes.isNotEmpty()) record(pair, hashes)
        }
      }
      if (hashes.isNotEmpty()) TransferService.changed()
    }
    NasResult(hashes.size, plan.rows.size - hashes.size - failed, failed, retry)
  }

  suspend fun background(id: String): Boolean {
    val pair = pairs().firstOrNull { it.id == id && it.hours > 0 } ?: return false
    try {
      check(!Offline.denied(context) || !Offline.local(pair.address))
      val server = (Offline.source(pair.place()) as Location.Server).copy(writable = true)
      val plan = preview(File(pair.local), server) {}
      check(plan.pair == pair && plan.interrupted.isEmpty())
      val choices = if (pair.automatic && pair.reviewed) plan.rows.filter { it.fresh }
        .associate { it.relative to (it.local != null) } else emptyMap()
      return apply(plan, choices, true) {}.retry
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      synchronized(this) { if (current(pair) == pair) write(pair.copy(failed = true)) }
      throw e
    }
  }

  companion object {
    @Volatile private var instance: Nas? = null
    fun get(context: Context): Nas = instance ?: synchronized(this) {
      instance ?: Nas(context.applicationContext).also { instance = it }
    }
  }
}

class NasWorker(context: Context, args: WorkerParameters) : CoroutineWorker(context, args) {
  override suspend fun doWork() = withContext(Dispatchers.IO) {
    val id = inputData.getString("pair") ?: return@withContext Result.success()
    try {
      if (Nas.get(applicationContext).background(id) && runAttemptCount < 2) Result.retry() else Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (error: Exception) {
      if (runAttemptCount < 2 && RemoteCopies.transient(error)) Result.retry() else Result.success()
    }
  }
}
