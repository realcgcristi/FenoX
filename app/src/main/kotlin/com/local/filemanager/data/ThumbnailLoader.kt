package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Cover { Image, Video, Audio, Pdf, Apk }

/** Small in-memory thumbnail cache that works without extra image libraries. */
internal val Cover.bit: Int get() = when (this) {
  Cover.Pdf -> 1
  Cover.Apk -> 4
  else -> 2
}

object ThumbnailLoader {
  private val budget = minOf(28 * 1024 * 1024L, Runtime.getRuntime().maxMemory() / 8).toInt()

  internal val workers = Dispatchers.IO.limitedParallelism(if (Build.VERSION.SDK_INT < 27 || budget <= 20 * 1024 * 1024) 1 else 2)

  private val cache = object : LruCache<String, ImageBitmap>(budget) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
  }

  fun cacheKey(uri: String, sizePx: Int): String = "$uri@$sizePx"

  fun cacheKey(entry: FileEntry, sizePx: Int): String =
    "${entry.path}#${entry.inode}:${entry.changed}:${entry.lastModified}:${entry.sizeBytes}@$sizePx"

  fun cached(key: String): ImageBitmap? = cache.get(key)

  fun clear() = cache.evictAll()

  suspend fun load(context: Context, entry: FileEntry, sizePx: Int, cover: Cover): ImageBitmap? {
    val settings = SettingsStore.get(context)
    if (settings.mask(entry.path) and cover.bit != 0) return null
    val key = cacheKey(entry, sizePx)
    return withContext(workers) {
      cache.get(key)?.let { return@withContext it }
      val file = File(entry.path)
      val thumb = runCatching {
        val source = when (cover) {
          Cover.Image -> image(file, sizePx)
          Cover.Video -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(file, Size(sizePx, sizePx), null)
          } else frame(sizePx) { setDataSource(file.path) }
          Cover.Audio -> frame(sizePx, artwork = true) { setDataSource(file.path) }
          Cover.Pdf -> page(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, sizePx).first
          Cover.Apk -> icon(context, file.path, sizePx)
        } ?: return@withContext null
        scaleDown(source, sizePx).asImageBitmap()
      }.getOrNull()
      if (settings.mask(entry.path) and cover.bit != 0) return@withContext null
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
    cover: Cover? = null,
  ): ImageBitmap? {
    cache.get(key)?.let { return it }
    val bitmap = withContext(workers) { decode(context.applicationContext, uri, sizePx, providerOnly, cover) }
    if (bitmap != null) cache.put(key, bitmap)
    return bitmap
  }

  private fun decode(context: Context, uri: String, sizePx: Int, providerOnly: Boolean, cover: Cover?): ImageBitmap? {
    val parsed = try {
      Uri.parse(uri)
    } catch (_: Exception) {
      return null
    }
    if (!providerOnly && (uri.startsWith("content://media/") && "/audio/media/" in uri ||
        parsed.scheme == "file" && cover == Cover.Audio)) {
      return runCatching { frame(sizePx, artwork = true) { setDataSource(context, parsed) }?.asImageBitmap() }.getOrNull()
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      try {
        val bmp: Bitmap? = context.contentResolver.loadThumbnail(parsed, Size(sizePx, sizePx), null)
        if (bmp != null) return bmp.asImageBitmap()
      } catch (_: Exception) {
        // providers may decline to supply a thumbnail
      }
    }
    if (providerOnly || cover == Cover.Apk) return null
    if (cover == Cover.Pdf) return runCatching {
      context.contentResolver.openFileDescriptor(parsed, "r")?.let { page(it, 0, sizePx).first.asImageBitmap() }
    }.getOrNull()
    if (cover == Cover.Audio) return runCatching {
      frame(sizePx, artwork = true) { setDataSource(context, parsed) }?.asImageBitmap()
    }.getOrNull()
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

  private fun icon(context: Context, path: String, edge: Int): Bitmap? {
    val manager = context.packageManager
    val app = manager.getPackageArchiveInfo(path, 0)?.applicationInfo ?: return null
    if (app.icon == 0) return null
    app.sourceDir = path
    app.publicSourceDir = path
    return app.loadIcon(manager).toBitmap(edge, edge)
  }

  private fun frame(edge: Int, artwork: Boolean = false, open: MediaMetadataRetriever.() -> Unit): Bitmap? {
    val retriever = MediaMetadataRetriever()
    try {
      retriever.open()
      if (artwork) {
        val data = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        return BitmapFactory.decodeByteArray(data, 0, data.size, sampled(bounds, edge))
      }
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

  internal fun page(descriptor: ParcelFileDescriptor, index: Int, edge: Int): Pair<Bitmap, Int> =
    descriptor.use { PdfRenderer(it).use { document -> page(document, index, edge) } }

  internal fun page(document: PdfRenderer, index: Int, edge: Int): Pair<Bitmap, Int> =
    document.openPage(index).use { page ->
      val ratio = scale(page.width, page.height, edge)
      val width = (page.width * ratio).roundToInt().coerceAtLeast(1)
      val height = (page.height * ratio).roundToInt().coerceAtLeast(1)
      val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      try {
        bitmap.eraseColor(android.graphics.Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap to document.pageCount
      } catch (problem: Throwable) {
        bitmap.recycle()
        throw problem
      }
    }

  internal fun scale(width: Int, height: Int, edge: Int, pixels: Int = 4_000_000): Float {
    require(width > 0 && height > 0)
    return minOf(edge.toFloat() / maxOf(width, height), sqrt(pixels.toFloat() / width / height))
  }

  internal fun image(file: File, edge: Int, pixels: Int = 4_000_000): Bitmap {
    if (file.extension.lowercase() in rawExtensions) {
      val preview = runCatching { file.rawPreview(edge, pixels) }.getOrNull()
      if (preview != null) return oriented(preview.first, preview.second)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val ratio = scale(size.width, size.height, edge, pixels)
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
    val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, sampled(options, edge, pixels)))
    val orientation = runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrNull()
    return oriented(bitmap, orientation)
  }

  private fun sampled(bounds: BitmapFactory.Options, edge: Int, pixels: Int = 4_000_000): BitmapFactory.Options {
    val ratio = scale(bounds.outWidth, bounds.outHeight, edge, pixels)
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
