package com.local.filemanager.ui.viewer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.Spinner
import com.local.filemanager.ui.theme.ToolButton
import java.io.File
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.*
import org.eclipse.jgit.diff.HistogramDiff
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator

internal fun comparableFile(entry: FileEntry) = !entry.isDirectory && (viewable(entry.name) || editable(entry.name))
internal fun comparableFiles(entries: List<FileEntry>) = entries.size >= 2 && entries.all(::comparableFile)

private class RowChange(val left: Int, val right: Int, val changed: Boolean)
private class Sides(val left: List<String>, val right: List<String>, val rows: List<RowChange>, val changes: List<Int>)

private fun FileEntry.lines(): Pair<RawText, List<String>> {
  val target = File(path)
  val version = checkNotNull(stamp(path))
  require(target.canonicalFile == target && target.isFile)
  bound(target.length() <= 2L * 1024 * 1024)
  val text = sourceText(target)
  if (text.any { it.isISOControl() && it !in "\n\t" }) throw CharacterCodingException()
  check(stamp(path) == version)
  val raw = RawText(text.encodeToByteArray())
  bound(raw.size() < 50000)
  val lines = text.lineSequence().take(raw.size()).map { line ->
    bound(line.length <= 16000)
    line
  }.toList()
  return raw to lines
}

private suspend fun compareText(first: FileEntry, second: FileEntry): Sides = withContext(documentWork) {
  val (a, left) = first.lines()
  val (b, right) = second.lines()
  val changes = mutableListOf<Int>()
  val rows = mutableListOf<RowChange>()
  var x = 0
  var y = 0
  val algorithm = HistogramDiff().apply { setFallbackAlgorithm(null) }
  for (edit in algorithm.diff(RawTextComparator.DEFAULT, a, b)) {
    ensureActive()
    while (x < edit.beginA && y < edit.beginB) rows.add(RowChange(x++, y++, false))
    changes.add(rows.size)
    while (x < edit.endA || y < edit.endB) {
      rows.add(RowChange(if (x < edit.endA) x++ else -1, if (y < edit.endB) y++ else -1, true))
    }
  }
  while (x < left.size && y < right.size) rows.add(RowChange(x++, y++, false))
  Sides(left, right, rows, changes)
}

@Composable
internal fun TextChanges(left: FileEntry, right: FileEntry, modifier: Modifier) {
  var sides by remember(left, right) { mutableStateOf<Sides?>(null) }
  var error by remember(left, right) { mutableIntStateOf(0) }
  LaunchedEffect(left, right) {
    try {
      sides = compareText(left, right)
    } catch (e: Exception) {
      error = when (e) {
        is DocumentLimit -> R.string.git_diff_limit
        is CharacterCodingException -> R.string.editor_encoding
        else -> documentFailure(e)
      }
    }
  }
  val data = sides
  val colors = MaterialTheme.colorScheme
  if (data == null) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      if (error == 0) Spinner() else Text(stringResource(error), Modifier.padding(16.dp))
    }
    return
  }
  val state = rememberLazyListState(data.changes.firstOrNull() ?: 0)
  val scope = rememberCoroutineScope()
  var active by remember(data) { mutableIntStateOf(0) }
  fun jump(delta: Int) {
    active = (active + delta).mod(data.changes.size)
    scope.launch { state.scrollToItem(data.changes[active], -20) }
  }
  Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(left.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
        color = colors.onSurface, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(right.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
        color = colors.onSurface, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically) {
      if (data.changes.isEmpty()) Text(stringResource(R.string.compare_equal), Modifier.padding(8.dp),
        style = MaterialTheme.typography.bodyMedium)
      else {
        ToolButton({ jump(-1) }) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.compare_previous)) }
        Text(stringResource(R.string.git_status) + "  " + (active + 1) + " / " + data.changes.size)
        ToolButton({ jump(1) }) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.compare_next)) }
      }
    }
    SelectionContainer {
      LazyColumn(Modifier.fillMaxSize(), state = state) {
        itemsIndexed(data.rows) { number, row ->
          val focused = number == data.changes.getOrNull(active)
          val border = if (focused) Modifier.border(1.dp, colors.primary) else Modifier
          Row(Modifier.fillMaxWidth().then(border)) {
            @Composable
            fun cell(lines: List<String>, index: Int, minus: Boolean, modifier: Modifier) {
              val mark = if (!row.changed || index < 0) "" else if (minus) "−" else "+"
              val tint = when {
                !row.changed -> Color.Transparent
                index < 0 -> colors.surfaceContainerHigh
                minus -> Color(0xffdb4148).copy(.2f)
                else -> Color(0xff2aab5c).copy(.21f)
              }
              Row(modifier.background(tint).padding(horizontal = 5.dp, vertical = 3.dp)) {
                if (index >= 0) {
                  Text(mark + (index + 1), Modifier.padding(end = 7.dp), color = colors.onSurfaceVariant,
                    fontSize = 11.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
                  Text(lines[index], Modifier.weight(1f), fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
                }
              }
            }
            cell(data.left, row.left, true, Modifier.weight(1f))
            cell(data.right, row.right, false, Modifier.weight(1f))
          }
        }
      }
    }
  }
}
