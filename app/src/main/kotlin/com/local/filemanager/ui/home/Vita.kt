package com.local.filemanager.ui.home

import android.os.Environment
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.HomeCategory.Apps
import com.local.filemanager.ui.home.HomeCategory.Audio
import com.local.filemanager.ui.home.HomeCategory.Documents
import com.local.filemanager.ui.home.HomeCategory.Downloads
import com.local.filemanager.ui.home.HomeCategory.Images
import com.local.filemanager.ui.home.HomeCategory.InternalStorage
import com.local.filemanager.ui.home.HomeCategory.NewFiles
import com.local.filemanager.ui.home.HomeCategory.Opened
import com.local.filemanager.ui.home.HomeCategory.Providers
import com.local.filemanager.ui.home.HomeCategory.Remote
import com.local.filemanager.ui.home.HomeCategory.StorageAnalysis
import com.local.filemanager.ui.home.HomeCategory.Tags
import com.local.filemanager.ui.home.HomeCategory.Trash
import com.local.filemanager.ui.home.HomeCategory.Video
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs

private val sea = Brush.verticalGradient(
  0f to Color(0xff081257), .17f to Color(0xff092892), .43f to Color(0xff103ddd),
  .62f to Color(0xff2e78ff), .81f to Color(0xff84d7ff), .96f to Color(0xff44b5fa), 1f to Color(0xff1570ec),
)
private val azure = Brush.verticalGradient(
  0f to Color(0xFF68E3FF), .48f to Color(0xFF0095E8), .52f to Color(0xFF006FCB), 1f to Color(0xFF05BBFF),
)
private val relief = Shadow(Color(0xFF000B2A), Offset(0f, 2f), 5f)

@Composable
private fun Tide(motion: Boolean) {
  val surface = MaterialTheme.colorScheme.surface
  if (surface == Color.Black) {
    Spacer(Modifier.fillMaxSize().background(surface))
    return
  }
  val shift = if (motion) rememberInfiniteTransition(label = "tide").animateFloat(
    -1f, 1f, infiniteRepeatable(tween(8400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "drift",
  ) else null
  Box(Modifier.fillMaxSize().clipToBounds().background(sea)) {
    Spacer(Modifier.fillMaxSize().graphicsLayer {
      scaleX = 1.24f
      translationX = size.width * .1f * (shift?.value ?: 0f)
      rotationZ = 1.8f * (shift?.value ?: 0f)
    }.drawWithCache {
      val w = size.width
      val h = size.height
      val glow = Brush.radialGradient(listOf(Color(0xbdefffff), Color(0x7432d8ff), Color.Transparent),
        Offset(w * .47f, h * .79f), w * .69f)
      val wave = Brush.linearGradient(
        .0f to Color.Transparent, .41f to Color(0x33abe9ff), .55f to Color(0xbbeeffff),
        .69f to Color(0x55ccfbff), 1f to Color.Transparent, start = Offset(0f, h * .68f),
        end = Offset(h * .03f, h * .98f))
      onDrawBehind {
        drawRect(glow, alpha = .22f)
        drawRect(wave)
      }
    })
  }
}

private fun HomeLink.icon() = when (category) {
  InternalStorage -> R.drawable.vita27_cm
  Downloads -> R.drawable.vita27_mail
  Images -> R.drawable.vita27_photo
  Audio -> R.drawable.vita27_music
  Video -> R.drawable.vita27_video
  Documents -> R.drawable.vita27_messages
  Apps -> R.drawable.vita27_store
  StorageAnalysis -> R.drawable.vita27_trophies
  NewFiles -> R.drawable.vita27_calendar
  Opened -> R.drawable.vita27_remote
  Trash -> R.drawable.vita27_parental
  Tags -> R.drawable.vita27_friend
  Providers -> R.drawable.vita27_browser
  Remote -> R.drawable.vita27_ps4link
  null -> when (key) {
    "settings" -> R.drawable.vita27_setting
    "search" -> R.drawable.vita27_browser
    else -> if (key.startsWith('/')) R.drawable.vita27_c_folder else R.drawable.vita27_cm
  }
}

private fun HomeLink.tone() = Color(when (category) {
  Images -> 0xffc68b51
  Video -> 0xff791215
  Audio -> 0xff800c9b
  Downloads -> 0xff083767
  Apps, Remote, Providers -> 0xff108bca
  StorageAnalysis -> 0xff624932
  else -> 0xff272c38
})

@Composable
private fun Orb(link: HomeLink, diameter: Dp) {
  val folder = link.category == null && link.key.startsWith('/')
  val base = Modifier.size(diameter).shadow(3.dp, CircleShape)
  val frame = if (folder) base.background(Brush.verticalGradient(listOf(Color.White, Color(0x99CBEBFF))), CircleShape)
    .padding(diameter * .13f) else base
  Image(painterResource(link.icon()), null, frame)
}

@Composable
private fun Status(stats: HomeStats, current: HomeLink?, refreshing: Boolean, menu: () -> Unit) {
  val context = LocalContext.current
  val time by produceState(System.currentTimeMillis()) {
    while (true) {
      value = System.currentTimeMillis()
      kotlinx.coroutines.delay(60_000L - value % 60_000L)
    }
  }
  val battery = remember(time) {
    context.getSystemService(android.os.BatteryManager::class.java)
      ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
  }
  val online = remember(time) {
    val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
    cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
  }
  val label = stringResource(R.string.more_options)
  val clock = remember(context, time) { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(time)) }
  Box(Modifier.fillMaxWidth().height(24.dp)) {
    Row(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff343434), Color(0xff060606), Color(0xff171717))))
      .padding(start = 7.dp, end = 43.dp), verticalAlignment = Alignment.CenterVertically) {
      if (online) Image(painterResource(R.drawable.vita27_c_info_wifi), null, Modifier.size(16.dp),
        colorFilter = ColorFilter.tint(Color.White))
      if (refreshing) Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), Modifier.size(16.dp), tint = Color.White)
      Spacer(Modifier.weight(1f))
      Text(clock, maxLines = 1, color = Color.White, fontSize = 14.sp, lineHeight = 16.sp)
      if (battery != null && battery in 0..100) {
        Box(Modifier.padding(start = 6.dp).width(23.dp).height(11.dp).border(.7.dp, Color.White, RoundedCornerShape(2.dp))
          .padding(1.dp).semantics { stateDescription = "$battery%" }) {
          val low = battery < 15
          Spacer(Modifier.fillMaxHeight().fillMaxWidth(battery / 100f)
            .background(Brush.verticalGradient(listOf(Color.White, if (low) Color.Red else Color(0xffa4ef19),
              if (low) Color(0xff871a10) else Color(0xff4b8a09)))))
        }
      }
    }
    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      Icon(Icons.Rounded.Home, null, Modifier.size(16.dp), tint = Color.White)
      if (current != null) Image(painterResource(current.icon()), null, Modifier.size(16.dp))
    }
    Box(Modifier.align(Alignment.TopEnd).requiredWidth(38.dp).wrapContentHeight(unbounded = true, align = Alignment.Top)
      .height(38.dp).shadow(3.dp, RoundedCornerShape(bottomStart = 38.dp))
      .background(Brush.radialGradient(listOf(Color(0xff087de0), Color(0xff194ac2), Color(0xff16c4fa)), Offset.Zero, Float.POSITIVE_INFINITY))
      .clickable(role = Role.Button, onClick = menu).semantics { contentDescription = label },
      contentAlignment = Alignment.TopEnd) {
      Text(stats.newFiles.count.coerceIn(0, 99).toString(), Modifier.padding(end = 7.dp, top = 2.dp),
        color = Color.White, fontSize = 15.sp, maxLines = 1)
    }
  }
}

@Composable
private fun Bubble(link: HomeLink, width: Dp, diameter: Dp, labels: Int, motion: Boolean, show: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val scale by animateFloatAsState(if (down) .9f else 1f, if (motion) spring(.45f, 680f) else snap(), label = "bubble")
  Column(Modifier.width(width).heightIn(min = 48.dp).combinedClickable(source, null, role = Role.Button,
    onLongClickLabel = stringResource(R.string.quick_open), onLongClick = link.open, onClick = show),
    horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
      .then(if (focused) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)) {
      Orb(link, diameter)
    }
    Text(link.title, Modifier.padding(top = 1.dp, start = 1.dp, end = 1.dp),
      style = MaterialTheme.typography.labelLarge.copy(shadow = relief, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
      color = Color.White, textAlign = TextAlign.Center, minLines = 1, maxLines = labels, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Capacity(stats: HomeStats, access: Boolean, click: () -> Unit, modifier: Modifier) {
  val disk = stats.storage
  val title = stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant)
  Row(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = title, onClick = click)
    .padding(horizontal = 11.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Image(painterResource(R.drawable.vita27_cm), null, Modifier.size(31.dp))
    Column {
      if (access && disk.totalBytes > 0) {
        Text(stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)),
          style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.widthIn(max = 168.dp).fillMaxWidth().padding(top = 3.dp).height(7.dp)
          .clip(CircleShape).background(Color.Black.copy(.58f)).border(1.dp, Color.White.copy(.4f), CircleShape)) {
          Spacer(Modifier.fillMaxHeight().fillMaxWidth((disk.usedPercent / 100f).coerceIn(0f, 1f)).background(azure))
        }
      } else Text(title, style = MaterialTheme.typography.labelLarge, color = Color.White,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
}

private fun HomeLink.allowed() = category == Providers || category == Remote || category == Apps || category == Trash

@Composable
internal fun Vita(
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
  val motion = LocalMotion.current
  val scope = rememberCoroutineScope()
  val drive = HomeLink(InternalStorage, stringResource(R.string.cat_internal_storage), Icons.Rounded.Storage, "") {
    if (access) open(InternalStorage) else grant()
  }
  val system = HomeLink(null, stringResource(R.string.settings), Icons.Rounded.Settings, "", "settings", settings)
  val find = HomeLink(null, stringResource(R.string.storage_search), Icons.Rounded.Search, "", "search", search)
  val entries = buildList {
    add(drive)
    if (access) {
      addAll(links.pinned)
      val first = listOf(Downloads, Images, Audio, Video, Documents, Apps).map { it.name }
      addAll(if (first.none { it in links.layout.order }) links.categories.sortedBy { first.indexOf(it.key) } else links.categories)
      add(system)
      add(find)
      links.analysis?.let { add(it) }
      addAll(links.actions)
      addAll(links.folders)
      addAll(links.sections.getValue(R.string.bookmarks))
    } else {
      add(system)
      addAll(links.pinned.filter { it.allowed() })
      addAll(links.categories.filter { it.allowed() })
      addAll(links.actions.filter { it.allowed() })
    }
    addAll(links.network)
  }.distinctBy { it.key }
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  var menu by rememberSaveable { mutableStateOf(false) }
  com.local.filemanager.ui.theme.gate(selected)
  val active = entries.firstOrNull { it.key == selected }
  BoxWithConstraints(modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight && maxWidth >= 450.dp
    Tide(motion)
    Column(Modifier.fillMaxSize().safeDrawingPadding().then(if (active != null) Modifier.clearAndSetSemantics { } else Modifier),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Spacer(Modifier.height(24.dp))
      BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val hinge = LocalFold.current?.takeIf { it.vertical }
        val span = (maxWidth - (if (wide) 72.dp else 24.dp) - (hinge?.gap ?: 0.dp)).coerceAtLeast(60.dp)
        val slots = (span.value / (80 * scale.coerceAtMost(1.7f))).toInt().coerceIn(1, if (wide || hinge != null) 4 else if (span >= 640.dp) 5 else 3)
        val columns = if (hinge == null) slots else (slots / 2).coerceAtLeast(1) * 2
        val slot = (span / columns).coerceAtMost(if (wide) maxHeight * .51f else 182.dp)
        val labels = if (slot.value >= 122 * scale) 1 else 2
        val spacing = if (wide) 15 else 17
        val lines = minOf(if (wide) 3 else 5, (maxHeight.value / (65 + labels * spacing * scale)).toInt().coerceAtLeast(1))
        val layout = List(lines) { i ->
          if (columns == 1 || hinge != null) columns
          else if ((i % 2 == 0) == wide) columns - 1 else columns
        }
        val count = layout.sum()
        val pages = (entries.size + count - 1) / count
        val pager = rememberPagerState { pages }
        com.local.filemanager.ui.theme.ticks { pager.settledPage }
        val diameter = minOf(slot * .80f, maxHeight / lines - (spacing * labels * scale + if (wide) 14 else 9).dp).coerceIn(44.dp, 132.dp)
        val settle = if (motion) tween<Float>(285, easing = LinearOutSlowInEasing) else snap<Float>()
        fun go(to: Int) {
          if (to !in 0 until pages) return
          scope.launch { if (motion) pager.animateScrollToPage(to, animationSpec = settle) else pager.scrollToPage(to) }
        }
        VerticalPager(pager, Modifier.fillMaxSize(),
          flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = settle)) { page ->
          Column(Modifier.fillMaxSize().graphicsLayer {
            val offset = if (motion) abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceAtMost(1f) else 0f
            alpha = 1f - .43f * offset
          }, horizontalAlignment = Alignment.CenterHorizontally) {
            var index = page * count
            for (capacity in layout) {
              val row = entries.subList(minOf(index, entries.size), minOf(index + capacity, entries.size))
              index += capacity
              Row(Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val cells = if (hinge == null) row.size else columns
                for (i in 0 until cells) {
                  if (hinge != null && i == columns / 2) Spacer(Modifier.width(hinge.gap))
                  val link = row.getOrNull(i)
                  if (link == null) Spacer(Modifier.width(slot))
                  else Bubble(link, slot, diameter, labels, motion) {
                    if (link === system || link === find) link.open() else selected = link.key
                  }
                }
              }
            }
          }
        }
        if (pages > 1) {
          val current = pager.currentPage.coerceIn(0, pages - 1)
          val amount = minOf(8, pages)
          val first = (current - amount / 2).coerceIn(0, pages - amount)
          val position = stringResource(R.string.viewer_page, current + 1, pages)
          Column(Modifier.align(Alignment.CenterStart).width(28.dp).heightIn(min = 60.dp)
            .clickable(role = Role.Button) { go((current + 1) % pages) }.semantics { contentDescription = position },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            repeat(amount) {
              val selectedPage = it + first == current
              Spacer(Modifier.size(if (selectedPage) 6.dp else 4.dp)
                .background(Color.White.copy(if (selectedPage) 1f else .51f), CircleShape))
            }
          }
        }
      }
      Column(Modifier.heightIn(max = if (wide) 64.dp else 96.dp).verticalScroll(rememberScrollState())) { drives() }
    }
    if (active == null) Box(Modifier.fillMaxWidth().safeDrawingPadding()) {
      Status(stats, active, refreshing) { menu = !menu }
    }
    if (menu) {
      com.local.filemanager.ui.theme.BackHandler { menu = false }
      Box(Modifier.fillMaxSize().background(Color.Black.copy(.35f)).clickable { menu = false })
      Column(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(top = 34.dp, end = 5.dp)
        .widthIn(max = 322.dp).clip(RoundedCornerShape(12.dp))
        .background(Brush.verticalGradient(listOf(Color(0xff3f516c), Color(0xff142032))))
        .border(1.dp, Color(0xa6ecf5ff), RoundedCornerShape(12.dp))
        .verticalScroll(rememberScrollState()).padding(10.dp)) {
        Capacity(stats, access, { menu = false; drive.open() }, Modifier.fillMaxWidth())
        if (access) {
          links.actions.forEach { link ->
            Row(Modifier.fillMaxWidth().clickable { menu = false; link.open() }.padding(7.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              Orb(link, 35.dp)
              Text(link.title, Modifier.weight(1f), color = Color.White)
            }
          }
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            Customize(links) { edit ->
              Image(painterResource(R.drawable.vita27_changebg), stringResource(R.string.home_customize),
                Modifier.size(48.dp).clickable(onClick = edit).padding(10.dp), colorFilter = ColorFilter.tint(Color.White))
            }
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), Modifier.size(48.dp)
              .clickable(enabled = !refreshing) { menu = false; refresh() }.padding(11.dp), tint = Color.White)
            Image(painterResource(find.icon()), find.title, Modifier.size(48.dp).clickable { menu = false; search() }.padding(6.dp))
            Image(painterResource(system.icon()), system.title, Modifier.size(48.dp).clickable { menu = false; settings() }.padding(6.dp))
          }
        }
      }
    }
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    if (active != null) Gate(active, entries, links, access, stats, search, remove, launch, motion) { selected = null }
  }

}

@Composable
private fun HomeLink.summary(stats: HomeStats): String {
  val disk = stats.storage
  if (category == InternalStorage && disk.totalBytes > 0) {
    return stringResource(R.string.storage_usage, formatSize(disk.usedBytes), formatSize(disk.totalBytes))
  }
  val group = when (category) {
    Images -> stats.images
    Video -> stats.video
    Audio -> stats.audio
    Apps -> stats.apps
    Documents -> stats.documents
    Downloads -> stats.downloads
    NewFiles -> stats.newFiles
    else -> null
  }
  if (group == null || detail == stringResource(R.string.loading)) return detail
  val items = pluralStringResource(R.plurals.items_count, group.count, group.count)
  return "$items · ${formatSize(group.sizeBytes)}"
}

private fun Modifier.corner(progress: () -> Float) = drawWithContent {
  val w = size.width
  val h = size.height
  val extent = minOf(w, h)
  val d = minOf(56.dp.toPx() + extent * .62f * progress(), extent)
  val edge = Offset(w - d, 0f)
  val tip = Offset(w - d, d)
  val cut = Path().apply {
    moveTo(0f, 0f)
    lineTo(edge.x, 0f)
    lineTo(w, d)
    lineTo(w, h)
    lineTo(0f, h)
    close()
  }
  clipPath(cut) {
    this@drawWithContent.drawContent()
    val flap = Path().apply {
      moveTo(edge.x, 0f)
      lineTo(w, d)
      quadraticTo(w - .55f * d, .86f * d, tip.x, tip.y)
      quadraticTo(edge.x + .14f * d, .5f * d, edge.x, 0f)
      close()
    }
    val crease = Brush.linearGradient(listOf(Color(0xFF3B5873), Color(0xFFF9FFFF), Color(0xFF99C0DA)),
      Offset(w - .5f * d, .5f * d), tip)
    drawPath(flap, crease)
  }
}

@Composable
private fun Gate(
  link: HomeLink, entries: List<HomeLink>, links: Shortcuts, access: Boolean, stats: HomeStats,
  search: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  motion: Boolean, dismiss: () -> Unit,
) {
  val canOpen = access || link.allowed()
  val action = stringResource(if (canOpen) R.string.batch_start else R.string.permission_grant)
  val pin = link in links.pinned
  val bookmark = link.category == null && link.key.startsWith('/')
  val context = LocalContext.current
  val path = when {
    !access || launch == null -> null
    link.category == Downloads -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
    bookmark -> link.key
    else -> null
  }
  val recent by produceState<List<FileEntry>>(emptyList(), path) {
    if (path != null) value = withContext(Dispatchers.IO) {
      try {
        FileRepository(context).listDirectory(path).filterNot { it.isDirectory }
          .sortedByDescending { it.lastModified }.take(3)
      } catch (_: IOException) {
        emptyList()
      } catch (_: SecurityException) {
        emptyList()
      }
    }
  }
  var preview by remember { mutableStateOf<String?>(null) }
  var closing by remember { mutableStateOf(false) }
  var drag by remember { mutableFloatStateOf(0f) }
  val amount = remember { Animatable(if (motion) 1f else 0f) }
  LaunchedEffect(closing, motion) {
    if (motion) amount.animateTo(if (closing) 1f else 0f, tween(if (closing) 205 else 260))
    else amount.snapTo(0f)
    if (closing) dismiss()
  }
  fun run(callback: () -> Unit) {
    dismiss()
    callback()
  }
  val panel = @Composable {
    Column(Modifier.widthIn(max = 222.dp).fillMaxWidth()
      .clickable(role = Role.Button, onClickLabel = action) { run(link.open) }
      .background(Brush.verticalGradient(listOf(Color.White, Color(0xffa4adb6), Color(0xff373b41), Color(0xffe6edf8))),
        RoundedCornerShape(13.dp)).padding(4.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xff080b10))
      .padding(3.dp).clip(RoundedCornerShape(7.dp)).background(Brush.horizontalGradient(listOf(Color(0xff0f141b), link.tone()))),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.fillMaxWidth().aspectRatio(1.72f).clipToBounds(), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(link.tone(), Color.Black))))
        Image(painterResource(link.icon()), null, Modifier.fillMaxHeight(.60f).aspectRatio(1f)
          .graphicsLayer { translationY = -size.height * .15f }.shadow(4.dp, CircleShape))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Transparent, .63f to Color.Transparent,
          .88f to Color(0x94000000), 1f to Color(0xff161926))))
        Text(action, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
          .widthIn(min = 88.dp).background(azure, CircleShape)
          .border(.8.dp, Color(0xc8cffaff), CircleShape).padding(horizontal = 16.dp, vertical = 2.dp),
          style = MaterialTheme.typography.titleMedium.copy(shadow = relief), color = Color.White, textAlign = TextAlign.Center)
      }
    }
  }
  val items = @Composable {
    Column(Modifier.widthIn(max = 430.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      if (!canOpen) Text(stringResource(R.string.permission_body), textAlign = TextAlign.Center, color = Color.White)
      else {
        val detail = link.summary(stats)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyLarge,
          textAlign = TextAlign.Center, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (link.category == InternalStorage || link.category == StorageAnalysis) {
          Capacity(stats, access, { run(entries.first().open) }, Modifier.widthIn(max = 226.dp))
        }
        if (recent.isNotEmpty()) {
          for (file in recent) Row(Modifier.fillMaxWidth().background(Color(0x30000000))
            .clickable(onClickLabel = stringResource(R.string.quick_look)) { preview = file.path }.padding(7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Thumbnail(file, Modifier.size(42.dp))
            Text(file.name, Modifier.weight(1f), color = Color.White,
              maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
            Text(formatSize(file.sizeBytes), color = Color.White, style = MaterialTheme.typography.labelSmall)
          }
        } else {
          val related = when (link.category) {
            InternalStorage -> listOf(StorageAnalysis, Downloads)
            Images, Audio, Video -> listOf(Images, Audio, Video)
            Remote -> listOf(Providers, Downloads)
            Providers -> listOf(Remote, Downloads)
            else -> listOf(InternalStorage, Downloads, NewFiles)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (other in related.mapNotNull { item -> entries.find { it.category == item && it.key != link.key } }.take(2)) {
              Column(Modifier.weight(1f).background(Color.Black.copy(.35f)).border(1.dp, Color.White.copy(.46f))
                .clickable(role = Role.Button) { run(other.open) }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Orb(other, 38.dp)
                Text(other.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge,
                  textAlign = TextAlign.Center, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
        if (bookmark) Text(stringResource(R.string.action_remove_bookmark), Modifier.clickable(role = Role.Button) {
          dismiss()
          remove(link.key)
        }.padding(15.dp), color = Color.White)
      }
    }
  }
  com.local.filemanager.ui.theme.BackHandler { closing = true }
  Box(Modifier.fillMaxSize().pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
  }.semantics { isTraversalGroup = true }, contentAlignment = Alignment.TopCenter) {
    Box(Modifier.fillMaxSize()) {
      Tide(motion)
      Box(Modifier.fillMaxWidth().safeDrawingPadding()) { Status(stats, link, false) { closing = true } }
    }
    BoxWithConstraints(Modifier.widthIn(max = 1050.dp).fillMaxSize().safeDrawingPadding().padding(top = 34.dp, start = 19.dp, end = 19.dp).clipToBounds(),
      contentAlignment = Alignment.Center) {
      val landscape = maxWidth >= 540.dp && maxWidth > maxHeight
      Column(Modifier.fillMaxSize().graphicsLayer {
        val value = amount.value
        val turn = if (motion) drag else 0f
        translationX = size.width * ((if (closing) -value else value) - turn * .18f)
        translationY = size.height * (if (closing) value * .6f else turn * .1f)
        alpha = (1f - value * .9f).coerceIn(0f, 1f)
      }.corner { if (motion) drag + (if (closing) amount.value else 0f) else 0f }
        .background(Brush.verticalGradient(listOf(Color(0xFF050713), link.tone(), Color(0xFF070c15))))
        .semantics { paneTitle = link.title }, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().absolutePadding(left = 16.dp, right = 67.dp).heightIn(min = 60.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(link.title, Modifier.weight(1f).semantics { heading() }, color = Color.White,
            style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
          val tab = Modifier.align(Alignment.Top).size(48.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFFA8BDDB), Color.White)), RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
          if (access && link.category != InternalStorage) Icon(if (pin) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            stringResource(if (pin) R.string.home_unpin else R.string.home_pin, link.title),
            tab.clickable(role = Role.Button) {
              val layout = links.layout
              links.save(layout.copy(pins = if (pin) layout.pins - link.key else layout.pins + link.key))
            }.padding(11.dp), tint = Color(0xFF005AA4))
          if (access) Icon(Icons.Rounded.Search, stringResource(R.string.storage_search),
            tab.clickable(role = Role.Button) { run(search) }.padding(10.dp), tint = Color(0xFF005AA4))
        }
        val body = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 7.dp)
        if (landscape && canOpen && recent.isEmpty()) {
          val related = entries.filter { it.key != link.key && it.category in listOf(InternalStorage, Downloads, NewFiles, StorageAnalysis) }.take(2)
          Row(body, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            for (i in 0..2) {
              if (i == 1) Column(Modifier.widthIn(max = 234.dp).weight(1.35f), horizontalAlignment = Alignment.CenterHorizontally) {
                panel()
                val subtitle = link.summary(stats)
                if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(7.dp), color = Color.White,
                  textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                  overflow = TextOverflow.Ellipsis)
              } else {
                val other = related.getOrNull(i / 2)
                Box(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                  if (other != null) Column(Modifier.widthIn(max = 152.dp).fillMaxWidth()
                    .background(Color.Black.copy(.35f)).border(.7.dp, Color.White.copy(.65f))
                    .clickable(role = Role.Button) { run(other.open) }.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(other.title, color = Color.White, textAlign = TextAlign.Center,
                      style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Orb(other, 50.dp)
                  }
                }
              }
            }
          }
        } else Column(body, verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
          horizontalAlignment = Alignment.CenterHorizontally) {
          panel()
          items()
        }
      }
      val close = stringResource(R.string.properties_close)
      val travel = with(LocalDensity.current) { minOf(maxWidth, maxHeight).toPx().coerceAtLeast(1f) }
      Box(Modifier.align(AbsoluteAlignment.TopRight).size(62.dp).semantics { contentDescription = close }
        .clickable(role = Role.Button) { closing = true }.pointerInput(travel) {
          detectDragGestures(onDragEnd = { if (drag >= .22f) closing = true else drag = 0f },
            onDragCancel = { drag = 0f }) { change, delta ->
            change.consume()
            drag = (drag + (delta.y - delta.x) / travel).coerceIn(0f, 1f)
          }
        })
    }
  }
  preview?.let { file ->
    if (launch != null) QuickLook(recent, file, { preview = null }, { entry ->
      dismiss()
      launch(entry, recent)
    })
  }
}
