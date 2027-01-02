package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import android.provider.Settings
import com.local.filemanager.data.conceals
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
  val moving: Boolean,
  val replacements: Int,
  val priority: Long,
  val staged: Boolean,
) {
  val scheduled get() = owner == "scheduled"
  val active get() = owner == process || scheduled
  val cancelled get() = owner == "cancelled"
  val interrupted get() = owner.isNotEmpty() && !active && !cancelled && remaining > 0
  val review get() = moving || replacements > 0
}

internal class CopyRow(
  val source: String, val target: String, val state: String, val root: String,
  val reason: String?, val replacement: Boolean, val backup: Trash.Backup?,
)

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
    execSQL("CREATE INDEX IF NOT EXISTS steps_source ON steps(source,job)")
    execSQL("CREATE INDEX IF NOT EXISTS steps_target ON steps(target,job)")
    if (version < 1) {
      beginTransactionNonExclusive()
      try {
        execSQL("ALTER TABLE jobs ADD COLUMN moving INTEGER NOT NULL DEFAULT 0")
        execSQL("ALTER TABLE jobs ADD COLUMN priority INTEGER NOT NULL DEFAULT 0")
        for (field in listOf("reason", "backup", "signature", "media", "landed", "snapshot")) {
          execSQL("ALTER TABLE steps ADD COLUMN $field TEXT")
        }
        version = 1
        setTransactionSuccessful()
      } finally {
        endTransaction()
      }
    }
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

  fun start(id: String, folder: File, identity: String, plan: PastePlan, verify: Boolean, moving: Boolean,
    queued: Long, scheduled: Boolean = false) = transaction {
    val retry = plan.retry
    if (retry != null) {
      check((!retry.active || retry.scheduled) && retry.moving == moving && retry in list())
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
      db.execSQL("INSERT INTO jobs(id,folder,directoryId,time,verify,owner,moving) VALUES (?,?,?,?,?,?,?)",
        arrayOf(id, folder.path, identity, queued, if (verify) 1 else 0, if (scheduled) "scheduled" else process,
          if (moving) 1 else 0))
      db.compileStatement("INSERT INTO steps(job,source,target,original,parent,replacement,media,snapshot) VALUES (?,?,?,?,?,?,?,?)").use { insert ->
        for (step in plan.entries) {
          insert.bindString(1, id)
          insert.bindString(2, step.source.path)
          insert.bindString(3, step.target.path)
          insert.bindString(4, step.original)
          insert.bindString(5, step.parent)
          insert.bindString(6, step.replace.orEmpty())
          if (step.media == null) insert.bindNull(7) else insert.bindString(7, step.media.source.path)
          if (step.snapshot == null) insert.bindNull(8) else insert.bindString(8, step.snapshot)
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

  fun prioritize(id: String, last: Boolean) {
    val now = System.currentTimeMillis()
    db.execSQL("UPDATE jobs SET priority=? WHERE id=? AND owner=?", arrayOf<Any>(if (last) -now else now, id, process))
  }

  fun planned(job: Receipt): PastePlan {
    check(job.scheduled && !job.review)
    val steps = remaining(job)
    check(steps.isNotEmpty() && steps.size == job.remaining)
    return PastePlan(steps, emptyList(), emptySet(), job)
  }

  fun unschedule(id: String, failed: Boolean) = transaction {
    if (list().none { it.id == id && it.scheduled }) return@transaction
    if (failed) db.execSQL("UPDATE jobs SET owner='' WHERE id=?", arrayOf(id))
    else delete(id)
  }

  fun checkedCopies(folder: File): Map<String, String> {
    val prefix = folder.path + "/"
    return db.rawQuery("""SELECT s.source,s.target,s.original,s.landed FROM steps s JOIN jobs j ON s.job=j.id
      WHERE j.moving=0 AND j.verify=1 AND s.state='done' AND s.landed IS NOT NULL
      AND (s.source=? OR substr(s.source,1,length(?))=?) ORDER BY j.time""", arrayOf(folder.path, prefix, prefix)).use { rows ->
      buildMap {
        while (rows.moveToNext()) {
          val target = File(rows.getString(1))
          if (target.isFile && version(target) == rows.getString(3))
            put(rows.getString(0), rows.getString(2))
        }
      }
    }
  }

  fun backups(): Set<String> = db.rawQuery(
    "SELECT backup FROM steps WHERE backup IS NOT NULL AND state!='done'", null,
  ).use { rows -> buildSet { while (rows.moveToNext()) add(rows.getString(0)) } }

  fun saved(id: String, source: File, backup: Trash.Backup) {
    db.execSQL("UPDATE steps SET backup=?,signature=? WHERE job=? AND source=?",
      arrayOf(backup.id, backup.signature, id, source.path))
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
    db.execSQL("UPDATE steps SET stage=?, serial=?, bytes=0, state='pending', issue=NULL, reason=NULL WHERE job=? AND source=?",
      arrayOf(file.path, checkNotNull(stamp(file.path, true)), id, source.path))
  }

  fun flush(id: String, source: File, offset: Long) {
    db.execSQL("UPDATE steps SET bytes=? WHERE job=? AND source=?", arrayOf(offset, id, source.path))
  }

  fun done(id: String, source: File, target: File, files: List<String>) = transaction {
    db.compileStatement("INSERT INTO files VALUES (?,?,?)").use { insert ->
      insert.bindString(1, id)
      insert.bindString(2, source.path)
      for (relative in files) {
        insert.bindString(3, relative)
        insert.executeInsert()
      }
    }
    db.execSQL("UPDATE steps SET state='done', stage=NULL, serial=NULL, issue=NULL, reason=NULL, landed=? WHERE job=? AND source=?",
      arrayOf(version(target), id, source.path))
  }

  fun finish(id: String, failed: Map<String, Pair<String, String>> = emptyMap(), interrupted: Boolean = false, cancelled: Boolean = false) = transaction {
    for ((source, problem) in failed) {
      db.execSQL("UPDATE steps SET state='failed', issue=?, reason=? WHERE job=? AND source=? AND state!='done'",
        arrayOf(problem.first, problem.second, id, source))
    }
    val owner = when {
      interrupted -> "interrupted"
      cancelled -> "cancelled"
      else -> ""
    }
    db.execSQL("UPDATE jobs SET owner=? WHERE id=?", arrayOf(owner, id))
  }

  fun list(hidden: Boolean = true): List<Receipt> = db.rawQuery("""SELECT j.id, j.folder, j.directoryId, j.time, j.verify, j.owner,
      SUM(s.state='done'), SUM(s.state IN ('failed','pending')), j.moving,
      SUM(s.state IN ('failed','pending') AND COALESCE(s.replacement,'')!=''), j.priority, MAX(s.stage IS NOT NULL)
      FROM jobs j JOIN steps s ON j.id=s.job GROUP BY j.id
      HAVING ?='1' OR MAX(instr(s.source,'/.') + instr(COALESCE(s.target,''),'/.'))=0
      ORDER BY j.time DESC""", arrayOf(if (hidden) "1" else "0")).use { rows ->
    buildList {
      while (rows.moveToNext()) add(Receipt(
        rows.getString(0), File(rows.getString(1)), rows.getString(2), rows.getLong(3),
        rows.getInt(4) == 1, rows.getString(5), rows.getInt(6), rows.getInt(7),
        rows.getInt(8) != 0, rows.getInt(9), rows.getLong(10), rows.getInt(11) != 0,
      ))
    }
  }

  fun visible(settings: SettingsStore, hidden: Boolean): List<Receipt> {
    if (!settings.recording) return emptyList()
    val restricted = hashSetOf<String>()
    if (settings.omissions.value.isNotEmpty()) {
      db.rawQuery("SELECT job,source,target,issue FROM steps", null).use { rows ->
        while (rows.moveToNext()) {
          if ((1..3).any { !rows.isNull(it) && settings.conceals(File(rows.getString(it))) }) restricted.add(rows.getString(0))
        }
      }
    }
    if (!hidden) db.rawQuery("SELECT DISTINCT job FROM files WHERE instr(relative,'/.')>0", null).use { rows ->
      while (rows.moveToNext()) restricted.add(rows.getString(0))
    }
    return list(hidden).filter { it.id !in restricted && !settings.omitted(it.folder.path) }
  }

  fun changed(job: Receipt): Boolean = db.rawQuery(
    "SELECT source,original FROM steps WHERE job=? AND state IN ('pending','failed')", arrayOf(job.id),
  ).use { rows ->
    while (rows.moveToNext()) if (version(File(rows.getString(0))) != rows.getString(1)) return@use true
    false
  }

  internal data class Match(val time: Long, val moving: Boolean, val source: String, val target: String)

  fun matches(path: String, limit: Int, accept: (Match) -> Boolean): List<Match> {
    val roots = generateSequence(File(path)) { it.parentFile }.map { it.path }.toList()
    val marks = roots.joinToString(",") { "?" }
    val query = """SELECT j.time, j.moving, s.source, s.target, j.id
      FROM steps s JOIN jobs j ON s.job = j.id
      WHERE s.state = 'done' AND (s.source IN ($marks) OR s.target IN ($marks))
      ORDER BY j.time DESC"""
    return db.rawQuery(query, (roots + roots).toTypedArray()).use { rows ->
      buildList {
        while (size < limit && rows.moveToNext()) {
          val from = rows.getString(2)
          val to = rows.getString(3) ?: continue
          val relative = path.removePrefix(if (from in roots) from else to)
          val exists = relative.isEmpty() || db.rawQuery(
            "SELECT 1 FROM files WHERE job=? AND source=? AND relative=?", arrayOf(rows.getString(4), from, relative)
          ).use { it.moveToFirst() }
          if (exists) {
            val row = Match(rows.getLong(0), rows.getInt(1) != 0, from + relative, to + relative)
            if (accept(row)) add(row)
          }
        }
      }
    }
  }

  fun rows(id: String): List<CopyRow> = db.rawQuery("""SELECT COALESCE(s.issue,s.source), s.target, s.state, f.relative,
    s.source, s.reason, s.replacement, s.backup, s.signature
    FROM steps s LEFT JOIN files f ON s.job=f.job AND s.source=f.source WHERE s.job=?
    ORDER BY s.state='done', s.source, f.relative""", arrayOf(id)).use { rows ->
    buildList {
      while (rows.moveToNext()) {
        val relative = rows.getString(3).orEmpty()
        val target = rows.getString(1).orEmpty() + relative
        val backup = if (!rows.isNull(7) && rows.getString(2) != "done" && !File(target).exists()) {
          Trash.Backup(rows.getString(7), rows.getString(8))
        } else null
        add(CopyRow(rows.getString(0) + relative, target, rows.getString(2), rows.getString(4),
          rows.getString(5), !rows.getString(6).isNullOrEmpty(), backup))
      }
    }
  }

  private fun pending(id: String, rebase: (String) -> String = { it }): List<Step> =
    db.rawQuery("""SELECT s.source,s.target,s.original,s.parent,s.replacement,s.stage,s.serial,s.bytes,
      s.media,m.state,m.target,m.landed,s.snapshot FROM steps s
      LEFT JOIN steps m ON m.job=s.job AND m.source=s.media
      WHERE s.job=? AND s.state IN ('failed','pending') ORDER BY s.rowid""", arrayOf(id)).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          val path = rows.getString(5)
          val partial = if (path == null) null else Partial(File(path), rebase(rows.getString(6)), rows.getLong(7))
          val done = rows.getString(9) == "done"
          val proof = if (done) File(rows.getString(10)) to rows.getString(11).orEmpty() else null
          add(Step(File(rows.getString(0)), File(rows.getString(1)), size, rebase(rows.getString(2)),
            rebase(rows.getString(3)), rows.getString(4).takeIf { it.isNotEmpty() }, partial,
            dependency = if (done) null else rows.getString(8), proof = proof, snapshot = rows.getString(12)))
        }
      }
    }

  private fun remaining(job: Receipt, item: String? = null): List<Step> {
    check(job.folder.available(root))
    val mount = mapping(job)
    val candidates = pending(job.id, mount ?: { it }).filter { item == null || item == it.source.path }.map { step ->
      if (mount == null || !job.interrupted || job.moving || step.replace != null) return@map step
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
      step.source.startsWith(root) && step.target.startsWith(job.folder) &&
        step.ready() && step.target.parentFile?.available(root) == true &&
        !TransferService.inUse(step.source.path) && !TransferService.inUse(step.target.path) &&
        (step.snapshot == null || runCatching { Trash.signature(step.source) == step.snapshot }.getOrDefault(false)) &&
        (if (step.replace == null) !step.target.exists()
        else runCatching { Trash.signature(step.target) == step.replace }.getOrDefault(false)) &&
        (step.partial?.let { !it.file.exists() || it.valid(step.target) } != false)
    }
    val ready = linkedMapOf<String, Step>()
    for (step in candidates) {
      val parent = step.dependency?.let(ready::get)
      if (step.dependency != null && parent == null) continue
      ready[step.source.path] = step.copy(root = ready.size, media = parent)
    }
    return ready.values.toList()
  }

  suspend fun preview(context: Context, job: Receipt): Boolean {
    val paths = withContext(Dispatchers.IO) {
      runCatching {
        val settings = SettingsStore.get(context)
        check(!job.active && !job.review && !job.staged && job in list(settings.hidden.value))
        check(job.folder.available(root) && !settings.omitted(job.folder.path))
        val mount = checkNotNull(mapping(job))
        val steps = pending(job.id, mount)
        check(steps.isNotEmpty() && steps.any { it.snapshot != null })
        steps.map { step ->
          check(step.source.startsWith(root) && step.source.canonicalFile == step.source &&
            step.source.exists() && !settings.omitted(step.source.path) && step.target.parentFile == job.folder)
          step.source.path
        }
      }.getOrNull()
    } ?: return false
    return Paste.request(context, FileClipboardState(ClipboardMode.Copy, paths), job.folder, simulate = true) != null
  }

  fun progress(job: Receipt, cancelled: () -> Boolean): Progress {
    val steps = remaining(job)
    val first = steps.first()
    val parts = steps.mapNotNull { it.partial?.file?.path }
    val saved = FileOperations.bytes(parts, cancelled)
    val total = if (job.moving) 0L else FileOperations.bytes(steps.map { it.source.path }, cancelled)
    check(saved <= total)
    return Progress(file = first.source.name, copied = saved, total = total)
  }

  suspend fun retry(context: Context, job: Receipt, item: String? = null): Boolean {
    val plan = withContext(Dispatchers.IO) {
      runCatching {
        val settings = SettingsStore.get(context)
        check(FileRepository(context).hasStorageAccess() && !job.active && job in visible(settings, settings.hidden.value))
        val steps = remaining(job, item)
        check(steps.isNotEmpty())
        if (item == null && steps.size != job.remaining && !job.review && !job.staged && mapping(job) != null)
          check(pending(job.id).none { it.snapshot != null })
        PastePlan(steps, emptyList(), emptySet(), job).apply {
          budget = Volume(job.folder).measure(steps, job.moving) { false }
        }
      }.getOrNull()
    } ?: return false
    val clipboard = FileClipboardState(if (job.moving) ClipboardMode.Cut else ClipboardMode.Copy, plan.paths)
    return TransferService.enqueue(context, clipboard, job.folder, plan = plan)
  }

  fun restore(context: Context, job: Receipt, row: CopyRow): Boolean = synchronized(Trash) {
    runCatching {
      val backup = checkNotNull(row.backup)
      check(!job.active && job in list(SettingsStore.get(context).hidden.value))
      val step = pending(job.id).single { it.source.path == row.root }
      check(!step.target.exists() && step.target.path == row.target && !TransferService.inUse(row.target))
      check(stamp(checkNotNull(step.target.parent), true) == step.parent)
      val original = Trash.list().single { it.id == backup.id && it.path == row.target }
      check(Trash.backup(original) == backup)
      val saved = checkNotNull(Trash.restore(context, original))
      FileRepository(context).notifyFilesChanged(listOf(saved.path))
      TransferService.changed()
      true
    }.getOrDefault(false)
  }

  private fun delete(id: String) {
    for (table in listOf("files", "steps", "mounts", "jobs")) {
      db.delete(table, if (table == "jobs") "id=?" else "job=?", arrayOf(id))
    }
  }

  fun clear(context: Context, jobs: List<Receipt>) {
    for (job in jobs) {
      if (job.active) continue
      synchronized(Trash) {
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
  }

  companion object {
    @Volatile private var instance: Receipts? = null
    fun get(context: Context): Receipts = instance ?: synchronized(this) {
      instance ?: Receipts(context.applicationContext).also { instance = it }
    }

    fun verify(context: Context) = context.getSharedPreferences("copy", Context.MODE_PRIVATE).getBoolean("verify", false)
  }
}
