package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Cue
import com.local.filemanager.data.Peaks
import com.local.filemanager.data.SoundTrack
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.player.peaks
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.delay

private val tapeColors = listOf(Color(0xff12a8d7), Color(0xff69b457), Color(0xffedac40), Color(0xfff26736))
private val display = Color(0xff101617)

internal class TapeSelection {
  var index by mutableIntStateOf(0)
  var anchor by mutableIntStateOf(-1)
  fun move(at: Int) {
    index = at
    anchor = -1
  }
}

private fun List<Cue>.nearest(ms: Long, snap: Boolean = true): Int {
  val hit = binarySearchBy(ms) { it.start }
  if (hit >= 0) return hit
  val i = (-hit - 2).coerceIn(indices)
  return if (snap && i < lastIndex && ms > this[i].end && ms - this[i].end > this[i + 1].start - ms) i + 1 else i
}

@Composable
internal fun TapeTranscript(
  file: File, rows: List<Cue>, selection: TapeSelection, track: SoundTrack, other: SoundTrack?,
  alternate: List<Cue>?, activeTrack: SoundTrack,
  playing: Cue?, position: () -> Long?, listen: (Cue, SoundTrack) -> Unit, stop: () -> Unit,
  edit: (Cue) -> Unit, translate: () -> Unit, trim: (Long, Long, SoundTrack) -> Unit,
) {
  val ordered = remember(rows) { rows.sortedBy { it.start } }
  val at = selection.index.coerceIn(ordered.indices)
  val anchor = selection.anchor.takeIf { it in ordered.indices }
  val cue = ordered[at]
  val start = minOf(at, anchor ?: at)
  val end = maxOf(at, anchor ?: at)
  val passage = remember(ordered, start, end, at) {
    if (start == end) cue else cue.copy(start = ordered[start].start, end = ordered.subList(start, end + 1).maxOf { it.end })
  }
  val source = other?.takeIf { it == activeTrack } ?: track
  val motion = LocalMotion.current && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
  var clock by remember(playing, motion, activeTrack) { mutableLongStateOf(playing?.start ?: 0L) }
  LaunchedEffect(playing, activeTrack, motion) {
    if (playing == null) return@LaunchedEffect
    if (playing != passage) selection.move(ordered.nearest(playing.start))
    if (motion) while (true) {
      clock = (position() ?: playing.start).coerceAtLeast(playing.start)
      delay(80)
    }
  }
  val head = if (playing == null) cue.start else clock
  val current = if (playing == null) at else ordered.nearest(head, snap = false)
  val currentCue = ordered[current]
  val speaking = playing == null || head in currentCue.start until currentCue.end
  LaunchedEffect(current, playing) {
    if (playing != null && selection.anchor < 0) selection.index = current
  }
  val uri = remember(file) { Uri.fromFile(file) }
  val first = head / 60_000L * 60_000L
  val range = first..(first + 60_000L)
  val wave = peaks(uri, track.number, range)
  val take = other?.let { peaks(uri, it.number, range) }
  val last = minOf(range.last, wave?.duration?.takeIf { it > first } ?: range.last)
  val length = (last - first).toFloat()
  val visible = remember(ordered, first, last) { ordered.filter { it.start < last && it.end > first } }
  val prior = remember(alternate, first, last) { alternate?.filter { it.start < last && it.end > first } }
  var original by remember(alternate) { mutableStateOf(false) }
  var number by remember(cue) { mutableStateOf((cue.start / 1000.0).toString()) }
  val time = remember(number) {
    val value = buildString {
      for (c in number) append(when (c) {
        ',', '٫' -> '.'
        else -> c.digitToIntOrNull()?.digitToChar() ?: c
      })
    }
    value.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).toLong() }
  }
  val focus = LocalFocusManager.current
  fun select(i: Int) {
    stop()
    selection.index = i.coerceIn(ordered.indices)
  }
  fun jump(ms: Long) { select(ordered.nearest(ms)) }
  fun enter() {
    if (time == null) return
    jump(time)
    number = (ordered[selection.index].start / 1000.0).toString()
    focus.clearFocus()
  }
  val seek by rememberUpdatedState<(Float) -> Unit> { jump(first + (length * it.coerceIn(0f, 1f)).toLong()) }
  val waveform = stringResource(R.string.waveform)
  val paper = Color(0xfff4f3ee)
  Column(Modifier.fillMaxWidth().padding(6.dp).background(Color(0xffd7d6d1), RoundedCornerShape(8.dp)).padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(7.dp)) {
    Column(Modifier.fillMaxWidth().background(display, RoundedCornerShape(5.dp)).padding(8.dp)) {
      val counter = if (anchor == null) stringResource(R.string.review_position, current + 1, ordered.size)
        else stringResource(R.string.selected_count, end - start + 1)
      Text(timestamp(head) + " · " + counter, color = paper, fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.labelLarge)
      if (other != null) Text(stringResource(R.string.video_track, source.number + 1),
        color = if (source == other) tapeColors[2] else tapeColors[0], style = MaterialTheme.typography.labelMedium)
      Text("A " + timestamp(passage.start) + "  B " + timestamp(passage.end),
        color = paper, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
      Canvas(Modifier.fillMaxWidth().height(104.dp).semantics {
        contentDescription = waveform
        progressBarRangeInfo = ProgressBarRangeInfo(((head - first) / length).coerceIn(0f, 1f), 0f..1f)
        setProgress { seek(it); true }
      }.pointerInput(Unit) { detectTapGestures { seek(it.x / size.width) } }
        .pointerInput(Unit) {
          var drag = seek
          detectHorizontalDragGestures(onDragStart = { drag = seek }) { change, _ ->
            change.consume()
            drag(change.position.x / size.width)
          }
        }) {
        val h = size.height / 4f
        fun x(ms: Long) = size.width * ((ms - first) / length).coerceIn(0f, 1f)
        repeat(4) { i ->
          drawRect(Color(0xff243033), Offset(0f, h * i + 2f), Size(size.width, h - 4f))
        }
        fun signal(data: Peaks?, lane: Int) {
          if (data == null || data.bins.isEmpty()) return
          val width = x(data.start + data.length) / data.bins.size
          val center = h * (lane + .5f)
          data.bins.forEachIndexed { n, y ->
            val px = n * width
            drawLine(tapeColors[lane], Offset(px, center - h * y * .42f), Offset(px, center + h * y * .42f), maxOf(width, 1f))
          }
        }
        fun segment(line: Cue, lane: Int) {
          if (line.end <= first || line.start >= last) return
          val left = x(line.start)
          drawRect(tapeColors[lane], Offset(left, h * lane + 4f), Size(maxOf(1f, x(line.end) - left - 2f), h - 8f))
        }
        signal(wave, 0)
        for (line in visible) segment(line, 1)
        if (other != null) signal(take, 2) else prior?.forEach { segment(it, 2) }
        segment(passage, 3)
        val px = x(head)
        drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 1.5.dp.toPx())
      }
      if (wave != null && wave.bins.isEmpty()) Text(stringResource(R.string.waveform_error),
        color = tapeColors[2], style = MaterialTheme.typography.labelMedium)
      Text(if (speaking) currentCue.text else "", color = paper, style = MaterialTheme.typography.bodyMedium,
        maxLines = 3, overflow = TextOverflow.Ellipsis)
      if (speaking && original && other == null) alternate?.getOrNull(current)?.let {
        Text(it.text, color = tapeColors[2], style = MaterialTheme.typography.bodyMedium,
          maxLines = 3, overflow = TextOverflow.Ellipsis)
      }
    }
    if (ordered.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween) {
      ToolButton({ select(current - 1) }, enabled = current > 0) {
        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous))
      }
      ScopeButton(anchor != null, {
        stop()
        selection.index = current
        selection.anchor = if (anchor == null) current else -1
      }, { Text(stringResource(R.string.keyboard_extend)) }, Modifier.weight(1f, fill = false))
      ToolButton({ select(current + 1) }, enabled = current < ordered.lastIndex) {
        Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next))
      }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      EntryField(number, {
        if (playing != null) stop()
        if (it.length <= 15) number = it
      }, Modifier.weight(1f), singleLine = true,
        label = { Text(stringResource(R.string.subtitle_time)) }, isError = time == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { enter() }))
      ToolButton(::enter, enabled = time != null) { Icon(Icons.Rounded.Check, stringResource(R.string.review_done)) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      val primary = playing != null && source == track
      val secondary = playing != null && source == other
      val labels = listOf(stringResource(if (primary) R.string.player_pause else R.string.player_play),
        stringResource(R.string.luna_edit), when {
          secondary -> stringResource(R.string.player_pause)
          other != null -> stringResource(R.string.video_track, other.number + 1)
          alternate != null -> stringResource(R.string.preview_raw)
          else -> stringResource(R.string.studio_translate)
        }, stringResource(R.string.studio_wave))
      val icons = listOf(if (primary) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, Icons.Rounded.Edit,
        when {
          secondary -> Icons.Rounded.Pause
          other != null -> Icons.Rounded.MusicNote
          alternate != null -> if (original) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility
          else -> Icons.Rounded.Translate
        }, Icons.Rounded.ContentCut)
      tapeColors.forEachIndexed { i, color ->
        val shape = RoundedCornerShape(8.dp)
        val label = labels[i]
        Box(Modifier.weight(1f).heightIn(min = 52.dp).shadow(3.dp, shape).background(paper, shape).clip(shape)
          .clickable(role = Role.Button, onClickLabel = label) {
            when (i) {
              0 -> if (primary) stop() else listen(passage, track)
              1 -> { stop(); edit(currentCue) }
              2 -> when {
                secondary -> stop()
                other != null -> listen(passage, other)
                alternate != null -> original = !original
                else -> { stop(); translate() }
              }
              else -> trim(passage.start, passage.end, source)
            }
          }, contentAlignment = Alignment.Center) {
          Canvas(Modifier.size(35.dp)) {
            drawCircle(display)
            drawCircle(color, size.width * .47f, center - Offset(0f, 1.dp.toPx()))
          }
          Icon(icons[i], label, tint = display)
        }
      }
    }
  }
}
