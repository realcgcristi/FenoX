package com.local.filemanager.transfer

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.local.filemanager.R
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.Trash
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal class CopySession(
  private val context: Context,
  private val plan: PastePlan,
  private val moving: Boolean,
  private val parent: CopySession? = null,
  private val checking: (Boolean) -> Unit,
) {
  val id: String = parent?.id ?: plan.retry?.id ?: UUID.randomUUID().toString()
  val verify: Boolean = parent?.verify ?: (!moving && (plan.retry?.verify ?: Receipts.verify(context)))
  @Volatile var interrupted = false
  private val bytes: AtomicLong = parent?.bytes ?: AtomicLong()
  val written get() = bytes.get()
  private val queued = System.currentTimeMillis()
  private val log by lazy { Receipts.get(context) }
  private var started = false
  private var last: File? = null
  private val comparison = ByteArray(64 * 1024)
  private val files = mutableListOf<String>()
  private class Entry(val source: File, val original: String, val copy: File, val saved: StructStat)
  private val tree = mutableListOf<Entry>()
  private val problems: ConcurrentHashMap<String, String> = parent?.problems ?: ConcurrentHashMap()
  private lateinit var root: File
  private var active: Partial? = null
  private var continuing = false

  fun start(folder: File, identity: String) {
    log.start(id, folder, identity, plan, verify, moving, queued)
    started = true
    if (interrupted) log.finish(id, interrupted = true)
  }

  fun fork() = CopySession(context, plan, moving, this, checking)

  fun prioritize(last: Boolean) = log.prioritize(id, last)

  fun saved(source: File, backup: Trash.Backup) = log.saved(id, source, backup)

  fun stage(source: File): File? {
    root = source
    files.clear()
    tree.clear()
    problems[source.path] = source.path
    val step = plan.bySource.getValue(source.path)
    active = step.partial?.takeIf { it.file.exists() }
    continuing = active != null
    return active?.let {
      check(it.valid(step.target) && source.isDirectory == it.file.isDirectory)
      it.file
    }
  }

  fun reuse(file: File, folder: Boolean): Boolean {
    if (!continuing || !file.exists()) return false
    val stat = Os.lstat(file.path)
    check(file.canonicalFile == file)
    if (folder) check(OsConstants.S_ISDIR(stat.st_mode))
    else check(OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L)
    return true
  }

  fun started(stage: File) {
    if (continuing) {
      check(active?.valid(plan.bySource.getValue(root.path).target) == true)
      return
    }
    val serial = checkNotNull(stamp(stage.path, true))
    active = Partial(stage, serial, 0)
    log.stage(id, root, stage)
  }

  fun stream(
    source: File,
    destination: File,
    buffer: ByteArray,
    transferred: (File, Int) -> Unit,
    checkpoint: () -> Unit,
  ) {
    problems[root.path] = source.path
    check(OsConstants.S_ISREG(Os.lstat(source.path).st_mode))
    val length = source.length()
    val signature = if (verify) MessageDigest.getInstance("SHA-256") else null
    val staged = Os.lstat(destination.path)
    check(OsConstants.S_ISREG(staged.st_mode) && staged.st_nlink == 1L && staged.st_size <= length)
    DataInputStream(source.inputStream()).use { input ->
      var written = 0L
      if (staged.st_size != 0L) {
        check(continuing)
        checking(true)
        try {
          // only append after every surviving byte matches the source
          DataInputStream(destination.inputStream()).use { prefix ->
            while (written < staged.st_size) {
              checkpoint()
              val count = minOf(buffer.size.toLong(), staged.st_size - written).toInt()
              input.readFully(buffer, 0, count)
              prefix.readFully(comparison, 0, count)
              check(buffer.compare(comparison, count))
              signature?.update(buffer, 0, count)
              written += count
              transferred(source, count)
            }
            check(prefix.read() == -1)
          }
        } finally {
          checking(false)
        }
      }
      val fd = Os.open(destination.path, OsConstants.O_WRONLY or OsConstants.O_APPEND or OsConstants.O_NOFOLLOW, 0)
      try {
        val opened = Os.fstat(fd)
        check(opened.st_dev == staged.st_dev && opened.st_ino == staged.st_ino && opened.st_size == written)
        var flushed = written
        while (true) {
          checkpoint()
          val count = input.read(buffer)
          if (count < 0) break
          signature?.update(buffer, 0, count)
          var offset = 0
          while (offset < count) {
            val size = Os.write(fd, buffer, offset, count - offset)
            check(size > 0)
            offset += size
          }
          written += count
          bytes.addAndGet(count.toLong())
          transferred(source, count)
          if (written - flushed >= 64L * 1024 * 1024) {
            fd.sync()
            if (source == root) log.flush(id, root, written)
            flushed = written
          }
        }
        check(written == length && Os.fstat(fd).st_size == length)
        if (verify) fd.sync()
      } finally {
        Os.close(fd)
      }
    }
    val saved = Os.lstat(destination.path)
    check(saved.st_dev == staged.st_dev && saved.st_ino == staged.st_ino && saved.st_size == length)
    if (signature != null) {
      checking(true)
      try {
        val expected = signature.digest()
        destination.inputStream().use { input ->
          while (true) {
            checkpoint()
            val n = input.read(buffer)
            if (n < 0) break
            signature.update(buffer, 0, n)
          }
        }
        check(expected.contentEquals(signature.digest()))
      } finally {
        checking(false)
      }
    }
    files += source.path.removePrefix(root.path)
  }

  private fun ByteArray.compare(other: ByteArray, count: Int): Boolean {
    for (index in 0 until count) if (this[index] != other[index]) return false
    return true
  }

  fun recorded(source: File, original: String?, destination: File) {
    check(original != null && original == version(source))
    tree += Entry(source, original, destination, Os.lstat(destination.path))
  }

  fun validate(buffer: ByteArray, checkpoint: () -> Unit) {
    try {
      if (tree.size > 1) checking(true)
      for (entry in tree) {
        checkpoint()
        check(version(entry.source) == entry.original)
        val saved = entry.saved
        val now = Os.lstat(entry.copy.path)
        check(now.st_dev == saved.st_dev && now.st_ino == saved.st_ino && now.st_size == saved.st_size)
        check(now.st_mtime == saved.st_mtime && (Build.VERSION.SDK_INT < 27 || now.st_mtim.tv_nsec == saved.st_mtim.tv_nsec))
        if (now.st_ctime != saved.st_ctime || (Build.VERSION.SDK_INT >= 27 && now.st_ctim.tv_nsec != saved.st_ctim.tv_nsec)) {
          // emulated storage can finish a metadata update after close.
          checking(true)
          compare(entry, buffer, checkpoint)
        }
      }
    } finally {
      checking(false)
    }
  }

  private fun compare(entry: Entry, buffer: ByteArray, checkpoint: () -> Unit) {
    check(OsConstants.S_ISREG(entry.saved.st_mode) && entry.copy.canonicalFile == entry.copy)
    val before = checkNotNull(version(entry.copy))
    entry.source.inputStream().use { input ->
      entry.copy.inputStream().use { stream ->
        val copy = DataInputStream(stream)
        val stat = Os.fstat(stream.fd)
        check(stat.st_dev == entry.saved.st_dev && stat.st_ino == entry.saved.st_ino && stat.st_nlink == 1L)
        while (true) {
          checkpoint()
          val n = input.read(buffer)
          if (n < 0) break
          copy.readFully(comparison, 0, n)
          check(buffer.compare(comparison, n))
        }
        check(copy.read() == -1)
      }
    }
    check(version(entry.source) == entry.original && version(entry.copy) == before)
  }

  fun abandon() {
    if (interrupted || parent?.interrupted == true) return
    val part = active ?: return
    val target = plan.bySource.getValue(root.path).target
    if (part.valid(target)) Trash.move(context, listOf(part.file.path)) { part.valid(target) }
  }

  fun committed(source: File) {
    if (last == source) return
    log.done(id, source, plan.bySource.getValue(source.path).target, files)
    last = source
    problems.remove(source.path)
  }

  fun finish(result: PasteResult, shortage: Space?) {
    if (!started) return
    val reason = if (shortage?.short == true) "Space" else when (shortage?.problem?.label) {
      R.string.copy_bad_name -> "Name"
      R.string.copy_case -> "Case"
      R.string.copy_fat -> "FAT32"
      else -> null
    }
    val failed = result.failed.associate { failure ->
      failure.path to ((problems[failure.path] ?: failure.path) to (reason ?: failure.issue.name))
    }
    log.finish(id, failed, interrupted && (result.stopped || failed.isNotEmpty()),
      cancelled = result.stopped && !interrupted && result.pastedCount < plan.entries.size)
  }
}
