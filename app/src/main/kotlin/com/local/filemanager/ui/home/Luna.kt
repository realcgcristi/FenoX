package com.local.filemanager.ui.home

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.gate
import java.io.File
import java.util.Date
import kotlinx.coroutines.delay

private enum class Window { Full, Framed, Minimized, Closed }
private enum class Pane { Tasks, Tree, None }

private class Command(val label: String, val icon: String, val action: () -> Unit)
private fun HomeLink.command() = Command(title, art(), open)

private object Below : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
  ): IntOffset {
    val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
    val y = if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom
      else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
    return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y)
  }
}

@Composable
private fun CommandRow(command: Command, dismiss: () -> Unit, bold: Boolean = false, size: Dp = 22.dp) {
  val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hot by source.collectIsHoveredAsState()
  val focused by source.collectIsFocusedAsState()
  val active = down || hot || focused
  Row(Modifier.fillMaxWidth().background(if (active) LunaPaint.blue else Color.Transparent)
    .hoverable(source).clickable(source, null, role = Role.Button) { dismiss(); command.action() }
    .heightIn(min = 42.dp).padding(horizontal = 8.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    LunaIcon(command.icon, size)
    LunaLabel(command.label, Modifier.weight(1f), if (bold) LunaPaint.section else LunaPaint.body,
      if (active) Color.White else LunaPaint.text, 2)
  }
}

@Composable
private fun Options(entries: List<Command>, trigger: @Composable (Boolean, () -> Unit) -> Unit) {
  var shown by remember { mutableStateOf(false) }
  val motion = LocalMotion.current
  Box {
    trigger(shown) { shown = !shown }
    if (shown) Popup(Below, { shown = false }, PopupProperties(focusable = true)) {
      val height = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
      var entered by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) { entered = true }
      val alpha by animateFloatAsState(if (entered || !motion) 1f else 0f, tween(90), label = "menu")
      Column(Modifier.width(235.dp).heightIn(max = with(LocalDensity.current) { (height * .64f).toDp() })
        .graphicsLayer { this.alpha = alpha }.shadow(4.dp).background(LunaPaint.paper)
        .border(1.dp, Color(0xff777777)).padding(3.dp).verticalScroll(rememberScrollState())) {
        for (command in entries) CommandRow(command, { shown = false })
      }
    }
  }
}

@Composable
private fun Menu(label: Int, entries: List<Command>) {
  if (entries.isEmpty()) return
  Options(entries) { active, toggle ->
    LunaLabel(stringResource(label), Modifier.background(if (active) LunaPaint.blue else Color.Transparent)
      .clickable(role = Role.Button, onClick = toggle).padding(horizontal = 9.dp, vertical = 7.dp),
      LunaPaint.small, if (active) Color.White else LunaPaint.text)
  }
}

@Composable
private fun Section(title: Int, entries: List<Command>, content: @Composable ColumnScope.() -> Unit = {}) {
  var shown by rememberSaveable(title) { mutableStateOf(true) }
  val night = LunaPaint.dark
  val motion = LocalMotion.current
  val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)
  val surface = if (night) listOf(Color(0xff3f536e), Color(0xff314058))
    else listOf(Color.White, Color(0xfff9faff), Color(0xffb5c5ee))
  Column(Modifier.fillMaxWidth().clip(shape)) {
    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(surface))
      .clickable(role = Role.Button) { shown = !shown }
      .heightIn(min = 32.dp).padding(horizontal = 7.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      LunaLabel(stringResource(title), Modifier.weight(1f).semantics { heading() }, LunaPaint.section,
        LunaPaint.link, 3)
      LunaDisclosure(shown)
    }
    androidx.compose.animation.AnimatedVisibility(shown,
      enter = if (motion) expandVertically(tween(190), expandFrom = Alignment.Top) + fadeIn(tween(120)) else EnterTransition.None,
      exit = if (motion) shrinkVertically(tween(170), shrinkTowards = Alignment.Top) + fadeOut(tween(130)) else ExitTransition.None) {
      Column(Modifier.fillMaxWidth().background(if (night) Color(0xff242e42) else Color(0xffd6dff7))
        .border(1.dp, Color.White.copy(if (night) .23f else 1f)).padding(vertical = 4.dp)) {
        entries.forEach { command ->
          Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = command.action)
            .heightIn(min = 39.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            LunaIcon(command.icon, 17.dp)
            LunaLabel(command.label, Modifier.weight(1f), LunaPaint.small, LunaPaint.link, 3)
          }
        }
        content()
      }
    }
  }
}

@Composable
private fun Side(
  pane: Pane, tasks: List<Command>, places: List<Command>, hierarchy: List<Command>,
  stats: HomeStats, access: Boolean, modifier: Modifier,
) {
  val dark = LunaPaint.dark
  val background = when {
    pane == Pane.Tree -> Brush.verticalGradient(listOf(LunaPaint.paper, LunaPaint.paper))
    dark -> Brush.verticalGradient(listOf(Color(0xff263a66), Color(0xff182449)))
    else -> Brush.verticalGradient(listOf(Color(0xff7ba2e7), Color(0xff6375d6)))
  }
  Column(modifier.fillMaxHeight().background(background).verticalScroll(rememberScrollState())
    .padding(if (pane == Pane.Tree) 0.dp else 9.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (pane == Pane.Tree) {
      Column(Modifier.fillMaxWidth()) {
        LunaLabel(stringResource(R.string.luna_folders), Modifier.fillMaxWidth().background(LunaPaint.chrome)
          .lunaRule().padding(8.dp).semantics { heading() }, LunaPaint.section)
        for ((i, command) in hierarchy.withIndex()) {
          Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = command.action)
            .heightIn(min = 38.dp).padding(start = if (i == 0) 7.dp else 17.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LunaIcon(command.icon, 18.dp)
            LunaLabel(command.label, Modifier.weight(1f).padding(start = 4.dp), LunaPaint.small, lines = 3)
          }
        }
      }
    } else {
      Section(R.string.luna_tasks, tasks)
      if (places.isNotEmpty()) Section(R.string.luna_places, places)
      if (access && stats.storage.totalBytes > 0) Section(R.string.luna_details, emptyList()) {
        val disk = stats.storage
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
          LunaLabel(stringResource(R.string.cat_internal_storage), style = LunaPaint.section, lines = 3)
          LunaLabel(stringResource(R.string.storage_usage, formatSize(disk.usedBytes), formatSize(disk.totalBytes)),
            style = LunaPaint.small, lines = 3)
          Box(Modifier.fillMaxWidth().height(13.dp).border(.8.dp, Color(0xff707070)).background(LunaPaint.paper).padding(2.dp)) {
            val fill = (disk.usedBytes.toFloat() / disk.totalBytes).coerceIn(0f, 1f)
            Row(Modifier.fillMaxWidth(fill).fillMaxHeight().clipToBounds(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
              repeat(38) {
                Box(Modifier.width(7.dp).fillMaxHeight().background(Brush.verticalGradient(
                  listOf(Color(0xffb7e6ac), Color(0xff29bd29), Color(0xff4cd34b), Color(0xffb2ecb3)))))
              }
            }
          }
          LunaLabel(stringResource(R.string.storage_used_percent, disk.usedPercent), style = LunaPaint.small, lines = 2)
        }
      }
    }
  }
}

@Composable
private fun Group(
  title: Int, links: List<HomeLink>, columns: Int, grid: Boolean, actions: (HomeLink) -> List<Command>,
  change: (() -> Unit)?, extra: @Composable () -> Unit = {},
) {
  if (links.isEmpty()) return
  val divider = if (LunaPaint.dark) Color(0xff5d9df3) else Color(0xff659beb)
  Row(Modifier.fillMaxWidth().clickable(enabled = change != null) { change?.invoke() }
    .padding(start = 11.dp, end = 6.dp, top = 7.dp, bottom = 1.dp),
    verticalAlignment = Alignment.CenterVertically) {
    LunaLabel(stringResource(title), Modifier.weight(1f).semantics { heading() }, LunaPaint.section, lines = 2)
  }
  Spacer(Modifier.fillMaxWidth(.88f).height(1.dp).background(Brush.horizontalGradient(
    listOf(divider, divider.copy(.5f), divider.copy(0f)))))
  for (row in links.chunked(columns)) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
      for (link in row) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
          Options(actions(link)) { selected, hold ->
            val area = Modifier.fillMaxWidth().fillMaxHeight()
              .background(if (selected) LunaPaint.blue else Color.Transparent)
              .combinedClickable(role = Role.Button, onClick = link.open, onLongClick = hold,
                onLongClickLabel = stringResource(R.string.more_options))
              .padding(horizontal = if (grid) 4.dp else 11.dp, vertical = 6.dp)
            val color = if (selected) Color.White else LunaPaint.text
            if (grid) {
              Column(area.heightIn(min = 83.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LunaIcon(link.art(), 45.dp)
                LunaLabel(link.title, Modifier.padding(top = 3.dp), LunaPaint.small.copy(textAlign = TextAlign.Center), color, 3)
              }
            } else {
              Row(area.heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                LunaIcon(link.art(), 38.dp)
                Column(Modifier.weight(1f)) {
                  LunaLabel(link.title, color = color, lines = 3)
                  if (link.detail.isNotBlank()) LunaLabel(link.detail, style = LunaPaint.small,
                    color = if (selected) Color.White else LunaPaint.quiet, lines = 2)
                }
              }
            }
          }
        }
      }
      if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
    }
  }
  extra()
}

@Composable
private fun StartMenu(
  title: String, left: List<Command>, right: List<Command>, close: () -> Unit,
  settings: () -> Unit, refresh: () -> Unit,
) {
  val motion = LocalMotion.current
  var ready by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { ready = true }
  val progress by animateFloatAsState(if (ready || !motion) 1f else 0f, tween(150), label = "start")
  Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
    null, onClick = close))
  Column(Modifier.widthIn(max = 382.dp).fillMaxWidth().heightIn(max = 488.dp)
    .graphicsLayer { translationY = size.height * (1f - progress); alpha = progress }
    .shadow(7.dp, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)).background(Color(0xff1764cc))
    .padding(horizontal = 2.dp)) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff1751c4),
      Color(0xff3986de)))).padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically) {
      LunaIcon("computer", 38.dp, Modifier.border(2.dp, Color.White, RoundedCornerShape(4.dp)).padding(3.dp))
      LunaLabel(title, Modifier.padding(start = 10.dp), LunaPaint.caption, Color.White)
    }
    Spacer(Modifier.fillMaxWidth().height(2.dp).background(Brush.horizontalGradient(
      listOf(Color(0xfffff2de), Color(0xfff79218), Color(0xfffff2de)))))
    Row(Modifier.fillMaxWidth().weight(1f, fill = false).height(IntrinsicSize.Min)) {
      Column(Modifier.weight(1f).fillMaxHeight().background(LunaPaint.paper).verticalScroll(rememberScrollState())) {
        for ((i, item) in left.withIndex()) CommandRow(item, close, i < 2, 28.dp)
      }
      Column(Modifier.weight(1f).fillMaxHeight().background(if (LunaPaint.dark) Color(0xff1a334e) else Color(0xffd3e5fa))
        .verticalScroll(rememberScrollState())) {
        for (item in right) CommandRow(item, close, true)
      }
    }
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff438bdf), Color(0xff1763cc))))
      .padding(horizontal = 7.dp), horizontalArrangement = Arrangement.End) {
      LunaKey(R.string.refresh, { close(); refresh() }, Modifier.weight(1f)) {
        LunaIcon("refresh", 20.dp)
        LunaLabel(stringResource(R.string.refresh), Modifier.padding(start = 5.dp), LunaPaint.small, Color.White)
      }
      LunaKey(R.string.settings, { close(); settings() }, Modifier.weight(1f)) {
        LunaIcon("settings", 20.dp)
        LunaLabel(stringResource(R.string.settings), Modifier.padding(start = 5.dp), LunaPaint.small, Color.White)
      }
    }
  }
}

@Composable
private fun Taskbar(start: Boolean, open: () -> Unit, visible: Boolean, running: Boolean, title: String,
  restore: () -> Unit, shortcuts: List<Command>, compact: Boolean) {
  val context = LocalContext.current
  val clock by produceState(Date(), context) {
    while (true) {
      delay(60000 - System.currentTimeMillis() % 60000)
      value = Date()
    }
  }
  val now = DateFormat.getTimeFormat(context).format(clock)
  val edge = RoundedCornerShape(topEnd = 17.dp, bottomEnd = 17.dp)
  Row(Modifier.fillMaxWidth().background(LunaPaint.bar).heightIn(min = if (compact) 40.dp else 47.dp)
    .height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.fillMaxHeight().shadow(2.dp, edge).background(LunaPaint.green)
      .background(if (start) Color.Black.copy(.21f) else Color.Transparent)
      .clickable(role = Role.Button, onClick = open).padding(start = 8.dp, end = 14.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      LunaIcon("folders", 22.dp)
      LunaLabel(stringResource(R.string.luna_start), Modifier.widthIn(max = 105.dp), LunaPaint.start, Color.White)
    }
    if (running) {
      val shape = RoundedCornerShape(4.dp)
      val fill = if (visible) Color(0xff1844a7) else Color(0xff417cef)
      Row(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 7.dp, vertical = 5.dp)
        .background(fill, shape).border(1.dp, if (visible) Color(0xff0a3488) else Color(0xff79adf7), shape)
        .clip(shape).clickable(role = Role.Button, onClick = restore).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        LunaIcon("computer", 18.dp)
        LunaLabel(title, Modifier.weight(1f), LunaPaint.small, Color.White)
      }
    } else Spacer(Modifier.weight(1f))
    for (command in shortcuts) {
      Box(Modifier.width(42.dp).fillMaxHeight().clickable(role = Role.Button, onClick = command.action)
        .semantics { contentDescription = command.label }, contentAlignment = Alignment.Center) {
        LunaIcon(command.icon, 23.dp)
      }
    }
    Row(Modifier.fillMaxHeight().background(LunaPaint.tray), verticalAlignment = Alignment.CenterVertically) {
      Spacer(Modifier.fillMaxHeight().width(1.dp).background(Color(0xff134293)))
      LunaLabel(now, Modifier.padding(horizontal = 10.dp), LunaPaint.small.copy(
        shadow = Shadow(Color(0xff11569a), Offset(1f, 1f), 1f)), Color.White)
    }
  }
}

@Composable
private fun Navigation(
  name: String, root: Boolean, back: () -> Unit, next: (() -> Unit)?, lookup: Command,
  tree: Command, active: Boolean, views: List<Command>, paths: List<Command>, compact: Boolean, refresh: () -> Unit,
) {
  Row(Modifier.fillMaxWidth().lunaRule().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 180f
    LunaKey(R.string.player_back, back, enabled = !root) {
      LunaArrow(direction, enabled = !root)
      LunaLabel(stringResource(R.string.player_back), Modifier.padding(start = 4.dp), LunaPaint.small)
    }
    LunaKey(R.string.folder_next, { next?.invoke() }, Modifier.width(38.dp), enabled = next != null) {
      LunaArrow(180f - direction, enabled = next != null)
    }
    LunaKey(R.string.navigate_up, back, Modifier.width(38.dp), enabled = !root) {
      Box {
        LunaIcon("folder", 26.dp)
        LunaIcon("up", 16.dp, Modifier.align(Alignment.BottomEnd))
      }
    }
    Spacer(Modifier.width(1.dp).height(25.dp).background(Color.Black.copy(.24f)))
    LunaKey(R.string.search, lookup.action) {
      LunaIcon("search", 25.dp)
      LunaLabel(lookup.label, Modifier.padding(start = 3.dp), LunaPaint.small)
    }
    LunaKey(R.string.luna_folders, tree.action, active = active) {
      LunaIcon("folders", 25.dp)
      LunaLabel(tree.label, Modifier.padding(start = 3.dp), LunaPaint.small)
    }
    Spacer(Modifier.width(1.dp).height(25.dp).background(Color.Black.copy(.24f)))
    Options(views) { selected, toggle ->
      LunaKey(R.string.luna_view, toggle, active = selected) { LunaIcon("grid", 24.dp) }
    }
  }
  if (compact) return
  Row(Modifier.fillMaxWidth().lunaRule().padding(start = 8.dp, end = 3.dp, top = 2.dp, bottom = 2.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    LunaLabel(stringResource(R.string.luna_address), Modifier.widthIn(max = 86.dp), LunaPaint.small, LunaPaint.quiet)
    Box(Modifier.weight(1f)) {
      Options(paths) { pressed, toggle ->
        Row(Modifier.fillMaxWidth().heightIn(min = 33.dp).background(LunaPaint.paper)
          .border(1.dp, Color(0xff7f9db9)).clickable(role = Role.Button, onClick = toggle)
          .padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
          LunaIcon(if (root) "computer" else "folder", 19.dp, Modifier.padding(horizontal = 4.dp))
          LunaLabel(name, Modifier.weight(1f), LunaPaint.small)
          Canvas(Modifier.size(27.dp).background(Brush.verticalGradient(listOf(Color(0xffdef0ff),
            Color(0xffaec6f3))), RoundedCornerShape(3.dp)).padding(8.dp).rotate(if (pressed) 180f else 0f)) {
            for (x in listOf(0f, 1f)) drawLine(Color(0xff3d63aa), Offset(x * size.width, size.height * .25f),
              Offset(size.width / 2, size.height * .75f), 1.8.dp.toPx())
          }
        }
      }
    }
    LunaKey(R.string.refresh, refresh, Modifier.width(36.dp).height(36.dp)) {
      LunaIcon("refresh", 25.dp)
    }
  }
}

@Composable
private fun DesktopIcons(items: List<Command>) {
  Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(6.dp)) {
    for (command in items) {
      Column(Modifier.width(103.dp).clickable(role = Role.Button, onClick = command.action)
        .padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LunaIcon(command.icon, 44.dp)
        LunaLabel(command.label, Modifier.padding(top = 4.dp), LunaPaint.section.copy(textAlign = TextAlign.Center,
          shadow = Shadow(Color.Black, Offset(1.7f, 1.7f), 3f)), Color.White, 3)
      }
    }
  }
}

@Composable
internal fun Luna(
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
  val tabs = LocalTabs.current
  val store = SettingsStore.get(LocalContext.current)
  val paused by store.paused.collectAsStateWithLifecycle()
  val motion = LocalMotion.current
  val fold = LocalFold.current?.takeIf { it.vertical }
  var start by rememberSaveable { mutableStateOf(false) }
  var window by rememberSaveable { mutableStateOf(Window.Full) }
  var pane by rememberSaveable { mutableStateOf(Pane.Tasks) }
  var grid by rememberSaveable { mutableStateOf(false) }
  var section by rememberSaveable { mutableIntStateOf(0) }
  var forward by rememberSaveable { mutableIntStateOf(0) }
  val disk = stats.storage
  val storage = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, if (access && disk.totalBytes > 0) stringResource(R.string.analysis_free_space,
      formatSize(disk.freeBytes)) else "") { if (access) open(HomeCategory.InternalStorage) else grant() }
  val groups = linkedMapOf(
    R.string.glass_device to listOf(storage),
    R.string.home_pinned to links.pinned.filter { access || it.category != null },
    R.string.luna_folders to links.categories,
    R.string.cat_network to links.network,
    R.string.smart_folders to if (access) links.folders else emptyList(),
    R.string.bookmarks to if (access) links.sections.getValue(R.string.bookmarks) else emptyList(),
    R.string.home_actions to links.actions + listOfNotNull(links.analysis),
  ).filterValues { it.isNotEmpty() }
  val current = section.takeIf { it in groups } ?: 0
  val visible = window == Window.Full || window == Window.Framed
  val computer = stringResource(R.string.luna_computer)
  val title = if (current == 0) computer else stringResource(current)
  val home = Command(computer, "computer") {
    if (current != 0) forward = current
    section = 0
    window = Window.Full
  }
  val lookup = Command(stringResource(R.string.search), "search", if (access) search else grant)
  val prefs = Command(stringResource(R.string.settings), "settings", settings)
  val reload = Command(stringResource(if (refreshing) R.string.loading else R.string.refresh), "refresh", refresh)
  val all = groups.values.flatten()
  val favorites = groups[R.string.home_pinned].orEmpty() + groups[R.string.bookmarks].orEmpty()
  val places = links.actions.map { it.command() }
  val pinned = favorites.map { it.command() }
  val paths = mutableListOf(home)
  for (id in groups.keys) {
    paths += Command(stringResource(id), "folder") { section = id; forward = 0; window = Window.Full }
  }
  val taskTabs = if (access && store.recording && !paused && tabs != null) tabs.cards().flatten().map { card ->
    val label = card.path?.let { File(it).name }?.takeUnless { card.path == tabs.root } ?: storage.title
    Command(label, "folder") { tabs.switch(card, resume = true) }
  } else emptyList()
  val newTab = mutableListOf<Command>()
  if (access && tabs != null) {
    newTab += Command(stringResource(R.string.new_tab), "tabs") { tabs.new() }
    newTab += Command(stringResource(R.string.tab_private), "tabs") { tabs.new(secret = true) }
    newTab += Command(stringResource(R.string.tabs), "tabs") { tabs.visible = true }
    newTab += Command(stringResource(R.string.workspaces), "folders") { tabs.workspaces = true }
    if (store.recording && !paused && tabs.canReopen) {
      newTab += Command(stringResource(R.string.tab_reopen), "recent") { tabs.reopen() }
    }
  }
  gate(if (start) "luna/start" else null)
  BackHandler(start || current != 0 || window != Window.Full || pane == Pane.Tree) {
    when {
      start -> start = false
      window != Window.Full -> window = Window.Full
      current != 0 -> home.action()
      else -> pane = Pane.Tasks
    }
  }
  BoxWithConstraints(modifier.fillMaxSize().background(Color(0xff1958cb)).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val compact = maxHeight < 385.dp
    val landscape = maxWidth >= 566.dp
    val framed = window == Window.Framed
    val outer by animateDpAsState(if (framed) 11.dp else 0.dp, tween(if (motion) 175 else 0), label = "bounds")
    val width = maxWidth - outer * 2 - 6.dp
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val fits = width >= (306 * scale.coerceAtMost(1.5f)).dp
    val side = if (pane != Pane.None && fits) fold?.start ?: (width * .37f).coerceIn(118.dp, 215.dp) else 0.dp
    val gap = fold?.gap ?: 0.dp
    val columns = ((width - side - gap) / (if (grid) 93.dp else 183.dp) / scale).toInt().coerceIn(1, 8)
    Customize(links, trigger = { customize ->
      val edit = Command(stringResource(R.string.home_customize), "edit", customize)
      val tree = Command(stringResource(R.string.luna_folders), "folders") {
        if (fits) pane = if (pane == Pane.Tree) Pane.Tasks else Pane.Tree
        else section = if (current == R.string.luna_folders) 0 else R.string.luna_folders
      }
      val tasks = listOfNotNull(links.analysis?.command(), prefs, edit)
      val views = listOf(Command(stringResource(R.string.grid_view), "grid") { grid = true },
        Command(stringResource(R.string.list_view), "list") { grid = false }, tree) +
        (if (fits) listOf(Command(stringResource(R.string.luna_tasks), "details") {
          pane = if (pane == Pane.Tasks) Pane.None else Pane.Tasks
        }) else emptyList()) + reload
      val resources = androidx.compose.ui.platform.LocalResources.current
      fun options(link: HomeLink): List<Command> {
        val commands = mutableListOf(Command(resources.getString(R.string.quick_open), link.art(), link.open))
        if (link != storage && access) {
          val pins = links.layout.pins
          val pin = link.key !in pins
          commands += Command(resources.getString(if (pin) R.string.home_pin else R.string.home_unpin, link.title),
            "favorites") { links.save(links.layout.copy(pins = if (pin) pins + link.key else pins - link.key)) }
          commands += Command(resources.getString(R.string.home_hide, link.title), "edit") {
            links.save(links.layout.copy(hidden = links.layout.hidden + link.key))
          }
          if (link.key.startsWith('/')) commands += Command(resources.getString(R.string.action_remove_bookmark),
            "trash") { remove(link.key) }
        }
        commands += edit
        return commands
      }
      Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
          if (!visible || framed || outer > 0.dp) {
            Image(painterResource(R.drawable.luna29_clouds), null, Modifier.fillMaxSize(),
              alignment = BiasAlignment(0f, .74f), contentScale = ContentScale.Crop)
            if (!visible) DesktopIcons(listOf(home, storage.command()) +
              all.filter { it.category == HomeCategory.Downloads || it.category == HomeCategory.Trash }
                .map { it.command() } + prefs)
          }
          androidx.compose.animation.AnimatedVisibility(visible, Modifier.fillMaxSize().padding(outer),
            enter = if (motion) scaleIn(tween(190), .77f, TransformOrigin(.32f, 1f)) + fadeIn(tween(145)) else EnterTransition.None,
            exit = if (motion) scaleOut(tween(170), .67f, TransformOrigin(.32f, 1f)) + fadeOut(tween(165)) else ExitTransition.None) {
            val shape = if (framed) RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp) else RectangleShape
            val offset = remember { mutableFloatStateOf(0f) }
            val threshold = with(LocalDensity.current) { 38.dp.toPx() }
            Column(Modifier.fillMaxSize().graphicsLayer { translationY = offset.floatValue.coerceIn(-threshold, threshold) * .35f }
              .shadow(if (framed) 6.dp else 0.dp, shape).background(Color(0xff004ad6))) {
              Row(Modifier.fillMaxWidth().background(LunaPaint.title).padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val toggle = { window = if (framed) Window.Full else Window.Framed }
                Row(Modifier.weight(1f).heightIn(min = 39.dp).draggable(
                  rememberDraggableState { offset.floatValue += it }, Orientation.Vertical,
                  onDragStopped = { speed ->
                    if (speed > 850 || offset.floatValue > threshold) window = Window.Minimized
                    if (speed < -850 || offset.floatValue < -threshold) window = Window.Full
                    offset.floatValue = 0f
                  }).combinedClickable(onClick = toggle, onDoubleClick = toggle).padding(horizontal = 5.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                  LunaIcon(if (current == 0) "computer" else "folder", 21.dp)
                  LunaLabel(title, Modifier.padding(start = 6.dp), LunaPaint.caption, Color.White)
                }
                LunaFrameButton(0) { window = Window.Minimized }
                LunaFrameButton(if (framed) 1 else 2, toggle)
                LunaFrameButton(3) { window = Window.Closed; section = 0; forward = 0 }
              }
              Column(Modifier.fillMaxSize().padding(start = 3.dp, end = 3.dp, bottom = 3.dp).background(LunaPaint.chrome)) {
                Row(Modifier.fillMaxWidth().lunaRule(), verticalAlignment = Alignment.CenterVertically) {
                  Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Menu(R.string.properties_type_file, listOf(storage.command(), lookup) + newTab + prefs)
                    Menu(R.string.luna_edit, listOf(edit, reload) + places)
                    Menu(R.string.luna_view, views)
                    Menu(R.string.bookmarks, pinned.ifEmpty { listOf(edit) })
                    Menu(R.string.tabs, newTab + taskTabs)
                  }
                  Box(Modifier.width(43.dp).height(32.dp).background(LunaPaint.paper)
                    .clickable(role = Role.Button, onClick = settings)
                    .semantics { contentDescription = prefs.label }, contentAlignment = Alignment.Center) {
                    LunaIcon("settings", 22.dp)
                  }
                }
                Navigation(title, current == 0, home.action, if (current == 0 && forward in groups)
                  ({ section = forward; forward = 0 }) else null, lookup, tree, pane == Pane.Tree, views, paths, compact, refresh)
                Row(Modifier.fillMaxSize().background(LunaPaint.paper)) {
                  if (side > 0.dp) Side(pane, tasks, places, listOf(home) + all.map { it.command() }, stats, access,
                    Modifier.width(side))
                  if (gap > 0.dp) Spacer(Modifier.width(gap))
                  key(current) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                      .padding(bottom = 16.dp)) {
                      if (!access) {
                        LunaLabel(stringResource(R.string.permission_body), Modifier.fillMaxWidth().clickable(onClick = grant)
                          .padding(9.dp), LunaPaint.small, LunaPaint.link, 6)
                      }
                      for ((id, items) in groups) {
                        if (current != 0 && id != current) continue
                        Group(id, items, columns, grid, ::options,
                          if (current == id) home.action else ({ section = id; forward = 0 })) {
                          if (access && id == R.string.glass_device) drives()
                        }
                      }
                    }
                  }
                }
              }
            }
          }
          Notice(snackbar, Modifier.align(Alignment.BottomCenter))
          if (start) Box(Modifier.matchParentSize().clipToBounds(), contentAlignment = Alignment.BottomStart) {
            StartMenu(stringResource(R.string.app_name), listOf(home) + all.map { it.command() },
              listOf(lookup, edit) + newTab + taskTabs + pinned, { start = false }, settings, refresh)
          }
        }
        Taskbar(start, { start = !start }, visible, window != Window.Closed, title, {
          start = false
          window = if (visible) Window.Minimized else Window.Full
        }, if (landscape) taskTabs.take(3) else emptyList(), compact)
      }
    })
  }
}
