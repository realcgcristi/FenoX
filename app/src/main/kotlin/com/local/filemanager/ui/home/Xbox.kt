package com.local.filemanager.ui.home

import android.view.KeyEvent as Pad
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks

private val limeText = TextStyle(fontFamily = xboxFont, color = Color(0xffb3e764),
  shadow = Shadow(Color(0xaa74d133), Offset.Zero, 6f), letterSpacing = .25.sp)

private object Cell : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val h = size.height
    val w = size.width
    return Outline.Generic(Path().apply {
      moveTo(0f, .14f * h)
      lineTo(.13f * h, 0f)
      lineTo(h * 2.2f, 0f)
      lineTo(h * 2.32f, h * .12f)
      lineTo(w - .24f * h, h * .12f)
      lineTo(w, .34f * h)
      lineTo(w, .86f * h)
      lineTo(h * .83f, .86f * h)
      lineTo(h * .70f, h)
      lineTo(.13f * h, h)
      lineTo(0f, h * .86f)
      close()
    })
  }
}

@Composable
internal fun Node(
  label: String, active: Boolean, compact: Boolean, modifier: Modifier, focus: () -> Unit,
  click: () -> Unit, hold: (() -> Unit)?,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val motion = LocalMotion.current
  val shift by animateFloatAsState(if (down) .96f else if (active) 1.025f else 1f,
    if (motion) spring(.68f, 360f) else snap(), label = "button")
  Row(modifier.onFocusChanged { if (it.isFocused) focus() }
    .combinedClickable(source, null, role = Role.Button, onLongClick = hold, onClick = click)
    .semantics { selected = active }.graphicsLayer { scaleX = shift; scaleY = shift },
    verticalAlignment = Alignment.CenterVertically) {
    val ball = if (compact) 33.dp else 42.dp
    Box(Modifier.size(ball).xboxBall(active || down))
    Box(Modifier.width(20.dp).fillMaxHeight().drawWithCache {
      val path = Path().apply {
        moveTo(-size.width * .35f, size.height * .18f)
        for (i in 0..7) {
          lineTo(size.width * (i / 7f + if (i % 2 == 0) .14f else -.14f),
            size.height * (.13f + i * .052f))
        }
        lineTo(size.width * 1.28f, size.height * .5f)
      }
      onDrawBehind {
        drawPath(path, Color(0xbb669133), style = Stroke(1.35.dp.toPx()))
      }
    })
    Box(Modifier.weight(1f).fillMaxHeight(.72f).heightIn(max = 53.dp).clip(Cell)
      .background(if (active) Color(0xffb0c40b) else Color(0xff124207))
      .border(1.dp, if (active) Color(0xffcede2c) else Color(0xff45772a), Cell), contentAlignment = Alignment.CenterStart) {
      Image(painterResource(if (active || down) R.drawable.xbox30_gamehilite_01 else R.drawable.xbox30_button),
        null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds, alpha = if (active) .88f else .38f)
      if (!active) Image(painterResource(R.drawable.xbox30_outline), null, Modifier.matchParentSize(),
        contentScale = ContentScale.FillBounds, alpha = .33f)
      BasicText(label, Modifier.padding(horizontal = 10.dp), style = if (active || down)
        limeText.copy(color = Color(0xff172c02), shadow = null) else limeText,
        autoSize = TextAutoSize.StepBased(12.sp, if (compact) 21.sp else 25.sp, 1.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun RowScope.Prompt(key: String, color: Color, label: Int, click: () -> Unit) {
  Row(Modifier.weight(1f).heightIn(min = 49.dp).clickable(role = Role.Button, onClick = click)
    .padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
    Box(Modifier.size(29.dp).xboxBall(false, color), contentAlignment = Alignment.Center) {
      BasicText(key, style = limeText.copy(fontSize = 17.sp, color = color))
    }
    BasicText(stringResource(label), Modifier.weight(1f, fill = false), style = limeText,
      maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(10.sp, 17.sp, 1.sp))
  }
}

@Composable
private fun Dashboard(
  items: List<DeskItem>, selected: Int, wide: Boolean, modifier: Modifier,
  focus: (Int) -> Unit, click: (Int) -> Unit, hold: (Int) -> Unit,
) {
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val compact = maxHeight < 250.dp || maxWidth < 300.dp
    val height = (maxHeight / items.size).coerceIn(46.dp, if (wide) 72.dp else 69.dp)
    val width = maxWidth.coerceAtMost(510.dp)
    Column(Modifier.width(width).verticalScroll(rememberScrollState())) {
      for ((i, item) in items.withIndex()) {
        val fraction = when (i) {
          0 -> 0f
          1 -> .085f
          2 -> .115f
          else -> .077f
        }
        Node(item.label, selected == i, compact, Modifier.fillMaxWidth().height(height)
          .padding(start = width * fraction, end = width * (.128f - fraction)),
          { focus(i) }, { click(i) }, { hold(i) })
      }
    }
  }
}

@Composable
private fun Library(
  title: String, items: List<DeskItem>, selected: Int, options: Boolean, modifier: Modifier,
  focus: (Int) -> Unit, click: (Int) -> Unit, hold: (Int) -> Unit, drives: @Composable () -> Unit,
) {
  val list = rememberLazyListState()
  val motion = LocalMotion.current
  LaunchedEffect(selected, items.size) {
    if (selected !in list.layoutInfo.visibleItemsInfo.map { it.index }) {
      if (motion) list.animateScrollToItem(selected) else list.scrollToItem(selected)
    }
  }
  Column(modifier.padding(horizontal = 7.dp)) {
    BasicText(title, Modifier.padding(vertical = 5.dp).semantics { heading() },
      style = limeText.copy(fontSize = 22.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
      itemsIndexed(items) { index, item ->
        Node(item.label, selected == index, true, Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp),
          { focus(index) }, { click(index) }, if (options) null else ({ hold(index) }))
      }
      if (!options) item { drives() }
    }
  }
}

@Composable
internal fun Xbox(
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
  val fold = LocalFold.current
  val focus = remember { FocusRequester() }
  val paused by SettingsStore.get(LocalContext.current).paused.collectAsStateWithLifecycle()
  var library by rememberSaveable { mutableStateOf(false) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  var row by rememberSaveable { mutableIntStateOf(0) }
  var option by remember { mutableIntStateOf(0) }
  var context by remember { mutableStateOf<DeskItem?>(null) }
  Customize(links, trigger = { customize ->
    val home = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val menu = DeskItem(stringResource(R.string.menu), "folder") { library = true }
    val start = listOfNotNull(home.storage, home.find(HomeCategory.Downloads), home.find(HomeCategory.Audio), home.prefs)
    val places = (home.pins + home.places + home.recent + home.tabs + home.windows +
      listOfNotNull(home.search, home.prefs, home.customize.takeIf { access }, home.refresh.takeIf { access && !refreshing })).distinct()
    val item = context
    val commands = if (item != null) {
      val tracks = if (access && !paused && item.shortcut?.category == HomeCategory.Audio && launch != null)
        recordings() else emptyList()
      home.commands(item) + tracks.map { song -> DeskItem(song.name, "music") { launch?.invoke(song, tracks) } }
    } else emptyList()
    val top = !library && item == null
    val list = if (item != null) commands else if (library) places else start
    val selected = (if (item != null) option else if (library) row else index).coerceIn(list.indices)
    fun select(i: Int) {
      if (item != null) option = i else if (library) row = i else index = i
    }
    fun click(i: Int) {
      select(i)
      context = null
      list[i].run()
    }
    fun hold(i: Int) {
      select(i)
      option = 0
      context = list[i]
    }
    fun back() {
      if (item != null) context = null else library = false
    }
    fun more() {
      when {
        top -> library = true
        item == null -> hold(selected)
        else -> back()
      }
    }
    BackHandler(!top, ::back)
    gate(if (top) null else item?.label ?: "menu")
    ticks { selected }
    LaunchedEffect(library, item) { focus.requestFocus() }
    val input = Modifier.fillMaxSize().onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
      when (it.nativeKeyEvent.keyCode) {
        Pad.KEYCODE_DPAD_UP, Pad.KEYCODE_DPAD_LEFT -> select((selected - 1).mod(list.size))
        Pad.KEYCODE_DPAD_DOWN, Pad.KEYCODE_DPAD_RIGHT -> select((selected + 1).mod(list.size))
        Pad.KEYCODE_DPAD_CENTER, Pad.KEYCODE_ENTER, Pad.KEYCODE_BUTTON_A, Pad.KEYCODE_BUTTON_START -> click(selected)
        Pad.KEYCODE_BUTTON_B, Pad.KEYCODE_ESCAPE -> if (top) return@onPreviewKeyEvent false else back()
        Pad.KEYCODE_BUTTON_X, Pad.KEYCODE_SEARCH -> home.search.run()
        Pad.KEYCODE_BUTTON_Y, Pad.KEYCODE_MENU -> more()
        Pad.KEYCODE_BUTTON_L1 -> home.storage.run()
        Pad.KEYCODE_BUTTON_R1 -> home.find(HomeCategory.Downloads)?.run?.invoke()
        else -> return@onPreviewKeyEvent false
      }
      focus.requestFocus()
      true
    }.focusRequester(focus).focusable()
    Box(modifier.fillMaxSize()) {
      XboxBackdrop(Modifier.matchParentSize())
      BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val wide = fold?.vertical ?: (maxWidth > maxHeight * 1.1f)
        val orb = Modifier.clickable(role = Role.Button, onClickLabel = menu.label) {
          if (top) library = true else back()
        }.semantics { contentDescription = menu.label }
        val panel: @Composable (Modifier) -> Unit = { bounds ->
          if (top) Dashboard(list, selected, wide, bounds, ::select, ::click, ::hold)
          else key(item) {
            Library(item?.label ?: menu.label, list, selected, item != null, bounds, ::select, ::click, ::hold) {
              if (access) drives()
            }
          }
        }
        Column(input.padding(horizontal = 11.dp)) {
          if (wide) Row(Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(fold?.gap ?: 0.dp)) {
            Box(Modifier.weight(if (top) .45f else .38f).fillMaxHeight(), contentAlignment = Alignment.Center) {
              XboxOrb(orb, selected)
            }
            panel(Modifier.weight(if (top) .55f else .62f).fillMaxHeight())
          } else {
            if (top) Box(Modifier.fillMaxWidth().weight(.47f), contentAlignment = Alignment.Center) {
              XboxOrb(orb, selected)
            }
            panel(Modifier.fillMaxWidth().weight(if (top) .53f else 1f))
          }
          val note = list[selected].note
          if (note.isNotBlank()) BasicText(note, Modifier.align(Alignment.CenterHorizontally),
            style = limeText.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
          Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
            Prompt("X", Color(0xff82ddff), R.string.search, home.search.run)
            if (top || item == null) Prompt("Y", Color(0xffffef55), if (top) R.string.menu else R.string.action_more, ::more)
            if (!top) Prompt("B", Color(0xffff7754), R.string.player_back, ::back)
            Prompt("A", Color(0xffc7ff70), R.string.select_item) { click(selected) }
          }
        }
        Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 53.dp))
      }
    }
  })
}
