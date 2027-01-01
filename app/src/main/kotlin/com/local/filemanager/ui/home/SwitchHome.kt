package com.local.filemanager.ui.home

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.theme.AquaNight

@Composable
internal fun SwitchHome(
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
) = ConsoleHome31(false, stats, links, access, refreshing, snackbar, drives, grant, open,
  refresh, search, settings, remove, launch, modifier)

@Composable
private fun System31() {
  val context = LocalContext.current
  val time = clock()
  val ink = MaterialTheme.colorScheme.onSurface
  val battery = remember(context, time) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      ?.takeIf { it in 0..100 }
  }
  val online = remember(context, time) {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    runCatching { cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }.getOrNull()
  }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(time, style = horizonType, color = ink, maxLines = 1)
    if (online == true) Image(painterResource(R.drawable.switch31_wifi), null, Modifier.size(19.dp),
      colorFilter = ColorFilter.tint(ink))
    if (battery != null) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = "$battery%" }) {
        Box(Modifier.width(25.dp).height(13.dp).border(1.6.dp, ink, RoundedCornerShape(2.dp)).padding(3.dp)) {
          Spacer(Modifier.fillMaxHeight().fillMaxWidth(battery / 100f).background(if (battery < 15) horizonRed else ink))
        }
        Spacer(Modifier.width(2.dp).height(6.dp).background(ink))
      }
    }
  }
}

private fun Modifier.sleeve(name: String) = drawWithCache {
  val field = when (name) {
    "drive" -> SolidColor(horizonRed)
    "downloads" -> Brush.linearGradient(listOf(Color(0xff00c8c0), Color(0xff008da7)))
    "image", "pictures" -> Brush.linearGradient(listOf(Color(0xff409bff), Color(0xff295ee9)))
    "music", "audio" -> Brush.verticalGradient(listOf(Color(0xffff437f), Color(0xffa50053)))
    "movies", "video" -> Brush.linearGradient(listOf(Color(0xff262735), Color(0xff101119)))
    "documents", "file" -> SolidColor(Color(0xff4153b6))
    "applications", "apps" -> SolidColor(Color(0xffff8900))
    "remote", "network" -> SolidColor(Color(0xff257ab8))
    "storage" -> SolidColor(Color(0xff14ac86))
    "tags" -> SolidColor(Color(0xff8552a5))
    "trash" -> SolidColor(Color(0xff505862))
    "recent" -> SolidColor(Color(0xff567389))
    "new" -> SolidColor(Color(0xffe4453b))
    else -> SolidColor(Color(0xffdf8b22))
  }
  val edge = size.minDimension
  val line = edge * .035f
  val band = edge * .055f
  val bars = floatArrayOf(.42f, .24f, .51f, .65f, .49f, .91f, .62f, .45f, .32f, .52f, .24f, .75f, .47f, .22f, .33f)
  onDrawBehind {
    drawRect(field)
    when (name) {
      "downloads" -> {
        drawCircle(Color.White.copy(.12f), edge * .42f, style = Stroke(line))
        drawCircle(Color.White, edge * .34f, style = Stroke(line * .78f))
      }
      "music", "audio" -> for ((i, level) in bars.withIndex()) {
        val x = edge * (i + .5f) / bars.size
        drawLine(Color.White.copy(.14f), Offset(x, edge * (1f - level)), Offset(x, edge), line)
      }
      "movies", "video" -> {
        for (i in 0..8) {
          val x = edge * (i + .1f) / 9f
          drawLine(Color.White.copy(.19f), Offset(x, band), Offset(x + band, band), band * .64f)
          drawLine(Color.White.copy(.19f), Offset(x, edge - band), Offset(x + band, edge - band), band * .64f)
        }
      }
    }
  }
}

@Composable
internal fun HorizonTile(item: DeskItem, modifier: Modifier) {
  val name = item.picture
  val ink = MaterialTheme.colorScheme.onSurface
  if (name == "library") {
    Box(modifier.padding(12.dp).background(ink.copy(.13f), CircleShape), contentAlignment = Alignment.Center) {
      HorizonMark("grid", Modifier.fillMaxSize(.52f), ink)
    }
    return
  }
  BoxWithConstraints(modifier.clip(RectangleShape).sleeve(name), contentAlignment = Alignment.Center) {
    when (name) {
      "drive" -> {
        Image(painterResource(R.drawable.ic_launcher_foreground), null,
          Modifier.fillMaxSize(1f).graphicsLayer { translationY = -size.height * .101f })
        Text(stringResource(R.string.app_name), Modifier.align(Alignment.BottomCenter).padding(bottom = maxWidth * .124f),
          style = horizonType, fontSize = (maxWidth.value * .19f).sp, lineHeight = (maxWidth.value * .216f).sp,
          color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
      }
      "downloads" -> Icon(Icons.Filled.FileDownload, null, Modifier.fillMaxSize(.55f), tint = Color.White)
      "movies", "video" -> Box(Modifier.fillMaxSize(.56f).background(Color(0xfffa3957), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.fillMaxSize(.73f), tint = Color.White)
      }
      "pictures", "applications", "new" -> HorizonMark(name, Modifier.fillMaxSize(), Color.White)
      else -> HorizonMark(name, Modifier.fillMaxSize(.58f), Color.White)
    }
  }
}

@Composable
private fun Applets31(deck: Deck31, stats: HomeStats, compact: Boolean) {
  val desk = deck.desk
  val buttons = listOfNotNull(
    desk.find(Providers)?.let { it to "online" },
    desk.find(NewFiles)?.let { it to "news" },
    desk.find(Apps)?.let { it to "shop" },
    desk.find(Images)?.let { it to "album" },
    desk.customize to "controllers",
    desk.prefs to "settings",
    deck.library to "grid",
  )
  val night = AquaNight
  val body = if (night) Color(0xff505050) else Color.White
  val neutral = if (night) Color(0xffd5d5d5) else Color(0xff454545)
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val width = (maxWidth / buttons.size).coerceIn(48.dp, if (compact) 60.dp else 78.dp)
    val size = (width * .84f).coerceAtMost(64.dp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
      for ((entry, name) in buttons) {
        val color = when (name) {
          "online" -> Color.White
          "news" -> if (night) Color(0xffff6455) else Color(0xffe74444)
          "shop" -> if (night) Color(0xffffc038) else Color(0xffff941f)
          "album" -> if (night) Color(0xff2ba3ff) else Color(0xff3775de)
          else -> neutral
        }
        Box(Modifier.width(width).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
          Box(Modifier.size(maxOf(48.dp, size + 8.dp)).pad31(false, entry, round = true),
            contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).background(if (name == "online") horizonRed else body, CircleShape)
              .border(.6.dp, Color.Black.copy(.075f), CircleShape), contentAlignment = Alignment.Center) {
              val mark = if (name == "grid") Modifier.fillMaxSize(.64f) else Modifier.fillMaxSize()
              HorizonMark(name, mark, color)
            }
            if (name == "news" && stats.newFiles.count > 0) Spacer(Modifier.align(Alignment.TopEnd)
              .padding(top = 3.dp, end = 5.dp).size(12.dp).background(color, CircleShape)
              .border(1.8.dp, MaterialTheme.colorScheme.surface, CircleShape))
          }
        }
      }
    }
  }
}

@Composable
private fun HorizonHints(deck: Deck31) {
  val ink = MaterialTheme.colorScheme.onSurface
  Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.9f)))
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
      Image(painterResource(R.drawable.switch31_hand), null, Modifier.size(48.dp, 34.dp),
        colorFilter = ColorFilter.tint(ink))
      Spacer(Modifier.weight(.4f))
      val active = deck.active
      val options = DeskItem(stringResource(R.string.more_options), "settings") { deck.options(active) }
      val launch = DeskItem(stringResource(R.string.quick_open), active.picture, run = active.run)
      for ((key, item) in listOf(R.drawable.switch31_key_x to options, R.drawable.switch31_key_a to launch)) {
        Row(Modifier.weight(if (item == options) 1.5f else 1f, fill = false).heightIn(min = 48.dp)
          .pad31(false, item, describe = false).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
          Image(painterResource(key), null, Modifier.size(31.dp), colorFilter = ColorFilter.tint(ink))
          Text(item.label, color = ink, style = horizonType, fontSize = 14.sp, lineHeight = 17.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
internal fun SwitchMenu(deck: Deck31, stats: HomeStats, drives: @Composable () -> Unit) {
  val desk = deck.desk
  val ink = MaterialTheme.colorScheme.onSurface
  val tone = horizonAccent(AquaNight)
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    val height = maxHeight
    val wide = width >= height * 1.15f
    val compact = height < 420.dp
    val margin = (width * .058f).coerceIn(15.dp, 72.dp)
    val tile = if (wide) minOf(width * .218f, (height - 211.dp).coerceAtLeast(100.dp), height * .402f)
      else minOf(width * .475f, height * .33f).coerceIn(132.dp, 282.dp)
    val gap = (tile * .025f).coerceIn(3.dp, 9.dp)
    val active = deck.active
    Column(Modifier.fillMaxSize()) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 50.dp else 72.dp)
          .padding(horizontal = margin), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(if (compact) 48.dp else 53.dp).pad31(false, desk.customize, round = true)
            .padding(5.dp).background(horizonRed, CircleShape).border(2.dp, Color.White, CircleShape)) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize().graphicsLayer {
              scaleX = 1.24f; scaleY = 1.24f
            })
          }
          Button31(false, desk.search)
          Spacer(Modifier.weight(1f))
          System31()
        }
        val headroom = if (wide) ((height - tile - 214.dp) * .46f).coerceIn(0.dp, 64.dp)
          else (height * .045f).coerceAtMost(62.dp)
        Spacer(Modifier.height(headroom))
        Row(Modifier.fillMaxWidth().padding(horizontal = margin).heightIn(min = if (compact) 24.dp else 35.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
          Text(active.label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = tone,
            style = horizonType, fontSize = if (compact) 16.sp else 20.sp,
            lineHeight = 25.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          if (active.note.isNotBlank()) Text(active.note, Modifier.widthIn(max = width * .32f), color = ink.copy(.72f),
            style = horizonType, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
        Strip31(false, deck, width, tile, tile, margin - 3.dp, gap)
        Spacer(Modifier.height(if (compact) 5.dp else if (wide) 19.dp else 26.dp))
        Applets31(deck, stats, compact)
        if (!wide) {
          val recent = desk.recent
          val list = recent.ifEmpty { desk.groups[R.string.home_actions].orEmpty() }
          val group = if (recent.isEmpty()) R.string.home_actions else R.string.recent_opened
          val count = ((height - tile - 305.dp) / 54.dp).toInt().coerceIn(2, 6)
          Column(Modifier.padding(horizontal = margin).padding(top = 24.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(stringResource(group), Modifier.weight(1f).semantics { heading() }, style = horizonType,
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(deck.library.label, Modifier.heightIn(min = 48.dp).pad31(false, deck.library, describe = false)
                .padding(start = 7.dp, top = 14.dp, end = 7.dp), style = horizonType, color = tone, fontSize = 14.sp)
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.28f)))
            for (entry in list.take(count)) ConsoleLine31(false, entry, hold = deck.options)
          }
        }
        drives()
      }
      HorizonHints(deck)
    }
  }
}
