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

@Composable
internal fun Vim(s: Places) {
  val p = s.p
  val large = LocalDensity.current.fontScale > 1.4f
  val landscape = LocalConfiguration.current.screenHeightDp < 490
  val focus = remember { FocusRequester() }
  val list = rememberLazyListState()
  val entries = s.all + s.desk.tabs + s.desk.customize + s.desk.prefs
  var cursor by rememberSaveable { mutableIntStateOf(0) }
  var expanded by rememberSaveable { mutableStateOf(true) }
  val current = cursor.coerceIn(entries.indices)
  val row = entries[current]
  val green = Color(0xff9ece6a)
  val amber = Color(0xffe0af68)
  val cyan = Color(0xff7dcfff)
  val fg = Color(0xffa9b1d6)
  LaunchedEffect(Unit) { focus.requestFocus() }
  LaunchedEffect(current) {
    val shown = list.layoutInfo.visibleItemsInfo
    if (shown.none { it.index == current + 1 && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }) {
      list.scrollToItem(if (current == 0) 0 else max(0, current - 1))
    }
  }
  var keyboard by remember { mutableStateOf(false) }
  Column(Modifier.fillMaxSize().focusRequester(focus).onFocusChanged { keyboard = it.isFocused }.onPreviewKeyEvent {
    if (!keyboard || it.type != KeyEventType.KeyDown || it.isCtrlPressed || it.isAltPressed || it.isMetaPressed) return@onPreviewKeyEvent false
    when {
      it.utf16CodePoint == 58 -> s.palette()
      it.key == Key.Slash -> s.desk.search.run()
      it.key == Key.J || it.key == Key.DirectionDown -> cursor = min(entries.lastIndex, current + 1)
      it.key == Key.K || it.key == Key.DirectionUp -> cursor = max(0, current - 1)
      it.key == Key.G -> cursor = if (it.isShiftPressed) entries.lastIndex else 0
      it.key == Key.H || it.key == Key.DirectionLeft -> s.menu()
      it.key == Key.L || it.key == Key.Enter || it.key == Key.DirectionRight -> row.run()
      it.key == Key.Spacebar -> s.options(row)
      else -> return@onPreviewKeyEvent false
    }
    true
  }.focusable()) {
    Row(Modifier.fillMaxWidth().background(p.bar).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(if (landscape) "~/FenoX" else if (expanded) "▾  ~/FenoX" else "▸  ~/FenoX",
        Modifier.weight(1f).then(if (landscape) Modifier else Modifier.clickable { expanded = !expanded }).padding(9.dp, 13.dp),
        color = p.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
      IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label, tint = cyan) }
      IconButton(s.menu) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.menu), tint = fg) }
    }
    LazyColumn(Modifier.weight(1f), state = list) {
      item {
        if (expanded && !landscape) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          BoxWithConstraints(Modifier.fillMaxWidth().padding(10.dp, 16.dp), contentAlignment = Alignment.Center) {
            val font = with(LocalDensity.current) { (maxWidth / 23f).coerceIn(8.dp, 19.dp).toSp() }
            Text("█▀▀▀▀  █▀▀▀▀  █▄  █  ▄▀▀▄  ▀▄ ▄▀\n█▀▀    █▀▀    █ ▀▄█  █  █   ▄█▄ \n█      ▀▀▀▀▀  █   ▀  ▀▄▄▀  ▄▀ ▀▄",
              fontSize = font, lineHeight = font, color = p.accent, softWrap = false, textAlign = TextAlign.Center)
          }
        }
      }
      itemsIndexed(entries) { index, item ->
        val active = current == index
        val n = index + 1
        val folder = item.file?.isDirectory == true || item in s.list
        Row(Modifier.fillMaxWidth().background(if (active) p.focus else Color.Transparent)
          .semantics { selected = active }.combinedClickable(onClick = { cursor = index; item.run() },
            onLongClick = { cursor = index; s.options(item) }).heightIn(min = 48.dp).padding(horizontal = 11.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(n.toString().padStart(2), color = if (active) amber else Color(0xff8a94ba), fontSize = 12.sp)
          Text(if (folder) "▸" else "│", color = if (active) green else p.accent)
          StudioIcon(Style.Vim, item.picture, Modifier.size(19.dp))
          Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(item.label + if (folder) "/" else "", maxLines = if (large) 2 else 1, overflow = TextOverflow.MiddleEllipsis,
              color = if (active) Color.White else if (folder) p.accent else p.ink, fontSize = 14.sp)
            if (large && item.note.isNotBlank()) Text(item.note, maxLines = 1, color = if (active) p.ink else fg,
              fontSize = 11.sp, overflow = TextOverflow.Ellipsis)
          }
          if (!large && item.note.isNotBlank()) Text(item.note, Modifier.widthIn(max = 88.dp), maxLines = 1,
            color = if (active) p.ink else fg, fontSize = 11.sp, overflow = TextOverflow.Ellipsis)
        }
      }
      item { s.drives() }
    }
    Row(Modifier.fillMaxWidth().background(p.panel), verticalAlignment = Alignment.CenterVertically) {
      Text(if (large) " N " else " NORMAL ", Modifier.background(p.accent).clickable(onClick = s.menu).padding(vertical = 5.dp),
        style = MaterialTheme.typography.labelLarge, color = p.page)
      Text("  " + row.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = green, style = MaterialTheme.typography.labelMedium)
      Text(" " + (current + 1) + "/" + entries.size + " ", color = cyan)
    }
    Row(Modifier.fillMaxWidth().background(p.bar), verticalAlignment = Alignment.CenterVertically) {
      listOf(":" to s.palette, "/" to s.desk.search.run, "k" to { cursor = (current - 1).coerceAtLeast(0) },
        "j" to { cursor = (current + 1).coerceAtMost(entries.lastIndex) }, "⏎" to row.run).forEach { (key, click) ->
        Box(Modifier.weight(1f).height(48.dp).clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
          Text(key, color = if (key == ":") amber else p.ink, fontSize = 19.sp)
        }
      }
    }
  }
}
