package com.local.filemanager.ui.home

import android.os.BatteryManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.geometry.Offset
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
private fun Wheel(modifier: Modifier, dark: Boolean, click: () -> Unit, back: () -> Unit,
  rotate: (Int) -> Unit, play: () -> Unit, previous: () -> Unit, next: () -> Unit) {
  val view = LocalView.current
  val sounds = LocalSounds.current
  val turn by rememberUpdatedState(rotate)
  val base = if (dark) Color(0xff19191b) else Color(0xfff6f6f6)
  val print = if (dark) Color(0xffedeef0) else Color(0xff7c7e83)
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
    val hit = Modifier.fillMaxSize(.29f)
    Box(hit.align(Alignment.TopCenter).clickable(onClick = back, role = Role.Button), contentAlignment = Alignment.Center) {
      Text("MENU", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = print, maxLines = 1)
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
    Box(Modifier.fillMaxSize(.41f).shadow(1.dp, CircleShape).clip(CircleShape)
      .background(if (dark) graphite else titanium).border(1.dp, print.copy(.42f), CircleShape)
      .semantics { contentDescription = confirm }.clickable(role = Role.Button, onClick = click))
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
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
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
    val dark = AquaNight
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
    }.distinctBy { it.shortcut?.key ?: it.label }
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
    val screen: @Composable (Modifier) -> Unit = { area ->
      Box(area.shadow(2.dp, RoundedCornerShape(12.dp)).background(Color(0xff0a0a0b)).padding(9.dp)
        .border(1.dp, Color.DarkGray).padding(1.dp).background(Color.White)) {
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
                    .semantics { this.selected = selected }.clickable { cursor = i; row.run() }.heightIn(min = height).padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(row.label, Modifier.weight(1f), color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                      lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (selected) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(21.dp), tint = ink)
                  }
                }
                if (access && page == 0) item { drives() }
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
      }
    }
    val wheel: @Composable (Modifier) -> Unit = { area ->
      BoxWithConstraints(area, contentAlignment = Alignment.Center) {
        Wheel(Modifier.size(minOf(maxWidth, maxHeight) * .92f), dark, item.run, ::home, ::turn, ::play, {
          if (page == -1 || playback.isEmpty()) turn(-1) else AudioPlayback.skipPrevious()
        }, { if (page == -1 || playback.isEmpty()) turn(1) else AudioPlayback.skipNext() })
      }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(if (dark) graphite else titanium).safeDrawingPadding()
      .padding(12.dp).onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown) false
        else when (it.key) {
          Key.DirectionUp, Key.DirectionLeft -> { turn(-1); true }
          Key.DirectionDown, Key.DirectionRight -> { turn(1); true }
          Key.Enter, Key.DirectionCenter -> { item.run(); true }
          else -> false
        }
      }.focusable()) {
      val space = minOf(maxWidth, maxHeight * .49f, 400.dp)
      if (maxWidth > maxHeight) Row(verticalAlignment = Alignment.CenterVertically) {
        screen(Modifier.weight(1.2f).fillMaxHeight())
        wheel(Modifier.weight(1f).fillMaxHeight())
      } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        screen(Modifier.weight(1f).fillMaxWidth())
        wheel(Modifier.height(space).width(space))
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
