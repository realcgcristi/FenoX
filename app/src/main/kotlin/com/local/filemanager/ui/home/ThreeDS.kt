package com.local.filemanager.ui.home

import android.animation.ValueAnimator
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.flex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import java.text.SimpleDateFormat
import kotlin.math.roundToInt

private val mint = Color(0xFF00D5AC)
private val caption = flex(24, 29, 650, 100f, 90f)
private val button = flex(19, 23, 620, 103f, 90f)

private fun HomeLink.hue() = when (category) {
  HomeCategory.InternalStorage -> Color(0xFFFFAD17)
  HomeCategory.Downloads -> Color(0xFF00B8CF)
  HomeCategory.Images -> Color(0xFFFF7915)
  HomeCategory.Video -> Color(0xFF8359DD)
  HomeCategory.Audio -> Color(0xFFEF397E)
  HomeCategory.Documents -> Color(0xFF2294EF)
  HomeCategory.Apps -> Color(0xFF78B91B)
  HomeCategory.NewFiles -> Color(0xFFFF514B)
  HomeCategory.Opened -> Color(0xFF39AA98)
  HomeCategory.Tags -> Color(0xFFB660D6)
  HomeCategory.Trash -> Color(0xFF7389A1)
  HomeCategory.Providers -> Color(0xFF2AB6F8)
  HomeCategory.Remote -> Color(0xFF4969CA)
  HomeCategory.StorageAnalysis -> Color(0xFF20BA79)
  null -> if (key.startsWith('/')) Color(0xFFED9F11) else Color(0xFF08BBAA)
}

private fun Modifier.lattice(dark: Boolean, black: Boolean) = drawWithCache {
  val wash = Brush.verticalGradient(when {
    black -> listOf(Color.Black, Color.Black)
    dark -> listOf(Color(0xFF333D48), Color(0xFF1E2430))
    else -> listOf(Color(0xFFF4F6F9), Color(0xFFCFD3DE))
  })
  val step = (size.width / 6.7f).coerceIn(40.dp.toPx(), 79.dp.toPx())
  val square = Size(step * .78f, step * .78f)
  val radius = CornerRadius(step * .12f)
  onDrawBehind {
    drawRect(wash)
    if (!black) {
      for (y in -1..(size.height / step).toInt()) {
        val color = Color.White.copy(if (dark) .043f else .47f - .28f * y.coerceAtLeast(0) * step / size.height.coerceAtLeast(1f))
        for (x in -1..(size.width / step).toInt()) {
          drawRoundRect(color, Offset((x + .42f) * step, (y + .1f) * step), square, radius)
        }
      }
    }
  }
}

@Composable
private fun Status(stats: HomeStats, refreshing: Boolean, dark: Boolean) {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  val now by produceState(System.currentTimeMillis(), context) {
    while (true) {
      value = System.currentTimeMillis()
      delay(60000L - value % 60000L)
    }
  }
  val date = remember(now, locale) {
    val instant = java.util.Date(now)
    val clock = DateFormat.getTimeFormat(context).format(instant)
    SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale).format(instant) + "  " + clock
  }
  val battery = remember(now) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
  }
  val ink = if (dark) Color(0xFFE2E9F2) else Color(0xFF4B5567)
  Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    val pill = RoundedCornerShape(50)
    Row(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF47BDF5), Color(0xFF147BB4))), pill)
      .border(1.dp, Color.White.copy(.65f), pill).padding(horizontal = 8.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.Folder, null, Modifier.size(15.dp), Color.White)
      Text(stringResource(R.string.app_name), Modifier.padding(start = 4.dp), color = Color.White,
        style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
    val space = stats.storage
    val usage = when {
      refreshing -> stringResource(R.string.loading)
      space.totalBytes > 0L -> stringResource(R.string.storage_used_percent, space.usedPercent)
      else -> ""
    }
    Text(usage, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.labelMedium,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(date, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    if (battery != null && battery in 0..100) {
      val percent = java.text.NumberFormat.getPercentInstance(locale).format(battery / 100.0)
      Canvas(Modifier.size(25.dp, 12.dp).semantics { contentDescription = percent }) {
        val w = size.width
        val h = size.height
        drawRoundRect(ink, Offset(0f, .29f * h), Size(.16f * w, .42f * h), CornerRadius(.08f * h))
        drawRoundRect(ink, Offset(w * .08f, 0f), Size(w * .92f, h), CornerRadius(.19f * h))
        drawRoundRect(Color.White, Offset(w * .13f, h * .1f), Size(w * .82f, h * .8f), CornerRadius(.1f * h))
        val fill = if (battery < 16) Color(0xFFFB5147) else Color(0xFF23A8FC)
        for (n in 0..3) drawRect(if (battery > n * 25) fill else Color(0xFFDCE0EA),
          Offset((.76f - .20f * n) * w, .19f * h), Size(.16f * w, .62f * h))
      }
    }
  }
}

private fun Modifier.folder(tint: Color) = drawWithCache {
  val w = size.width
  val h = size.height
  val back = Path().apply {
    moveTo(.04f * w, .15f * h)
    quadraticTo(.04f * w, .065f * h, .11f * w, .065f * h)
    lineTo(.35f * w, .065f * h)
    cubicTo(.42f * w, .065f * h, .41f * w, .16f * h, .49f * w, .16f * h)
    lineTo(.88f * w, .16f * h)
    quadraticTo(.95f * w, .16f * h, .95f * w, .24f * h)
    lineTo(.92f * w, .87f * h)
    quadraticTo(.92f * w, .94f * h, .86f * w, .94f * h)
    lineTo(.12f * w, .94f * h)
    quadraticTo(.055f * w, .94f * h, .055f * w, .87f * h)
    close()
  }
  val front = Path().apply {
    moveTo(.015f * w, .44f * h)
    quadraticTo(.009f * w, .36f * h, .072f * w, .36f * h)
    lineTo(.928f * w, .36f * h)
    quadraticTo(.991f * w, .36f * h, .985f * w, .44f * h)
    lineTo(.949f * w, .871f * h)
    quadraticTo(.942f * w, .948f * h, .877f * w, .948f * h)
    lineTo(.123f * w, .948f * h)
    quadraticTo(.058f * w, .948f * h, .051f * w, .871f * h)
    close()
  }
  val edge = lerp(tint, Color.Black, .26f)
  val shade = Brush.verticalGradient(listOf(tint, edge, lerp(tint, Color.Black, .48f)))
  val sheet = Brush.verticalGradient(listOf(Color.White, Color(0xFFBDCAD6)), h * .22f, h * .41f)
  val polish = Brush.verticalGradient(
    0f to lerp(tint, Color.White, .52f), .37f to lerp(tint, Color.White, .16f),
    .4f to tint, .9f to lerp(tint, Color.White, .08f), 1f to lerp(tint, Color.Black, .14f),
    startY = h * .36f, endY = h * .95f,
  )
  val glint = Brush.linearGradient(listOf(Color.White.copy(.91f), Color.White.copy(.24f)),
    Offset(.4f * w, h * .36f), Offset(.6f * w, h * .93f))
  onDrawBehind {
    drawPath(back, shade)
    drawPath(back, edge, style = Stroke(w * .009f))
    rotate(-6f) {
      drawRoundRect(sheet, Offset(.13f * w, .18f * h), Size(.74f * w, .53f * h), CornerRadius(.03f * w))
    }
    rotate(5f) {
      drawRoundRect(sheet, Offset(.1f * w, .23f * h), Size(.8f * w, .48f * h), CornerRadius(.03f * w))
    }
    drawPath(front, edge, style = Stroke(w * .022f))
    drawPath(front, polish)
    drawPath(front, glint, style = Stroke(w * .011f))
  }
}

@Composable
private fun Banner(entry: HomeLink, stats: HomeStats, access: Boolean, dark: Boolean, motion: Boolean,
  wave: State<Float>, modifier: Modifier) {
  val used = stats.storage
  val items = when (entry.category) {
    HomeCategory.Downloads -> stats.downloads
    HomeCategory.Audio -> stats.audio
    HomeCategory.Images -> stats.images
    HomeCategory.Video -> stats.video
    HomeCategory.Documents -> stats.documents
    HomeCategory.Apps -> stats.apps
    else -> null
  }
  val detail = when {
    items != null && used.totalBytes > 0 -> pluralStringResource(R.plurals.items_count, items.count, items.count) + " · " + entry.detail
    else -> entry.detail
  }
  val tint = entry.hue()
  val permission = !access && entry.category == HomeCategory.InternalStorage
  val ink = if (dark) Color(0xFFF9FBFF) else Color(0xFF334154)
  val label = if (dark) Color(0xFFDCE4EF) else Color(0xFF4A5A6D)
  Column(modifier.padding(horizontal = 12.dp).padding(bottom = 11.dp).semantics(mergeDescendants = true) {
    liveRegion = LiveRegionMode.Polite
  }, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      val turn = remember(entry.key) { Animatable(if (motion) 0f else 1f) }
      LaunchedEffect(turn, motion) {
        if (motion) turn.animateTo(1f, spring(.57f, 280f)) else turn.snapTo(1f)
      }
      Box(Modifier.heightIn(max = 240.dp).aspectRatio(1.3f, matchHeightConstraintsFirst = true)) {
        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.94f).fillMaxHeight(.115f)
          .graphicsLayer { scaleX = 1f - .09f * wave.value }
          .drawWithCache {
            val diameter = size.width.coerceAtLeast(1f)
            val brush = Brush.radialGradient(listOf(Color.Black.copy(.29f), Color.Transparent), radius = diameter / 2)
            onDrawBehind {
              scale(1f, size.height / diameter) { drawCircle(brush, diameter / 2) }
            }
          })
        Box(Modifier.align(Alignment.Center).fillMaxHeight(.84f).aspectRatio(1.32f)
          .graphicsLayer {
            val drift = wave.value
            scaleX = .74f + .26f * turn.value
            scaleY = scaleX
            translationY = -size.height * (.036f + .033f * drift)
            cameraDistance = 11f * density
            rotationY = -9f + 15f * drift + 70f * (turn.value - 1f)
            rotationZ = -2f + 1.6f * drift
            rotationX = -6f
          }.folder(tint), contentAlignment = Alignment.Center) {
          val symbol = if (access && entry.category == HomeCategory.InternalStorage) Icons.Rounded.Storage else entry.icon
          val glyph = Modifier.fillMaxHeight(.46f).aspectRatio(1f)
          Icon(symbol, null, glyph.graphicsLayer { translationY = size.height * .365f }, Color.Black.copy(.21f))
          Icon(symbol, null, glyph.graphicsLayer { translationY = size.height * .335f }, Color.White)
        }
      }
    }
    Text(entry.title, style = caption, color = ink, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
      textAlign = TextAlign.Center)
    if (detail.isNotEmpty()) Text(detail, color = label, style = MaterialTheme.typography.bodyMedium,
      maxLines = if (permission) 3 else 1, textAlign = TextAlign.Center, overflow = TextOverflow.MiddleEllipsis)
  }
}

private fun Modifier.badge(tint: Color, dark: Boolean) = drawWithCache {
  val d = size.minDimension
  val frame = if (dark) Color(0xFF84909F) else Color.White
  val base = if (dark) Color(0xFF394452) else Color(0xFFDCE1EA)
  val outer = Brush.verticalGradient(listOf(frame, lerp(frame, base, .35f), base))
  val gloss = Brush.verticalGradient(
    0f to lerp(tint, Color.White, .46f), .48f to lerp(tint, Color.White, .19f),
    .49f to tint, 1f to lerp(tint, Color.Black, .13f),
  )
  val rim = CornerRadius(d * .19f)
  val inset = Offset(d * .085f, d * .085f)
  val icon = Size(d * .83f, d * .83f)
  val radius = CornerRadius(d * .115f)
  onDrawBehind {
    drawRoundRect(Color.Black.copy(.21f), Offset(0f, .036f * d), size, rim)
    drawRoundRect(outer, cornerRadius = rim)
    drawRoundRect(Color.White.copy(.66f), cornerRadius = rim, style = Stroke(d * .017f))
    drawRoundRect(gloss, inset, icon, radius)
    drawRoundRect(Color.Black.copy(.13f), inset, icon, radius, style = Stroke(d * .014f))
    drawLine(Color.White.copy(.62f), Offset(.22f * d, .107f * d), Offset(.78f * d, .107f * d),
      strokeWidth = .023f * d, cap = StrokeCap.Round)
  }
}

private fun Modifier.brackets() = drawWithCache {
  val d = size.minDimension
  val inset = .049f * d
  val span = .227f * d
  val corner = Path().apply {
    moveTo(inset, span)
    lineTo(inset, .117f * d)
    quadraticTo(inset, inset, .117f * d, inset)
    lineTo(span, inset)
  }
  val halo = Stroke(.089f * d, cap = StrokeCap.Round)
  val line = Stroke(.058f * d, cap = StrokeCap.Round)
  onDrawBehind {
    repeat(4) {
      rotate(it * 90f) {
        drawPath(corner, Color(0xCCEFFEF8), style = halo)
        drawPath(corner, mint, style = line)
      }
    }
  }
}

@Composable
private fun Tile(link: HomeLink, active: Boolean, dark: Boolean, wave: State<Float>, choose: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val open = stringResource(R.string.quick_open)
  val label = if (active) open else stringResource(R.string.select_item)
  Box(Modifier.fillMaxSize().semantics {
    contentDescription = link.title
    selected = active
    if (link.detail.isNotBlank()) stateDescription = link.detail
  }.onFocusChanged { if (it.isFocused) choose() }
    .combinedClickable(source, null, role = Role.Button, onClickLabel = label,
      onLongClickLabel = open, onLongClick = link.open, onClick = if (active) link.open else choose),
    contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxSize(if (down) .7f else .77f).aspectRatio(1f)
      .shadow(3.dp, RoundedCornerShape(19), clip = false).badge(link.hue(), dark),
      contentAlignment = Alignment.Center) {
      val icon = Modifier.fillMaxSize(.63f)
      Icon(link.icon, null, icon.graphicsLayer { translationY = size.height * .046f }, Color.Black.copy(.24f))
      Icon(link.icon, null, icon, Color.White)
    }
    if (active) Spacer(Modifier.fillMaxSize().aspectRatio(1f).graphicsLayer {
      scaleX = .99f + wave.value * .025f
      scaleY = scaleX
    }.brackets())
  }
}

@Composable
private fun ShelfGrid(
  links: List<HomeLink>, index: Int, columns: Int, dark: Boolean, motion: Boolean, wave: State<Float>,
  choose: (HomeLink) -> Unit, modifier: Modifier,
) {
  val grid = rememberLazyGridState()
  val current by rememberUpdatedState(index)
  val pick by rememberUpdatedState(choose)
  val entries by rememberUpdatedState(links)
  BoxWithConstraints(modifier.padding(horizontal = 7.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center) {
    val width = (maxWidth / columns).coerceAtLeast(1.dp)
    val pixels = with(LocalDensity.current) { width.roundToPx().coerceAtLeast(1) }
    val limit = minOf((links.size + columns - 1) / columns, (maxHeight / 48.dp).toInt()).coerceIn(1, 6)
    val rows = (maxHeight / width).roundToInt().coerceIn(1, limit)
    val height = minOf(width, maxHeight / rows)
    val count = (links.size + rows - 1) / rows
    fun leading() = grid.firstVisibleItemIndex / rows + (grid.firstVisibleItemScrollOffset + pixels / 2) / pixels
    LaunchedEffect(index, columns, rows, pixels) {
      val first = leading()
      val target = (index / rows).let { col ->
        when {
          col < first -> col
          col >= first + columns -> col - columns + 1
          else -> return@LaunchedEffect
        }
      }
      if (motion) grid.animateScrollToItem(target * rows) else grid.scrollToItem(target * rows)
    }
    LaunchedEffect(grid, rows, columns, pixels) {
      snapshotFlow { grid.isScrollInProgress }.drop(1).collect { moving ->
        if (moving) return@collect
        val first = leading()
        val col = (current / rows).coerceIn(first, first + columns - 1)
        val next = (col * rows + current % rows).coerceAtMost(entries.lastIndex)
        if (current != next) pick(entries[next])
      }
    }
    LazyHorizontalGrid(GridCells.Fixed(rows), state = grid, horizontalArrangement = Arrangement.Center,
      modifier = Modifier.fillMaxWidth().height(height * rows),
      flingBehavior = rememberSnapFlingBehavior(grid, SnapPosition.Start)) {
      items(links.size, key = { links[it].key }) { i ->
        val entry = links[i]
        Box(Modifier.width(width), contentAlignment = Alignment.Center) {
          Box(Modifier.size(height)) {
            Tile(entry, i == index, dark, wave) { choose(entry) }
          }
        }
      }
    }
    if (count > columns) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.65f).height(3.dp)
      .drawBehind {
        val x = grid.firstVisibleItemIndex / rows + grid.firstVisibleItemScrollOffset / width.toPx()
        val segment = size.width / count
        val start = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) x else count - columns - x
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(Color.Gray.copy(.32f), cornerRadius = radius)
        drawRoundRect(if (dark) mint else Color(0xFF399E9E), Offset(segment * start, 0f),
          Size(segment * columns, size.height), radius)
      })
  }
}

private fun Modifier.pearl(dark: Boolean, pressed: Boolean = false): Modifier {
  val colors = if (dark) listOf(Color(0xFF606B79), Color(0xFF474F5B), Color(0xFF343E49), Color(0xFF465261))
  else listOf(Color.White, Color(0xFFF9FAFC), Color(0xFFE2E6ED), Color(0xFFF6F8FD))
  return background(Brush.verticalGradient(if (pressed) colors.reversed() else colors))
    .border(1.dp, if (dark) Color(0xFF202632) else Color(0xFFBEC5D0))
}

@Composable
private fun Key(image: ImageVector, label: Int, ink: Color, enabled: Boolean, click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Box(Modifier.size(48.dp).then(if (focused) Modifier.border(2.dp, mint) else Modifier)
    .clickable(source, null, enabled, role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
    val size = Modifier.size(if (down) 23.dp else 27.dp)
    Icon(image, null, size.offset(y = 1.dp), if (enabled) Color.Black.copy(.21f) else Color.Transparent)
    Icon(image, stringResource(label), size, if (enabled) ink else ink.copy(.31f))
  }
}

@Composable
private fun Dock(
  links: Shortcuts, access: Boolean, refreshing: Boolean, dark: Boolean, columns: Int, max: Int,
  resize: (Int) -> Unit, settings: () -> Unit, search: () -> Unit, refresh: () -> Unit,
) {
  val ink = if (dark) Color(0xFFBADAFF) else Color(0xFF5A7CA9)
  val count = stringResource(R.string.media_grid_columns, columns)
  BoxWithConstraints(Modifier.fillMaxWidth().pearl(dark), contentAlignment = Alignment.Center) {
    val scroll = if (maxWidth < 288.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier
    Row(Modifier.widthIn(max = 510.dp).fillMaxWidth().then(scroll),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
      Key(Icons.Rounded.Settings, R.string.settings, ink, true, settings)
      if (access) {
        CompositionLocalProvider(LocalContentColor provides if (dark) Color(0xFFFFCF57) else Color(0xFFB77D00)) {
          Customize(links)
        }
        Key(Icons.Rounded.Search, R.string.storage_search,
          if (dark) Color(0xFF91F8E1) else Color(0xFF009884), true, search)
        Key(Icons.Rounded.Refresh, R.string.refresh,
          if (dark) Color(0xFFACED79) else Color(0xFF619A1D), !refreshing, refresh)
      }
      Row(Modifier.semantics { stateDescription = count }) {
        Key(Icons.Rounded.Square, R.string.fewer_columns, ink, columns > 2) { resize(columns - 1) }
        Key(Icons.Rounded.GridView, R.string.more_columns, ink, columns < max) { resize(columns + 1) }
      }
    }
  }
}

@Composable
private fun Open(
  selected: HomeLink, dark: Boolean, grant: Boolean, previous: () -> Unit, next: () -> Unit, more: Boolean,
  remove: (String) -> Unit,
) {
  val ink = if (dark) Color(0xFFF2F6FB) else Color(0xFF465972)
  val label = stringResource(if (grant) R.string.permission_grant else R.string.quick_open)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Row(Modifier.fillMaxWidth().pearl(dark), verticalAlignment = Alignment.CenterVertically) {
    Key(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.player_previous, ink, more, previous)
    if (selected.category == null && selected.key.startsWith('/')) {
      Key(Icons.Rounded.BookmarkRemove, R.string.action_remove_bookmark, ink, true) { remove(selected.key) }
    }
    Box(Modifier.weight(1f).heightIn(min = 54.dp).pearl(dark, down)
      .then(if (focused) Modifier.border(2.dp, mint) else Modifier)
      .clickable(source, null, role = Role.Button, onClick = selected.open)
      .padding(horizontal = 8.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
      Text(label, Modifier.offset(y = if (down) 2.dp else 0.dp), style = button, color = ink, maxLines = 2,
        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
    Key(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.player_next, ink, more, next)
  }
}

@Composable
internal fun ThreeDS(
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
  val storage = stats.storage
  val detail = when {
    !access -> stringResource(R.string.permission_body)
    storage.totalBytes > 0L -> stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes))
    refreshing -> stringResource(R.string.loading)
    else -> ""
  }
  val device = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_title),
    if (access) Icons.Rounded.Folder else Icons.Rounded.LockOpen, detail) {
    if (access) open(HomeCategory.InternalStorage) else grant()
  }
  val entries = buildList {
    add(device)
    if (access) {
      addAll(links.pinned)
      addAll(links.categories)
      addAll(links.actions)
      links.analysis?.let { add(it) }
      addAll(links.folders)
      addAll(links.sections.getValue(R.string.bookmarks))
    }
    addAll(links.network)
  }
  var chosen by rememberSaveable { mutableStateOf(device.key) }
  val index = entries.indexOfFirst { it.key == chosen }.coerceAtLeast(0)
  val selected = entries[index]
  com.local.filemanager.ui.theme.ticks { chosen }
  val surface = MaterialTheme.colorScheme.surface
  val dark = surface.luminance() < .4f
  val black = surface == Color.Black
  val motion = LocalMotion.current && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
  val wave = if (motion) rememberInfiniteTransition(label = "float").animateFloat(-1f, 1f,
    infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "tilt")
  else remember { mutableFloatStateOf(0f) }
  val store = SettingsStore.get(LocalContext.current)
  var density by remember { mutableIntStateOf(store.columns("home:3ds")) }
  val fold = LocalFold.current
  val screen = when {
    black -> Color.Black
    dark -> Color(0xFF212831)
    else -> Color(0xFFF4F5F7)
  }
  BoxWithConstraints(modifier.fillMaxSize().background(screen).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val wide = fold?.vertical ?: (maxWidth > maxHeight)
    val upper = @Composable { bounds: Modifier ->
      Column(bounds.clipToBounds().lattice(dark, black), horizontalAlignment = Alignment.CenterHorizontally) {
        Status(stats, refreshing, dark)
        Banner(selected, stats, access, dark, motion, wave, Modifier.fillMaxWidth().weight(1f))
      }
    }
    val lower = @Composable { bounds: Modifier ->
      BoxWithConstraints(bounds, contentAlignment = Alignment.Center) {
        val maximum = ((maxWidth - 14.dp) / 48.dp).toInt().coerceIn(2, 8)
        val columns = (if (density > 0) density else ((maxWidth - 14.dp) / 90.dp).roundToInt().coerceIn(4, 6))
          .coerceIn(2, maximum)
        val driveHeight = minOf(106.dp, maxHeight * .27f)
        Column(Modifier.fillMaxSize()) {
          Dock(links, access, refreshing, dark, columns, maximum, {
            density = it
            store.columns("home:3ds", it)
          }, settings, search, refresh)
          if (access) Column(Modifier.heightIn(max = driveHeight)
            .verticalScroll(rememberScrollState())) { drives() }
          ShelfGrid(entries, index, columns, dark, motion, wave, { chosen = it.key },
            Modifier.fillMaxWidth().weight(1f))
          Open(selected, dark, !access && index == 0,
            { chosen = entries[(index + entries.lastIndex) % entries.size].key },
            { chosen = entries[(index + 1) % entries.size].key }, entries.size > 1, remove)
        }
      }
    }
    if (wide) Row(Modifier.fillMaxSize()) {
      upper(Modifier.fillMaxHeight().weight(if (fold == null) .46f else .5f))
      if (fold != null) Spacer(Modifier.width(fold.gap))
      lower(Modifier.fillMaxHeight().weight(if (fold == null) .54f else .5f))
    } else Column(Modifier.fillMaxSize()) {
      val share = if (fold != null) .5f else .385f
      upper(Modifier.fillMaxWidth().weight(share))
      if (fold != null) Spacer(Modifier.height(fold.gap))
      lower(Modifier.fillMaxWidth().weight(1f - share))
    }
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 57.dp))
  }
}
