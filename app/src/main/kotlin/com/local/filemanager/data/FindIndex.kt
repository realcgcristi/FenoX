package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import android.system.Os
import android.system.OsConstants
import androidx.core.database.sqlite.transaction
import java.io.File
import java.lang.ref.WeakReference
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray

internal data class IndexRow(
  val path: String, val size: Long, val modified: Long, val folder: Boolean, val identity: String? = null,
)
internal data class IndexedDrive(val key: String, val title: String, val scanned: Long, val previous: Long)
internal data class FolderDelta(val path: String, val bytes: Long, val count: Int)
internal data class FileDelta(val path: String, val before: Long?, val after: Long?, val moved: String?)
internal data class Reading(val at: Long, val bytes: Long, val total: Long, val folders: List<Pair<String, Long>> = emptyList())
internal data class GrowthAlert(val threshold: Int = 0, val at: Long = 0, val path: String? = null, val bytes: Long = 0)
internal data class FileDay(val date: LocalDate, val count: Int, val bytes: Long)

internal object FindIndex {
  const val local = "local"
  private val generation = AtomicLong()
  private val changes = MutableStateFlow(0)
  val revision = changes.asStateFlow()
  @Volatile private var opened: SQLiteDatabase? = null
  @Volatile private var last: WeakReference<AnalysisStats>? = null

  private inline fun SQLiteDatabase.configure(block: SQLiteDatabase.() -> Unit): SQLiteDatabase =
    try { apply(block) } catch (failure: Throwable) {
      close()
      throw failure
    }

  private fun db(context: Context): SQLiteDatabase = opened ?: synchronized(this) {
    opened ?: SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "names.db"), null).configure {
      enableWriteAheadLogging()
      execSQL("CREATE TABLE IF NOT EXISTS volumes(id TEXT PRIMARY KEY,title TEXT,scanned INTEGER,previous INTEGER)")
      execSQL("""CREATE TABLE IF NOT EXISTS files(drive TEXT,path TEXT,parent TEXT,folded TEXT,
        bytes INTEGER,modified INTEGER,identity TEXT,PRIMARY KEY(drive,path))""")
      execSQL("CREATE INDEX IF NOT EXISTS files_identity ON files(drive,identity)")
      execSQL("CREATE INDEX IF NOT EXISTS files_time ON files(drive,modified)")
      execSQL("""CREATE TABLE IF NOT EXISTS readings(drive TEXT,day TEXT,at INTEGER,bytes INTEGER,total INTEGER,
        PRIMARY KEY(drive,day))""")
      execSQL("""CREATE TABLE IF NOT EXISTS maps(drive TEXT,at INTEGER,bytes INTEGER,total INTEGER,folders TEXT,
        PRIMARY KEY(drive,at))""")
      execSQL("CREATE TABLE IF NOT EXISTS alerts(drive TEXT PRIMARY KEY,threshold INTEGER,at INTEGER,path TEXT,bytes INTEGER)")
      execSQL("""CREATE TABLE IF NOT EXISTS changes(drive TEXT,parent TEXT,path TEXT,oldSize INTEGER,
        newSize INTEGER,moved TEXT)""")
      execSQL("CREATE INDEX IF NOT EXISTS changes_folder ON changes(drive,parent)")
      execSQL("""CREATE TABLE IF NOT EXISTS incoming(path TEXT PRIMARY KEY,parent TEXT,folded TEXT,
        bytes INTEGER,modified INTEGER,identity TEXT)""")
      execSQL("""CREATE TABLE IF NOT EXISTS spoken(path TEXT,bytes INTEGER,modified INTEGER,start INTEGER,end INTEGER,
        text TEXT,folded TEXT,PRIMARY KEY(path,start))""")
      execSQL("""CREATE TABLE IF NOT EXISTS extracted(path TEXT,version TEXT,kind TEXT,page INTEGER,
        text TEXT,PRIMARY KEY(path,kind,page))""")
      if (version < 1) transaction {
        execSQL("ALTER TABLE spoken ADD COLUMN revision TEXT")
        execSQL("ALTER TABLE extracted ADD COLUMN cost INTEGER NOT NULL DEFAULT 0")
        execSQL("ALTER TABLE extracted ADD COLUMN reused INTEGER NOT NULL DEFAULT 0")
        execSQL("UPDATE extracted SET cost=length(CAST(text AS BLOB))+length(path)+192")
        version = 1
      }
      if (version < 3) transaction {
        val ordinal = rawQuery("SELECT * FROM spoken LIMIT 0", null).use { it.getColumnIndex("ordinal") >= 0 }
        if (!ordinal) {
          execSQL("""CREATE TABLE cues(path TEXT,bytes INTEGER,modified INTEGER,start INTEGER,end INTEGER,
            text TEXT,folded TEXT,revision TEXT,ordinal INTEGER,PRIMARY KEY(path,ordinal))""")
          execSQL("INSERT INTO cues SELECT path,bytes,modified,start,end,text,folded,revision,rowid FROM spoken")
          execSQL("DROP TABLE spoken")
          execSQL("ALTER TABLE cues RENAME TO spoken")
        }
        execSQL("CREATE INDEX IF NOT EXISTS spoken_time ON spoken(path,start,ordinal)")
        execSQL("CREATE INDEX IF NOT EXISTS extracted_priority ON extracted(reused)")
        execSQL("CREATE TABLE IF NOT EXISTS totals(items INTEGER,bytes INTEGER)")
        execSQL("DELETE FROM totals")
        execSQL("INSERT INTO totals SELECT count(*),coalesce(sum(cost),0) FROM extracted")
        execSQL("""CREATE TRIGGER IF NOT EXISTS charge AFTER INSERT ON extracted BEGIN
          UPDATE totals SET items=items+1,bytes=bytes+new.cost; END""")
        execSQL("""CREATE TRIGGER IF NOT EXISTS refund AFTER DELETE ON extracted BEGIN
          UPDATE totals SET items=items-1,bytes=bytes-old.cost; END""")
        version = 3
      }
      execSQL("CREATE TABLE IF NOT EXISTS spoken_audio(path TEXT PRIMARY KEY,track INTEGER,language TEXT,identifier TEXT)")
      execSQL("""CREATE TRIGGER IF NOT EXISTS remove_audio AFTER DELETE ON spoken WHEN old.ordinal=0 BEGIN
        DELETE FROM spoken_audio WHERE path=old.path; END""")
      opened = this
    }
  }

  private fun allowed(context: Context) = SettingsStore.get(context).recording
  fun token(context: Context): Long? = generation.get().takeIf { allowed(context) }

  fun restrict(context: Context, previous: IndexPlan, plan: IndexPlan) {
    generation.incrementAndGet()
    last = null
    val db = db(context)
    db.transaction(exclusive = false) {
      if (!plan.local) {
        db.delete("extracted", null, null)
        db.delete("spoken", null, null)
      } else if (previous.exclusions != plan.exclusions || !plan.folders.containsAll(previous.folders)) {
        val included = plan.filter(local)
        fun prune(table: String, keep: (String) -> Boolean) {
          val removed = db.rawQuery("SELECT DISTINCT path FROM $table", null).use { rows ->
            buildList { while (rows.moveToNext()) if (!keep(rows.getString(0))) add(rows.getString(0)) }
          }
          for (path in removed) db.delete(table, "path=?", arrayOf(path))
        }
        prune("extracted") { path -> included(path) && plan.folders.any { path.startsWith("$it/") } }
        if (previous.exclusions != plan.exclusions) prune("spoken", included)
      }
      val keys = db.rawQuery("SELECT id FROM volumes", null).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
      }
      for (key in keys) {
        if (plan.allows(key) && plan.exclusions.trim() == previous.exclusions) continue
        com.local.filemanager.ui.browser.Fetch.clear(context, key)
        val args = arrayOf(key)
        db.delete("files", "drive=?", args)
        db.delete("changes", "drive=?", args)
        db.delete("readings", "drive=?", args)
        db.delete("maps", "drive=?", args)
        db.delete("alerts", "drive=?", args)
        db.delete("volumes", "id=?", args)
      }
    }
    changes.update { it + 1 }
  }

  fun clear(context: Context, drive: String? = null) {
    com.local.filemanager.ui.browser.Fetch.clear(context, drive)
    generation.incrementAndGet()
    if (drive == null || drive == local) last = null
    val db = db(context)
    db.transaction(exclusive = false) {
      val args = drive?.let { arrayOf(it) }
      if (drive == null || drive == local) {
        db.delete("spoken", null, null)
        db.delete("extracted", null, null)
      }
      db.delete("files", drive?.let { "drive=?" }, args)
      db.delete("changes", drive?.let { "drive=?" }, args)
      db.delete("readings", drive?.let { "drive=?" }, args)
      db.delete("maps", drive?.let { "drive=?" }, args)
      db.delete("alerts", drive?.let { "drive=?" }, args)
      db.delete("volumes", drive?.let { "id=?" }, args)
    }
    changes.update { it + 1 }
  }

  fun priority(context: Context, term: String): Set<String> {
    if (!allowed(context) || term.isBlank() || term.length > 256) return emptySet()
    val db = db(context)
    return try {
      fun indexed() = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='phrases'", null).use {
        it.moveToFirst()
      }
      if (!indexed()) db.transaction {
        if (indexed()) return@transaction
        db.execSQL("CREATE VIRTUAL TABLE phrases USING fts4(text,content='extracted',tokenize=unicode61)")
        db.execSQL("CREATE TRIGGER remove_phrase BEFORE DELETE ON extracted BEGIN DELETE FROM phrases WHERE docid=old.rowid; END")
        db.execSQL("CREATE TRIGGER add_phrase AFTER INSERT ON extracted BEGIN INSERT INTO phrases(docid,text) VALUES(new.rowid,new.text); END")
        db.execSQL("INSERT INTO phrases(phrases) VALUES('rebuild')")
      }
      val phrase = term.replace('"', ' ').trim()
      db.rawQuery("""SELECT DISTINCT path FROM extracted JOIN phrases ON extracted.rowid=phrases.docid
        WHERE phrases MATCH ? LIMIT 2048""", arrayOf("\"$phrase\"")).use { rows ->
        buildSet { while (rows.moveToNext()) add(rows.getString(0)) }
      }
    } catch (_: android.database.sqlite.SQLiteException) { emptySet() }
  }

  suspend fun extract(
    context: Context, mark: Long?, file: File, version: String?, kind: String, page: Int,
    read: suspend () -> String,
  ): String {
    val path = file.path
    if (mark == null || version == null || token(context) != mark || tagged(path) == null) return read()
    val saved = runCatching {
      db(context).rawQuery("SELECT text FROM extracted WHERE path=? AND kind=? AND page=? AND version=?",
        arrayOf(path, kind, page.toString(), version)).use { rows -> if (rows.moveToFirst()) rows.getString(0) else null }
    }.getOrNull()
    if (saved != null && mark == token(context)) {
      runCatching { db(context).execSQL("UPDATE extracted SET reused=1 WHERE path=? AND kind=? AND page=? AND reused=0",
        arrayOf<Any>(path, kind, page)) }
      return saved
    }
    val text = read()
    currentCoroutineContext().ensureActive()
    if (text.length <= 65536 && com.local.filemanager.transfer.version(file) == version) runCatching {
      val db = db(context)
      db.transaction(exclusive = false) {
        if (mark != token(context)) return@transaction
        db.delete("extracted", "path=? AND kind=? AND page=?", arrayOf(path, kind, page.toString()))
        val cost = text.toByteArray().size + path.toByteArray().size + 192
        db.execSQL("INSERT INTO extracted VALUES(?,?,?,?,?,?,0)", arrayOf<Any>(path, version, kind, page, text, cost))
        fun over() = db.rawQuery("SELECT items,bytes FROM totals", null).use {
          it.moveToFirst()
          it.getInt(0) > 8192 || it.getLong(1) > 16L * 1024 * 1024
        }
        while (over()) {
          db.execSQL("DELETE FROM extracted WHERE rowid IN (SELECT rowid FROM extracted ORDER BY reused,rowid LIMIT 128)")
          db.execSQL("UPDATE extracted SET reused=0 WHERE reused=1")
        }
        check(mark == token(context))
      }
    }
    return text
  }

  suspend fun store(context: Context, file: File, cues: List<Cue>, revision: String?, track: SoundTrack? = null) {
    val mark = checkNotNull(token(context))
    val task = currentCoroutineContext()
    val path = file.path
    val settings = SettingsStore.get(context)
    require(!settings.omitted(path))
    val size = file.length()
    val changed = file.lastModified()
    val plan = IndexPlan.read(context)
    require(cues.isEmpty() || revision != null && revision == com.local.filemanager.transfer.version(file))
    require(cues.isEmpty() || plan.local && plan.filter(local)(path) && tagged(path) != null)
    require(file.isFile && file.canonicalPath == path && "/." !in path && !Trash.reserved(path))
    val db = db(context)
    db.transaction(exclusive = false) {
      db.delete("spoken", "path=?", arrayOf(path))
      db.compileStatement("INSERT INTO spoken VALUES(?,?,?,?,?,?,?,?,?)").use { row ->
        row.bindString(1, path)
        row.bindLong(2, size)
        row.bindLong(3, changed)
        for ((ordinal, cue) in cues.withIndex()) {
          task.ensureActive()
          row.bindLong(4, cue.start)
          row.bindLong(5, cue.end)
          row.bindString(6, cue.text)
          row.bindString(7, cue.text.lowercase())
          row.bindString(8, checkNotNull(revision))
          row.bindLong(9, ordinal.toLong())
          row.executeInsert()
        }
      }
      if (cues.isNotEmpty() && track != null) {
        db.execSQL("INSERT OR REPLACE INTO spoken_audio VALUES(?,?,?,?)",
          arrayOf<Any?>(path, track.number, track.language, track.id))
      }
      check(cues.isEmpty() || revision == com.local.filemanager.transfer.version(file))
      check(mark == token(context) && !settings.omitted(path) && size == file.length() && changed == file.lastModified())
    }
  }

  fun speech(context: Context, file: File, term: String = ""): List<Cue> {
    if (!allowed(context) || "/." in file.path || !file.isFile || file.canonicalFile != file) return emptyList()
    val plan = IndexPlan.read(context)
    if (!plan.local || !plan.filter(local)(file.path) || SettingsStore.get(context).omitted(file.path)) return emptyList()
    val revision = com.local.filemanager.transfer.version(file) ?: return emptyList()
    val db = db(context)
    val args = arrayOf(file.path, revision, term.lowercase())
    val matches = db.rawQuery("SELECT 1 FROM spoken WHERE path=? AND revision IS NULL LIMIT 1",
      arrayOf(file.path)).use { it.moveToFirst() }
    if (matches) {
      val size = file.length()
      val modified = file.lastModified()
      if (revision != com.local.filemanager.transfer.version(file)) return emptyList()
      db.execSQL("UPDATE spoken SET revision=? WHERE path=? AND revision IS NULL AND bytes=? AND modified=?",
        arrayOf(revision, file.path, size, modified))
    }
    return db.rawQuery("""SELECT start,end,text,track,language,identifier FROM spoken LEFT JOIN spoken_audio USING(path)
      WHERE path=? AND revision=? AND instr(folded,?)>0 ORDER BY start,ordinal LIMIT 50000""", args).use { rows ->
      buildList {
        if (rows.moveToFirst()) {
          val track = if (rows.isNull(3)) null else SoundTrack(rows.getInt(3), rows.getString(4), rows.getString(5))
          do {
            add(Cue(rows.getLong(0), rows.getLong(1), rows.getString(2), track))
          } while (rows.moveToNext())
        }
      }
    }
  }

  fun drives(context: Context): List<IndexedDrive> {
    if (!allowed(context)) return emptyList()
    return runCatching {
      db(context).rawQuery("SELECT id,title,scanned,previous FROM volumes ORDER BY scanned DESC", null).use { rows ->
        buildList {
          while (rows.moveToNext()) add(IndexedDrive(rows.getString(0), rows.getString(1), rows.getLong(2), rows.getLong(3)))
        }
      }
    }.getOrDefault(emptyList())
  }

  suspend fun save(context: Context, ticket: Long?, key: String, title: String, entries: Sequence<IndexRow>) {
    if (ticket == null || ticket != token(context)) return
    val plan = IndexPlan.read(context)
    if (!plan.allows(key)) return
    val included = plan.filter(key)
    val job = currentCoroutineContext()
    val db = db(context)
    db.transaction(exclusive = false) {
      fun active() {
        job.ensureActive()
        check(ticket == token(context))
      }
      active()
      db.delete("incoming", null, null)
      val root = if (key == local) Environment.getExternalStorageDirectory().path + "/" else "/"
      val sizes = mutableMapOf<String, Long>()
      db.compileStatement("INSERT INTO incoming VALUES(?,?,?,?,?,?)").use { insert ->
        for (item in entries) {
          active()
          if ("/." in item.path || item.path.startsWith('.') || item.path.length > 4096 || !included(item.path)) continue
          if (!item.folder && item.size > 0) {
            val name = item.path.removePrefix(root).substringBefore('/', "")
            sizes[name] = (sizes[name] ?: 0L) + item.size
          }
          insert.bindString(1, item.path)
          insert.bindString(2, item.path.substringBeforeLast('/', ""))
          insert.bindString(3, item.path.substringAfterLast('/').lowercase())
          if (item.folder) insert.bindNull(4) else insert.bindLong(4, item.size)
          insert.bindLong(5, item.modified)
          if (item.identity == null) insert.bindNull(6) else insert.bindString(6, item.identity)
          insert.executeInsert()
        }
      }
      val then = db.rawQuery("SELECT scanned FROM volumes WHERE id=?", arrayOf(key)).use {
        if (it.moveToFirst()) it.getLong(0) else 0L
      }
      val now = System.currentTimeMillis()
      val storage = if (key == local) FileRepository(context).storageInfo() else null
      val day = LocalDate.now()
      if (storage == null) {
        db.execSQL("""INSERT OR REPLACE INTO readings SELECT ?,?,?,coalesce(sum(bytes),0),0
          FROM incoming WHERE bytes>=0""", arrayOf<Any?>(key, day.toString(), now))
      } else if (storage.totalBytes > 0L) {
        db.execSQL("INSERT OR REPLACE INTO readings VALUES(?,?,?,?,?)",
          arrayOf<Any?>(key, day.toString(), now, storage.usedBytes, storage.totalBytes))
      }
      db.delete("readings", "drive=? AND day<?", arrayOf(key, day.minusDays(89).toString()))
      val folders = JSONArray()
      var rest = sizes.values.sum()
      for ((name, size) in sizes.entries.sortedByDescending { it.value }.take(15)) {
        folders.put(JSONArray().put(name).put(size))
        rest -= size
      }
      if (rest > 0L) folders.put(JSONArray().put(".").put(rest))
      db.execSQL("""INSERT OR REPLACE INTO maps SELECT drive,at,bytes,total,? FROM readings
        WHERE drive=? AND at=?""", arrayOf<Any>(folders.toString(), key, now))
      db.execSQL("""DELETE FROM maps WHERE drive=? AND (at<? OR at NOT IN
        (SELECT at FROM maps WHERE drive=? ORDER BY at DESC LIMIT 90))""",
        arrayOf<Any>(key, now - 90L * 86_400_000L, key))
      db.delete("changes", "drive=?", arrayOf(key))
      if (then > 0) {
        db.execSQL("""INSERT INTO changes
          SELECT ?,n.parent,n.path,o.bytes,n.bytes,
            CASE WHEN o.path IS NULL AND n.identity IS NOT NULL THEN
              (SELECT m.path FROM files m WHERE m.drive=? AND m.identity=n.identity
                AND m.bytes=n.bytes AND m.modified=n.modified
                AND NOT EXISTS (SELECT 1 FROM incoming q WHERE q.path=m.path) LIMIT 1)
            END
          FROM incoming n LEFT JOIN files o ON o.drive=? AND o.path=n.path
          WHERE n.bytes>=0 AND (o.bytes IS NULL OR (o.bytes>=0 AND o.bytes!=n.bytes))""", arrayOf(key, key, key))
        db.execSQL("""INSERT INTO changes
          SELECT ?,o.parent,o.path,o.bytes,NULL,NULL FROM files o
            LEFT JOIN incoming n ON n.path=o.path
          WHERE o.drive=? AND o.bytes>=0 AND n.bytes IS NULL""", arrayOf(key, key))
        if (key == local) {
          val threshold = alert(context).threshold
          if (threshold > 0) db.execSQL("""INSERT OR REPLACE INTO alerts
            SELECT ?,?,?,folder,sum(growth) AS delta FROM (
              SELECT CASE WHEN parent=? THEN parent ELSE ? || substr(rel,1,instr(rel,'/')-1) END AS folder,growth
              FROM (SELECT parent,substr(path,?) AS rel,ifnull(newSize,0)-ifnull(oldSize,0) AS growth
                FROM changes WHERE drive=? AND instr(path,?)=1))
            GROUP BY folder HAVING delta>=? ORDER BY delta DESC,folder LIMIT 1""",
            arrayOf<Any>(key, threshold, now, root.dropLast(1), root, root.length + 1, key, root, threshold * 1_048_576L))
        }
      }
      active()
      if (key == local) {
        db.execSQL("DELETE FROM extracted WHERE path NOT IN (SELECT path FROM incoming)")
        val settings = SettingsStore.get(context)
        val stale = db.rawQuery("""SELECT DISTINCT path FROM spoken WHERE NOT EXISTS (SELECT 1 FROM incoming n
          WHERE n.path=spoken.path AND n.bytes=spoken.bytes AND n.modified=spoken.modified)""", null).use { rows ->
          buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        for (path in stale) if (!settings.omitted(path)) db.delete("spoken", "path=?", arrayOf(path))
      }
      db.delete("files", "drive=?", arrayOf(key))
      db.execSQL("INSERT INTO files SELECT ?,path,parent,folded,bytes,modified,identity FROM incoming", arrayOf(key))
      db.delete("incoming", null, null)
      db.execSQL("INSERT OR REPLACE INTO volumes VALUES(?,?,?,?)", arrayOf<Any?>(key, title, now, then))
      active()
    }
    changes.update { it + 1 }
  }

  suspend fun capture(context: Context, ticket: Long?, stats: AnalysisStats, filesOnly: Boolean) {
    if (stats.skipped || last?.get() === stats || !FileRepository(context).hasStorageAccess() ||
      !IndexPlan.read(context).local) return
    if (filesOnly && drives(context).any { it.key == local }) return
    save(context, ticket, local, "", stats.files.asSequence().map {
      IndexRow(it.path, it.bytes, it.modified, it.folder, it.identity)
    })
    if (ticket != null && ticket == token(context)) last = WeakReference(stats)
  }

  suspend fun find(
    context: Context, key: String, text: String, root: String = "", filters: Natural? = null, limit: Int = Int.MAX_VALUE,
    accepts: ((IndexRow) -> Boolean)? = null,
  ): List<IndexRow> {
    if (!allowed(context) || text.isBlank() && filters == null && accepts == null || !IndexPlan.read(context).allows(key)) return emptyList()
    val job = currentCoroutineContext()
    val config = SettingsStore.get(context)
    val order = when (filters?.order) {
      QueryOrder.Largest -> "bytes DESC"
      QueryOrder.Smallest -> "bytes ASC"
      QueryOrder.Oldest -> "modified ASC"
      else -> "modified DESC"
    }
    return db(context).rawQuery("""SELECT path,bytes,modified FROM files
      WHERE drive=? AND instr(folded,?)>0 AND instr(path,?)=1 ORDER BY $order""",
      arrayOf(key, text.lowercase(), root)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) {
          job.ensureActive()
          val path = cursor.getString(0)
          if (path.contains("/.") || key == local && config.omitted(path)) continue
          val row = IndexRow(path, cursor.getLong(1), cursor.getLong(2), cursor.isNull(1))
          if (filters?.accepts(path, row.folder, row.size, row.modified, key == local) == false) continue
          if (accepts?.invoke(row) == false) continue
          add(row)
          if (size >= limit || key == local && size >= 256) break
        }
      }
    }
  }

  suspend fun locations(context: Context, text: String): List<FileEntry> {
    val config = SettingsStore.get(context)
    val plan = IndexPlan.read(context)
    if (!config.recording || !plan.local || !FileRepository(context).hasStorageAccess()) return emptyList()
    val words = text.lowercase().split(' ').filter(String::isNotBlank).take(8)
    if (words.isEmpty()) return emptyList()
    val included = plan.filter(local)
    val root = Environment.getExternalStorageDirectory().path + "/"
    val order = config.opened
    val paths = order.toMutableSet()
    val job = currentCoroutineContext()
    val sql = words.filter { it.all(Char::isLowerCase) && it.all { c -> c in 'a'..'z' } }
    val where = sql.joinToString("") { " AND instr(lower(path),?)>0" }
    db(context).rawQuery("SELECT path FROM files WHERE drive=? AND bytes IS NULL$where ORDER BY modified DESC",
      (listOf(local) + sql).toTypedArray()).use { rows ->
      while (paths.size < 512 && rows.moveToNext()) {
        job.ensureActive()
        val path = rows.getString(0)
        if (words.all { path.contains(it, true) }) paths.add(path)
      }
    }
    return paths.asSequence().filter { path ->
      path.startsWith(root) && !config.omitted(path) && "/." !in path && included(path) && !Trash.reserved(path) &&
        !FileOperations.staging(path) && words.all { path.contains(it, true) }
    }.sortedByDescending { path ->
      val recent = order.indexOf(path)
      val score = if (recent < 0) 0 else 40 - recent + config.frequency(path) * 4
      score + (if (path.substringAfterLast('/').startsWith(words.last(), true)) 20 else 0)
    }.mapNotNull { path ->
      job.ensureActive()
      val dir = File(path)
      if (dir.isDirectory && runCatching { dir.canonicalPath == path }.getOrDefault(false))
        FileEntry(dir.name, path, true, 0, dir.lastModified()) else null
    }.take(8).toList().takeIf { config.recording }.orEmpty()
  }

  suspend fun early(context: Context, root: File, text: String, filters: Natural? = null): List<FileEntry> {
    if (!allowed(context) || (text.isBlank() && filters == null) || !FileRepository(context).hasStorageAccess())
      return emptyList()
    val storage = Environment.getExternalStorageDirectory().path
    val job = currentCoroutineContext()
    return try {
      find(context, local, text, root.path + "/", filters).mapNotNull { item ->
        job.ensureActive()
        val path = item.path
        if (!path.startsWith("$storage/") || SettingsStore.get(context).omitted(path) || Trash.reserved(path) || FileOperations.staging(path) ||
          path.startsWith("$storage/Android/data/") || path.startsWith("$storage/Android/obb/")) return@mapNotNull null
        val file = File(path)
        val stat = runCatching { Os.lstat(path) }.getOrNull() ?: return@mapNotNull null
        val directory = OsConstants.S_ISDIR(stat.st_mode)
        if (!directory && !OsConstants.S_ISREG(stat.st_mode) || runCatching { file.canonicalPath }.getOrNull() != path)
          return@mapNotNull null
        if (filters?.accepts(path, directory, stat.st_size, stat.st_mtime * 1000) == false) return@mapNotNull null
        FileEntry(file.name, path, directory, if (directory) 0 else stat.st_size, stat.st_mtime * 1000)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun visible(context: Context, drive: String): String {
    if (drive != local) return ""
    val hidden = SettingsStore.get(context).omissions.value
    if (hidden.isEmpty()) return ""
    val values = hidden.joinToString(",") { "(" + android.database.DatabaseUtils.sqlEscapeString(it) + ")" }
    return " AND NOT EXISTS (SELECT 1 FROM (VALUES $values) WHERE path=column1 OR instr(path,column1 || '/')=1)"
  }

  fun growth(context: Context, drive: String): List<FolderDelta> {
    if (!allowed(context)) return emptyList()
    return db(context).rawQuery("""SELECT parent,SUM(ifnull(newSize,0)-ifnull(oldSize,0)) AS delta,count(*)
      FROM changes WHERE drive=?${visible(context, drive)} GROUP BY parent ORDER BY delta DESC,parent""", arrayOf(drive)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(FolderDelta(cursor.getString(0), cursor.getLong(1), cursor.getInt(2)))
      }
    }
  }

  fun history(context: Context, drive: String): List<Reading> {
    if (!allowed(context) || !IndexPlan.read(context).allows(drive)) return emptyList()
    val args = arrayOf(drive, LocalDate.now().minusDays(89).toString(), System.currentTimeMillis().toString())
    return db(context).rawQuery("""SELECT at,bytes,total,NULL AS folders FROM readings r
      WHERE drive=? AND day>=? AND at<=? AND NOT EXISTS(SELECT 1 FROM maps m WHERE m.drive=r.drive AND m.at=r.at)
      UNION ALL SELECT at,bytes,total,folders FROM maps WHERE drive=? AND at>=? AND at<=? ORDER BY at""",
      args + arrayOf(drive, (System.currentTimeMillis() - 90L * 86_400_000L).toString(), args.last())).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val folders = if (rows.isNull(3)) JSONArray() else JSONArray(rows.getString(3))
          add(Reading(rows.getLong(0), rows.getLong(1), rows.getLong(2), List(folders.length()) {
            val folder = folders.getJSONArray(it)
            folder.getString(0) to folder.getLong(1)
          }.filterNot { (name, _) ->
            drive == local && SettingsStore.get(context).omitted(File(Environment.getExternalStorageDirectory(), name).path)
          }))
        }
      }
    }
  }

  fun alert(context: Context): GrowthAlert {
    if (!allowed(context) || !IndexPlan.read(context).local) return GrowthAlert()
    return db(context).rawQuery("SELECT threshold,at,path,bytes FROM alerts WHERE drive=?", arrayOf(local)).use {
      if (!it.moveToFirst()) GrowthAlert()
      else if (it.getString(2)?.let(SettingsStore.get(context)::omitted) == true) GrowthAlert(it.getInt(0))
      else GrowthAlert(it.getInt(0), it.getLong(1), it.getString(2), it.getLong(3))
    }
  }

  fun watch(context: Context, threshold: Int) {
    require(threshold >= 0 && allowed(context) && IndexPlan.read(context).local)
    db(context).execSQL("INSERT OR REPLACE INTO alerts(drive,threshold) VALUES(?,?)", arrayOf<Any>(local, threshold))
    changes.update { it + 1 }
  }

  fun dismiss(context: Context, alert: GrowthAlert) {
    db(context).execSQL("UPDATE alerts SET at=NULL,path=NULL,bytes=NULL WHERE drive=? AND at=?", arrayOf<Any>(local, alert.at))
    changes.update { it + 1 }
  }

  suspend fun timeline(context: Context, drive: String): List<FileDay> {
    if (!allowed(context)) return emptyList()
    val job = currentCoroutineContext()
    return db(context).rawQuery("""SELECT date(modified/1000,'unixepoch','localtime') AS day,
      count(*),sum(bytes) FROM files WHERE drive=? AND modified>0 AND bytes>=0${visible(context, drive)}
      GROUP BY day ORDER BY day DESC""", arrayOf(drive)).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          job.ensureActive()
          if (!rows.isNull(0)) add(FileDay(LocalDate.parse(rows.getString(0)), rows.getInt(1), rows.getLong(2)))
        }
      }
    }
  }

  suspend fun dated(context: Context, drive: String, date: LocalDate, limit: Int): List<IndexRow> {
    if (!allowed(context)) return emptyList()
    val job = currentCoroutineContext()
    fun start(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli().toString()
    val args = arrayOf(drive, start(date), start(date.plusDays(1)), limit.toString())
    return db(context).rawQuery("""SELECT path,bytes,modified FROM files WHERE drive=?
      AND modified>=? AND modified<? AND bytes>=0${visible(context, drive)} ORDER BY modified DESC,path LIMIT ?""", args).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          job.ensureActive()
          add(IndexRow(rows.getString(0), rows.getLong(1), rows.getLong(2), false))
        }
      }
    }
  }

  fun detail(context: Context, drive: String, path: String): List<FileDelta> {
    if (!allowed(context)) return emptyList()
    return db(context).rawQuery("""SELECT path,oldSize,newSize,moved FROM changes WHERE drive=? AND parent=?${visible(context, drive)}
      ORDER BY abs(ifnull(newSize,0)-ifnull(oldSize,0)) DESC,path""", arrayOf(drive, path)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(FileDelta(cursor.getString(0), if (cursor.isNull(1)) null else cursor.getLong(1),
          if (cursor.isNull(2)) null else cursor.getLong(2), cursor.getString(3)?.takeUnless {
            drive == local && SettingsStore.get(context).omitted(it)
          }))
      }
    }
  }
}
