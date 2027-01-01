package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.gate

@Composable
internal fun Ps4(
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
) = ConsoleHome31(true, stats, links, access, refreshing, snackbar, drives, grant, open,
  refresh, search, settings, remove, launch, modifier)

@Composable
internal fun OrbitTile(item: DeskItem, modifier: Modifier) {
  val name = when (item.picture) {
    "drive" -> "disc"
    "documents" -> "file"
    else -> item.picture
  }
  val full = name in listOf("library", "pictures", "movies", "music", "applications", "disc", "network", "remote")
  Box(modifier.background(orbitTile), contentAlignment = Alignment.Center) {
    Ps4Icon(name, if (full) Modifier.fillMaxSize() else Modifier.fillMaxSize(.59f))
  }
}

@Composable
private fun FunctionRow(deck: Deck31, stats: HomeStats, raised: Boolean, change: () -> Unit) {
  val desk = deck.desk
  val notifications = desk.find(NewFiles)
  val menu = DeskItem(stringResource(R.string.home_actions), "menu", run = change)
  val groups = desk.tabs.firstOrNull { it.picture == "tabs" }
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val clockWidth = maxWidth * .21f
    val wide = maxWidth >= 520.dp
    val space = (maxWidth * .046f).coerceIn(5.dp, 50.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = space).heightIn(min = if (wide) 54.dp else 58.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Box(Modifier.size(46.dp).pad31(true, menu), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Ps4Icon("new", Modifier.size(25.dp))
          Icon(if (raised) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            null, Modifier.size(17.dp), tint = Color.White)
        }
      }
      if (notifications != null) {
        Row(Modifier.heightIn(min = 48.dp).then(if (wide) Modifier.weight(1f, fill = false) else Modifier)
          .pad31(true, notifications).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(28.dp)) {
            Ps4Icon("bell", Modifier.size(23.dp).align(Alignment.BottomStart))
            if (stats.newFiles.count > 0) Text(stats.newFiles.count.toString(), Modifier.align(Alignment.TopEnd)
              .background(Color(0xff114da6), CircleShape).padding(horizontal = 3.dp), style = orbitType,
              fontSize = 10.sp, lineHeight = 12.sp, color = Color.White)
          }
          if (wide) Text(notifications.label, Modifier.padding(start = 9.dp), color = Color.White, style = orbitType,
            fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      if (wide && groups != null) Button31(true, groups)
      Row(Modifier.heightIn(min = 48.dp).pad31(true, desk.customize).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null,
          Modifier.padding(start = 4.dp).size(28.dp).background(Color(0xff1667ba)))
        if (wide) Text(stringResource(R.string.app_name), Modifier.padding(start = 6.dp),
          style = orbitType, color = Color.White, fontSize = 16.sp)
      }
      Button31(true, desk.search)
      Button31(true, desk.prefs)
      Text(clock(), Modifier.widthIn(max = clockWidth), color = Color.White, style = orbitType,
        fontSize = if (wide) 18.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun OrbitHints(deck: Deck31) {
  val open = DeskItem(stringResource(R.string.quick_open), deck.active.picture, run = deck.active.run)
  val options = DeskItem(stringResource(R.string.more_options), "settings") { deck.options(deck.active) }
  Row(Modifier.fillMaxWidth().background(Color(0x47001a60)).padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceAround) {
    for ((id, item) in listOf(R.drawable.xmb_glyph_cross to open, R.drawable.xmb_glyph_square to options,
      R.drawable.xmb_glyph_triangle to deck.desk.search)) {
      Row(Modifier.weight(if (item == options) 1.4f else 1f, fill = false).heightIn(min = 48.dp)
        .pad31(true, item, describe = false).padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Symbol(id, Modifier.size(22.dp))
        Text(item.label, style = orbitType, color = Color.White, fontSize = 15.sp, lineHeight = 18.sp,
          maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun OrbitStorage(deck: Deck31, stats: HomeStats) {
  val disk = stats.storage
  if (disk.totalBytes <= 0L) return
  val analysis = deck.desk.find(StorageAnalysis)
  val item = analysis ?: deck.desk.storage
  val used = stringResource(R.string.storage_usage, formatSize(disk.usedBytes), formatSize(disk.totalBytes))
  Column(Modifier.fillMaxWidth().pad31(true, item, describe = false).padding(horizontal = 9.dp, vertical = 9.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(item.label, Modifier.weight(1f), color = Color.White, style = orbitType, maxLines = 1,
        overflow = TextOverflow.Ellipsis)
      Text(used, color = Color.White, style = orbitType, fontSize = 14.sp, maxLines = 1)
    }
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(6.dp).background(Color(0xff002463))) {
      Spacer(Modifier.fillMaxHeight().fillMaxWidth((disk.usedBytes.toFloat() / disk.totalBytes).coerceIn(0f, 1f))
        .background(Color(0xffa5ddff)))
    }
  }
}

@Composable
private fun OrbitInfo(deck: Deck31, drives: @Composable () -> Unit, narrow: Boolean) {
  val desk = deck.desk
  val active = deck.active
  val detail = desk.commands(active)
  val recent = desk.recent
  Column(Modifier.fillMaxWidth().padding(horizontal = if (narrow) 20.dp else 48.dp)) {
    if (active == desk.storage) {
      drives()
    } else {
      for (item in detail.take(2)) ConsoleLine31(true, item)
    }
    Spacer(Modifier.height(9.dp))
    val entries = recent.ifEmpty {
      (desk.pins + desk.groups[R.string.home_actions].orEmpty() + desk.quick).filterNot { it == active || it.picture == "storage" }
    }
    val heading = if (recent.isEmpty()) R.string.home_actions else R.string.recent_opened
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(heading), Modifier.weight(1f).semantics { heading() }, color = Color.White,
        style = orbitType, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      val library = deck.library
      Row(Modifier.heightIn(min = 48.dp).pad31(true, library, describe = false).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Ps4Icon("library", Modifier.size(29.dp))
        Text(library.label, color = Color.White, style = orbitType, maxLines = 1)
      }
    }
    for (item in entries.take(5)) ConsoleLine31(true, item, hold = deck.options)
  }
}

@Composable
internal fun Ps4Menu(deck: Deck31, stats: HomeStats, drives: @Composable () -> Unit) {
  var raised by rememberSaveable { mutableStateOf(false) }
  val scroll = rememberScrollState()
  val desk = deck.desk
  val motion = LocalMotion.current
  val duration = if (motion) 170 else 0
  val active = deck.active
  gate(if (raised) "functions" else null)
  BackHandler(raised) { raised = false }
  LaunchedEffect(raised) { scroll.scrollTo(0) }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    val height = maxHeight
    val narrow = width < height || width < 550.dp
    val start = if (narrow) width * .072f else width * .137f
    val space = if (narrow) (height * .065f).coerceIn(14.dp, 82.dp) else (height * .049f).coerceAtMost(54.dp)
    Column(Modifier.fillMaxSize()) {
      FunctionRow(deck, stats, raised) { raised = !raised }
      BoxWithConstraints(Modifier.weight(1f)) {
        val short = !narrow && maxHeight < 355.dp
        val large = when {
          narrow -> (width * .415f).coerceIn(130.dp, 270.dp)
          short -> minOf(width * .221f, (maxHeight - 92.dp) / 1.176f).coerceAtLeast(104.dp)
          else -> minOf(width * .221f, height * .465f)
        }
        val small = large * .604f
        val gap = (large * .036f).coerceIn(4.dp, 10.dp)
        val stage = if (short) maxHeight else 0.dp
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
          AnimatedVisibility(raised, enter = expandVertically(tween(duration)) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration)) + fadeOut(tween(duration))) {
            Column(Modifier.fillMaxWidth().padding(horizontal = start).padding(top = 6.dp)) {
              val tools = listOf(desk.search, deck.library, desk.customize, desk.prefs, desk.refresh) + desk.tabs
              for (item in tools) ConsoleLine31(true, item)
            }
          }
          Column(Modifier.fillMaxWidth().heightIn(min = stage), verticalArrangement = Arrangement.Center) {
            if (!short) Spacer(Modifier.height(space))
            Box(Modifier.fillMaxWidth().onPreviewKeyEvent {
              if (it.type != KeyEventType.KeyDown || it.key != Key.DirectionUp || raised) return@onPreviewKeyEvent false
              raised = true
              true
            }) {
              Strip31(true, deck, width, large, small, start, gap)
              Column(Modifier.padding(start = start + large + gap * 2f, end = 7.dp,
                top = small + 13.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(active.label, style = orbitType, color = Color.White, fontWeight = FontWeight.Light,
                  fontSize = if (narrow) 23.sp else 29.sp, lineHeight = if (narrow) 26.sp else 33.sp,
                  maxLines = if (narrow) 2 else 1, overflow = TextOverflow.MiddleEllipsis)
                if (active.note.isNotBlank()) Text(active.note, Modifier.padding(top = 3.dp), color = Color.White.copy(.91f),
                  style = orbitType, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2,
                  overflow = TextOverflow.MiddleEllipsis)
              }
            }
            Spacer(Modifier.height(if (short) 4.dp else if (narrow) 27.dp else 17.dp))
            if (active == desk.storage) {
              Box(Modifier.padding(horizontal = if (narrow) 20.dp else 48.dp)) { OrbitStorage(deck, stats) }
            }
          }
          OrbitInfo(deck, drives, narrow)
        }
      }
      OrbitHints(deck)
    }
  }
}
