package com.local.filemanager.ui.home

import android.os.Build
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.AeroChoice
import com.local.filemanager.ui.browser.aeroPress
import com.local.filemanager.ui.icons.AeroIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*

@Composable
private fun Modifier.scanning(busy: Boolean): Modifier {
  if (!busy) return this
  val sweep = if (LocalMotion.current) rememberInfiniteTransition().animateFloat(
    -1f, 1f, infiniteRepeatable(tween(1180, easing = LinearEasing)),
  ) else rememberUpdatedState(0f)
  return progressSemantics().drawWithCache {
    val track = Brush.verticalGradient(listOf(Color(0x225BDB37), Color(0x5548BE17)))
    val shine = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x99BCFF86), Color.Transparent))
    val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
    onDrawBehind {
      drawRect(track)
      clipRect { translate(left = direction * size.width * sweep.value) { drawRect(shine) } }
    }
  }
}

@Composable
private fun Arrow(angle: Float) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val ink = MaterialTheme.colorScheme.onSurface
  Canvas(Modifier.size(9.dp).graphicsLayer {
    scaleX = if (rtl) -1f else 1f
    rotationZ = if (rtl) -angle else angle
  }) {
    val w = size.width
    drawPath(Path().apply {
      moveTo(w * .25f, .08f * w)
      lineTo(w * .75f, .5f * w)
      lineTo(w * .25f, .92f * w)
      close()
    }, ink)
  }
}

@Composable
internal fun Organize(compact: Boolean, edit: () -> Unit) {
  if (compact) AeroCommand(R.string.home_customize, edit) { AeroIcon("Edit", Modifier.size(22.dp)) }
  else AeroChoice(R.string.home_customize, click = edit)
}

@Composable
internal fun Reload(refresh: () -> Unit, enabled: Boolean = true) {
  AeroCommand(R.string.refresh, refresh, enabled) { AeroIcon("Refresh", Modifier.size(20.dp)) }
}

@Composable
internal fun HomeButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  tonal: Boolean = false,
  content: @Composable RowScope.() -> Unit,
) {
  if (LocalAqua.current) AquaButton(onClick, modifier, enabled, content = content)
  else if (LocalAero.current) AeroButton(onClick, modifier, enabled, content)
  else if (tonal) FilledTonalButton(onClick, modifier.crystal(), enabled, colors = actionColors(tonal = true), content = content)
  else Button(onClick, modifier.crystal(selected = enabled), enabled, colors = actionColors(), content = content)
}

@Composable
private fun Header(
  links: Shortcuts, access: Boolean, refreshing: Boolean, drive: HomeLink,
  refresh: () -> Unit, search: () -> Unit, settings: () -> Unit,
) {
  var paths by remember { mutableStateOf(false) }
  val type = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme
  val measure = rememberTextMeasurer()
  val organize = stringResource(R.string.home_customize)
  val prefs = stringResource(R.string.settings)
  val home = stringResource(R.string.home)
  val find = stringResource(R.string.storage_search)
  val searchLabels = listOf(find, stringResource(R.string.search))
  val analysis = links.analysis
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val space = constraints.maxWidth
    val density = LocalDensity.current
    fun width(title: String) = measure.measure(title, style = type.bodyMedium).size.width
    val commands = width(organize) + width(analysis?.title.orEmpty())
    val compact = with(density) { space < commands + 118.dp.roundToPx() }
    val labels = with(density) { space >= commands + width(prefs) + 108.dp.roundToPx() }
    val hint = with(density) {
      val room = space - 14.dp.roundToPx()
      if (width(home) + 128.dp.roundToPx() > room * .6f) null
      else searchLabels.firstOrNull { width(it) + 56.dp.roundToPx() <= room * .4f }
    }
    Column {
      AeroFrame {
        AeroAddress(Modifier.weight(3f)) {
          Box(Modifier.weight(1f)) {
            Row(
              Modifier.fillMaxWidth().heightIn(min = 48.dp).scanning(refreshing)
                .aeroPress({ paths = true }, active = paths).padding(horizontal = 6.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AeroIcon("Computer", Modifier.size(22.dp))
              Arrow(0f)
              Text(home, Modifier.weight(1f), style = type.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
              Arrow(90f)
            }
            ActionMenu(paths, { paths = false }) {
              for (link in listOf(drive) + links.pinned + links.categories + links.sections.getValue(R.string.bookmarks)) {
                DropdownMenuItem(
                  text = { Text(link.title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                  leadingIcon = { Icon(link.icon, null, Modifier.size(24.dp)) },
                  onClick = { paths = false; link.open() },
                )
              }
            }
          }
          if (access) {
            VerticalDivider(Modifier.height(32.dp), color = colors.outlineVariant)
            Reload(refresh, !refreshing)
          }
        }
        if (access) {
          Spacer(Modifier.width(6.dp))
          if (hint == null) AeroAddress {
            AeroCommand(R.string.storage_search, search) { AeroIcon("Search", Modifier.size(20.dp)) }
          } else AeroAddress(Modifier.weight(2f)) {
            Row(
              Modifier.fillMaxWidth().heightIn(min = 48.dp).aeroPress(search).clearAndSetSemantics { contentDescription = find },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(hint, Modifier.weight(1f).padding(start = 8.dp), color = colors.onSurfaceVariant,
                style = type.bodyMedium, fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
              AeroIcon("Search", Modifier.padding(horizontal = 8.dp).size(20.dp))
            }
          }
        } else AeroCommand(R.string.settings, settings) { AeroIcon("Settings", Modifier.size(22.dp)) }
      }
      if (access) AeroStrip {
        Spacer(Modifier.width(4.dp))
        Customize(links, compact = compact)
        if (analysis != null) {
          Spacer(Modifier.width(6.dp))
          if (compact) AeroCommand(R.string.cat_storage_analysis, analysis.open) {
            AeroIcon("PieChart", Modifier.size(22.dp))
          } else AeroChoice(R.string.cat_storage_analysis, menu = false, click = analysis.open)
        }
        Spacer(Modifier.weight(1f))
        AeroCommand(R.string.settings, settings) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AeroIcon("Settings", Modifier.size(22.dp))
            if (labels) Text(prefs, style = type.bodyMedium)
          }
        }
        Spacer(Modifier.width(4.dp))
      }
    }
  }
}

@Composable
private fun Group(title: Int, count: Int? = null, content: @Composable () -> Unit) {
  var open by rememberSaveable { mutableStateOf(true) }
  val caption = stringResource(title)
  val colors = MaterialTheme.colorScheme
  val duration = if (LocalMotion.current) 170 else 0
  val angle by animateFloatAsState(if (open) 45f else 0f, tween(duration))
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).aeroPress({ open = !open }).semantics {
      heading()
      if (open) collapse { open = false; true } else expand { open = true; true }
    },
    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
  ) {
    Arrow(angle)
    Text(
      if (count != null) stringResource(R.string.size_with_count, caption, count) else caption,
      color = colors.primary, style = MaterialTheme.typography.titleLarge,
    )
    HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = colors.outlineVariant)
  }
  AnimatedVisibility(open,
    enter = expandVertically(tween(duration), expandFrom = Alignment.Top) + fadeIn(tween(duration)),
    exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) + fadeOut(tween(duration)),
  ) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp)) { content() }
  }
}

private val fill = Brush.verticalGradient(
  0f to Color(0xFF75D9E7), .48f to Color(0xFF2BB9D9), .5f to Color(0xFF0089AD), 1f to Color(0xFF136C89),
)
private val low = Brush.verticalGradient(
  0f to Color(0xFFFFA08A), .48f to Color(0xFFEF6552), .5f to Color(0xFFCB211E), 1f to Color(0xFF9D1517),
)

@Composable
private fun Gauge(info: StorageInfo) {
  val colors = MaterialTheme.colorScheme
  val value = if (info.totalBytes > 0) (info.usedBytes.toFloat() / info.totalBytes).coerceIn(0f, 1f) else 0f
  val reading = if (LocalMotion.current) animateFloatAsState(value, tween(360)) else rememberUpdatedState(value)
  val corner = RoundedCornerShape(2.dp)
  val track = Brush.verticalGradient(
    0f to colors.outlineVariant, .27f to colors.surfaceContainer, 1f to colors.surface,
  )
  Box(
    Modifier.fillMaxWidth().height(14.dp).clip(corner).background(track)
      .border(1.dp, colors.outline, corner).padding(1.dp),
  ) {
    Box(Modifier.fillMaxWidth(reading.value).fillMaxHeight().background(if (value >= .9f) low else fill))
  }
}

@Composable
private fun Device(link: HomeLink, info: StorageInfo) {
  Row(
    Modifier.fillMaxWidth().aeroPress(link.open).padding(horizontal = 6.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(link.icon, null, Modifier.size(58.dp))
    Column(Modifier.weight(1f).widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(link.title, style = MaterialTheme.typography.bodyLarge)
      if (info.totalBytes > 0) {
        Gauge(info)
        Text(link.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun Place(link: HomeLink, modifier: Modifier, large: Boolean = false) {
  Row(
    modifier.heightIn(min = if (large) 60.dp else 50.dp).aeroPress(link.open).padding(horizontal = 5.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    val size = Modifier.size(if (large) 47.dp else 35.dp)
    if (link.category == HomeCategory.Remote) AeroIcon("Lan", size) else Icon(link.icon, null, size)
    Column(Modifier.weight(1f)) {
      Text(link.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (link.detail.isNotEmpty()) {
        val style = MaterialTheme.typography.bodySmall
        Text(link.detail, style = if (link.detail.first().isDigit()) style.copy(textDirection = TextDirection.Ltr) else style,
          color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun Links(title: Int, entries: List<HomeLink>, remove: ((String) -> Unit)? = null) {
  if (entries.isEmpty()) return
  Group(title, entries.size) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val space = maxWidth.value / LocalDensity.current.fontScale
      val list = title == R.string.cat_network || title == R.string.smart_folders || remove != null
      val columns = if (list || space < 292f) 1 else if (space >= 570f) 3 else 2
      Column {
        for (row in entries.chunked(columns)) {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (link in row) {
              Place(link, Modifier.weight(1f), title == R.string.categories || title == R.string.home_pinned)
              if (remove != null) {
                AeroCommand(R.string.action_remove_bookmark, { remove(link.key) }) {
                  Icon(Icons.Rounded.Bookmark, null, Modifier.size(22.dp))
                }
              }
            }
            if (columns > row.size) Spacer(Modifier.weight((columns - row.size).toFloat()))
          }
        }
      }
    }
  }
}

@Composable
internal fun Removable(title: String, detail: String, open: () -> Unit, connect: (() -> Unit)?) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Place(HomeLink(null, title, Icons.Rounded.SdStorage, detail, open = open), Modifier.weight(1f), large = true)
    if (connect != null) AeroCommand(R.string.choose_destination, connect) {
      Icon(Icons.Rounded.FolderOpen, null, Modifier.size(22.dp))
    }
  }
}

@Composable
private fun Status(info: StorageInfo) {
  if (LocalWindowInfo.current.containerSize.height < with(LocalDensity.current) { (460.dp * fontScale).roundToPx() }) return
  val type = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().aeroPane().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    AeroIcon("Computer", Modifier.size(44.dp))
    Column(Modifier.weight(1f)) {
      Text(stringResource(R.string.app_name), style = type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text("Android ${Build.VERSION.RELEASE}", style = type.bodySmall,
        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (info.totalBytes > 0) Column(Modifier.weight(1.6f), horizontalAlignment = Alignment.End) {
      Text(stringResource(R.string.storage_used_percent, info.usedPercent),
        style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(stringResource(R.string.storage_usage, formatSize(info.usedBytes), formatSize(info.totalBytes)),
        style = type.bodySmall.copy(textDirection = TextDirection.Ltr), color = colors.onSurfaceVariant)
    }
  }
}

@Composable
internal fun Computer(
  info: StorageInfo,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  storage: () -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  modifier: Modifier,
) {
  val free = BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
    .unicodeWrap(formatSize(info.freeBytes), TextDirectionHeuristics.LTR)
  val drive = HomeLink(HomeCategory.InternalStorage, stringResource(R.string.cat_internal_storage), Icons.Outlined.PhoneAndroid,
    stringResource(R.string.analysis_free_space, free), open = storage)
  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = { Header(links, access, refreshing, drive, refresh, search, settings) },
    bottomBar = { Status(info) },
  ) { padding ->
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
      val fold = LocalFold.current?.takeIf { it.vertical }
      val wide = maxWidth >= 684.dp || fold != null
      val devices = @Composable {
        if (!access) {
          Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyMedium)
            ActionButton(grant) { Text(stringResource(R.string.permission_grant)) }
          }
        }
        Group(R.string.glass_device) {
          Device(drive, info)
          if (access) drives()
        }
        Links(R.string.home_pinned, links.pinned)
      }
      val categories = @Composable {
        Links(R.string.categories, links.categories)
        Links(R.string.home_actions, links.actions)
      }
      val places = @Composable {
        Links(R.string.smart_folders, links.folders)
        Links(R.string.bookmarks, links.sections.getValue(R.string.bookmarks), remove)
        Links(R.string.cat_network, links.network)
      }
      val margins = Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp)
      if (wide) {
        Row(Modifier.widthIn(max = 1120.dp).fillMaxSize()) {
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(margins)) {
            devices()
            places()
          }
          if (fold != null) Spacer(Modifier.width(fold.gap)) else VerticalDivider()
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(margins)) { categories() }
        }
      } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(margins)) {
          devices()
          categories()
          places()
        }
      }
    }
  }
}
