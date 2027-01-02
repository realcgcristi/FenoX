package com.local.filemanager.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Keyboard
import com.local.filemanager.ui.browser.KeyboardHelp
import com.local.filemanager.ui.browser.CustomizeToolbar
import com.local.filemanager.ui.browser.LocalPanel
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Brightness1
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DensitySmall
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.FilledTonalIconButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import com.local.filemanager.ui.theme.PreferenceSwitch as Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.font.FontFamily
import com.local.filemanager.ui.theme.DotTitle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.collapse
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalOpaque
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.veil
import com.local.filemanager.ui.theme.source
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Matrix
import com.local.filemanager.ui.theme.Signal
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.FileManagerTheme

@Composable
fun SettingsScreen(
  themeMode: ThemeMode,
  transitionMode: TransitionMode,
  appLanguage: AppLanguage,
  onSelectTheme: (ThemeMode) -> Unit,
  onSelectTransition: (TransitionMode) -> Unit,
  onOpenLanguages: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val versionName = remember {
    runCatching {
      context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
  }

  SettingsContent(
    themeMode = themeMode,
    transitionMode = transitionMode,
    appLanguage = appLanguage,
    versionName = versionName,
    onSelectTheme = onSelectTheme,
    onSelectTransition = onSelectTransition,
    onOpenLanguages = onOpenLanguages,
    onBack = onBack,
    modifier = modifier,
  )
}

@Composable
internal fun SettingsContent(
  themeMode: ThemeMode,
  transitionMode: TransitionMode,
  appLanguage: AppLanguage,
  versionName: String,
  onSelectTheme: (ThemeMode) -> Unit,
  onSelectTransition: (TransitionMode) -> Unit,
  onOpenLanguages: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val fade = transitionMode == TransitionMode.Fade
  val glass = LocalGlass.current
  val dots = LocalDots.current
  val opaque = LocalOpaque.current
  val colors = settingsColors()
  val gap = Arrangement.spacedBy(if (glass) 0.dp else ListItemDefaults.SegmentedGap)
  val scheme = MaterialTheme.colorScheme
  val group = if (glass) Modifier.clip(RoundedCornerShape(24.dp)).background(scheme.surfaceContainer) else Modifier
  val row = if (glass) Modifier.drawBehind {
    val inset = 56.dp.toPx()
    val start = if (layoutDirection == LayoutDirection.Ltr) inset else 0f
    drawLine(scheme.outlineVariant, Offset(start, .5f), Offset(size.width - inset + start, .5f))
  } else Modifier
  val context = LocalContext.current
  val prefs = remember(context) { SettingsStore.get(context) }
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val panel = LocalPanel.current
  val rows = if (glass) 8 else 7
  if (com.local.filemanager.ui.theme.LocalAqua.current) {
    Preferences(themeMode, transitionMode, appLanguage, versionName, onSelectTheme, onSelectTransition,
      onOpenLanguages, onBack, modifier, prefs)
    return
  }
  if (com.local.filemanager.ui.theme.LocalXmb.current) {
    XmbSettings(themeMode, transitionMode, appLanguage, versionName, onSelectTheme, onSelectTransition,
      onOpenLanguages, onBack, modifier, prefs)
    return
  }
  if (LocalAero.current) {
    AeroSettings(themeMode, transitionMode, appLanguage, versionName, onSelectTheme, onSelectTransition,
      onOpenLanguages, onBack, modifier, prefs)
    return
  }
  if (LocalMetro.current) {
    MetroSettings(themeMode, transitionMode, appLanguage, versionName, onSelectTheme, onSelectTransition,
      onOpenLanguages, onBack, modifier, prefs)
    return
  }
  val language = currentOcr()

  SettingsPage(R.string.settings, onBack, modifier) {
    Heading(R.string.settings_appearance)
    Options(themes.map { theme ->
      Option(stringResource(theme.title), theme.icon, theme.mode == themeMode) { onSelectTheme(theme.mode) }
    })
    Text(
      stringResource(themes.first { it.mode == themeMode }.description),
      Modifier.padding(start = if (dots) 12.dp else 8.dp, top = 8.dp),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(Modifier.padding(top = 12.dp).then(group), verticalArrangement = gap) {
      if (glass) {
        SegmentedListItem(
          modifier = Modifier.semantics { role = Role.Switch },
          checked = opaque,
          onCheckedChange = prefs::opaque,
          shapes = ListItemDefaults.segmentedShapes(0, 2),
          colors = colors,
          leadingContent = { SettingIcon(Icons.Rounded.BlurOff) },
          trailingContent = { SettingSwitch(opaque) },
        ) { Text(stringResource(R.string.reduce_transparency)) }
      }
      SegmentedListItem(
        modifier = row.semantics { role = Role.Switch },
        checked = compact,
        onCheckedChange = prefs::compact,
        shapes = settingShapes(if (glass) 1 else 0, if (glass) 2 else 1),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.DensitySmall) },
        supportingContent = { Text(stringResource(R.string.compact_description)) },
        trailingContent = { SettingSwitch(compact) },
      ) { Text(stringResource(R.string.compact_mode)) }
    }
    FileDisplay(prefs)
    Styles(when {
      glass -> Style.Glass
      dots -> Style.Dots
      else -> Style.Material
    }, prefs::style)
    BrowseStyles(prefs)
    com.local.filemanager.ui.theme.BorderButton({ panel { close -> Studio(prefs, close) } }, Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.style_studio))
    }
    Column(Modifier.padding(top = 24.dp).then(group), verticalArrangement = gap) {
      com.local.filemanager.ui.player.ResumePlayback()
      SegmentedListItem(
        modifier = row.semantics { role = Role.Switch },
        checked = fade,
        onCheckedChange = { onSelectTransition(if (it) TransitionMode.Fade else TransitionMode.Instant) },
        shapes = settingShapes(rows - 6, rows, paired = true),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Animation) },
        supportingContent = {
          Text(stringResource(if (fade) R.string.settings_transition_fade_desc else R.string.settings_transition_instant_desc))
        },
        trailingContent = { SettingSwitch(fade) },
      ) { Text(stringResource(R.string.settings_transitions)) }
      if (dots) Spacer(Modifier.height(10.dp))
      SegmentedListItem(
        modifier = row,
        onClick = onOpenLanguages,
        shapes = settingShapes(rows - 5, rows, paired = true),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Translate) },
        supportingContent = { Text(appLanguage.label()) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.settings_language)) }
      SegmentedListItem(
        modifier = row,
        onClick = { panel { close -> OcrLanguages(close) } },
        shapes = settingShapes(rows - 4, rows, paired = true),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.DocumentScanner) },
        supportingContent = { Text(language?.native() ?: stringResource(R.string.loading)) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.ocr_packs)) }
      if (dots) Spacer(Modifier.height(10.dp))
      SegmentedListItem(
        modifier = row,
        onClick = { panel { close -> CustomizeToolbar(prefs, close) } },
        shapes = settingShapes(rows - 3, rows, paired = true),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Tune) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.toolbar)) }
      SegmentedListItem(
        modifier = row,
        onClick = { panel { close -> KeyboardHelp(close) } },
        shapes = settingShapes(rows - 2, rows, paired = true),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Keyboard) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.shortcuts)) }
      if (dots) Spacer(Modifier.height(10.dp))
      SegmentedListItem(
        modifier = row,
        onClick = { panel { Setup(it) } },
        shapes = if (dots) settingShapes(0, 1) else settingShapes(rows - 1, rows),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.SettingsBackupRestore) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.setup_title)) }
    }

    Heading(R.string.settings_about)
    Column(group, verticalArrangement = gap) {
      SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 3),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Info) },
        supportingContent = {
          Column {
            Text(stringResource(R.string.settings_version, versionName))
            Text(stringResource(R.string.settings_made_by))
            Text(stringResource(R.string.settings_original))
          }
        },
      ) {
        val name = stringResource(R.string.app_name)
        if (dots) Matrix("FenoX", 17.sp, name, Modifier.padding(bottom = 4.dp))
        else Text(name, style = MaterialTheme.typography.titleMedium)
      }
      SegmentedListItem(
        modifier = row,
        onClick = { panel { close -> WhatsNew(versionName, close) } },
        shapes = ListItemDefaults.segmentedShapes(1, 3),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.NewReleases) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.whats_new)) }
      SegmentedListItem(
        modifier = row,
        shapes = ListItemDefaults.segmentedShapes(2, 3),
        colors = colors,
        leadingContent = { SettingIcon(Icons.Rounded.Lock) },
      ) { Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium) }
    }
    Updates()
  }
}

@Composable
internal fun FileDisplay(settings: SettingsStore) {
  val height by settings.height.collectAsStateWithLifecycle()
  val folders by settings.omissions.collectAsStateWithLifecycle()
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
    Text(stringResource(R.string.row_height) + " (dp)", style = MaterialTheme.typography.titleSmall)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (value in listOf(0, 64, 80, 96)) com.local.filemanager.ui.theme.ScopeButton(height == value,
        { settings.height(value) }, { Text(if (value == 0) stringResource(R.string.theme_system) else value.toString()) })
    }
    if (folders.isNotEmpty()) {
      Text(stringResource(R.string.home_hidden), style = MaterialTheme.typography.titleSmall)
      for (path in folders.sorted()) com.local.filemanager.ui.theme.PearlButton({ settings.omit(path, false) }) {
        Text(stringResource(R.string.home_show, path), maxLines = 2,
          overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis)
      }
    }
  }
}

internal val rowShape = RoundedCornerShape(20.dp)

@Composable
internal fun settingsColors() = ListItemDefaults.segmentedColors(
  containerColor = MaterialTheme.colorScheme.surfaceContainer.panel(),
  selectedContainerColor = if (LocalDots.current) MaterialTheme.colorScheme.surfaceContainer else Color.Unspecified.panel(),
)

@Composable
internal fun settingRadio() = RadioButtonDefaults.colors(
  selectedColor = when {
    LocalDots.current -> Signal
    LocalGlass.current -> MaterialTheme.colorScheme.onPrimary
    else -> MaterialTheme.colorScheme.primary
  },
)

@Composable
internal fun settingShapes(index: Int, size: Int, paired: Boolean = false) = if (LocalMetro.current || LocalAero.current) {
  val shape = RoundedCornerShape(0.dp)
  ListItemDefaults.segmentedShapes(index, size).copy(shape = shape, selectedShape = shape)
} else if (LocalDots.current) {
  val shapes = if (paired) ListItemDefaults.segmentedShapes(index % 2, 2) else ListItemDefaults.segmentedShapes(index, size)
  shapes.copy(selectedShape = shapes.shape)
} else ListItemDefaults.segmentedShapes(index, size)

@Composable
internal fun SettingIcon(icon: ImageVector) {
  if (LocalMetro.current) return
  if (LocalDots.current) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(36.dp).background(colors.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
      Icon(icon, null, Modifier.size(20.dp), colors.onSurface)
    }
  } else if (LocalGlass.current) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
  else Icon(icon, null)
}

@Composable
internal fun SettingSwitch(checked: Boolean) {
  if (LocalAero.current) AeroTick(checked)
  else if (LocalMetro.current) MetroToggle(checked)
  else if (LocalDots.current) {
    Switch(
      checked = checked,
      onCheckedChange = null,
      colors = SwitchDefaults.colors(checkedTrackColor = Signal, checkedThumbColor = Color.White),
    )
  } else Switch(checked = checked, onCheckedChange = null)
}

internal val styles = listOf(
  Style.Material to R.drawable.style_material,
  Style.Glass to R.drawable.style_glass,
  Style.Dots to R.drawable.style_dots,
  Style.Metro to R.drawable.style_metro,
  Style.Xmb to R.drawable.style_xmb,
  Style.Aero to R.drawable.style_aero,
  Style.Aqua to R.drawable.style_aqua,
  Style.Vita to R.drawable.style_vita,
  Style.ThreeDS to R.drawable.style_threeds,
  Style.Wii to R.drawable.style_wii,
  Style.Blades to R.drawable.style_blades,
  Style.Palm to R.drawable.style_palm,
  Style.Luna to R.drawable.style_luna,
  Style.Ios6 to R.drawable.style_ios6,
  Style.Walkman to R.drawable.style_walkman,
  Style.Ps2 to R.drawable.style_ps2,
  Style.Sense to R.drawable.style_sense,
  Style.TouchWiz to R.drawable.style_touchwiz,
  Style.Winamp to R.drawable.style_winamp,
  Style.Xbox to R.drawable.style_xbox,
  Style.Holo to R.drawable.style_holo,
  Style.Win11 to R.drawable.style_win11,
  Style.Platinum to R.drawable.style_platinum,
  Style.Win98 to R.drawable.style_win98,
  Style.Switch to R.drawable.style_switch,
  Style.Ps4 to R.drawable.style_ps4,
  Style.Ipod to R.drawable.style_ipod,
  Style.Unity to R.drawable.style_unity,
  Style.Next to R.drawable.style_next,
  Style.Newton to R.drawable.style_newton,
  Style.Beos to R.drawable.style_beos,
  Style.Mobile65 to R.drawable.style_mobile65,
  Style.Silica to R.drawable.style_silica,
  Style.Inbox to R.drawable.style_inbox,
  Style.Tape to R.drawable.style_tape,
  Style.Garmin to R.drawable.style_garmin,
  Style.Gear to R.drawable.style_gear,
  Style.Vim to R.drawable.style_vim,
  Style.S60 to R.drawable.style_s60,
  Style.Kin to R.drawable.style_kin,
  Style.Fsn to R.drawable.style_fsn,
  Style.Timescape to R.drawable.style_timescape,
  Style.Arena to R.drawable.style_arena,
  Style.Pebble to R.drawable.style_pebble,
  Style.Risc to R.drawable.style_risc,
  Style.Courier to R.drawable.style_courier,
)

@Composable
private fun Styles(active: Style, select: (Style) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val label = MaterialTheme.typography.titleSmall
  val dots = LocalDots.current
  val accent = if (dots) Signal else colors.primary
  val shape = RoundedCornerShape(if (dots) 22.dp else 18.dp)
  val scope = rememberCoroutineScope()
  val state = rememberLazyListState()
  val motion = LocalMotion.current
  val measure = rememberTextMeasurer()
  val gap = 12.dp
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val cell = with(LocalDensity.current) { measure.measure(Style.Glass.title, label).size.width.toDp() + 12.dp }.coerceAtLeast(92.dp)
    val step = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(1, styles.size)
    val width = ((maxWidth + gap) / step - gap).coerceAtMost(156.dp)
    LaunchedEffect(active, step) {
      val index = styles.indexOfFirst { it.first == active }
      val first = state.firstVisibleItemIndex
      if (index !in first until first + step) state.scrollToItem(index.coerceAtLeast(0) / step * step)
    }
    fun page(by: Int) {
      val target = (state.firstVisibleItemIndex + by * step).coerceIn(styles.indices)
      scope.launch {
        if (motion) state.animateScrollToItem(target) else state.scrollToItem(target)
      }
    }
    Column {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Heading(R.string.interface_style) }
        if (step < styles.size) {
          IconButton(onClick = { page(-1) }, enabled = state.canScrollBackward) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
          }
          IconButton(onClick = { page(1) }, enabled = state.canScrollForward) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
          }
        }
      }
      LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = state,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start)) {
        items(styles, key = { it.first.name }) { (style, preview) ->
          val selected = style == active
          val border = if (selected) accent else colors.outlineVariant
          Column(Modifier.width(width).clip(shape).selectable(selected, role = Role.RadioButton) { select(style) },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().border(if (selected) 2.dp else 1.dp, border, shape).padding(5.dp)) {
              Image(painterResource(preview), null,
                Modifier.fillMaxWidth().aspectRatio(.45f).clip(RoundedCornerShape(if (dots) 17.dp else 13.dp)))
              if (selected) Icon(Icons.Rounded.Check, null,
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp)
                  .background(accent, CircleShape).padding(4.dp),
                tint = if (dots) Color.White else colors.onPrimary)
            }
            Text(style.title, Modifier.padding(vertical = 8.dp), style = label,
              color = if (selected && !dots) accent else colors.onSurface, textAlign = TextAlign.Center)
          }
        }
      }
    }
  }
}

private class Option(val label: String, val icon: ImageVector, val selected: Boolean, val select: () -> Unit)

@Composable
private fun Options(options: List<Option>) {
  val dots = LocalDots.current
  val spacing = Arrangement.spacedBy(if (LocalGlass.current) 8.dp else ButtonGroupDefaults.ConnectedSpaceBetween)
  val track = if (dots) Modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(26.dp))
    .padding(4.dp) else Modifier
  BoxWithConstraints(Modifier.selectableGroup().then(track)) {
    val measure = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelLarge
    val width = with(LocalDensity.current) { options.maxOf { measure.measure(it.label, label).size.width }.toDp() }
    val cell = maxOf(72.dp, width + 24.dp)
    val count = when {
      cell * 4 + spacing.spacing * 3 <= maxWidth -> 4
      cell * 2 + spacing.spacing <= maxWidth -> 2
      else -> 1
    }
    Column(verticalArrangement = spacing) {
      options.chunked(count).forEach { group ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = spacing) {
          group.forEachIndexed { index, option ->
            Choice(index, group.lastIndex, option.selected, option.label, option.icon, option.select)
          }
        }
      }
    }
  }
}

@Composable
private fun RowScope.Choice(
  index: Int,
  last: Int,
  selected: Boolean,
  label: String,
  icon: ImageVector,
  select: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  if (LocalDots.current) {
    val ink = if (selected) colors.inverseOnSurface else colors.onSurface
    Column(
      Modifier.weight(1f).fillMaxHeight().heightIn(min = 60.dp)
        .clip(RoundedCornerShape(22.dp)).background(if (selected) colors.inverseSurface else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = select)
        .padding(horizontal = 4.dp, vertical = 7.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
      Icon(icon, null, Modifier.size(22.dp), tint = if (selected) Signal else ink)
      Text(label, color = ink, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
    return
  }
  ToggleButton(
    checked = selected,
    onCheckedChange = { select() },
    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = if (LocalGlass.current) 60.dp else 68.dp)
      .crystal(selected = selected).semantics { role = Role.RadioButton },
    shapes = when (index) {
      0 -> if (last == 0) ToggleButtonDefaults.shapesFor(68.dp) else ButtonGroupDefaults.connectedLeadingButtonShapes()
      last -> ButtonGroupDefaults.connectedTrailingButtonShapes()
      else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    },
    colors = ToggleButtonDefaults.colors(
      containerColor = colors.surfaceContainer.panel(),
      contentColor = colors.onSurface,
      checkedContainerColor = colors.primary.panel(),
      checkedContentColor = colors.onPrimary,
    ),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = if (LocalGlass.current) 6.dp else 10.dp),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Icon(icon, null, Modifier.size(22.dp))
      Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
  }
}

internal data class Theme(
  val mode: ThemeMode,
  @StringRes val title: Int,
  @StringRes val description: Int,
  val icon: ImageVector,
)

internal val themes = listOf(
  Theme(ThemeMode.System, R.string.theme_system, R.string.settings_theme_system_desc, Icons.Rounded.BrightnessAuto),
  Theme(ThemeMode.Light, R.string.settings_theme_light, R.string.settings_theme_light_desc, Icons.Rounded.LightMode),
  Theme(ThemeMode.Dark, R.string.settings_theme_dark, R.string.settings_theme_dark_desc, Icons.Rounded.DarkMode),
  Theme(ThemeMode.Amoled, R.string.amoled, R.string.settings_theme_dark_desc, Icons.Rounded.Brightness1),
)

@Composable
private fun Heading(@StringRes title: Int) {
  if (LocalDots.current) {
    Text(
      stringResource(title),
      Modifier.padding(start = 12.dp, top = 20.dp, bottom = 10.dp).semantics { heading() },
      style = MaterialTheme.typography.titleSmall,
      fontFamily = FontFamily.Monospace,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  Text(
    stringResource(title),
    Modifier.padding(start = 8.dp, top = if (LocalGlass.current) 12.dp else 20.dp, bottom = 10.dp).semantics { heading() },
    style = if (LocalGlass.current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
  )
}

@Composable
internal fun SettingsPage(
  @StringRes title: Int,
  onBack: () -> Unit,
  modifier: Modifier,
  scrollable: Boolean = true,
  content: @Composable () -> Unit,
) {
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val glass = LocalGlass.current
  val dots = LocalDots.current
  val backdrop = rememberGlass()
  val scroll = rememberScrollState()
  val fixed = glass || LocalMetro.current || LocalAero.current || com.local.filemanager.ui.theme.LocalAqua.current
  Scaffold(
    modifier = (if (fixed) modifier else modifier.nestedScroll(behavior.nestedScrollConnection)).ground(),
    containerColor = MaterialTheme.colorScheme.background.panel(),
    topBar = {
      if (com.local.filemanager.ui.theme.LocalAqua.current) AquaHeading(stringResource(title), onBack)
      else if (LocalAero.current) AeroHeading(stringResource(title), onBack)
      else if (LocalMetro.current) MetroHeading(stringResource(title), onBack)
      else if (glass) {
        Row(
          Modifier.fillMaxWidth().veil(backdrop)
            .statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack, modifier = Modifier.glass(backdrop)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.navigate_up), Modifier.size(32.dp))
          }
          val fade = if (scrollable) Modifier.collapse(scroll) else Modifier
          Text(
            stringResource(title), Modifier.weight(1f).padding(end = 48.dp).then(fade),
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
          )
        }
      } else MediumFlexibleTopAppBar(
        title = {
          if (dots) DotTitle(stringResource(title)) else Text(stringResource(title))
        },
        navigationIcon = {
          if (dots) IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          } else FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    val top = padding.calculateTopPadding()
    val inset = if (glass) Modifier.padding(bottom = padding.calculateBottomPadding()) else Modifier.padding(padding)
    Box(Modifier.fillMaxSize().then(inset).source(backdrop).ground(), contentAlignment = Alignment.TopCenter) {
      Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth()
          .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier.fillMaxHeight())
          .padding(start = 16.dp, end = 16.dp, top = if (glass) top else 0.dp, bottom = if (scrollable) 24.dp else 0.dp),
      ) {
        if (glass && scrollable) Text(
          stringResource(title), Modifier.padding(start = 4.dp).semantics { heading() },
          style = MaterialTheme.typography.displaySmall,
        )
        content()
      }
    }
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
fun SettingsScreenPreview() {
  FileManagerTheme {
    SettingsContent(
      themeMode = ThemeMode.System,
      transitionMode = TransitionMode.Fade,
      appLanguage = AppLanguage.System,
      versionName = "1.5",
      onSelectTheme = {},
      onSelectTransition = {},
      onOpenLanguages = {},
      onBack = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
fun SettingsScreenDarkPreview() {
  FileManagerTheme(darkTheme = true) {
    SettingsContent(
      themeMode = ThemeMode.Dark,
      transitionMode = TransitionMode.Instant,
      appLanguage = AppLanguage.saved("ro-RO"),
      versionName = "1.5",
      onSelectTheme = {},
      onSelectTransition = {},
      onOpenLanguages = {},
      onBack = {},
    )
  }
}
