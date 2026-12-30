package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.system.Os
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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

internal data class Recipe(
  val format: Encoding,
  val resize: Resize = Resize(2048),
  val quality: Int = 85,
  val limit: Int = 0,
  val turns: Int = 0,
)

internal class Sample(val image: ImageBitmap, val before: String, val after: String, val bytes: Long)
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

private fun Recipe.render(photo: Photo): Bitmap {
  val factor = if (resize.edge > 0) minOf(1f, resize.edge.toFloat() / maxOf(photo.width, photo.height))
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
  if (!white && turns == 0 && bitmap.width == w && bitmap.height == h) return bitmap
  try {
    val rotated = turns % 2 != 0
    val copy = Bitmap.createBitmap(if (rotated) h else w, if (rotated) w else h, Bitmap.Config.ARGB_8888)
    if (white) copy.eraseColor(Color.WHITE)
    val canvas = Canvas(copy)
    canvas.translate(copy.width / 2f, copy.height / 2f)
    canvas.rotate(turns * 90f)
    canvas.drawBitmap(bitmap, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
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

private suspend fun Recipe.encode(photo: Photo, stage: File): String {
  val job = currentCoroutineContext()
  job.ensureActive()
  var bitmap = render(photo)
  val codec = format.codec
  val cap = if (format == Encoding.PNG) 0L else limit * 1024L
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
        if (w == bitmap.width && h == bitmap.height) throw Issue(R.string.images_smaller)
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
    return "${bitmap.width} × ${bitmap.height}"
  } finally {
    bitmap.recycle()
  }
}

internal suspend fun Recipe.sample(repo: FileRepository, entry: FileEntry): Sample {
  val photo = entry.original(repo.root)
  val stage = File.createTempFile("sample", ".tmp", repo.context.cacheDir)
  try {
    val dimensions = encode(photo, stage)
    currentCoroutineContext().ensureActive()
    check(photo.original.matches())
    val image = ThumbnailLoader.image(stage, 1440, 1_500_000).asImageBitmap()
    return Sample(image, photo.dimensions, dimensions, stage.length())
  } finally {
    stage.delete()
  }
}

internal suspend fun Recipe.save(repo: FileRepository, entry: FileEntry, folder: File, parent: String): Output {
  try {
    val photo = entry.original(repo.root)
    check(folder.available(repo.root) && stamp(folder.path, true) == parent)
    val stage = File.createTempFile(".fenox-", ".part", folder)
    val identity = stamp(stage.path, true)
    try {
      checkNotNull(identity)
      encode(photo, stage)
      val base = entry.name.substringBeforeLast('.').trim().ifEmpty { "FenoX" }
      val target = FileOperations.uniqueDestination(folder, "$base.${format.extension}", false)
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
