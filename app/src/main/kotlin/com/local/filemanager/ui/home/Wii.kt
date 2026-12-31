package com.local.filemanager.ui.home

import android.os.Environment
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.flex
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

private val sea = Color(0xFF18BCE7)
private val ink = Color(0xFF454E58)
private val channelType = flex(15, 18, 660, 99f, 85f)
private val clockType = flex(30, 34, 610, 98f, 90f).copy(fontFeatureSettings = "tnum")
private const val optionsKey = "Wii/options"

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
  val channels = listOf(storage) + links.pinned + links.categories + links.actions + listOfNotNull(links.analysis) +
    links.folders + links.sections.getValue(R.string.bookmarks) + links.network
  val surface = MaterialTheme.colorScheme.surface
  val dark = surface.luminance() < .5f
  val paper = if (dark) surface else Color(0xFFF5F6F7)
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  com.local.filemanager.ui.theme.gate(selected)
  BackHandler(selected != null) { selected = null }
  BoxWithConstraints(modifier.fillMaxSize().background(paper).windowInsetsPadding(WindowInsets.safeDrawing)
    .raster(if (dark) Color.White.copy(.023f) else Color(0x0C6A7D90)), contentAlignment = Alignment.Center) {
    val fold = LocalFold.current
    val width = minOf(maxWidth, 1200.dp)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val footer = when {
      maxHeight < 385.dp -> 78.dp
      maxHeight < 540.dp -> 90.dp
      else -> 108.dp
    }
    val columns = when {
      width >= 580.dp && (width >= maxHeight || fold?.vertical == true) -> 4
      width >= 485.dp && fold?.vertical != true -> 3
      else -> 2
    }
    val margin = (width * .061f).coerceIn(20.dp, 48.dp)
    val height = maxHeight - footer - 8.dp
    val cell = ((width - margin * 2) / columns / 1.8f).coerceIn(68.dp, 133.dp).coerceAtLeast(57.dp * scale)
    val rows = if (columns == 4 && height >= 202.dp * scale) 3
      else (height / cell).roundToInt().coerceIn(1, 12 / columns)
    val gridHeight = ((width - margin * 2) / columns / 1.28f * rows + 8.dp).coerceAtLeast(60.dp * rows * scale)
    val count = rows * columns
    val pager = rememberPagerState { (channels.size + count - 1) / count }
    com.local.filemanager.ui.theme.ticks { pager.settledPage }
    val scope = rememberCoroutineScope()
    fun turn(index: Int) {
      scope.launch {
        if (motion) pager.animateScrollToPage(index, animationSpec = tween(280)) else pager.scrollToPage(index)
      }
    }
    fun origin(key: String?): TransformOrigin {
      val index = channels.indexOfFirst { it.key == key }
      if (index < 0) return TransformOrigin(if (rtl) .9f else .1f, .94f)
      val x = (index % columns + .5f) / columns
      val y = (index % count / columns + .5f) / rows
      return TransformOrigin(if (rtl) 1f - x else x, y * (height / maxHeight).coerceIn(0f, 1f))
    }
    AnimatedContent(selected, Modifier.fillMaxSize(), transitionSpec = {
      if (!motion) EnterTransition.None togetherWith ExitTransition.None
      else if (targetState != null) {
        (scaleIn(tween(265), .22f, origin(targetState)) + fadeIn(tween(100))) togetherWith fadeOut(tween(155))
      } else {
        fadeIn(tween(205)) togetherWith (scaleOut(tween(205), .22f, origin(initialState)) + fadeOut(tween(180)))
      }
    }, label = "channel") { chosen ->
      val link = if (chosen == optionsKey) options else channels.firstOrNull { it.key == chosen }
      if (link != null) {
        fun close() { selected = null }
        WiiPanel(link, stats, links, access, refreshing, drives, refresh, remove, launch, ::close)
      } else {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
          Box(Modifier.width(width).weight(1f)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 10.dp) { page ->
              Column(Modifier.fillMaxWidth().height(gridHeight).padding(horizontal = margin, vertical = 4.dp)) {
                repeat(rows) { row ->
                  if (fold != null && !fold.vertical && row == rows / 2 && row > 0) Spacer(Modifier.height(fold.gap))
                  Row(Modifier.fillMaxWidth().weight(1f)) {
                    repeat(columns) { col ->
                      if (fold?.vertical == true && col == columns / 2) Spacer(Modifier.width(fold.gap))
                      val channel = channels.getOrNull(page * count + row * columns + col)
                      val slot = Modifier.weight(1f).fillMaxHeight().padding(3.dp)
                      if (channel == null) {
                        Spacer(slot.clip(tv).background(if (dark) Color(0xFF222A30) else Color(0xFFDBDEE1))
                          .border(1.dp, Color.Black.copy(.13f), tv).raster(Color.White.copy(.18f)))
                      } else Channel(channel, disk.usedPercent, slot) { selected = channel.key }
                    }
                  }
                }
              }
            }
            val page = pager.currentPage
            if (page > 0) WiiArrow(false, Modifier.align(Alignment.CenterStart), margin) { turn(page - 1) }
            if (page < pager.pageCount - 1) WiiArrow(true, Modifier.align(Alignment.CenterEnd), margin) { turn(page + 1) }
          }
          WiiFooter(footer, dark, pager.currentPage, pager.pageCount, if (access) stats.newFiles.count else 0,
            { selected = optionsKey }, storage.open, search, { open(HomeCategory.NewFiles) })
        }
      }
    }
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = footer))
  }
}

private fun Modifier.raster(color: Color) = drawWithCache {
  val step = 2.dp.toPx().roundToInt().coerceAtLeast(2)
  val lines = mutableListOf<Offset>()
  for (y in 1 until size.height.toInt() step step) {
    lines.add(Offset(0f, y + .5f))
    lines.add(Offset(size.width, y + .5f))
  }
  onDrawBehind { drawPoints(lines, PointMode.Lines, color, 1f) }
}

private val tv = GenericShape { size, _ ->
  val w = size.width
  val h = size.height
  val r = minOf(w * .12f, h * .19f)
  moveTo(r, h * .018f)
  quadraticTo(w * .5f, -h * .018f, w - r, h * .018f)
  quadraticTo(w * .985f, h * .02f, w * .99f, r)
  quadraticTo(w * 1.01f, h * .5f, w * .99f, h - r)
  quadraticTo(w * .985f, h * .98f, w - r, h * .982f)
  quadraticTo(w * .5f, h * 1.018f, r, h * .982f)
  quadraticTo(w * .015f, h * .98f, w * .01f, h - r)
  quadraticTo(-w * .01f, h * .5f, w * .01f, r)
  quadraticTo(w * .015f, h * .02f, r, h * .018f)
  close()
}

@Composable
private fun Channel(link: HomeLink, used: Int, modifier: Modifier, select: () -> Unit) {
  val input = remember { MutableInteractionSource() }
  val pressed by input.collectIsPressedAsState()
  val hover by input.collectIsHoveredAsState()
  val focused by input.collectIsFocusedAsState()
  val lit = pressed || hover || focused
  val zoom by animateFloatAsState(if (lit) 1.035f else 1f, if (LocalMotion.current) spring(.65f, 720f) else snap())
  val direct = stringResource(R.string.quick_open)
  Box(modifier.graphicsLayer { scaleX = zoom; scaleY = zoom }
    .shadow(if (lit) 6.dp else 2.dp, tv)
    .background(if (lit) sea else Color(0xFF939BA1))
    .combinedClickable(interactionSource = input, indication = null, role = Role.Button,
      onLongClickLabel = direct, onLongClick = link.open, onClick = select)
    .semantics { if (link.detail.isNotBlank()) stateDescription = link.detail }
    .padding(if (lit) 2.5.dp else 1.25.dp).clip(tv)) {
    Broadcast(link, used, Modifier.fillMaxSize(), false)
  }
}

@Composable
private fun WiiArrow(forward: Boolean, modifier: Modifier, margin: Dp, move: () -> Unit) {
  val right = forward != (LocalLayoutDirection.current == LayoutDirection.Rtl)
  val title = stringResource(if (forward) R.string.player_next else R.string.player_previous)
  val input = remember { MutableInteractionSource() }
  val down by input.collectIsPressedAsState()
  val focus by input.collectIsFocusedAsState()
  Box(modifier.size(48.dp, 58.dp).semantics { contentDescription = title }
    .clickable(input, null, role = Role.Button, onClick = move),
    contentAlignment = if (forward) Alignment.CenterEnd else Alignment.CenterStart) {
    Canvas(Modifier.width(margin).height(42.dp).graphicsLayer { scaleX = if (right) 1f else -1f }) {
      val w = size.width.coerceAtMost(30.dp.toPx())
      val h = size.height
      val path = Path().apply {
        moveTo(w * .25f, h * .08f)
        quadraticTo(w * .14f, h * .5f, w * .25f, h * .92f)
        lineTo(w * .88f, h * .5f)
        close()
      }
      drawPath(path, Color(0xFF68909A), style = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
      drawPath(path, Color.White, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
      drawPath(path, Brush.verticalGradient(listOf(Color(0xFF86EEFF), if (down || focus) Color(0xFF016FB8) else sea)))
    }
  }
}

private fun Modifier.wave(dark: Boolean) = drawWithCache {
  val w = size.width
  val h = size.height
  val curve = Path().apply {
    moveTo(0f, .065f * h)
    lineTo(.115f * w, .065f * h)
    cubicTo(.227f * w, .065f * h, .24f * w, .467f * h, .366f * w, .467f * h)
    lineTo(.634f * w, .467f * h)
    cubicTo(.76f * w, .467f * h, .773f * w, .065f * h, .885f * w, .065f * h)
    lineTo(w, .065f * h)
  }
  val body = Path().apply {
    addPath(curve)
    lineTo(w, h)
    lineTo(0f, h)
    close()
  }
  val metal = if (dark) listOf(Color(0xFF49535A), Color(0xFF20262B), Color(0xFF363E44))
    else listOf(Color(0xFFF9FAFB), Color(0xFFD8D9DF), Color(0xFFBEC2CB), Color(0xFFEDEDF0))
  val fill = Brush.verticalGradient(metal)
  onDrawBehind {
    drawPath(body, fill)
    translate(top = 3.dp.toPx()) {
      drawPath(curve, Color.Black.copy(.095f), style = Stroke(5.dp.toPx()))
    }
    drawPath(curve, Color.White.copy(.66f), style = Stroke(4.dp.toPx()))
    drawPath(curve, sea, style = Stroke(1.75.dp.toPx()))
  }
}

private fun Modifier.shell(down: Boolean) = shadow(if (down) 1.dp else 3.dp, CircleShape)
  .background(Brush.verticalGradient(if (down) listOf(Color(0xFFA0E3FC), Color.White)
    else listOf(Color.White, Color(0xFFF2F4F7), Color(0xFFD8DCE2), Color(0xFFB2B7BD))))
  .border(1.dp, Color(0xFF9BA7B2), CircleShape).padding(2.dp)
  .border(if (down) 3.dp else 1.5.dp, if (down) Color(0xFF0489D3) else Color(0xFF53CAE8), CircleShape)

@Composable
private fun WiiKey(
  label: String,
  action: () -> Unit,
  modifier: Modifier,
  content: @Composable () -> Unit,
) {
  val input = remember { MutableInteractionSource() }
  val pressed by input.collectIsPressedAsState()
  val focused by input.collectIsFocusedAsState()
  val hover by input.collectIsHoveredAsState()
  Box(modifier.shell(pressed || focused || hover)
    .clickable(input, null, role = Role.Button, onClick = action)
    .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
    Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) { content() }
  }
}

@Composable
private fun WiiFooter(
  height: Dp, dark: Boolean, page: Int, pages: Int, added: Int,
  options: () -> Unit, storage: () -> Unit, search: () -> Unit, mail: () -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxWidth().height(height).wave(dark), contentAlignment = Alignment.Center) {
    val small = maxWidth < 355.dp || height < 86.dp
    val button = if (small) 51.dp else 63.dp
    val wide = maxWidth >= 306.dp
    val pad = (maxWidth * .032f).coerceIn(5.dp, 44.dp)
    val color = if (dark) Color(0xFFDAE4EB) else ink
    Row(Modifier.fillMaxSize().padding(horizontal = pad).padding(top = height * .1f),
      verticalAlignment = Alignment.CenterVertically) {
      WiiKey(stringResource(R.string.settings), options, Modifier.size(button)) {
        BasicText("Wii", Modifier.padding(4.dp), maxLines = 1, style = clockType.copy(color = ink, letterSpacing = (-1).sp),
          autoSize = TextAutoSize.StepBased(13.sp, if (small) 20.sp else 24.sp, 1.sp))
      }
      if (wide) WiiTool(R.string.cat_internal_storage, storage) {
        Icon(Icons.Rounded.SdStorage, null, Modifier.size(26.dp), tint = color)
      }
      Spacer(Modifier.weight(1f))
      WiiTool(R.string.storage_search, search) {
        Icon(Icons.Rounded.Search, null, Modifier.size(28.dp), tint = color)
      }
      val label = stringResource(R.string.cat_new_files)
      WiiKey(if (added > 0) stringResource(R.string.size_with_count, label, added) else label, mail, Modifier.size(button)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(Icons.Rounded.MailOutline, null, Modifier.size(if (small) 25.dp else 31.dp), tint = ink)
          if (added > 0) BasicText(String.format(LocalConfiguration.current.locales[0], "%d", added),
            Modifier.widthIn(max = 38.dp), maxLines = 1, style = channelType.copy(color = ink, lineHeight = TextUnit.Unspecified),
            autoSize = TextAutoSize.StepBased(8.sp, 12.sp, 1.sp))
        }
      }
    }
    val space = maxWidth - pad * 2 - button * 2 - if (wide) 96.dp else 48.dp
    WiiClock(color, small, Modifier.width(space.coerceIn(48.dp, 260.dp)).fillMaxHeight()
      .offset(x = if (wide) 0.dp else (-24).dp))
    if (pages > 1) {
      val position = stringResource(R.string.viewer_page, page + 1, pages)
      Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
        .semantics { contentDescription = position }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val first = (page - 3).coerceIn(0, (pages - 7).coerceAtLeast(0))
        repeat(pages.coerceAtMost(7)) { n ->
          Spacer(Modifier.size(5.dp).background(if (first + n == page) Color(0xFF008DBB) else color.copy(.36f), CircleShape))
        }
      }
    }
  }
}

@Composable
private fun WiiTool(label: Int, click: () -> Unit, icon: @Composable () -> Unit) {
  val name = stringResource(label)
  Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = click)
    .semantics { contentDescription = name }, contentAlignment = Alignment.Center) { icon() }
}

@Composable
private fun WiiClock(color: Color, small: Boolean, modifier: Modifier) {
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
  val divided = LocalFold.current?.vertical == true
  val width = if (divided) .43f else 1f
  Box(modifier) {
    BasicText(clock, Modifier.fillMaxWidth(width).fillMaxHeight(.43f).wrapContentHeight(), maxLines = 1,
      style = clockType.copy(color = color, lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Center),
      autoSize = TextAutoSize.StepBased(12.sp, if (small) 22.sp else 30.sp, 1.sp))
    BasicText(calendar, Modifier.align(Alignment.BottomEnd).fillMaxWidth(width).fillMaxHeight(.48f)
      .padding(bottom = 9.dp).wrapContentHeight(), maxLines = 1,
      style = channelType.copy(color = color, lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Center),
      autoSize = TextAutoSize.StepBased(11.sp, if (small) 16.sp else 19.sp, 1.sp))
  }
}

@Composable
private fun WiiPanel(
  link: HomeLink,
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  drives: @Composable () -> Unit,
  refresh: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  close: () -> Unit,
) {
  val options = link.key == optionsKey
  val disk = link.category == HomeCategory.InternalStorage
  val missing = disk && !access
  val title = if (missing) stringResource(R.string.permission_title) else link.title
  val text = MaterialTheme.colorScheme.onSurface
  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).semantics { paneTitle = title },
    horizontalAlignment = Alignment.CenterHorizontally) {
    BoxWithConstraints(Modifier.widthIn(max = 820.dp).fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      val wide = maxWidth >= 510.dp && maxWidth > maxHeight
      val banner: @Composable (Modifier) -> Unit = { space ->
        Box(space.padding(8.dp).shadow(4.dp, tv).background(Color(0xFF8F9DA8)).padding(2.dp).clip(tv)) {
          Broadcast(link, stats.storage.usedPercent, Modifier.fillMaxSize(), true)
        }
      }
      val info: @Composable (Modifier) -> Unit = { space ->
        Column(space.padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }, color = text)
          val detail = if (missing) stringResource(R.string.permission_body) else link.detail
          if (detail.isNotBlank()) Text(detail, color = text, textAlign = TextAlign.Center)
          if (options && access) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(stringResource(R.string.home_customize), Modifier.weight(1f), color = text)
              Customize(links)
            }
            Row(Modifier.fillMaxWidth().clickable(enabled = !refreshing, role = Role.Button, onClick = refresh)
              .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(stringResource(if (refreshing) R.string.loading else R.string.refresh),
                Modifier.weight(1f), color = text)
              Icon(Icons.Rounded.Refresh, null, Modifier.size(48.dp).padding(12.dp), tint = text)
            }
          }
          if (disk && access) drives()
          if (link.category == HomeCategory.Downloads && access && launch != null) {
            WiiDownloads { item, files ->
              close()
              launch(item, files)
            }
          }
          if (link.category == null && link.key.startsWith('/')) {
            WiiKey(stringResource(R.string.action_remove_bookmark), { close(); remove(link.key) },
              Modifier.heightIn(min = 48.dp)) {
              Text(stringResource(R.string.action_remove_bookmark), Modifier.padding(horizontal = 18.dp),
                color = ink, textAlign = TextAlign.Center)
            }
          }
        }
      }
      if (wide) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
          banner(Modifier.weight(1f).aspectRatio(1.75f))
          LocalFold.current?.takeIf { it.vertical }?.let { Spacer(Modifier.width(it.gap)) }
          info(Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
      } else {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
          banner(Modifier.fillMaxWidth().aspectRatio(1.75f))
          info(Modifier.fillMaxWidth())
        }
      }
    }
    val action = stringResource(when {
      missing -> R.string.permission_grant
      options -> R.string.settings
      else -> R.string.batch_start
    })
    Row(Modifier.fillMaxWidth().wave(text.luminance() > .5f).padding(horizontal = 12.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      val menu = stringResource(R.string.menu)
      WiiKey(menu, close, Modifier.weight(1f).heightIn(min = 54.dp)) {
        Text(menu, Modifier.padding(8.dp), color = ink, textAlign = TextAlign.Center)
      }
      WiiKey(action, { close(); link.open() }, Modifier.weight(1f).heightIn(min = 54.dp)) {
        Text(action, Modifier.padding(8.dp), color = ink, textAlign = TextAlign.Center)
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

private class Wash(top: Long, bottom: Long, text: Long) {
  val paint = Brush.verticalGradient(listOf(Color(top), Color(bottom)))
  val label = Color(text)
}

private fun wash(category: HomeCategory?) = when (category) {
  HomeCategory.InternalStorage -> Wash(0xFFD9E2EB, 0xFFFFFFFF, 0xFF394657)
  HomeCategory.Downloads -> Wash(0xFF50CBF5, 0xFFEAFAFF, 0xFF00628B)
  HomeCategory.Images -> Wash(0xFFCE8D51, 0xFFFFE6B8, 0xFF693513)
  HomeCategory.Video -> Wash(0xFF263452, 0xFF121828, 0xFFFFFFFF)
  HomeCategory.Audio -> Wash(0xFF9953C6, 0xFF4A257E, 0xFFFFFFFF)
  HomeCategory.Documents -> Wash(0xFF7CD8B1, 0xFFE0FCF1, 0xFF145545)
  HomeCategory.Apps -> Wash(0xFFFFFFFF, 0xFFD4EEFF, 0xFF16568C)
  HomeCategory.NewFiles -> Wash(0xFFFFB23F, 0xFFFFF3AE, 0xFF6C400D)
  HomeCategory.Opened -> Wash(0xFF25899B, 0xFF0A5565, 0xFFFFFFFF)
  HomeCategory.Tags -> Wash(0xFFFFAABB, 0xFFFFF0F6, 0xFF802245)
  HomeCategory.Trash -> Wash(0xFFE9EEF3, 0xFFCDD4DD, 0xFF303A4B)
  HomeCategory.StorageAnalysis -> Wash(0xFF35465B, 0xFF162338, 0xFFFFFFFF)
  HomeCategory.Providers -> Wash(0xFF298EDC, 0xFFDDFAFF, 0xFF124C74)
  HomeCategory.Remote -> Wash(0xFF09417B, 0xFF036DA1, 0xFFFFFFFF)
  null -> Wash(0xFFF0F9FF, 0xFFB7DFEE, 0xFF215278)
}

@Composable
private fun Broadcast(link: HomeLink, used: Int, modifier: Modifier, large: Boolean) {
  val field = remember(link.category) { wash(link.category) }
  Column(modifier.background(field.paint).raster(Color.Black.copy(.046f)).drawWithCache {
    val w = size.width
    val h = size.height
    val reflection = Path().apply {
      lineTo(w, 0f)
      lineTo(w, h * .22f)
      quadraticTo(w * .47f, h * .59f, 0f, h * .38f)
      close()
    }
    val shine = Brush.verticalGradient(listOf(Color.White.copy(.4f), Color.White.copy(.055f)), 0f, h * .46f)
    val lens = Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(.08f)),
      Offset(w * .5f, h * .45f), size.maxDimension * .57f)
    onDrawWithContent {
      drawContent()
      drawRect(lens)
      drawPath(reflection, shine)
    }
  }.padding(top = if (large) 12.dp else 3.dp, bottom = if (large) 12.dp else 5.dp),
    horizontalAlignment = Alignment.CenterHorizontally) {
    val area = Modifier.fillMaxWidth().weight(1f)
    if (link.key == optionsKey) {
      Box(area, contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Settings, null, Modifier.fillMaxHeight(.8f).aspectRatio(1f), tint = Color(0xFF286990))
      }
    } else {
      Canvas(area) {
        val unit = minOf(size.width / 122f, size.height / 66f)
        if (unit <= 0f) return@Canvas
        withTransform({
          translate(size.width / 2f, size.height / 2f)
          scale(unit, unit, Offset.Zero)
        }) {
          when (link.category) {
            HomeCategory.InternalStorage -> disc()
            HomeCategory.Downloads -> download()
            HomeCategory.Images -> photographs()
            HomeCategory.Video -> film()
            HomeCategory.Audio -> melody()
            HomeCategory.Documents -> stationery()
            HomeCategory.Apps -> bubbles()
            HomeCategory.NewFiles -> envelope()
            HomeCategory.Opened -> history()
            HomeCategory.Tags -> labels()
            HomeCategory.Trash -> bin()
            HomeCategory.StorageAnalysis -> gauge(used)
            HomeCategory.Providers -> cloud(0f, 4f, 1.65f)
            HomeCategory.Remote -> globe()
            null -> folder(link.key.startsWith('/'))
          }
        }
      }
    }
    if (!large) BasicText(link.title, Modifier.fillMaxWidth().padding(horizontal = 5.dp), maxLines = 1,
      style = channelType.copy(textAlign = TextAlign.Center, color = field.label),
      autoSize = TextAutoSize.StepBased(12.sp, 15.sp, 1.sp), overflow = TextOverflow.Ellipsis)
  }
}

private fun DrawScope.block(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float = 0f) =
  drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))

private fun DrawScope.base(width: Float) {
  drawOval(Color(0x18728796), Offset(-width, 25f), Size(2 * width, 6f))
  drawOval(Color(0x2152697A), Offset(-width * .72f, 26f), Size(1.44f * width, 4f))
}

private fun DrawScope.disc() {
  base(37f)
  val silver = Color(0xFFF7FBFF)
  val steel = Color(0xFF93A5B6)
  val spectrum = listOf(silver, steel, Color(0xFF75DAF8), Color(0xFFB8F8E2), silver, steel,
    Color(0xFFC9CBD8), silver, steel, Color(0xFFDEA6EA), Color(0xFFFFD1AA), silver, steel, silver)
  drawCircle(Color(0xFF78899B), 28.5f, Offset.Zero)
  drawCircle(Brush.sweepGradient(spectrum, Offset.Zero), 27.5f, Offset.Zero)
  for (r in listOf(14f, 24f, 26f)) drawCircle(Color.White.copy(.54f), r, Offset.Zero, style = Stroke(.7f))
  drawCircle(steel, 10.5f, Offset.Zero)
  drawCircle(silver.copy(.8f), 9.5f, Offset.Zero)
  drawCircle(steel, 5f, Offset.Zero)
  drawCircle(Color(0xFFE7EFF8), 4f, Offset.Zero)
}

private fun DrawScope.cloud(x: Float, y: Float, zoom: Float) {
  translate(x, y) {
    scale(zoom, pivot = Offset.Zero) {
      val shade = Brush.verticalGradient(listOf(Color.White, Color(0xFFD8EEFF)), -18f, 14f)
      drawOval(Color(0x471069A3), Offset(-21f, 8f), Size(42f, 7f))
      drawCircle(shade, 13f, Offset(-3f, -5f))
      drawCircle(shade, 9.5f, Offset(10f, -2f))
      drawRoundRect(shade, Offset(-23f, -6f), Size(46f, 18f), CornerRadius(10f))
    }
  }
}

private fun DrawScope.download() {
  cloud(-44f, 4f, .8f)
  cloud(46f, -12f, .66f)
  for (x in listOf(-17f, -13f, 13f, 17f)) block(x - .7f, -26f, 1.4f, 18f, Color.White.copy(.55f), .7f)
  val arrow = Path().apply {
    moveTo(-8f, -26f); lineTo(8f, -26f); lineTo(8f, -6f)
    lineTo(19f, -6f); lineTo(0f, 14f); lineTo(-19f, -6f); lineTo(-8f, -6f)
    close()
  }
  drawPath(arrow, Color.White, style = Stroke(3f, join = StrokeJoin.Round))
  drawPath(arrow, Brush.verticalGradient(listOf(Color(0xFF1BA6F0), Color(0xFF0657AB)), -26f, 14f))
  block(-27f, 17f, 54f, 9f, Color(0xFF11699E), 3f)
  block(-27f, 15f, 54f, 6f, Color.White, 3f)
}

private fun DrawScope.photographs() {
  for (i in 0..180) {
    val x = ((i * 43) % 161) - 80f
    val y = ((i * i * 7 + 11 * i) % 61) - 30f
    drawCircle(if (i % 3 == 0) Color(0x337A3814) else Color(0x3DFFE8AD), .8f, Offset(x, y))
  }
  fun card(x: Float, tilt: Float, sky: Color, hill: Color) {
    translate(x, 0f) {
      rotate(tilt, Offset.Zero) {
        block(-25f, -20f, 52f, 46f, Color(0x50482D13), 1f)
        block(-26f, -22f, 52f, 46f, Color.White, 1f)
        block(-23f, -19f, 46f, 34f, sky)
        drawCircle(Color(0xFFFFED8C), 6f, Offset(9f, -9f))
        clipRect(-23f, -19f, 23f, 15f) {
          drawCircle(hill, 33f, Offset(-14f, 30f))
          drawCircle(Color(0xFF428159), 30f, Offset(19f, 32f))
        }
      }
    }
  }
  card(-16f, -15f, Color(0xFFF2A25C), Color(0xFF9E694F))
  card(13f, 9f, Color(0xFF55BFF6), Color(0xFFA3D95D))
}

private fun DrawScope.film() {
  rotate(-8f, Offset.Zero) {
    block(-104f, -20f, 208f, 40f, Color(0xFF050C19))
    for (i in -13..13) {
      for (y in listOf(-18f, 14f)) block(i * 8f, y, 5f, 4f, Color(0xFFB8CFE7), 1f)
    }
    for (i in -2..2) {
      val frame = Brush.linearGradient(listOf(Color(0xFF4075AB), Color(0xFF894C89), Color(0xFFFFA55D)),
        Offset(i * 40f - 18f, -12f), Offset(i * 40f + 18f, 12f))
      drawRoundRect(frame, Offset(i * 40f - 18f, -12f), Size(36f, 24f), CornerRadius(2f))
    }
  }
  drawCircle(Color(0xFF141E32), 23f, Offset.Zero)
  drawCircle(Color.White, 22f, Offset.Zero, style = Stroke(2f))
  drawPath(Path().apply { moveTo(-6f, -12f); lineTo(13f, 0f); lineTo(-6f, 12f); close() }, Color.White)
}

private fun DrawScope.melody() {
  for (i in 0..4) {
    val d = i * 4f
    drawPath(Path().apply {
      moveTo(-100f, -8f + d)
      cubicTo(-24f, -48f + d, 25f, 54f + d, 100f, -25f + d)
    }, Color(0x77FFC5FF), style = Stroke(1.1f))
  }
  for (p in listOf(Offset(-38f, 19f), Offset(46f, -18f), Offset(29f, 18f))) {
    drawCircle(Color.White.copy(.4f), 3.2f, p)
    drawCircle(Color.White, 1.6f, p)
  }
  rotate(-10f, Offset.Zero) {
    block(-12f, -21f, 32f, 10f, Color.White, 2f)
    for (x in listOf(-12f, 16f)) {
      block(x, -19f, 4f, 35f, Color.White, 1f)
      drawOval(Color.White, Offset(x - 15f, 10f), Size(19f, 14f))
    }
  }
}

private fun DrawScope.stationery() {
  base(28f)
  rotate(-8f, Offset.Zero) {
    block(-23f, -24f, 44f, 53f, Color(0xFF429C96), 3f)
    block(-20f, -27f, 44f, 53f, Color.White, 3f)
    for (i in 0..5) {
      block(-23f, i * 8f - 21f, 7f, 3f, Color(0xFF276277), 1.5f)
      block(-9f, i * 7f - 16f, if (i == 5) 16f else 25f, 2f, Color(0xFF94C5D5), 1f)
    }
  }
  rotate(37f, Offset(29f, -1f)) {
    block(25f, -25f, 8f, 43f, Color(0xFFFFB121), 2f)
    block(25f, -25f, 8f, 6f, Color(0xFFE65A53), 2f)
    drawPath(Path().apply { moveTo(25f, 18f); lineTo(33f, 18f); lineTo(29f, 27f); close() }, Color(0xFF6C4531))
  }
}

private fun DrawScope.bubbles() {
  val colors = listOf(0xFFE54B49, 0xFFFFA310, 0xFF2DB86A, 0xFF16B4D7, 0xFF6367D6, 0xFFCB58C8)
  colors.forEachIndexed { i, tone ->
    val x = (i % 3 - 1) * 28f
    val y = if (i < 3) -13f else 13f
    block(x - 11.5f, y - 10f, 23f, 23f, Color(0x3856738B), 6f)
    block(x - 11.5f, y - 11.5f, 23f, 23f, Color(tone), 6f)
    block(x - 9f, y - 9.5f, 18f, 8f, Color.White.copy(.34f), 4f)
  }
}

private fun DrawScope.envelope() {
  base(34f)
  rotate(-8f, Offset.Zero) {
    block(-32f, -18f, 64f, 42f, Color(0xFFB36B25), 3f)
    block(-32f, -20f, 64f, 42f, Color(0xFFE9F7FF), 3f)
    drawPath(Path().apply {
      moveTo(-31f, -19f); lineTo(31f, -19f); lineTo(0f, 7f); close()
    }, Color(0xFF80B2CE))
    drawPath(Path().apply {
      moveTo(-31f, -20f); lineTo(31f, -20f); lineTo(0f, 4f); close()
    }, Color.White)
    drawCircle(Color(0xFFCC4939), 8f, Offset(0f, 5f))
    drawCircle(Color(0xFFFB7160), 5f, Offset(0f, 4f))
  }
}

private fun DrawScope.history() {
  drawCircle(Color(0xFF123E54), 27f, Offset(0f, 2f))
  drawCircle(Color.White, 27f, Offset.Zero)
  for (i in 0..11) rotate(i * 30f, Offset.Zero) {
    block(-1f, -24f, 2f, 4f, Color(0xFF67ABB4), 1f)
  }
  drawLine(ink, Offset(-11f, -7f), Offset.Zero, 3f, StrokeCap.Round)
  drawLine(ink, Offset.Zero, Offset(12f, -12f), 3f, StrokeCap.Round)
  drawCircle(Color(0xFF21C6DE), 3f, Offset.Zero)
}

private fun DrawScope.labels() {
  val tag = Path().apply {
    moveTo(-27f, -14f); lineTo(13f, -14f); lineTo(28f, 0f)
    lineTo(13f, 14f); lineTo(-27f, 14f); close()
  }
  for ((i, c) in listOf(0xFF7763B9, 0xFFE74975, 0xFFFFB31F).withIndex()) {
    translate((i - 1) * 12f, (i - 1) * 3f) {
      rotate((i - 1) * 35f, Offset.Zero) {
        drawPath(tag, Color.White, style = Stroke(3f, join = StrokeJoin.Round))
        drawPath(tag, Color(c))
        drawCircle(Color.White, 4f, Offset(15f, 0f))
      }
    }
  }
}

private fun DrawScope.bin() {
  base(24f)
  val metal = Brush.horizontalGradient(listOf(Color(0xFF7F99AD), Color.White, Color(0xFF66819A)), -24f, 24f)
  drawPath(Path().apply {
    moveTo(-21f, -14f); lineTo(21f, -14f); lineTo(17f, 26f); lineTo(-17f, 26f); close()
  }, metal)
  for (i in -2..2) drawLine(Color(0x7A4F6A87), Offset(i * 7f, -9f), Offset(i * 6f, 21f), 2f, StrokeCap.Round)
  rotate(-10f, Offset(-24f, -16f)) {
    block(-7f, -28f, 14f, 8f, Color(0xFF5F7B92), 3f)
    drawRoundRect(metal, Offset(-25f, -24f), Size(50f, 7f), CornerRadius(3f))
  }
}

private fun DrawScope.gauge(percent: Int) {
  val colors = listOf(Color(0xFF55D4F4), Color(0xFF4EF3B0))
  drawCircle(Color(0xFF51677B), 22f, Offset.Zero, style = Stroke(10f))
  drawArc(Brush.horizontalGradient(colors, -27f, 27f), -90f, percent.coerceIn(0, 100) * 3.6f,
    false, Offset(-22f, -22f), Size(44f, 44f), style = Stroke(10f))
}

private fun DrawScope.globe() {
  val lines = Color(0xFFBCFAFF)
  drawCircle(Color(0xFF1570B7), 27f, Offset.Zero)
  drawCircle(lines, 27f, Offset.Zero, style = Stroke(1.6f))
  drawOval(lines, Offset(-13f, -27f), Size(26f, 54f), style = Stroke(1.5f))
  block(-.75f, -27f, 1.5f, 54f, lines)
  for (i in -1..1) block(-23f, i * 13f - .75f, 46f, 1.5f, lines)
  rotate(-21f, Offset.Zero) {
    drawArc(Color.White, -36f, 218f, false, Offset(-45f, -13f), Size(90f, 26f), style = Stroke(2.5f))
    drawCircle(Color.White, 4f, Offset(41f, -6f))
  }
}

private fun DrawScope.folder(bookmark: Boolean) {
  base(34f)
  val back = if (bookmark) Color(0xFFCC8924) else Color(0xFF027CBB)
  val front = if (bookmark) Color(0xFFFFCB49) else Color(0xFF44C8FF)
  block(-31f, -24f, 26f, 15f, back, 4f)
  block(-31f, -18f, 62f, 42f, back, 4f)
  block(-27f, -13f, 54f, 32f, Color.White, 3f)
  block(-32f, -8f, 64f, 33f, front, 4f)
  if (bookmark) {
    drawPath(Path().apply {
      moveTo(10f, -8f); lineTo(22f, -8f); lineTo(22f, 12f)
      lineTo(16f, 7f); lineTo(10f, 12f); close()
    }, Color(0xFFCB4F3B))
  } else {
    drawCircle(Color.White, 8f, Offset(-2f, 5f), style = Stroke(3f))
    drawLine(Color.White, Offset(4f, 11f), Offset(11f, 18f), 3f, StrokeCap.Round)
  }
}
