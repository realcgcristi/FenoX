package com.local.filemanager.ui.home

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

internal class Deck31(
  val desk: Desk, val items: List<DeskItem>, val library: DeskItem, val options: (DeskItem) -> Unit,
  val strip: LazyListState, val move: (Int) -> Unit,
) {
  val index get() = strip.firstVisibleItemIndex.coerceIn(items.indices)
  val active get() = items[index]
}

@Composable
internal fun ConsoleHome31(
  sony: Boolean, stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?, modifier: Modifier,
) {
  val motion = LocalMotion.current
  val strip = rememberLazyListState()
  val scope = rememberCoroutineScope()
  var library by rememberSaveable { mutableStateOf(false) }
  var options by remember { mutableStateOf<DeskItem?>(null) }
  ticks { strip.firstVisibleItemIndex }
  gate(when {
    options != null -> "options"
    library -> "library"
    else -> null
  })
  BackHandler(library) { library = false }
  Customize(links, trigger = { customize ->
    val desk = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val drawer = DeskItem(stringResource(R.string.categories), "library") { library = true }
    val media = listOf(Downloads, Images, Video, Audio).mapNotNull(desk::find)
    val places = (listOf(desk.storage) + desk.pins + media + desk.places)
      .distinctBy { it.shortcut?.key ?: it.picture }
    val tiles = places.take(12) + drawer
    fun move(index: Int) {
      val target = index.coerceIn(tiles.indices)
      if (motion) scope.launch { strip.animateScrollToItem(target) }
      else strip.requestScrollToItem(target)
    }
    val deck = Deck31(desk, tiles, drawer, { options = it }, strip, ::move)
    val fill = if (sony) orbitBlue else MaterialTheme.colorScheme.surface
    Box(modifier.fillMaxSize().background(fill).onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown || options != null) return@onPreviewKeyEvent false
      when (it.nativeKeyEvent.keyCode) {
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START -> if (!library) options = deck.active else return@onPreviewKeyEvent false
        KeyEvent.KEYCODE_BUTTON_Y -> desk.search.run()
        KeyEvent.KEYCODE_BUTTON_SELECT -> library = !library
        KeyEvent.KEYCODE_BUTTON_L1 -> if (!library) move(deck.index - 1) else return@onPreviewKeyEvent false
        KeyEvent.KEYCODE_BUTTON_R1 -> if (!library) move(deck.index + 1) else return@onPreviewKeyEvent false
        else -> return@onPreviewKeyEvent false
      }
      true
    }) {
      if (sony) Ps4Backdrop(Modifier.matchParentSize())
      Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val duration = if (motion) 200 else 0
        AnimatedContent(library, transitionSpec = {
          (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { if (targetState) it / 7 else -it / 10 })
            .togetherWith(fadeOut(tween(duration * 2 / 3)))
        }, label = "library") { all ->
          when {
            all -> Collection31(sony, deck, places, drives) { library = false }
            sony -> Ps4Menu(deck, stats, drives)
            else -> SwitchMenu(deck, stats, drives)
          }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp))
      }
    }
    options?.let { item ->
      val commands = if (item.picture == "library") listOf(drawer, desk.customize) else desk.commands(item)
      Options31(sony, item, commands + desk.refresh + desk.prefs) { options = null }
    }
  })
}

@Composable
internal fun Modifier.pad31(
  sony: Boolean, item: DeskItem, active: Boolean = false, focus: (() -> Unit)? = null,
  hold: ((DeskItem) -> Unit)? = null, round: Boolean = false, describe: Boolean = true,
): Modifier {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val focused by source.collectIsFocusedAsState()
  val selected = active || focused || hover
  val speed = if (LocalMotion.current) 100 else 0
  val zoom by animateFloatAsState(if (down) .95f else 1f, tween(speed), label = "press")
  val frame = when {
    !sony -> Modifier.horizonFrame(selected, round)
    selected -> Modifier.border(2.dp, Color.White).background(Color.White.copy(.065f))
    else -> Modifier
  }
  val options = stringResource(R.string.more_options)
  return graphicsLayer { scaleX = zoom; scaleY = zoom }.then(frame)
    .onFocusChanged { if (it.isFocused) focus?.invoke() }
    .hoverable(source)
    .combinedClickable(source, null, role = Role.Button, onClick = item.run, onLongClickLabel = options.takeIf { hold != null },
      onLongClick = if (hold == null) null else ({ hold(item) }))
    .semantics {
      if (describe) {
        contentDescription = item.label
        if (item.note.isNotBlank()) stateDescription = item.note
      }
      if (active) this.selected = true
    }
}

@Composable
internal fun Strip31(
  sony: Boolean, deck: Deck31, span: Dp, large: Dp, small: Dp, start: Dp, gap: Dp,
  modifier: Modifier = Modifier,
) {
  val motion = LocalMotion.current
  val launch = stringResource(R.string.batch_start)
  val caption = (large * .176f).coerceIn(24.dp, 40.dp)
  val padding = PaddingValues(start = start, end = (span - start - large).coerceAtLeast(5.dp), top = 5.dp, bottom = 5.dp)
  val selected = deck.index
  LazyRow(modifier.fillMaxWidth().height(large + 10.dp + if (sony) caption else 0.dp), state = deck.strip,
    horizontalArrangement = Arrangement.spacedBy(gap),
    flingBehavior = rememberSnapFlingBehavior(deck.strip, SnapPosition.Start), contentPadding = padding) {
    itemsIndexed(deck.items, key = { _, item -> item.shortcut?.key ?: item.picture }) { index, item ->
      val active = selected == index
      val width by animateDpAsState(if (active) large else small, tween(if (motion) 145 else 0), label = "tile")
      Column(Modifier.width(width).pad31(sony, item, active, focus = {
        if (deck.index != index) deck.strip.requestScrollToItem(index)
      }, hold = deck.options).padding(if (sony) 2.dp else 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val square = Modifier.fillMaxWidth().aspectRatio(1f)
        if (sony) OrbitTile(item, square) else HorizonTile(item, square)
        if (sony && active) {
          Box(Modifier.fillMaxWidth().height(caption).background(Color(0xff174eaa)), contentAlignment = Alignment.Center) {
            Text(launch, color = Color.White, style = orbitType, fontSize = (caption.value * .62f).sp, maxLines = 1,
              overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
internal fun ConsoleLine31(sony: Boolean, item: DeskItem, hold: ((DeskItem) -> Unit)? = null, active: Boolean = false) {
  val ink = if (sony) Color.White else MaterialTheme.colorScheme.onSurface
  val text = if (sony) orbitType else horizonType
  Row(Modifier.fillMaxWidth().pad31(sony, item, active, hold = hold, describe = false)
    .background(if (sony) Color(0x1600114a) else Color.Transparent)
    .heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val icon = Modifier.size(36.dp)
    when {
      item.file != null && !item.file.isDirectory -> Thumbnail(item.file, icon)
      sony -> Ps4Icon(item.picture, icon)
      else -> SwitchIcon(item.picture, icon)
    }
    Column(Modifier.weight(1f)) {
      Text(item.label, style = text, color = ink, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      if (item.note.isNotBlank()) Text(item.note, style = text, color = ink.copy(.79f), fontSize = 13.sp,
        lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
  }
  Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.17f)))
}

@Composable
private fun Options31(sony: Boolean, item: DeskItem, actions: List<DeskItem>, dismiss: () -> Unit) {
  val ink = if (sony) Color.White else MaterialTheme.colorScheme.onSurface
  val fill = if (sony) Color(0xf2093b91) else MaterialTheme.colorScheme.surface
  val motion = LocalMotion.current
  Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    var visible by remember { mutableStateOf(false) }
    val offset by animateFloatAsState(if (visible) 0f else 1f, tween(if (motion) 166 else 0), label = "options")
    LaunchedEffect(Unit) { visible = true }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
      Spacer(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null, onClick = dismiss)
        .clearAndSetSemantics {})
      val menu = if (sony) Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 372.dp).fillMaxWidth(.83f)
        else Modifier.align(Alignment.BottomCenter).fillMaxWidth()
      Column(menu.graphicsLayer {
        if (sony) translationX = size.width * offset else translationY = size.height * offset
      }.background(fill).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 17.dp)) {
        Text(item.label, Modifier.padding(vertical = 8.dp).semantics { heading() }, color = ink,
          style = if (sony) orbitType else horizonType, fontSize = 21.sp, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        if (item.note.isNotBlank()) Text(item.note, color = ink.copy(.74f), fontSize = 15.sp,
          maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        Spacer(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(ink.copy(.5f)))
        val close = DeskItem(stringResource(R.string.properties_close), "back", run = dismiss)
        for (command in actions + close) {
          ConsoleLine31(sony, DeskItem(command.label, command.picture) { dismiss(); command.run() })
        }
      }
    }
  }
}

@Composable
private fun Collection31(
  sony: Boolean, deck: Deck31, places: List<DeskItem>, drives: @Composable () -> Unit, back: () -> Unit,
) {
  val ink = if (sony) Color.White else MaterialTheme.colorScheme.onSurface
  val face = if (sony) orbitType else horizonType
  val desk = deck.desk
  Column(Modifier.fillMaxSize().padding(horizontal = 15.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
      val close = DeskItem(stringResource(R.string.player_back), "back", run = back)
      Button31(sony, close, if (sony) R.drawable.xmb_glyph_circle else R.drawable.switch31_key_b)
      Text(deck.library.label, Modifier.weight(1f).semantics { heading() }, style = face, color = ink, fontSize = 22.sp)
      Button31(sony, desk.search)
      Button31(sony, desk.prefs)
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.67f)))
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
      item { drives() }
      itemsIndexed(places) { _, item -> ConsoleLine31(sony, item, hold = deck.options) }
      for ((group, items) in listOf(R.string.tabs to (desk.tabs + desk.windows), R.string.recent_opened to desk.recent,
        R.string.home_actions to listOf(desk.customize, desk.refresh, desk.prefs))) {
        if (items.isEmpty()) continue
        item {
          Text(stringResource(group), Modifier.padding(vertical = 12.dp).semantics { heading() },
            style = face, fontSize = 18.sp, color = ink)
        }
        itemsIndexed(items) { _, item -> ConsoleLine31(sony, item) }
      }
    }
  }
}

@Composable
internal fun Button31(sony: Boolean, item: DeskItem, glyph: Int? = null, modifier: Modifier = Modifier) {
  Box(modifier.size(48.dp).pad31(sony, item), contentAlignment = Alignment.Center) {
    if (glyph != null) Image(painterResource(glyph), null, Modifier.size(if (sony) 27.dp else 36.dp),
      colorFilter = if (sony) null else ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
    else if (sony) Ps4Icon(item.picture, Modifier.size(26.dp))
    else SwitchIcon(item.picture, Modifier.size(33.dp))
  }
}
