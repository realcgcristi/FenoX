package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.home.Pulley
import com.local.filemanager.ui.theme.surface
import com.local.filemanager.ui.theme.epoch
import com.local.filemanager.ui.theme.plate

@Composable
internal fun StudioBar(style: Style, selecting: Boolean, searching: Boolean, path: @Composable () -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val p = style.surface()
  val active = selecting || searching
  val ink = when {
    style == Style.Kin && !active -> p.accent
    style == Style.Vim || style == Style.Silica -> p.accent
    active -> Color.White
    else -> p.heading
  }
  Column(Modifier.fillMaxWidth().background(if (selecting) p.focus else p.bar).statusBarsPadding()) {
    CompositionLocalProvider(LocalContentColor provides ink) {
      Row(Modifier.fillMaxWidth().then(if (style.collection) Modifier.epoch(style, true, active) else Modifier)
        .heightIn(min = 50.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val fieldColors = MaterialTheme.colorScheme
        val keyInk = if (style.collection) p.ink else ink
        MaterialTheme(colorScheme = fieldColors.copy(onSurface = keyInk, primary = keyInk)) { navigationIcon() }
        if (active) {
          Box(Modifier.weight(1f).padding(vertical = 5.dp).background(p.panel, RoundedCornerShape(4.dp)).padding(8.dp)) {
            CompositionLocalProvider(LocalContentColor provides p.ink) { title() }
          }
        } else {
          Box(Modifier.weight(1f).padding(horizontal = 5.dp),
            contentAlignment = if (style == Style.Silica) Alignment.CenterEnd else Alignment.CenterStart) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium) { title() }
          }
        }
        val bar = this
        if (active) MaterialTheme(colorScheme = fieldColors.copy(onSurface = keyInk, primary = keyInk)) {
          bar.actions()
        } else actions()
      }
    }
    if (!active) path()
  }
}

@Composable
internal fun StudioDock(style: Style, content: @Composable RowScope.() -> Unit) {
  val p = style.surface()
  val fill = when (style) {
    Style.Tape -> Color(0xffd0cfca)
    Style.Garmin, Style.Vim -> p.player
    else -> p.panel
  }
  CompositionLocalProvider(LocalContentColor provides if (style == Style.Garmin) Color.White else p.ink) {
    Row(Modifier.fillMaxWidth().then(if (style.collection) Modifier.epoch(style, false) else Modifier.background(fill))
      .navigationBarsPadding().horizontalScroll(rememberScrollState())
      .padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceEvenly, content = content)
  }
}

@Composable
internal fun StudioPath(style: Style, state: BrowserUiState, home: () -> Unit, open: (String) -> Unit,
  search: () -> Unit, grid: Boolean, toggle: () -> Unit,
) {
  val p = style.surface()
  val root = Environment.getExternalStorageDirectory().path
  val parts = listOf(BrowserSegment(stringResource(R.string.internal_storage), root)) + state.segments
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val map = style == Style.Garmin
  val vim = style == Style.Vim
  if (style == Style.Silica) Box(Modifier.fillMaxWidth().height(3.dp)
    .background(Brush.horizontalGradient(listOf(Color.Transparent, p.accent, Color.Transparent))))
  Row(Modifier.fillMaxWidth().then(if (style.collection) Modifier.epoch(style, false) else Modifier.background(p.panel)),
    verticalAlignment = Alignment.CenterVertically) {
    IconButton(home) { Icon(Icons.Rounded.Home, stringResource(R.string.home), tint = p.accent) }
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      parts.forEachIndexed { index, part ->
        if (map) {
          Canvas(Modifier.size(24.dp, 18.dp)) {
            drawLine(p.focus, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx())
            drawCircle(p.focus, 6.dp.toPx())
            drawCircle(Color.White, 3.dp.toPx())
          }
        } else if (index > 0) Text(when {
          style == Style.Risc -> "."
          style == Style.Fsn || vim -> "/"
          style == Style.Courier -> "↦"
          else -> "›"
        }, color = p.accent)
        Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { open(part.path) }.padding(horizontal = 6.dp),
          contentAlignment = Alignment.CenterStart) {
          Text(when {
            style == Style.Risc && index == 0 -> "ADFS::FenoX.$"
            vim && index == 0 -> "~"
            style == Style.Kin -> part.name.uppercase()
            else -> part.name
          }, Modifier.widthIn(max = 190.dp), color = p.ink,
            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
      }
    }
    IconButton(search) { Icon(Icons.Rounded.Search, stringResource(R.string.search), tint = p.accent) }
    IconButton(toggle) { Icon(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
      stringResource(if (grid) R.string.list_view else R.string.grid_view), tint = p.accent) }
  }
}

@Composable
internal fun StudioRow(style: Style, entry: FileEntry, target: Modifier, compact: Boolean, blue: Boolean, selected: Boolean, number: Int,
  content: @Composable RowScope.() -> Unit,
) {
  val p = style.surface()
  val active = blue || selected
  val ink = if (active) Color.White else p.ink
  val gap = if (compact) 5.dp else if (style == Style.Silica) 13.dp else 9.dp
  val divider = if (style == Style.Gear || style == Style.Silica || style == Style.Vim) 0f else .14f
  val skin = when {
    active -> Modifier.background(p.focus)
    style.collection -> Modifier.plate(style, entry.isDirectory)
    style == Style.Inbox -> Modifier.background(p.panel)
    else -> Modifier
  }
  val row = target.fillMaxWidth().then(skin)
    .drawBehind {
      if (divider > 0f) drawLine(p.ink.copy(divider), Offset(if (style == Style.Inbox) 64.dp.toPx() else 0f, size.height),
        Offset(size.width, size.height), 1f)
    }.padding(horizontal = if (compact) 10.dp else 15.dp, vertical = gap)
  CompositionLocalProvider(LocalContentColor provides ink) {
    Row(row, horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 13.dp),
      verticalAlignment = Alignment.CenterVertically) {
      if (style == Style.Vim) Text(number.toString().padStart(2), color = if (active) ink else p.accent,
        style = MaterialTheme.typography.labelMedium, maxLines = 1)
      if (style == Style.Tape) Box(Modifier.size(4.dp, 28.dp).background(
        if (entry.isDirectory) Color(0xff138a9e) else Color(0xffdf693e), CircleShape))
      content()
      if (entry.isDirectory && (style == Style.Garmin || style == Style.Gear || style == Style.Arena || style == Style.Timescape)) Text("›", color = ink, fontSize = 23.sp)
    }
  }
}

@Composable
internal fun StudioPull(
  style: Style?, top: () -> Boolean, active: Boolean, writable: Boolean,
  refresh: () -> Unit, create: () -> Unit, search: () -> Unit, content: @Composable () -> Unit,
) {
  if (style != Style.Silica) return content()
  val rows = mutableListOf<DeskItem>()
  if (active) {
    rows += DeskItem(stringResource(R.string.refresh), "refresh", run = refresh)
    if (writable) rows += DeskItem(stringResource(R.string.new_folder), "folder", run = create)
    rows += DeskItem(stringResource(R.string.search), "search", run = search)
  }
  Pulley(rows, top, content)
}

@Composable
internal fun RouteTitle(
  title: String, state: BrowserUiState, home: () -> Unit, open: (String) -> Unit,
  pinned: Boolean, bookmark: () -> Unit,
) {
  var itinerary by remember(state.path) { mutableStateOf(false) }
  val path = stringResource(R.string.properties_path)
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = path, role = Role.Button) {
    itinerary = true
  }, verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge,
      maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    Icon(Icons.Rounded.ExpandMore, null)
  }
  if (itinerary) BrowserSheet(path, { itinerary = false }) {
    val root = BrowserSegment(stringResource(R.string.internal_storage), Environment.getExternalStorageDirectory().path)
    Option(R.string.home, Icons.Rounded.Home) { itinerary = false; home() }
    val route = listOf(root) + state.segments
    Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
      route.forEachIndexed { index, part ->
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
          .clickable(role = Role.Button) { itinerary = false; open(part.path) },
          verticalAlignment = Alignment.CenterVertically) {
          RouteStop(index > 0, index < route.lastIndex)
          Text(part.name, Modifier.weight(1f).padding(end = 14.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
      }
    }
    Option(if (pinned) R.string.action_remove_bookmark else R.string.action_add_bookmark,
      if (pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder) { itinerary = false; bookmark() }
  }
}

@Composable
internal fun RouteStop(before: Boolean, after: Boolean) {
  val color = Style.Garmin.surface().focus
  Canvas(Modifier.size(48.dp, 52.dp)) {
    val y = if (before) 0f else center.y
    drawLine(color, Offset(center.x, y), Offset(center.x, if (after) size.height else center.y), 4.dp.toPx())
    drawCircle(color, 8.dp.toPx())
    drawCircle(Color.White, 4.dp.toPx())
  }
}

@Composable
internal fun TapeTabs(tabs: Tabs, path: String, recording: Boolean) {
  val tracks = tabs.entries
  val start = tracks.indexOfFirst { it.tab == tabs.active }.coerceAtLeast(0) / 4 * 4
  val inks = listOf(0xff12a8d7, 0xff69b457, 0xffedac40, 0xfff26736)
  val hidden = tabs.isPrivate(tabs.active)
  Row(Modifier.fillMaxWidth().background(Color(0xffd0cfca)).padding(6.dp, 4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    inks.forEachIndexed { index, ink ->
      val item = tracks.getOrNull(start + index)
      val current = item?.tab == tabs.active
      val empty = start + index - tracks.size
      val label = when {
        item != null -> item.path?.let { java.io.File(it).name } ?: stringResource(R.string.internal_storage)
        empty == 0 -> stringResource(R.string.new_tab)
        empty == 1 && recording -> stringResource(R.string.workspaces)
        empty == 2 || empty == 1 && !hidden -> stringResource(R.string.tab_private)
        else -> stringResource(R.string.tabs)
      }
      val title = if (item != null && tabs.isPrivate(item.tab)) stringResource(R.string.tab_private) else label
      val fill = if (current) Color(0xff101617) else Color(0xfff8f7f2)
      val text = if (current) Color.White else Color(0xff202526)
      Column(Modifier.weight(1f).background(fill, RoundedCornerShape(6.dp))
        .semantics { selected = current }.clickable(role = Role.Tab) {
          when {
            current -> tabs.visible = true
            item != null -> tabs.switch(item)
            empty == 0 -> tabs.new(path, secret = hidden)
            empty == 1 && recording -> tabs.workspaces = true
            empty == 2 || empty == 1 && !hidden -> tabs.new(path, secret = true)
            else -> tabs.visible = true
          }
        }.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(9.dp).background(Color(ink), CircleShape))
          if (item != null) Text("T" + (start + index + 1), color = text,
            style = MaterialTheme.typography.labelMedium, maxLines = 1)
          else Icon(when {
            empty == 0 -> Icons.Rounded.Add
            empty == 1 && recording -> Icons.Rounded.Dashboard
            empty == 2 || empty == 1 && !hidden -> Icons.Rounded.Lock
            else -> Icons.Rounded.Tab
          }, null, Modifier.size(16.dp), tint = text)
        }
        Text(title, color = text, maxLines = if (item == null) 2 else 1, overflow = TextOverflow.MiddleEllipsis,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}
