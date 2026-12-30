package com.local.filemanager.data

import android.content.Context
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.contentstream.operator.Operator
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
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private suspend fun PDDocument.textPages(): BooleanArray {
  val context = currentCoroutineContext()
  val result = BooleanArray(numberOfPages)
  object : PDFTextStripper() {
    override fun startPage(page: PDPage) { context.ensureActive() }
    override fun processTextPosition(text: TextPosition) {
      if (!text.unicode.isNullOrBlank()) result[getCurrentPageNo() - 1] = true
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
}

internal suspend fun PDDocument.recognize(
  context: Context, source: File, memory: MemoryUsageSetting, language: String, progress: (Int) -> Unit,
): Int {
  val existing = textPages()
  val scans = existing.indices.filterNot { existing[it] }
  if (scans.isEmpty()) return -1
  val layer = File.createTempFile("layer", ".pdf", context.cacheDir)
  val jpeg = File(context.cacheDir, layer.name + ".jpg")
  try {
    Recognition(context, language).scan {
      renderScan(layer, jpeg, scans.size) { position ->
        val index = scans[position]
        progress(index)
        ThumbnailLoader.page(ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY), index, 2400).first
      }
    }
    currentCoroutineContext().ensureActive()
    PDDocument.load(layer, memory).use { recognized ->
      check(recognized.numberOfPages == scans.size)
      val found = recognized.textPages()
      val cloner = PDFCloneUtility(this)
      val originals = pages.toList()
      for ((position, page) in recognized.pages.withIndex()) {
        currentCoroutineContext().ensureActive()
        if (found[position]) originals[scans[position]].addText(this, page, cloner)
      }
      return found.count { it }
    }
  } finally {
    jpeg.delete()
    layer.delete()
  }
}
