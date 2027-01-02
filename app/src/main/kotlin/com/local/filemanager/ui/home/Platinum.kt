package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.gate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal object PlatinumPaint {
  val label = letter(Style.Platinum, 13, 16, 645)
  val small = letter(Style.Platinum, 12, 15, 465)
  val title = letter(Style.Platinum, 14, 17, 730)
  val selection = Color(0xff333399)
  val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
  val metal @Composable get() = if (dark) Color(0xff434346) else Color(0xffdddddd)
  val tray @Composable get() = if (dark) Color(0xff737378) else Color(0xffcccccc)
  val ink @Composable get() = MaterialTheme.colorScheme.onSurface
  val surface @Composable get() = MaterialTheme.colorScheme.surface
}

internal fun Modifier.platinumEdge(raised: Boolean = true, outline: Boolean = true) = drawWithCache {
  val unit = 1.dp.toPx().coerceAtLeast(1f)
  val w = size.width
  val h = size.height
  val high = if (raised) Color.White.copy(.91f) else Color.Black.copy(.56f)
  val low = if (raised) Color.Black.copy(.53f) else Color.White.copy(.82f)
  onDrawWithContent {
    drawContent()
    val inset = if (outline) unit else 0f
    drawRect(high, Offset(inset, inset), Size(w - 2 * inset, unit))
    drawRect(high, Offset(inset, inset), Size(unit, h - 2 * inset))
    drawRect(low, Offset(inset, h - unit - inset), Size(w - 2 * inset, unit))
    drawRect(low, Offset(w - unit - inset, inset), Size(unit, h - 2 * inset))
    if (outline) drawRect(Color.Black, style = Stroke(unit * 2))
  }
}

@Composable
internal fun PlatinumKey(item: DeskItem, modifier: Modifier = Modifier, active: Boolean = false) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val pressed = down || active
  Box(modifier.background(if (pressed) Color(0xff9696cd) else PlatinumPaint.tray)
    .platinumEdge(!pressed, false).clickable(source, null, role = Role.Button, onClick = item.run)
    .semantics { contentDescription = item.label; if (active) selected = true }, contentAlignment = Alignment.Center) {
    PlatinumIcon(item.picture, Modifier.size(21.dp).offset(y = if (down) 1.dp else 0.dp))
  }
}

@Composable
private fun TitleBox(label: Int, mark: Int, click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val description = stringResource(label)
  Box(Modifier.size(33.dp, 37.dp).clickable(source, null, role = Role.Button, onClick = click)
    .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
    val light = Color(0xfff6f6f6)
    val gray = Color(0xff828282)
    val sheen = Brush.linearGradient(if (pressed) listOf(light, gray) else listOf(gray, light))
    Canvas(Modifier.size(18.dp).background(Color.White).platinumEdge(false, false).padding(1.dp)
      .background(sheen).border(1.dp, Color(0xff292929))) {
      if (mark == 1) drawRect(Color(0xff282828), size = size * .58f, style = Stroke(1.dp.toPx()))
      if (mark == 2) {
        val top = size.height * .36f
        drawRect(Color(0xff262626), topLeft = Offset(0f, top), size = Size(size.width, 3.dp.toPx()))
        drawRect(Color.White, topLeft = Offset(0f, top + 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
      }
    }
  }
}

@Composable
private fun Ridges(modifier: Modifier) {
  Canvas(modifier.height(19.dp)) {
    val line = size.height / 12
    repeat(6) { i ->
      drawRect(Color.Black.copy(.48f), Offset(0f, i * 2 * line), Size(size.width, line))
      drawRect(Color.White.copy(.92f), Offset(0f, (i * 2 + 1) * line), Size(size.width, line))
    }
  }
}

@Composable
internal fun PlatinumTitle(
  title: String, modifier: Modifier = Modifier, art: String = "folder", close: (() -> Unit)? = null,
  maximize: (() -> Unit)? = null, shade: (() -> Unit)? = null, shaded: Boolean = false,
) {
  Row(modifier.fillMaxWidth().background(PlatinumPaint.metal).heightIn(min = 34.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (close != null) TitleBox(R.string.properties_close, 0, close) else Spacer(Modifier.width(6.dp))
    BoxWithConstraints(Modifier.weight(1f).then(if (shade != null) Modifier.combinedClickable(
      onClick = shade, onDoubleClick = shade) else Modifier)) {
      val cap = (maxWidth - 57.dp).coerceAtLeast(24.dp)
      Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Ridges(Modifier.weight(1f))
        PlatinumIcon(art, Modifier.size(18.dp))
        Text(title, Modifier.widthIn(max = cap).semantics { heading() }, style = PlatinumPaint.title,
          color = PlatinumPaint.ink, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Ridges(Modifier.weight(1f))
      }
    }
    if (maximize != null) TitleBox(R.string.preview_expand, 1, maximize)
    if (shade != null) TitleBox(if (shaded) R.string.preview_expand else R.string.preview_collapse, 2, shade)
    else Spacer(Modifier.width(6.dp))
  }
}

@Composable
private fun Pattern() {
  val dark = PlatinumPaint.dark
  Canvas(Modifier.fillMaxSize().background(if (dark) Color(0xff2e2e4c) else Color(0xff62639a))) {
    val grid = 101.dp.toPx()
    val unit = grid / 100f
    val deep = Color.Black.copy(.18f)
    val light = Color.White.copy(.15f)
    val mark = Path().apply {
      moveTo(-23 * unit, -20 * unit)
      lineTo(22 * unit, -20 * unit)
      lineTo(22 * unit, 20 * unit)
      lineTo(-23 * unit, 20 * unit)
      close()
      moveTo(5 * unit, -25 * unit)
      quadraticTo(-3 * unit, -12 * unit, -6 * unit, 3 * unit)
      lineTo(4 * unit, 3 * unit)
      lineTo(5 * unit, 26 * unit)
      moveTo(-16 * unit, 9 * unit)
      quadraticTo(0f, 18 * unit, 16 * unit, 8 * unit)
      for (x in listOf(-14f, 12f)) {
        moveTo(x * unit, -12 * unit)
        lineTo(x * unit, -6 * unit)
      }
    }
    for (row in 0..(size.height / grid).toInt()) {
      for (col in 0..(size.width / grid).toInt()) {
        val center = Offset(grid * (col + .44f), grid * (row + .39f))
        rotate(-14f, center) {
          translate(center.x, center.y) {
            drawPath(mark, light, style = Stroke(unit * 1.8f))
            translate(unit * 1.5f, unit * 1.6f) { drawPath(mark, deep, style = Stroke(unit * 1.8f)) }
          }
        }
      }
    }
  }
}

@Composable
private fun MacMenu(label: String, items: List<DeskItem>, badge: Boolean = false) {
  if (items.isEmpty()) return
  DeskMenu(items) { shown, toggle ->
    Box(Modifier.background(if (shown) PlatinumPaint.selection else Color.Transparent)
      .clickable(role = Role.Button, onClick = toggle).padding(horizontal = 8.dp).heightIn(min = 35.dp),
      contentAlignment = Alignment.Center) {
      if (badge) {
        Box(Modifier.semantics { contentDescription = label }) { PlatinumIcon("appearance", Modifier.size(21.dp)) }
      } else Text(label, style = PlatinumPaint.label, maxLines = 1, color = if (shown) Color.White else PlatinumPaint.ink)
    }
  }
}

@Composable
private fun ScrollColumn(scroll: ScrollState) {
  val scope = rememberCoroutineScope()
  var height by remember { mutableIntStateOf(0) }
  val viewport = scroll.viewportSize
  val distance = scroll.maxValue
  val enabled = viewport > 0 && distance in 1 until Int.MAX_VALUE
  val thumb = if (enabled) (height * viewport.toFloat() / (distance + viewport)).roundToInt()
    .coerceIn(minOf(height, with(LocalDensity.current) { 32.dp.roundToPx() }), height) else height
  val space = height - thumb
  val up = stringResource(R.string.folder_previous)
  val down = stringResource(R.string.folder_next)
  Column(Modifier.width(23.dp).fillMaxHeight().background(PlatinumPaint.tray).border(1.dp, Color.Black).padding(1.dp)) {
    Box(Modifier.fillMaxWidth().weight(1f).onSizeChanged { height = it.height }
      .background(if (enabled) Color(0xffaaaaaa) else PlatinumPaint.metal).platinumEdge(false, false)
      .draggable(rememberDraggableState { amount ->
        if (space > 0) scroll.dispatchRawDelta(amount * distance / space)
      }, Orientation.Vertical, enabled = enabled)) {
      if (enabled) {
        val length = with(LocalDensity.current) { thumb.toDp() }
        Box(Modifier.fillMaxWidth().offset { IntOffset(0, (scroll.value.toFloat() / distance * space).roundToInt()) }
          .height(length).background(Color(0xff9999ee)).platinumEdge(), contentAlignment = Alignment.Center) {
          Ridges(Modifier.size(11.dp, 12.dp))
        }
      }
    }
    for (reverse in listOf(true, false)) {
      Box(Modifier.fillMaxWidth().height(29.dp).platinumEdge(outline = false)
        .semantics { contentDescription = if (reverse) up else down }.clickable(
          enabled = if (reverse) scroll.canScrollBackward else scroll.canScrollForward, role = Role.Button,
        ) { scope.launch { scroll.animateScrollTo(scroll.value + (if (reverse) -1 else 1) * viewport / 2) } },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(11.dp, 6.dp).rotate(if (reverse) 0f else 180f)) {
          drawPath(Path().apply { moveTo(size.width / 2, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() },
            if (enabled) Color.Black else Color.Gray)
        }
      }
    }
  }
}

@Composable
private fun MacItem(desk: Desk, item: DeskItem, grid: Boolean, index: Int, modifier: Modifier) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val hot by source.collectIsHoveredAsState()
  DeskMenu(desk.commands(item), modifier) { shown, hold ->
    val active = pressed || hot || shown
    val paper = PlatinumPaint.surface
    val ink = if (active) Color.White else PlatinumPaint.ink
    val area = Modifier.fillMaxWidth().hoverable(source).combinedClickable(source, null, role = Role.Button,
      onClick = item.run, onLongClick = hold, onLongClickLabel = stringResource(R.string.more_options))
    if (grid) {
      Column(area.padding(horizontal = 3.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(53.dp).background(if (active) Color(0xff999999) else PlatinumPaint.tray)
          .platinumEdge(!active), contentAlignment = Alignment.Center) {
          PlatinumIcon(item.picture, Modifier.size(39.dp).alpha(if (active) .63f else 1f))
        }
        Text(item.label, Modifier.padding(top = 4.dp).background(if (active) Color.Black else paper)
          .padding(horizontal = 2.dp), style = PlatinumPaint.small, textAlign = TextAlign.Center,
          maxLines = 3, overflow = TextOverflow.Ellipsis, color = ink)
      }
    } else {
      Row(area.background(when {
        active -> PlatinumPaint.selection
        index % 2 == 0 -> PlatinumPaint.metal
        else -> lerp(PlatinumPaint.metal, paper, .55f)
      }).heightIn(min = 42.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PlatinumIcon(item.picture, Modifier.size(24.dp))
        Text(item.label, Modifier.weight(1f), color = ink, style = PlatinumPaint.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (item.note.isNotBlank()) Text(item.note, Modifier.widthIn(max = 92.dp), color = ink, style = PlatinumPaint.small,
          maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  }
}
@Composable
private fun Strip(items: List<DeskItem>, small: Boolean, toggle: () -> Unit, modifier: Modifier) {
  val shape = RoundedCornerShape(topEnd = 13.dp, bottomEnd = 13.dp)
  Row(modifier.clip(shape).background(PlatinumPaint.tray).border(1.dp, Color.Black, shape).padding(1.dp)
    .height(39.dp).animateContentSize(), verticalAlignment = Alignment.CenterVertically) {
    if (!small) Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
      for (item in items) {
        PlatinumKey(item, Modifier.width(42.dp).fillMaxHeight())
        Spacer(Modifier.width(1.dp).fillMaxHeight().background(Color(0xff585858)))
      }
    }
    val label = stringResource(if (small) R.string.preview_expand else R.string.preview_collapse)
    Box(Modifier.width(31.dp).fillMaxHeight().platinumEdge(outline = false)
      .semantics { contentDescription = label }.clickable(role = Role.Button, onClick = toggle),
      contentAlignment = Alignment.Center) {
      Ridges(Modifier.size(18.dp).rotate(90f))
    }
  }
}

@Composable
private fun DesktopShortcut(item: DeskItem) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Column(Modifier.width(75.dp).clickable(source, null, role = Role.Button, onClick = item.run)
    .padding(vertical = 5.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    PlatinumIcon(item.picture, Modifier.size(36.dp).alpha(if (down) .65f else 1f))
    Text(item.label, Modifier.padding(top = 3.dp).background(if (down) Color.Black else Color(0xffcecee1))
      .padding(horizontal = 3.dp), color = if (down) Color.White else Color.Black, style = PlatinumPaint.small,
      textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun Platinum(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  open: (HomeCategory) -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  var opened by rememberSaveable { mutableStateOf(true) }
  var full by rememberSaveable { mutableStateOf(false) }
  var folded by rememberSaveable { mutableStateOf(false) }
  var hidden by rememberSaveable { mutableStateOf(false) }
  var grid by rememberSaveable { mutableStateOf(true) }
  var section by rememberSaveable { mutableIntStateOf(0) }
  val motion = LocalMotion.current
  val scroll = rememberScrollState()
  fun show(group: Int) {
    opened = true
    folded = false
    section = group
  }
  gate(if (opened && !folded) "platinum/$section" else null)
  BackHandler(!opened || folded || full || section != 0) {
    when {
      !opened || folded -> show(section)
      section != 0 -> show(0)
      else -> full = false
    }
  }
  LaunchedEffect(section) { scroll.scrollTo(0) }
  Customize(links, trigger = { customize ->
    val desk = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val root = DeskItem(stringResource(R.string.app_name), "home") { show(0) }
    val groups = mutableListOf(root)
    for ((id, entries) in desk.groups) groups += DeskItem(stringResource(id), entries.first().picture) { show(id) }
    val icons = DeskItem(stringResource(R.string.grid_view), "grid") { grid = true; show(section) }
    val details = DeskItem(stringResource(R.string.list_view), "list") { grid = false; show(section) }
    val toggle = DeskItem(stringResource(if (grid) R.string.list_view else R.string.grid_view),
      if (grid) "list" else "grid") { grid = !grid; show(section) }
    val active = section.takeIf { it in desk.groups }
    val items = if (active == null) desk.places else desk.groups.getValue(active)
    val title = if (active == null) root.label else stringResource(active)
    val status = listOf(pluralStringResource(R.plurals.items_count, items.size, items.size),
      desk.storage.note).filter(String::isNotBlank).joinToString(", ")
    val drive = DeskItem(stringResource(R.string.home), "drive") { show(0) }
    val strip = listOfNotNull(root, desk.search, desk.storage, desk.find(HomeCategory.Downloads), toggle,
      desk.tabs.firstOrNull { it.picture == "tabs" }, desk.find(HomeCategory.StorageAnalysis), desk.prefs, desk.refresh)
    Box(modifier.fillMaxSize().background(PlatinumPaint.metal).windowInsetsPadding(WindowInsets.safeDrawing)) {
      Pattern()
      Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(PlatinumPaint.metal).platinumEdge(outline = false),
          verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            MacMenu(stringResource(R.string.menu), listOf(root, desk.prefs, desk.customize, desk.search) + desk.pins, true)
            MacMenu(stringResource(R.string.properties_type_file), desk.tabs + listOf(desk.storage, desk.search) + desk.quick)
            MacMenu(stringResource(R.string.luna_edit), listOf(desk.customize, desk.refresh) + desk.groups[R.string.home_actions].orEmpty())
            MacMenu(stringResource(R.string.luna_view), listOf(icons, details) + groups)
            MacMenu(stringResource(R.string.tabs), desk.windows + desk.tabs)
            MacMenu(stringResource(R.string.bookmarks), desk.pins + desk.groups[R.string.bookmarks].orEmpty())
            MacMenu(stringResource(R.string.settings), listOf(desk.prefs, desk.customize))
          }
          Text(clock(), Modifier.padding(horizontal = 5.dp), style = PlatinumPaint.small, maxLines = 1, color = PlatinumPaint.ink)
          DeskMenu(groups) { _, showMenu ->
            val label = stringResource(R.string.luna_folders)
            Box(Modifier.size(34.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = showMenu),
              contentAlignment = Alignment.Center) { PlatinumIcon("home", Modifier.size(20.dp)) }
          }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
          val low = maxHeight < 405.dp
          val edge = if (maxWidth >= 365.dp) 75.dp else 0.dp
          val pad by animateDpAsState(if (full) 0.dp else 9.dp, tween(if (motion) 150 else 0), label = "margin")
          val rail by animateDpAsState(if (full) 0.dp else edge, tween(if (motion) 150 else 0), label = "rail")
          val barHeight = if (full || low) 0.dp else 51.dp
          val space = maxHeight - pad * 2 - barHeight
          if (!opened || folded || !full && edge > 0.dp) {
            Column(Modifier.align(Alignment.TopEnd).fillMaxHeight().padding(bottom = 45.dp).verticalScroll(rememberScrollState())) {
              DesktopShortcut(drive)
              DesktopShortcut(desk.search)
              desk.find(HomeCategory.Downloads)?.let { DesktopShortcut(it) }
              if (!opened || folded) DesktopShortcut(desk.storage)
              desk.find(HomeCategory.Trash)?.let { DesktopShortcut(it) }
            }
          }
          if (!opened || folded) {
            Column(Modifier.align(Alignment.TopStart).padding(top = if (folded) 55.dp else 0.dp, bottom = 49.dp)
              .verticalScroll(rememberScrollState())) {
              for (item in (desk.pins + desk.quick + desk.prefs).take(7)) DesktopShortcut(item)
            }
          }
          androidx.compose.animation.AnimatedVisibility(opened, Modifier.align(Alignment.TopStart)
            .padding(start = pad, end = if (rail > 0.dp) rail else pad, top = pad),
            enter = if (motion) scaleIn(tween(160), .1f, TransformOrigin(1f, 0f)) + fadeIn(tween(130)) else EnterTransition.None,
            exit = if (motion) scaleOut(tween(140), .1f, TransformOrigin(1f, 0f)) + fadeOut(tween(120)) else ExitTransition.None) {
            Column(Modifier.fillMaxWidth().heightIn(max = space.coerceAtLeast(42.dp))
              .shadow(4.dp).background(PlatinumPaint.metal).platinumEdge().padding(3.dp)) {
              PlatinumTitle(title, art = if (active == null) "drive" else "folder",
                close = { opened = false; full = false }, maximize = { full = !full; folded = false },
                shade = { folded = !folded }, shaded = folded)
              androidx.compose.animation.AnimatedVisibility(!folded, Modifier.weight(1f),
                enter = if (motion) expandVertically(tween(165), expandFrom = Alignment.Top) else EnterTransition.None,
                exit = if (motion) shrinkVertically(tween(150), shrinkTowards = Alignment.Top) else ExitTransition.None) {
                Column(Modifier.fillMaxSize().background(PlatinumPaint.surface).border(1.dp, Color.Black).padding(1.dp)) {
                  DeskMenu(groups, Modifier.fillMaxWidth()) { _, menu ->
                    Text(status, Modifier.fillMaxWidth().background(PlatinumPaint.metal).platinumEdge(false, false)
                      .clickable(role = Role.Button, onClick = menu).padding(vertical = 6.dp, horizontal = 3.dp),
                      maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                      style = PlatinumPaint.small, color = PlatinumPaint.ink)
                  }
                  Row(Modifier.fillMaxWidth().weight(1f)) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                      val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                      val columns = if (!grid) 1 else (maxWidth / (78.dp * scale)).toInt().coerceIn(1, 8)
                      Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = if (grid) 4.dp else 0.dp)) {
                        for ((row, cells) in items.chunked(columns).withIndex()) {
                          Row(Modifier.fillMaxWidth()) {
                            for (item in cells) MacItem(desk, item, grid, row, Modifier.weight(1f))
                            if (cells.size < columns) Spacer(Modifier.weight((columns - cells.size).toFloat()))
                          }
                        }
                        if (access && (active == null || active == R.string.glass_device)) drives()
                      }
                    }
                    ScrollColumn(scroll)
                  }
                  if (!low) Row(Modifier.fillMaxWidth().height(26.dp).background(PlatinumPaint.metal),
                    verticalAlignment = Alignment.CenterVertically) {
                    DeskMenu(groups, Modifier.weight(1f)) { _, menu ->
                      Row(Modifier.fillMaxSize().platinumEdge(raised = false, outline = false)
                        .clickable(role = Role.Button, onClick = menu).padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PlatinumIcon(if (active == null) "home" else "folder", Modifier.size(16.dp))
                        Text(title, Modifier.padding(start = 4.dp), style = PlatinumPaint.small, maxLines = 1,
                          color = PlatinumPaint.ink, overflow = TextOverflow.Ellipsis)
                      }
                    }
                    PlatinumKey(toggle, Modifier.width(36.dp).fillMaxHeight())
                    val resize = stringResource(R.string.preview_expand)
                    Box(Modifier.width(23.dp).fillMaxHeight().semantics { contentDescription = resize }
                      .clickable(role = Role.Button) { full = !full }, contentAlignment = Alignment.Center) {
                      Ridges(Modifier.size(13.dp).rotate(-45f))
                    }
                  }
                }
              }
            }
          }
          if (!opened || folded || !full && !low) Strip(strip, hidden, { hidden = !hidden },
            Modifier.align(Alignment.BottomStart).widthIn(max = maxWidth - 14.dp).padding(bottom = 5.dp))
          Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = barHeight))
        }
      }
    }
  })
}
