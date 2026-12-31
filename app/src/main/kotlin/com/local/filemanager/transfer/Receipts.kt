package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import android.provider.Settings
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.browser.available
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val process = UUID.randomUUID().toString()

internal data class Receipt(
  val id: String,
  val folder: File,
  val directoryId: String,
  val time: Long,
  val verify: Boolean,
  val owner: String,
  val completed: Int,
  val remaining: Int,
) {
  val active get() = owner == process
  val interrupted get() = owner.isNotEmpty() && !active && remaining > 0
}

internal class CopyRow(val source: String, val target: String, val state: String)

internal class Partial(val file: File, val identity: String, private val offset: Long) {
  fun valid(target: File): Boolean = runCatching {
    file.parentFile == target.parentFile && file.name.matches(Regex("""\.fenox-[0-9a-f-]{36}\.part""")) &&
      stamp(file.path, true) == identity && file.canonicalFile == file && file.length() >= offset
  }.getOrDefault(false)
}

internal class Receipts private constructor(context: Context) {
  private val root = Environment.getExternalStorageDirectory()
  private val boot = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull()
  private val db = SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "copies-v2.db"), null).apply {
    enableWriteAheadLogging()
    execSQL("""CREATE TABLE IF NOT EXISTS jobs (
      id TEXT PRIMARY KEY, folder TEXT, directoryId TEXT, time INTEGER, verify INTEGER, owner TEXT)""")
    execSQL("""CREATE TABLE IF NOT EXISTS steps (
      job TEXT, source TEXT, target TEXT, original TEXT, parent TEXT, replacement TEXT,
      state TEXT DEFAULT 'pending', stage TEXT, serial TEXT, bytes INTEGER DEFAULT 0, issue TEXT,
      PRIMARY KEY(job,source))""")
    execSQL("CREATE TABLE IF NOT EXISTS files (job TEXT, source TEXT, relative TEXT, PRIMARY KEY(job,source,relative))")
    execSQL("CREATE TABLE IF NOT EXISTS mounts (job TEXT PRIMARY KEY, boot INTEGER, root TEXT)")
  }

  private fun transaction(block: () -> Unit) {
    db.beginTransactionNonExclusive()
    try {
      block()
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun start(id: String, folder: File, identity: String, plan: PastePlan, verify: Boolean) = transaction {
    val retry = plan.retry
    if (retry != null) {
      check(!retry.active && retry in list())
      val mount = mapping(retry)
      check((mount?.invoke(retry.directoryId) ?: retry.directoryId) == identity)
      if (mount != null) {
        for (step in pending(id, mount)) {
          val original = plan.bySource[step.source.path]?.original ?: step.original
          db.execSQL("UPDATE steps SET original=?, parent=?, serial=? WHERE job=? AND source=?",
            arrayOf(original, step.parent, step.partial?.identity, id, step.source.path))
        }
      }
      db.execSQL("UPDATE jobs SET owner=?, directoryId=? WHERE id=?", arrayOf(process, identity, id))
    } else {
      db.execSQL("INSERT INTO jobs VALUES (?,?,?,?,?,?)",
        arrayOf(id, folder.path, identity, System.currentTimeMillis(), if (verify) 1 else 0, process))
      db.compileStatement("INSERT INTO steps(job,source,target,original,parent,replacement) VALUES (?,?,?,?,?,?)").use { insert ->
        for (step in plan.entries) {
          insert.bindString(1, id)
          insert.bindString(2, step.source.path)
          insert.bindString(3, step.target.path)
          insert.bindString(4, step.original)
          insert.bindString(5, step.parent)
          insert.bindString(6, step.replace.orEmpty())
          insert.executeInsert()
        }
      }
      for (path in plan.skipped) {
        db.execSQL("INSERT OR IGNORE INTO steps(job,source,state) VALUES (?,?,'skip')", arrayOf(id, path))
      }
      list().filter { it.owner.isEmpty() && it.remaining == 0 }.drop(19).forEach { delete(it.id) }
    }
    val mount = stamp(root.path, true)
    if (boot != null && mount != null) {
      db.execSQL("INSERT OR REPLACE INTO mounts VALUES (?,?,?)", arrayOf<Any>(id, boot, mount))
    }
  }

  private fun mapping(job: Receipt): ((String) -> String)? {
    val directory = checkNotNull(stamp(job.folder.path, true))
    val previous = db.rawQuery("SELECT boot, root FROM mounts WHERE job=?", arrayOf(job.id)).use { cursor ->
      if (boot == null || !cursor.moveToFirst() || cursor.getInt(0) >= boot) {
        check(job.directoryId == directory)
        return null
      }
      cursor.getString(1)
    }
    check(job.folder.startsWith(root) && Environment.isExternalStorageEmulated(root))
    val current = checkNotNull(stamp(root.path, true))
    check(previous.substringAfter(':') == current.substringAfter(':'))
    val from = previous.substringBefore(':')
    val to = current.substringBefore(':')
    fun rebase(value: String): String {
      check(value.startsWith("$from:"))
      return to + value.removePrefix(from)
    }
    check(rebase(job.directoryId) == directory)
    return ::rebase
  }

  fun stage(id: String, source: File, file: File) {
    db.execSQL("UPDATE steps SET stage=?, serial=?, bytes=0, state='pending', issue=NULL WHERE job=? AND source=?",
      arrayOf(file.path, checkNotNull(stamp(file.path, true)), id, source.path))
  }

  fun flush(id: String, source: File, offset: Long) {
    db.execSQL("UPDATE steps SET bytes=? WHERE job=? AND source=?", arrayOf(offset, id, source.path))
  }

  fun done(id: String, source: File, files: List<String>) = transaction {
    db.compileStatement("INSERT INTO files VALUES (?,?,?)").use { insert ->
      insert.bindString(1, id)
      insert.bindString(2, source.path)
      for (relative in files) {
        insert.bindString(3, relative)
        insert.executeInsert()
      }
    }
    db.execSQL("UPDATE steps SET state='done', stage=NULL, serial=NULL, issue=NULL WHERE job=? AND source=?",
      arrayOf(id, source.path))
  }

  fun finish(id: String, failed: Map<String, String> = emptyMap(), interrupted: Boolean = false) = transaction {
    for ((source, problem) in failed) {
      db.execSQL("UPDATE steps SET state='failed', issue=? WHERE job=? AND source=? AND state!='done'",
        arrayOf(problem, id, source))
    }
    db.execSQL("UPDATE jobs SET owner=? WHERE id=?", arrayOf(if (interrupted) "interrupted" else "", id))
  }

  fun list(hidden: Boolean = true): List<Receipt> = db.rawQuery("""SELECT j.id, j.folder, j.directoryId, j.time, j.verify, j.owner,
      SUM(s.state='done'), SUM(s.state IN ('failed','pending'))
      FROM jobs j JOIN steps s ON j.id=s.job GROUP BY j.id
      HAVING ?='1' OR MAX(instr(s.source,'/.') + instr(COALESCE(s.target,''),'/.'))=0
      ORDER BY j.time DESC""", arrayOf(if (hidden) "1" else "0")).use { rows ->
    buildList {
      while (rows.moveToNext()) add(Receipt(
        rows.getString(0), File(rows.getString(1)), rows.getString(2), rows.getLong(3),
        rows.getInt(4) == 1, rows.getString(5), rows.getInt(6), rows.getInt(7),
      ))
    }
  }

  fun rows(id: String): List<CopyRow> = db.rawQuery("""SELECT COALESCE(s.issue,s.source), s.target, s.state, f.relative
    FROM steps s LEFT JOIN files f ON s.job=f.job AND s.source=f.source WHERE s.job=?
    ORDER BY s.state='done', s.source, f.relative""", arrayOf(id)).use { rows ->
    buildList {
      while (rows.moveToNext()) {
        val relative = rows.getString(3).orEmpty()
        add(CopyRow(rows.getString(0) + relative, rows.getString(1).orEmpty() + relative, rows.getString(2)))
      }
    }
  }

  private fun pending(id: String, rebase: (String) -> String = { it }): List<Step> =
    db.rawQuery("""SELECT source,target,original,parent,replacement,stage,serial,bytes FROM steps
      WHERE job=? AND state IN ('failed','pending') ORDER BY rowid""", arrayOf(id)).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val path = rows.getString(5)
          val partial = if (path == null) null else Partial(File(path), rebase(rows.getString(6)), rows.getLong(7))
          add(Step(File(rows.getString(0)), File(rows.getString(1)), size, rebase(rows.getString(2)),
            rebase(rows.getString(3)), rows.getString(4).takeIf { it.isNotEmpty() }, partial))
        }
      }
    }

  private fun remaining(job: Receipt): List<Step> {
    check(job.folder.available(root))
    val mount = mapping(job)
    return pending(job.id, mount ?: { it }).map { step ->
      if (mount == null || !job.interrupted || step.replace != null) return@map step
      val current = version(step.source) ?: return@map step
      // remounting can reset ctime and expose a different subsecond mtime through fuse.
      val before = step.original.split(':')
      val after = current.split(':')
      if (before.take(3) != after.take(3)) return@map step
      val seconds = after[3].toLong() - before[3].toLong()
      val nanos = (after.getOrNull(5)?.toLong() ?: 0L) - (before.getOrNull(5)?.toLong() ?: 0L)
      if (seconds != 0L || nanos != 0L) {
        // only a partial with a byte-for-byte prefix check can tolerate subsecond drift.
        if (seconds !in -1L..1L || abs(seconds * 1_000_000_000L + nanos) >= 1_000_000_000L) return@map step
        val part = step.partial ?: return@map step
        if (!part.valid(step.target) || !part.file.isFile || part.file.length() == 0L) return@map step
      }
      step.copy(original = current)
    }.filter { step ->
      (!job.interrupted || step.replace == null) && step.source.startsWith(root) && step.target.startsWith(job.folder) &&
        step.ready() && step.target.parentFile?.available(root) == true &&
        !TransferService.inUse(step.source.path) && !TransferService.inUse(step.target.path) &&
        (if (step.replace == null) !step.target.exists()
        else runCatching { Trash.signature(step.target) == step.replace }.getOrDefault(false)) &&
        (step.partial?.let { !it.file.exists() || it.valid(step.target) } != false)
    }
  }

  fun progress(job: Receipt, cancelled: () -> Boolean): Progress {
    val steps = remaining(job)
    val first = steps.first()
    val parts = steps.mapNotNull { it.partial?.file?.path }
    val saved = FileOperations.bytes(parts, cancelled)
    val total = FileOperations.bytes(steps.map { it.source.path }, cancelled)
    check(saved <= total)
    return Progress(file = first.source.name, copied = saved, total = total)
  }

  suspend fun retry(context: Context, job: Receipt): Boolean {
    val plan = withContext(Dispatchers.IO) {
      runCatching {
        check(FileRepository(context).hasStorageAccess() && !job.active && job in list(SettingsStore.get(context).hidden.value))
        val steps = remaining(job).mapIndexed { index, step -> step.copy(root = index) }
        check(steps.isNotEmpty())
        PastePlan(steps, emptyList(), emptySet(), job)
      }.getOrNull()
    } ?: return false
    val clipboard = FileClipboardState(ClipboardMode.Copy, plan.paths)
    return TransferService.enqueue(context, clipboard, job.folder, plan = plan)
  }

  private fun delete(id: String) {
    for (table in listOf("files", "steps", "mounts", "jobs")) {
      db.delete(table, if (table == "jobs") "id=?" else "job=?", arrayOf(id))
    }
  }

  fun clear(context: Context, jobs: List<Receipt>) {
    for (job in jobs) {
      if (job.active) continue
      transaction {
        if (list().none { it.id == job.id && !it.active }) return@transaction
        val entries = runCatching { pending(job.id, mapping(job) ?: { it }) }.getOrElse { pending(job.id) }
        val cleared = entries.all { entry ->
          val part = entry.partial ?: return@all true
          !part.file.exists() || part.valid(entry.target) && Trash.move(context, listOf(part.file.path)) {
            part.valid(entry.target)
          }.isNotEmpty()
        }
        if (cleared) delete(job.id)
      }
    }
  }

  companion object {
    @Volatile private var instance: Receipts? = null
    fun get(context: Context): Receipts = instance ?: synchronized(this) {
      instance ?: Receipts(context.applicationContext).also { instance = it }
    }

    fun verify(context: Context) = context.getSharedPreferences("copy", Context.MODE_PRIVATE).getBoolean("verify", false)
  }
}
