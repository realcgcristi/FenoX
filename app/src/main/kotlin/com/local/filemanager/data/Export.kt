package com.local.filemanager.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

internal class IncompleteExport(cause: Exception) : java.io.IOException(cause)

internal fun ContentResolver.sizeOf(uri: Uri): Long = runCatching {
  query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
    if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
  }
}.getOrNull() ?: -1L

internal fun ContentResolver.confirmExport(uri: Uri, bytes: Long, job: CoroutineContext) {
  job.ensureActive()
  val size = sizeOf(uri)
  if (size >= 0) {
    check(bytes == size)
    return
  }
  checkNotNull(openInputStream(uri)).use { input ->
    val buffer = ByteArray(128 * 1024)
    var left = bytes
    while (true) {
      job.ensureActive()
      val n = input.read(buffer)
      if (n < 0) break
      check(n > 0 && n <= left)
      left -= n
    }
    check(left == 0L)
  }
}

internal fun ContentResolver.export(uri: Uri, input: InputStream, expected: Long, job: CoroutineContext) {
  val buffer = ByteArray(128 * 1024)
  var total = 0L
  job.ensureActive()
  checkNotNull(openOutputStream(uri, "wt")).use { output ->
    while (true) {
      job.ensureActive()
      val n = input.read(buffer)
      if (n < 0) break
      check(n > 0 && (expected < 0 || n <= expected - total))
      output.write(buffer, 0, n)
      total += n
    }
  }
  check(expected < 0 || total == expected)
  confirmExport(uri, total, job)
}
