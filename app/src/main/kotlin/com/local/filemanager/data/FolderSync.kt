package com.local.filemanager.data

import android.os.Environment
import android.os.SystemClock
import android.system.ErrnoException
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

internal data class SyncMatch(val hash: String, val device: Long, val a: Long, val b: Long)

internal data class SyncChange(
  val path: String,
  val forward: Boolean,
  val source: SyncFile,
  val previous: SyncFile?,
  val parent: SyncFile?,
  val conflict: Boolean,
  val known: Boolean = false,
  val independent: Boolean = false,
  val sourceParent: SyncFile? = null,
  val spare: String? = null,
  val moved: SyncChange? = null,
  val reviewed: Boolean = false,
  val keep: Boolean = false,
  val mirror: Boolean = false,
) {
  fun can(side: Boolean) = moved == null && !source.folder && previous?.folder != true &&
    (side == forward || previous != null)

  fun choose(side: Boolean, keep: Boolean = false, mirror: Boolean = false): SyncChange {
    require(can(side) && (!keep || previous != null && spare != null))
    val row = if (side == forward) this else copy(forward = side, source = checkNotNull(previous),
      previous = source, parent = sourceParent, sourceParent = parent)
    return row.copy(conflict = false, reviewed = true, keep = keep, mirror = mirror && keep)
  }
}

internal class SyncPlan(
  val changes: List<SyncChange>, val skipped: Int,
  val matches: MutableMap<String, SyncMatch>, val size: Long,
  val filtered: List<String> = emptyList(),
) {
  fun projected(rows: List<SyncChange>, current: Long = size) =
    current + rows.sumOf {
      when {
        it.moved != null -> 0L
        it.forward && it.keep -> it.source.bytes
        it.forward -> it.source.bytes - (it.previous?.bytes ?: 0L)
        it.mirror -> checkNotNull(it.previous).bytes
        else -> 0L
      }
    }
}

internal fun glob(pattern: String, path: String): Boolean {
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

internal class FolderSync(
  private val first: File,
  private val second: File,
  private val hidden: Boolean,
  private val busy: (String) -> Boolean,
  private val baseline: Map<String, SyncMatch> = emptyMap(),
  exclusions: String = "",
  private val minimum: Long = 0,
  private val maximum: Long = 0,
  private val days: Int = 0,
) {
  private val root = Environment.getExternalStorageDirectory()
  private val buffer = ByteArray(128 * 1024)
  private val storage = Os.lstat(root.path).st_dev
  private val excluded = listOf(File(root, "Android/data"), File(root, "Android/obb"))
  private val patterns = exclusions.lineSequence().map {
    it.trim().removePrefix("./").trimEnd('/').removeSuffix("/**")
  }.filter { it.isNotEmpty() }.distinct().toList()

  private fun inspect(file: File): SyncFile {
    check(file.startsWith(root) && file.canonicalFile == file)
    check(!Trash.reserved(file.path) && !FileOperations.staging(file.path) && !busy(file.path))
    check(excluded.none { file.path.equals(it.path, true) || file.path.startsWith(it.path + "/", true) })
    val stat = Os.lstat(file.path)
    val folder = OsConstants.S_ISDIR(stat.st_mode)
    check(stat.st_dev == storage && (folder || OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L))
    val changed = if (android.os.Build.VERSION.SDK_INT >= 27) stat.st_ctim.tv_nsec else 0L
    return SyncFile(file, folder, if (folder) 0 else stat.st_size, file.lastModified(), stat.st_dev, stat.st_ino,
      stat.st_ctime * 1_000_000_000L + changed)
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

  private fun moves(rows: List<SyncChange>): List<SyncChange> {
    if (baseline.isEmpty()) return rows
    val missing = hashMapOf<Long, SyncChange?>()
    val fresh = hashSetOf<Long>()
    val ambiguous = hashSetOf<Long>()
    for (row in rows) {
      if (row.previous != null || row.source.folder) continue
      val prior = baseline[row.path]
      if (prior == null) {
        if (!fresh.add(row.source.inode)) ambiguous += row.source.inode
      } else if (prior.device == storage && prior.a != prior.b) {
        val absent = if (row.forward) prior.b else prior.a
        missing[absent] = if (absent in missing) null else row
      }
    }
    if (missing.isEmpty()) return rows
    val paired = mutableMapOf<String, SyncChange>()
    val replaced = hashSetOf<String>()
    for (row in rows) {
      if (row.known || row.previous != null || row.source.folder) continue
      val inode = row.source.inode
      if (inode in ambiguous || inode !in missing) continue
      val old = missing[inode]
      val prior = old?.let { baseline.getValue(it.path) }
      if (old != null && prior != null && old.forward != row.forward && !row.path.equals(old.path, true) &&
        old.source.inode == (if (old.forward) prior.a else prior.b) &&
        old.source.digest.contentEquals(row.source.digest) && row.source.digest?.toHexString() == prior.hash) {
        paired[row.path] = row.copy(moved = old)
        replaced += old.path
      } else paired[row.path] = row.copy(conflict = true)
    }
    if (paired.isEmpty()) return rows
    return rows.filterNot { it.path in replaced }.map { paired[it.path] ?: it }
  }

  suspend fun footprint(): Long {
    val task = currentCoroutineContext()
    val pending = ArrayDeque<File>()
    pending.add(second)
    var bytes = 0L
    while (pending.isNotEmpty()) {
      task.ensureActive()
      val item = inspect(pending.removeLast())
      if (item.folder) {
        val files = checkNotNull(item.file.listFiles())
        verify(item)
        pending.addAll(files)
      } else bytes = Math.addExact(bytes, item.bytes)
    }
    return bytes
  }

  suspend fun compare(budgeted: Boolean = false, progress: (Int) -> Unit): SyncPlan {
    val job = currentCoroutineContext()
    val a = inspect(first)
    val b = inspect(second)
    check(a.folder && b.folder && a.inode != b.inode)
    check(!first.path.startsWith(second.path + "/", true) && !second.path.startsWith(first.path + "/", true))
    val pending = ArrayDeque<Pairing>()
    pending.addLast(Pairing("", a, b))
    val changes = ArrayList<SyncChange>()
    val filtered = ArrayList<String>()
    val cutoff = System.currentTimeMillis() - days * 86_400_000L
    fun excluded(file: SyncFile?) = file != null && !file.folder && (file.bytes < minimum ||
      maximum > 0 && file.bytes > maximum || days > 0 && file.modified < cutoff)
    val matches = mutableMapOf<String, SyncMatch>()
    var size = 0L
    var skipped = 0
    var visited = 0
    var next = 0L

    fun names(folder: SyncFile?): Set<String> {
      if (folder == null) return emptySet()
      verify(folder)
      return checkNotNull(folder.file.list()).filterTo(HashSet()) {
        (hidden || !it.startsWith('.')) && !staged(it)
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
      val names = left + right
      val reserved by lazy { names.mapTo(hashSetOf()) { it.lowercase() } }
      fun spare(name: String): String? {
        for (index in 1..10000) {
          val nextName = FileOperations.numberedName(name, false, index)
          if (!FileOperations.isValidName(nextName)) return null
          val candidate = pair.path + nextName
          if (patterns.any { glob(it, if ('/' in it) candidate else nextName) }) return null
          if (!baseline.containsKey(candidate) && reserved.add(nextName.lowercase())) return candidate
        }
        return null
      }
      for (name in names.sorted()) {
        job.ensureActive()
        val path = pair.path + name
        if (patterns.any { glob(it, if ('/' in it) path else name) }) {
          filtered.add(path)
          continue
        }
        visited++
        if (SystemClock.elapsedRealtime() >= next) {
          progress(visited)
          next = SystemClock.elapsedRealtime() + 200L
        }
        try {
          val x = if (name in left) inspect(File(first, path)) else null
          val y = if (name in right) inspect(File(second, path)) else null
          if (y != null && !y.folder) size += y.bytes
          if (excluded(x) || excluded(y)) {
            filtered.add(path)
            continue
          }
          if (x != null && !x.folder) x.digest = read(x)
          if (y != null && !y.folder) {
            y.digest = read(y)
          }
          if (x != null && y != null && !x.folder && !y.folder && x.digest.contentEquals(y.digest)) {
            matches[path] = SyncMatch(checkNotNull(x.digest).toHexString(), storage, x.inode, y.inode)
            continue
          }
          if (x?.folder != false && y?.folder != false) {
            pending.addLast(Pairing("$path/", x, y))
            if (x != null && y != null) continue
          }
          val prior = baseline[path]?.hash
          val changedA = prior != null && x?.digest?.toHexString() != prior
          val changedB = prior != null && y?.digest?.toHexString() != prior
          val independent = changedA && changedB && x != null && y != null && !x.folder && !y.folder
          val conflict = if (prior != null) x == null || y == null || x.folder || y.folder || independent
            else x != null && y != null && (x.folder != y.folder || x.modified == y.modified)
          val forward = y == null || x != null && if (prior != null) changedA else x.modified > y.modified
          val alternate = if (x?.folder == false && y?.folder == false) spare(name) else null
          changes += if (forward) SyncChange(path, true, checkNotNull(x), y, pair.b, conflict, prior != null,
            independent, pair.a, alternate)
          else SyncChange(path, false, checkNotNull(y), x, pair.a, conflict, prior != null, independent, pair.b, alternate)
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          skipped++
        }
      }
    }
    return SyncPlan(moves(changes), skipped, matches, if (budgeted) footprint() else size, filtered)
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
        check(old.file == target && (change.known || change.reviewed || old.modified < source.modified))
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

  private fun absent(file: File): Boolean {
    check(file.canonicalFile == file && !busy(file.path))
    return try {
      Os.lstat(file.path)
      false
    } catch (error: ErrnoException) {
      error.errno == OsConstants.ENOENT
    }
  }

  private suspend fun move(change: SyncChange, target: File, parent: SyncFile) {
    val old = checkNotNull(change.moved)
    val origin = File(if (change.forward) first else second, old.path)
    val peer = old.source
    val source = change.source
    check(change.previous == null && change.forward != old.forward && !peer.folder && !source.folder)
    check(peer.file == File(if (change.forward) second else first, old.path))
    check(read(source).contentEquals(source.digest) && read(peer).contentEquals(source.digest))
    val job = currentCoroutineContext()
    synchronized(Trash) {
      Trash.transfer(peer.file, target, false) {
        job.ensureActive()
        verify(source)
        verify(peer)
        verify(parent)
        verify(checkNotNull(old.sourceParent))
        old.parent?.let(::verify)
        absent(origin) && !busy(target.path)
      }
    }
  }

  suspend fun apply(
    selected: List<SyncChange>,
    repository: FileRepository,
    matches: MutableMap<String, SyncMatch> = mutableMapOf(),
    retain: (TrashItem, Long) -> Unit = { _, _ -> },
    committed: (SyncChange) -> Unit = {},
    progress: (Int, String) -> Unit,
  ): Int {
    val job = currentCoroutineContext()
    val created = LinkedHashMap<File, SyncFile>()
    val changed = ArrayList<String>()
    val renamed = linkedMapOf<String, String>()
    fun match(path: String, source: SyncFile, forward: Boolean, target: File) {
      val peer = inspect(target)
      check(!peer.folder && peer.bytes == source.bytes)
      val digest = checkNotNull(source.digest).toHexString()
      matches[path] = if (forward) SyncMatch(digest, storage, source.inode, peer.inode)
        else SyncMatch(digest, storage, peer.inode, source.inode)
    }
    var skipped = 0
    try {
      for ((index, change) in selected.withIndex()) {
        job.ensureActive()
        progress(index + 1, change.path)
        val source = change.source
        val target = File(if (change.forward) second else first, change.path)
        try {
          check(!change.conflict && source.file == File(if (change.forward) first else second, change.path))
          val parent = change.parent ?: checkNotNull(created[target.parentFile])
          check(parent.file == target.parentFile && target.canonicalFile == target)
          verify(parent)
          verify(source)
          check(!busy(target.path) && !FileOperations.staging(target.path) && !Trash.reserved(target.path))
          if (source.folder) {
            check(change.previous == null && target.mkdir())
            created[target] = inspect(target)
          } else if (change.moved != null) {
            move(change, target, parent)
            val before = change.moved.source.file.path
            renamed[before] = target.path
            changed += before
            changed += target.path
            match(change.path, source, change.forward, target)
          } else {
            if (change.keep) {
              val old = checkNotNull(change.previous)
              val spare = checkNotNull(change.spare)
              val alternate = File(if (change.forward) second else first, spare)
              val other = File(if (change.forward) first else second, spare)
              check(change.reviewed && alternate.parentFile == parent.file && other.parentFile == source.file.parentFile)
              check(absent(alternate) && absent(other) && read(source).contentEquals(source.digest))
              val extra = change.copy(path = spare, source = old, previous = null)
              copy(extra, alternate, parent, repository, retain)
              changed += alternate.path
              if (change.mirror) {
                copy(extra, other, checkNotNull(change.sourceParent), repository, retain)
                changed += other.path
                match(spare, inspect(other).also { it.digest = old.digest }, change.forward, alternate)
              }
            }
            copy(change, target, parent, repository, retain)
            match(change.path, source, change.forward, target)
          }
          if (change.moved == null) changed += target.path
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
      if (renamed.isNotEmpty()) {
        val context = repository.context
        Undo.moves(context, renamed.toList())
        Tags.get(context).moved(renamed)
        for ((before, after) in renamed) FileClipboard.renamed(before, after)
        SettingsStore.get(context).renamed(renamed)
      }
      if (changed.isNotEmpty()) repository.notifyFilesChanged(changed)
    }
    return skipped
  }
}
