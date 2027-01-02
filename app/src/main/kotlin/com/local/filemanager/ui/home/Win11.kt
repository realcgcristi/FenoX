package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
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

internal object WinPaint {
  val label = letter(Style.Win11, 13, 17, 430)
  val small = letter(Style.Win11, 12, 15, 410)
  val title = letter(Style.Win11, 14, 18, 620)
  val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
  val surface @Composable get() = if (dark) Color(0xff191919) else Color.White
  val chrome @Composable get() = if (dark) Color(0xff262626) else Color(0xfff8f8f8)
  val ink @Composable get() = MaterialTheme.colorScheme.onSurface
  val detail @Composable get() = ink.copy(.72f)
  val edge @Composable get() = ink.copy(.12f)
  val hover @Composable get() = ink.copy(.07f)
  val blue @Composable get() = if (dark) Color(0xff60cdff) else Color(0xff0067c0)
  val mica @Composable get() = Brush.linearGradient(if (dark)
    listOf(Color(0xff262b34), Color(0xff2e2f34), Color(0xff21242f))
    else listOf(Color(0xffe6ecf5), Color(0xffececec), Color(0xffe0e6f4)))
}

@Composable
internal fun WinKey(
  item: DeskItem, modifier: Modifier = Modifier, enabled: Boolean = true, active: Boolean = false,
  text: Boolean = false, menu: Boolean = false, size: Dp = 18.dp,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val focus by source.collectIsFocusedAsState()
  val close = item.picture == "close" && (down || hover)
  val shape = if (item.picture in listOf("close", "minimize", "maximize", "restore")) RectangleShape
    else RoundedCornerShape(4.dp)
  val fill = when {
    close -> Color(0xffc42b1c)
    down -> WinPaint.ink.copy(.13f)
    hover || focus || active -> WinPaint.hover
    else -> Color.Transparent
  }
  val ink = if (close) Color.White else WinPaint.ink
  Row(modifier.defaultMinSize(minWidth = 37.dp, minHeight = 38.dp).alpha(if (enabled) 1f else .38f)
    .clip(shape).background(fill).hoverable(source, enabled)
    .clickable(source, null, enabled = enabled, role = Role.Button, onClick = item.run)
    .semantics { if (!text) contentDescription = item.label; if (active) selected = true }
    .padding(horizontal = if (text) 7.dp else 2.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
    Win11Icon(item.picture, Modifier.size(size).graphicsLayer { if (down) { scaleX = .9f; scaleY = .9f } }, ink)
    if (text) Text(item.label, Modifier.padding(start = 7.dp).widthIn(max = 125.dp), style = WinPaint.label, color = ink,
      overflow = TextOverflow.Ellipsis, maxLines = 1)
    if (menu) Win11Icon("down", Modifier.padding(start = 5.dp).size(12.dp), ink)
  }
}

@Composable
internal fun WinLine(vertical: Boolean = false) {
  Spacer((if (vertical) Modifier.size(1.dp, 21.dp) else Modifier.fillMaxWidth().height(1.dp)).background(WinPaint.edge))
}

@Composable
private fun PaneRow(desk: Desk, item: DeskItem, wide: Boolean, active: Boolean = false) {
  DeskMenu(desk.commands(item), Modifier.fillMaxWidth()) { shown, menu ->
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val down by source.collectIsPressedAsState()
    val focus by source.collectIsFocusedAsState()
    Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(4.dp))
      .background(if (active || hover || focus || shown || down) WinPaint.hover else Color.Transparent)
      .hoverable(source).combinedClickable(source, null, role = Role.Button, onClick = item.run, onLongClick = menu)
      .semantics { if (!wide) contentDescription = item.label; if (active) selected = true },
      contentAlignment = Alignment.CenterStart) {
      if (active) Box(Modifier.size(3.dp, 18.dp).background(WinPaint.blue, RoundedCornerShape(3.dp)))
      Row(Modifier.fillMaxWidth().padding(horizontal = if (wide) 10.dp else 0.dp),
        horizontalArrangement = if (wide) Arrangement.spacedBy(9.dp) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        Win11Icon(item.picture, Modifier.size(21.dp))
        if (wide) Text(item.label, Modifier.weight(1f), style = WinPaint.label, color = WinPaint.ink, maxLines = 1,
          overflow = TextOverflow.Ellipsis)
        if (wide && item in desk.pins) Win11Icon("pin", Modifier.size(13.dp), WinPaint.detail)
      }
    }
  }
}

@Composable
private fun Place(desk: Desk, item: DeskItem, modifier: Modifier, fraction: Float? = null, large: Boolean = false) {
  DeskMenu(desk.commands(item), modifier) { shown, menu ->
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val focus by source.collectIsFocusedAsState()
    val fill = when {
      shown || focus || pressed -> WinPaint.blue.copy(.14f)
      hover -> WinPaint.hover
      else -> Color.Transparent
    }
    Row(Modifier.fillMaxWidth().heightIn(min = if (large) 64.dp else 53.dp).clip(RoundedCornerShape(5.dp))
      .background(fill).hoverable(source).combinedClickable(source, null, role = Role.Button, onClick = item.run,
        onLongClickLabel = stringResource(R.string.action_more), onLongClick = menu)
      .padding(horizontal = 7.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Win11Icon(item.picture, Modifier.size(if (fraction != null) 47.dp else if (large) 37.dp else 27.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(item.label, style = WinPaint.label, color = WinPaint.ink, maxLines = 2,
          overflow = if (item.file == null) TextOverflow.Ellipsis else TextOverflow.MiddleEllipsis)
        if (fraction != null) Box(Modifier.padding(vertical = 3.dp).fillMaxWidth().height(8.dp)
          .background(WinPaint.ink.copy(.16f)).border(1.dp, WinPaint.edge)) {
          Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(if (fraction > .9f) Color(0xffdb4135) else WinPaint.blue))
        }
        if (item.note.isNotBlank()) Text(item.note, style = WinPaint.small, color = WinPaint.detail, maxLines = 1,
          overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun Group(
  desk: Desk, id: Int, items: List<DeskItem>, columns: Int, usage: Float?, header: Boolean, drives: @Composable () -> Unit,
) {
  var expanded by rememberSaveable(id) { mutableStateOf(true) }
  val angle by animateFloatAsState(if (expanded) 90f else 0f, tween(if (LocalMotion.current) 100 else 0), label = "group")
  if (header) Row(Modifier.fillMaxWidth().heightIn(min = 37.dp).clip(RoundedCornerShape(4.dp))
    .clickable(role = Role.Button, onClickLabel = stringResource(if (expanded) R.string.preview_collapse else R.string.preview_expand))
      { expanded = !expanded }.padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
    Win11Icon("next", Modifier.size(14.dp).rotate(angle))
    Text(stringResource(if (id == R.string.luna_folders) R.string.windows_quick else id),
      Modifier.semantics { heading() }, style = WinPaint.title, color = WinPaint.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
  if (!header || expanded) {
    val count = if (id == R.string.glass_device || id == R.string.recent_opened) 1 else columns
    for (row in items.chunked(count)) {
      Row(Modifier.fillMaxWidth()) {
        for (item in row) Place(desk, item, Modifier.weight(1f), if (item == desk.storage) usage else null, count > 1)
        if (row.size < count) Spacer(Modifier.weight((count - row.size).toFloat()))
      }
    }
    if (id == R.string.glass_device) drives()
  }
}

@Composable
private fun WinStart(desk: Desk, home: DeskItem, modifier: Modifier, dismiss: () -> Unit) {
  val shape = RoundedCornerShape(9.dp)
  val shortcuts = (desk.pins + desk.storage + desk.quick + desk.prefs).distinct().take(12)
  Column(modifier.shadow(9.dp, shape).background(WinPaint.mica).border(1.dp, WinPaint.edge, shape)) {
    Row(Modifier.fillMaxWidth().padding(15.dp).background(WinPaint.surface, RoundedCornerShape(22.dp))
      .border(1.dp, WinPaint.edge, RoundedCornerShape(22.dp)).clickable { dismiss(); desk.search.run() }
      .padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
      Win11Icon("search", Modifier.size(16.dp), WinPaint.blue)
      Text(desk.search.label, Modifier.padding(start = 10.dp), style = WinPaint.label, color = WinPaint.detail)
    }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 11.dp)) {
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.home_pinned), Modifier.weight(1f), style = WinPaint.title, color = WinPaint.ink)
        WinKey(desk.customize)
      }
      for (row in shortcuts.chunked(3)) {
        Row(Modifier.fillMaxWidth()) {
          for (item in row) Column(Modifier.weight(1f).clip(RoundedCornerShape(5.dp))
            .clickable(role = Role.Button) { dismiss(); item.run() }.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Win11Icon(item.picture, Modifier.size(34.dp))
            Text(item.label, Modifier.padding(top = 4.dp), textAlign = TextAlign.Center,
              style = WinPaint.small, color = WinPaint.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
          if (row.size < 3) Spacer(Modifier.weight((3 - row.size).toFloat()))
        }
      }
      if (desk.recent.isNotEmpty()) {
        Text(stringResource(R.string.recent_opened), Modifier.padding(8.dp), style = WinPaint.title, color = WinPaint.ink)
        for (item in desk.recent.take(3)) Place(desk, item, Modifier.fillMaxWidth())
      }
    }
    WinLine()
    Row(Modifier.fillMaxWidth().background(WinPaint.hover).padding(horizontal = 13.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically) {
      WinKey(home, text = true)
      Spacer(Modifier.weight(1f))
      WinKey(DeskItem(desk.prefs.label, "settings") { dismiss(); desk.prefs.run() })
    }
  }
}
@Composable
private fun Bloom() {
  val dark = WinPaint.dark
  Canvas(Modifier.fillMaxSize().background(Brush.verticalGradient(if (dark)
    listOf(Color(0xff08101d), Color(0xff052244)) else listOf(Color(0xffd9ebf5), Color(0xff80b5ed))))) {
    val w = size.width
    val h = size.height
    val start = if (dark) Color(0xff238bfa) else Color(0xff79dafa)
    repeat(14) { i ->
      val x = i / 13f
      val wave = Path().apply {
        moveTo(-w * .25f, h * (1.1f - .4f * x))
        cubicTo(w * (.3f - x), -h * (.27f - .91f * x), w * (.69f + x), h * (1f - x), w * (.75f + x), h * .26f)
        cubicTo(w * (.76f + x), h * .74f, w * (1.45f - x * .6f), h * (1.5f - x * .51f), w * .3f, h * 1.15f)
        close()
      }
      val wash = Brush.linearGradient(listOf(start, Color(0xff1261ed), Color(0xff001063), Color(0xff0542f1), start),
        Offset(w * (.2f + x * .4f), h * .37f), Offset(w * (.77f - x * .4f), h * 1.07f))
      drawPath(wave, wash)
      drawPath(wave, Color.White.copy(.28f), style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))
    }
  }
}

@Composable
internal fun Win11(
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
  var full by rememberSaveable { mutableStateOf(true) }
  var start by rememberSaveable { mutableStateOf(false) }
  var grid by rememberSaveable { mutableStateOf(true) }
  var rail by rememberSaveable { mutableStateOf<Boolean?>(null) }
  var sort by rememberSaveable { mutableIntStateOf(0) }
  var history by rememberSaveable { mutableStateOf(listOf(0)) }
  var cursor by rememberSaveable { mutableIntStateOf(0) }
  val motion = LocalMotion.current
  val scroll = rememberScrollState()
  val section = history[cursor]
  fun show(group: Int) {
    opened = true
    start = false
    if (section != group) {
      history = (history.take(cursor + 1) + group).takeLast(48)
      cursor = history.lastIndex
    }
  }
  gate(if (opened) "win11/$section" else null)
  BackHandler(start || !opened || cursor > 0) {
    when {
      start -> start = false
      !opened -> opened = true
      else -> cursor--
    }
  }
  LaunchedEffect(section) { scroll.scrollTo(0) }
  Customize(links, trigger = { customize ->
    val desk = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val home = DeskItem(stringResource(R.string.home), "home") { show(0) }
    val sections = mutableListOf(home)
    for ((id, entries) in desk.groups) {
      val label = stringResource(if (id == R.string.luna_folders) R.string.windows_quick else id)
      sections += DeskItem(label, entries.first().picture) { show(id) }
    }
    val active = section.takeIf { it in desk.groups }
    val title = if (active == null) home.label else sections[desk.groups.keys.indexOf(active) + 1].label
    val disk = stats.storage
    val usage = if (access && disk.totalBytes > 0) (disk.usedBytes.toFloat() / disk.totalBytes).coerceIn(0f, 1f) else null
    val groups = if (active == null) desk.groups else desk.groups.filterKeys { it == active }
    val count = groups.values.sumOf { it.size }
    val gridItem = DeskItem(stringResource(R.string.grid_view), "grid") { grid = true }
    val listItem = DeskItem(stringResource(R.string.list_view), "list") { grid = false }
    val sorting = listOf(DeskItem(stringResource(R.string.sort_name_asc), "sort") { sort = 1 },
      DeskItem(stringResource(R.string.sort_name_desc), "sort") { sort = -1 },
      DeskItem(stringResource(R.string.setup_defaults), "refresh") { sort = 0 })
    val back = DeskItem(stringResource(R.string.folder_previous), "back") { if (cursor > 0) cursor-- }
    val next = DeskItem(stringResource(R.string.folder_next), "forward") { if (cursor < history.lastIndex) cursor++ }
    val up = DeskItem(home.label, "up", run = home.run)
    val minimize = DeskItem(stringResource(R.string.preview_collapse), "minimize") { opened = false }
    val maximize = DeskItem(stringResource(if (full) R.string.preview_collapse else R.string.preview_expand),
      if (full) "restore" else "maximize") { full = !full }
    val close = DeskItem(stringResource(R.string.properties_close), "close") {
      opened = false; history = listOf(0); cursor = 0
    }
    val task = DeskItem(stringResource(R.string.app_name), "folder") { start = false; opened = !opened }
    val launchMenu = DeskItem(stringResource(R.string.luna_start), "launcher") { start = !start }
    BoxWithConstraints(modifier.fillMaxSize().background(WinPaint.mica).windowInsetsPadding(WindowInsets.safeDrawing)) {
      val wide = maxWidth >= 600.dp
      val low = maxHeight < 445.dp
      val compact = maxWidth < 350.dp
      val pad by animateDpAsState(if (full) 0.dp else if (wide) 18.dp else 10.dp,
        tween(if (motion) 150 else 0), label = "window")
      val pane = rail ?: wide
      val width by animateDpAsState(if (pane) 157.dp else 49.dp, tween(if (motion) 150 else 0), label = "pane")
      val shape = if (full) RectangleShape else RoundedCornerShape(8.dp)
      val height = if (low) 44.dp else 52.dp
      if (!opened || !full) Bloom()
      if (!opened) Column(Modifier.fillMaxSize().padding(bottom = height).verticalScroll(rememberScrollState()).padding(8.dp)) {
        for (item in listOfNotNull(task, desk.storage, desk.find(HomeCategory.Downloads),
          desk.find(HomeCategory.Trash), desk.prefs)) {
          Column(Modifier.width(90.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = item.run).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Win11Icon(item.picture, Modifier.size(42.dp))
            Text(item.label, style = WinPaint.label.copy(shadow = Shadow(Color.Black, Offset(1f, 2f), 5f)), color = Color.White,
              maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
          }
        }
      }
      androidx.compose.animation.AnimatedVisibility(opened, Modifier.fillMaxSize().padding(bottom = height).padding(pad),
        enter = if (motion) scaleIn(tween(190), .22f, TransformOrigin(.5f, 1f)) + fadeIn(tween(130)) else EnterTransition.None,
        exit = if (motion) scaleOut(tween(165), .22f, TransformOrigin(.5f, 1f)) + fadeOut(tween(110)) else ExitTransition.None) {
        Column(Modifier.fillMaxSize().shadow(if (full) 0.dp else 10.dp, shape).background(WinPaint.surface)) {
          Row(Modifier.fillMaxWidth().background(WinPaint.mica).padding(start = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.padding(top = 5.dp).background(WinPaint.chrome, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                .combinedClickable(role = Role.Tab, onClick = home.run, onDoubleClick = maximize.run)
                .heightIn(min = 36.dp).widthIn(min = if (compact) 90.dp else 121.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Win11Icon(if (active == null) "home" else "folder", Modifier.size(18.dp))
                Text(title, Modifier.padding(start = 8.dp).widthIn(max = 135.dp), style = WinPaint.label, color = WinPaint.ink,
                  maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (wide) for (tab in desk.windows.take(3)) WinKey(tab, text = true)
              desk.tabs.firstOrNull()?.let { WinKey(it) }
            }
            WinKey(minimize, size = 14.dp)
            WinKey(maximize, size = 14.dp)
            WinKey(close, size = 14.dp)
          }
          Row(Modifier.fillMaxWidth().background(WinPaint.chrome).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            WinKey(back, enabled = cursor > 0)
            if (!compact || history.size > 1) WinKey(next, enabled = cursor < history.lastIndex)
            if (!compact) WinKey(up, enabled = active != null)
            WinKey(desk.refresh, enabled = !refreshing)
            DeskMenu(sections, Modifier.weight(1f)) { _, toggle ->
              Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(5.dp)).background(WinPaint.surface)
                .border(1.dp, WinPaint.edge, RoundedCornerShape(5.dp)).clickable(role = Role.Button, onClick = toggle)
                .padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Win11Icon("home", Modifier.size(17.dp))
                Win11Icon("next", Modifier.padding(horizontal = 5.dp).size(12.dp))
                Text(title, Modifier.weight(1f), style = WinPaint.label, color = WinPaint.ink, maxLines = 1,
                  overflow = TextOverflow.Ellipsis)
                Win11Icon("next", Modifier.size(12.dp))
              }
            }
            WinKey(desk.search, Modifier.padding(start = 5.dp).clip(RoundedCornerShape(5.dp))
              .background(WinPaint.surface).border(1.dp, WinPaint.edge, RoundedCornerShape(5.dp)), text = wide)
          }
          Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            WinKey(DeskItem(stringResource(R.string.luna_folders), "menu") { rail = !pane }, active = pane)
            if (desk.tabs.isNotEmpty()) DeskMenu(desk.tabs + desk.windows) { lit, toggle ->
              WinKey(DeskItem(stringResource(R.string.tabs), "tabs", run = toggle), active = lit, text = wide, menu = wide)
            }
            WinLine(true)
            DeskMenu(sorting) { lit, toggle ->
              WinKey(DeskItem(stringResource(R.string.sort), "sort", run = toggle), active = lit || sort != 0, text = true, menu = true)
            }
            DeskMenu(listOf(gridItem, listItem)) { lit, toggle ->
              WinKey(DeskItem(stringResource(R.string.luna_view), if (grid) "grid" else "list", run = toggle),
                active = lit, text = true, menu = true)
            }
            WinLine(true)
            DeskMenu(listOf(desk.customize, desk.prefs, desk.refresh) + desk.tabs + sections) { lit, toggle ->
              WinKey(DeskItem(stringResource(R.string.action_more), "more", run = toggle), active = lit)
            }
            if (wide) WinKey(desk.customize, text = true)
          }
          WinLine()
          Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.width(width).fillMaxHeight().verticalScroll(rememberScrollState()).padding(4.dp)) {
              PaneRow(desk, home, pane, active == null)
              PaneRow(desk, desk.storage, pane)
              WinLine()
              for (item in (desk.pins + desk.quick).distinct()) PaneRow(desk, item, pane)
              WinLine()
              for (item in desk.groups[R.string.cat_network].orEmpty()) PaneRow(desk, item, pane)
              PaneRow(desk, desk.prefs, pane)
            }
            Spacer(Modifier.fillMaxHeight().width(1.dp).background(WinPaint.edge))
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
              val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
              val columns = if (!grid) 1 else ((maxWidth - 8.dp) / (143.dp * scale)).toInt().coerceIn(1, 5)
              Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 5.dp, vertical = 4.dp)) {
                for ((id, items) in groups) key(id) {
                  val entries = when (sort) {
                    -1 -> items.sortedByDescending { it.label.lowercase() }
                    1 -> items.sortedBy { it.label.lowercase() }
                    else -> items
                  }
                  Group(desk, id, entries, columns, usage, active == null) { if (access) drives() }
                }
              }
            }
          }
          if (!low) {
            WinLine()
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(pluralStringResource(R.plurals.items_count, count, count), Modifier.weight(1f),
                style = WinPaint.small, color = WinPaint.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
              WinKey(listItem, active = !grid)
              WinKey(gridItem, active = grid)
            }
          }
        }
      }
      if (start) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { start = false })
      androidx.compose.animation.AnimatedVisibility(start, Modifier.align(Alignment.BottomCenter).padding(9.dp)
        .padding(bottom = height),
        enter = if (motion) slideInVertically(tween(220)) { it } + fadeIn(tween(130)) else EnterTransition.None,
        exit = if (motion) slideOutVertically(tween(145)) { it } + fadeOut(tween(100)) else ExitTransition.None) {
        WinStart(desk, home, Modifier.widthIn(max = 425.dp).fillMaxWidth().heightIn(max = 570.dp)) { start = false }
      }
      Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).background(WinPaint.mica)) {
        WinLine()
        Row(Modifier.align(if (compact) Alignment.CenterStart else Alignment.Center).padding(horizontal = 5.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
          WinKey(launchMenu, active = start, size = 24.dp)
          WinKey(desk.search, Modifier.background(WinPaint.surface, RoundedCornerShape(20.dp)), text = wide, size = 21.dp)
          Box {
            WinKey(task, Modifier.width(43.dp), active = opened, size = 29.dp)
            if (opened) Box(Modifier.align(Alignment.BottomCenter).size(17.dp, 3.dp).background(WinPaint.blue, RoundedCornerShape(3.dp)))
          }
          WinKey(desk.prefs, size = 25.dp)
        }
        Text(clock(true), Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).widthIn(max = if (compact) 115.dp else 86.dp),
          style = WinPaint.small, color = WinPaint.ink, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = height))
    }
  })
}
