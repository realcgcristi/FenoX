package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.os.Environment
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt

private val ink = Color(0xFF454E58)
private val channelType = letter(Style.Wii, 15, 18, 660)
private val calendarType = letter(Style.Wii, 26, 28, 645)
private val wiiLight = Color(0xFFEDEDED)
private const val searchKey = "Wii/search"
private const val optionsKey = "Wii/options"
internal const val homebrewKey = "Wii/homebrew"
private const val launchKey = "$homebrewKey/start"
internal val LocalWiiChannel = staticCompositionLocalOf<MutableState<String?>?> { null }

@Composable
internal fun Wii(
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
  val disk = stats.storage
  val free = if (disk.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)) else ""
  val storage = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, free) { if (access) open(HomeCategory.InternalStorage) else grant() }
  val options = HomeLink(null, stringResource(R.string.settings), Icons.Rounded.Settings, "", optionsKey, settings)

  val find = HomeLink(null, stringResource(R.string.storage_search), Icons.Rounded.Search, "", searchKey, search)
  val prefs = SettingsStore.get(LocalContext.current)
  var compact by remember { mutableStateOf(prefs.wiiCompact) }
  var preview by remember { mutableStateOf(prefs.wiiPreview) }
  var selected by (LocalWiiChannel.current ?: rememberSaveable { mutableStateOf<String?>(null) })
  val homebrew = HomeLink(null, "The Homebrew Channel", Icons.Rounded.Settings, "", homebrewKey) { selected = launchKey }
  val placed by prefs.channels.collectAsStateWithLifecycle()
  val defaults = (listOf(storage) + links.pinned + links.categories + links.actions + find +
    listOfNotNull(links.analysis) + links.folders + links.sections.getValue(R.string.bookmarks) + links.network)
    .toMutableList().apply { add(3.coerceAtMost(size), homebrew) }
  val slots = arrange(defaults, placed)
  val channels = slots.filterNotNull()
  fun swap(from: Int, to: Int) {
    if (from == to || to < 0 || slots.getOrNull(from) == null) return
    val keys = MutableList(maxOf(slots.size, to + 1)) { slots.getOrNull(it)?.key.orEmpty() }
    java.util.Collections.swap(keys, from, to)
    prefs.channels(keys)
  }
  fun direct(link: HomeLink) = !preview && link.key != homebrewKey && link.key != searchKey
  fun select(link: HomeLink) {
    if (link.key == searchKey) search() else selected = link.key
  }
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  com.local.filemanager.ui.theme.gate(selected)
  BackHandler(selected != null) { selected = null }
  val surface = MaterialTheme.colorScheme.surface
  val bars = if (surface.luminance() < .5f) surface else wiiLight
  WiiPaper(modifier.fillMaxSize().background(bars).windowInsetsPadding(WindowInsets.safeDrawing)) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      val fold = LocalFold.current
      val landscape = maxWidth > maxHeight || fold?.vertical == true
      val width = minOf(maxWidth, if (landscape) maxHeight * 2.26f else 850.dp)
      val columns = when {
        compact && landscape && width >= 480.dp -> if (fold?.vertical == true) 6 else 5
        landscape -> 4
        compact && width >= 320.dp -> if (width >= 490.dp) 4 else 3
        maxWidth >= 490.dp && maxHeight < maxWidth * 1.65f -> 3
        else -> 2
      }
      val footer = if (landscape) (maxHeight * .285f).coerceIn(64.dp, 200.dp)
        else (maxHeight * .19f).coerceIn(88.dp, 155.dp)
      val available = (maxHeight - footer).coerceAtLeast(8.dp)
      val limit = if (!compact) 12 / columns else if (landscape) 3 else 6
      val rows = minOf(limit, (available / 53.dp).toInt().coerceAtLeast(1))
      val margin = if (landscape) (width * .081f).coerceIn(21.dp, 88.dp)
        else (width * .046f).coerceIn(15.dp, 26.dp)
      val gap = (width * .005f).coerceIn(2.dp, 6.dp)
      val headroom = minOf(if (landscape) maxHeight * .066f else maxHeight * .041f,
        (available - 53.dp * rows).coerceAtLeast(0.dp))
      val count = rows * columns
      val pager = rememberPagerState { maxOf(4, (slots.size + count - 1) / count) }
      com.local.filemanager.ui.theme.ticks { pager.settledPage }
      val scope = rememberCoroutineScope()
      fun turn(index: Int) {
        scope.launch {
          if (motion) pager.animateScrollToPage(index, animationSpec = tween(325)) else pager.scrollToPage(index)
        }
      }
      fun origin(key: String?): TransformOrigin {
        val index = slots.indexOfFirst { it?.key == if (key == launchKey) homebrewKey else key }
        if (index < 0) return TransformOrigin(if (rtl) .9f else .1f, .94f)
        val x = .081f + .838f * (index % columns + .5f) / columns
        val y = (index % count / columns + .5f) / rows
        return TransformOrigin(if (rtl) 1f - x else x, (headroom + (available - headroom) * y) / maxHeight)
      }
      AnimatedContent(selected, Modifier.fillMaxSize(), transitionSpec = {
        if (!motion) EnterTransition.None togetherWith ExitTransition.None
        else if (targetState == launchKey) {
          (fadeIn(tween(370, 175)) + scaleIn(tween(410, 120), .97f)) togetherWith
            (fadeOut(tween(190)) + scaleOut(tween(190), 1.08f))
        } else if (targetState != null && initialState != null) {
          val next = channels.indexOfFirst { it.key == targetState } > channels.indexOfFirst { it.key == initialState }
          val dir = if (next != rtl) 1 else -1
          slideInHorizontally(tween(265)) { it * dir } togetherWith slideOutHorizontally(tween(265)) { -it * dir }
        } else if (targetState != null) {
          (scaleIn(tween(275), .2f, origin(targetState)) + fadeIn(tween(100))) togetherWith fadeOut(tween(170))
        } else {
          fadeIn(tween(205)) togetherWith (scaleOut(tween(210), .2f, origin(initialState)) + fadeOut(tween(180)))
        }
      }, label = "channel") { chosen ->
        val index = channels.indexOfFirst { it.key == chosen }
        val link = channels.getOrNull(index)
        fun close() { selected = null }
        when {
          chosen == launchKey -> Homebrew(links, prefs, access, grant, compact, preview,
            { compact = it; prefs.wiiCompact = it }, { preview = it; prefs.wiiPreview = it }, ::close) {
              close()
              scope.launch { pager.scrollToPage(0) }
            }
          chosen == optionsKey -> WiiOptions(options, links, access, refreshing, refresh, search, ::close)
          link != null -> WiiPanel(link, stats, access, drives, remove, launch, ::close,
            if (index > 0) ({ selected = channels[index - 1].key }) else null,
            if (index < channels.lastIndex) ({ selected = channels[index + 1].key }) else null)
          else -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            val lift = remember(columns, rows, width, available) { Lift() }
            BackHandler(lift.source >= 0) { lift.cancel() }
            LaunchedEffect(lift.edge, pager.settledPage) {
              val next = pager.settledPage + lift.edge
              if (lift.edge != 0 && next in 0 until pager.pageCount) {
                delay(if (lift.turns == 0) 560 else 1050)
                lift.turns++
                lift.target = -1
                turn(next)
              }
            }
            Box(Modifier.width(width).weight(1f).padding(top = headroom, bottom = gap)
              .arrange(lift, pager, slots, count, rtl, margin, { link ->
                if (direct(link)) select(link) else link.open()
              }, ::swap)) {
              HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = margin)) { page ->
                val moving = motion && page == pager.settledPage && !pager.isScrollInProgress
                val first = page * count
                DisposableEffect(lift, first) {
                  onDispose { repeat(count) { lift.cells.remove(first + it) } }
                }
                val blanks = (first until first + count).any { slots.getOrNull(it) == null }
                val snow = if (blanks) ImageBitmap.imageResource(R.drawable.wii27_channel_spritesheet) else null
                val noise = remember { mutableIntStateOf(0) }
                LaunchedEffect(moving, blanks) {
                  if (moving && blanks) while (true) {
                    delay(135)
                    noise.intValue = (noise.intValue + 1) % 3
                  }
                }
                val glint = remember { Animatable(-1f) }
                LaunchedEffect(moving) {
                  if (moving && first < slots.size) {
                    glint.snapTo(-1f)
                    glint.animateTo(columns + .5f, tween(1250, easing = LinearEasing))
                  }
                }
                Column(Modifier.fillMaxSize()) {
                  repeat(rows) { row ->
                    if (fold != null && !fold.vertical && row == rows / 2 && row > 0) Spacer(Modifier.height(fold.gap))
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                      repeat(columns) { col ->
                        if (fold?.vertical == true && col == columns / 2) Spacer(Modifier.width(fold.gap))
                        val i = row * columns + col
                        val index = first + i
                        val channel = slots.getOrNull(index)
                        Box(Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { lift.cells[index] = it }) {
                          val slot = Modifier.matchParentSize().padding(gap)
                          if (channel == null) Static(slot, requireNotNull(snow), noise, i)
                          else {
                            val up = stringResource(R.string.home_up, channel.title)
                            val down = stringResource(R.string.home_down, channel.title)
                            val actions = Modifier.semantics {
                              customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(up) { swap(index, index - 1); true })
                                if (index + 1 < pager.pageCount * count) add(CustomAccessibilityAction(down) { swap(index, index + 1); true })
                              }
                            }
                            Channel(channel, disk.usedPercent, slot.then(actions).alpha(if (lift.source == index) .24f else 1f),
                              glint, col, row, page == pager.currentPage, direct(channel)) { select(channel) }
                          }
                          if (lift.target == index) Art(R.drawable.wii27_channel_hover, slot)
                        }
                      }
                    }
                  }
                }
              }
              val page = pager.currentPage
              if (page > 0) WiiArrow(false, Modifier.align(Alignment.CenterStart), margin) { turn(page - 1) }
              if (page < pager.pageCount - 1) WiiArrow(true, Modifier.align(Alignment.CenterEnd), margin) { turn(page + 1) }
              slots.getOrNull(lift.source)?.let { FloatingChannel(it, lift, gap, disk.usedPercent) }
            }
            WiiFooter(footer, landscape, if (access) stats.newFiles.count else 0,
              { selected = optionsKey }, storage.open, { open(HomeCategory.NewFiles) })
          }
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = footer))
    }
  }
}

private fun arrange(links: List<HomeLink>, saved: List<String>): List<HomeLink?> {
  if (saved.isEmpty()) return links
  val available = links.associateByTo(linkedMapOf()) { it.key }
  val slots = saved.mapTo(mutableListOf()) { available.remove(it) }
  val remaining = available.values.iterator()
  for (i in slots.indices) {
    if (!remaining.hasNext()) break
    if (slots[i] == null) slots[i] = remaining.next()
  }
  slots.addAll(remaining.asSequence())
  return slots.dropLastWhile { it == null }
}

private class Lift {
  val cells = mutableMapOf<Int, LayoutCoordinates>()
  var board: LayoutCoordinates? = null
  var source by mutableIntStateOf(-1)
  var target by mutableIntStateOf(-1)
  var edge by mutableIntStateOf(0)
  var turns = 0
  var origin = Rect.Zero
  var delta by mutableStateOf(Offset.Zero)

  fun bounds(i: Int): Rect? {
    val cell = cells[i]?.takeIf { it.isAttached } ?: return null
    return board?.takeIf { it.isAttached }?.localBoundingBoxOf(cell, clipBounds = false)
  }

  fun slot(at: Offset, page: Int, count: Int): Int {
    val first = page * count
    return (first until first + count).firstOrNull { bounds(it)?.contains(at) == true } ?: -1
  }

  fun cancel() {
    source = -1
    target = -1
    edge = 0
    turns = 0
    delta = Offset.Zero
  }
}

@Composable
private fun Modifier.arrange(
  lift: Lift, pager: PagerState, slots: List<HomeLink?>, count: Int, rtl: Boolean, margin: Dp,
  hold: (HomeLink) -> Unit, swap: (Int, Int) -> Unit,
): Modifier {
  val feedback = LocalHapticFeedback.current
  val current by rememberUpdatedState(slots)
  val release by rememberUpdatedState(hold)
  val move by rememberUpdatedState(swap)
  return onGloballyPositioned { lift.board = it }.pointerInput(lift, pager, slots.map { it?.key }, rtl, margin) {
    val edge = maxOf(24.dp.toPx(), margin.toPx())
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      if (pager.isScrollInProgress) return@awaitEachGesture
      val start = lift.slot(down.position, pager.currentPage, count)
      val item = current.getOrNull(start) ?: return@awaitEachGesture
      val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
      if (pager.isScrollInProgress || lift.slot(press.position, pager.currentPage, count) != start) return@awaitEachGesture
      lift.origin = lift.bounds(start) ?: return@awaitEachGesture
      lift.source = start
      feedback.performHapticFeedback(HapticFeedbackType.LongPress)
      var moved = false
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.singleOrNull()?.takeIf { it.id == press.id && !it.isConsumed } ?: break
          change.consume()
          if (lift.source != start) break
          val at = change.position
          val offset = at - press.position
          if (!moved && offset.getDistance() > viewConfiguration.touchSlop) moved = true
          if (moved) {
            lift.delta = offset
            lift.edge = when {
              at.y < 0f || at.y >= size.height -> 0
              at.x < edge -> if (rtl) 1 else -1
              at.x >= size.width - edge -> if (rtl) -1 else 1
              else -> 0
            }
            if (lift.edge == 0) lift.turns = 0
            lift.target = if (pager.isScrollInProgress) -1 else lift.slot(at, pager.currentPage, count)
          }
          if (!change.pressed) {
            if (!moved) release(item)
            else if (lift.target >= 0 && lift.target != start) {
              move(start, lift.target)
              feedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
            }
            break
          }
        }
      } finally {
        lift.cancel()
      }
    }
  }
}

@Composable
private fun BoxScope.FloatingChannel(link: HomeLink, lift: Lift, gap: Dp, used: Int) {
  val area = lift.origin
  val density = LocalDensity.current
  val width = with(density) { area.width.toDp() }
  val height = with(density) { area.height.toDp() }
  WiiScreen(Modifier.absoluteOffset { (area.topLeft + lift.delta).round() }.size(width, height)
    .padding(gap).clearAndSetSemantics {}.graphicsLayer { scaleX = 1.06f; scaleY = 1.06f; alpha = .94f }
    .shadow(10.dp, tv), true) {
    Broadcast(link, used, Modifier.matchParentSize(), false)
  }
}

private fun Modifier.film(texture: ImageBitmap, strength: Float = 1f) = drawWithCache {
  val tile = ShaderBrush(ImageShader(texture, TileMode.Repeated, TileMode.Repeated))
  onDrawBehind { drawRect(tile, alpha = strength) }
}

@Composable
internal fun WiiPaper(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  Box(modifier.background(wiiLight).film(ImageBitmap.imageResource(R.drawable.wii27_bg_pattern)), content = content)
}

@Composable
private fun Art(resource: Int, modifier: Modifier, tint: Color? = null, scale: ContentScale = ContentScale.FillBounds) {
  Image(painterResource(resource), null, modifier, contentScale = scale, colorFilter = tint?.let { ColorFilter.tint(it) })
}

@Composable
internal fun WiiBar(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  Box(modifier) {
    Row(Modifier.matchParentSize()) {
      Art(R.drawable.wii27_bottom_bg, Modifier.fillMaxHeight().weight(.16f))
      Art(R.drawable.wii27_bottom_title, Modifier.fillMaxHeight().weight(.68f))
      Art(R.drawable.wii27_bottom_bg, Modifier.fillMaxHeight().weight(.16f))
    }
    content()
  }
}

@Composable
internal fun WiiButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
  val input = remember { MutableInteractionSource() }
  val down by input.collectIsPressedAsState()
  val focused by input.collectIsFocusedAsState()
  val hover by input.collectIsHoveredAsState()
  val zoom by animateFloatAsState(when {
    down -> .96f
    hover || focused -> 1.04f
    else -> 1f
  }, if (LocalMotion.current) tween(100) else snap())
  Box(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).graphicsLayer {
    scaleX = zoom
    scaleY = zoom
    alpha = if (enabled) 1f else .56f
  }.clickable(input, null, enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      Row(Modifier.matchParentSize()) {
        Art(R.drawable.wii27_btn_left, Modifier.fillMaxHeight().aspectRatio(.448f, true))
        Art(R.drawable.wii27_btn_texture, Modifier.weight(1f).fillMaxHeight())
        Art(R.drawable.wii27_btn_right, Modifier.fillMaxHeight().aspectRatio(.448f, true))
      }
    }
    BasicText(label, Modifier.padding(horizontal = 16.dp, vertical = 7.dp), maxLines = 2,
      style = channelType.copy(color = if (down || focused || hover) Color(0xFF007399) else ink, textAlign = TextAlign.Center),
      autoSize = TextAutoSize.StepBased(11.sp, 17.sp, 1.sp), overflow = TextOverflow.Ellipsis)
  }
}

private val tv = GenericShape { size, _ ->
  val w = size.width
  val h = size.height
  val r = minOf(w * .12f, h * .155f)
  moveTo(r, h * .018f)
  quadraticTo(w * .5f, -h * .018f, w - r, h * .018f)
  quadraticTo(w * .985f, h * .02f, w * .987f, r)
  quadraticTo(w * 1.013f, h * .5f, w * .987f, h - r)
  quadraticTo(w * .985f, h * .98f, w - r, h * .982f)
  quadraticTo(w * .5f, h * 1.018f, r, h * .982f)
  quadraticTo(w * .015f, h * .98f, w * .013f, h - r)
  quadraticTo(-w * .013f, h * .5f, w * .013f, r)
  quadraticTo(w * .015f, h * .02f, r, h * .018f)
  close()
}

@Composable
internal fun WiiScreen(
  modifier: Modifier = Modifier,
  lit: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier, propagateMinConstraints = true) {
    Box(Modifier.clip(tv), content = content)
    Art(if (lit) R.drawable.wii27_channel_hover else R.drawable.wii27_channel_border, Modifier.matchParentSize())
  }
}

@Composable
private fun Static(modifier: Modifier, snow: ImageBitmap, frame: IntState, offset: Int) {
  Box(modifier) {
    Canvas(Modifier.matchParentSize()) {
      val w = snow.width / 3
      drawImage(snow, srcOffset = IntOffset(w * ((frame.intValue + offset) % 3), 0),
        srcSize = IntSize(w, snow.height), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
    }
    Art(R.drawable.wii27_channel_wiilogo, Modifier.matchParentSize())
  }
}

@Composable
private fun Channel(
  link: HomeLink, used: Int, modifier: Modifier, glint: Animatable<Float, AnimationVector1D>,
  column: Int, row: Int, visible: Boolean, direct: Boolean, select: () -> Unit,
) {
  val input = remember { MutableInteractionSource() }
  val pressed by input.collectIsPressedAsState()
  val hover by input.collectIsHoveredAsState()
  val focused by input.collectIsFocusedAsState()
  val sounds = com.local.filemanager.ui.theme.LocalSounds.current
  if (visible && (hover || focused)) LaunchedEffect(sounds) { sounds?.hover() }
  val lit = pressed || hover || focused
  val zoom by animateFloatAsState(if (lit) 1.045f else 1f, if (LocalMotion.current) spring(.65f, 720f) else snap())
  val hold = stringResource(if (direct) R.string.sync_preview else R.string.quick_open)
  WiiScreen(modifier.graphicsLayer { scaleX = zoom; scaleY = zoom }
    .then(if (visible) Modifier else Modifier.alpha(.78f).clearAndSetSemantics {})
    .clickable(input, null, enabled = visible, role = Role.Button, onClick = if (direct) link.open else select)
    .semantics {
      onLongClick(hold) { if (direct) select() else link.open(); true }
      contentDescription = link.title
      if (link.detail.isNotBlank()) stateDescription = link.detail
    }, lit) {
    Broadcast(link, used, Modifier.matchParentSize().clearAndSetSemantics {}.drawWithCache {
      val w = size.width
      val shine = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(.28f), Color.Transparent),
        Offset(0f, 0f), Offset(.34f * w, .12f * w))
      onDrawWithContent {
        drawContent()
        val x = glint.value - column - row * .055f
        if (x > -.5f && x < 1.2f) translate(left = x * w) {
          drawRect(shine, topLeft = Offset(-w * .22f, 0f), size = Size(w * .65f, size.height))
        }
      }
    }, false, visible)
  }
}

@Composable
private fun WiiArrow(forward: Boolean, modifier: Modifier, margin: Dp, move: () -> Unit) {
  val right = forward != (LocalLayoutDirection.current == LayoutDirection.Rtl)
  val title = stringResource(if (forward) R.string.player_next else R.string.player_previous)
  val input = remember { MutableInteractionSource() }
  val down by input.collectIsPressedAsState()
  val focus by input.collectIsFocusedAsState()
  val hover by input.collectIsHoveredAsState()
  val lit = down || focus || hover
  Box(modifier.width(maxOf(48.dp, margin)).height(62.dp).semantics { contentDescription = title }
    .clickable(input, null, role = Role.Button, onClick = move),
    contentAlignment = if (forward) Alignment.CenterEnd else Alignment.CenterStart) {
    Box(Modifier.width(margin).height(48.dp), contentAlignment = Alignment.Center) {
      val mark = if (lit) {
        if (forward) R.drawable.wii27_next_hover else R.drawable.wii27_prev_hover
      } else if (right) R.drawable.wii27_next_default else R.drawable.wii27_prev_default
      Art(mark, Modifier.fillMaxHeight(if (lit) .92f else .68f).fillMaxWidth(.83f), scale = ContentScale.Fit)
    }
  }
}

@Composable
private fun WiiTool(label: String, click: () -> Unit, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
  val input = remember { MutableInteractionSource() }
  val down by input.collectIsPressedAsState()
  val focus by input.collectIsFocusedAsState()
  val hover by input.collectIsHoveredAsState()
  val z by animateFloatAsState(if (focus || hover || down) 1.11f else 1f, if (LocalMotion.current) tween(150) else snap())
  Box(modifier.graphicsLayer { scaleX = z; scaleY = z }
    .clickable(input, null, role = Role.Button, onClick = click)
    .semantics { contentDescription = label },
    contentAlignment = Alignment.Center, content = content)
}

@Composable
private fun WiiFooter(
  height: Dp, landscape: Boolean, added: Int, options: () -> Unit, storage: () -> Unit, mail: () -> Unit,
) {
  WiiBar(Modifier.fillMaxWidth().height(height)) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val button = minOf(height * .59f, maxWidth * .151f).coerceIn(48.dp, 112.dp)
      val center = (maxWidth * if (landscape) .093f else .104f).coerceAtLeast(button / 2)
      val slot = (maxWidth * if (landscape) .21f else .253f).coerceAtLeast(center + button / 2 + 24.dp)
      val offset = center - button / 2
      val lift = -(height * .072f)
      val backing = Modifier.width(center + button * .62f).height(button * 1.23f)
        .offset(y = if (landscape) lift else 0.dp)
      val circle = Modifier.size(button).offset(y = if (landscape) lift else 0.dp)
      val reverse = LocalLayoutDirection.current == LayoutDirection.Rtl
      Art(if (reverse) R.drawable.wii27_right_button else R.drawable.wii27_left_button, backing.align(Alignment.CenterStart))
      Art(if (reverse) R.drawable.wii27_left_button else R.drawable.wii27_right_button, backing.align(Alignment.CenterEnd))
      WiiTool(stringResource(R.string.settings), options, circle.align(Alignment.CenterStart).offset(x = offset)) {
        Art(R.drawable.wii27_button, Modifier.fillMaxSize())
      }
      val title = stringResource(R.string.cat_new_files)
      WiiTool(if (added > 0) stringResource(R.string.size_with_count, title, added) else title, mail,
        circle.align(Alignment.CenterEnd).offset(x = -offset)) {
        Art(R.drawable.wii27_mail, Modifier.fillMaxSize())
        if (added > 0) BasicText(String.format(LocalConfiguration.current.locales[0], "%d", added),
          Modifier.align(Alignment.BottomCenter).fillMaxWidth(.67f).height(button * .25f).offset(y = -button * .12f)
            .clearAndSetSemantics {}, maxLines = 1, style = calendarType.copy(color = Color(0xFF717274),
            lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Center),
          autoSize = TextAutoSize.StepBased(8.sp, 20.sp, 1.sp))
      }
      WiiTool(stringResource(R.string.cat_internal_storage), storage,
        Modifier.align(Alignment.CenterStart).size(48.dp).offset(x = slot - 24.dp, y = height * .062f)) {
        val size = (height * if (landscape) .3f else .21f).coerceIn(22.dp, 37.dp)
        Art(R.drawable.wii27_sd, Modifier.height(size).aspectRatio(.79f))
      }
      WiiClock(Modifier.align(Alignment.Center).width(minOf(maxWidth * .43f, height * 2.45f)).fillMaxHeight())
    }
  }
}

private val digits = intArrayOf(
  R.drawable.wii27_digit_0, R.drawable.wii27_digit_1, R.drawable.wii27_digit_2, R.drawable.wii27_digit_3,
  R.drawable.wii27_digit_4, R.drawable.wii27_digit_5, R.drawable.wii27_digit_6, R.drawable.wii27_digit_7,
  R.drawable.wii27_digit_8, R.drawable.wii27_digit_9,
)

@Composable
private fun WiiClock(modifier: Modifier) {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  val now by produceState(Date()) {
    while (true) {
      value = Date()
      delay(60_000L - value.time % 60_000L)
    }
  }
  val clock = DateFormat.getTimeFormat(context).format(now)
  val calendar = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMd"), locale).format(now)
  val twentyFour = DateFormat.is24HourFormat(context)
  val time = SimpleDateFormat(if (twentyFour) "H:mm" else "h:mm", Locale.US).format(now)
  val am = DateFormat.format("H", now).toString().toIntOrNull()?.let { it < 12 } ?: true
  val divided = LocalFold.current?.vertical == true
  val shade = Color(0xFF919193)
  BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = "$clock, $calendar" }) {
    val width = maxWidth * if (divided) .43f else 1f
    val unit = minOf(width / (if (twentyFour) 3.8f else 4.65f), maxHeight * .245f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      Row(Modifier.align(if (divided) Alignment.TopStart else Alignment.TopCenter)
        .padding(top = maxHeight * .056f).height(unit),
        horizontalArrangement = Arrangement.spacedBy(unit * .15f), verticalAlignment = Alignment.CenterVertically) {
        if (!twentyFour) Art(if (am) R.drawable.wii27_clock_am else R.drawable.wii27_clock_pm,
          Modifier.align(Alignment.Bottom).padding(end = unit * .15f).width(unit * .78f).height(unit * .42f), shade)
        for (c in time) {
          if (c == ':') Art(R.drawable.wii27_clock_colon, Modifier.width(unit * .27f).height(unit), shade)
          else Art(digits[c - '0'], Modifier.width(unit * .62f).height(unit), shade)
        }
      }
    }
    BasicText(calendar, Modifier.align(if (divided) Alignment.BottomEnd else Alignment.BottomCenter)
      .width(width).padding(bottom = maxHeight * .18f).fillMaxHeight(.29f).wrapContentHeight(), maxLines = 1,
      style = calendarType.copy(color = Color(0xFF727275), lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Center),
      autoSize = TextAutoSize.StepBased(11.sp, 32.sp, 1.sp))
  }
}

@Composable
private fun Word(
  title: String, modifier: Modifier, color: Color, large: Boolean,
  shadow: Boolean = false, lines: Int = 1,
) {
  BasicText(title, modifier.padding(horizontal = if (large) 12.dp else 5.dp).wrapContentHeight(),
    maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = channelType.copy(color = color, lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Center,
      shadow = if (shadow) Shadow(Color(0xBE141414), Offset(1f, 2f), 3f) else null),
    autoSize = TextAutoSize.StepBased(if (large) 14.sp else 11.sp, if (large) 39.sp else if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 23.sp else 16.sp, 1.sp))
}

@Composable
private fun Broadcast(link: HomeLink, used: Int, modifier: Modifier, large: Boolean, visible: Boolean = true) {
  val blue = Color(0xFF009DCF)
  val paper = Color(0xFFF9F9F9)
  val title = if (visible) link.title else ""
  Box(modifier.background(paper).clipToBounds(), contentAlignment = Alignment.Center) {
    val top = Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(.35f)
    val base = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.39f)
    val face = Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(.65f)
    val backdrop = Modifier.matchParentSize()
    when (link.category) {
      HomeCategory.InternalStorage -> {
        Spacer(backdrop.background(Brush.verticalGradient(listOf(Color(0xFFEBEFF3), Color.White, Color(0xFFDCE0E3)))))
        Box(Modifier.align(Alignment.TopCenter).fillMaxHeight(.73f).aspectRatio(1.76f),
          contentAlignment = Alignment.Center) {
          Art(R.drawable.wii27_disc_disc, Modifier.align(Alignment.CenterEnd).fillMaxHeight(.72f).aspectRatio(1f))
          Art(R.drawable.wii27_disc_sample, Modifier.align(Alignment.CenterStart).fillMaxHeight(.94f).aspectRatio(1f))
        }
        Word(title, Modifier.fillMaxWidth().fillMaxHeight(.31f).align(Alignment.BottomCenter), Color(0xFF565C64), large)
      }
      HomeCategory.Downloads -> {
        Spacer(backdrop.background(Brush.linearGradient(listOf(Color(0xFF003A9C), Color(0xFF009AD7), Color(0xFF00C4DE)))))
        Art(R.drawable.wii27_news_map_colour, backdrop, Color(0x322FEEF8))
        Word(title, top, Color.White, large, true)
        Art(R.drawable.wii27_list_down, Modifier.align(Alignment.BottomCenter).fillMaxHeight(.68f).aspectRatio(1f))
      }
      HomeCategory.Images -> {
        Art(R.drawable.wii27_photo_bg, backdrop)
        Spacer(top.background(Color(0xA9E17813)))
        Word(title, top, Color.White, large, true)
        val frame = if (large) 4.dp else 1.7.dp
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.67f),
          contentAlignment = Alignment.Center) {
          fun photo(place: Alignment, angle: Float) = Modifier.align(place).fillMaxWidth(.39f).aspectRatio(1.48f)
            .rotate(angle).shadow(frame).background(Color.White).padding(frame)
          Art(R.drawable.wii27_photo_backleft, photo(Alignment.BottomStart, -8f))
          Art(R.drawable.wii27_photo_backright, photo(Alignment.BottomEnd, -6f))
          Art(R.drawable.wii27_photo_fore, photo(Alignment.TopCenter, 9f))
        }
      }
      HomeCategory.Video -> {
        Spacer(backdrop.background(Color(0xFFD4F7FF)))
        Spacer(backdrop.film(ImageBitmap.imageResource(R.drawable.wii27_news_bg), .10f))
        Art(R.drawable.wii27_tvnotomobanner, backdrop.drawWithContent {
          clipRect(bottom = size.height * .451f) { this@drawWithContent.drawContent() }
        })
        Word(title, Modifier.fillMaxWidth().fillMaxHeight(.53f).align(Alignment.BottomCenter)
          .background(Color.White.copy(.65f)), Color(0xFF008FB9), large)
      }
      HomeCategory.Audio -> {
        Spacer(backdrop.background(Brush.verticalGradient(listOf(Color(0xFFFFFBF7), Color(0xFFF9E8E3)))))
        Box(face, contentAlignment = Alignment.Center) {
          val disc = Modifier.fillMaxHeight(.78f).aspectRatio(1f)
          Art(R.drawable.wii27_disc_disc, disc.align(Alignment.CenterStart).offset(x = if (large) 35.dp else 12.dp))
          Art(R.drawable.wii27_disc_disc, disc.align(Alignment.CenterEnd).offset(x = if (large) (-35).dp else (-12).dp))
          Art(R.drawable.wii27_equalizer, Modifier.fillMaxHeight(.99f).aspectRatio(1f).clip(CircleShape))
        }
        Word(title, base, Color(0xFF9C2225), large)
      }
      HomeCategory.Documents -> {
        Spacer(backdrop.background(Color(0xFFE1EFF6)))
        Box(face, contentAlignment = Alignment.Center) {
          val memo = Modifier.fillMaxHeight(.85f).aspectRatio(1.42f)
          Art(R.drawable.wii27_message, memo.rotate(-15f).shadow(1.dp))
          Art(R.drawable.wii27_message, memo.rotate(8f).shadow(1.dp))
        }
        Word(title, base, Color(0xFF247198), large)
      }
      HomeCategory.Apps -> {
        Art(R.drawable.wii27_shop_ch_grid, backdrop)
        Art(R.drawable.wii27_channels_shop_bags, face, scale = ContentScale.Fit)
        Word(title, base, Color(0xFF008DCA), large)
      }
      HomeCategory.NewFiles -> {
        Spacer(backdrop.background(Brush.verticalGradient(listOf(Color(0xFF179431), Color(0xFF10451D)))))
        Art(R.drawable.wii27_news_map_colour, Modifier.align(Alignment.BottomCenter).fillMaxWidth(.94f).fillMaxHeight(.75f),
          Color(0x571ACD35))
        Spacer(backdrop.film(ImageBitmap.imageResource(R.drawable.wii27_news_bg), .21f))
        Word(title, top, Color.White, large, true)
      }
      HomeCategory.Opened -> {
        Spacer(backdrop.background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF8F9FA), Color(0xFFE0E4E6)))))
        Box(face, contentAlignment = Alignment.Center) {
          Art(R.drawable.wii27_message, Modifier.fillMaxHeight(.74f).aspectRatio(1.42f).rotate(12f))
          Art(R.drawable.wii27_digicam_icon, Modifier.align(Alignment.BottomCenter).fillMaxHeight(.74f).aspectRatio(1.73f),
            Color(0xFF22B7D9))
        }
        Word(title, base, Color(0xFF585D63), large)
      }
      HomeCategory.Tags -> {
        val saturated = remember {
          ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            4f, 0f, 0f, 0f, -765f,
            0f, 4f, 0f, 0f, -765f,
            0f, 0f, 4f, 0f, -765f,
            0f, 0f, 0f, 1f, 0f,
          )))
        }
        Image(painterResource(R.drawable.wii27_shop_ch_grid), null,
          backdrop.graphicsLayer { scaleX = 1.67f; scaleY = 1.67f },
          contentScale = ContentScale.Crop, colorFilter = saturated)
        Word(title, Modifier.fillMaxWidth().fillMaxHeight(.34f).background(Color(0xEDFFFFFF)),
          Color(0xFF00877D), large)
      }
      HomeCategory.Trash -> {
        Spacer(backdrop.background(Color(0xFFE5E5E5)))
        Spacer(backdrop.film(ImageBitmap.imageResource(R.drawable.wii27_splash_bar), .53f))
        Box(face, contentAlignment = Alignment.Center) {
          Icon(link.icon, null, Modifier.fillMaxHeight(.87f).aspectRatio(1f), tint = Color(0xFF757879))
        }
        Word(title, base, Color(0xFF5F6368), large)
      }
      HomeCategory.StorageAnalysis -> {
        Box(face, contentAlignment = Alignment.Center) {
          Art(R.drawable.wii27_sd, Modifier.fillMaxHeight(.86f).aspectRatio(.79f))
          if (visible && link.detail.isNotEmpty()) Word("$used%", Modifier.fillMaxSize().background(Color.White.copy(.72f)), ink, large)
        }
        Word(title, base, ink, large)
      }
      HomeCategory.Remote, HomeCategory.Providers -> {
        Spacer(backdrop.background(Brush.verticalGradient(listOf(Color.White, Color.White, Color(0xFFABF1EB)))))
        val label = Modifier.fillMaxWidth().fillMaxHeight(.42f)
        Word(title, label, Color(0xFF009FC0), large, lines = 3)
        Word(title, label.align(Alignment.BottomCenter).graphicsLayer { scaleY = -1f; alpha = .12f }, blue, large)
      }
      null -> {
        if (link.key == homebrewKey) {
          Water(backdrop, false, visible)
        } else if (link.key == searchKey) {
          Spacer(backdrop.background(Brush.radialGradient(listOf(Color.White, Color.White, Color(0xFFAAEBEA)))))
          Ring(Modifier.align(Alignment.Center).fillMaxHeight(.83f).aspectRatio(1f), Color(0x3520BBE7))
          Word(title, Modifier.fillMaxWidth().fillMaxHeight(.52f), Color(0xFF007BAC), large)
        } else {
          Art(R.drawable.wii27_digicam_icon, face, Color(0xFF00A2CE), scale = ContentScale.Fit)
          Word(title, base, Color(0xFF007BAC), large)
        }
      }
    }
  }
}

@Composable
private fun Ring(modifier: Modifier, tint: Color) {
  Spacer(modifier.drawWithCache {
    val stroke = Stroke(width = size.minDimension * .077f)
    onDrawBehind { drawCircle(tint, radius = (size.minDimension - stroke.width) / 2f, style = stroke) }
  })
}

@Composable
private fun tide(visible: Boolean): State<Float> {
  val motion = visible && LocalMotion.current &&
    rememberCoroutineScope().coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor != 0f
  val clock = remember(motion) { mutableFloatStateOf(if (motion) 0f else 6f) }
  LaunchedEffect(motion) {
    if (!motion) return@LaunchedEffect
    val start = withFrameNanos { it }
    while (true) withFrameNanos { clock.floatValue = (it - start) / 1_000_000_000f }
  }
  return clock
}

@Composable
private fun bubbles(): List<ImageBitmap> = listOf(
  ImageBitmap.imageResource(R.drawable.hbc_abubble1), ImageBitmap.imageResource(R.drawable.hbc_abubble2),
  ImageBitmap.imageResource(R.drawable.hbc_abubble3), ImageBitmap.imageResource(R.drawable.hbc_bbubble1),
  ImageBitmap.imageResource(R.drawable.hbc_cbubble1),
)

private fun DrawScope.rise(images: List<ImageBitmap>, t: Float, burst: Boolean) {
  if (t < 0f) return
  val unit = minOf(size.width / 610f, size.height / 410f)
  repeat(if (burst) 88 else 25) { i ->
    val age = t / ((if (burst) .95f else 5f) + (i * i * 37 + i * 139) % 179 / 90f)
    val p = if (burst) age else (age + i * i * .173f) % 1f
    if (p >= 1f) return@repeat
    val image = images[i % images.size]
    val d = (image.width * unit).roundToInt().coerceAtLeast(1)
    val x = ((i * .618034f + .07f) % 1f) * size.width + d * (.2f * cos(5f * p + i) - .5f)
    val y = size.height * (1.02f - p * .88f)
    drawImage(image, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(d, d),
      alpha = (1f - p).times(3.3f).coerceIn(0f, .9f))
  }
}

@Composable
private fun Water(modifier: Modifier, banner: Boolean, visible: Boolean) {
  val t by tide(visible)
  val title = ImageBitmap.imageResource(R.drawable.hbc_title)
  val back = ImageBitmap.imageResource(R.drawable.hbc_wavea)
  val front = ImageBitmap.imageResource(R.drawable.hbc_waveb)
  val foam = ImageBitmap.imageResource(R.drawable.hbc_wave1a)
  val crest = ImageBitmap.imageResource(R.drawable.hbc_wave1b)
  val shade = ImageBitmap.imageResource(R.drawable.hbc_shape2)
  val fade = ImageBitmap.imageResource(R.drawable.hbc_fade)
  val air = if (banner) bubbles() else emptyList()
  Canvas(modifier.clipToBounds().background(Color.White)) {
    val w = size.width
    val h = size.height
    val seconds = t
    val fill = if (banner) (seconds / 2.67f).coerceAtMost(1f) else 1f
    val depth = minOf(h, w * .78f)
    val top = h * (1f - fill * fill * (3f - 2f * fill)) + if (banner) (h - depth) * .125f else h * .05f
    fun wave(period: Float) = cos(seconds * 6.283185f / period)
    fun layer(image: ImageBitmap, x: Float, y: Float, width: Float, height: Float) {
      drawImage(image, dstOffset = IntOffset((x * w).roundToInt(), (top + y * depth).roundToInt()),
        dstSize = IntSize((width * w).roundToInt().coerceAtLeast(1), (height * depth).roundToInt().coerceAtLeast(1)))
    }
    layer(back, -1.4f + .42f * wave(8f), -.02f + .02f * wave(5.33f), 3.8f, .61f)
    layer(front, -1.4f - .38f * wave(8f), -.1f + .02f * wave(4f), 3.8f, .59f)
    layer(crest, .38f + .24f * wave(8f), .095f + .022f * wave(5.33f), .66f, .08f)
    layer(foam, -.02f - .19f * wave(8f), .135f + .018f * wave(4f), .48f, .07f)
    layer(shade, .02f + .18f * wave(8f), .14f, .81f, .06f)
    layer(fade, 0f, .13f, 1f, .45f)
    val floor = top + .505f * depth
    if (floor < h) drawRect(Color(0xFF2F7E9C), topLeft = Offset(0f, floor))
    if (banner) {
      rise(air, seconds - 3.16f, true)
      rise(air, seconds - 3.5f, false)
    }
    if (!banner || seconds > 4.05f) {
      val width = minOf(w * (if (banner) .72f else .67f), h * 1.03f)
      val center = if (banner) .49f else .58f
      val y = center * h + .018f * depth * wave(2.67f) - width * .225f
      drawImage(title, dstOffset = IntOffset(((w - width) / 2).roundToInt(), y.roundToInt()),
        dstSize = IntSize(width.roundToInt(), (width * .45f).roundToInt()))
      if (banner && seconds < 4.27f) drawRect(Color.White, alpha = ((4.27f - seconds) * 4f).coerceAtMost(.85f))
    }
  }
}

@Composable
private fun Homebrew(
  links: Shortcuts, prefs: SettingsStore, access: Boolean, grant: () -> Unit,
  compact: Boolean, preview: Boolean, density: (Boolean) -> Unit, previews: (Boolean) -> Unit,
  close: () -> Unit, pinned: () -> Unit,
) {
  val music by prefs.music.collectAsStateWithLifecycle()
  val sounds by prefs.sounds.collectAsStateWithLifecycle()
  val placed by prefs.channels.collectAsStateWithLifecycle()
  var choosing by rememberSaveable { mutableStateOf(false) }
  val t by tide(true)
  val air = bubbles()
  BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).semantics { paneTitle = "The Homebrew Channel" }) {
    Art(R.drawable.hbc_background_wide, Modifier.matchParentSize(), scale = ContentScale.Crop)
    Canvas(Modifier.matchParentSize()) { rise(air, t, false) }
    val wide = maxWidth >= 620.dp && maxHeight < 540.dp
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Image(painterResource(R.drawable.hbc_logo), "The Homebrew Channel",
        Modifier.widthIn(max = 320.dp).fillMaxWidth().height(if (wide) 40.dp else 62.dp).semantics { heading() })
      val place: @Composable () -> Unit = {
        if (access) {
          BrewRow(R.string.action_add_bookmark, Icons.Rounded.BookmarkAdd) { choosing = true }
          Customize(links, trigger = { edit -> BrewRow(R.string.home_customize, Icons.Rounded.Dashboard, click = edit) })
        } else BrewRow(R.string.permission_grant, Icons.Rounded.Storage, click = grant)
        if (placed.isNotEmpty()) BrewRow(R.string.home_reset, Icons.Rounded.Restore) { prefs.channels(emptyList()) }
        BrewRow(R.string.compact_mode, Icons.Rounded.ViewCompact, compact) { density(!compact) }
      }
      val options: @Composable () -> Unit = {
        BrewRow(R.string.wii_previews, Icons.Rounded.Preview, preview) { previews(!preview) }
        BrewRow(R.string.menu_music, Icons.Rounded.MusicNote, music) { prefs.music(!music) }
        BrewRow(R.string.interface_sounds, Icons.AutoMirrored.Rounded.VolumeUp, sounds) { prefs.sounds(!sounds) }
      }
      val gap = Arrangement.spacedBy(6.dp)
      Box(Modifier.weight(1f).widthIn(max = if (wide) 900.dp else 480.dp).fillMaxWidth(),
        contentAlignment = Alignment.Center) {
        val scroll = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)
        if (wide) {
          Row(scroll, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = gap) { place() }
            Column(Modifier.weight(1f), verticalArrangement = gap) { options() }
          }
        } else Column(scroll, verticalArrangement = gap) { place(); options() }
      }
      WiiButton("Wii " + stringResource(R.string.menu), close, Modifier.width(188.dp).padding(vertical = 5.dp))
    }
  }
  if (choosing && access) {
    Destination(Environment.getExternalStorageDirectory().path, { choosing = false }, source = true) { path ->
      choosing = false
      prefs.addBookmark(path)
      val layout = links.layout
      links.save(layout.copy(pins = listOf(path) + (layout.pins - path), hidden = layout.hidden - path))
      pinned()
    }
  }
}

@Composable
private fun BrewRow(
  title: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, checked: Boolean? = null, click: () -> Unit,
) {
  val input = remember { MutableInteractionSource() }
  val pressed by input.collectIsPressedAsState()
  val focused by input.collectIsFocusedAsState()
  val hover by input.collectIsHoveredAsState()
  val selected = pressed || focused || hover
  val action = if (checked == null) Modifier.clickable(input, null, role = Role.Button, onClick = click)
    else Modifier.toggleable(checked, input, null, role = Role.Switch) { click() }
  val cyan = Color(0xFF8FE5FF)
  Box(Modifier.fillMaxWidth().then(action), contentAlignment = Alignment.Center) {
    Art(if (selected) R.drawable.hbc_apps_list_hover else R.drawable.hbc_apps_list, Modifier.matchParentSize())
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, null, Modifier.size(26.dp), tint = cyan)
      Text(stringResource(title), Modifier.weight(1f), style = channelType, color = Color.White)
      if (checked == null) {
        Art(if (LocalLayoutDirection.current == LayoutDirection.Ltr) R.drawable.wii27_next_default
          else R.drawable.wii27_prev_default, Modifier.size(20.dp), scale = ContentScale.Fit)
      } else {
        Box(Modifier.size(42.dp, 23.dp).background(if (checked) Color(0xFF098BC0) else Color(0xFF555C60), CircleShape)
          .border(1.dp, if (checked) cyan else Color.LightGray, CircleShape).padding(3.dp),
          contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
          Box(Modifier.size(17.dp).background(Color.White, CircleShape))
        }
      }
    }
  }
}

@Composable
private fun WiiOptions(
  options: HomeLink, links: Shortcuts, access: Boolean, refreshing: Boolean, refresh: () -> Unit,
  search: () -> Unit, close: () -> Unit,
) {
  val menu = stringResource(R.string.menu)
  val title = options.title
  Column(Modifier.fillMaxSize().background(Color.Black).film(ImageBitmap.imageResource(R.drawable.wii27_settings_main_bg))
    .semantics { paneTitle = title }, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.CenterStart) {
      Art(R.drawable.wii27_settings_topbar, Modifier.matchParentSize())
      Text(title, Modifier.padding(horizontal = 24.dp).semantics { heading() }, color = Color.White, style = calendarType)
    }
    BoxWithConstraints(Modifier.widthIn(max = 765.dp).fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      val pair = maxWidth > maxHeight || maxWidth >= 550.dp
      val card = Modifier.widthIn(max = if (pair) (maxWidth * .42f).coerceAtMost(maxHeight * 1.18f)
        else (maxWidth * .73f).coerceAtMost(290.dp)).fillMaxWidth().aspectRatio(1.276f)
      val cards: @Composable () -> Unit = {
        WiiOption(title, R.drawable.wii27_wii_settings, card) {
          close()
          options.open()
        }
        if (access) Customize(links, trigger = { edit ->
          WiiOption(stringResource(R.string.home_customize), R.drawable.wii27_channel_manager, card, edit)
        })
      }
      if (pair) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { cards() }
      } else {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)) { cards() }
      }
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 70.dp), contentAlignment = Alignment.Center) {
      Art(R.drawable.wii27_settings_bottombar, Modifier.matchParentSize())
      Row(Modifier.widthIn(max = 700.dp).fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        WiiButton(menu, close, Modifier.weight(1f))
        WiiButton(stringResource(R.string.storage_search), { close(); search() }, Modifier.weight(1f))
        if (access) WiiButton(stringResource(if (refreshing) R.string.loading else R.string.refresh),
          refresh, Modifier.weight(1f), !refreshing)
      }
    }
  }
}

@Composable
private fun WiiOption(label: String, image: Int, modifier: Modifier, activate: () -> Unit) {
  WiiTool(label, activate, modifier) {
    Art(image, Modifier.matchParentSize())
    Word(label, Modifier.align(Alignment.BottomCenter).fillMaxWidth(.92f).fillMaxHeight(.195f)
      .offset(y = (-8).dp).background(Color(0xFFF9F9F9)).clearAndSetSemantics {}, ink, false, lines = 2)
  }
}

@Composable
private fun WiiPanel(
  link: HomeLink,
  stats: HomeStats,
  access: Boolean,
  drives: @Composable () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  close: () -> Unit,
  previous: (() -> Unit)?,
  next: (() -> Unit)?,
) {
  val disk = link.category == HomeCategory.InternalStorage
  val missing = disk && !access
  val title = if (missing) stringResource(R.string.permission_title) else link.title
  val detail = if (missing) stringResource(R.string.permission_body) else link.detail
  val surface = MaterialTheme.colorScheme.surface
  val text = MaterialTheme.colorScheme.onSurface
  BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).semantics { paneTitle = title }) {
    val wide = maxWidth >= maxHeight
    val strip = if (wide) 68.dp else 87.dp
    val h = maxHeight - strip
    val banner = minOf(h * if (wide) .79f else .49f, maxWidth * .65f)
    Column(Modifier.fillMaxSize().padding(3.dp).clip(tv).background(surface),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        if (link.key == homebrewKey) {
          Water(Modifier.fillMaxSize().semantics { heading(); contentDescription = title }, true, true)
        } else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally) {
          Broadcast(link, stats.storage.usedPercent, Modifier.fillMaxWidth().height(banner.coerceAtLeast(92.dp))
            .clearAndSetSemantics { heading(); contentDescription = title }, true)
          Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 34.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (detail.isNotEmpty()) Text(detail, color = text, textAlign = TextAlign.Center)
            if (disk && access) drives()
            if (link.category == HomeCategory.Downloads && access && launch != null) {
              WiiDownloads { item, files ->
                close()
                launch(item, files)
              }
            }
            if (link.category == null && link.key.startsWith('/')) {
              WiiButton(stringResource(R.string.action_remove_bookmark), { close(); remove(link.key) })
            }
          }
        }
        if (previous != null) WiiArrow(false, Modifier.align(Alignment.CenterStart), 32.dp, previous)
        if (next != null) WiiArrow(true, Modifier.align(Alignment.CenterEnd), 32.dp, next)
      }
      val action = stringResource(when {
        missing -> R.string.permission_grant
        link.key == searchKey -> R.string.storage_search
        else -> R.string.batch_start
      })
      Box(Modifier.fillMaxWidth().height(strip).background(Color(0xFFCFCFCA))
        .film(ImageBitmap.imageResource(R.drawable.wii27_splash_bar)), contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 578.dp).fillMaxWidth(.87f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          WiiButton("Wii " + stringResource(R.string.menu), close, Modifier.weight(1f))
          WiiButton(action, { close(); link.open() }, Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
private fun WiiDownloads(launch: (FileEntry, List<FileEntry>) -> Unit) {
  val context = LocalContext.current
  val recent by produceState<List<FileEntry>?>(null) {
    value = withContext(Dispatchers.IO) {
      val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
      try {
        FileRepository(context).listDirectory(downloads.path).asSequence()
          .filterNot { it.isDirectory }.sortedByDescending { it.lastModified }.take(4).toList()
      } catch (_: IOException) {
        emptyList()
      } catch (_: SecurityException) {
        emptyList()
      }
    }
  }
  var preview by remember { mutableStateOf<String?>(null) }
  val files = recent.orEmpty()
  if (recent == null) Text(stringResource(R.string.loading))
  for (item in files) {
    Row(Modifier.fillMaxWidth().clickable { preview = item.path }.heightIn(min = 50.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Thumbnail(item, Modifier.size(38.dp))
      Text(item.name, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
  }
  preview?.let { path -> QuickLook(files, path, { preview = null }, { entry -> launch(entry, files) }) }
}
