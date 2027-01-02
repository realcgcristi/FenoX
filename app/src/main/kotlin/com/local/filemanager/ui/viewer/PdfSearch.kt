package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.alloy
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.crystal
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal class PdfMatch(
  val page: Int, val boxes: List<Rect>, val y: Float, val excerpt: String, val from: Int, val to: Int,
  val uncertain: Boolean = false,
)

internal const val pdfLimit = 1000
private val searching = Dispatchers.IO.limitedParallelism(1)
private val spaces = Regex("\\s+")

internal fun TextPosition.bounds(strict: Boolean = false): Rect? {
  val w = if (rotation % 180 == 0) pageWidth else pageHeight
  val h = if (rotation % 180 == 0) pageHeight else pageWidth
  if (w <= 0 || h <= 0) return null
  var ascent = height * 1.35f
  var descent = height * .32f
  val end = widthDirAdj
  var margin = 0f
  if (strict) {
    val value = unicode ?: return null
    if (value.codePointCount(0, value.length) != 1 || value.first() in '\uFB00'..'\uFB06') return null
    if (font is com.tom_roush.pdfbox.pdmodel.font.PDType3Font || end <= 0f || height <= 0f) return null
    val matrix = textMatrix
    val horizontal = when (dir) {
      0f, 180f -> true
      90f, 270f -> false
      else -> return null
    }
    val em = abs(if (horizontal) matrix.scaleY else matrix.shearX)
    val cross = if (horizontal) maxOf(abs(matrix.shearX), abs(matrix.shearY))
      else maxOf(abs(matrix.scaleX), abs(matrix.scaleY))
    if (!em.isFinite() || em <= 0f || !cross.isFinite() || cross > em * .001f || !end.isFinite()) return null
    ascent = maxOf(ascent, em * 1.15f)
    descent = maxOf(height * .55f, em * .42f)
    margin = maxOf(height * .35f, em * .28f)
  }
  val box = when ((rotation - dir.roundToInt() + 360) % 360) {
    90 -> Rect(x - descent, y, x + ascent, y + end)
    180 -> Rect(x - end, y - descent, x, y + ascent)
    270 -> Rect(x - ascent, y - end, x + descent, y)
    else -> Rect(x, y - ascent, x + end, y + descent)
  }
  val safe = if (strict) box.inflate(margin) else box
  val rect = Rect(safe.left / w, safe.top / h, safe.right / w, safe.bottom / h).intersect(Rect(0f, 0f, 1f, 1f))
  return rect.takeIf { it.width.isFinite() && it.height.isFinite() && !it.isEmpty }
}

private class Locator(
  private val needle: String, private val job: Job, private val strict: Boolean, private val progress: (Int) -> Unit,
) : PDFTextStripper() {
  val found = mutableListOf<PdfMatch>()
  var readable = false
  private val text = StringBuilder()
  private val glyphs = ArrayList<TextPosition?>()

  override fun startPage(page: PDPage) {
    job.ensureActive()
    progress(getCurrentPageNo())
  }

  override fun writeLineSeparator() = writeWordSeparator()

  override fun writeWordSeparator() {
    if (text.isNotEmpty() && text.last() != ' ') {
      text.append(' ')
      glyphs.add(null)
    }
  }

  override fun writeString(word: String, positions: MutableList<TextPosition>) {
    job.ensureActive()
    if (strict) {
      val exact = word == positions.joinToString("") { it.unicode.orEmpty() }
      if (exact) {
        for (glyph in positions) for (c in glyph.unicode.orEmpty()) {
          if (c.isWhitespace()) writeWordSeparator() else {
            text.append(c)
            glyphs.add(glyph)
          }
        }
        return
      }
    }
    for ((i, c) in word.withIndex()) {
      if (c.isWhitespace()) writeWordSeparator() else {
        text.append(c)
        glyphs.add(if (strict) null else positions.getOrNull((i.toLong() * positions.size / word.length).toInt()))
      }
    }
  }

  override fun endPage(page: PDPage) {
    if (text.isNotEmpty()) readable = true
    val crop = page.cropBox
    val ratio = if (page.rotation % 180 == 0) crop.height / crop.width else crop.width / crop.height
    val source = text.toString()
    var start = 0
    while (found.size < pdfLimit) {
      job.ensureActive()
      val at = source.indexOf(needle, start, ignoreCase = true)
      if (at < 0) break
      start = at + needle.length
      val from = maxOf(0, at - 24)
      val excerpt = source.substring(from, minOf(source.length, start + 40))
      val located = glyphs.subList(at, start).mapNotNull { glyph ->
        if (glyph == null) null
        else if (strict && (glyph.rotation != page.rotation || page.rotation % 90 != 0 ||
            abs(glyph.pageWidth - crop.width) > .25f || abs(glyph.pageHeight - crop.height) > .25f)) null
        else glyph.bounds(strict)
      }
      val boxes = if (strict && located.size != needle.count { !it.isWhitespace() }) emptyList() else located
      val y = (boxes.firstOrNull()?.center?.y ?: 0f) * ratio
      found.add(PdfMatch(getCurrentPageNo() - 1, boxes, y.takeIf { it.isFinite() } ?: 0f, excerpt, at - from, start - from))
      if (strict) start = at + 1
    }
    if (found.size == pdfLimit) setEndPage(getCurrentPageNo())
    text.clear()
    glyphs.clear()
  }
}

internal suspend fun pdfMatches(context: Context, file: File, query: String, password: String?,
  strict: Boolean = false, progress: (Int) -> Unit) =
  withContext(searching) {
    require(query.isNotBlank() && query.length <= 256)
    PDFBoxResourceLoader.init(context)
    val storage = MemoryUsageSetting.setupMixed(4L * 1024 * 1024).setTempDir(context.cacheDir)
    PDDocument.load(file, password.orEmpty(), storage).use { doc ->
      check(doc.currentAccessPermission.canExtractContent())
      val locator = Locator(query, currentCoroutineContext().job, strict, progress)
      locator.sortByPosition = true
      locator.writeText(doc, StringWriter())
      locator.found.toList() to locator.readable
    }
  }

@Composable
internal fun PdfSearch(file: File, reader: Reader, close: () -> Unit, recognize: (() -> Unit)?) {
  val context = LocalContext.current.applicationContext
  val focus = remember { FocusRequester() }
  val keyboard = LocalFocusManager.current
  val label = stringResource(R.string.reader_find)
  val colors = MaterialTheme.colorScheme
  var input by rememberSaveable(file) { mutableStateOf("") }
  val query = input.trim().replace(spaces, " ")
  var result by remember(query) { mutableStateOf<List<PdfMatch>?>(null) }
  var scanned by remember(query) { mutableStateOf(false) }
  var failed by remember(query) { mutableStateOf(false) }
  var page by remember(query) { mutableIntStateOf(0) }
  var current by remember(query) { mutableIntStateOf(0) }
  val total = result?.size ?: 0
  val match = result?.getOrNull(current)
  val loading = result == null && !failed && query.isNotEmpty()
  LaunchedEffect(focus) { focus.requestFocus() }
  LaunchedEffect(query) {
    if (query.isBlank()) return@LaunchedEffect
    delay(280)
    try {
      val (hits, text) = pdfMatches(context, file, query, reader.info.password) { page = it }
      scanned = !text
      result = hits
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    }
  }
  LaunchedEffect(match) {
    reader.match = match
    if (match != null) reader.jump(match.page, match)
  }
  DisposableEffect(reader) { onDispose { reader.match = null } }
  fun step(by: Int) {
    keyboard.clearFocus()
    if (total > 0) current = (current + by + total) % total
  }
  BackHandler { close() }
  val aqua = LocalAqua.current
  Column(Modifier.fillMaxWidth().statusBarsPadding().then(
    if (aqua) Modifier.background(colors.surfaceVariant) else Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
  )) {
    if (aqua) AquaTitle(file.name)
    Row(Modifier.fillMaxWidth().then(if (aqua) Modifier.alloy().padding(horizontal = 6.dp) else Modifier),
      verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = close, modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
      }
      BasicTextField(
        value = input, onValueChange = { if (it.length <= 256) input = it },
        modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = label },
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }),
        decorationBox = { field ->
          val fieldStyle = if (aqua) Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            .background(colors.surface, CircleShape).border(1.dp, colors.outline, CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp) else Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
          Box(fieldStyle) {
            if (input.isEmpty()) Text(label, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            field()
          }
        },
      )
      if (total > 0) {
        Text("${current + 1} / $total" + if (total == pdfLimit) "+" else "", style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { step(-1) }, enabled = total > 1, modifier = Modifier.crystal()) {
          Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.editor_previous))
        }
        IconButton(onClick = { step(1) }, enabled = total > 1, modifier = Modifier.crystal()) {
          Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.editor_next))
        }
      }
    }
    if (query.isNotBlank()) Row(
      Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      when {
        failed -> Text(stringResource(R.string.viewer_failed))
        loading -> {
          if (page > 0) Text(stringResource(R.string.viewer_page, page, reader.count), style = MaterialTheme.typography.labelMedium)
          LinearProgressIndicator(Modifier.weight(1f).padding(horizontal = 8.dp))
        }
        scanned -> {
          Text(stringResource(R.string.ocr_none), Modifier.weight(1f))
          if (recognize != null) TextButton(onClick = recognize) { Text(stringResource(R.string.pdf_searchable)) }
        }
        match == null -> Text(stringResource(R.string.no_search_results, input), maxLines = 2, overflow = TextOverflow.Ellipsis)
        else -> Text(
          buildAnnotatedString {
            append(match.excerpt)
            addStyle(SpanStyle(color = colors.onPrimary, background = colors.primary, fontWeight = FontWeight.Bold), match.from, match.to)
          }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
        )
      }
    }
  }
}
