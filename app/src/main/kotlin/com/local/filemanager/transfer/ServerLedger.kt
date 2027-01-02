package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.core.database.sqlite.transaction
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.local.filemanager.data.*
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray

internal fun ByteArray.serial() = Base64.encodeToString(this, Base64.NO_WRAP)

private fun LinkedItem.proof() = signature ?: JSONArray().put(folder).put(bytes).put(modified)
  .put(remote?.revision.orEmpty()).toString()

internal fun Location.archiveDrive() = when (this) {
  is Location.Local -> false
  is Location.Server -> client.address.substringBefore(':').lowercase() in setOf("https", "smb")
  is Location.Device -> folder.authority == "com.android.externalstorage.documents" &&
    tree.substringBefore(':').matches(Regex("[a-fA-F0-9-]{8,}"))
}

internal data class CopyRecord(
  val id: String, val local: File, val identity: String, val place: ConnectedPlace, val account: String,
  val upload: Boolean, val backup: Boolean, val time: Long, val verified: Boolean, val completed: Int,
  val files: Int, val bytes: Long, val first: String, val remaining: Int, val weekly: Boolean, val health: Health?,
  val progress: Int? = null, val attempted: Long = 0, val incomplete: Health? = null,
) {
  val destination get() = if (place.server) place.address.trimEnd('/') + "/" + place.path.joinToString("/")
    else DocumentsContract.getDocumentId(place.device().folder)
  val source get() = if (upload) local.path else destination
  val target get() = if (upload) destination else local.path
  val root get() = File(local, first)
  val hidden get() = "/." in source || "/." in target || first.startsWith('.') ||
    !place.server && ":." in destination

  fun matches(server: Location.Server) = place.address == server.client.address && account == server.client.account.serial()

  fun volume(server: Location.Server?): Location = if (!place.server) place.device() else {
    check(server != null && matches(server))
    server.copy(path = place.path)
  }

  fun retry(context: Context, server: Location.Server?): ServerCopy {
    check(!verified && stamp(local.path, true) == identity)
    val volume = volume(server)
    if (backup) independent(context, root, volume)
    val phone = Location.Local(local)
    val from = if (upload) phone else volume
    val to = if (upload) volume else phone
    val ledger = ServerLedger.get(context)
    if (to is Location.Server && to.client.cloud) ledger.bind(id, "", to, false)
    val destination = to.listing(context)
    check(destination.writable)
    val visible = from.listing(context).items.associateBy { it.name }
    val items = ledger.roots(id).map { (name, value) ->
      visible.getValue(name).also { check(it.proof() == value) }
    }
    val conflicts = if (to is Location.Server && to.client.cloud) {
      val names = items.mapTo(hashSetOf()) { it.name.lowercase() }
      destination.items.filter { it.name.lowercase() in names }
    } else emptyList()
    return ServerCopy(from, to, items, target, backup, id, conflicts)
  }
}

internal data class StoredCopy(val path: String, val signature: String, val bytes: Long, val hash: String, val trashed: Boolean)

internal class ServerLedger private constructor(private val context: Context) {
  private val analyzer = StorageAnalyzer(context)
  private val db = SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "server-copies.db"), null).apply {
    enableWriteAheadLogging()
    execSQL("""CREATE TABLE IF NOT EXISTS jobs (
      id TEXT PRIMARY KEY, local TEXT, serial TEXT, address TEXT, trail TEXT, account TEXT, upload INTEGER,
      backup INTEGER, time INTEGER, verified INTEGER DEFAULT 0, scanned INTEGER DEFAULT 0)""")
    execSQL("""CREATE TABLE IF NOT EXISTS nodes (
      job TEXT, path TEXT, signature TEXT, size INTEGER, folder INTEGER, category TEXT, hash TEXT,
      trashed INTEGER DEFAULT 0, PRIMARY KEY(job,path))""")
    execSQL("CREATE TABLE IF NOT EXISTS queued (job TEXT, path TEXT, version TEXT, digest TEXT, PRIMARY KEY(job,path))")
    execSQL("CREATE TABLE IF NOT EXISTS destinations (job TEXT, path TEXT, folder TEXT, PRIMARY KEY(job,path))")
    execSQL("CREATE INDEX IF NOT EXISTS originals ON nodes(signature)")
    execSQL("CREATE INDEX IF NOT EXISTS cleanup ON nodes(job) WHERE trashed=2")
    execSQL("CREATE TABLE IF NOT EXISTS stages (job TEXT PRIMARY KEY, parent TEXT, uri TEXT, marker TEXT)")
    execSQL("""CREATE TABLE IF NOT EXISTS health (job TEXT PRIMARY KEY, login TEXT, checked INTEGER,
      damaged INTEGER, missing INTEGER, unreadable INTEGER, paths TEXT)""")
    execSQL("""CREATE TABLE IF NOT EXISTS attempts (job TEXT PRIMARY KEY, done INTEGER, time INTEGER,
      damaged INTEGER, missing INTEGER, unreadable INTEGER, paths TEXT)""")
    execSQL("CREATE TABLE IF NOT EXISTS proofs (job TEXT, path TEXT, revision TEXT, time INTEGER, PRIMARY KEY(job,path))")
  }

  private fun insert(id: String, items: Sequence<Pair<String, LinkedItem>>) {
    db.compileStatement("INSERT INTO nodes(job,path,signature,size,folder,category) VALUES(?,?,?,?,?,?)").use { add ->
      for ((name, item) in items) {
        add.bindString(1, id)
        add.bindString(2, name)
        add.bindString(3, item.proof())
        add.bindLong(4, item.bytes)
        add.bindLong(5, if (item.folder) 1L else 0L)
        add.bindString(6, analyzer.categoryFor(item.name).name)
        add.executeInsert()
      }
    }
  }

  fun register(id: String, copy: ServerCopy, manifest: Sequence<Pair<String, LinkedItem>>? = null,
    files: Map<String, Pair<String, String>> = emptyMap()) {
    val local = checkNotNull(copy.origin.local() ?: copy.localTarget)
    val upload = copy.localTarget == null
    val volume = if (upload) copy.target else copy.origin
    check(if (copy.cloudUpload) manifest != null else volume.archiveDrive() && (volume is Location.Server || copy.backup))
    val place = ConnectedPlace.from("FenoX", volume)
    val account = (volume as? Location.Server)?.client?.account?.serial().orEmpty()
    val serial = checkNotNull(stamp(local.path, true))
    check(copy.items.all { FileOperations.isValidName(it.name) })
    db.transaction(exclusive = false) {
      db.execSQL("""INSERT INTO jobs(id,local,serial,address,trail,account,upload,backup,time)
        VALUES(?,?,?,?,?,?,?,?,?)""", arrayOf<Any>(id, local.path, serial, place.address, JSONArray(place.path).toString(),
        account, if (upload) 1 else 0, if (copy.backup) 1 else 0, System.currentTimeMillis()))
      this@ServerLedger.insert(id, manifest ?: copy.items.asSequence().map { it.name to it })
      if (manifest != null) {
        this@ServerLedger.bind(id, "", volume as Location.Server, true)
        this@ServerLedger.queue(id, files)
      }
    }
  }

  private fun queue(id: String, files: Map<String, Pair<String, String>>) {
    db.compileStatement("INSERT INTO queued VALUES(?,?,?,?)").use { add ->
      add.bindString(1, id)
      for ((path, proof) in files) {
        add.bindString(2, path)
        add.bindString(3, proof.first)
        add.bindString(4, proof.second)
        add.executeInsert()
      }
    }
    db.execSQL("UPDATE jobs SET scanned=1 WHERE id=?", arrayOf(id))
  }

  fun imported(id: String, folder: File, place: ConnectedPlace, originals: List<CardMatch>) {
    check(originals.isNotEmpty() && !SettingsStore.get(context).conceals(folder))
    val parent = checkNotNull(folder.parentFile)
    val serial = checkNotNull(stamp(parent.path, true))
    val files = linkedMapOf<String, Pair<String, String>>()
    val manifest = linkedMapOf<String, LinkedItem>()
    fun entry(file: File, directory: Boolean) {
      check(file.canonicalFile == file && file.isDirectory == directory)
      val path = file.relativeTo(parent).path
      manifest[path] = LinkedItem(file.name, directory, if (directory) 0L else file.length(),
        signature = checkNotNull(stamp(file.path)))
    }
    entry(folder, true)
    for ((file, token, hash) in originals) {
      check(file.startsWith(folder) && file.isFile && stamp(file.path) == token && hash.isNotEmpty())
      val group = checkNotNull(file.parentFile)
      if (group != folder) {
        check(group.parentFile == folder)
        if (group.relativeTo(parent).path !in manifest) entry(group, true)
      }
      entry(file, false)
      files[file.relativeTo(parent).path] = checkNotNull(version(file)) to hash
    }
    check(files.size == originals.size)
    db.transaction(exclusive = false) {
      execSQL("""INSERT INTO jobs(id,local,serial,address,trail,account,upload,backup,time)
        VALUES(?,?,?,?,?,?,1,1,?)""", arrayOf<Any>(id, parent.path, serial, place.address, JSONArray(place.path).toString(),
        place.owner, System.currentTimeMillis()))
      this@ServerLedger.insert(id, manifest.asSequence().map { it.key to it.value })
      this@ServerLedger.queue(id, files)
    }
  }

  fun bind(id: String, relative: String, server: Location.Server, create: Boolean) {
    val (client, path) = server
    if (create) db.execSQL("INSERT OR IGNORE INTO destinations VALUES(?,?,?)",
      arrayOf(id, relative, client.reference(path)))
    val reference = db.rawQuery("SELECT folder FROM destinations WHERE job=? AND path=?",
      arrayOf(id, relative)).use { rows ->
      if (!rows.moveToFirst()) throw RemoteError(409)
      rows.getString(0)
    }
    client.bind(path, reference)
  }

  fun bound(id: String, path: String) = db.rawQuery(
    "SELECT 1 FROM destinations WHERE job=? AND path=?", arrayOf(id, path)).use { it.moveToFirst() }

  fun queued(id: String): Map<String, Pair<String, String>> =
    db.rawQuery("SELECT path,version,digest FROM queued WHERE job=?", arrayOf(id)).use { rows ->
      buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1) to rows.getString(2)) }
    }

  fun pending(hidden: Boolean): List<CopyRecord> {
    val waiting = db.rawQuery("SELECT 1 FROM jobs WHERE verified=0 LIMIT 1", null).use { it.moveToFirst() }
    if (!waiting) return emptyList()
    return visible(SettingsStore.get(context), hidden).filter { !it.verified }
  }

  fun visible(settings: SettingsStore, hidden: Boolean): List<CopyRecord> {
    if (!settings.recording) return emptyList()
    val blocked = hashSetOf<String>()
    if (!hidden) db.rawQuery("SELECT DISTINCT job FROM nodes WHERE instr('/'||path,'/.')>0", null).use { rows ->
      while (rows.moveToNext()) blocked.add(rows.getString(0))
    }
    return records().filter { row ->
      row.id !in blocked && (hidden || !row.hidden) && !settings.omitted(row.local.path) &&
        (settings.omissions.value.isEmpty() || roots(row.id).keys.none { settings.conceals(File(row.local, it)) })
    }
  }

  fun records(): List<CopyRecord> {
    reconcile()
    val active = TransferService.queue.value.mapNotNull { it.server?.ticket }.toSet()
    return db.rawQuery("""SELECT j.id, j.local, j.serial, j.address, j.trail, j.account, j.upload, j.backup, j.time,
      j.verified, count(n.hash), sum(CASE WHEN n.folder=0 THEN 1 ELSE 0 END),
      sum(CASE WHEN n.folder=0 AND n.hash IS NOT NULL AND n.trashed=0 THEN max(0,n.size) ELSE 0 END),
      min(CASE WHEN instr(n.path,'/')=0 THEN n.path END), sum(n.folder=0 AND n.trashed=0),
      h.login IS NOT NULL,h.checked,h.damaged,h.missing,h.unreadable,h.paths,
      a.done,a.time,a.damaged,a.missing,a.unreadable,a.paths
      FROM jobs j JOIN nodes n ON j.id=n.job LEFT JOIN health h ON h.job=j.id LEFT JOIN attempts a ON a.job=j.id
      GROUP BY j.id ORDER BY j.time DESC""", null).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val id = rows.getString(0)
          if (id in active) continue
          val path = JSONArray(rows.getString(4))
          val place = ConnectedPlace(id, "FenoX", rows.getString(3), List(path.length()) { path.getString(it) })
          fun health(index: Int) = if (rows.isNull(index)) null else {
            val paths = JSONArray(rows.getString(index + 4))
            Health(rows.getLong(index), rows.getInt(index + 1), rows.getInt(index + 2), rows.getInt(index + 3),
              List(paths.length()) { paths.getString(it) })
          }
          add(CopyRecord(id, File(rows.getString(1)), rows.getString(2), place, rows.getString(5),
            rows.getInt(6) != 0, rows.getInt(7) != 0, rows.getLong(8), rows.getInt(9) != 0, rows.getInt(10),
            rows.getInt(11), rows.getLong(12), rows.getString(13), rows.getInt(14), rows.getInt(15) == 1, health(16),
            if (rows.isNull(21)) null else rows.getInt(21), rows.getLong(22), health(22)))
        }
      }
    }
  }

  fun roots(id: String): Map<String, String> = db.rawQuery(
    "SELECT path,signature FROM nodes WHERE job=? AND instr(path,'/')=0 ORDER BY rowid", arrayOf(id)).use { rows ->
    buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
  }

  fun scanned(id: String): Boolean = db.rawQuery("SELECT scanned FROM jobs WHERE id=?", arrayOf(id)).use {
    check(it.moveToFirst())
    it.getInt(0) == 1
  }

  fun manifest(id: String, parent: File, items: Sequence<Pair<String, LinkedItem>>): Map<String, String?> {
    val previous = db.rawQuery("SELECT scanned,serial FROM jobs WHERE id=?", arrayOf(id)).use {
      check(it.moveToFirst() && stamp(parent.path, true) == it.getString(1))
      it.getInt(0) == 1
    }
    if (!previous) {
      db.transaction(exclusive = false) {
        delete("nodes", "job=?", arrayOf(id))
        this@ServerLedger.insert(id, items)
        execSQL("UPDATE jobs SET scanned=1 WHERE id=?", arrayOf(id))
      }
      return emptyMap()
    }
    val expected = items.associate { (path, item) -> path to item.proof() }
    val result = db.rawQuery("SELECT path,signature,hash FROM nodes WHERE job=?", arrayOf(id)).use { rows ->
      buildMap<String, String?> {
        while (rows.moveToNext()) {
          val path = rows.getString(0)
          check(expected[path] == rows.getString(1))
          put(path, rows.getString(2))
        }
      }
    }
    check(result.size == expected.size)
    return result
  }

  fun unverified(id: String, path: String) {
    db.execSQL("UPDATE nodes SET hash=NULL WHERE job=? AND path=?", arrayOf(id, path))
  }

  fun verified(id: String, path: String, hash: String) {
    db.execSQL("UPDATE nodes SET hash=? WHERE job=? AND path=?", arrayOf(hash, id, path))
  }

  fun stage(id: String, parent: Uri, uri: Uri, marker: String) {
    db.execSQL("INSERT OR REPLACE INTO stages VALUES(?,?,?,?)", arrayOf(id, parent.toString(), uri.toString(), marker))
  }

  fun partial(id: String): Triple<Uri, Uri, String>? =
    db.rawQuery("SELECT parent,uri,marker FROM stages WHERE job=?", arrayOf(id)).use { rows ->
      if (rows.moveToFirst()) Triple(Uri.parse(rows.getString(0)), Uri.parse(rows.getString(1)), rows.getString(2)) else null
    }

  fun finish(id: String, result: PasteResult, backup: Boolean, interrupted: Boolean) {
    if (result.verified && backup) {
      db.delete("stages", "job=?", arrayOf(id))
      db.execSQL("""UPDATE jobs SET verified=1,time=? WHERE id=? AND scanned=1 AND
        NOT EXISTS(SELECT 1 FROM nodes WHERE job=? AND folder=0 AND hash IS NULL)""",
        arrayOf<Any>(System.currentTimeMillis(), id, id))
    } else if (result.verified || !interrupted && (result.stopped || result.failed.isEmpty())) forget(id)
  }

  @Synchronized
  fun forget(id: String) {
    val scheduled = login(id) != null
    db.transaction(exclusive = false) {
      delete("health", "job=?", arrayOf(id))
      delete("attempts", "job=?", arrayOf(id))
      delete("proofs", "job=?", arrayOf(id))
      delete("stages", "job=?", arrayOf(id))
      delete("queued", "job=?", arrayOf(id))
      delete("destinations", "job=?", arrayOf(id))
      delete("nodes", "job=?", arrayOf(id))
      delete("jobs", "id=?", arrayOf(id))
    }
    if (scheduled) WorkManager.getInstance(context).cancelUniqueWork("health/$id")
  }

  fun login(id: String): String? = db.rawQuery("SELECT login FROM health WHERE job=?", arrayOf(id)).use {
    if (it.moveToFirst()) it.getString(0) else null
  }

  private fun prepare(id: String) {
    db.execSQL("""INSERT OR IGNORE INTO health(job) SELECT id FROM jobs
      WHERE id=? AND verified=1 AND backup=1""", arrayOf(id))
  }

  @Synchronized
  fun schedule(record: CopyRecord, server: Location.Server?, enable: Boolean) {
    val id = record.id
    val work = WorkManager.getInstance(context)
    if (!enable) {
      db.execSQL("UPDATE health SET login=NULL WHERE job=?", arrayOf(id))
      work.cancelUniqueWork("health/$id")
    } else {
      val target = record.volume(server)
      val constraints = Constraints.Builder().setRequiresCharging(true)
      val login = if (target is Location.Server) {
        constraints.setRequiredNetworkType(NetworkType.UNMETERED)
        target.client.offline(record.place)
      } else ""
      val request = PeriodicWorkRequestBuilder<HealthWorker>(7, TimeUnit.DAYS)
        .setInitialDelay(7, TimeUnit.DAYS).setConstraints(constraints.build())
        .setInputData(workDataOf("id" to id)).build()
      db.transaction(exclusive = false) {
        prepare(id)
        execSQL("UPDATE health SET login=? WHERE job=?", arrayOf(login, id))
        check(this@ServerLedger.login(id) != null)
        work.enqueueUniquePeriodicWork("health/$id", ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request).result.get()
      }
    }
    TransferService.changed()
  }

  fun proofs(id: String) = db.rawQuery("SELECT path,revision FROM proofs WHERE job=? AND time>=?",
    arrayOf(id, (System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)).toString())).use { rows ->
    buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
  }

  fun checkpoint(id: String, count: Int, health: Health, verified: Map<String, String> = emptyMap()) {
    db.transaction(exclusive = false) {
      check(rawQuery("SELECT 1 FROM jobs WHERE id=? AND verified=1 AND backup=1", arrayOf(id)).use { it.moveToFirst() })
      execSQL("INSERT OR REPLACE INTO attempts VALUES(?,?,?,?,?,?,?)", arrayOf<Any>(
        id, count, health.time, health.damaged, health.missing, health.unreadable, JSONArray(health.paths).toString()))
      if (verified.isNotEmpty()) compileStatement("INSERT OR REPLACE INTO proofs VALUES (?,?,?,?)").use { add ->
        add.bindString(1, id)
        add.bindLong(4, health.time)
        for ((path, revision) in verified) {
          add.bindString(2, path)
          add.bindString(3, revision)
          add.executeInsert()
        }
      }
    }
  }

  fun report(id: String, health: Health) {
    db.transaction(exclusive = false) {
      delete("attempts", "job=?", arrayOf(id))
      delete("proofs", "job=?", arrayOf(id))
      prepare(id)
      execSQL("UPDATE health SET checked=?,damaged=?,missing=?,unreadable=?,paths=? WHERE job=?",
        arrayOf<Any>(health.time, health.damaged, health.missing, health.unreadable, JSONArray(health.paths).toString(), id))
    }
    TransferService.changed()
  }

  fun files(id: String): List<StoredCopy> = db.rawQuery("""SELECT path,signature,size,hash,trashed FROM nodes
    WHERE job=? AND folder=0 AND hash IS NOT NULL ORDER BY path COLLATE NOCASE""", arrayOf(id)).use { rows ->
    buildList {
      while (rows.moveToNext()) add(StoredCopy(rows.getString(0), rows.getString(1), rows.getLong(2),
        rows.getString(3), rows.getInt(4) != 0))
    }
  }

  fun folders(id: String): List<String> = db.rawQuery("SELECT path FROM nodes WHERE job=? AND folder=1 ORDER BY path",
    arrayOf(id)).use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }

  fun cleanup(id: String, entries: List<StoredCopy>) {
    db.transaction(exclusive = false) {
      check(rawQuery("SELECT 1 FROM jobs WHERE id=? AND verified=1 AND backup=1", arrayOf(id)).use { it.moveToFirst() })
      compileStatement("""UPDATE nodes SET trashed=2 WHERE signature=? AND hash=? AND trashed=0
        AND job IN (SELECT id FROM jobs WHERE verified=1)""").use { update ->
        for (entry in entries) {
          update.bindString(1, entry.signature)
          update.bindString(2, entry.hash)
          check(update.executeUpdateDelete() > 0)
        }
      }
    }
  }

  // 2 records intent before the first move. a rollback can change ctime on the original inode.
  fun reconcile() {
    if (!db.rawQuery("SELECT 1 FROM nodes WHERE trashed=2 LIMIT 1", null).use { it.moveToFirst() }) return
    synchronized(Trash) {
      val pending = db.rawQuery("""SELECT DISTINCT j.local,n.path,n.signature FROM nodes n JOIN jobs j
        ON j.id=n.job WHERE n.trashed=2""", null).use { rows ->
        buildMap {
          while (rows.moveToNext()) put(rows.getString(2), File(rows.getString(0), rows.getString(1)))
        }
      }
      db.transaction(exclusive = false) {
        for ((original, source) in pending) {
          val current = stamp(source.path)
          if (current == null && source.parentFile?.canRead() != true) continue
          val restored = current?.substringBeforeLast(':') == original.substringBeforeLast(':')
          execSQL("UPDATE nodes SET trashed=?,signature=? WHERE signature=? AND trashed=2",
            arrayOf<Any>(if (restored) 0 else 1, if (restored) checkNotNull(current) else original, original))
        }
      }
    }
  }

  fun progress(id: String): List<Pair<String, Boolean>> = db.rawQuery(
    "SELECT path,hash IS NOT NULL FROM nodes WHERE job=? AND folder=0 ORDER BY hash IS NOT NULL,path COLLATE NOCASE",
    arrayOf(id)).use { rows ->
    buildList { while (rows.moveToNext()) add(rows.getString(0) to (rows.getInt(1) != 0)) }
  }

  fun totals(): Map<String, Pair<Long, Long>> {
    reconcile()
    return db.rawQuery("""SELECT category,sum(size),max(time) FROM (
    SELECT n.category, n.size, max(j.time) time FROM jobs j JOIN nodes n ON n.job=j.id
    WHERE j.backup=1 AND j.verified=1 AND n.folder=0 AND n.trashed=0
    AND NOT EXISTS (SELECT 1 FROM health h WHERE h.job=j.id AND h.damaged+h.missing+h.unreadable>0)
    AND NOT EXISTS (SELECT 1 FROM attempts a WHERE a.job=j.id)
    GROUP BY j.local || '/' || n.path) GROUP BY category""", null).use { rows ->
      buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getLong(1) to rows.getLong(2)) }
    }
  }

  companion object {
    @Volatile private var instance: ServerLedger? = null
    fun get(context: Context): ServerLedger = instance ?: synchronized(this) {
      instance ?: ServerLedger(context.applicationContext).also { instance = it }
    }
  }
}
