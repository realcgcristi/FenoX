package com.local.filemanager.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import java.io.File

internal val rawExtensions = setOf("dng", "cr2", "cr3", "arw", "nef", "nrw", "rw2", "raf", "orf", "pef",
  "srw", "raw", "rwl", "3fr", "iiq", "mrw", "x3f")

private data class Preview(val start: Long, val width: Int, val height: Int, val orientation: Int)
private val offsets = LruCache<String, Preview>(96)

private fun File.embedded(): Preview {
  val exif = runCatching { ExifInterface(this) }.getOrNull()
  val angle = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) ?: 1
  var best = Preview(-1L, 0, 0, angle)
  fun inspect(start: Long) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    inputStream().use { file ->
      file.channel.position(start)
      BitmapFactory.decodeStream(file, null, bounds)
    }
    val pixels = bounds.outWidth.toLong() * bounds.outHeight
    if (bounds.outMimeType != "image/jpeg" || bounds.outWidth !in 32..32768 || bounds.outHeight !in 32..32768 ||
      pixels > 140_000_000L || pixels <= best.width.toLong() * best.height) return
    best = Preview(start, bounds.outWidth, bounds.outHeight, angle)
  }
  exif?.thumbnailRange?.getOrNull(0)?.takeIf { it in 1 until length() }?.let(::inspect)
  // raw containers can carry a larger jpeg before or after the exif thumbnail
  inputStream().use { input ->
    val buffer = ByteArray(64 * 1024)
    var position = 0L
    var marker = 0
    var candidates = 0
    while (position < 16 * 1024 * 1024 && candidates < 24 && best.width < 3000) {
      val count = input.read(buffer)
      if (count < 1) break
      for (i in 0 until count) {
        marker = ((marker shl 8) or (buffer[i].toInt() and 255)) and 0xffffff
        if (marker == 0xffd8ff) {
          inspect(position + i - 2)
          if (++candidates == 24 || best.width >= 3000) break
        }
      }
      position += count
    }
  }
  return best
}

internal fun File.rawPreview(edge: Int, pixels: Int): Pair<Bitmap, Int>? {
  val key = path + "#" + lastModified() + ":" + length()
  val preview = offsets.get(key) ?: embedded().also { offsets.put(key, it) }
  if (preview.start < 0) return null
  val ratio = ThumbnailLoader.scale(preview.width, preview.height, edge, pixels)
  val options = BitmapFactory.Options().apply {
    inSampleSize = 1
    while (ratio * inSampleSize < 1f) inSampleSize *= 2
  }
  val bitmap = inputStream().use { input ->
    input.channel.position(preview.start)
    BitmapFactory.decodeStream(input, null, options)
  } ?: return null
  return bitmap to preview.orientation
}
