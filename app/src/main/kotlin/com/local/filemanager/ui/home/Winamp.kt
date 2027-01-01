package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.Notice

private val nickel = Brush.horizontalGradient(listOf(Color(0xff242536), Color(0xff4b4d70), Color(0xff222336)))
private val button = Brush.verticalGradient(listOf(Color(0xffeef8ff), Color(0xffadc3d6), Color(0xffbbc7d7)))
private val lime = Color(0xff00ff08)
private val playlistStyle = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 19.sp)

private fun Modifier.bevel(pressed: Boolean = false) = drawWithCache {
  val shine = if (pressed) Color.Black else Color.White.copy(.65f)
  val shade = if (pressed) Color.White.copy(.5f) else Color.Black
  val width = 1.dp.toPx()
  val topLeft = Offset.Zero
  val topRight = Offset(size.width, 0f)
  val bottomRight = Offset(size.width, size.height)
  val bottomLeft = Offset(0f, size.height)
  onDrawWithContent {
    drawContent()
    drawLine(shine, topLeft, topRight, width * 2)
    drawLine(shine, topLeft, bottomLeft, width * 2)
    drawLine(shade, topRight, bottomRight, width * 2)
    drawLine(shade, bottomLeft, bottomRight, width * 2)
  }
}

@Composable
internal fun WinampFrame(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(modifier.background(nickel).bevel().padding(horizontal = 6.dp).padding(bottom = 6.dp)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp).heightIn(min = 30.dp).semantics { heading() },
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      WinampSprite(R.drawable.winamp30_pledit, 127, 0, 25, 20, Modifier.weight(1f).height(30.dp))
      BasicText(title.uppercase(), Modifier.weight(3f, fill = false), style = TextStyle(color = Color.White,
        fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = .7.sp,
        shadow = Shadow(Color.Black, androidx.compose.ui.geometry.Offset(1f, 2f))),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      WinampSprite(R.drawable.winamp30_pledit, 127, 0, 25, 20, Modifier.weight(1f).height(30.dp))
    }
    Column(Modifier.fillMaxWidth().background(Color.Black).bevel(true).padding(2.dp), content = content)
  }
}

@Composable
private fun RowScope.Button(title: String, click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(Modifier.weight(1f).heightIn(min = 43.dp).border(1.dp, Color.Black).padding(1.dp)
    .background(button).bevel(down).clickable(source, null, role = Role.Button, onClick = click)
    .padding(3.dp), contentAlignment = Alignment.Center) {
    BasicText(title.uppercase(), style = TextStyle(color = Color(0xff101426), fontWeight = FontWeight.Black),
      autoSize = TextAutoSize.StepBased(10.sp, 14.sp, 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Entry(
  index: Int, title: String, note: String, active: Boolean, click: () -> Unit, hold: (() -> Unit)? = null,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val selected = down || focused
  val style = playlistStyle.copy(color = if (active || selected) Color.White else lime)
  Row(Modifier.fillMaxWidth().background(if (selected) Color(0xff0000bc) else Color.Black)
    .combinedClickable(source, null, role = Role.Button, onClick = click, onLongClick = hold)
    .heightIn(min = 45.dp).padding(horizontal = 9.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    BasicText((index + 1).toString() + ".", style = style)
    BasicText(title, Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (note.isNotBlank()) BasicText(note, Modifier.widthIn(max = 104.dp),
      style = style.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun WinampQueue(state: AudioPlaybackState, modifier: Modifier = Modifier) {
  val list = rememberLazyListState()
  val current = state.currentIndex
  LaunchedEffect(current, state.queue.size) {
    if (current in state.queue.indices) list.scrollToItem(current)
  }
  WinampFrame("Winamp " + stringResource(R.string.queue_title), modifier) {
    LazyColumn(Modifier.fillMaxSize(), state = list) {
      itemsIndexed(state.queue) { index, item ->
        val title = item.mediaMetadata.title?.toString() ?: stringResource(R.string.player_unknown_title)
        val note = if (index == current) formatDuration(state.durationMs) else ""
        Entry(index, title, note, index == current, { AudioPlayback.play(index) })
      }
    }
  }
}

@Composable
internal fun WinampDock(
  modifier: Modifier, deck: @Composable () -> Unit, panel: @Composable () -> Unit,
) {
  val fold = LocalFold.current
  BoxWithConstraints(modifier.background(Color(0xff171723))) {
    val wide = fold?.vertical ?: (maxWidth > maxHeight * 1.15f)
    val gap = fold?.gap ?: 2.dp
    if (wide) {
      Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
          contentAlignment = Alignment.Center) { deck() }
        Box(Modifier.weight(1f).fillMaxHeight()) { panel() }
      }
    } else {
      val width = minOf(650.dp, maxHeight * .95f)
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap)) {
        Box(Modifier.widthIn(max = width)) { deck() }
        Box(Modifier.weight(1f).fillMaxWidth()) { panel() }
      }
    }
  }
}

@Composable
internal fun Winamp(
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
  val context = LocalContext.current
  val playback by AudioPlayback.state.collectAsStateWithLifecycle()
  var playlist by rememberSaveable { mutableStateOf(false) }
  var options by remember { mutableStateOf<DeskItem?>(null) }
  val queue = playlist && playback.queue.isNotEmpty()
  BackHandler(queue || options != null) {
    options = null
    playlist = false
  }
  Customize(links, trigger = { customize ->
    val home = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val label = stringResource(R.string.app_name)
    val audio = home.find(HomeCategory.Audio)?.run ?: home.storage.run
    val current = options
    val listing = if (current != null) home.commands(current) else
      (listOf(home.storage) + home.pins + home.places + home.recent + home.tabs + home.windows).distinct()
    fun demo() {
      AudioPlayback.init(context)
      val uri = "android.resource://" + context.packageName + "/" + R.raw.winamp30_open
      AudioPlayback.playQueue(listOf(AudioTrack(uri, "Winamp 2.91", "Nullsoft", attachment = true)), 0)
    }
    fun close() {
      options = null
      playlist = false
    }
    Box(modifier.fillMaxSize().background(Color(0xff141421)).safeDrawingPadding()) {
      Column(Modifier.fillMaxSize()) {
        WinampDock(Modifier.fillMaxWidth().weight(1f), deck = {
          WinampDeck(playback, "Winamp 2.91  -  " + label, queue, ::demo,
            queue = {
              if (playback.queue.isEmpty()) audio() else {
                options = null
                playlist = !playlist
              }
            }, open = audio, menu = settings, close = {
              if (queue || current != null) close() else if (playback.hasTrack) AudioPlayback.dismiss() else settings()
            })
        }) {
          if (queue) WinampQueue(playback, Modifier.fillMaxSize())
          else WinampFrame(current?.label ?: (label + "  " + stringResource(R.string.home)), Modifier.fillMaxSize()) {
            key(current) {
              LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(listing) { index, item ->
                  Entry(index, item.label, item.note, item == home.storage, {
                    close()
                    item.run()
                  }, if (current == null && (item.shortcut != null || item == home.storage)) {
                    { options = item }
                  } else null)
                }
                if (current == null && access) item { drives() }
              }
            }
          }
        }
        Row(Modifier.fillMaxWidth().background(nickel).bevel().padding(6.dp),
          horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          if (queue || current != null) Button(stringResource(R.string.player_back), ::close)
          else Button(home.search.label, home.search.run)
          if (access) {
            Button(home.refresh.label, if (refreshing) ({}) else refresh)
            Button(stringResource(R.string.menu), customize)
          }
          Button(home.prefs.label, settings)
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 58.dp))
    }
  })
}
