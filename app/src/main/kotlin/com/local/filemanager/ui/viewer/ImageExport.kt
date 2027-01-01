package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.system.Os
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.Trash
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.available
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class Encoding(val extension: String) {
  JPEG("jpg"), WebP("webp"), PNG("png");

  @Suppress("DEPRECATION")
  val codec get() = when (this) {
    JPEG -> Bitmap.CompressFormat.JPEG
    PNG -> Bitmap.CompressFormat.PNG
    WebP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
  }
}

internal data class Resize(val edge: Int = 0, val percent: Int = 100)

internal enum class Aspect(val w: Int, val h: Int) {
  Original(0, 0), Square(1, 1), Wide(16, 9), Story(9, 16), Print(3, 2), Portrait(2, 3), Classic(4, 3),
  Vertical(3, 4), Landscape(5, 4), Tall(4, 5);

  val label get() = "$w:$h"
}

internal data class Watermark(val text: String = "", val size: Int = 6, val alpha: Int = 75, val anchor: Int = 8)

internal data class Recipe(
  val format: Encoding,
  val resize: Resize = Resize(2048),
  val quality: Int = 85,
  val limit: Int = 0,
  val turns: Int = 0,
  val crop: Aspect = Aspect.Original,
  val anchor: Int = 4,
  val watermark: Watermark = Watermark(),
)

internal class Sample(val image: ImageBitmap, val before: String, val after: String, val bytes: Long, val transparent: Boolean)
internal class Output(val entry: FileEntry, val copy: StorageItem?, @StringRes val error: Int = 0)
internal val encoder = Dispatchers.IO.limitedParallelism(1)

private class Issue(val messageId: Int) : Exception()

@StringRes
internal fun Throwable.problem() = when (this) {
  is CancellationException -> throw this
  is OutOfMemoryError -> R.string.images_smaller
  is Issue -> messageId
  is Exception -> R.string.storage_failed
  else -> throw this
}

private fun File.animatedPng() = RandomAccessFile(this, "r").use { input ->
  input.seek(8)
  while (input.filePointer + 12 <= input.length()) {
    val length = input.readInt()
    require(length >= 0)
    when (input.readInt()) {
      0x6163544C -> return@use true // animation control precedes the first image data
      0x49444154 -> return@use false
    }
    input.seek(input.filePointer + length + 4)
  }
  true
}

private fun FileEntry.original(root: File): Photo {
  val file = File(path)
  check(file.startsWith(root) && !Trash.reserved(path) && !TransferService.inUse(path))
  val photo = Photo(file)
  val modified = lastModified / 1000
  check(photo.original.bytes == sizeBytes && (photo.original.modified == modified * 1000 || Os.lstat(path).st_ctime == modified))
  if (photo.format == null && photo.type != "BMP" || photo.type == "PNG" && file.animatedPng()) {
    throw Issue(R.string.images_unsupported)
  }
  return photo
}

private fun Canvas.stamp(mark: Watermark) {
  val text = mark.text.trim()
  if (text.isEmpty()) return
  val edge = minOf(width, height)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = Typeface.DEFAULT_BOLD
    textSize = edge * mark.size / 100f
  }
  val inset = edge * .04f
  val max = width - 2 * inset
  val measured = paint.measureText(text)
  if (measured > max) paint.textSize *= max / measured
  val x = inset + (max - paint.measureText(text)) * (mark.anchor % 3) / 2f
  val y = inset - paint.ascent() + (height - 2 * inset - paint.descent() + paint.ascent()) * (mark.anchor / 3) / 2f
  paint.style = Paint.Style.STROKE
  paint.strokeJoin = Paint.Join.ROUND
  paint.strokeWidth = paint.textSize / 12f
  paint.color = Color.argb(mark.alpha * 2, 0, 0, 0)
  drawText(text, x, y, paint)
  paint.style = Paint.Style.FILL
  paint.color = Color.argb(mark.alpha * 255 / 100, 255, 255, 255)
  drawText(text, x, y, paint)
}

private fun Recipe.render(photo: Photo, inspect: ((Bitmap) -> Unit)?): Bitmap {
  val rotated = turns % 2 != 0
  val width = if (rotated) photo.height else photo.width
  val height = if (rotated) photo.width else photo.height
  val desired = if (crop == Aspect.Original) width.toDouble() / height else crop.w.toDouble() / crop.h
  val trimmedWidth = minOf(width, (height * desired).roundToInt()).coerceAtLeast(1)
  val trimmedHeight = minOf(height, (width / desired).roundToInt()).coerceAtLeast(1)
  val factor = if (resize.edge > 0) minOf(1f, resize.edge.toFloat() / maxOf(trimmedWidth, trimmedHeight))
    else resize.percent / 100f
  val w = (photo.width * factor).roundToInt().coerceAtLeast(1)
  val h = (photo.height * factor).roundToInt().coerceAtLeast(1)
  val divisor = if (Build.VERSION.SDK_INT >= 28) 12 else 30
  if (w.toLong() * h > minOf(20_000_000L, Runtime.getRuntime().maxMemory() / divisor)) {
    throw Issue(R.string.images_smaller)
  }
  val bitmap = try {
    photo.decode(File(photo.original.path), w, h)
  } catch (_: Exception) {
    throw Issue(R.string.images_unsupported)
  }
  val white = format == Encoding.JPEG && bitmap.hasAlpha()
  if (!white && turns == 0 && crop == Aspect.Original && watermark.text.isBlank() && bitmap.width == w && bitmap.height == h) return bitmap
  try {
    if (white) inspect?.invoke(bitmap)
    val outWidth = (trimmedWidth * factor).roundToInt().coerceAtLeast(1)
    val outHeight = (trimmedHeight * factor).roundToInt().coerceAtLeast(1)
    val copy = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
    if (white) copy.eraseColor(Color.WHITE)
    val canvas = Canvas(copy)
    val fullWidth = if (rotated) h else w
    val fullHeight = if (rotated) w else h
    val x = (fullWidth - outWidth) * (anchor % 3)
    val y = (fullHeight - outHeight) * (anchor / 3)
    canvas.save()
    canvas.translate(fullWidth / 2f - x / 2f, fullHeight / 2f - y / 2f)
    canvas.rotate(turns * 90f)
    canvas.drawBitmap(bitmap, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
    canvas.restore()
    canvas.stamp(watermark)
    return copy
  } finally {
    bitmap.recycle()
  }
}

private class Counter : OutputStream() {
  var count = 0L
  override fun write(value: Int) { count++ }
  override fun write(data: ByteArray, off: Int, len: Int) { count += len }
}

private fun dimensions(width: Int, height: Int): String {
  tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
  val divisor = gcd(width, height)
  val ratio = if (maxOf(width, height) / divisor <= 64) "${width / divisor}:${height / divisor}"
    else "%.2f:1".format(width.toDouble() / height)
  return "$width × $height · $ratio"
}

private class Encoded(val dimensions: String, val quality: Int)

private suspend fun Recipe.encode(
  photo: Photo, stage: File, cap: Long = if (format == Encoding.PNG) 0L else limit * 1024L,
  inspect: ((Bitmap) -> Unit)? = null,
): Encoded {
  val job = currentCoroutineContext()
  job.ensureActive()
  var bitmap = render(photo, inspect)
  val codec = format.codec
  fun size(q: Int): Long {
    job.ensureActive()
    val sink = Counter()
    check(bitmap.compress(codec, q, sink))
    return sink.count
  }
  try {
    var q = quality
    if (cap > 0L && size(q) > cap) {
      val floor = minOf(q, 55)
      var bytes = size(floor)
      while (bytes > cap) {
        val scale = sqrt(cap.toDouble() / bytes) * .93
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        if (w == bitmap.width && h == bitmap.height) throw Issue(R.string.share_too_small)
        val smaller = Bitmap.createScaledBitmap(bitmap, w, h, true)
        bitmap.recycle()
        bitmap = smaller
        bytes = size(floor)
      }
      var high = q
      q = floor
      while (q < high) {
        val mid = (q + high + 1) / 2
        if (size(mid) <= cap) q = mid else high = mid - 1
      }
    }
    job.ensureActive()
    stage.outputStream().use {
      check(bitmap.compress(codec, q, it))
      it.fd.sync()
    }
    check(stage.length() > 0L && (cap == 0L || stage.length() <= cap))
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(stage.path, bounds)
    check(bounds.outWidth == bitmap.width && bounds.outHeight == bitmap.height)
    return Encoded(dimensions(bitmap.width, bitmap.height), q)
  } finally {
    bitmap.recycle()
  }
}

internal suspend fun Recipe.sample(repo: FileRepository, entry: FileEntry): Sample {
  val photo = entry.original(repo.root)
  val stage = File.createTempFile("sample", ".tmp", repo.context.cacheDir)
  try {
    var transparent = false
    val after = encode(photo, stage) { bitmap ->
      val row = IntArray(bitmap.width.coerceAtMost(4096))
      for (y in 0 until bitmap.height) {
        for (x in 0 until bitmap.width step row.size) {
          val n = minOf(row.size, bitmap.width - x)
          bitmap.getPixels(row, 0, n, x, y, n, 1)
          if ((0 until n).any { row[it] ushr 24 != 255 }) {
            transparent = true
            return@encode
          }
        }
      }
    }
    currentCoroutineContext().ensureActive()
    check(photo.original.matches())
    val image = ThumbnailLoader.image(stage, 1440, 1_500_000).asImageBitmap()
    return Sample(image, dimensions(photo.width, photo.height), after.dimensions, stage.length(), transparent)
  } finally {
    stage.delete()
  }
}

internal class SharedPhoto(val copy: StorageItem, val dimensions: String, val quality: Int, val gps: Boolean)

internal suspend fun Recipe.attach(
  repo: FileRepository, entries: List<FileEntry>, destination: File, total: Long, gps: Boolean, progress: (Int) -> Unit,
): List<SharedPhoto> {
  require(format != Encoding.PNG)
  val weights = entries.map { sqrt(it.sizeBytes.coerceAtLeast(1L).toDouble()) }
  var remaining = weights.sum()
  var bytes = total
  val results = arrayOfNulls<SharedPhoto>(entries.size)
  // give unused space from simpler photos to the larger ones
  for ((done, index) in entries.indices.sortedBy { weights[it] }.withIndex()) {
    currentCoroutineContext().ensureActive()
    progress(done)
    val entry = entries[index]
    val photo = entry.original(repo.root)
    val position = photo.exif?.latLong?.takeIf { gps }
    val count = entries.size - done
    val portion = if (count == 1) bytes else (bytes * (.4 / count + .6 * weights[index] / remaining)).toLong()
    val minimum = minOf(bytes / count, if (position != null) 1024L else if (format == Encoding.JPEG) 768L else 128L)
    val cap = maxOf(minimum, portion).let { if (limit > 0) minOf(limit * 1024L, it) else it }
    val name = entry.name.substringBeforeLast('.').trim().ifBlank { "FenoX" }
    val leaf = "$name.${format.extension}".takeIf(FileOperations::isValidName) ?: "FenoX.${format.extension}"
    val file = FileOperations.uniqueDestination(destination, leaf, false)
    if (cap <= 0) throw Issue(R.string.share_too_small)
    if (destination.usableSpace < 2 * minOf(cap, 16L * 1024 * 1024)) throw Issue(R.string.archive_space)
    var result = encode(photo, file, cap)
    if (position != null) {
      val before = file.length()
      fun locate() {
        ExifInterface(file).apply {
          setLatLong(position[0], position[1])
          saveAttributes()
        }
      }
      locate()
      if (file.length() > cap) {
        val allowance = cap - (file.length() - before)
        if (allowance <= 0) throw Issue(R.string.share_too_small)
        val adjusted = encode(photo, file, allowance)
        locate()
        result = adjusted
      }
      check(ExifInterface(file).latLong != null)
    }
    val copy = file.snapshot()
    check(copy.bytes in 1L..cap && photo.original.matches())
    bytes -= copy.bytes
    remaining -= weights[index]
    results[index] = SharedPhoto(copy, result.dimensions, result.quality, position != null)
  }
  return results.requireNoNulls().toList()
}

internal suspend fun Recipe.save(repo: FileRepository, entry: FileEntry, folder: File, parent: String, name: String? = null): Output {
  try {
    val photo = entry.original(repo.root)
    check(folder.available(repo.root) && stamp(folder.path, true) == parent)
    val stage = File.createTempFile(".fenox-", ".part", folder)
    val identity = stamp(stage.path, true)
    try {
      checkNotNull(identity)
      encode(photo, stage)
      val base = entry.name.substringBeforeLast('.').trim().ifEmpty { "FenoX" }
      val target = FileOperations.uniqueDestination(folder, name ?: "$base.${format.extension}", false)
      check(FileOperations.isValidName(target.name))
      val job = currentCoroutineContext()
      job.ensureActive()
      Trash.transfer(stage, target, false) {
        job.ensureActive()
        photo.original.matches() && !TransferService.inUse(entry.path) &&
          stamp(folder.path, true) == parent && stamp(stage.path, true) == identity
      }
      return Output(entry, target.snapshot())
    } finally {
      if (identity != null && stamp(stage.path, true) == identity) stage.delete()
    }
  } catch (error: Throwable) {
    return Output(entry, null, error.problem())
  }
}
