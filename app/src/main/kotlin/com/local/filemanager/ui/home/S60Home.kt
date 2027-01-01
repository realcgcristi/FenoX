package com.local.filemanager.ui.home

import android.view.KeyEvent
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.icons.S60Icon
import com.local.filemanager.ui.theme.*

private val ice = Brush.verticalGradient(0f to Color(0x706ed9ff), .52f to Color(0x604eaff7),
  .53f to Color(0x40328fee), 1f to Color(0x8048d0ff))

private fun Modifier.scrollbar(grid: LazyGridState, count: Int) = drawWithContent {
  drawContent()
  val layout = grid.layoutInfo
  val cells = layout.visibleItemsInfo
  if (cells.isEmpty() || !(grid.canScrollForward || grid.canScrollBackward)) return@drawWithContent
  val rows = (layout.totalItemsCount + count - 1) / count
  val first = cells.first()
  val step = first.size.height.coerceAtLeast(1)
  val height = (size.height * size.height / step / rows).coerceIn(size.height * .06f, size.height)
  val start = if (!grid.canScrollForward) size.height - height else
    ((first.index / count - first.offset.y / step.toFloat()) * size.height / rows).coerceIn(0f, size.height - height)
  val width = 3.dp.toPx()
  val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - width
  drawRect(Color(0x49001249), Offset(x, 0f), Size(width, size.height))
  drawRect(Color(0xffabe3ff), Offset(x, start), Size(width, height))
}

@Composable
private fun Shortcut(
  item: DeskItem, list: Boolean, focus: Boolean, height: Dp, icon: Dp,
  select: () -> Unit, options: () -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val active = focus || down || hover
  val zoom by animateFloatAsState(if (down) .94f else if (active) 1.07f else 1f,
    if (LocalMotion.current) tween(135) else snap(), label = "icon")
  val target = Modifier.onFocusChanged { if (it.isFocused) select() }
    .combinedClickable(source, null, role = Role.Button, onLongClickLabel = stringResource(R.string.s60_options),
      onLongClick = { select(); options() }) { select(); item.run() }
    .then(if (active) Modifier.background(ice).border(1.dp, Color(0xffa4edff)) else Modifier)
    .heightIn(min = height)
  val image = @Composable {
    S60Icon(item.picture, Modifier.size(icon).graphicsLayer { scaleX = zoom; scaleY = zoom })
  }
  val caption = MaterialTheme.typography.titleMedium.copy(shadow = s60Shadow)
  if (list) {
    Row(target.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      image()
      Column(Modifier.padding(start = 11.dp).weight(1f)) {
        Text(item.label, style = caption)
        if (item.note.isNotBlank()) Text(item.note, style = MaterialTheme.typography.bodyMedium,
          color = Color(0xffe0f6ff), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  } else Column(target.padding(horizontal = 2.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    image()
    Text(item.label, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center, style = caption.copy(fontSize = 16.sp, lineHeight = 19.sp))
  }
}

@Composable
internal fun S60Home(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
  val show = LocalPanel.current
  val commands = LocalPalette.current
  var section by rememberSaveable { mutableIntStateOf(0) }
  var list by rememberSaveable { mutableStateOf(false) }
  var focus by rememberSaveable { mutableIntStateOf(0) }
  var parent by rememberSaveable { mutableIntStateOf(0) }
  val root = rememberLazyGridState()
  val child = rememberLazyGridState()
  fun back() {
    if (section == 0) dispatcher?.onBackPressed() else {
      section = 0
      focus = parent
    }
  }
  BackHandler(section != 0, ::back)
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val recent = space.find(HomeCategory.Opened)
    val groups = space.groups.toMutableMap()
    groups[R.string.home_actions] = groups[R.string.home_actions].orEmpty().filter { it !== recent }
    @Composable
    fun folder(id: Int, picture: String): DeskItem? {
      if (groups[id].isNullOrEmpty()) return null
      return DeskItem(stringResource(id), picture) {
        parent = focus
        focus = 0
        section = id
        child.requestScrollToItem(0)
      }
    }
    val main = space.pins + space.storage + space.quick + listOfNotNull(
      folder(R.string.bookmarks, "bookmark"), folder(R.string.smart_folders, "smart"),
      recent?.takeUnless { it in space.pins }, folder(R.string.cat_network, "network"),
      folder(R.string.home_actions, "tools"), space.search, space.prefs)
    val nested = groups[section].orEmpty()
    val entries = nested.ifEmpty { main }
    val grid = if (nested.isEmpty()) root else child
    val current = focus.coerceIn(entries.indices)
    val title = stringResource(if (nested.isEmpty()) R.string.menu else section)
    val view = DeskItem(stringResource(if (list) R.string.grid_view else R.string.list_view),
      if (list) "grid" else "list") { list = !list }
    val extras = listOf(view, space.search, space.refresh,
      DeskItem(stringResource(R.string.home_actions), "tools", run = commands), space.prefs) + space.tabs + space.windows
    fun options(item: DeskItem) {
      val actions = (space.commands(item) + extras).distinctBy { it.label }
      show { close -> S60Options(actions, close, item.label, item.note) }
    }
    Box(modifier.fillMaxSize().s60Sky(MaterialTheme.colorScheme.background == Color.Black).safeDrawingPadding()
      .onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.action != KeyEvent.ACTION_DOWN || key.repeatCount != 0 || !key.hasNoModifiers()) false else when (key.keyCode) {
          KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SOFT_LEFT -> { options(entries[current]); true }
          KeyEvent.KEYCODE_SOFT_RIGHT -> { back(); true }
          in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
            val index = key.keyCode - KeyEvent.KEYCODE_1
            if (index !in entries.indices) false else {
              focus = index
              entries[index].run()
              true
            }
          }
          else -> false
        }
      }) {
      Column(Modifier.fillMaxSize()) {
        S60Banner(title, leading = if (nested.isEmpty()) null else {
          { S60Icon(main.getOrNull(parent)?.picture ?: "folder", Modifier.size(39.dp)) }
        })
        if (refreshing) Meter(Modifier.height(3.dp))
        if (!access) Text(stringResource(R.string.permission_body),
          Modifier.fillMaxWidth().clickable(onClick = grant).padding(10.dp), style = MaterialTheme.typography.bodyMedium,
          color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
          val scale = LocalDensity.current.fontScale
          val wide = maxWidth > maxHeight
          val columns = if (list) 1 else (maxWidth / (98.dp * scale)).toInt().coerceIn(1, if (wide) 4 else 3)
          val rows = if (wide) 3 else 4
          val height = if (list) 64.dp else maxOf(75.dp, (maxHeight - 8.dp) / rows)
          val icon = if (list) 48.dp else minOf(88.dp, maxWidth / columns * .71f,
            (height - 16.dp - 38.dp * scale).coerceAtLeast(42.dp))
          LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize().scrollbar(grid, columns), state = grid,
            contentPadding = PaddingValues(4.dp)) {
            itemsIndexed(entries) { index, item ->
              CompositionLocalProvider(LocalContentColor provides Color.White) {
                Shortcut(item, list, index == current, height, icon, { focus = index }) { options(item) }
              }
            }
            if (access && nested.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
              Column(Modifier.background(MaterialTheme.colorScheme.surface)) { drives() }
            }
          }
        }
        S60Softkeys(R.string.s60_options, { options(entries[current]) }, R.string.player_back, ::back) {
          Text(stringResource(R.string.quick_open), Modifier.widthIn(max = 108.dp)
            .clickable(role = Role.Button, onClick = entries[current].run)
            .heightIn(min = 50.dp).wrapContentHeight().padding(horizontal = 9.dp, vertical = 4.dp),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium.copy(shadow = s60Shadow))
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
