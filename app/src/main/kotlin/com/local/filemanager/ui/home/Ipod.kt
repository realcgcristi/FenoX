package com.local.filemanager.ui.home

import android.os.BatteryManager
import android.view.HapticFeedbackConstants
import android.view.KeyEvent as AndroidKey
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.util.fastFirstOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.ui.icons.AppleIcon
import com.local.filemanager.ui.player.AudioCoverArt
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.flow.*
import kotlin.math.*

@Composable
internal fun IpodIcon(name: String, modifier: Modifier) = AppleIcon(when (name) {
  "music" -> "audio"
  "photos" -> "image"
  "history" -> "recent"
  "tools" -> "preferences"
  else -> name
}, modifier)

private val titanium = Brush.horizontalGradient(listOf(Color(0xff939599), Color(0xffd2d3d5),
  Color(0xfff0f0ef), Color(0xffc7c9cc), Color(0xff94969a)))
private val graphite = Brush.horizontalGradient(listOf(Color(0xff1a1b1d), Color(0xff353639),
  Color(0xff444448), Color(0xff323337), Color(0xff19191b)))
private val strip = Brush.verticalGradient(listOf(Color.White, Color(0xffe6e9ed), Color(0xffc3c6cb)))

@Composable
internal fun IpodTitle(title: String, back: (() -> Unit)? = null) {
  val context = LocalContext.current
  val battery = remember { context.getSystemService(BatteryManager::class.java) }
  val level by produceState(0, battery) {
    while (true) {
      value = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
      kotlinx.coroutines.delay(60000)
    }
  }
  val playing by remember { AudioPlayback.state.map { it.isPlaying }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
  Row(Modifier.fillMaxWidth().background(strip).heightIn(min = if (back == null) 29.dp else 44.dp)
    .padding(end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) {
      IconButton(onClick = back) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.player_back),
          Modifier.rotate(180f), tint = Color.Black)
      }
    } else Box(Modifier.width(38.dp), contentAlignment = Alignment.Center) {
      if (playing) Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = Color(0xff1a73c8))
    }
    Text(title, Modifier.weight(1f).semantics { heading() }, fontSize = 17.sp, lineHeight = 21.sp,
      fontWeight = FontWeight.Bold, color = Color.Black, textAlign = TextAlign.Center,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(26.dp, 12.dp).border(1.dp, Color(0xff555759), RoundedCornerShape(2.dp))
        .background(Color.White).padding(1.5.dp)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(level / 100f).background(Brush.verticalGradient(
          if (level > 15) listOf(Color(0xffa4ef6a), Color(0xff4cb200), Color(0xff90dd29))
          else listOf(Color(0xfffa976d), Color(0xffd13a1d)))))
      }
      Box(Modifier.size(2.dp, 5.dp).background(Color.DarkGray))
    }
  }
  HorizontalDivider(color = Color(0xff737478))
}

@Composable
private fun Wheel(modifier: Modifier, dark: Boolean, compact: Boolean, click: () -> Unit, back: () -> Unit,
  rotate: (Int) -> Unit, play: () -> Unit, previous: () -> Unit, next: () -> Unit) {
  val view = LocalView.current
  val sounds = LocalSounds.current
  val turn by rememberUpdatedState(rotate)
  val base = if (dark) Color(0xff19191b) else Color(0xfff6f6f6)
  val print = if (dark) Color(0xffedeef0) else Color(0xff65676b)
  val playing by remember { AudioPlayback.state.map { it.isPlaying }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
  Box(modifier.aspectRatio(1f).clip(CircleShape).background(base)
    .border(1.dp, if (dark) Color.Black else Color(0xff929498), CircleShape)
    .pointerInput(Unit) {
      awaitEachGesture {
        val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val middle = Offset(size.width / 2f, size.height / 2f)
        if ((start.position - middle).getDistance() < size.width * .20f) return@awaitEachGesture
        var position = start.position - middle
        var distance = 0f
        var dragged = false
        do {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val finger = event.changes.fastFirstOrNull { it.id == start.id } ?: break
          val point = finger.position - middle
          if (point.getDistance() < size.width * .15f) break
          distance += atan2(position.x * point.y - position.y * point.x,
            point.x * position.x + point.y * position.y)
          position = point
          val steps = (distance / .31f).toInt()
          if (steps != 0) {
            dragged = true
            distance -= .31f * steps
            turn(steps)
            sounds?.scroll()
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
          }
          if (dragged) finger.consume()
        } while (finger.pressed)
      }
    }, contentAlignment = Alignment.Center) {
    val key = Modifier.focusProperties { canFocus = false }
    val hit = key.fillMaxSize(.29f)
    Box(key.fillMaxWidth(.44f).fillMaxHeight(.29f).align(Alignment.TopCenter).clickable(onClick = back, role = Role.Button), contentAlignment = Alignment.Center) {
      Text("MENU", fontSize = if (compact) 12.sp else 16.sp, fontWeight = FontWeight.Bold, color = print, maxLines = 1)
    }
    Box(hit.align(Alignment.CenterStart).clickable(onClick = previous, role = Role.Button), contentAlignment = Alignment.Center) {
      Icon(Icons.Filled.FastRewind, stringResource(R.string.player_previous), Modifier.size(31.dp), print)
    }
    Box(hit.align(Alignment.CenterEnd).clickable(onClick = next, role = Role.Button), contentAlignment = Alignment.Center) {
      Icon(Icons.Filled.FastForward, stringResource(R.string.player_next), Modifier.size(31.dp), print)
    }
    Row(hit.align(Alignment.BottomCenter).clickable(onClick = play, role = Role.Button),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
      Icon(Icons.Filled.PlayArrow, stringResource(if (playing) R.string.player_pause else R.string.player_play),
        Modifier.size(23.dp), print)
      Icon(Icons.Filled.Pause, null, Modifier.offset(x = (-5).dp).size(20.dp), print)
    }
    val confirm = stringResource(R.string.quick_open)
    Box(key.fillMaxSize(.41f).shadow(1.dp, CircleShape).clip(CircleShape)
      .background(if (dark) graphite else titanium).border(1.dp, print.copy(.42f), CircleShape)
      .semantics { contentDescription = confirm }.clickable(role = Role.Button, onClick = click))
  }
}

private class Controls(
  val lifecycle: Lifecycle,
  val turn: (Int) -> Unit, val click: () -> Unit, val menu: (() -> Unit)?,
  val play: (() -> Unit)?, val previous: (() -> Unit)?, val next: (() -> Unit)?,
)

private val LocalWheel = staticCompositionLocalOf<MutableList<State<Controls>>?> { null }

@Composable
internal fun IpodControls(
  turn: (Int) -> Unit, click: () -> Unit, menu: (() -> Unit)? = null,
  play: (() -> Unit)? = null, previous: (() -> Unit)? = null, next: (() -> Unit)? = null,
) {
  val wheel = LocalWheel.current ?: return
  val controls = rememberUpdatedState(Controls(LocalLifecycleOwner.current.lifecycle, turn, click, menu, play, previous, next))
  DisposableEffect(wheel) {
    wheel.add(controls)
    onDispose { wheel.remove(controls) }
  }
}

@Composable
internal fun ipodGrid(
  grid: LazyGridState, count: Int, header: Int = 0, pager: PagerState? = null, open: (Int) -> Unit,
): Int? {
  if (LocalWheel.current == null || count == 0) return null
  var cursor by rememberSaveable(grid) { mutableIntStateOf(grid.firstVisibleItemIndex - header) }
  fun index() = (pager?.currentPage ?: cursor).coerceIn(0, count - 1)
  fun turn(step: Int) {
    cursor = (index() + step).coerceIn(0, count - 1)
    if (pager != null) return pager.requestScrollToPage(cursor)
    val info = grid.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == cursor + header }
    if (row == null || row.offset.y < info.viewportStartOffset || row.offset.y + row.size.height > info.viewportEndOffset) {
      grid.requestScrollToItem(cursor + header, -((info.viewportEndOffset - (row?.size?.height ?: 0)) / 2).coerceAtLeast(0))
    }
  }
  LaunchedEffect(grid, count, header) {
    snapshotFlow { grid.isScrollInProgress }.collect { moving ->
      if (!moving && grid.layoutInfo.visibleItemsInfo.none { it.index == cursor + header }) {
        cursor = (grid.firstVisibleItemIndex - header).coerceIn(0, count - 1)
      }
    }
  }
  IpodControls(::turn, { open(index()) })
  return index()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun IpodFrame(enabled: Boolean, dialog: Boolean = false, content: @Composable () -> Unit) {
  if (!dialog) Immersive(enabled)
  val controls = remember { mutableListOf<State<Controls>>() }
  val dark = AquaNight
  val ime = enabled && WindowInsets.ime.getBottom(LocalDensity.current) > 0
  val overlay = dialog && !ime
  val body = when {
    !enabled -> Modifier
    overlay -> Modifier.safeDrawingPadding()
    else -> Modifier.background(if (dark) graphite else titanium).safeDrawingPadding()
  }
  BoxWithConstraints(Modifier.fillMaxSize().then(body)) {
    val landscape = maxWidth > maxHeight && maxWidth >= 500.dp
    val padding = if (ime) 4.dp else 12.dp
    val space = when {
      !enabled -> 0.dp
      landscape -> minOf(maxWidth * .42f, maxHeight - padding * 2, 400.dp)
      ime && maxHeight >= 390.dp -> minOf(maxWidth - padding * 2, (maxHeight * .36f).coerceIn(168.dp, 182.dp))
      ime -> 0.dp
      else -> minOf(maxWidth - padding * 2, maxHeight * .47f, 400.dp)
    }.coerceAtLeast(0.dp)
    var folded by rememberSaveable { mutableStateOf(false) }
    val wheel = if (folded && space >= 168.dp) 52.dp else if (space >= 168.dp) space else 0.dp
    val end = if (landscape) wheel else 0.dp
    val bottom = if (landscape) 0.dp else wheel
    val target = remember { FocusRequester() }
    var screen by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val mode = LocalInputModeManager.current
    val bezel = when {
      !enabled -> Modifier
      overlay -> Modifier.padding(10.dp)
      else -> Modifier.shadow(2.dp, RoundedCornerShape(12.dp)).background(Color(0xff0a0a0b))
        .padding(if (ime) 4.dp else 9.dp).border(1.dp, Color.DarkGray).padding(1.dp)
        .background(MaterialTheme.colorScheme.surface)
    }
    val frame = if (!enabled) Modifier else Modifier.padding(padding).padding(end = end, bottom = bottom)
      .then(bezel).clipToBounds()
      .onPlaced { screen = it }.focusRequester(target)
      .onFocusedBoundsChanged { child ->
        val display = screen
        bounds = if (child?.isAttached == true && display?.isAttached == true) {
          target.saveFocusedChild()
          display.localBoundingBoxOf(child)
        } else null
      }.focusGroup().drawWithContent {
        drawContent()
        if (mode.inputMode == InputMode.Keyboard && controls.isEmpty()) {
          bounds?.let { drawRect(Color(0xff1477d8), it.topLeft, it.size, style = Stroke(3.dp.toPx())) }
        }
      }
    CompositionLocalProvider(LocalWheel provides if (enabled) controls else null) {
      Box(Modifier.fillMaxSize().then(frame)) { content() }
    }
    if (!enabled || wheel == 0.dp) return@BoxWithConstraints
    val manager = LocalFocusManager.current
    val view = LocalView.current
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    fun current() = controls.lastOrNull { it.value.lifecycle.currentState == Lifecycle.State.RESUMED }?.value
    fun focus() {
      mode.requestInputMode(InputMode.Keyboard)
      if (bounds == null) target.restoreFocusedChild()
    }
    fun turn(steps: Int) {
      current()?.let { return it.turn(steps) }
      focus()
      repeat(abs(steps)) { manager.moveFocus(if (steps > 0) FocusDirection.Next else FocusDirection.Previous) }
    }
    fun select() {
      current()?.let { return it.click() }
      focus()
      if (bounds == null) manager.moveFocus(FocusDirection.Next)
      else {
        view.dispatchKeyEvent(AndroidKey(AndroidKey.ACTION_DOWN, AndroidKey.KEYCODE_DPAD_CENTER))
        view.dispatchKeyEvent(AndroidKey(AndroidKey.ACTION_UP, AndroidKey.KEYCODE_DPAD_CENTER))
      }
    }
    fun skip(forward: Boolean) {
      val action = if (forward) current()?.next else current()?.previous
      if (action != null) action()
      else if (!AudioPlayback.state.value.hasTrack) turn(if (forward) 1 else -1)
      else if (forward) AudioPlayback.skipNext() else AudioPlayback.skipPrevious()
    }
    val size = maxOf(168.dp, wheel * .92f)
    val alignment = if (landscape) Alignment.CenterEnd else Alignment.BottomCenter
    if (folded) {
      val playing by remember { AudioPlayback.state.map { it.isPlaying }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
      val keys: @Composable () -> Unit = {
        val ink = if (dark) Color.White else Color.Black
        IconButton({ skip(false) }) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), tint = ink) }
        IconButton(::select) { Icon(Icons.Filled.CheckCircle, stringResource(R.string.quick_open), tint = ink) }
        IconButton({ current()?.play?.invoke() ?: AudioPlayback.togglePlayPause() }) {
          Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            stringResource(if (playing) R.string.player_pause else R.string.player_play), tint = ink)
        }
        IconButton({ skip(true) }) { Icon(Icons.Filled.SkipNext, stringResource(R.string.player_next), tint = ink) }
        IconButton({ folded = false }) { Icon(Icons.Filled.ExpandLess, stringResource(R.string.preview_expand), tint = ink) }
      }
      if (landscape) Column(Modifier.align(alignment).padding(padding).verticalScroll(rememberScrollState())) { keys() }
      else Row(Modifier.align(alignment).padding(padding).horizontalScroll(rememberScrollState())) { keys() }
      return@BoxWithConstraints
    }
    Box(Modifier.align(alignment).padding(padding).size(wheel), contentAlignment = Alignment.Center) {
      Wheel(Modifier.size(size), dark, size < 220.dp, ::select,
        { current()?.menu?.invoke() ?: back?.onBackPressed() }, ::turn,
        { current()?.play?.invoke() ?: AudioPlayback.togglePlayPause() }, { skip(false) }, { skip(true) })
      IconButton({ folded = true }, Modifier.align(Alignment.BottomEnd)) {
        Icon(Icons.Filled.ExpandMore, stringResource(R.string.preview_collapse), tint = if (dark) Color.White else Color.Black)
      }
    }
  }
}

@Composable
internal fun WindowDialog(
  onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit,
) {
  if (LocalWheel.current == null) return Dialog(onDismissRequest, properties, content)
  val window = DialogProperties(
    dismissOnBackPress = properties.dismissOnBackPress, dismissOnClickOutside = properties.dismissOnClickOutside,
    securePolicy = properties.securePolicy, usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    windowTitle = properties.windowTitle,
  )
  Dialog(onDismissRequest, window) {
    val view = LocalView.current
    LaunchedEffect(view) {
      (view.parent as? DialogWindowProvider)?.window?.let {
        it.setDimAmount(0f)
        WindowCompat.getInsetsController(it, view).apply {
          systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
          hide(WindowInsetsCompat.Type.systemBars())
        }
      }
    }
    IpodFrame(true, dialog = true) {
      Box(Modifier.fillMaxSize().background(Color.Black.copy(.35f)), contentAlignment = Alignment.Center) {
        if (properties.dismissOnClickOutside) Spacer(Modifier.matchParentSize().pointerInput(onDismissRequest) {
          detectTapGestures { onDismissRequest() }
        })
        Box(Modifier.pointerInput(Unit) {}, contentAlignment = Alignment.Center) { content() }
      }
    }
  }
}

private data class Track(val name: String, val artist: String?, val art: String?)

@Composable
private fun Art(item: DeskItem, modifier: Modifier, track: Track? = null) {
  if (track != null) AudioCoverArt(track.art, modifier, 0.dp)
  else IpodIcon(item.picture, modifier)
}

@Composable
private fun Reflection(item: DeskItem, edge: Dp, track: Track?) {
  Box(Modifier.size(edge, edge * 1.26f).clipToBounds()) {
    Art(item, Modifier.size(edge), track)
    Box(Modifier.offset(y = edge).height(edge * .26f).fillMaxWidth()
      .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
      .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(.35f), Color.Transparent)), blendMode = BlendMode.DstIn)
      }) {
      Art(item, Modifier.wrapContentHeight(Alignment.Top, unbounded = true).size(edge).graphicsLayer { scaleY = -1f }, track)
    }
  }
}

@Composable
private fun CoverFlow(items: List<DeskItem>, focus: Int, tracks: List<Track>, turn: (Int) -> Unit) {
  val animated by animateFloatAsState(focus.toFloat(), if (LocalMotion.current) tween(180) else snap(), label = "album")
  val current = items[focus]
  val move by rememberUpdatedState(turn)
  Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
    var offset = 0f
    detectHorizontalDragGestures(onDragStart = { offset = 0f }) { change, delta ->
      offset += delta
      val steps = (offset / 46.dp.toPx()).toInt()
      if (steps != 0) {
        move(-steps)
        offset -= steps * 46.dp.toPx()
      }
      change.consume()
    }
  }, horizontalAlignment = Alignment.CenterHorizontally) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
      val edge = minOf(maxWidth * .45f, maxHeight * .74f)
      for (i in max(0, focus - 4)..min(items.lastIndex, focus + 4)) key(i) {
        val item = items[i]
        Box(Modifier.zIndex(-abs(i - animated)).graphicsLayer {
          val d = i - animated
          val side = d.coerceIn(-1f, 1f)
          translationX = edge.toPx() * (.67f * side + d * .16f)
          rotationY = -58f * side
          cameraDistance = 11 * density
          scaleX = 1f - .22f * abs(side)
          scaleY = scaleX
        }.clickable { if (i == focus) item.run() else turn(i - focus) }) {
          Reflection(item, edge, tracks.getOrNull(i))
        }
      }
    }
    Text(current.label, Modifier.padding(horizontal = 10.dp), color = Color.White, fontWeight = FontWeight.Bold,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(current.note, Modifier.padding(bottom = 9.dp), color = Color.LightGray, fontSize = 13.sp,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun Ipod(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  openDrive: (String) -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  Customize(links, trigger = { customize ->
    val desk = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val resources = LocalResources.current
    val current by remember { AudioPlayback.state.map { it.currentIndex }.distinctUntilChanged() }.collectAsStateWithLifecycle(-1)
    val playback by remember {
      AudioPlayback.state.map { it.queue }.distinctUntilChanged().map { queue ->
        queue.map { item -> with(item.mediaMetadata) {
          Track(title?.toString() ?: item.mediaId.substringAfterLast('/'), artist?.toString(), artworkUri?.toString())
        } }
      }
    }.collectAsStateWithLifecycle(emptyList())
    var page by rememberSaveable { mutableIntStateOf(0) }
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    var origin by rememberSaveable { mutableIntStateOf(0) }
    val motion = LocalMotion.current
    val list = rememberLazyListState()
    fun enter(id: Int) {
      origin = cursor
      page = id
      cursor = if (id == -1) current.coerceAtLeast(0) else 0
    }
    fun home() {
      if (page == 0) cursor = 0 else { page = 0; cursor = origin }
    }
    gate(if (page == 0) null else "ipod/$page")
    BackHandler(page != 0, ::home)
    val flow = DeskItem("Cover Flow", "disc") { enter(-1) }
    val drives = if (access) volumes(openDrive) else emptyList()
    val main = buildList {
      add(desk.storage)
      desk.find(HomeCategory.Downloads)?.let(::add)
      addAll(desk.pins)
      addAll(desk.quick)
      add(flow)
      add(desk.search)
      add(desk.prefs)
      for ((key, items) in desk.groups) if (key !in listOf(R.string.glass_device, R.string.luna_folders, R.string.home_pinned)) {
        add(DeskItem(resources.getString(key), items.first().picture, items.size.toString()) { enter(key) })
      }
      if (desk.windows.isNotEmpty()) add(DeskItem(resources.getString(R.string.tabs), "folder") { enter(-2) })
      add(desk.customize)
      add(desk.refresh)
    }.distinctBy { it.shortcut?.key ?: it.label } + drives.flatMap { drive ->
      listOfNotNull(DeskItem(drive.title, "drive", drive.detail, run = drive.open), drive.choose?.let {
        DeskItem(resources.getString(R.string.choose_destination), "folder", drive.title, run = it)
      })
    }
    val items = when (page) {
      -1 -> playback.mapIndexed { index, track ->
        DeskItem(track.name, "audio", track.artist.orEmpty()) { AudioPlayback.play(index) }
      }.ifEmpty { main.filterNot { it == flow } }
      -2 -> desk.windows + desk.tabs
      else -> desk.groups[page].orEmpty()
    }.ifEmpty { main }
    val index = cursor.coerceIn(items.indices)
    val item = items[index]
    val heading = when (page) {
      -2 -> stringResource(R.string.tabs)
      -1 -> if (playback.isEmpty()) flow.label else stringResource(R.string.queue_title)
      0 -> "iPod"
      else -> stringResource(page)
    }
    fun turn(step: Int) {
      cursor = (cursor.coerceIn(items.indices) + step).coerceIn(items.indices)
    }
    fun play() {
      if (page == -1 && playback.isNotEmpty()) item.run()
      else if (AudioPlayback.state.value.hasTrack) AudioPlayback.togglePlayPause()
      else (desk.find(HomeCategory.Audio) ?: item).run()
    }
    LaunchedEffect(page, index) {
      if (page == -1) return@LaunchedEffect
      val bounds = list.layoutInfo
      val row = bounds.visibleItemsInfo.firstOrNull { it.index == index }
      if (row == null || row.offset < 0 || row.offset + row.size > bounds.viewportEndOffset) {
        if (motion && row != null) list.animateScrollToItem(index, -(bounds.viewportEndOffset - row.size).coerceAtLeast(0) / 2)
        else list.scrollToItem(index)
      }
    }
    LaunchedEffect(page, items.size) {
      if (page != -1) snapshotFlow { list.isScrollInProgress }.drop(1).collect { moving ->
        if (!moving && list.layoutInfo.visibleItemsInfo.none { it.index == cursor }) {
          cursor = list.firstVisibleItemIndex.coerceIn(items.indices)
        }
      }
    }
    IpodControls(::turn, item.run, ::home, ::play, {
      if (page == -1 || playback.isEmpty()) turn(-1) else AudioPlayback.skipPrevious()
    }, { if (page == -1 || playback.isEmpty()) turn(1) else AudioPlayback.skipNext() })
    Box(modifier.fillMaxSize().background(Color.White).onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown) false
      else when (it.key) {
        Key.DirectionUp, Key.DirectionLeft -> { turn(-1); true }
        Key.DirectionDown, Key.DirectionRight -> { turn(1); true }
        Key.Enter, Key.DirectionCenter -> { item.run(); true }
        else -> false
      }
    }.focusable()) {
      Column {
        IpodTitle(heading, if (page == 0) null else ::home)
        if (page == -1) CoverFlow(items, index, playback, ::turn)
        else Row(Modifier.fillMaxSize()) {
          BoxWithConstraints(Modifier.weight(1.12f).fillMaxHeight()) {
            val minimum = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(40.dp, 38.sp.toDp()) }
            val height = maxOf(minimum, maxHeight / (maxHeight / minimum).toInt().coerceAtLeast(1))
            LazyColumn(Modifier.fillMaxSize(), state = list) {
              itemsIndexed(items) { i, row ->
                val selected = index == i
                val ink = if (selected) Color.White else Color.Black
                Row(Modifier.fillMaxWidth().then(if (selected) Modifier.background(classicSelection(Style.Ipod)) else Modifier)
                  .onFocusChanged { if (it.isFocused) cursor = i }
                  .semantics { this.selected = selected }.clickable { cursor = i; row.run() }.heightIn(min = height).padding(horizontal = 7.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                  Text(row.label, Modifier.weight(1f), color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  if (selected) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(21.dp), tint = ink)
                }
              }
            }
          }
          VerticalDivider(color = Color(0xffa5a9ae))
          BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(
            listOf(Color.White, Color(0xffeff2f5)))), contentAlignment = Alignment.Center) {
            val edge = minOf(maxWidth * .88f, maxHeight * .54f)
            Crossfade(item.picture, animationSpec = if (motion) tween(175) else snap(), label = "category") { symbol ->
              Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                val track = if (symbol == "audio") playback.getOrNull(current) else null
                Reflection(DeskItem("", symbol) {}, edge, track)
                Text(item.note.ifBlank { item.label }, Modifier.padding(horizontal = 5.dp), color = Color(0xff60656a),
                  textAlign = TextAlign.Center, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
