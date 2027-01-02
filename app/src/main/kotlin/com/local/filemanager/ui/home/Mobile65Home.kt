package com.local.filemanager.ui.home

import android.view.KeyEvent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.icons.Mobile65Icon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

private val band = Brush.verticalGradient(
  0f to Color(0x986d778c), .21f to Color(0x9a3e4758), .24f to Color(0x9d080e18),
  .86f to Color(0x86040810), 1f to Color(0x78222837),
)

@Composable
private fun Commands65(items: List<DeskItem>, close: () -> Unit) {
  Mobile65Menu(true, close) {
    for (item in items) {
      val source = remember { MutableInteractionSource() }
      val pressed by source.collectIsPressedAsState()
      val hover by source.collectIsHoveredAsState()
      val focus by source.collectIsFocusedAsState()
      val hot = pressed || hover || focus
      Row(Modifier.fillMaxWidth().then(if (hot) Modifier.background(mobile65Selection()) else Modifier)
        .clickable(source, null, role = Role.Button) { close(); item.run() }
        .heightIn(min = 45.dp).padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Mobile65Icon(item.picture, Modifier.size(27.dp))
        Text(item.label, Modifier.weight(1f), color = if (hot) Color.White else MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  }
}

@Composable
private fun Cell65(
  item: DeskItem, index: Int, active: Boolean, edge: Dp, height: Dp,
  select: () -> Unit, options: ((DeskItem) -> List<DeskItem>)?,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val focused by source.collectIsFocusedAsState()
  var menu by remember(item.label) { mutableStateOf(false) }
  val lit = active || down || hover || focused || menu
  val glow by animateFloatAsState(if (lit) 1f else 0f,
    if (LocalMotion.current) tween(110) else snap(), label = "focus")
  val hold: (() -> Unit)? = if (options == null) null else ({ select(); menu = true })
  val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 16.sp,
    shadow = Shadow(Color.Black, Offset(1f, 2f), 3f))
  Box(Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().heightIn(min = height)
      .semantics { traversalIndex = index.toFloat() }
      .onFocusChanged { if (it.isFocused) select() }
      .combinedClickable(source, null, role = Role.Button, onLongClick = hold,
        onLongClickLabel = if (hold == null) null else stringResource(R.string.menu)) {
        select()
        item.run()
      }.padding(top = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.size(edge).drawBehind {
        if (glow > 0) {
          val radius = size.width * .79f
          val center = Offset(size.width / 2f, size.height * .51f)
          val halo = Brush.radialGradient(0f to Color.White, .38f to Color(0xefffffff),
            .71f to Color(0x75fffef2), 1f to Color.Transparent, center = center, radius = radius)
          drawContext.canvas.save()
          drawContext.canvas.translate(0f, center.y * .24f)
          drawContext.canvas.scale(1f, .76f)
          drawCircle(halo, radius, center, alpha = glow * .95f)
          drawContext.canvas.restore()
        }
      }) {
        Mobile65Icon(item.picture, Modifier.fillMaxSize().graphicsLayer {
          if (down) { scaleX = .91f; scaleY = .91f }
        })
      }
      Text(item.label, Modifier.fillMaxWidth().padding(horizontal = 1.dp),
        style = style, color = Color.White, textAlign = TextAlign.Center,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (menu && options != null) Commands65(options(item)) { menu = false }
  }
}

@Composable
internal fun Mobile65Grid(
  items: List<DeskItem>, modifier: Modifier = Modifier,
  options: ((DeskItem) -> List<DeskItem>)? = null, footer: @Composable () -> Unit = {},
) {
  val scroll = rememberScrollState()
  var selected by rememberSaveable { mutableIntStateOf(0) }
  BoxWithConstraints(modifier.fillMaxSize()) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val wide = maxWidth > maxHeight * 1.15f
    val available = (maxWidth / (93.dp * scale)).toInt()
    val columns = when {
      available <= 2 -> available.coerceAtLeast(1)
      wide && available >= 5 -> if (available >= 7) 7 else 5
      available >= 6 -> 5
      else -> 3
    }
    val width = minOf(maxWidth * (if (columns == 3) .88f else .96f), 153.dp * columns * scale)
    val pitch = width / columns
    val edge = (pitch * .63f).coerceIn(42.dp, 86.dp)
    val height = maxOf(pitch * 1.14f, edge + 6.dp + 33.dp * scale)
    val odds = (columns + 1) / 2
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).semantics { isTraversalGroup = true },
      horizontalAlignment = Alignment.CenterHorizontally) {
      Row(Modifier.width(width).padding(top = 3.dp, bottom = 8.dp)) {
        repeat(columns) { col ->
          val first = if (col % 2 == 0) col / 2 else odds + col / 2
          Column(Modifier.weight(1f).padding(top = if (col % 2 == 0) 0.dp else height / 2)) {
            for (index in first until items.size step columns) {
              val item = items[index]
              key(index, item.label) {
                Cell65(item, index, selected == index, edge, height, { selected = index }, options)
              }
            }
          }
        }
      }
      footer()
    }
  }
}

private class Strip65(val label: String, val items: List<DeskItem>, val time: Boolean = false)

@Composable
private fun Time65(item: DeskItem, inset: Dp, edge: Dp, font: Float) {
  val stamp = clock(date = true)
  val time = stamp.substringBefore('\n').trim().split(Regex("[\\s\\u00a0\\u202f]+"))
  val large = time.firstOrNull { part -> part.any(Char::isDigit) } ?: time.first()
  val rest = time.filterNot { it == large }.joinToString(" ")
  val text = MaterialTheme.typography.bodyMedium.copy(shadow = mobile65Shadow, color = Color.White)
  Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().fillMaxHeight(.77f).padding(start = inset * 2.45f, end = edge * .92f),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      Text(large, Modifier.weight(1f, fill = false), style = text.copy(fontSize = font.sp, lineHeight = font.sp,
        fontWeight = FontWeight.Normal), maxLines = 1)
      Column {
        if (rest.isNotBlank()) Text(rest, style = text.copy(fontSize = 15.sp, lineHeight = 17.sp), maxLines = 1)
        Text(stamp.substringAfter('\n'), style = text.copy(fontSize = 13.sp, lineHeight = 16.sp), maxLines = 1)
      }
    }
    Text(listOf(item.label, item.note).filter(String::isNotBlank).joinToString(" · "),
      Modifier.align(Alignment.BottomStart).padding(start = inset, end = inset, bottom = 6.dp),
      style = text.copy(fontSize = 15.sp, lineHeight = 18.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Mobile65Icon("clock", Modifier.align(Alignment.TopEnd).offset(y = -edge * .36f)
      .padding(end = inset * .7f).size(edge))
  }
}

@Composable
private fun Expanded65(
  pane: Strip65, stats: HomeStats, inset: Dp, edge: Dp, font: Float, options: (DeskItem) -> List<DeskItem>,
) {
  val state = rememberPagerState { pane.items.size }
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  var menu by remember { mutableStateOf(false) }
  val active = pane.items.getOrElse(state.currentPage) { pane.items.first() }
  val focus = remember { FocusRequester() }
  LaunchedEffect(pane.label) { focus.requestFocus() }
  val touch = Modifier.focusRequester(focus).combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.menu),
    onLongClick = { menu = true }, onClick = active.run)
  val white = MaterialTheme.typography.bodyLarge.copy(color = Color.White, shadow = mobile65Shadow)
  Box(Modifier.fillMaxSize().background(band).drawBehind {
    val unit = 1.dp.toPx()
    drawLine(Color(0xafffffff), Offset.Zero, Offset(size.width, 0f), unit)
    drawLine(Color(0xa5070f29), Offset(0f, size.height), Offset(size.width, size.height), unit * 2f)
    drawLine(Color(0x92c0c1d5), Offset(0f, size.height - unit), Offset(size.width, size.height - unit), unit)
  }) {
    if (pane.time) Box(touch) { Time65(active, inset, edge, font) }
    else {
      HorizontalPager(state, Modifier.fillMaxSize().then(touch)) { page ->
        val item = pane.items[page]
        val part = when (item.shortcut?.category) {
          HomeCategory.Audio -> stats.audio
          HomeCategory.Video -> stats.video
          HomeCategory.Images -> stats.images
          HomeCategory.Downloads -> stats.downloads
          HomeCategory.Documents -> stats.documents
          HomeCategory.Apps -> stats.apps
          else -> null
        }
        val note = if (part != null) stringResource(R.string.size_with_count, formatSize(part.sizeBytes), part.count)
          else item.note
        Row(Modifier.fillMaxSize().padding(start = inset, end = if (pane.items.size > 1) 54.dp else inset),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Mobile65Icon(item.picture, Modifier.size(edge * .89f))
          Column(Modifier.weight(1f)) {
            Text(item.label, style = white.copy(fontSize = 24.sp, lineHeight = 27.sp),
              maxLines = if (note.isEmpty()) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (note.isNotEmpty()) Text(note, style = white.copy(fontSize = 15.sp, lineHeight = 18.sp),
              maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          }
        }
      }
      if (pane.items.size > 1) Column(Modifier.align(Alignment.CenterEnd).width(52.dp).fillMaxHeight()
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.player_next)) {
          scope.launch {
            val next = (state.currentPage + 1) % pane.items.size
            if (motion) state.animateScrollToPage(next) else state.scrollToPage(next)
          }
        }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("›", style = white.copy(fontSize = 35.sp, lineHeight = 34.sp))
        Text("${state.currentPage + 1}/${pane.items.size}", style = white.copy(fontSize = 12.sp), maxLines = 1)
      }
    }
    if (menu) Commands65(options(active)) { menu = false }
  }
}

@Composable
private fun Today65(
  panels: List<Strip65>, stats: HomeStats, options: (DeskItem) -> List<DeskItem>,
  drives: @Composable () -> Unit, modifier: Modifier,
) {
  val locale = LocalResources.current.configuration.locales[0]
  val scroll = rememberScrollState()
  val density = LocalDensity.current
  val scale = density.fontScale.coerceAtLeast(1f)
  val motion = LocalMotion.current
  var selection by rememberSaveable { mutableStateOf<String?>(null) }
  val selected = panels.indexOfFirst { it.label == selection }.takeIf { it >= 0 } ?: panels.indexOfFirst { it.time }
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val wide = maxWidth > maxHeight
    val slots = if (wide) 4 else 8
    val inset = (maxWidth * .049f).coerceIn(12.dp, 38.dp)
    val open = maxOf(98.dp * scale, (maxHeight * .184f).coerceAtMost(150.dp))
    val height = maxOf(46.dp * scale, (maxHeight - open) / slots)
    val edge = minOf(open * .7f, maxWidth * .195f, 94.dp)
    val clockSize = minOf((open * .6f).value, maxWidth.value * (.162f - .05f * (scale - 1f).coerceAtMost(1f)), 83f) / scale
    val size = (height.value * .68f / scale).coerceIn(24f, if (wide) 33f else 41f)
    val caption = MaterialTheme.typography.headlineMedium.copy(fontSize = size.sp,
      lineHeight = (size * 1.06f).sp, fontWeight = FontWeight.Normal, shadow = mobile65Shadow)
    LaunchedEffect(selected, height, open) {
      val target = with(density) { (height * (selected - slots / 2).coerceAtLeast(0)).roundToPx() }
      if (motion && selection != null) scroll.animateScrollTo(target, tween(180)) else scroll.scrollTo(target)
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).onPreviewKeyEvent {
      val key = it.nativeKeyEvent
      if (key.action != KeyEvent.ACTION_DOWN || !key.hasNoModifiers()) false else when (key.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
          val next = selected + if (key.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
          if (next !in panels.indices) false else {
            selection = panels[next].label
            true
          }
        }
        else -> false
      }
    }) {
      panels.forEachIndexed { index, pane ->
        key(pane.label) {
          val active = selected == index
          val extent by animateDpAsState(if (active) open else height,
            if (motion) tween(150) else snap(), label = "panel")
          Box(Modifier.fillMaxWidth().height(extent).semantics { this.selected = active }) {
            if (active) Expanded65(pane, stats, inset, edge, clockSize, options)
            else {
              val item = pane.items.first()
              var menu by remember { mutableStateOf(false) }
              val opacity = when (kotlin.math.abs(selected - index)) {
                1 -> .99f
                2 -> .96f
                3 -> .87f
                else -> .76f
              }
              Row(Modifier.fillMaxSize().combinedClickable(role = Role.Button,
                onLongClickLabel = stringResource(R.string.menu), onLongClick = { menu = true }) {
                selection = pane.label
              }.padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically) {
                val label = if (pane.time) clock() else pane.label.lowercase(locale)
                Text(label, style = caption, color = Color.White.copy(opacity), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (menu) Commands65(options(item)) { menu = false }
            }
          }
        }
      }
      drives()
    }
  }
}

@Composable
internal fun Mobile65Home(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val commands = LocalPalette.current
  val layers = rememberSaveableStateHolder()
  var section by rememberSaveable { mutableIntStateOf(0) }
  var menu by remember { mutableStateOf(false) }
  fun today() { section = 0 }
  fun start() { section = -1 }
  fun back() {
    if (section > 0) start() else today()
  }
  BackHandler(section != 0, ::back)
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val home = DeskItem(stringResource(R.string.home), "home", run = ::today)
    val launcher = DeskItem(stringResource(R.string.batch_start), "flag", run = ::start)
    val actions = DeskItem(stringResource(R.string.home_actions), "tools", run = commands)
    val groups = space.groups.toMutableMap()
    if (space.windows.isNotEmpty()) groups[R.string.tabs] = space.windows
    @Composable fun folder(id: Int, picture: String): DeskItem? {
      if (groups[id].isNullOrEmpty()) return null
      return DeskItem(stringResource(id), picture) { section = id }
    }
    val books = folder(R.string.bookmarks, "bookmark")
    val smart = folder(R.string.smart_folders, "smart")
    val network = folder(R.string.cat_network, "network")
    val windows = folder(R.string.tabs, "tabs")
    val entries = listOf(home) + space.pins + space.storage + space.search + space.quick +
      listOfNotNull(space.prefs, books, smart, network, actions, windows) +
      groups[R.string.home_actions].orEmpty() + space.customize
    val child = groups[section].orEmpty()
    val shown = section != 0
    val title = stringResource(if (child.isEmpty()) R.string.batch_start else section)
    val menuItems = listOfNotNull(if (shown) home else launcher, space.storage, space.search,
      if (refreshing) null else space.refresh, actions, space.prefs, space.customize) + space.tabs
    fun options(item: DeskItem) = (space.commands(item) + listOf(space.search, actions, space.prefs)).distinctBy { it.label }
    val panels = mutableListOf<Strip65>()
    fun single(item: DeskItem?) {
      if (item != null) panels += Strip65(item.label, listOf(item))
    }
    @Composable fun group(id: Int) {
      val pages = groups[id].orEmpty()
      if (pages.isNotEmpty()) panels += Strip65(stringResource(id), pages)
    }
    val shortcuts = space.quick
    val before = minOf(3, shortcuts.size)
    shortcuts.take(before).forEach(::single)
    group(R.string.home_pinned)
    panels += Strip65(space.storage.label, listOf(space.storage), time = true)
    shortcuts.drop(before).forEach(::single)
    if (space.recent.isNotEmpty()) group(R.string.recent_opened)
    group(R.string.bookmarks)
    group(R.string.smart_folders)
    group(R.string.cat_network)
    groups[R.string.home_actions].orEmpty().filterNot {
      it.shortcut?.category == HomeCategory.Opened && space.recent.isNotEmpty()
    }.forEach(::single)
    single(space.prefs)
    val softkey: () -> Unit = if (shown) ::back else space.search.run
    val left = when {
      !shown -> R.string.search
      child.isNotEmpty() -> R.string.player_back
      else -> R.string.home
    }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
      Box(modifier.fillMaxSize().mobile65Sky(MaterialTheme.colorScheme.background == Color.Black)
        .then(if (shown) Modifier.background(Color.Black.copy(.45f)) else Modifier)
        .safeDrawingPadding().onPreviewKeyEvent {
          val key = it.nativeKeyEvent
          if (key.action != KeyEvent.ACTION_DOWN || key.repeatCount != 0 || !key.hasNoModifiers()) false
          else when (key.keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SOFT_RIGHT -> { menu = !menu; true }
            KeyEvent.KEYCODE_SOFT_LEFT -> { softkey(); true }
            KeyEvent.KEYCODE_ESCAPE -> if (shown) { back(); true } else false
            else -> false
          }
        }) {
        Column(Modifier.fillMaxSize()) {
          Mobile65Banner(title, start = if (shown && child.isEmpty()) ::today else ::start,
            close = if (shown) ::today else null)
          if (refreshing) Meter(Modifier.fillMaxWidth().height(3.dp))
          if (!access) Text(stringResource(R.string.permission_body),
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = grant)
              .background(Color.Black.copy(.38f)).padding(10.dp), style = MaterialTheme.typography.bodyMedium,
            color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
          val devices: @Composable () -> Unit = {
            if (access) Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
              CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { drives() }
            }
          }
          val body = Modifier.weight(1f)
          layers.SaveableStateProvider(section) {
            if (shown) Mobile65Grid(child.ifEmpty { entries }, body, ::options) {
              if (child.isEmpty()) devices()
            } else Today65(panels, stats, ::options, devices, body)
          }
          Box(Modifier.fillMaxWidth()) {
            Mobile65Softkeys(left, softkey, R.string.menu, { menu = true })
            if (menu) Box(Modifier.align(Alignment.TopEnd)) { Commands65(menuItems) { menu = false } }
          }
        }
        Notice(snackbar, Modifier.align(Alignment.BottomCenter))
      }
    }
  })
}
