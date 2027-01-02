package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFCloneUtility
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.BitSet
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class OcrCounts(val added: Int, val existing: Int, val overlap: Int, val empty: Int) {
  val total get() = added + existing + overlap + empty
}

private val marker = COSName.getPDFName("FenoXOCR")
private const val grid = 256

private class PageText {
  var text = false
  var image = false
  var layer = false
  var overlap = false
  var mask: BitSet? = null
  var width = 0f
  var height = 0f

  fun glyph(position: TextPosition, previous: PageText?) {
    val size = position.height
    val advance = position.width
    val x = position.x
    val y = position.y
    if (!size.isFinite() || !advance.isFinite() || !x.isFinite() || !y.isFinite() ||
      width <= 0 || height <= 0 || size <= 0) {
      overlap = true
      return
    }
    fun col(value: Float) = value * grid / width
    fun row(value: Float) = value * grid / height
    if (previous != null) {
      val center = col(x + advance / 2).toInt().coerceIn(0, grid - 1)
      val line = row(y - size / 2).toInt().coerceIn(0, grid - 1)
      if (previous.mask?.get(line * grid + center) == true) overlap = true
      return
    }
    val bits = mask ?: BitSet().also { mask = it }
    val left = floor(col(minOf(x, x + advance) - size * .35f)).toInt().coerceIn(0, grid)
    val right = ceil(col(maxOf(x, x + advance) + size * .35f)).toInt().coerceIn(0, grid)
    val top = floor(row(y - size * 1.65f)).toInt().coerceIn(0, grid)
    val bottom = ceil(row(y + size * .6f)).toInt().coerceIn(0, grid)
    if (left < right) for (line in top until bottom) bits.set(line * grid + left, line * grid + right)
  }

  fun erase(bitmap: Bitmap) {
    val used = mask ?: return
    val paint = Paint().apply { color = Color.WHITE }
    val canvas = Canvas(bitmap)
    val w = bitmap.width.toFloat() / grid
    val h = bitmap.height.toFloat() / grid
    var index = used.nextSetBit(0)
    while (index >= 0) {
      val line = index / grid
      val end = minOf((line + 1) * grid, used.nextClearBit(index))
      canvas.drawRect((index % grid) * w, line * h, (end - line * grid) * w, (line + 1) * h, paint)
      index = used.nextSetBit(end)
    }
  }
}

private suspend fun PDDocument.textPages(mixed: Boolean, originals: List<PageText>? = null): List<PageText> {
  val context = currentCoroutineContext()
  val result = List(numberOfPages) { PageText() }
  object : PDFTextStripper() {
    private val current get() = result[getCurrentPageNo() - 1]
    override fun startPage(page: PDPage) {
      context.ensureActive()
      val box = page.cropBox
      val rotated = page.rotation % 180 != 0
      current.width = if (rotated) box.height else box.width
      current.height = if (rotated) box.width else box.height
      current.layer = page.cosObject.getBoolean(marker, false)
    }
    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
      if (mixed && originals == null && !current.image) {
        if (operator.name == "BI") current.image = true
        if (operator.name == "Do") {
          val name = operands.firstOrNull() as? COSName
          if (name != null && resources?.getXObject(name) is PDImageXObject) current.image = true
        }
      }
      super.processOperator(operator, operands)
    }
    override fun processTextPosition(text: TextPosition) {
      if (text.unicode.isNullOrBlank()) return
      val page = current
      page.text = true
      if (originals == null) {
        val mode = graphicsState.textState.renderingMode
        if (mode == RenderingMode.NEITHER || mode == RenderingMode.NEITHER_CLIP) page.layer = true
        if (mixed && !page.layer && !page.overlap) page.glyph(text, null)
      } else {
        val original = originals[getCurrentPageNo() - 1]
        if (mixed && original.text && !page.overlap) page.glyph(text, original)
      }
    }
    override fun endPage(page: PDPage) {
      if (current.layer || !current.image || current.overlap) current.mask = null
    }
    override fun writePage() = Unit
  }.getText(this)
  return result
}

// import only tesseract's invisible text and unicode font, never the temporary rendered image
private fun PDPage.addText(document: PDDocument, source: PDPage, cloner: PDFCloneUtility) {
  val layer = PDFormXObject(document)
  val box = source.mediaBox
  layer.setBBox(box)
  val fonts = checkNotNull(source.resources.cosObject.getDictionaryObject(COSName.FONT))
  layer.resources = PDResources().apply { cosObject.setItem(COSName.FONT, cloner.cloneForNewDocument(fonts)) }
  val parser = PDFStreamParser(source)
  parser.parse()
  val tokens = parser.tokens
  layer.cosObject.createOutputStream(COSName.FLATE_DECODE).use { output ->
    val writer = ContentStreamWriter(output)
    var start = -1
    var invisible = false
    for ((index, token) in tokens.withIndex()) {
      if (token !is Operator) continue
      when (token.name) {
        "BT" -> { start = index; invisible = false }
        "Tr" -> invisible = (tokens[index - 1] as COSNumber).intValue() == 3
        "ET" -> {
          check(start >= 0 && invisible)
          writer.writeTokens(tokens.subList(start, index + 1))
          start = -1
        }
      }
    }
  }
  val matrix = prepareLayer(box.width, box.height)
  PDPageContentStream(document, this, PDPageContentStream.AppendMode.APPEND, true, true).use {
    it.saveGraphicsState()
    it.transform(matrix)
    it.drawForm(layer)
    it.restoreGraphicsState()
  }
  cosObject.setBoolean(marker, true)
}

internal suspend fun PDDocument.recognize(
  context: Context, source: File, memory: MemoryUsageSetting, language: String, mixed: Boolean, progress: (Int) -> Unit,
): OcrCounts {
  val existing = textPages(mixed)
  var kept = 0
  var overlap = 0
  val scans = mutableListOf<Int>()
  for ((index, page) in existing.withIndex()) when {
    page.layer || page.overlap -> overlap++
    page.text && (!mixed || !page.image) -> kept++
    else -> scans += index
  }
  if (scans.isEmpty()) return OcrCounts(0, kept, overlap, 0)
  val layer = File.createTempFile("layer", ".pdf", context.cacheDir)
  val jpeg = File(context.cacheDir, layer.name + ".jpg")
  try {
    Recognition(context, language).scan {
      renderScan(layer, jpeg, scans.size) { position ->
        val index = scans[position]
        progress(index)
        val image = ThumbnailLoader.page(ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY), index, 2400).first
        try {
          existing[index].erase(image)
          image
        } catch (e: Throwable) {
          image.recycle()
          throw e
        }
      }
    }
    currentCoroutineContext().ensureActive()
    PDDocument.load(layer, memory).use { recognized ->
      check(recognized.numberOfPages == scans.size)
      val found = recognized.textPages(mixed, scans.map { existing[it] })
      var added = 0
      var empty = 0
      val cloner = PDFCloneUtility(this)
      val originals = pages.toList()
      for ((position, page) in recognized.pages.withIndex()) {
        currentCoroutineContext().ensureActive()
        when {
          !found[position].text -> empty++
          found[position].overlap -> overlap++
          else -> {
            originals[scans[position]].addText(this, page, cloner)
            added++
          }
        }
      }
      return OcrCounts(added, kept, overlap, empty).also { check(it.total == numberOfPages) }
    }
  } finally {
    jpeg.delete()
    layer.delete()
  }
}
