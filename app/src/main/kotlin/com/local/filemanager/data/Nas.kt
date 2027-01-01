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
private fun Remote.account() = MessageDigest.getInstance("SHA-256").digest(username.toByteArray()).encoded()

internal data class NasPair(
  val id: String, val local: String, val identity: String, val address: String, val path: List<String>, val user: String,
  val hours: Int = 0, val automatic: Boolean = false, val charging: Boolean = true, val login: String = "",
  val last: Long = 0L, val copied: Int = 0, val pending: Int = 0, val failed: Boolean = false, val reviewed: Boolean = false,
) {
  val target get() = address.trimEnd('/') + "/" + path.joinToString("/")
  fun matches(server: Location.Server) =
    address == server.client.address && path == server.path && user == server.client.account()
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
)
internal class NasResult(val copied: Int, val skipped: Int, val failed: Int)

internal class Nas private constructor(private val context: Context) {
  private val db by lazy {
    SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "nas-v1.db"), null).apply {
      enableWriteAheadLogging()
      execSQL("""CREATE TABLE IF NOT EXISTS pairs (
        id TEXT PRIMARY KEY, local TEXT, serial TEXT, address TEXT, path TEXT, account TEXT, hours INTEGER,
        automatic INTEGER, charging INTEGER, login TEXT, last INTEGER, copied INTEGER, pending INTEGER,
        failed INTEGER, reviewed INTEGER, UNIQUE(local,address,path,account))""")
      execSQL("CREATE TABLE IF NOT EXISTS matches (pair TEXT, path TEXT, hash TEXT, PRIMARY KEY(pair,path))")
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
    require(hours in listOf(0, 1, 24) && pair.matches(plan.server))
    check(identity(File(pair.local)) == pair.identity && plan.server.writable)
    val login = if (hours == 0) "" else plan.server.client.offline(pair.place())
    val saved = pair.copy(hours = hours, automatic = auto && hours > 0, charging = charging, login = login,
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
      delete("pairs", "id=?", arrayOf(pair.id))
    } else db.execSQL("UPDATE pairs SET hours=0, automatic=0, login='' WHERE id=?", arrayOf(pair.id))
    changes.update { it + 1 }
    work.cancelUniqueWork("nas/" + pair.id).result.get()
  }

  private suspend fun hash(location: Location, item: LinkedItem): String {
    val job = currentCoroutineContext()
    val digest = MessageDigest.getInstance("SHA-256")
    var bytes = 0L
    location.read(context, item) { stream ->
      val buffer = ByteArray(128 * 1024)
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
    return digest.digest().encoded()
  }

  suspend fun preview(folder: File, server: Location.Server, progress: (String) -> Unit): NasPlan = mutex.withLock {
    check(server.client.streams && server.writable)
    val serial = identity(folder)
    val pair = pairs().firstOrNull { it.matches(server) && it.local == folder.path }
      ?: NasPair(UUID.randomUUID().toString(), folder.path, serial, server.client.address, server.path, server.client.account())
    check(pair.identity == serial)
    val old = db.rawQuery("SELECT path,hash FROM matches WHERE pair=?", arrayOf(pair.id)).use { rows ->
      buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
    }
    val job = currentCoroutineContext()
    val matched = mutableMapOf<String, String>()
    val rows = mutableListOf<NasChange>()
    var total = 0
    fun children(location: Location?): Map<String, LinkedItem> {
      val items = location?.listing(context, false)?.items.orEmpty().filterNot { previous.matches(it.name) }
      val map = items.associateBy { it.name.lowercase() }
      check(map.size == items.size)
      return map
    }
    suspend fun visit(a: Location?, b: Location?, parent: String, depth: Int) {
      job.ensureActive()
      require(depth < 75)
      val first = children(a)
      val second = children(b)
      for (key in first.keys + second.keys) {
        job.ensureActive()
        val local = first[key]
        val remote = second[key]
        val file = checkNotNull(local ?: remote)
        require(++total <= 25000 && FileOperations.isValidName(file.name))
        val name = parent + file.name
        progress(name)
        val before = old[name]
        val blocked = local != null && remote != null && (local.name != remote.name || local.folder != remote.folder)
        if (blocked) {
          rows.add(NasChange(name, local, remote, null, null, before, true))
        } else if (file.folder) {
          val start = rows.size
          visit(local?.let { a?.child(it) }, remote?.let { b?.child(it) }, "$name/", depth + 1)
          if (start == rows.size && (local == null || remote == null)) rows.add(NasChange(name, local, remote, null, null, before, false))
        } else {
          val left = local?.let { hash(checkNotNull(a), it) }
          val right = remote?.let { hash(checkNotNull(b), it) }
          if (left != null && left == right) matched[name] = left
          else rows.add(NasChange(name, local, remote, left, right, before, false))
        }
      }
    }
    visit(Location.Local(folder), server, "", 0)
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
    val path = row.relative.split('/')
    val from = directory(if (upload) local else plan.server, path, false)
    val to = directory(if (upload) plan.server else local, path, true)
    val source = checkNotNull(if (upload) row.local else row.remote)
    val previous = if (upload) row.remote else row.local
    val job = currentCoroutineContext()
    val file = File(local.directory, row.relative)
    check(file.canonicalFile == file && file.startsWith(local.directory) && !TransferService.inUse(file.path))
    from.current(context, source)
    val expected = if (upload) row.left else row.right
    if (!source.folder) check(hash(from, source) == expected)
    val existing = to.listing(context).items.filter { it.name.equals(source.name, true) }
    check(existing == listOfNotNull(previous))
    if (source.folder) {
      to.create(context, source.name)
      return "directory"
    }
    if (previous != null) {
      check(hash(to, previous) == if (upload) row.right else row.left)
      job.ensureActive()
      to.change(context, previous, to, checkNotNull(row.backup))
    }
    try {
      val operation = ServerCopy(from, to, listOf(source), plan.pair.target)
      val result = operation.execute(context, { !job.isActive }) { }
      check(result.pastedCount == 1 && result.verified)
      val copied = to.listing(context).items.single { it.name == source.name }
      check(hash(to, copied) == expected)
      return checkNotNull(expected)
    } catch (e: Exception) {
      if (previous != null) withContext(NonCancellable) {
        runCatching {
          val saved = to.listing(context).items.single { it.name == row.backup }
          to.change(context, saved, to, source.name)
        }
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
    check(known == pair || known == null && pair.last == 0L && !scheduled)
    val hashes = plan.matched.toMutableMap()
    var copied = 0
    var failed = 0
    for (row in plan.rows) {
      val upload = choices[row.relative] ?: continue
      job.ensureActive()
      if (scheduled) check(row.fresh && pair.automatic && pair.reviewed && pair.hours > 0)
      check(identity(File(pair.local)) == pair.identity && (known == null || current(pair) == known))
      progress(row.relative)
      try {
        hashes[row.relative] = transfer(plan, row, upload)
        copied++
      } catch (e: Exception) {
        job.ensureActive()
        failed++
      }
    }
    job.ensureActive()
    if (known != null) synchronized(this) {
      if (current(pair) == known) {
        record(pair, hashes)
        write(pair.copy(last = System.currentTimeMillis(), copied = copied, pending = plan.rows.size - copied,
          failed = failed != 0, reviewed = scheduled || pair.reviewed))
      }
    }
    if (copied > 0) TransferService.changed()
    NasResult(copied, plan.rows.size - copied - failed, failed)
  }

  suspend fun background(id: String) {
    val pair = pairs().firstOrNull { it.id == id && it.hours > 0 } ?: return
    try {
      val server = (Offline.source(pair.place()) as Location.Server).copy(writable = true)
      val plan = preview(File(pair.local), server) {}
      if (plan.pair != pair) return
      val choices = if (pair.automatic && pair.reviewed) plan.rows.filter { it.fresh }
        .associate { it.relative to (it.local != null) } else emptyMap()
      apply(plan, choices, true) {}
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
      Nas.get(applicationContext).background(id)
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      if (runAttemptCount < 2) Result.retry() else Result.success()
    }
  }
}
