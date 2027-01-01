package com.local.filemanager.ui.browser

import android.os.Environment
import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.Progress
import com.local.filemanager.transfer.Transfer
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.theme.*
import java.io.File
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
internal fun Modifier.aeroPress(
  click: () -> Unit,
  active: Boolean = false,
  enabled: Boolean = true,
): Modifier {
  val source = remember { MutableInteractionSource() }
  return aeroItem(active, source).clickable(source, null, enabled, role = Role.Button, onClick = click)
}

@Composable
internal fun Modifier.aeroView(grid: Boolean): Modifier {
  if (!LocalAero.current || !LocalMotion.current) return this
  val target = if (grid) 1f else 0f
  val view by animateFloatAsState(target, tween(153))
  return graphicsLayer {
    val delta = target - view
    alpha = 1f - .42f * kotlin.math.abs(delta)
    translationY = 6.dp.toPx() * delta
  }
}

@Composable
private fun Arrow(forward: Boolean = false) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(16.dp).graphicsLayer {
    rotationZ = if (!forward) 0f else if (rtl) 90f else -90f
  }, tint = FmTextPrimary)
}

@Composable
internal fun AeroPath(
  state: BrowserUiState,
  back: () -> Unit,
  next: (() -> Unit)?,
  history: () -> Unit,
  home: () -> Unit,
  open: (String) -> Unit,
  search: () -> Unit,
) {
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val root = stringResource(R.string.internal_storage)
  AeroFrame {
    AeroOrb(true, R.string.folder_previous, back)
    AeroOrb(false, R.string.folder_next, next)
    AeroAddress(Modifier.weight(1f).padding(horizontal = 4.dp)) {
      Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp, 48.dp).aeroPress(home).label(R.string.home), contentAlignment = Alignment.Center) {
          AeroIcon("Computer", Modifier.size(22.dp))
        }
        Arrow(true)
        if (state.isRoot) {
          Text(root, Modifier.padding(horizontal = 5.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        } else {
          Box(Modifier.size(40.dp, 48.dp).aeroPress({ open(Environment.getExternalStorageDirectory().path) })
            .semantics { contentDescription = root }, contentAlignment = Alignment.Center) {
            AeroIcon("PhoneAndroid", Modifier.size(23.dp))
          }
          for (segment in state.segments) {
            Arrow(true)
            val link = if (segment.path == state.path) Modifier else Modifier.aeroPress({ open(segment.path) })
            Box(link.siblings(segment.path, open).heightIn(min = 48.dp).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
              Text(segment.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
          }
        }
      }
      Box(Modifier.width(36.dp).heightIn(min = 48.dp).aeroPress(history).label(R.string.folder_history),
        contentAlignment = Alignment.Center) { Arrow() }
    }
    AeroAddress {
      Box(Modifier.size(40.dp, 48.dp).aeroPress(search).label(R.string.search), contentAlignment = Alignment.Center) {
        AeroIcon("Search", Modifier.size(20.dp))
      }
    }
  }
}

@Composable
internal fun AeroChoice(
  label: Int,
  modifier: Modifier = Modifier,
  menu: Boolean = true,
  enabled: Boolean = true,
  active: Boolean = false,
  click: () -> Unit,
) {
  Row(
    modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else .55f)
      .aeroPress(click, active, enabled).padding(horizontal = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(stringResource(label), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = FmTextPrimary,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (menu) Arrow()
  }
}

@Composable
internal fun AeroActions(
  modifier: Modifier,
  downloads: Boolean,
  state: BrowserUiState,
  writable: Boolean,
  arrivals: () -> Unit,
  folder: () -> Unit,
) {
  BoxWithConstraints(modifier) {
    val space = constraints.maxWidth
    val measure = rememberTextMeasurer()
    val type = MaterialTheme.typography.bodyMedium
    val padding = with(LocalDensity.current) { 19.dp.roundToPx() }
    val button = with(LocalDensity.current) { 48.dp.roundToPx() }
    val added = measure.measure(stringResource(R.string.just_added), style = type).size.width + padding
    val create = measure.measure(stringResource(R.string.new_folder), style = type).size.width + padding
    val remaining = space - when {
      !downloads -> 0
      added <= space -> added
      else -> button
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (downloads) {
        val toggle = Modifier.semantics { selected = state.added }
        if (added <= space) {
          AeroChoice(R.string.just_added, toggle, menu = false, enabled = !state.busy, active = state.added, click = arrivals)
        } else Box(toggle.aeroItem(state.added)) {
          AeroCommand(R.string.just_added, arrivals, !state.busy) { AeroIcon("NewReleases") }
        }
      }
      if (remaining >= create) AeroChoice(R.string.new_folder, menu = false, enabled = writable, click = folder)
      else if (remaining >= button) AeroCommand(R.string.new_folder, folder, writable) { AeroIcon("CreateNewFolder") }
    }
  }
}

@Composable
internal fun AeroMeter(progress: Progress, modifier: Modifier) {
  val known = progress.total > 0
  val motion = aeroMotion() && !progress.stopping && !progress.paused
  val fill = animateFloatAsState(progress.fraction, if (motion) tween(170, easing = LinearEasing) else snap())
  val sheen = if (motion) rememberInfiniteTransition().animateFloat(
    -0.3f, 1.3f, infiniteRepeatable(tween(if (known) 1950 else 1400, easing = LinearEasing)),
  ) else null
  val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
  val track = if (dark) Color(0xFF1E2938) else Color(0xFFE7E7E7)
  val color = when {
    progress.stopping -> Color(0xFFE34D39)
    progress.paused -> Color(0xFFFFB20A)
    else -> Color(0xFF08C526)
  }
  val range = if (known) Modifier.progressSemantics(progress.fraction) else Modifier.progressSemantics()
  Spacer(modifier.fillMaxWidth().then(range)
    .border(1.dp, if (dark) Color(0xFF748495) else Color(0xFF9A9A9A), RoundedCornerShape(3.dp))
    .padding(1.dp).drawWithCache {
      val w = size.width
      val h = size.height
      val width = w * .32f
      val glow = Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(.65f), Color.Transparent), endX = width)
      val bevel = Brush.verticalGradient(
        0f to Color(0x40000000), .09f to Color(0x14FFFFFF), .45f to Color(0x40FFFFFF),
        .49f to Color(0x54FFFFFF), .51f to Color(0x0C000000), .9f to Color(0x10000000), 1f to Color(0x30FFFFFF),
      )
      val rtl = layoutDirection == LayoutDirection.Rtl
      onDrawBehind {
        val x = (sheen?.value ?: .5f) * w
        drawRect(track)
        scale(if (rtl) -1f else 1f, 1f) {
          val start = if (known) 0f else x - width / 2
          val end = if (known) w * fill.value else x + width / 2
          clipRect(start.coerceIn(0f, w), 0f, end.coerceIn(0f, w), h) {
            drawRect(color)
            if (sheen != null) {
              translate(x - width / 2) { drawRect(glow, size = Size(width, h)) }
            }
          }
        }
        drawRect(bevel, alpha = if (dark) .65f else 1f)
        drawLine(Color(0x7AFFFFFF), Offset(0f, h - 1f), Offset(w, h - 1f))
      }
    })
}

@Composable
private fun TransferField(label: Int, value: String) {
  Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(label), Modifier.weight(.38f), style = MaterialTheme.typography.bodyMedium, color = FmTextSecondary)
    Text(value, Modifier.weight(.62f), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
internal fun TransferDetails(transfer: Transfer, progress: Progress) {
  Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    TransferField(R.string.batch_name, progress.file)
    val root = Environment.getExternalStorageDirectory()
    val path = if (transfer.destination == root) stringResource(R.string.internal_storage)
      else transfer.destination.path.removePrefix(root.path)
    TransferField(R.string.properties_path, path)
    if (progress.total > 0) TransferField(R.string.properties_size, progress.bytes.amount())
    if (progress.total > 0 || progress.speed > 0) {
      val rate = when {
        progress.paused -> stringResource(R.string.copy_rate, formatSize(0))
        !progress.controllable || progress.checking || progress.speed == 0L -> "…"
        else -> stringResource(R.string.copy_rate, formatSize(progress.speed))
      }
      TransferField(R.string.transfer_speed, rate.amount())
      val left = progress.total - progress.copied
      if (progress.total > 0) {
        val remaining = when {
          progress.paused -> stringResource(R.string.transfer_paused)
          !progress.controllable || progress.checking || progress.speed == 0L || left <= 0 -> "…"
          else -> DateUtils.formatElapsedTime(1 + (left - 1) / progress.speed).amount()
        }
        TransferField(R.string.transfer_remaining, remaining)
      }
    }
  }
}

@Composable
internal fun AeroTransfers(
  transfers: List<Transfer>, progress: Progress, status: String, target: String, modifier: Modifier,
) {
  val active = transfers.first()
  var window by rememberSaveable { mutableStateOf<Boolean?>(null) }
  var details by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(900)
    if (window == null) window = true
  }
  val icon = if (active.cut) "DriveFileMove" else "ContentCopy"
  val locale = LocalResources.current.configuration.locales[0]
  val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
  val percent = if (progress.total > 0) format.format((progress.fraction * 100).toInt() / 100.0) else null
  Row(Modifier.aeroPane().then(modifier).fillMaxWidth().padding(end = 4.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).heightIn(min = 60.dp).aeroPress({ window = true })
      .label(R.string.transfers).padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AeroIcon(icon, Modifier.size(28.dp))
        if (transfers.size > 1) Text(transfers.size.toString(), style = MaterialTheme.typography.labelSmall)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(progress.file, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        AeroMeter(progress, Modifier.height(10.dp))
        Text(listOfNotNull(status, percent, target).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    Controls(active, progress)
  }
  if (window != true) return
  val motion = aeroMotion()
  val source = remember(active) {
    val first = File(active.clipboard.paths.first()).parentFile
    first?.takeIf { active.clipboard.paths.all { path -> File(path).parentFile == it } }
  }
  AeroDialog(stringResource(R.string.transfers), { window = false }, icon, buttons = {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(Modifier.weight(1f).heightIn(min = 48.dp).aeroPress({ details = !details }),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val angle by animateFloatAsState(if (details) 180f else 0f, if (motion) tween(155) else snap())
        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(22.dp)
          .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
          .background(MaterialTheme.colorScheme.surface, CircleShape).graphicsLayer { rotationZ = angle }, tint = FmPrimary)
        Text(stringResource(if (details) R.string.transfer_less else R.string.transfer_more),
          style = MaterialTheme.typography.bodySmall)
      }
      AeroButton({ TransferService.cancel(active) }, Modifier, progress.controllable) {
        Text(stringResource(R.string.rename_cancel))
      }
    }
  }) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(status, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = FmPrimary)
      if (percent != null) Text(percent, style = MaterialTheme.typography.titleMedium, color = FmPrimary)
    }
    val start = when {
      active.device?.importing == true -> active.device.name
      active.incoming != null -> null
      source == null -> stringResource(R.string.multiple_folders)
      source == Environment.getExternalStorageDirectory() -> stringResource(R.string.internal_storage)
      else -> source.name
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      if (start != null) {
        Text(stringResource(R.string.source_folder, start), Modifier.weight(1f, fill = false),
          maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(17.dp), tint = FmTextSecondary)
      }
      AeroIcon("Folder", Modifier.size(20.dp))
      Text(target, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium,
        maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      AeroMeter(progress, Modifier.weight(1f).height(21.dp))
      AeroButton({ active.pause(!progress.paused) }, Modifier.widthIn(min = 88.dp), progress.controllable) {
        Text(stringResource(if (progress.paused) R.string.transfer_resume else R.string.player_pause))
      }
    }
    Column(if (motion) Modifier.animateContentSize(tween(160)) else Modifier) {
      if (details) TransferDetails(active, progress)
    }
    for (index in 1 until transfers.size) {
      val queued = transfers[index]
      key(queued.id) {
        HorizontalDivider(Modifier.padding(vertical = 5.dp), color = FmDivider)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AeroIcon(if (queued.cut) "DriveFileMove" else "ContentCopy")
          Column(Modifier.weight(1f)) {
            Text(File(queued.clipboard.paths.first()).name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
              style = MaterialTheme.typography.titleSmall)
            val label = if (queued.cut) R.string.transfer_queued_move else R.string.transfer_queued_copy
            val name = if (queued.destination == Environment.getExternalStorageDirectory()) stringResource(R.string.internal_storage)
              else queued.destination.name
            Text(stringResource(label, queued.clipboard.count) + " · " + name,
              style = MaterialTheme.typography.bodySmall, color = FmTextSecondary)
          }
          Controls(queued, null)
        }
      }
    }
  }
}

@Composable
internal fun AeroFeedback(host: SnackbarHostState, footer: Boolean) {
  SnackbarHost(host) { notice ->
    val insets = if (footer) Modifier else Modifier.navigationBarsPadding().imePadding()
    Row(Modifier.fillMaxWidth().aeroPane().then(insets).padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      notice.visuals.actionLabel?.let { label ->
        AeroButton(notice::performAction, Modifier.widthIn(max = 132.dp), true) {
          Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
      Text(notice.visuals.message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
      AeroCommand(R.string.properties_close, notice::dismiss) { CloseGlyph() }
    }
  }
}

@Composable
internal fun AeroToolbar(content: @Composable RowScope.() -> Unit) {
  AeroStrip {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly, content = content)
  }
}

internal class AeroColumns(width: Float, scale: Float) {
  val date = when {
    width >= 490f * scale -> 152.dp * scale
    width >= 240f * scale -> 96.dp * scale
    else -> 0.dp
  }
  val size = when {
    width >= 490f * scale -> 96.dp * scale
    width >= 325f * scale -> 78.dp * scale
    else -> 0.dp
  }
}

@Composable
internal fun AeroHead(state: BrowserUiState, columns: AeroColumns, enabled: Boolean, change: (SortOption) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val gradient = Brush.verticalGradient(listOf(colors.surface, colors.surfaceContainer))
  Row(Modifier.fillMaxWidth().background(gradient).padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically) {
    @Composable
    fun sort(label: Int, first: SortOption, other: SortOption, modifier: Modifier) {
      val active = !state.added && (state.sort == first || state.sort == other)
      val target = if (active && state.sort == first) other else first
      val description = stringResource(sortLabelRes(state.sort))
      Box(
        modifier.heightIn(min = 48.dp).semantics {
          heading()
          if (active) stateDescription = description
        }.aeroPress({ change(target) }, enabled = enabled),
        contentAlignment = if (label == R.string.properties_size) Alignment.CenterEnd else Alignment.CenterStart,
      ) {
        Text(stringResource(label), Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
          style = MaterialTheme.typography.bodySmall, color = if (active) FmPrimary else FmTextSecondary,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) {
          val up = state.sort == SortOption.NameAsc || state.sort == SortOption.DateOldest || state.sort == SortOption.SizeSmallest
          Icon(Icons.Rounded.ArrowDropDown, null,
            Modifier.align(Alignment.TopCenter).offset(y = (-3).dp).size(16.dp).graphicsLayer { rotationZ = if (up) 180f else 0f },
            tint = FmPrimary)
        }
      }
    }
    sort(R.string.batch_name, SortOption.NameAsc, SortOption.NameDesc, Modifier.weight(1f))
    if (columns.date > 0.dp) {
      VerticalDivider(Modifier.height(23.dp), color = FmDivider)
      sort(R.string.properties_modified, SortOption.DateNewest, SortOption.DateOldest, Modifier.width(columns.date))
    }
    if (columns.size > 0.dp) {
      VerticalDivider(Modifier.height(23.dp), color = FmDivider)
      sort(R.string.properties_size, SortOption.SizeLargest, SortOption.SizeSmallest, Modifier.width(columns.size))
    }
  }
}

@Composable
internal fun AeroCheck(checked: Boolean, modifier: Modifier) {
  val shape = RoundedCornerShape(2.dp)
  val colors = MaterialTheme.colorScheme
  val fill = Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.surface))
  Box(modifier.border(1.dp, colors.outline, shape).background(fill, shape), contentAlignment = Alignment.Center) {
    val size by animateFloatAsState(if (checked) 1f else 0f, if (LocalMotion.current) tween(110) else snap())
    if (size > 0f) CheckGlyph(Modifier.fillMaxSize().graphicsLayer { scaleX = size; scaleY = size }, FmTextPrimary)
  }
}

@Composable
private fun stamp(time: Long, full: Boolean): String {
  val locale = LocalResources.current.configuration.locales[0]
  return remember(time, locale, full) {
    val format = if (full) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
      else DateFormat.getDateInstance(DateFormat.SHORT, locale)
    format.format(Date(time))
  }
}

@Composable
internal fun AeroRow(
  columns: AeroColumns,
  modifier: Modifier,
  compact: Boolean,
  wide: Boolean,
  date: Long,
  size: String?,
  selecting: Boolean,
  selected: Boolean,
  visual: @Composable () -> Unit,
  caption: @Composable (Modifier) -> Unit,
) {
  val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
  val inset by animateDpAsState(if (selecting) 22.dp else 0.dp, if (LocalMotion.current) tween(120) else snap())
  Row(modifier.heightIn(min = if (compact) 48.dp else 56.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (inset > 0.dp) {
      Box(Modifier.width(inset).clipToBounds(), contentAlignment = Alignment.CenterEnd) {
        AeroCheck(selected, Modifier.requiredSize(17.dp))
      }
    }
    Box(Modifier.width(if (compact) 46.dp else 52.dp), contentAlignment = Alignment.Center) {
      visual()
    }
    Column(Modifier.weight(1f).padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)) {
      caption(Modifier.fillMaxWidth())
    }
    if (columns.date > 0.dp) Text(stamp(date, wide), Modifier.width(columns.date + 1.dp).padding(horizontal = 8.dp),
      style = style, color = FmTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (columns.size > 0.dp) Text(size.orEmpty(), Modifier.width(columns.size + 1.dp).padding(end = 8.dp),
      textAlign = TextAlign.End, style = style, color = FmTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun String.amount() = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "\u2066$this\u2069" else this

@Composable
internal fun AeroDetails(state: BrowserUiState, selected: List<FileEntry>, properties: () -> Unit) {
  val window = LocalWindowInfo.current.containerSize
  if (window.height < with(LocalDensity.current) { (460.dp * fontScale).roundToPx() }) return
  val full = window.width >= with(LocalDensity.current) { (325.dp * fontScale).roundToPx() }
  val single = selected.singleOrNull()
  val count = if (selected.isNotEmpty()) selected.size else state.entries.size
  val summary = pluralStringResource(R.plurals.items_count, count, count)
  val info = when {
    single?.isDirectory == true -> stringResource(R.string.properties_type_folder) + " · " + stamp(single.lastModified, full)
    single != null -> formatSize(single.sizeBytes).amount() + " · " + stamp(single.lastModified, full)
    selected.isNotEmpty() -> if (selected.any { it.isDirectory }) stringResource(R.string.action_properties)
      else formatSize(selected.sumOf { it.sizeBytes }).amount()
    state.storage.totalBytes > 0 -> stringResource(R.string.analysis_free_space, formatSize(state.storage.freeBytes).amount())
    else -> stringResource(R.string.hold_to_select)
  }
  val link = if (selected.isNotEmpty()) Modifier.aeroPress(properties, enabled = !state.busy && !state.searching)
    .label(R.string.action_properties) else Modifier
  Row(Modifier.fillMaxWidth().aeroPane().then(link).padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val icon = Modifier.size(44.dp)
    when {
      single?.isDirectory == true -> StyledFolder(single.path, icon) { FolderRowIcon(icon) }
      single != null -> Thumbnail(single, icon)
      selected.isEmpty() -> AeroIcon(if (state.isRoot) "PhoneAndroid" else "Folder", icon)
      else -> AeroIcon("ContentCopy", icon)
    }
    Column(Modifier.weight(1f)) {
      Text(single?.name ?: summary, style = MaterialTheme.typography.bodyLarge, color = FmTextPrimary,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(info, style = MaterialTheme.typography.bodySmall, color = FmTextSecondary,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (selected.isNotEmpty()) AeroIcon("Info", Modifier.size(22.dp))
  }
}
