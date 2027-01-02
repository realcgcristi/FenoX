package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.system.Os
import android.system.OsConstants
import androidx.core.database.sqlite.transaction
import androidx.work.*
import com.local.filemanager.transfer.stamp
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class FolderVersion(val id: Long, val path: String, val date: Long, val copies: Boolean, val count: Int, val bytes: Long)
internal data class FileVersion(val folder: String, val date: Long, val copies: Boolean, val bytes: Long)
internal data class RevisionFile(val name: String, val bytes: Long, val stamp: Long, val digest: String)
internal data class RevisionChange(val before: RevisionFile?, val after: RevisionFile?)
internal data class Rotation(val selected: List<FolderVersion>, val expiring: List<FolderVersion>, val paused: Boolean)

internal data class LiveVersion(val source: File, val saved: File?, val row: RevisionFile, val now: RevisionFile?)

internal class Snapshots(private val context: Context) {
  private val repository = FileRepository(context)
  private val vault = File(context.noBackupFilesDir, "versions")
  private val prefs = context.getSharedPreferences("backups", Context.MODE_PRIVATE)

  companion object {
    private val lock = Mutex()
    @Volatile private var opened: SQLiteDatabase? = null
  }

  private fun db() = opened ?: synchronized(lock) {
    opened ?: SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "versions.db"), null).apply {
      enableWriteAheadLogging()
      execSQL("CREATE TABLE IF NOT EXISTS versions(id INTEGER PRIMARY KEY AUTOINCREMENT,folder TEXT,created INTEGER,copies INTEGER)")
      execSQL("CREATE TABLE IF NOT EXISTS entries(version INTEGER,name TEXT,bytes INTEGER,changed INTEGER,digest TEXT,PRIMARY KEY(version,name))")
      execSQL("CREATE INDEX IF NOT EXISTS by_hash ON entries(digest)")
      execSQL("CREATE TABLE IF NOT EXISTS exports(version INTEGER PRIMARY KEY,path TEXT,identity TEXT)")
      opened = this
    }
  }

  fun history(path: String? = null): List<FolderVersion> {
    val where = if (path == null) "" else "WHERE v.folder=?"
    return db().rawQuery("""SELECT v.id,v.folder,v.created,v.copies,COUNT(e.name),COALESCE(SUM(MAX(e.bytes,0)),0)
      FROM versions v LEFT JOIN entries e ON v.id=e.version $where GROUP BY v.id ORDER BY v.id DESC""",
      path?.let { arrayOf(it) }).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(FolderVersion(cursor.getLong(0), cursor.getString(1), cursor.getLong(2),
          cursor.getInt(3) != 0, cursor.getInt(4), cursor.getLong(5)))
      }
    }
  }

  fun timeline(path: String): List<FileVersion> =
    db().rawQuery("""SELECT v.folder,v.created,v.copies,COALESCE(e.bytes,-1) FROM versions v
      LEFT JOIN entries e ON e.version=v.id AND e.name=substr(?,length(v.folder)+2)
      WHERE v.folder=? OR (substr(?,1,length(v.folder)+1)=v.folder||'/' AND e.name IS NOT NULL)""",
      arrayOf(path, path, path)).use { rows ->
      buildList {
        while (rows.moveToNext()) add(FileVersion(rows.getString(0), rows.getLong(1), rows.getInt(2) != 0, rows.getLong(3)))
      }
    }

  fun files(id: Long): List<RevisionFile> =
    db().rawQuery("SELECT name,bytes,changed,digest FROM entries WHERE version=? ORDER BY name COLLATE NOCASE",
      arrayOf(id.toString())).use { rows ->
      buildList { while (rows.moveToNext()) add(RevisionFile(rows.getString(0), rows.getLong(1), rows.getLong(2), rows.getString(3))) }
    }

  fun compare(a: Long, b: Long): List<RevisionChange> {
    val old = files(a).associateBy { it.name }
    val fresh = files(b).associateBy { it.name }
    val added = fresh.filterKeys { it !in old }.toMutableMap()
    val identities = added.values.filter { it.bytes >= 0 }.groupBy { it.digest }
    return buildList {
      for ((key, before) in old) {
        val after = fresh[key]
        if (after == null) {
          val moved = identities[before.digest]?.singleOrNull()?.let { added.remove(it.name) }
          add(RevisionChange(before, moved))
        } else if (before.digest != after.digest || before.bytes != after.bytes || before.bytes >= 0 && before.stamp != after.stamp) {
          add(RevisionChange(before, after))
        }
      }
      added.values.forEach { add(RevisionChange(null, it)) }
    }
  }

  private suspend fun copy(file: File, out: File?): String {
    val task = currentCoroutineContext()
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    val info = Os.lstat(file.path)
    require(OsConstants.S_ISREG(info.st_mode))
    if (out != null) require(out.parentFile!!.usableSpace > info.st_size + 32L * 1024 * 1024)
    file.inputStream().use { input ->
      val opened = Os.fstat(input.fd)
      check(opened.st_dev == info.st_dev && opened.st_ino == info.st_ino)
      out?.outputStream().use { output ->
        var total = 0L
        while (true) {
          task.ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          total += n
          check(total <= info.st_size)
          hash.update(buffer, 0, n)
          output?.write(buffer, 0, n)
        }
        check(total == info.st_size)
        output?.fd?.sync()
      }
    }
    val after = Os.lstat(file.path)
    check(after.stamp() == info.stamp())
    return hash.digest().joinToString("") { "%02x".format(it) }
  }

  private fun purge() {
    val used = db().rawQuery("SELECT DISTINCT digest FROM entries JOIN versions ON version=id WHERE copies=1",null).use { rows ->
      buildSet { while (rows.moveToNext()) add(rows.getString(0)) }
    }
    vault.listFiles()?.forEach { if (it.name !in used) it.delete() }
  }

  private fun valid(folder: File) = folder.isDirectory && folder.canonicalFile == folder && "/." !in folder.path &&
    !Trash.reserved(folder.path) && !FileOperations.staging(folder.path) && folder != repository.root && !folder.startsWith(context.applicationInfo.dataDir)

  fun keep(path: String) = prefs.getInt("keep:$path", 7).coerceIn(1, 90)
  fun target(path: String) = prefs.getString("target:$path", null)?.takeIf {
    val source = prefs.getString("exporter:$path", null) ?: prefs.getString("source:$path", null)
    source == null || stamp(path, true) == source
  }

  fun keep(path: String, count: Int) {
    require(count in 1..90)
    prefs.edit().putInt("keep:$path", count).apply()
  }

  fun extended(path: String) = prefs.getBoolean("extended:$path", false)

  fun extended(path: String, enabled: Boolean) {
    prefs.edit().putBoolean("extended:$path", enabled).apply()
  }

  fun rotation(path: String): Rotation {
    val ids = prefs.getStringSet("auto:$path", null).orEmpty()
    val versions = history(path).filter { it.copies && it.id.toString() in ids }
    val retained = versions.take(keep(path)).toMutableSet()
    if (extended(path)) {
      val zone = ZoneId.systemDefault()
      val dated = versions.associateWith { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() }
      retained += versions.distinctBy { dated.getValue(it).with(java.time.DayOfWeek.MONDAY) }.take(4)
      retained += versions.distinctBy { java.time.YearMonth.from(dated.getValue(it)) }.take(12)
    }
    return Rotation(versions, versions.filterNot { it in retained }, prefs.getBoolean("hold:$path", false))
  }

  suspend fun rotate(path: String, id: Long? = null, approved: Rotation? = null, source: String? = null) = lock.withLock {
    check(daily(path) && (source == null || source == stamp(path, true)))
    if (id != null) {
      val previous = rotation(path).selected.firstOrNull()
      check(history(path).any { it.id == id && it.copies })
      val ids = prefs.getStringSet("auto:$path", null).orEmpty() + id.toString()
      val update = prefs.edit().putStringSet("auto:$path", ids)
      fun count(version: Long) = db().rawQuery("SELECT count(*) FROM entries WHERE version=? AND bytes>=0",
        arrayOf(version.toString())).use { it.moveToFirst(); it.getLong(0) }
      if (previous != null && count(id) * 2 < count(previous.id)) update.putBoolean("hold:$path", true)
      check(update.commit())
    }
    val plan = rotation(path)
    if (approved != null) check(approved == plan)
    else if (plan.paused || id == null) return@withLock
    for (old in plan.expiring) {
      currentCoroutineContext().ensureActive()
      check(daily(path))
      removeLocked(old.id, true)
    }
    val retained = (plan.selected - plan.expiring.toSet()).mapTo(hashSetOf()) { it.id.toString() }
    check(prefs.edit().putStringSet("auto:$path", retained).remove("hold:$path").commit())
  }

  private fun destination(path: String, target: File): String {
    require(target.startsWith(repository.root) && target.isDirectory && target.canonicalFile == target && "/." !in target.path &&
      !target.startsWith(File(path)) && !Trash.reserved(target.path) && !FileOperations.staging(target.path))
    return checkNotNull(com.local.filemanager.transfer.stamp(target.path, true))
  }

  fun target(path: String, folder: String?) {
    val identity = folder?.let { destination(path, File(it)) }
    val source = if (folder != null) checkNotNull(stamp(path, true)) else null
    check(prefs.edit().putString("target:$path", folder).putString("identity:$path", identity)
      .putString("exporter:$path", source).commit())
  }

  fun exported(id: Long): File? = db().rawQuery("SELECT path,identity FROM exports WHERE version=?", arrayOf(id.toString())).use { row ->
    if (!row.moveToFirst()) return@use null
    val file = File(row.getString(0))
    file.takeIf { tagged(file.path)?.stamp() == row.getString(1) }
  }

  private suspend fun publish(folder: File, id: Long, target: File, report: (Int, String) -> Unit) {
    val task = currentCoroutineContext()
    val serial = destination(folder.path, target)
    require(serial == prefs.getString("identity:${folder.path}", null))
    val entries = files(id)
    require(entries.size <= 50000)
    val name = folder.name.take(40) + "-FenoX-" + System.currentTimeMillis() + ".zip"
    val result = Archives.save(target, name) { file ->
      ZipOutputStream(file.outputStream().buffered()).use { zip ->
        zip.setLevel(1)
        val buffer = ByteArray(65536)
        for ((i, row) in entries.withIndex()) {
          task.ensureActive()
          val path = row.name.split('/')
          require(path.size in 1..64 && path.all(FileOperations::isValidName))
          if (i % 50 == 0) report(i, row.name)
          val entry = ZipEntry(if (row.bytes < 0) row.name + "/" else row.name)
          entry.time = row.stamp
          zip.putNextEntry(entry)
          if (row.bytes >= 0) {
            val hash = MessageDigest.getInstance("SHA-256")
            val blob = File(vault, row.digest)
            require(blob.parentFile == vault && blob.length() == row.bytes)
            blob.inputStream().use { input ->
              while (true) {
                task.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
                zip.write(buffer, 0, count)
              }
            }
            check(hash.digest().toHexString() == row.digest)
          }
          zip.closeEntry()
        }
      }
      check(destination(folder.path, target) == serial && this.target(folder.path) == target.path)
      task.ensureActive()
    }
    val identity = Os.lstat(result.path).stamp()
    db().execSQL("INSERT INTO exports VALUES(?,?,?)", arrayOf(id, result.path, identity))
    repository.notifyFilesChanged(listOf(result.path))
  }

  suspend fun current(revision: FolderVersion, row: RevisionFile): LiveVersion = lock.withLock {
    require(row.bytes >= 0 && row.digest.matches(Regex("[a-f0-9]{64}")))
    val folder = File(revision.path)
    val source = File(folder, row.name)
    require(source.startsWith(repository.root) && source.startsWith(folder) && source.canonicalFile == source)
    val latest = if (!source.exists()) null else {
      val stat = checkNotNull(tagged(source.path))
      val digest = copy(source, null)
      check(tagged(source.path)?.stamp() == stat.stamp())
      RevisionFile(row.name, stat.st_size, source.lastModified(), digest)
    }
    val blob = File(vault, row.digest).takeIf {
      revision.copies && latest != null && latest.bytes <= 1048576 && row.bytes <= 1048576 &&
        it.isFile && it.length() == row.bytes && copy(it, null) == row.digest
    }
    LiveVersion(source, blob, row, latest)
  }

  suspend fun capture(folder: File, copies: Boolean, scheduled: Boolean = false, report: (Int, String) -> Unit): Long = lock.withLock {
    require(valid(folder))
    val source = checkNotNull(stamp(folder.path, true))
    if (scheduled) {
      val expected = prefs.getString("source:${folder.path}", null)
      check(daily(folder.path) && (expected == null || expected == source))
    }
    val verified = hashSetOf<String>()
    val database = db()
    val output = if (copies) target(folder.path)?.let(::File) else null
    val task = currentCoroutineContext()
    check(vault.mkdirs() || vault.isDirectory)
    val start = System.currentTimeMillis()
    var total = 0
    var last = 0L
    val queue = ArrayDeque<File>()
    queue.add(folder)
    try {
      database.transaction(exclusive = false) {
        val id = database.compileStatement("INSERT INTO versions(folder,created,copies) VALUES(?,?,?)").use {
          it.bindString(1, folder.path)
          it.bindLong(2, start)
          it.bindLong(3, if (copies) 1L else 0L)
          it.executeInsert()
        }
        database.compileStatement("INSERT INTO entries VALUES(?,?,?,?,?)").use { row ->
          row.bindLong(1, id)
          while (queue.isNotEmpty()) {
            val parent = queue.removeFirst()
            require(valid(parent))
            for (file in checkNotNull(parent.listFiles())) {
              task.ensureActive()
              if (file.name.startsWith('.') || Trash.reserved(file.path) || FileOperations.staging(file.path)) continue
              val stat = Os.lstat(file.path)
              if (OsConstants.S_ISLNK(stat.st_mode)) continue
              require(file.canonicalFile == file)
              val directory = OsConstants.S_ISDIR(stat.st_mode)
              val suffix = file.relativeTo(folder).path
              val now = android.os.SystemClock.elapsedRealtime()
              if (now - last >= 140) { report(total, suffix); last = now }
              val hash = if (directory) {
                queue.add(file)
                ""
              } else {
                val digest = copy(file, null)
                val blob = File(vault, digest)
                if (copies && verified.add(digest) &&
                  (!blob.exists() || blob.length() != stat.st_size || copy(blob, null) != digest)) {
                  val temp = File.createTempFile("pending", ".part", vault)
                  try {
                    require(copy(file, temp) == digest)
                    check(temp.renameTo(blob))
                  } finally { temp.delete() }
                }
                check(!copies || blob.length() == stat.st_size)
                digest
              }
              row.bindString(2, suffix)
              row.bindLong(3, if (directory) -1L else stat.st_size)
              row.bindLong(4, file.lastModified())
              row.bindString(5, hash)
              row.executeInsert()
              total++
            }
          }
        }
        task.ensureActive()
        check(source == stamp(folder.path, true))
        if (scheduled) {
          check(daily(folder.path))
          check(database.rawQuery("SELECT 1 FROM entries WHERE version=? AND bytes>=0 LIMIT 1",
            arrayOf(id.toString())).use { it.moveToFirst() })
        }
        if (output != null) publish(folder, id, output, report)
        id
      }
    } finally { purge() }
  }

  suspend fun remove(id: Long) = lock.withLock { removeLocked(id, false) }

  private fun removeLocked(id: Long, expired: Boolean) {
    val database = db()
    if (expired) exported(id)?.let { file ->
      check(Trash.move(context, listOf(file.path)) { exported(id) == file }.size == 1)
    }
    database.transaction {
      database.delete("exports", "version=?", arrayOf(id.toString()))
      database.delete("entries", "version=?", arrayOf(id.toString()))
      database.delete("versions", "id=?", arrayOf(id.toString()))
    }
    purge()
  }

  suspend fun restore(revision: FolderVersion, row: RevisionFile): File = lock.withLock {
    require(revision.copies && row.bytes >= 0 && row.digest.matches(Regex("[a-f0-9]{64}")))
    val parent = File(revision.path)
    if (!parent.exists() && parent.parentFile?.isDirectory == true && parent.canonicalFile == parent) require(parent.mkdir())
    require(valid(parent))
    val original = File(parent, row.name)
    require(original.canonicalFile == original && original.startsWith(parent))
    val dir = checkNotNull(original.parentFile)
    if (!dir.exists()) require(dir.mkdirs())
    require(valid(dir))
    val out = FileOperations.uniqueDestination(dir, original.name, false)
    val temp = File.createTempFile(".fenox-", ".part", dir)
    try {
      check(copy(File(vault, row.digest), temp) == row.digest)
      currentCoroutineContext().ensureActive()
      temp.setLastModified(row.stamp)
      Trash.transfer(temp, out, false) { dir.canonicalFile == dir && temp.length() == row.bytes }
      FileRepository(context).notifyFilesChanged(listOf(out.path))
      out
    } finally { temp.delete() }
  }

  fun daily(folder: String): Boolean {
    if (!prefs.getBoolean(folder, false)) return false
    val source = prefs.getString("source:$folder", null) ?: return false
    return stamp(folder, true) == source
  }

  fun paused(folder: String) = prefs.getBoolean(folder, false) && !daily(folder)

  suspend fun schedule(folder: String, enabled: Boolean) = lock.withLock {
    val name = "versions:" + java.util.UUID.nameUUIDFromBytes(folder.toByteArray())
    val work = WorkManager.getInstance(context)
    val identity = if (enabled) checkNotNull(stamp(folder, true)) else null
    if (enabled) {
      val request = PeriodicWorkRequestBuilder<VersionWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(1, TimeUnit.DAYS)
        .setInputData(workDataOf("path" to folder))
        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()).build()
      work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request).result.get()
    } else work.cancelUniqueWork(name).result.get()
    val update = prefs.edit().putBoolean(folder, enabled)
    if (enabled) {
      val previous = prefs.getString("source:$folder", null)
      if (previous != identity) {
        update.remove("auto:$folder").remove("hold:$folder")
        val exporter = prefs.getString("exporter:$folder", null)
        if (exporter != identity && (previous != null || exporter != null))
          update.remove("target:$folder").remove("identity:$folder").remove("exporter:$folder")
      }
      update.putString("source:$folder", identity)
    }
    check(update.commit())
  }
}

class VersionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val path = inputData.getString("path") ?: return@withContext Result.failure()
    val versions = Snapshots(applicationContext)
    if (!versions.daily(path)) return@withContext if (versions.paused(path)) Result.failure() else Result.success()
    try {
      val source = checkNotNull(stamp(path, true))
      val id = versions.capture(File(path), true, scheduled = true) { _, _ -> }
      check(source == stamp(path, true) && versions.daily(path))
      versions.rotate(path, id, source = source)
      Result.success()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { if (runAttemptCount < 2) Result.retry() else Result.failure() }
  }
}
