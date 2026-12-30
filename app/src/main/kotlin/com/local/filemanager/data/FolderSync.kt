package com.local.filemanager.data

import android.os.Environment
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import java.io.File
import java.io.FileDescriptor
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SyncFile(
  val file: File,
  val folder: Boolean,
  val bytes: Long,
  val modified: Long,
  val device: Long,
  val inode: Long,
  val changed: Long,
) {
  var digest: ByteArray? = null
  fun owns(stat: StructStat) = stat.st_dev == device && stat.st_ino == inode
}

internal class SyncChange(
  val path: String,
  val forward: Boolean,
  val source: SyncFile,
  val previous: SyncFile?,
  val parent: SyncFile?,
  val conflict: Boolean,
)

internal class SyncPlan(val changes: List<SyncChange>, val skipped: Int)

internal class FolderSync(
  private val first: File,
  private val second: File,
  private val hidden: Boolean,
  private val busy: (String) -> Boolean,
) {
  private val root = Environment.getExternalStorageDirectory()
  private val buffer = ByteArray(128 * 1024)
  private val storage = Os.lstat(root.path).st_dev
  private val excluded = listOf(File(root, "Android/data"), File(root, "Android/obb"))

  private fun inspect(file: File): SyncFile {
    check(file.startsWith(root) && file.canonicalFile == file)
    check(!Trash.reserved(file.path) && !FileOperations.staging(file.path) && !busy(file.path))
    check(excluded.none { file.path.equals(it.path, true) || file.path.startsWith(it.path + "/", true) })
    val stat = Os.lstat(file.path)
    val folder = OsConstants.S_ISDIR(stat.st_mode)
    check(stat.st_dev == storage && (folder || OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L))
    return SyncFile(file, folder, if (folder) 0 else stat.st_size, file.lastModified(), stat.st_dev, stat.st_ino, stat.st_ctime)
  }

  private fun verify(expected: SyncFile) {
    val now = inspect(expected.file)
    check(if (expected.folder) now.folder && now.inode == expected.inode else now == expected)
  }

  private suspend fun read(item: SyncFile, output: FileDescriptor? = null): ByteArray {
    val job = currentCoroutineContext()
    verify(item)
    val digest = MessageDigest.getInstance("SHA-256")
    val input = Os.open(item.file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0)
    try {
      check(item.owns(Os.fstat(input)))
      var remaining = item.bytes
      while (remaining > 0) {
        job.ensureActive()
        val count = Os.read(input, buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        check(count > 0)
        digest.update(buffer, 0, count)
        if (output != null) {
          var offset = 0
          while (offset < count) {
            val written = Os.write(output, buffer, offset, count - offset)
            check(written > 0)
            offset += written
          }
        }
        remaining -= count
      }
    } finally {
      Os.close(input)
    }
    verify(item)
    return digest.digest()
  }

  private class Pairing(val path: String, val a: SyncFile?, val b: SyncFile?)

  suspend fun compare(progress: (Int) -> Unit): SyncPlan {
    val job = currentCoroutineContext()
    val a = inspect(first)
    val b = inspect(second)
    check(a.folder && b.folder && a.inode != b.inode)
    check(!first.path.startsWith(second.path + "/", true) && !second.path.startsWith(first.path + "/", true))
    val pending = ArrayDeque<Pairing>()
    pending.addLast(Pairing("", a, b))
    val changes = ArrayList<SyncChange>()
    var skipped = 0
    var visited = 0
    var next = 0L

    fun names(folder: SyncFile?): Set<String> {
      if (folder == null) return emptySet()
      verify(folder)
      return checkNotNull(folder.file.list()).filterTo(HashSet()) {
        (hidden || !it.startsWith('.')) && !it.startsWith(".fenox-sync-")
      }
    }

    while (pending.isNotEmpty()) {
      job.ensureActive()
      val pair = pending.removeFirst()
      val left: Set<String>
      val right: Set<String>
      try {
        left = names(pair.a)
        right = names(pair.b)
      } catch (_: Exception) {
        skipped++
        continue
      }
      for (name in (left + right).sorted()) {
        job.ensureActive()
        visited++
        if (SystemClock.elapsedRealtime() >= next) {
          progress(visited)
          next = SystemClock.elapsedRealtime() + 200L
        }
        val path = pair.path + name
        try {
          val x = if (name in left) inspect(File(first, path)) else null
          val y = if (name in right) inspect(File(second, path)) else null
          if (x != null && !x.folder) x.digest = read(x)
          if (y != null && !y.folder) y.digest = read(y)
          if (x != null && y != null && !x.folder && !y.folder && x.digest.contentEquals(y.digest)) continue
          if (x?.folder != false && y?.folder != false) {
            pending.addLast(Pairing("$path/", x, y))
            if (x != null && y != null) continue
          }
          val conflict = x != null && y != null && (x.folder != y.folder || x.modified == y.modified)
          val forward = y == null || x != null && x.modified > y.modified
          changes += if (forward) SyncChange(path, true, checkNotNull(x), y, pair.b, conflict)
          else SyncChange(path, false, checkNotNull(y), x, pair.a, conflict)
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          skipped++
        }
      }
    }
    return SyncPlan(changes, skipped)
  }

  private suspend fun copy(change: SyncChange, target: File, parent: SyncFile) {
    val source = change.source
    val temp = File(parent.file, ".fenox-sync-${UUID.randomUUID()}")
    val flags = OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW
    val mode = OsConstants.S_IRUSR or OsConstants.S_IWUSR
    val descriptor = Os.open(temp.path, flags, mode)
    var reservation: StructStat? = null
    var staged: StructStat? = null
    try {
      try {
        staged = Os.fstat(descriptor)
        check(read(source, descriptor).contentEquals(source.digest))
        Os.fsync(descriptor)
      } finally {
        Os.close(descriptor)
      }
      verify(parent)
      check(inspect(temp).owns(checkNotNull(staged)))
      check(temp.setLastModified(source.modified))
      val ready = inspect(temp)
      check(ready.bytes == source.bytes && ready.owns(checkNotNull(staged)))
      val old = change.previous
      val expected = if (old != null) {
        check(old.file == target && old.modified < source.modified && read(old).contentEquals(old.digest))
        old
      } else {
        val fd = Os.open(target.path, flags, mode)
        try {
          reservation = Os.fstat(fd)
        } finally {
          Os.close(fd)
        }
        inspect(target).also { check(it.bytes == 0L && it.owns(checkNotNull(reservation))) }
      }
      verify(source)
      verify(parent)
      verify(ready)
      verify(expected)
      currentCoroutineContext().ensureActive()
      Os.rename(temp.path, target.path)
      reservation = null
      staged = null
    } finally {
      reservation?.let { id ->
        runCatching {
          val stat = Os.lstat(target.path)
          if (target.canonicalFile == target && stat.st_ino == id.st_ino && stat.st_size == 0L) target.delete()
        }
      }
      staged?.let { id ->
        runCatching {
          if (temp.canonicalFile == temp && id.st_ino == Os.lstat(temp.path).st_ino) temp.delete()
        }
      }
    }
  }

  suspend fun apply(
    selected: List<SyncChange>,
    repository: FileRepository,
    progress: (Int, String) -> Unit,
  ): Int {
    val job = currentCoroutineContext()
    val created = LinkedHashMap<File, SyncFile>()
    val changed = ArrayList<String>()
    var skipped = 0
    try {
      for ((index, change) in selected.withIndex()) {
        job.ensureActive()
        progress(index + 1, change.path)
        val source = change.source
        val target = File(if (change.forward) second else first, change.path)
        try {
          check(!change.conflict)
          val parent = change.parent ?: checkNotNull(created[target.parentFile])
          check(parent.file == target.parentFile && target.canonicalFile == target)
          verify(parent)
          verify(source)
          check(!busy(target.path) && !FileOperations.staging(target.path) && !Trash.reserved(target.path))
          if (source.folder) {
            check(change.previous == null && target.mkdir())
            created[target] = inspect(target)
          } else copy(change, target, parent)
          changed += target.path
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          skipped++
        }
      }
      for (change in selected.asReversed()) {
        job.ensureActive()
        if (!change.source.folder) continue
        val target = File(if (change.forward) second else first, change.path)
        val directory = created[target] ?: continue
        runCatching { verify(directory); target.setLastModified(change.source.modified) }
      }
    } finally {
      if (changed.isNotEmpty()) repository.notifyFilesChanged(changed)
    }
    return skipped
  }
}
