package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.StringWriter
import java.util.UUID
import kotlinx.coroutines.*

internal data class Quote(
  val page: Int, val text: String, val comment: String,
  val regions: List<Rect> = emptyList(), val origin: String = "", val author: String = "",
)

internal class Margins(val items: List<Quote>, val editable: Boolean, val signed: Boolean, val incomplete: Boolean)

private val quads = COSName.getPDFName("QuadPoints")
private val nameKey = COSName.getPDFName("NM")
private val authorKey = COSName.getPDFName("T")
private val markup = setOf("Highlight", "Underline", "StrikeOut", "Squiggly")
private val comments = markup + setOf("Text", "FreeText", "Stamp", "Ink", "Square", "Circle", "Line", "Polygon", "PolyLine", "Caret")

private fun PDPage.regions(data: COSDictionary, rect: PDRectangle?): List<Rect> {
  val points = data.getCOSArray(quads)
  if (points != null && points.size() in 8..16384 && points.size() % 8 == 0) {
    val result = mutableListOf<Rect>()
    for (i in 0 until points.size() step 8) {
      val values = FloatArray(8) { (points.getObject(i + it) as? COSNumber)?.floatValue() ?: Float.NaN }
      if (!values.all { it.isFinite() }) continue
      val x = minOf(values[0], values[2], values[4], values[6])
      val y = minOf(values[1], values[3], values[5], values[7])
      val right = maxOf(values[0], values[2], values[4], values[6])
      val top = maxOf(values[1], values[3], values[5], values[7])
      area(PDRectangle(x, y, right - x, top - y))?.let(result::add)
    }
    if (result.isNotEmpty()) return result
  }
  return listOfNotNull(rect?.let { area(it) })
}

private class Highlights(private val job: Job, notes: List<Quote>) : PDFTextStripper() {
  private val pages = notes.indices.filter { notes[it].regions.isNotEmpty() }.groupBy { notes[it].page }
  private val regions = notes.map { it.regions }
  private val bands = Array(64) { mutableListOf<Pair<Int, Rect>>() }
  private var active = false
  private var checks = 0
  private var total = 0
  val values = mutableMapOf<Int, StringBuilder>()

  private fun band(y: Float) = (y * bands.size).toInt().coerceIn(bands.indices)

  override fun startPage(page: PDPage) {
    job.ensureActive()
    val targets = pages[getCurrentPageNo() - 1].orEmpty()
    active = targets.isNotEmpty()
    bands.forEach { it.clear() }
    for (index in targets) for (rect in regions[index]) {
      val entry = index to rect
      for (i in band(rect.top)..band(rect.bottom)) bands[i].add(entry)
    }
  }

  private var gap = 0
  private val gaps = mutableMapOf<Int, Int>()

  override fun writeWordSeparator() { gap++ }
  override fun writeLineSeparator() { gap++ }

  override fun writeString(word: String, positions: MutableList<TextPosition>) {
    if (!active) return
    job.ensureActive()
    for (glyph in positions) {
      val point = glyph.bounds()?.center ?: continue
      var last = -1
      for ((index, box) in bands[band(point.y)]) {
        bound(++checks <= 15000000)
        if (index == last || !box.contains(point)) continue
        last = index
        val text = values.getOrPut(index) { StringBuilder() }
        val value = glyph.unicode.orEmpty()
        if (text.isNotEmpty() && gaps[index] != gap) text.append(' ')
        gaps[index] = gap
        total += value.length
        bound(total <= 1500000 && text.length + value.length <= 131072)
        text.append(value)
      }
    }
  }
}

internal fun PDDocument.margins(job: Job): Margins {
  check(currentAccessPermission.canExtractContent())
  val signed = signatureDictionaries.isNotEmpty()
  val editable = !signed && !isEncrypted && currentAccessPermission.canModifyAnnotations() &&
    documentCatalog.getAcroForm(null)?.hasXFA() != true
  val items = mutableListOf<Quote>()
  var chars = 0
  var boxes = 0
  for ((index, page) in pages.withIndex()) {
    job.ensureActive()
    for ((id, item) in page.annotations.withIndex()) {
      if (item.isHidden || item.isInvisible || item.isNoView || item.subtype !in comments) continue
      val note = item.contents.orEmpty().trim()
      val author = item.cosObject.getString(authorKey).orEmpty().trim()
      val regions = if (item.subtype in markup) page.regions(item.cosObject, item.rectangle) else emptyList()
      if (note.isEmpty() && regions.isEmpty()) continue
      chars += note.length + author.length
      boxes += regions.size
      bound(items.size < 5000 && chars <= 1500000 && boxes <= 32768)
      items += Quote(index, "", note, regions, "$index:$id", author)
    }
  }
  var incomplete = false
  if (boxes > 0) {
    val highlights = Highlights(job, items)
    try {
      highlights.sortByPosition = true
      highlights.writeText(this, StringWriter())
      for ((index, text) in highlights.values) items[index] = items[index].copy(text = text.toString().trim())
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      incomplete = true
    }
  }
  return Margins(items, editable, signed, incomplete)
}

private fun PDPage.pdf(point: Offset): Offset {
  val crop = cropBox
  val (x, y) = when (rotation) {
    90 -> point.y to (1f - point.x)
    180 -> (1f - point.x) to (1f - point.y)
    270 -> (1f - point.y) to point.x
    else -> point.x to point.y
  }
  return Offset(crop.lowerLeftX + x * crop.width, crop.upperRightY - y * crop.height)
}

private fun floats(vararg values: Float) = COSArray().apply { for (value in values) add(COSFloat(value)) }

private fun PDPage.note(item: Quote, id: String, slot: Int): COSDictionary {
  val data = COSDictionary()
  data.setItem(COSName.TYPE, COSName.getPDFName("Annot"))
  data.setString(nameKey, id)
  data.setInt(COSName.getPDFName("F"), 4)
  if (item.regions.isNotEmpty()) {
    data.setItem(COSName.SUBTYPE, COSName.getPDFName("Highlight"))
    data.setItem(COSName.getPDFName("C"), floats(1f, .85f, .1f))
    data.setString(COSName.CONTENTS, item.comment.ifBlank { item.text })
    val points = COSArray()
    var x = Float.POSITIVE_INFINITY
    var y = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var top = Float.NEGATIVE_INFINITY
    for (rect in item.regions) {
      for (point in listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight)) {
        val p = pdf(point)
        require(p.x.isFinite() && p.y.isFinite())
        x = minOf(x, p.x)
        y = minOf(y, p.y)
        right = maxOf(right, p.x)
        top = maxOf(top, p.y)
        points.add(COSFloat(p.x))
        points.add(COSFloat(p.y))
      }
    }
    data.setItem(quads, points)
    data.setItem(COSName.RECT, floats(x, y, right, top))
  } else {
    val crop = cropBox
    val size = minOf(20f, crop.width / 4, crop.height / 4)
    require(size > 0f)
    val below = (crop.height / (size + 2f)).toInt().coerceAtLeast(1)
    val x = crop.lowerLeftX + (slot / below * (size + 2f)).coerceAtMost(crop.width - size)
    val y = crop.upperRightY - (slot % below * (size + 2f)) - size
    data.setItem(COSName.SUBTYPE, COSName.getPDFName("Text"))
    data.setItem(COSName.RECT, floats(x, y, x + size, y + size))
    data.setString(COSName.CONTENTS, listOf(item.text, item.comment).filter { it.isNotBlank() }.joinToString("\n\n"))
  }
  return data
}

internal suspend fun File.annotate(context: Context, target: File, notes: List<Quote>) {
  val expected = mutableMapOf<String, Pair<Int, String>>()
  val groups = notes.filter { it.origin.isEmpty() }.groupBy { it.page }
  require(groups.isNotEmpty())
  document(context).use { doc ->
    check(doc.currentAccessPermission.canModifyAnnotations())
    for ((index, entries) in groups) {
      currentCoroutineContext().ensureActive()
      val page = doc.getPage(index)
      val list = COSArray()
      page.cosObject.getCOSArray(COSName.ANNOTS)?.let { list.addAll(it) }
      for ((slot, item) in entries.withIndex()) {
        val id = UUID.randomUUID().toString()
        val data = page.note(item, id, slot)
        expected[id] = index to checkNotNull(data.getString(COSName.CONTENTS))
        list.add(data)
      }
      page.cosObject.setItem(COSName.ANNOTS, list)
    }
    currentCoroutineContext().ensureActive()
    doc.save(target)
  }
  target.document(context).use { doc ->
    for (index in groups.keys) {
      currentCoroutineContext().ensureActive()
      for (item in doc.getPage(index).annotations) {
        val name = item.cosObject.getString(nameKey) ?: continue
        val value = expected.remove(name) ?: continue
        check(value.first == index && value.second == item.contents && item.rectangle != null)
      }
    }
  }
  check(expected.isEmpty())
}
