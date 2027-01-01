package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.provider.DocumentsContract
import android.util.Base64
import androidx.core.database.sqlite.transaction
import com.local.filemanager.data.*
import java.io.File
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
  val files: Int, val bytes: Long, val first: String,
) {
  val destination get() = if (place.server) place.address.trimEnd('/') + "/" + place.path.joinToString("/")
    else DocumentsContract.getDocumentId(place.device().folder)
  val source get() = if (upload) local.path else destination
  val target get() = if (upload) destination else local.path
  val root get() = File(local, first)
  val hidden get() = "/." in source || "/." in target || first.startsWith('.')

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
    check(to.listing(context).writable)
    val visible = from.listing(context).items.associateBy { it.name }
    val ledger = ServerLedger.get(context)
    val items = ledger.roots(id).map { (name, value) ->
      visible.getValue(name).also { check(it.proof() == value) }
    }
    return ServerCopy(from, to, items, target, backup, id)
  }
}

internal data class StoredCopy(val path: String, val signature: String, val bytes: Long, val hash: String, val trashed: Boolean)

internal class ServerLedger private constructor(context: Context) {
  private val analyzer = StorageAnalyzer(context)
  private val db = SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "server-copies.db"), null).apply {
    enableWriteAheadLogging()
    execSQL("""CREATE TABLE IF NOT EXISTS jobs (
      id TEXT PRIMARY KEY, local TEXT, serial TEXT, address TEXT, trail TEXT, account TEXT, upload INTEGER,
      backup INTEGER, time INTEGER, verified INTEGER DEFAULT 0, scanned INTEGER DEFAULT 0)""")
    execSQL("""CREATE TABLE IF NOT EXISTS nodes (
      job TEXT, path TEXT, signature TEXT, size INTEGER, folder INTEGER, category TEXT, hash TEXT,
      trashed INTEGER DEFAULT 0, PRIMARY KEY(job,path))""")
    execSQL("CREATE INDEX IF NOT EXISTS originals ON nodes(signature)")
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

  fun register(id: String, copy: ServerCopy) {
    val local = checkNotNull(copy.origin.local() ?: copy.localTarget)
    val upload = copy.localTarget == null
    val volume = if (upload) copy.target else copy.origin
    check(volume.archiveDrive() && (volume is Location.Server || copy.backup))
    val place = ConnectedPlace.from("FenoX", volume)
    val account = (volume as? Location.Server)?.client?.account?.serial().orEmpty()
    val serial = checkNotNull(stamp(local.path, true))
    check(copy.items.all { FileOperations.isValidName(it.name) })
    db.transaction(exclusive = false) {
      db.execSQL("""INSERT INTO jobs(id,local,serial,address,trail,account,upload,backup,time)
        VALUES(?,?,?,?,?,?,?,?,?)""", arrayOf<Any>(id, local.path, serial, place.address, JSONArray(place.path).toString(),
        account, if (upload) 1 else 0, if (copy.backup) 1 else 0, System.currentTimeMillis()))
      this@ServerLedger.insert(id, copy.items.asSequence().map { it.name to it })
    }
  }

  fun pending(hidden: Boolean): List<CopyRecord> {
    val waiting = db.rawQuery("SELECT 1 FROM jobs WHERE verified=0 LIMIT 1", null).use { it.moveToFirst() }
    if (!waiting) return emptyList()
    return records().filter { !it.verified && (hidden || !it.hidden) }
  }

  fun records(): List<CopyRecord> {
    val active = TransferService.queue.value.mapNotNull { it.server?.ticket }.toSet()
    return db.rawQuery("""SELECT j.id, j.local, j.serial, j.address, j.trail, j.account, j.upload, j.backup, j.time,
      j.verified, count(n.hash), sum(CASE WHEN n.folder=0 THEN 1 ELSE 0 END),
      sum(CASE WHEN n.folder=0 AND n.hash IS NOT NULL AND n.trashed=0 THEN max(0,n.size) ELSE 0 END),
      min(CASE WHEN instr(n.path,'/')=0 THEN n.path END)
      FROM jobs j JOIN nodes n ON j.id=n.job GROUP BY j.id ORDER BY j.time DESC""", null).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val id = rows.getString(0)
          if (id in active) continue
          val path = JSONArray(rows.getString(4))
          val place = ConnectedPlace(id, "FenoX", rows.getString(3), List(path.length()) { path.getString(it) })
          add(CopyRecord(id, File(rows.getString(1)), rows.getString(2), place, rows.getString(5),
            rows.getInt(6) != 0, rows.getInt(7) != 0, rows.getLong(8), rows.getInt(9) != 0, rows.getInt(10),
            rows.getInt(11), rows.getLong(12), rows.getString(13)))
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

  fun verified(id: String, path: String, hash: String) {
    db.execSQL("UPDATE nodes SET hash=? WHERE job=? AND path=?", arrayOf(hash, id, path))
  }

  fun finish(id: String, result: PasteResult, backup: Boolean, interrupted: Boolean) {
    if (result.verified && backup) {
      db.execSQL("""UPDATE jobs SET verified=1,time=? WHERE id=? AND scanned=1 AND
        NOT EXISTS(SELECT 1 FROM nodes WHERE job=? AND folder=0 AND hash IS NULL)""",
        arrayOf<Any>(System.currentTimeMillis(), id, id))
    } else if (result.verified || !interrupted && (result.stopped || result.failed.isEmpty())) forget(id)
  }

  fun forget(id: String) {
    db.transaction(exclusive = false) {
      delete("nodes", "job=?", arrayOf(id))
      delete("jobs", "id=?", arrayOf(id))
    }
  }

  fun files(id: String): List<StoredCopy> = db.rawQuery("""SELECT path,signature,size,hash,trashed FROM nodes
    WHERE job=? AND folder=0 AND hash IS NOT NULL ORDER BY path COLLATE NOCASE""", arrayOf(id)).use { rows ->
    buildList {
      while (rows.moveToNext()) add(StoredCopy(rows.getString(0), rows.getString(1), rows.getLong(2),
        rows.getString(3), rows.getInt(4) != 0))
    }
  }

  fun trashed(id: String, entries: List<StoredCopy>) {
    db.transaction(exclusive = false) {
      check(rawQuery("SELECT 1 FROM jobs WHERE id=? AND verified=1 AND backup=1", arrayOf(id)).use { it.moveToFirst() })
      compileStatement("""UPDATE nodes SET trashed=1 WHERE signature=? AND hash=? AND trashed=0
        AND job IN (SELECT id FROM jobs WHERE verified=1)""").use { update ->
        for (entry in entries) {
          update.bindString(1, entry.signature)
          update.bindString(2, entry.hash)
          check(update.executeUpdateDelete() > 0)
        }
      }
    }
  }

  fun progress(id: String): List<Pair<String, Boolean>> = db.rawQuery(
    "SELECT path,hash IS NOT NULL FROM nodes WHERE job=? AND folder=0 ORDER BY path COLLATE NOCASE",
    arrayOf(id)).use { rows ->
    buildList { while (rows.moveToNext()) add(rows.getString(0) to (rows.getInt(1) != 0)) }
  }

  fun totals(): Map<String, Pair<Long, Long>> = db.rawQuery("""SELECT category,sum(size),max(time) FROM (
    SELECT n.category, n.size, max(j.time) time FROM jobs j JOIN nodes n ON n.job=j.id
    WHERE j.backup=1 AND j.verified=1 AND n.folder=0 AND n.trashed=0
    GROUP BY j.local || '/' || n.path) GROUP BY category""", null).use { rows ->
    buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getLong(1) to rows.getLong(2)) }
  }

  companion object {
    @Volatile private var instance: ServerLedger? = null
    fun get(context: Context): ServerLedger = instance ?: synchronized(this) {
      instance ?: ServerLedger(context.applicationContext).also { instance = it }
    }
  }
}
