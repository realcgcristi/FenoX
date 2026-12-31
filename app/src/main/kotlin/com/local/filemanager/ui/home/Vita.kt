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
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.local.filemanager.ui.theme.DialogBars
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
  0f to Color(0xFF020C57), .24f to Color(0xFF0D3FCC), .58f to Color(0xFF1178EE),
  .86f to Color(0xFF14ACF5), 1f to Color(0xFF0051CA),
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
      scaleX = 1.25f
      translationX = size.width * .12f * (shift?.value ?: 0f)
    }.drawWithCache {
      val w = size.width
      val h = size.height
      val mist = Brush.radialGradient(listOf(Color(0x8EC5FFFF), Color(0x8037CFFF), Color.Transparent),
        Offset(w * .47f, h * .76f), h * .52f)
      val wave = Path().apply {
        moveTo(-.1f * w, h * .75f)
        cubicTo(w * .14f, h * .55f, w * .32f, h * .86f, w * .62f, h * .73f)
        cubicTo(w * .83f, h * .64f, w * .91f, h * .64f, 1.1f * w, h * .7f)
      }
      val froth = Brush.horizontalGradient(listOf(Color(0xFF75DFFF), Color.White, Color(0xFFB2F7FF)))
      onDrawBehind {
        drawRect(mist)
        for (i in 12 downTo 1) drawPath(wave, froth, alpha = .08f, style = Stroke(h * .02f * i))
      }
    })
  }
}

private class Badge(val art: ImageVector, light: Long, dark: Long) {
  val tint = Color(light)
  val shade = Color(dark)
}

private fun HomeLink.badge() = when (category) {
  InternalStorage -> Badge(Icons.Rounded.Storage, 0xFFC9E4FF, 0xFF1E385F)
  Downloads -> Badge(Icons.Rounded.Download, 0xFFAAEF29, 0xFF168438)
  Images -> Badge(Icons.Rounded.Image, 0xFFFFDE4C, 0xFFE05B00)
  Audio -> Badge(Icons.Rounded.Headphones, 0xFFFF5484, 0xFFB2002A)
  Video -> Badge(Icons.Rounded.VideoLibrary, 0xFFDB80FF, 0xFF520BA3)
  Documents -> Badge(Icons.Rounded.Description, 0xFF56DBFC, 0xFF0054A0)
  Apps -> Badge(Icons.Rounded.Apps, 0xFF9085FF, 0xFF122589)
  StorageAnalysis -> Badge(Icons.Rounded.PieChart, 0xFF1AE9DF, 0xFF007369)
  NewFiles -> Badge(Icons.Rounded.NewReleases, 0xFFFFBA34, 0xFFE62713)
  Opened -> Badge(Icons.Rounded.History, 0xFFFFCE6B, 0xFFA53702)
  Trash -> Badge(Icons.Rounded.Delete, 0xFFAAC6D7, 0xFF314355)
  Tags -> Badge(Icons.Rounded.Sell, 0xFFFF7BD3, 0xFFA40062)
  Providers -> Badge(Icons.Rounded.Cloud, 0xFF17ECE4, 0xFF0453A1)
  Remote -> Badge(Icons.Rounded.Lan, 0xFF75CDFA, 0xFF2643C2)
  null -> if (key.startsWith('/')) Badge(Icons.Rounded.Folder, 0xFFFFE25D, 0xFFC87700)
    else Badge(Icons.Rounded.FolderSpecial, 0xFFD9A2FE, 0xFF813ABF)
}

@Composable
private fun Orb(link: HomeLink, diameter: Dp) {
  val badge = remember(link.category, link.key) { link.badge() }
  Box(Modifier.size(diameter).drawWithCache {
    val r = (size.minDimension / 2).coerceAtLeast(1f)
    val core = Brush.radialGradient(
      0f to lerp(badge.tint, Color.White, .38f), .38f to badge.tint, .76f to badge.shade,
      1f to lerp(badge.shade, Color.Black, .32f), center = Offset(r, r * 2f), radius = r * 2f,
    )
    val rim = Brush.radialGradient(.75f to Color.Transparent, .95f to Color(0x48E9FFFF),
      1f to Color(0x83FFFFFF), radius = r)
    val gleam = Brush.verticalGradient(listOf(Color(0xE0FFFFFF), Color(0x56FFFFFF), Color(0x06FFFFFF)), 0f, r)
    val dim = Brush.radialGradient(listOf(Color(0x78000B52), Color.Transparent), Offset(r, r * 1.3f), r * 1.11f)
    onDrawWithContent {
      drawCircle(dim, r * 1.1f, Offset(r, r * 1.3f))
      drawCircle(core, r)
      drawContent()
      drawCircle(rim, r)
      drawOval(gleam, Offset(.23f * r, .03f * r), Size(1.54f * r, .92f * r))
      drawArc(Color.White.copy(.65f), 49f, 82f, false, Offset(.13f * r, .11f * r),
        Size(1.74f * r, 1.8f * r), style = Stroke(r * .025f, cap = StrokeCap.Round))
    }
  }, contentAlignment = Alignment.Center) {
    val symbol = Modifier.size(diameter * .67f)
    when (link.category) {
      Images -> {
        Box(Modifier.size(diameter * .56f, diameter * .46f).rotate(-13f).background(Color.White))
        Icon(badge.art, null, Modifier.rotate(9f).size(diameter * .58f).background(Color.White), tint = Color(0xFF0875D9))
      }
      Documents -> {
        val page = Modifier.size(diameter * .61f)
        Icon(badge.art, null, page.offset(x = diameter * -.09f).rotate(-18f), tint = Color(0xFFB0E8FF))
        Icon(badge.art, null, page.offset(x = diameter * .08f).rotate(8f), tint = Color.White)
      }
      Apps -> {
        val colors = listOf(0xFFF74740, 0xFFFFCB35, 0xFFA8EE43, 0xFF47E4FF)
        for ((i, color) in colors.withIndex()) {
          val x = if (i % 2 == 0) -.153f else .153f
          val y = if (i < 2) -.153f else .153f
          Spacer(Modifier.offset(diameter * x, diameter * y).size(diameter * .27f)
            .background(Brush.verticalGradient(listOf(lerp(Color(color), Color.White, .5f), Color(color))), RoundedCornerShape(26))
            .border(.75.dp, Color.White.copy(.66f), RoundedCornerShape(26)))
        }
      }
      else -> {
        Icon(badge.art, null, symbol.offset(y = diameter * .035f), tint = Color.Black.copy(.35f))
        Icon(badge.art, null, symbol, tint = Color.White)
        if (link.category == Audio) Icon(Icons.Rounded.MusicNote, null,
          Modifier.size(diameter * .34f).offset(y = diameter * .09f), tint = Color(0xFFFFD963))
      }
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
    Text(link.title, Modifier.padding(top = 5.dp).padding(horizontal = 1.dp),
      style = MaterialTheme.typography.labelLarge.copy(shadow = relief, fontSize = 14.sp, lineHeight = 17.sp),
      color = Color.White, textAlign = TextAlign.Center, minLines = labels, maxLines = labels, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Capacity(stats: HomeStats, access: Boolean, click: () -> Unit, modifier: Modifier) {
  val disk = stats.storage
  val title = stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant)
  Row(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = title, onClick = click)
    .padding(horizontal = 11.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.Storage, null, Modifier.size(24.dp), tint = Color.White)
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
  val entries = buildList {
    add(drive)
    if (access) {
      addAll(links.pinned)
      val first = listOf(Downloads, Images, Audio, Video, Documents, Apps).map { it.name }
      if (first.none { it in links.layout.order }) addAll(links.categories.sortedBy { first.indexOf(it.key) })
      else addAll(links.categories)
      links.analysis?.let { add(it) }
      addAll(links.actions)
      addAll(links.folders)
      addAll(links.sections.getValue(R.string.bookmarks))
    } else {
      addAll(links.pinned.filter { it.allowed() })
      addAll(links.categories.filter { it.allowed() })
      addAll(links.actions.filter { it.allowed() })
    }
    addAll(links.network)
  }
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  com.local.filemanager.ui.theme.gate(selected)
  val active = entries.firstOrNull { it.key == selected }
  BoxWithConstraints(modifier.fillMaxSize()) {
    val horizontal = maxWidth >= 540.dp && maxWidth > maxHeight
    Tide(motion)
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
      Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xBC020B26), Color(0x70010926)))),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.app_name), Modifier.weight(1f).padding(start = 16.dp).semantics { heading() },
          color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (horizontal) Capacity(stats, access, drive.open, Modifier.width(202.dp))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
          if (access) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh),
              Modifier.size(48.dp).clickable(enabled = !refreshing, role = Role.Button, onClick = refresh)
                .padding(12.dp).alpha(if (refreshing) .5f else 1f))
            Customize(links)
            Icon(Icons.Rounded.Search, stringResource(R.string.storage_search),
              Modifier.size(48.dp).clickable(role = Role.Button, onClick = search).padding(11.dp))
          }
          Icon(Icons.Rounded.Settings, stringResource(R.string.settings),
            Modifier.size(48.dp).background(azure, RoundedCornerShape(bottomStart = 32.dp))
              .clickable(role = Role.Button, onClick = settings).padding(start = 15.dp, top = 8.dp, end = 9.dp, bottom = 16.dp))
        }
      }
      BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val hinge = LocalFold.current?.takeIf { it.vertical }
        val inset = if (horizontal) 0.dp else 48.dp
        val room = (maxHeight - inset).coerceAtLeast(1.dp)
        val span = (maxWidth - (if (horizontal) 106.dp else 26.dp) - (hinge?.gap ?: 0.dp)).coerceIn(48.dp, 840.dp)
        val wide = span >= 428.dp && maxWidth > maxHeight
        val slots = (span.value / (77 * scale.coerceAtMost(1.7f))).toInt().coerceIn(1, if (wide || hinge != null) 4 else 3)
        val columns = if (hinge == null) slots else (slots / 2).coerceAtLeast(1) * 2
        val slot = (span / columns).coerceAtMost(184.dp)
        val labels = if (wide && slot >= 116.dp) 1 else 2
        val lines = minOf(if (wide) 3 else 4, (room.value / (55 + labels * 17 * scale)).toInt().coerceAtLeast(1))
        val layout = List(lines) { i ->
          if (columns == 1 || hinge != null) columns
          else if ((i % 2 == 0) == wide) columns - 1 else columns
        }
        val count = layout.sum()
        val pages = (entries.size + count - 1) / count
        val pager = rememberPagerState { pages }
        com.local.filemanager.ui.theme.ticks { pager.settledPage }
        val diameter = minOf(slot * .8f, room / lines - (17 * labels * scale + 10).dp).coerceIn(46.dp, 118.dp)
        val settle = if (motion) tween<Float>(240, easing = LinearOutSlowInEasing) else snap<Float>()
        fun go(to: Int) {
          if (to !in 0 until pages) return
          scope.launch { if (motion) pager.animateScrollToPage(to, animationSpec = settle) else pager.scrollToPage(to) }
        }
        VerticalPager(pager, Modifier.fillMaxSize().padding(bottom = inset),
          flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = settle)) { page ->
          Column(Modifier.fillMaxSize().graphicsLayer {
            val offset = if (motion) abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceAtMost(1f) else 0f
            alpha = 1f - .62f * offset
            scaleX = 1f - .12f * offset
            scaleY = scaleX
          }, horizontalAlignment = Alignment.CenterHorizontally) {
            var index = page * count
            for (capacity in layout) {
              val row = entries.subList(minOf(index, entries.size), minOf(index + capacity, entries.size))
              index += capacity
              Row(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val cells = if (hinge == null) row.size else columns
                for (i in 0 until cells) {
                  if (hinge != null && i == columns / 2) Spacer(Modifier.width(hinge.gap))
                  val link = row.getOrNull(i)
                  if (link == null) Spacer(Modifier.width(slot))
                  else Bubble(link, slot, diameter, labels, motion) { selected = link.key }
                }
              }
            }
          }
        }
        if (pages > 1) {
          val current = pager.currentPage.coerceIn(0, pages - 1)
          val amount = minOf(8, pages)
          val first = (current - amount / 2).coerceIn(0, pages - amount)
          Column(Modifier.align(Alignment.CenterStart).padding(start = 5.dp, bottom = inset),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(amount) {
              Spacer(Modifier.size(5.dp).background(Color.White.copy(if (it + first == current) 1f else .38f), CircleShape))
            }
          }
          val controls = @Composable {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.player_previous), Modifier.size(48.dp)
              .clickable(enabled = current > 0, role = Role.Button) { go(current - 1) }.padding(10.dp),
              tint = Color.White.copy(if (current > 0) 1f else .42f))
            val position = stringResource(R.string.viewer_page, current + 1, pages)
            Text("${current + 1} / $pages", Modifier.clearAndSetSemantics { contentDescription = position },
              style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_next), Modifier.size(48.dp)
              .clickable(enabled = current < pages - 1, role = Role.Button) { go(current + 1) }.padding(10.dp),
              tint = Color.White.copy(if (current < pages - 1) 1f else .42f))
          }
          if (horizontal) Column(Modifier.align(Alignment.CenterEnd).width(49.dp)
            .background(Color(0x90003170), RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)),
            horizontalAlignment = Alignment.CenterHorizontally) { controls() }
          else Row(Modifier.align(Alignment.BottomEnd).widthIn(max = maxWidth * .52f)
            .background(Color(0x90003170), RoundedCornerShape(topStart = 24.dp)),
            verticalAlignment = Alignment.CenterVertically) { controls() }
        }
        if (!horizontal) Capacity(stats, access, drive.open, Modifier.align(Alignment.BottomStart)
          .fillMaxWidth(if (pages == 1) 1f else .48f).background(Color(0x90003170), RoundedCornerShape(topEnd = 24.dp)))
      }
      Column(Modifier.heightIn(max = if (horizontal) 72.dp else 116.dp).verticalScroll(rememberScrollState())) { drives() }
    }
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
  }
  if (active != null) Gate(active, entries, links, access, stats, search, remove, launch, motion) { selected = null }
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
  val badge = remember(link.key) { link.badge() }
  val canOpen = access || link.allowed()
  val action = stringResource(if (canOpen) R.string.quick_open else R.string.permission_grant)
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
    Column(Modifier.widthIn(max = 314.dp).fillMaxWidth()
      .clickable(role = Role.Button, onClickLabel = action) { run(link.open) }
      .background(Brush.verticalGradient(listOf(Color.White, Color(0xFF778397), Color.White)), RoundedCornerShape(12.dp))
      .padding(4.dp).clip(RoundedCornerShape(9.dp))
      .background(Brush.radialGradient(listOf(badge.tint, badge.shade, Color(0xFF001024))))
      .padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Orb(link, 94.dp)
      Spacer(Modifier.height(9.dp))
      Text(action, Modifier.widthIn(min = 142.dp).background(azure, CircleShape)
        .border(1.dp, Color(0xAAAEFCFF), CircleShape).padding(horizontal = 16.dp, vertical = 7.dp),
        style = MaterialTheme.typography.titleMedium.copy(shadow = relief), color = Color.White, textAlign = TextAlign.Center)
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
  Dialog({ closing = true }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    BoxWithConstraints(Modifier.widthIn(max = 940.dp).fillMaxSize().safeDrawingPadding().padding(11.dp).clipToBounds(),
      contentAlignment = Alignment.Center) {
      val landscape = maxWidth >= 540.dp && maxWidth > maxHeight
      Column(Modifier.fillMaxSize().graphicsLayer {
        val value = amount.value
        val turn = if (motion) drag else 0f
        translationX = size.width * ((if (closing) -value else value) - turn * .18f)
        translationY = size.height * (if (closing) value * .6f else turn * .1f)
        alpha = (1f - value * .9f).coerceIn(0f, 1f)
      }.corner { if (motion) drag + (if (closing) amount.value else 0f) else 0f }
        .background(Brush.verticalGradient(listOf(Color(0xFF03091A), lerp(Color.Black, badge.shade, .5f), Color(0xFF021336))))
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
        val body = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
        if (landscape) Row(body, horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { panel() }
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { items() }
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
