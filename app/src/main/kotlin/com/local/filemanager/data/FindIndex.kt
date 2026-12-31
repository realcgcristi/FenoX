package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import android.system.Os
import android.system.OsConstants
import androidx.core.database.sqlite.transaction
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class IndexRow(
  val path: String, val size: Long, val modified: Long, val folder: Boolean, val identity: String? = null,
)
internal data class IndexedDrive(val key: String, val title: String, val scanned: Long, val previous: Long)
internal data class FolderDelta(val path: String, val bytes: Long, val count: Int)
internal data class FileDelta(val path: String, val before: Long?, val after: Long?, val moved: String?)

internal object FindIndex {
  const val local = "local"
  private val generation = AtomicLong()
  @Volatile private var opened: SQLiteDatabase? = null
  @Volatile private var last: WeakReference<AnalysisStats>? = null

  private fun db(context: Context): SQLiteDatabase = opened ?: synchronized(this) {
    opened ?: SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "names.db"), null).apply {
      enableWriteAheadLogging()
      execSQL("CREATE TABLE IF NOT EXISTS volumes(id TEXT PRIMARY KEY,title TEXT,scanned INTEGER,previous INTEGER)")
      execSQL("""CREATE TABLE IF NOT EXISTS files(drive TEXT,path TEXT,parent TEXT,folded TEXT,
        bytes INTEGER,modified INTEGER,identity TEXT,PRIMARY KEY(drive,path))""")
      execSQL("CREATE INDEX IF NOT EXISTS files_identity ON files(drive,identity)")
      execSQL("""CREATE TABLE IF NOT EXISTS changes(drive TEXT,parent TEXT,path TEXT,oldSize INTEGER,
        newSize INTEGER,moved TEXT)""")
      execSQL("CREATE INDEX IF NOT EXISTS changes_folder ON changes(drive,parent)")
      execSQL("""CREATE TABLE IF NOT EXISTS incoming(path TEXT PRIMARY KEY,parent TEXT,folded TEXT,
        bytes INTEGER,modified INTEGER,identity TEXT)""")
      opened = this
    }
  }

  private fun allowed(context: Context) = SettingsStore.get(context).recording
  fun token(context: Context): Long? = generation.get().takeIf { allowed(context) }

  fun clear(context: Context, drive: String? = null) {
    generation.incrementAndGet()
    if (drive == null || drive == local) last = null
    val db = db(context)
    db.transaction(exclusive = false) {
      val args = drive?.let { arrayOf(it) }
      db.delete("files", drive?.let { "drive=?" }, args)
      db.delete("changes", drive?.let { "drive=?" }, args)
      db.delete("volumes", drive?.let { "id=?" }, args)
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
    val job = currentCoroutineContext()
    val db = db(context)
    db.transaction(exclusive = false) {
      fun active() {
        job.ensureActive()
        check(ticket == token(context))
      }
      active()
      db.delete("incoming", null, null)
      db.compileStatement("INSERT INTO incoming VALUES(?,?,?,?,?,?)").use { insert ->
        for (item in entries) {
          active()
          if ("/." in item.path || item.path.startsWith('.') || item.path.length > 4096) continue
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
      }
      active()
      db.delete("files", "drive=?", arrayOf(key))
      db.execSQL("INSERT INTO files SELECT ?,path,parent,folded,bytes,modified,identity FROM incoming", arrayOf(key))
      db.delete("incoming", null, null)
      db.execSQL("INSERT OR REPLACE INTO volumes VALUES(?,?,?,?)", arrayOf<Any?>(key, title, now, then))
      active()
    }
  }

  suspend fun capture(context: Context, ticket: Long?, stats: AnalysisStats, filesOnly: Boolean) {
    if (stats.skipped || last?.get() === stats || !FileRepository(context).hasStorageAccess()) return
    if (filesOnly && drives(context).any { it.key == local }) return
    save(context, ticket, local, "", stats.files.asSequence().map {
      IndexRow(it.path, it.bytes, it.modified, it.folder, it.identity)
    })
    if (ticket != null && ticket == token(context)) last = WeakReference(stats)
  }

  suspend fun find(context: Context, key: String, text: String, root: String = ""): List<IndexRow> {
    if (!allowed(context) || text.isBlank()) return emptyList()
    val job = currentCoroutineContext()
    return db(context).rawQuery("""SELECT path,bytes,modified FROM files
      WHERE drive=? AND instr(folded,?)>0 AND instr(path,?)=1 ORDER BY modified DESC""",
      arrayOf(key, text.lowercase(), root)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) {
          job.ensureActive()
          val path = cursor.getString(0)
          if (path.contains("/.")) continue
          add(IndexRow(path, cursor.getLong(1), cursor.getLong(2), cursor.isNull(1)))
          if (key == local && size >= 256) break
        }
      }
    }
  }

  suspend fun early(context: Context, root: File, text: String): List<FileEntry> {
    if (!allowed(context) || text.isBlank() || !FileRepository(context).hasStorageAccess()) return emptyList()
    val storage = Environment.getExternalStorageDirectory().path
    val job = currentCoroutineContext()
    return try {
      find(context, local, text, root.path + "/").mapNotNull { item ->
        job.ensureActive()
        val path = item.path
        if (!path.startsWith("$storage/") || Trash.reserved(path) || FileOperations.staging(path) ||
          path.startsWith("$storage/Android/data/") || path.startsWith("$storage/Android/obb/")) return@mapNotNull null
        val file = File(path)
        val stat = runCatching { Os.lstat(path) }.getOrNull() ?: return@mapNotNull null
        val directory = OsConstants.S_ISDIR(stat.st_mode)
        if (!directory && !OsConstants.S_ISREG(stat.st_mode) || runCatching { file.canonicalPath }.getOrNull() != path)
          return@mapNotNull null
        FileEntry(file.name, path, directory, if (directory) 0 else stat.st_size, stat.st_mtime * 1000)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun growth(context: Context, drive: String): List<FolderDelta> {
    if (!allowed(context)) return emptyList()
    return db(context).rawQuery("""SELECT parent,SUM(ifnull(newSize,0)-ifnull(oldSize,0)) AS delta,count(*)
      FROM changes WHERE drive=? GROUP BY parent ORDER BY delta DESC,parent""", arrayOf(drive)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(FolderDelta(cursor.getString(0), cursor.getLong(1), cursor.getInt(2)))
      }
    }
  }

  fun detail(context: Context, drive: String, path: String): List<FileDelta> {
    if (!allowed(context)) return emptyList()
    return db(context).rawQuery("""SELECT path,oldSize,newSize,moved FROM changes WHERE drive=? AND parent=?
      ORDER BY abs(ifnull(newSize,0)-ifnull(oldSize,0)) DESC,path""", arrayOf(drive, path)).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(FileDelta(cursor.getString(0), if (cursor.isNull(1)) null else cursor.getLong(1),
          if (cursor.isNull(2)) null else cursor.getLong(2), cursor.getString(3)))
      }
    }
  }
}
