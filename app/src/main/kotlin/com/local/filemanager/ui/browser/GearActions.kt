package com.local.filemanager.ui.browser

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.surface
import kotlin.math.*

private val commands = listOf(Pick.Tags, Pick.Rename, Pick.Copy, Pick.Share, Pick.Properties)

@Composable
internal fun GearActions(
  entries: List<FileEntry>, enabled: Boolean, copy: () -> Unit, rename: () -> Unit,
  share: () -> Unit, properties: () -> Unit, more: () -> Unit,
) {
  val p = Style.Gear.surface()
  var open by rememberSaveable { mutableStateOf(false) }
  val menu = stringResource(R.string.home_actions)
  IconButton({ open = true }, Modifier.size(48.dp).semantics { contentDescription = menu }, enabled = enabled) {
    Canvas(Modifier.size(38.dp)) {
      drawCircle(p.page)
      repeat(12) {
        val angle = it * PI / 6
        val point = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        drawCircle(if (it == 2) p.accent else p.ink, (if (it == 2) 2.8f else 1.15f).dp.toPx(), center + point * (size.width * .38f))
      }
      drawArc(p.accent, 10f, 100f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
      drawCircle(p.accent, 5.dp.toPx())
    }
  }
  if (!open) return
  if (!enabled || entries.isEmpty()) {
    LaunchedEffect(Unit) { open = false }
    return
  }
  val prefs = LocalContext.current.preferences
  var left by remember { mutableStateOf(prefs.getBoolean("gear_left", false)) }
  var list by rememberSaveable { mutableStateOf(false) }
  val first = entries.first()
  val zip = remember(entries) { entries.any { it.isDirectory } }
  val tags = tagAction(remember(entries) { entries.map { it.path } }) {}
  fun close() { open = false }
  fun run(pick: Pick) {
    close()
    when (pick) {
      Pick.Tags -> tags()
      Pick.Copy -> copy()
      Pick.Share -> share()
      Pick.Rename -> rename()
      Pick.Properties -> properties()
      else -> more()
    }
  }
  fun title(pick: Pick) = if (pick == Pick.Share && zip) R.string.share_zip else pick.title
  Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp),
      contentAlignment = if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight) {
      Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
      val width = ((maxHeight - 178.dp) * 2).coerceIn(250.dp, 386.dp)
      Column(Modifier.widthIn(max = width).fillMaxWidth()
        .clip(RoundedCornerShape(32.dp)).background(p.page).border(1.dp, p.panel, RoundedCornerShape(32.dp))
        .semantics { paneTitle = menu }.onPreviewKeyEvent {
          if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) false else { close(); true }
        }.pointerInput(Unit) {}.verticalScroll(rememberScrollState()).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconToggleButton(left, {
            left = it
            prefs.edit().putBoolean("gear_left", it).apply()
          }) {
            Icon(Icons.Rounded.PanTool, stringResource(R.string.gear_left),
              Modifier.graphicsLayer { scaleX = if (left) -1f else 1f }, tint = if (left) p.accent else p.ink)
          }
          Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(first.name, color = p.ink, textAlign = TextAlign.Center, maxLines = 2,
              overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.selected_count, entries.size), color = p.accent,
              textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
          }
          IconButton(::close) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close), tint = p.ink) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
          val narrow = maxWidth < 226.dp
          Column {
            if (list || narrow) Column(Modifier.fillMaxWidth()) {
              for (pick in commands) Option(title(pick), pick.icon) { run(pick) }
            } else Arc(first, left, ::title, ::run)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              if (!narrow) TextButton({ list = !list }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(if (list) Icons.Rounded.RadioButtonChecked else Icons.AutoMirrored.Rounded.List, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (list) R.string.home_actions else R.string.list_view), textAlign = TextAlign.Center)
              }
              TextButton({ close(); more() }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.MoreHoriz, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_more), textAlign = TextAlign.Center)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Arc(file: FileEntry, left: Boolean, label: (Pick) -> Int, run: (Pick) -> Unit) {
  val p = Style.Gear.surface()
  val haptic = LocalHapticFeedback.current
  val focus = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  var index by rememberSaveable { mutableIntStateOf(commands.indexOf(Pick.Copy)) }
  val current = commands[index]
  val name = stringResource(label(current))
  fun select(i: Int) {
    if (i != index) {
      index = i
      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }
  fun slot(i: Int) = if (left) commands.lastIndex - i else i
  val step = PI / commands.lastIndex
  val angle = slot(index) * step
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(name, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
      .semantics { liveRegion = LiveRegionMode.Polite }, color = p.accent,
      textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val radius = maxWidth / 2 - 36.dp
      Box(Modifier.fillMaxWidth().height(radius + 72.dp).pointerInput(left) {
        detectDragGestures { event, _ ->
          val vector = event.position - Offset(size.width / 2f, 36.dp.toPx())
          if (vector.getDistance() >= 38.dp.toPx()) {
            event.consume()
            val radians = atan2(maxOf(0f, vector.y), vector.x)
            select(slot((radians / step).roundToInt().coerceIn(commands.indices)))
          }
        }
      }, contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.matchParentSize()) {
          val origin = Offset(center.x, 36.dp.toPx())
          val edge = radius.toPx() + 30.dp.toPx()
          repeat(41) { tick ->
            val theta = PI * tick / 40
            val point = Offset(cos(theta).toFloat(), sin(theta).toFloat())
            val major = tick % 5 == 0
            drawLine(if (major) p.ink.copy(.6f) else p.ink.copy(.28f),
              origin + point * (edge - (if (major) 5 else 3).dp.toPx()), origin + point * edge, 1.5.dp.toPx())
          }
          val rect = Rect(origin, edge + 2.dp.toPx())
          drawArc(p.accent, Math.toDegrees(angle).toFloat() - 13f, 26f, false, rect.topLeft, rect.size,
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        commands.forEachIndexed { i, action ->
          val radians = slot(i) * step
          val active = i == index
          Box(Modifier.absoluteOffset(radius * cos(radians).toFloat(), 11.dp + radius * sin(radians).toFloat())
            .size(50.dp).clip(CircleShape).background(if (active) p.focus else p.panel)
            .then(if (active) Modifier.border(2.dp, p.accent, CircleShape) else Modifier)
            .selectable(active, role = Role.RadioButton, onClick = { select(i) }),
            contentAlignment = Alignment.Center) {
            Icon(action.icon, stringResource(label(action)), tint = p.ink)
          }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Box(Modifier.size(72.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused }
          .onPreviewKeyEvent {
            if (it.key == Key.Spacebar) {
              if (it.type == KeyEventType.KeyUp) run(current)
              return@onPreviewKeyEvent true
            }
            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val direction = when (it.key) {
              Key.DirectionLeft -> 1
              Key.DirectionRight -> -1
              else -> return@onPreviewKeyEvent false
            }
            select(Math.floorMod(index + if (left) -direction else direction, commands.size))
            true
          }.clip(CircleShape).background(p.panel)
          .border(if (focused) 3.dp else 1.dp, if (focused) p.ink else p.accent, CircleShape)
          .semantics { contentDescription = name }
          .clickable(role = Role.Button, onClickLabel = name) { run(current) },
          contentAlignment = Alignment.Center) {
          val preview = Modifier.size(44.dp).clip(CircleShape)
          if (file.isDirectory) FolderRowIcon(preview) else Thumbnail(file, preview)
          Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(28.dp).background(p.accent, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(current.icon, null, Modifier.size(18.dp), tint = Color.Black)
          }
        }
      }
    }
  }
}
