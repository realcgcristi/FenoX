package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import com.googlecode.tesseract.android.TessBaseAPI
import com.local.filemanager.transfer.TransferService
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class Word(val text: String, val box: Rect, val confidence: Float)

internal fun screenshot(file: File): Bitmap {
  val budget = minOf(12_000_000L, Runtime.getRuntime().maxMemory() / 16).toInt()
  val edge = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 8192 else 4096
  return ThumbnailLoader.image(file, edge, budget)
}

internal fun Bitmap.region(x: Float, y: Float, endX: Float, endY: Float, padding: Float = 1f): Rect? {
  val box = Rect(
    floor(minOf(x, endX) - padding).toInt().coerceAtLeast(0),
    floor(minOf(y, endY) - padding).toInt().coerceAtLeast(0),
    ceil(maxOf(x, endX) + padding).toInt().coerceAtMost(width),
    ceil(maxOf(y, endY) + padding).toInt().coerceAtMost(height),
  )
  return box.takeUnless { it.isEmpty }
}

private fun Bitmap.opaque(w: Int, h: Int): Bitmap {
  val copy = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
  copy.eraseColor(Color.WHITE)
  Canvas(copy).drawBitmap(this, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
  copy.setHasAlpha(false)
  return copy
}

internal suspend fun Recognition.words(source: Bitmap): List<Word> = scan { words(source) }

internal suspend fun Recognition.Reader.words(source: Bitmap): List<Word> {
  val scale = ThumbnailLoader.scale(source.width, source.height, 4096, 3_000_000).coerceAtMost(1f)
  val w = (source.width * scale).roundToInt().coerceAtLeast(1)
  val h = (source.height * scale).roundToInt().coerceAtLeast(1)
  val sx = source.width.toFloat() / w
  val sy = source.height.toFloat() / h
  val api = session()
  api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
  val image = source.opaque(w, h)
  try {
    api.setImage(image)
    if (api.getUTF8Text().isNullOrBlank()) return emptyList()
    val iterator = api.getResultIterator() ?: return emptyList()
    val level = TessBaseAPI.PageIteratorLevel.RIL_WORD
    val words = ArrayList<Word>()
    try {
      iterator.begin()
      do {
        currentCoroutineContext().ensureActive()
        val text = iterator.getUTF8Text(level)?.trim().orEmpty()
        val bounds = iterator.getBoundingRect(level) ?: continue
        if (text.isEmpty() || bounds.isEmpty) continue
        val box = source.region(
          bounds.left * sx, bounds.top * sy, bounds.right * sx, bounds.bottom * sy,
          maxOf(2f, bounds.height() * sy * 0.12f),
        ) ?: continue
        words.add(Word(text, box, iterator.confidence(level)))
      } while (iterator.next(level))
    } finally {
      iterator.delete()
    }
    return words
  } finally {
    api.clear()
    image.recycle()
  }
}

internal fun Bitmap.flatten(boxes: List<Rect>): Bitmap {
  require(boxes.isNotEmpty())
  val copy = opaque(width, height)
  val canvas = Canvas(copy)
  val paint = Paint().apply { color = Color.BLACK; isAntiAlias = false }
  for (box in boxes) {
    require(!box.isEmpty && box.left >= 0 && box.top >= 0 && box.right <= width && box.bottom <= height)
    canvas.drawRect(box, paint)
  }
  return copy
}

internal suspend fun Bitmap.redacted(context: Context, folder: File?): File {
  val dir = folder ?: File(context.cacheDir, "redacted").also { cache ->
    check(cache.isDirectory || cache.mkdirs())
    val expired = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
    cache.listFiles()?.filter { it.lastModified() < expired }?.forEach { it.delete() }
  }
  val stage = if (folder == null) File.createTempFile("FenoX-", ".png", dir)
    else File.createTempFile(".fenox-", ".part", dir)
  var keep = false
  try {
    stage.outputStream().use {
      check(compress(Bitmap.CompressFormat.PNG, 100, it))
      it.fd.sync()
    }
    currentCoroutineContext().ensureActive()
    if (folder == null) {
      keep = true
      return stage
    }
    val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())
    val target = FileOperations.uniqueDestination(dir, "FenoX $stamp.png", false)
    check(target.createNewFile())
    if (!stage.renameTo(target)) {
      target.delete()
      error("rename")
    }
    FileRepository(context).notifyFilesChanged(listOf(target.path))
    TransferService.changed()
    return target
  } finally {
    if (!keep) stage.delete()
  }
}
