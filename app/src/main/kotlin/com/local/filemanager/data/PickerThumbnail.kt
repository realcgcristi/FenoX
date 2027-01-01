package com.local.filemanager.data

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

internal fun previewable(name: String, bytes: Long) = bytes in 1..16_777_216L &&
  name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif")

internal fun thumbnail(
  app: Context, hint: Point, signal: CancellationSignal?, bytes: Long, verify: () -> Boolean, prepare: (File) -> Unit,
): AssetFileDescriptor {
  signal?.throwIfCanceled()
  val temp = File.createTempFile("picker-", ".part", app.cacheDir)
  try {
    require(bytes in 1..16_777_216L && temp.usableSpace > 4_194_304L + bytes)
    prepare(temp)
    signal?.throwIfCanceled()
    check(temp.length() == bytes)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(temp.path, options)
    require(options.outWidth in 1..16384 && options.outHeight in 1..16384 &&
      options.outWidth.toLong() * options.outHeight <= 64_000_000L)
    val edge = minOf(hint.x, hint.y, 512).coerceAtLeast(1)
    val bitmap = ThumbnailLoader.image(temp, edge, 262144)
    try {
      signal?.throwIfCanceled()
      check(bitmap.width <= edge && bitmap.height <= edge)
      temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally { bitmap.recycle() }
    signal?.throwIfCanceled()
    check(verify())
    return AssetFileDescriptor(ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY), 0, temp.length())
  } catch (e: OperationCanceledException) { throw e }
  catch (_: Exception) { throw FileNotFoundException() }
  finally { temp.delete() }
}
