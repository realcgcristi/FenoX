package com.local.filemanager.ui.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Rect
import com.local.filemanager.transfer.stamp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.StringWriter
import java.util.IdentityHashMap
import kotlinx.coroutines.*

internal class Chapter(val title: String, val page: Int, val depth: Int)
internal class PageLink(val area: Rect, val page: Int? = null, val url: Uri? = null)

internal fun PDPage.area(rect: PDRectangle): Rect? {
  val crop = cropBox
  val x = (rect.lowerLeftX - crop.lowerLeftX) / crop.width
  val x2 = (rect.upperRightX - crop.lowerLeftX) / crop.width
  val y = (crop.upperRightY - rect.upperRightY) / crop.height
  val y2 = (crop.upperRightY - rect.lowerLeftY) / crop.height
  val area = when (rotation) {
    90 -> Rect(1f - y2, x, 1f - y, x2)
    180 -> Rect(1f - x2, 1f - y2, 1f - x, 1f - y)
    270 -> Rect(y, 1f - x2, y2, 1f - x)
    else -> Rect(x, y, x2, y2)
  }.intersect(Rect(0f, 0f, 1f, 1f))
  return area.takeIf { it.width.isFinite() && it.height.isFinite() && !it.isEmpty }
}

private fun PDDocument.link(source: PDPage, item: PDAnnotationLink): PageLink? {
  if (item.isHidden || item.isInvisible || item.isNoView) return null
  val area = source.area(item.rectangle ?: return null) ?: return null
  val action = item.action
  if (action is PDActionURI) {
    val value = action.getURI() ?: return null
    if (value.length > 4096 || value.any { it.isISOControl() || it == '\\' }) return null
    val uri = Uri.parse(value).normalizeScheme()
    if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank() || uri.userInfo != null) return null
    return PageLink(area, url = uri)
  }
  val target = (action as? PDActionGoTo)?.destination ?: item.destination
  val destination = when (target) {
    is PDNamedDestination -> documentCatalog.findNamedDestinationPage(target)
    is PDPageDestination -> target
    else -> null
  } ?: return null
  val number = destination.page?.let { pages.indexOf(it) } ?: destination.retrievePageNumber()
  return if (number in 0 until numberOfPages) PageLink(area, page = number) else null
}

private class Letters(private val job: Job) : PDFTextStripper() {
  val value = StringBuilder()
  val boxes = ArrayList<Rect?>()

  private fun add(c: Char, area: Rect?) {
    check(value.length < 250000)
    value.append(c)
    boxes.add(area)
  }

  override fun writeWordSeparator() {
    if (value.isNotEmpty() && !value.last().isWhitespace()) add(' ', null)
  }

  override fun writeLineSeparator() {
    if (value.isNotEmpty() && value.last() != '\n') add('\n', null)
  }

  override fun writeString(word: String, positions: MutableList<TextPosition>) {
    job.ensureActive()
    for ((i, c) in word.withIndex()) {
      val glyph = positions.getOrNull((i.toLong() * positions.size / word.length).toInt())
      add(c, if (c.isWhitespace()) null else glyph?.bounds())
    }
  }
}

private val parsing = Dispatchers.IO.limitedParallelism(1)

internal class PdfInfo(private val context: Context, val file: File, val password: String? = null) {
  val version = stamp(file.path)
  private var document: PDDocument? = null
  private var closed = false
  private var outline: List<Chapter>? = null

  private suspend fun <T> read(block: PDDocument.(Job) -> T): T = withContext(parsing) {
    check(!closed && version != null && stamp(file.path) == version)
    val source = document ?: run {
      PDFBoxResourceLoader.init(context)
      val storage = MemoryUsageSetting.setupMixed(4L * 1024 * 1024).setTempDir(context.cacheDir)
      PDDocument.load(file, password.orEmpty(), storage).also { document = it }
    }
    source.block(currentCoroutineContext().job)
  }

  suspend fun close() = withContext(NonCancellable + parsing) {
    closed = true
    document?.close()
    document = null
  }

  suspend fun contents(): List<Chapter> = read { job ->
    outline?.let { return@read it }
    val chapters = ArrayList<Chapter>()
    val pending = ArrayDeque<Pair<PDOutlineItem, Int>>()
    val seen = IdentityHashMap<COSDictionary, Boolean>()
    documentCatalog.documentOutline?.firstChild?.let { pending.addLast(it to 0) }
    while (pending.isNotEmpty() && seen.size < 10000) {
      job.ensureActive()
      val (item, depth) = pending.removeLast()
      if (seen.put(item.cosObject, true) != null) continue
      item.nextSibling?.let { pending.addLast(it to depth) }
      item.firstChild?.let { pending.addLast(it to depth + 1) }
      val page = runCatching { item.findDestinationPage(this) }.getOrNull() ?: continue
      val index = pages.indexOf(page)
      val title = item.title?.trim()?.take(512) ?: continue
      if (index in 0 until numberOfPages && title.isNotEmpty()) chapters += Chapter(title, index, depth)
    }
    outline = chapters
    chapters
  }

  suspend fun links(index: Int): List<PageLink> = read { job ->
    val source = getPage(index)
    source.annotations.filterIsInstance<PDAnnotationLink>().mapNotNull { item ->
      job.ensureActive()
      runCatching { link(source, item) }.getOrNull()
    }
  }

  suspend fun select(index: Int): PdfSelection? = read { job ->
    check(currentAccessPermission.canExtractContent())
    val letters = Letters(job)
    letters.startPage = index + 1
    letters.endPage = index + 1
    letters.sortByPosition = true
    letters.writeText(this, StringWriter())
    if (letters.boxes.none { it != null }) null
    else PdfSelection(index, letters.value.toString(), letters.boxes)
  }

  suspend fun annotations(): Margins = read { job -> margins(job) }

  suspend fun printable() = read { currentAccessPermission.canPrint() }

  suspend fun extractable() = read { !isEncrypted && currentAccessPermission.canExtractContent() }
}
