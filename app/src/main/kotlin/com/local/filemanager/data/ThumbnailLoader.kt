package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small in-memory thumbnail cache that works without extra image libraries. */
object ThumbnailLoader {
  private const val MAX_BYTES = 28 * 1024 * 1024

  private val workers = Dispatchers.IO.limitedParallelism(if (Build.VERSION.SDK_INT < 27) 1 else 2)

  private val cache = object : LruCache<String, ImageBitmap>(MAX_BYTES) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
  }

  fun cacheKey(uri: String, sizePx: Int): String = "$uri@$sizePx"

  fun cacheKey(entry: FileEntry, sizePx: Int): String =
    "${entry.path}#${entry.lastModified}:${entry.sizeBytes}@$sizePx"

  fun cached(key: String): ImageBitmap? = cache.get(key)

  fun clear() = cache.evictAll()

  suspend fun load(entry: FileEntry, sizePx: Int, video: Boolean): ImageBitmap? {
    val key = cacheKey(entry, sizePx)
    return withContext(workers) {
      cache.get(key)?.let { return@withContext it }
      val file = File(entry.path)
      val edge = sizePx * 2
      val thumb = runCatching {
        val source = when {
          !video -> image(file, edge)
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ThumbnailUtils.createVideoThumbnail(file, Size(edge, edge), null)
          else -> frame(edge) { setDataSource(file.path) }
        } ?: return@withContext null
        val side = minOf(source.width, source.height)
        val ratio = (sizePx.toFloat() / side).coerceAtMost(1f)
        val matrix = Matrix().apply { setScale(ratio, ratio) }
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        Bitmap.createBitmap(source, left, top, side, side, matrix, true).asImageBitmap()
      }.getOrNull()
      if (thumb != null) cache.put(key, thumb)
      thumb
    }
  }

  suspend fun load(
    context: Context,
    uri: String,
    sizePx: Int,
    key: String = cacheKey(uri, sizePx),
    providerOnly: Boolean = false,
  ): ImageBitmap? {
    cache.get(key)?.let { return it }
    val bitmap = withContext(workers) { decode(context.applicationContext, uri, sizePx, providerOnly) }
    if (bitmap != null) cache.put(key, bitmap)
    return bitmap
  }

  private fun decode(context: Context, uri: String, sizePx: Int, providerOnly: Boolean): ImageBitmap? {
    val parsed = try {
      Uri.parse(uri)
    } catch (_: Exception) {
      return null
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      try {
        val bmp: Bitmap? = context.contentResolver.loadThumbnail(parsed, Size(sizePx, sizePx), null)
        if (bmp != null) return bmp.asImageBitmap()
      } catch (_: Exception) {
        // providers may decline to supply a thumbnail
      }
    }
    if (providerOnly) return null
    // Image or album art: decode a downsampled bitmap from the stream.
    try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        val opts = sampled(bounds, sizePx * 2)
        val bmp = context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (bmp != null) {
          val orientation = runCatching {
            context.contentResolver.openInputStream(parsed)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
          }.getOrNull()
          return oriented(scaleDown(bmp, sizePx), orientation).asImageBitmap()
        }
      }
    } catch (_: Exception) {
      // Try as video below.
    }
    return runCatching { frame(sizePx) { setDataSource(context, parsed) }?.asImageBitmap() }.getOrNull()
  }

  private fun frame(edge: Int, open: MediaMetadataRetriever.() -> Unit): Bitmap? {
    val retriever = MediaMetadataRetriever()
    try {
      retriever.open()
      val mode = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        return retriever.getScaledFrameAtTime(-1L, mode, edge, edge)
      }
      val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toLongOrNull() ?: return null
      val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toLongOrNull() ?: return null
      if (width * height > 3840L * 2160) return null
      return retriever.getFrameAtTime(-1L, mode)?.let { scaleDown(it, edge) }
    } finally {
      retriever.release()
    }
  }

  internal fun scale(width: Int, height: Int, edge: Int): Float {
    require(width > 0 && height > 0)
    return minOf(edge.toFloat() / maxOf(width, height), sqrt(4_000_000f / width / height))
  }

  internal fun image(file: File, edge: Int): Bitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val ratio = scale(size.width, size.height, edge)
        if (ratio < 1f) {
          decoder.setTargetSize(
            (size.width * ratio).roundToInt().coerceAtLeast(1),
            (size.height * ratio).roundToInt().coerceAtLeast(1),
          )
        }
      }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, sampled(options, edge)))
    val orientation = runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrNull()
    return oriented(bitmap, orientation)
  }

  private fun sampled(bounds: BitmapFactory.Options, edge: Int): BitmapFactory.Options {
    val ratio = scale(bounds.outWidth, bounds.outHeight, edge)
    return BitmapFactory.Options().apply {
      inSampleSize = 1
      while (ratio * inSampleSize < 1f) inSampleSize *= 2
    }
  }

  private fun oriented(bitmap: Bitmap, orientation: Int?): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.setRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.setRotate(90f)
        matrix.postScale(1f, -1f)
      }
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  private fun scaleDown(bitmap: Bitmap, sizePx: Int): Bitmap {
    val maxDim = maxOf(bitmap.width, bitmap.height)
    if (maxDim <= sizePx) return bitmap
    val scale = sizePx.toFloat() / maxDim
    val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, w, h, true)
  }
}
