package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.browser.available
import java.io.File
import java.util.UUID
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

internal class Partial(val file: File, private val identity: String, private val offset: Long) {
  fun valid(target: File): Boolean = runCatching {
    file.parentFile == target.parentFile && file.name.matches(Regex("""\.fenox-[0-9a-f-]{36}\.part""")) &&
      stamp(file.path, true) == identity && file.canonicalFile == file && file.length() >= offset
  }.getOrDefault(false)
}

internal class Receipts private constructor(context: Context) {
  private val db = SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "copies-v2.db"), null).apply {
    enableWriteAheadLogging()
    execSQL("""CREATE TABLE IF NOT EXISTS jobs (
      id TEXT PRIMARY KEY, folder TEXT, directoryId TEXT, time INTEGER, verify INTEGER, owner TEXT)""")
    execSQL("""CREATE TABLE IF NOT EXISTS steps (
      job TEXT, source TEXT, target TEXT, original TEXT, parent TEXT, replacement TEXT,
      state TEXT DEFAULT 'pending', stage TEXT, serial TEXT, bytes INTEGER DEFAULT 0, issue TEXT,
      PRIMARY KEY(job,source))""")
    execSQL("CREATE TABLE IF NOT EXISTS files (job TEXT, source TEXT, relative TEXT, PRIMARY KEY(job,source,relative))")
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
    if (plan.retry != null) {
      check(list().any { it.id == id && !it.active && it.directoryId == identity })
      db.execSQL("UPDATE jobs SET owner = ? WHERE id = ?", arrayOf(process, id))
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

  fun finish(id: String, failed: Map<String, String> = emptyMap()) = transaction {
    for ((source, problem) in failed) {
      db.execSQL("UPDATE steps SET state='failed', issue=? WHERE job=? AND source=? AND state!='done'",
        arrayOf(problem, id, source))
    }
    db.execSQL("UPDATE jobs SET owner='' WHERE id=?", arrayOf(id))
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

  private fun pending(id: String): List<Step> =
    db.rawQuery("""SELECT source,target,original,parent,replacement,stage,serial,bytes FROM steps
      WHERE job=? AND state IN ('failed','pending') ORDER BY rowid""", arrayOf(id)).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val path = rows.getString(5)
          val partial = if (path == null) null else Partial(File(path), rows.getString(6), rows.getLong(7))
          add(Step(File(rows.getString(0)), File(rows.getString(1)), size, rows.getString(2),
            rows.getString(3), rows.getString(4).takeIf { it.isNotEmpty() }, partial))
        }
      }
    }

  suspend fun retry(context: Context, job: Receipt): Boolean {
    val plan = withContext(Dispatchers.IO) {
      runCatching {
        val repository = FileRepository(context)
        check(repository.hasStorageAccess() && job.folder.available(repository.root))
        check(stamp(job.folder.path, true) == job.directoryId)
        val steps = pending(job.id).filter { step ->
          step.ready() && step.target.parentFile?.available(repository.root) == true &&
            !TransferService.inUse(step.source.path) && !TransferService.inUse(step.target.path) &&
            (if (step.replace == null) !step.target.exists()
            else runCatching { Trash.signature(step.target) == step.replace }.getOrDefault(false)) &&
            (step.partial?.let { !it.file.exists() || it.valid(step.target) } != false)
        }.mapIndexed { index, step -> step.copy(root = index) }
        check(steps.isNotEmpty())
        PastePlan(steps, emptyList(), emptySet(), job)
      }.getOrNull()
    } ?: return false
    val clipboard = FileClipboardState(ClipboardMode.Copy, plan.paths)
    return TransferService.enqueue(context, clipboard, job.folder, plan = plan)
  }

  private fun delete(id: String) {
    for (table in listOf("files", "steps", "jobs")) {
      db.delete(table, if (table == "jobs") "id=?" else "job=?", arrayOf(id))
    }
  }

  fun clear(context: Context, jobs: List<Receipt>) {
    for (job in jobs) {
      if (job.active) continue
      transaction {
        if (list().none { it.id == job.id && !it.active }) return@transaction
        val cleared = pending(job.id).all { entry ->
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
