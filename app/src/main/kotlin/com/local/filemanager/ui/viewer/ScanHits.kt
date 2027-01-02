package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.geometry.Rect
import com.local.filemanager.data.Recognition
import com.local.filemanager.data.Word
import com.local.filemanager.data.words
import java.text.Normalizer
import kotlinx.coroutines.*

private fun String.compact() = Normalizer.normalize(this, Normalizer.Form.NFKD).filterNot {
  it.isWhitespace() || it == '\u00ad' || it.category == CharCategory.NON_SPACING_MARK
}.lowercase()

internal fun Word.normalized(image: Bitmap, rotation: Int): Rect {
  val left = box.left.toFloat() / image.width
  val top = box.top.toFloat() / image.height
  val right = box.right.toFloat() / image.width
  val bottom = box.bottom.toFloat() / image.height
  return when (rotation) {
    90 -> Rect(top, 1f - right, bottom, 1f - left)
    180 -> Rect(1f - right, 1f - bottom, 1f - left, 1f - top)
    270 -> Rect(1f - bottom, left, 1f - top, right)
    else -> Rect(left, top, right, bottom)
  }
}

internal fun Bitmap.turned(rotation: Int): Bitmap {
  if (rotation == 0) return this
  val matrix = Matrix().apply { setRotate(rotation.toFloat()) }
  return Bitmap.createBitmap(this, 0, 0, width, height, matrix, false)
}

internal suspend fun PdfOrigin.scanned(
  reader: Recognition, query: String, rotation: Int, progress: (Int) -> Unit,
): Pair<List<PdfMatch>, List<Int>> = reader.scan {
  val hits = mutableListOf<PdfMatch>()
  val issues = mutableListOf<Int>()
  val target = query.compact()
  require(target.isNotEmpty())
  for (page in 0 until count) {
    currentCoroutineContext().ensureActive()
    if (hits.size >= pdfLimit) break
    progress(page)
    try {
      val source = preview(page)
      val frame = try { source.turned(rotation) } finally { if (rotation != 0) source.recycle() }
      try {
        val sections = words(frame)
        if (sections.isEmpty()) issues.add(page)
        val offsets = ArrayList<Int>()
        val body = buildString {
          for ((index, section) in sections.withIndex()) {
            val term = section.text.compact()
            check(length + term.length <= 120000)
            repeat(term.length) { offsets += index }
            append(term)
          }
        }
        var from = 0
        while (hits.size < pdfLimit) {
          currentCoroutineContext().ensureActive()
          val start = body.indexOf(target, from)
          if (start < 0) break
          val end = start + target.length
          val part = sections.subList(offsets[start], offsets[end - 1] + 1)
          val boxes = part.map { it.normalized(frame, rotation) }
          val excerpt = part.joinToString(" ") { it.text }
          hits += PdfMatch(page, boxes, 0f, excerpt, 0, excerpt.length, part.any { it.confidence < 72f })
          from = end
        }
      } finally { frame.recycle() }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { issues.add(page) }
    progress(page + 1)
  }
  hits to issues
}
