package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.ui.browser.Line
import com.local.filemanager.ui.browser.diff
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import java.text.BreakIterator
import kotlinx.coroutines.*

private class PageText(private val job: Job, private val budget: Int) : PDFTextStripper() {
  val pages = mutableMapOf<Int, String?>()
  private val text = StringBuilder()
  var used = 0

  override fun startPage(page: PDPage) {
    job.ensureActive()
    text.clear()
  }

  override fun writeWordSeparator() {
    if (text.isNotEmpty() && text.last() != ' ' && text.length <= 16000) text.append(' ')
  }

  override fun writeLineSeparator() = writeWordSeparator()

  override fun writeString(word: String, positions: MutableList<TextPosition>) {
    job.ensureActive()
    if (text.length <= 16000) text.append(word.take(16001 - text.length))
  }

  override fun endPage(page: PDPage) {
    val value = text.toString().trim()
    pages[getCurrentPageNo() - 1] = if (text.length > 16000 || value.length > budget - used) null
      else value.also { used += it.length }
  }
}

private suspend fun List<Sheet>.extract(context: Context): List<String?> {
  val job = currentCoroutineContext().job
  val result = MutableList<String?>(size) { null }
  var budget = 2_000_000
  for ((file, indexes) in indices.groupBy { get(it).source.file }) {
    job.ensureActive()
    if (budget <= 0) break
    val storage = MemoryUsageSetting.setupMixed(4L * 1024 * 1024).setTempDir(context.cacheDir)
    try {
      PDDocument.load(file, storage).use { doc ->
        check(doc.currentAccessPermission.canExtractContent())
        val reader = PageText(job, budget)
        reader.sortByPosition = true
        reader.writeText(doc, StringWriter())
        budget -= reader.used
        for (i in indexes) {
          val index = get(i).source.index
          result[i] = reader.pages.getOrDefault(index, "")
        }
      }
    } catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { job.ensureActive() }
  }
  return result
}

private class Pages(val left: Int?, val right: Int?, val a: String?, val b: String?, val status: Int) {
  val label = listOfNotNull(left?.let { "A" + (it + 1) }, right?.let { "B" + (it + 1) }).joinToString(" / ")
}

private fun matches(a: Sheet, b: Sheet): Boolean {
  val left = a.render(visualEdge, true).asAndroidBitmap()
  try {
    val right = b.render(visualEdge, true).asAndroidBitmap()
    try { return left.sameAs(right) } finally { right.recycle() }
  } finally { left.recycle() }
}

private suspend fun comparePages(
  context: Context, a: List<Sheet>, b: List<Sheet>, progress: (Int) -> Unit,
): List<Pages> {
  PDFBoxResourceLoader.init(context)
  val left = a.extract(context)
  val right = b.extract(context)
  val pairs = mutableListOf<Pair<Int?, Int?>>()
  var i = 0
  var j = 0
  fun span(end: Int, stop: Int) {
    while (i < end || j < stop) {
      val first = if (i < end) i++ else null
      val second = if (j < stop) j++ else null
      pairs.add(first to second)
    }
  }
  if (maxOf(a.size, b.size) <= 5000) {
    val anchors = diff(left.map { it.orEmpty() }, right.map { it.orEmpty() })
    for (row in anchors.rows) if (!row.changed && row.text.isNotBlank()) {
      span(row.left - 1, row.right - 1)
      pairs.add(i++ to j++)
    }
  }
  span(a.size, b.size)
  var budget = 128
  return pairs.mapIndexed { n, (l, r) ->
    currentCoroutineContext().ensureActive()
    progress(n + 1)
    val old = l?.let { left[it] }
    val new = r?.let { right[it] }
    val status = when {
      l == null -> R.string.folder_added
      r == null -> R.string.folder_lost
      old != null && new != null && old != new -> R.string.folder_changed
      budget-- <= 0 -> R.string.folder_unchecked
      else -> try {
        when {
          !matches(a[l], b[r]) -> R.string.folder_changed
          old == null || new == null -> R.string.folder_unchecked
          else -> 0
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        R.string.folder_unchecked
      }
    }
    Pages(l, r, old, new, status)
  }
}

private fun tokens(value: String): List<String> {
  val words = BreakIterator.getWordInstance()
  words.setText(value)
  val result = mutableListOf<String>()
  var previous = 0
  while (true) {
    val end = words.next()
    if (end == BreakIterator.DONE) return result
    result.add(value.substring(previous, end))
    if (result.size > 5000) return emptyList()
    previous = end
  }
}

@Composable
private fun ColumnScope.Half(sheet: Sheet?, label: String, raw: String?, changes: List<Line>?, first: Boolean) {
  Text(label, style = MaterialTheme.typography.titleSmall)
  if (sheet == null) {
    Text("∅")
    return
  }
  val image = preview(sheet, 640)
  val bitmap = image?.getOrNull()
  if (bitmap != null) Image(bitmap, label, Modifier.fillMaxWidth().heightIn(max = 225.dp))
  else if (image == null) LoadingBar(Modifier.fillMaxWidth())
  else Text(stringResource(R.string.viewer_failed))
  if (raw.isNullOrBlank()) {
    Text(stringResource(if (raw == null) R.string.folder_unchecked else R.string.ocr_none))
  } else {
    val palette = MaterialTheme.colorScheme
    val highlighted = SpanStyle(
      background = if (first) palette.errorContainer else palette.primaryContainer,
      color = if (first) palette.onErrorContainer else palette.onPrimaryContainer, fontWeight = FontWeight.Bold,
    )
    val content = remember(changes, raw, highlighted) {
      buildAnnotatedString {
        if (changes.isNullOrEmpty()) append(raw)
        else for (item in changes) {
          if (!item.changed) append(item.text)
          else if ((item.left != 0) == first) withStyle(highlighted) { append(item.text) }
        }
      }
    }
    Text(content, style = MaterialTheme.typography.bodySmall)
  }
}

@Composable
internal fun PdfCompare(left: List<Sheet>, right: List<Sheet>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  var pages by remember { mutableStateOf<List<Pages>?>(null) }
  var progress by remember { mutableIntStateOf(0) }
  var current by remember { mutableIntStateOf(0) }
  var only by remember { mutableStateOf(true) }
  var visual by remember { mutableStateOf<Pages?>(null) }
  LaunchedEffect(left, right) {
    val result = withContext(ThumbnailLoader.workers) {
      comparePages(context, left, right) { progress = it }
    }
    only = result.any { it.status != 0 }
    pages = result
  }
  val selected = visual
  if (selected?.left != null && selected.right != null) {
    VisualComparison(left[selected.left], selected.left, right, selected.right) { visual = null }
    return
  }
  WindowPrompt(close, { PearlButton(close) { Text(stringResource(R.string.properties_close)) } },
    title = { Text(stringResource(R.string.compare_files)) },
    text = {
      val all = pages
      if (all == null) {
        Column {
          Text(stringResource(R.string.pdf_pages) + " · " + progress)
          LoadingBar(Modifier.fillMaxWidth())
        }
        return@WindowPrompt
      }
      val review = remember(all) { all.filter { it.status != 0 } }
      val choices = if (only) review else all
      val pair = choices.getOrNull(current) ?: choices.firstOrNull() ?: return@WindowPrompt
      val delta by produceState<List<Line>?>(null, pair) {
        value = null
        val old = pair.a
        val new = pair.b
        if (!old.isNullOrBlank() && !new.isNullOrBlank() && old != new) value = withContext(Dispatchers.Default) {
          val a = tokens(old)
          val b = tokens(new)
          if (a.isEmpty() || b.isEmpty()) emptyList() else diff(a, b).rows
        }
      }
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.pdf_pages) + " · A × " + left.size + " / B × " + right.size)
        if (review.isNotEmpty()) {
          ScopeButton(only, { current = 0; only = !only },
            { Text(stringResource(R.string.review_marked, review.size)) })
        } else Text(stringResource(R.string.documents_match, visualEdge))
        key(only) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(choices) { index, item ->
              ScopeButton(index == current, { current = index }, {
                Text(item.label + if (item.status == 0) "" else " · " + stringResource(item.status))
              })
            }
          }
        }
        if (pair.left != null && pair.right != null) {
          PearlButton({ visual = pair }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.documents_visual)) }
        }
        if (pair.left != pair.right || pair.a != pair.b && delta?.none { !it.changed && it.text.isNotBlank() } == true)
          Text(stringResource(R.string.media_align), color = MaterialTheme.colorScheme.error)
        if (delta?.isEmpty() == true) Text(stringResource(R.string.git_diff_limit))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Column(Modifier.weight(1f)) {
            Half(pair.left?.let { left[it] }, "A", pair.a, delta, true)
          }
          Column(Modifier.weight(1f)) {
            Half(pair.right?.let { right[it] }, "B", pair.b, delta, false)
          }
        }
      }
    })
}
