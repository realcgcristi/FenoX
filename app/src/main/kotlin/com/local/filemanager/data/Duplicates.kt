package com.local.filemanager.data

import android.os.SystemClock
import android.util.Base64
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class Copies(val files: List<StorageItem>) {
  val keep = files.first()
  val extra = keep.bytes * (files.size - 1L)
}

internal suspend fun duplicates(
  files: List<StorageItem>,
  busy: (String) -> Boolean,
  progress: (Int, Int) -> Unit,
): Pair<List<Copies>, Int> {
  val job = currentCoroutineContext()
  val sizes = HashMap<Long, Int>()
  for (file in files) {
    job.ensureActive()
    if (!file.folder && file.bytes > 0) sizes[file.bytes] = (sizes[file.bytes] ?: 0) + 1
  }
  val total = sizes.values.sumOf { if (it > 1) it else 0 }
  var checked = 0
  var skipped = 0
  var next = 0L
  val buffer = ByteArray(128 * 1024)
  val digest = MessageDigest.getInstance("SHA-256")
  fun hash(item: StorageItem, limit: Long): String? {
    if (busy(item.path) || !item.matches()) return null
    digest.reset()
    try {
      File(item.path).inputStream().use { input ->
        var remaining = limit
        while (remaining > 0) {
          job.ensureActive()
          val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
          if (read <= 0) return null
          digest.update(buffer, 0, read)
          remaining -= read
        }
      }
    } catch (_: IOException) {
      return null
    } catch (_: SecurityException) {
      return null
    }
    return if (item.matches()) Base64.encodeToString(digest.digest(), Base64.NO_WRAP) else null
  }

  val samples = HashMap<Pair<Long, String>, MutableList<StorageItem>>()
  val sample = 8_192L
  for (file in files) {
    job.ensureActive()
    if (file.folder || (sizes[file.bytes] ?: 0) < 2) continue
    val prefix = hash(file, minOf(file.bytes, sample))
    if (prefix == null) skipped++ else samples.getOrPut(file.bytes to prefix) { mutableListOf() }.add(file)
    checked++
    if (SystemClock.elapsedRealtime() >= next) {
      progress(checked, total)
      next = SystemClock.elapsedRealtime() + 200L
    }
  }
  val groups = mutableListOf<Copies>()
  val order = compareBy<StorageItem> { it.modified }.thenBy { it.parent }.thenBy { it.name }
  val pending = samples.values.filter { it.size > 1 && it.first().bytes > sample }
  val compare = pending.sumOf { it.size }
  var compared = 0
  for (batch in samples.values) {
    job.ensureActive()
    if (batch.size < 2) continue
    if (batch.first().bytes <= sample) {
      groups += Copies(batch.sortedWith(order))
      continue
    }
    val complete = batch.groupBy { file ->
      if (compared == 0 || SystemClock.elapsedRealtime() >= next) {
        progress(compared, compare)
        next = SystemClock.elapsedRealtime() + 200L
      }
      compared++
      hash(file, file.bytes)
    }
    for ((key, group) in complete) {
      if (key == null) skipped += group.size
      else if (group.size > 1) groups += Copies(group.sortedWith(order))
    }
  }
  return groups.sortedByDescending { it.extra } to skipped
}

internal suspend fun identical(file: StorageItem, keep: StorageItem): Boolean {
  if (file.path == keep.path || file.bytes != keep.bytes || !file.matches() || !keep.matches()) return false
  return sameBytes(File(file.path), File(keep.path), file.bytes) && file.matches() && keep.matches()
}

internal suspend fun sameBytes(first: File, second: File, bytes: Long) = compareBytes(first, second, bytes) == true

internal suspend fun compareBytes(first: File, second: File, bytes: Long): Boolean? {
  val job = currentCoroutineContext()
  val left = ByteArray(minOf(bytes, 128L * 1024).toInt())
  val right = ByteArray(left.size)
  return try {
    DataInputStream(first.inputStream()).use { a ->
      DataInputStream(second.inputStream()).use { b ->
        var remaining = bytes
        while (remaining > 0) {
          job.ensureActive()
          val size = minOf(left.size.toLong(), remaining).toInt()
          a.readFully(left, 0, size)
          b.readFully(right, 0, size)
          if (!left.contentEquals(right)) return false
          remaining -= size
        }
        a.read() == -1 && b.read() == -1
      }
    }
  } catch (_: IOException) {
    null
  } catch (_: SecurityException) {
    null
  }
}
