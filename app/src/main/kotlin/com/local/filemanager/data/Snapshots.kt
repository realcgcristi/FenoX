package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.system.Os
import android.system.OsConstants
import androidx.core.database.sqlite.transaction
import androidx.work.*
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class FolderVersion(val id: Long, val path: String, val date: Long, val copies: Boolean, val count: Int, val bytes: Long)
internal data class RevisionFile(val name: String, val bytes: Long, val stamp: Long, val digest: String)
internal data class RevisionChange(val before: RevisionFile?, val after: RevisionFile?)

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
    check(after.st_size == info.st_size && after.st_mtime == info.st_mtime && after.st_ino == info.st_ino)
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

  suspend fun capture(folder: File, copies: Boolean, report: (Int, String) -> Unit): Long = lock.withLock {
    require(valid(folder))
    val database = db()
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
                if (copies && !blob.exists()) {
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
        id
      }
    } finally { purge() }
  }

  suspend fun remove(id: Long) = lock.withLock {
    val database = db()
    database.transaction {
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

  fun daily(folder: String) = prefs.getBoolean(folder, false)
  fun schedule(folder: String, enabled: Boolean) {
    val name = "versions:" + java.util.UUID.nameUUIDFromBytes(folder.toByteArray())
    val work = WorkManager.getInstance(context)
    if (enabled) {
      val request = PeriodicWorkRequestBuilder<VersionWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(1, TimeUnit.DAYS)
        .setInputData(workDataOf("path" to folder))
        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()).build()
      work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request).result.get()
    } else work.cancelUniqueWork(name).result.get()
    check(prefs.edit().putBoolean(folder,enabled).commit())
  }
}

class VersionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val path = inputData.getString("path") ?: return@withContext Result.failure()
    val versions = Snapshots(applicationContext)
    if (!versions.daily(path)) return@withContext Result.success()
    try {
      val id = versions.capture(File(path),true) { _,_ -> }
      val prefs = applicationContext.getSharedPreferences("backups", Context.MODE_PRIVATE)
      val ids = (prefs.getStringSet("auto:$path", null).orEmpty().mapNotNull { it.toLongOrNull() } + id).sortedDescending()
      for (old in ids.drop(7)) versions.remove(old)
      prefs.edit().putStringSet("auto:$path", ids.take(7).map { it.toString() }.toSet()).apply()
      Result.success()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { if (runAttemptCount < 2) Result.retry() else Result.failure() }
  }
}
