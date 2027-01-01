package com.local.filemanager.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.viewer.snapshot
import com.local.filemanager.ui.viewer.Comparison
import com.local.filemanager.ui.viewer.viewable
import java.io.File
import java.nio.charset.CharacterCodingException
import java.util.BitSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Limit : Exception()

internal class Line(val left: Int, val right: Int, val text: String) {
  val changed = left == 0 || right == 0
}

internal class Difference(val rows: List<Line> = emptyList(), val error: Int? = null) {
  val changes = rows.indices.filter { rows[it].changed && (it == 0 || !rows[it - 1].changed) }
  val added = rows.count { it.left == 0 }
  val removed = rows.count { it.right == 0 }
  val digits = (rows.size - minOf(added, removed)).toString().length
}

private fun lines(file: File): List<String> {
  val text = sourceText(file)
  if (text.any { it.isISOControl() && it != '\n' && it != '\t' }) throw CharacterCodingException()
  return buildList {
    var start = 0
    while (start < text.length) {
      val end = text.indexOf('\n', start).takeIf { it >= 0 } ?: text.length
      if (size >= 5000 || end - start > 4096) throw Limit()
      val next = if (end < text.length) end + 1 else end
      add(text.substring(start, next))
      start = next
    }
  }
}

internal suspend fun diff(left: List<String>, right: List<String>): Difference {
  val job = currentCoroutineContext()
  var start = 0
  while (start < minOf(left.size, right.size) && left[start] == right[start]) start++
  var end = left.size
  var stop = right.size
  while (end > start && stop > start && left[end - 1] == right[stop - 1]) {
    end--
    stop--
  }

  // keep one row of lcs lengths and one bit per decision, at most 3 MiB
  val ids = HashMap<String, Int>()
  fun index(lines: List<String>, last: Int) = IntArray(last - start) { ids.getOrPut(lines[start + it]) { ids.size } }
  val a = index(left, end)
  val b = index(right, stop)
  val lengths = IntArray(b.size + 1)
  val remove = BitSet(a.size * b.size)
  for (i in a.lastIndex downTo 0) {
    job.ensureActive()
    var diagonal = 0
    for (j in b.lastIndex downTo 0) {
      val below = lengths[j]
      when {
        a[i] == b[j] -> lengths[j] = diagonal + 1
        below >= lengths[j + 1] -> remove.set(i * b.size + j)
        else -> lengths[j] = lengths[j + 1]
      }
      diagonal = below
    }
  }
  val rows = ArrayList<Line>(left.size + right.size)
  for (n in 0 until start) rows += Line(n + 1, n + 1, left[n])
  var i = start
  var j = start
  while (i < end || j < stop) {
    job.ensureActive()
    when {
      i < end && j < stop && left[i] == right[j] -> {
        rows += Line(i + 1, j + 1, left[i])
        i++
        j++
      }
      i < end && (j >= stop || remove[(i - start) * b.size + j - start]) -> {
        rows += Line(i + 1, 0, left[i])
        i++
      }
      else -> {
        rows += Line(0, j + 1, right[j])
        j++
      }
    }
  }
  for (n in end until left.size) rows += Line(n + 1, stop + n - end + 1, left[n])
  return Difference(rows)
}

private suspend fun compare(first: File, second: File): Difference = try {
  val left = first.snapshot()
  val right = second.snapshot()
  if (maxOf(left.bytes, right.bytes) > 1024 * 1024) throw Limit()
  val result = diff(lines(first), lines(second))
  if (left.matches() && right.matches()) result else Difference(error = R.string.transfer_changed)
} catch (cancel: CancellationException) {
  throw cancel
} catch (_: Limit) {
  Difference(error = R.string.compare_limit)
} catch (_: CharacterCodingException) {
  Difference(error = R.string.editor_encoding)
} catch (_: Exception) {
  Difference(error = R.string.editor_read)
}

@Composable
internal fun CompareOption(first: File, second: File, conflict: Boolean = false, dismiss: () -> Unit = {}) {
  if (conflict && viewable(first.name) && viewable(second.name)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pair by remember(first, second) { mutableStateOf<List<FileEntry>?>(null) }
    Option(R.string.compare_files, Icons.Rounded.Difference) {
      scope.launch {
        pair = withContext(Dispatchers.IO) {
          runCatching { listOf(first.snapshot().entry(), second.snapshot().entry()) }.getOrNull()
        }
        if (pair == null) android.widget.Toast.makeText(context, R.string.transfer_changed, android.widget.Toast.LENGTH_LONG).show()
      }
    }
    pair?.let { Comparison(it, first.path, false, { pair = null }, conflict = true) }
    return
  }
  fun text(file: File) = editable(file.name) || fileKindFor(file.name) == FileKind.Other
  if (!text(first) || !text(second)) return
  val show = LocalPanel.current
  Option(R.string.compare_text, Icons.Rounded.Difference) {
    dismiss()
    show { close -> Compare(first, second, conflict, close) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Compare(first: File, second: File, conflict: Boolean, close: () -> Unit, firstLabel: String? = null) {
  val title = stringResource(R.string.compare_text)
  var swap by rememberSaveable { mutableStateOf(false) }
  val left = if (swap) second else first
  val right = if (swap) first else second
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    key(left, right) {
      val result by produceState<Difference?>(null) {
        value = withContext(Dispatchers.IO) { compare(left, right) }
      }
      val data = result
      val changes = data?.changes.orEmpty()
      val scroll = rememberLazyListState()
      val scope = rememberCoroutineScope()
      val context = with(LocalDensity.current) { 23.sp.roundToPx() }
      var active by remember { mutableIntStateOf(0) }
      fun jump(direction: Int) {
        active = (active + direction + changes.size) % changes.size
        scope.launch { scroll.scrollToItem(changes[active], -context) }
      }
      LaunchedEffect(data) { if (changes.isNotEmpty()) jump(0) }
      val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
      val red = if (dark) Color(0xFFFFB4B1) else Color(0xFF992522)
      val green = if (dark) Color(0xFF98DCAF) else Color(0xFF146530)
      Scaffold(
        modifier = Modifier.fillMaxSize().semantics { paneTitle = title },
        topBar = {
          CompactBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
            navigationIcon = {
              IconButton(onClick = close, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
              }
            },
            actions = {
              if (!conflict) IconButton(onClick = { swap = !swap }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.SwapVert, stringResource(R.string.compare_swap))
              }
            },
          )
        },
      ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
          fun label(file: File) = if (file == first && firstLabel != null) firstLabel else file.path
          Legend(label(left), if (conflict) R.string.paste_existing else null, "−", data?.removed, red)
          Legend(label(right), if (conflict) R.string.paste_incoming else null, "+", data?.added, green)
          HorizontalDivider()
          Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
              data == null -> CircularProgressIndicator()
              data.error != null || changes.isEmpty() ->
                Text(stringResource(data.error ?: R.string.compare_equal), Modifier.padding(24.dp))
              else -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                  itemsIndexed(data.rows) { index, row ->
                    Code(row, data.digits, index == changes[active], red, green)
                  }
                }
              }
            }
          }
          if (changes.isNotEmpty()) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center) {
              IconButton(onClick = { jump(-1) }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.compare_previous))
              }
              Text("${active + 1} / ${changes.size}", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelLarge)
              IconButton(onClick = { jump(1) }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.compare_next))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Legend(path: String, label: Int?, sign: String, count: Int?, color: Color) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val prefix = if (label == null) "" else stringResource(label) + " · "
    Text(prefix + path, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface,
      style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    Text(if (count == null) sign else "$sign$count", color = color, style = MaterialTheme.typography.labelLarge,
      fontFamily = FontFamily.Monospace)
  }
}

@Composable
private fun Code(row: Line, digits: Int, active: Boolean, red: Color, green: Color) {
  val colors = MaterialTheme.colorScheme
  val tone = when {
    row.left == 0 -> green
    row.right == 0 -> red
    else -> colors.onSurfaceVariant
  }
  val mark = if (row.left == 0) "+" else if (row.right == 0) "−" else " "
  val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
    fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.sp, textDirection = TextDirection.Ltr)
  val tint = when {
    active -> tone.copy(.19f)
    row.changed -> tone.copy(.1f)
    else -> Color.Transparent
  }
  Row(Modifier.fillMaxWidth().background(tint).padding(horizontal = 8.dp, vertical = 2.dp)) {
    fun number(n: Int) = (if (n == 0) "" else n.toString()).padStart(digits)
    Text(number(row.left) + " " + number(row.right) + " " + mark, Modifier.padding(end = 8.dp),
      style = style, color = tone, softWrap = false)
    SelectionContainer(Modifier.weight(1f)) {
      Text(row.text.removeSuffix("\n"), color = colors.onSurface, style = style.copy(textDirection = TextDirection.ContentOrLtr))
    }
    if (row.changed && row.text.endsWith('\n')) Text("↵", style = style, color = tone)
  }
}
