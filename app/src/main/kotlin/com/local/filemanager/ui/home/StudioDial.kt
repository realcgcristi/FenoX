package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Inbox
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.inbox
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import kotlin.math.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection

@Composable
internal fun Bezel(s: Places) {
  val haptic = LocalHapticFeedback.current
  val recent = s.desk.recent
  val large = LocalDensity.current.fontScale > 1.4f
  val shortcuts = (s.list + s.desk.prefs + s.desk.search + s.all).distinctBy { it.shortcut?.key ?: it.label + it.note }
  var cursor by rememberSaveable { mutableIntStateOf(0) }
  val index = cursor.coerceIn(shortcuts.indices)
  val active = shortcuts[index]
  val start = index / 8 * 8
  val pages = (shortcuts.size + 7) / 8
  val ring = shortcuts.drop(start).take(8)
  val wide = LocalConfiguration.current.screenHeightDp < 520
  fun move(steps: Int) {
    cursor = Math.floorMod(cursor.coerceIn(shortcuts.indices) + steps, shortcuts.size)
    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
  }
  val nudge by rememberUpdatedState(::move)
  @Composable fun dial() {
    val label = stringResource(R.string.menu)
    BoxWithConstraints(Modifier.widthIn(max = 410.dp).aspectRatio(1f)
      .semantics {
        contentDescription = label
        stateDescription = active.label
        progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..shortcuts.lastIndex.toFloat(), max(0, shortcuts.size - 2))
        setProgress { cursor = it.roundToInt().coerceIn(shortcuts.indices); true }
      }.pointerInput(Unit) {
        var accumulated = 0f
        detectDragGestures(onDragStart = { accumulated = 0f }) { event, drag ->
          val middle = Offset(size.width / 2f, size.height / 2f)
          val end = event.position - middle
          val begin = end - drag
          if (begin.getDistance() > size.width * .16f) {
            event.consume()
            val delta = atan2(end.y, end.x) - atan2(begin.y, begin.x)
            accumulated += atan2(sin(delta), cos(delta))
            while (abs(accumulated) >= .53f) {
              val way = if (accumulated > 0) 1 else -1
              nudge(way)
              accumulated -= .53f * way
            }
          }
        }
      }, contentAlignment = Alignment.Center) {
      val edge = maxWidth
      Canvas(Modifier.fillMaxSize()) {
        repeat(60) { i ->
          rotate(6f * i) {
            drawLine(if (i % 5 == 0) Color(0xff626a75) else Color(0xff282d32), Offset(center.x, 0f),
              Offset(center.x, (if (i % 5 == 0) 5 else 3).dp.toPx()), 1.dp.toPx())
          }
        }
        drawArc(Color(0xff38c6ff), -106f + (index - start) * 45f, 32f, false, style = Stroke(5.dp.toPx()))
      }
      ring.forEachIndexed { slot, item ->
        val angle = slot * PI / 4
        val current = index == start + slot
        val edgeSize = edge * if (current) .204f else .172f
        Box(Modifier.absoluteOffset(edge * (.375f * sin(angle).toFloat()), edge * (-.375f * cos(angle).toFloat()))
          .size(edgeSize).then(if (current) Modifier.border(2.dp, Color.White, CircleShape).padding(4.dp) else Modifier)
          .clip(CircleShape).semantics { contentDescription = item.label; selected = current }
          .combinedClickable(role = Role.Button, onLongClick = { s.options(item) },
            onClick = { if (current) item.run() else cursor = start + slot })) {
          StudioIcon(s.style, item.picture, Modifier.fillMaxSize())
        }
      }
      Column(Modifier.size(edge * .475f).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xff161b21), Color.Black)))
        .combinedClickable(role = Role.Button, onClick = active.run, onLongClick = { s.options(active) })
        .padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(active.label, color = Color.White,
          style = if (large || edge < 280.dp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge, maxLines = 2,
          overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (!large && active.note.isNotBlank()) Text(active.note, color = s.p.accent, style = MaterialTheme.typography.bodySmall,
          maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Icon(Icons.Rounded.PlayArrow, stringResource(R.string.quick_open), tint = s.p.accent)
      }
    }
  }
  @Composable fun arrows() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
      IconButton({ move(-1) }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.folder_previous)) }
      Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
        repeat(pages) { page ->
          Box(Modifier.size(44.dp, 48.dp).semantics {
            selected = page == index / 8
            contentDescription = shortcuts[8 * page].label
          }.clickable { cursor = 8 * page }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(if (page == index / 8) 8.dp else 6.dp)
              .background(if (page == index / 8) s.p.accent else Color.Gray, CircleShape))
          }
        }
      }
      IconButton({ move(1) }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.folder_next)) }
    }
  }
  Row(Modifier.fillMaxSize()) {
    if (wide) Box(Modifier.fillMaxHeight().fillMaxWidth(.45f), contentAlignment = Alignment.Center) { dial() }
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
      if (!wide) {
        Text("FenoX", color = s.p.accent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 9.dp))
        Box(Modifier.fillMaxHeight(.60f).fillMaxWidth(), contentAlignment = Alignment.Center) { dial() }
      }
      arrows()
      LazyColumn(Modifier.weight(1f)) {
        item { s.drives() }
        items(recent + shortcuts.filterNot { it in recent }) { Place(s, it) }
      }
      Controls(s)
    }
  }
}
