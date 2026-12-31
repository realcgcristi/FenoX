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
  val known: Boolean = false,
  val independent: Boolean = false,
)

internal class SyncPlan(
  val changes: List<SyncChange>, val skipped: Int,
  val matches: MutableMap<String, String>, val size: Long,
) {
  fun projected(rows: List<SyncChange>) =
    size + rows.sumOf { if (it.forward) it.source.bytes - (it.previous?.bytes ?: 0L) else 0L }
}

internal class FolderSync(
  private val first: File,
  private val second: File,
  private val hidden: Boolean,
  private val busy: (String) -> Boolean,
  private val baseline: Map<String, String> = emptyMap(),
  exclusions: String = "",
) {
  private val root = Environment.getExternalStorageDirectory()
  private val buffer = ByteArray(128 * 1024)
  private val storage = Os.lstat(root.path).st_dev
  private val excluded = listOf(File(root, "Android/data"), File(root, "Android/obb"))
  private val patterns = exclusions.lineSequence().map {
    it.trim().removePrefix("./").trimEnd('/').removeSuffix("/**")
  }.filter { it.isNotEmpty() }.distinct().toList()

  private fun match(pattern: String, path: String): Boolean {
    var star = -1
    var retry = 0
    var p = 0
    var i = 0
    while (i < path.length) {
      when {
        p < pattern.length && pattern[p] == '*' -> { star = p++; retry = i }
        p < pattern.length && (pattern[p] == '?' || pattern[p].equals(path[i], true)) -> { p++; i++ }
        star >= 0 -> { p = star + 1; i = ++retry }
        else -> return false
      }
    }
    while (p < pattern.length && pattern[p] == '*') p++
    return p == pattern.length
  }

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
    val matches = mutableMapOf<String, String>()
    var size = 0L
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
        val path = pair.path + name
        if (patterns.any { match(it, if ('/' in it) path else name) }) continue
        visited++
        if (SystemClock.elapsedRealtime() >= next) {
          progress(visited)
          next = SystemClock.elapsedRealtime() + 200L
        }
        try {
          val x = if (name in left) inspect(File(first, path)) else null
          val y = if (name in right) inspect(File(second, path)) else null
          if (x != null && !x.folder) x.digest = read(x)
          if (y != null && !y.folder) {
            size += y.bytes
            y.digest = read(y)
          }
          if (x != null && y != null && !x.folder && !y.folder && x.digest.contentEquals(y.digest)) {
            matches[path] = checkNotNull(x.digest).toHexString()
            continue
          }
          if (x?.folder != false && y?.folder != false) {
            pending.addLast(Pairing("$path/", x, y))
            if (x != null && y != null) continue
          }
          val prior = baseline[path]
          val changedA = prior != null && x?.digest?.toHexString() != prior
          val changedB = prior != null && y?.digest?.toHexString() != prior
          val independent = changedA && changedB && x != null && y != null && !x.folder && !y.folder
          val conflict = if (prior != null) x == null || y == null || x.folder || y.folder || independent
            else x != null && y != null && (x.folder != y.folder || x.modified == y.modified)
          val forward = y == null || x != null && if (prior != null) changedA else x.modified > y.modified
          changes += if (forward) SyncChange(path, true, checkNotNull(x), y, pair.b, conflict, prior != null, independent)
          else SyncChange(path, false, checkNotNull(y), x, pair.a, conflict, prior != null, independent)
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          skipped++
        }
      }
    }
    return SyncPlan(changes, skipped, matches, size)
  }

  private suspend fun copy(change: SyncChange, target: File, parent: SyncFile, repository: FileRepository,
    retain: (TrashItem, Long) -> Unit) {
    val source = change.source
    val temp = File(parent.file, ".fenox-sync-${UUID.randomUUID()}")
    val flags = OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW
    val mode = OsConstants.S_IRUSR or OsConstants.S_IWUSR
    val descriptor = Os.open(temp.path, flags, mode)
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
      check(read(ready).contentEquals(source.digest))
      val old = change.previous
      if (old != null) {
        check(old.file == target && (change.known || old.modified < source.modified))
        check(read(old).contentEquals(old.digest))
      }
      val task = currentCoroutineContext()
      fun valid(): Boolean {
        task.ensureActive()
        verify(source)
        verify(parent)
        verify(ready)
        return !busy(target.path)
      }
      synchronized(Trash) {
        check(valid())
        val backup = if (old == null) null else checkNotNull(Trash.move(repository.context, listOf(target.path)) {
          verify(old)
          valid()
        }.singleOrNull())
        try {
          if (backup != null) retain(backup, checkNotNull(old).bytes)
          Trash.transfer(temp, target, false, ::valid)
          staged = null
        } catch (error: Exception) {
          if (backup != null && !target.exists()) Trash.restore(repository.context, backup)
          throw error
        }
      }
    } finally {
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
    matches: MutableMap<String, String> = mutableMapOf(),
    retain: (TrashItem, Long) -> Unit = { _, _ -> },
    committed: (SyncChange) -> Unit = {},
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
          } else {
            copy(change, target, parent, repository, retain)
            matches[change.path] = checkNotNull(source.digest).toHexString()
          }
          changed += target.path
          committed(change)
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
