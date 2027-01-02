package com.local.filemanager.ui.viewer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Cue
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.*

internal fun seconds(input: String): Long? = input.trim().replace(',', '.').toDoubleOrNull()
  ?.takeIf { it in 0.0..35999999.999 }?.let { (it * 1000).roundToLong() }

private suspend fun align(rows: List<Cue>, first: Int, last: Int, start: Long, end: Long): List<Cue>? {
  val origin = rows[first].start
  val span = rows[last].start - origin
  if (span <= 0 || end <= start) return null
  val ratio = (end - start).toDouble() / span
  fun shifted(value: Long) = start + ((value - origin) * ratio).roundToLong()
  val job = currentCoroutineContext()
  return rows.map {
    job.ensureActive()
    val a = shifted(it.start)
    val b = shifted(it.end)
    if (a < 0 || b <= a || b > 35999999999L) return null
    it.copy(start = a, end = b)
  }
}

internal class CueSelection(val rows: List<Cue>, val tool: Int) {
  private var left by mutableIntStateOf(0)
  private var right by mutableIntStateOf(rows.lastIndex)
  var start by mutableStateOf((rows[left].start / 1000.0).toString())
  var end by mutableStateOf((rows[right].start / 1000.0).toString())
  var first: Int
    get() = left
    set(value) {
      if (left != value) start = (rows[value].start / 1000.0).toString()
      left = value
    }
  var last: Int
    get() = right
    set(value) {
      if (right != value) end = (rows[value].start / 1000.0).toString()
      right = value
    }
}

@Composable
internal fun CueSelection.CueRange(
  playing: Cue?, play: (Cue) -> Unit, close: () -> Unit,
  trim: (Long, Long) -> Unit, export: (List<Cue>, String) -> Unit,
) {
  val sync = tool == R.string.video_delay
  val a = seconds(start)
  val b = seconds(end)
  val gap = if (sync) 1 else 0
  val overlaps = remember(rows) { (1..rows.lastIndex).count { rows[it].start < rows[it - 1].end } }
  val until = remember(rows, first, last) { rows.subList(first, last + 1).maxOf { it.end } }
  var corrected by remember(first, last, a, b) { mutableStateOf<List<Cue>?>(null) }
  var invalid by remember(first, last, a, b) { mutableStateOf(false) }
  LaunchedEffect(first, last, a, b) {
    if (!sync || a == null || b == null) return@LaunchedEffect
    delay(140)
    corrected = withContext(Dispatchers.Default) { align(rows, first, last, a, b) }
    invalid = corrected == null
  }
  WindowPrompt(close, title = { Text(stringResource(tool)) }, text = {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (sync) {
        Text(stringResource(R.string.media_linear) + if (overlaps > 0) " ⚠ $overlaps" else "",
          color = if (overlaps > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.subtitle_time))
      }
      if (rows.size > 1) RangeSlider(value = first.toFloat()..last.toFloat(),
        valueRange = 0f..rows.lastIndex.toFloat(), onValueChange = { range ->
          first = range.start.roundToInt().coerceIn(0, rows.lastIndex - gap)
          last = range.endInclusive.roundToInt().coerceIn(first + gap, rows.lastIndex)
        })
      for (left in listOf(true, false)) {
        if (!left && rows.size == 1) continue
        val index = if (left) first else last
        val cue = rows[index]
        val sample = if (sync) corrected?.get(index) else cue
        val label = if (left) "A" else "B"
        Row(verticalAlignment = Alignment.CenterVertically) {
          ToolButton({ if (left) first-- else last-- }, enabled = if (left) first > 0 else last > first + gap) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous))
          }
          Text("$label · " + stringResource(R.string.review_position, index + 1, rows.size), Modifier.weight(1f))
          ToolButton({ if (left) first++ else last++ },
            enabled = if (left) first < last - gap else last < rows.lastIndex) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next))
          }
        }
        Text(cue.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(timestamp(if (left || sync) cue.start else until), Modifier.weight(1f))
          if (sync) EntryField(if (left) start else end,
            { if (left) start = it else end = it }, Modifier.weight(1f), label = { Text("→ $label") },
            singleLine = true, isError = invalid || if (left) a == null else b == null)
          ToolButton({ sample?.let(play) }, enabled = sample != null) {
            if (sample != null && playing == sample) Icon(Icons.Rounded.Pause, stringResource(R.string.player_pause))
            else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play))
          }
        }
      }
    }
  }, confirmButton = {
    if (sync) {
      val output = corrected
      for (format in listOf("srt", "vtt")) ActionButton({ if (output != null) export(output, format) },
        enabled = output != null) { Text(format.uppercase()) }
    } else ActionButton({ trim(rows[first].start, until) }) { Text(stringResource(R.string.review_continue)) }
  }, dismissButton = { PearlButton(close) { Text(stringResource(R.string.rename_cancel)) } })
}
