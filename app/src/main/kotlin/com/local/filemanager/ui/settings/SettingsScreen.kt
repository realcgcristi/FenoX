package com.local.filemanager.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Category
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalOpaque
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.source
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import androidx.compose.material.icons.rounded.Grain
import com.local.filemanager.ui.theme.LocalDots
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
  val opaque = LocalOpaque.current
  val colors = settingsColors()
  val gap = Arrangement.spacedBy(if (glass) 5.dp else ListItemDefaults.SegmentedGap)
  val spacing = Arrangement.spacedBy(if (glass) 8.dp else ButtonGroupDefaults.ConnectedSpaceBetween)
  val context = LocalContext.current
  val prefs = remember(context) { SettingsStore.get(context) }
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val panel = LocalPanel.current
  val rows = if (glass) 7 else 6
  val language = currentOcr()

  SettingsPage(R.string.settings, onBack, modifier) {
    Heading(R.string.settings_appearance)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.selectableGroup()) {
      val count = if (maxWidth.value / androidx.compose.ui.platform.LocalDensity.current.fontScale < 400f) 2 else 4
      Column(verticalArrangement = spacing) {
        themes.chunked(count).forEach { group ->
          Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = spacing) {
            group.forEachIndexed { index, theme ->
              Choice(index, group.lastIndex, theme.mode == themeMode, stringResource(theme.title), theme.icon) {
                onSelectTheme(theme.mode)
              }
            }
          }
        }
      }
    }
    Text(
      stringResource(themes.first { it.mode == themeMode }.description),
      Modifier.padding(start = 8.dp, top = 8.dp),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Heading(R.string.interface_style)
    Row(
      Modifier.selectableGroup().height(IntrinsicSize.Min),
      horizontalArrangement = spacing,
    ) {
      Choice(0, 2, !glass && !LocalDots.current, "Material 3", Icons.Rounded.Category) { prefs.style(Style.Material) }
      Choice(1, 2, glass, "Liquid Glass", Icons.Rounded.BlurOn) { prefs.style(Style.Glass) }
      Choice(2, 2, LocalDots.current, "Nothing OS", Icons.Rounded.Grain) { prefs.style(Style.Dots) }
    }
    Column(Modifier.padding(top = if (glass) 12.dp else 16.dp), verticalArrangement = gap) {
      if (glass) {
        SegmentedListItem(
          modifier = Modifier.crystal(rowShape).semantics { role = Role.Switch },
          checked = opaque,
          onCheckedChange = prefs::opaque,
          shapes = ListItemDefaults.segmentedShapes(0, rows),
          colors = colors,
          leadingContent = { Icon(Icons.Rounded.BlurOff, null) },
          trailingContent = { Switch(checked = opaque, onCheckedChange = null) },
        ) { Text(stringResource(R.string.reduce_transparency)) }
      }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape).semantics { role = Role.Switch },
        checked = compact,
        onCheckedChange = prefs::compact,
        shapes = ListItemDefaults.segmentedShapes(rows - 6, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.DensitySmall, null) },
        supportingContent = { Text(stringResource(R.string.compact_description)) },
        trailingContent = { Switch(checked = compact, onCheckedChange = null) },
      ) { Text(stringResource(R.string.compact_mode)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape).semantics { role = Role.Switch },
        checked = fade,
        onCheckedChange = { onSelectTransition(if (it) TransitionMode.Fade else TransitionMode.Instant) },
        shapes = ListItemDefaults.segmentedShapes(rows - 5, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Animation, null) },
        supportingContent = {
          Text(stringResource(if (fade) R.string.settings_transition_fade_desc else R.string.settings_transition_instant_desc))
        },
        trailingContent = { Switch(checked = fade, onCheckedChange = null) },
      ) { Text(stringResource(R.string.settings_transitions)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = onOpenLanguages,
        shapes = ListItemDefaults.segmentedShapes(rows - 4, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Translate, null) },
        supportingContent = { Text(appLanguage.label()) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.settings_language)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = { panel { close -> OcrLanguages(close) } },
        shapes = ListItemDefaults.segmentedShapes(rows - 3, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.DocumentScanner, null) },
        supportingContent = { Text(language?.native() ?: stringResource(R.string.loading)) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.ocr_packs)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = { panel { close -> CustomizeToolbar(prefs, close) } },
        shapes = ListItemDefaults.segmentedShapes(rows - 2, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Tune, null) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.toolbar)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = { panel { close -> KeyboardHelp(close) } },
        shapes = ListItemDefaults.segmentedShapes(rows - 1, rows),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Keyboard, null) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.shortcuts)) }
    }

    Heading(R.string.settings_about)
    Column(verticalArrangement = gap) {
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        shapes = ListItemDefaults.segmentedShapes(0, 3),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Info, null) },
        supportingContent = {
          Column {
            Text(stringResource(R.string.settings_version, versionName))
            Text(stringResource(R.string.settings_made_by))
            Text(stringResource(R.string.settings_original))
          }
        },
      ) { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = { panel { close -> WhatsNew(versionName, close) } },
        shapes = ListItemDefaults.segmentedShapes(1, 3),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.NewReleases, null) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.whats_new)) }
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        shapes = ListItemDefaults.segmentedShapes(2, 3),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Lock, null) },
      ) { Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium) }
    }
    Updates()
  }
}

internal val rowShape = RoundedCornerShape(20.dp)

@Composable
internal fun settingsColors() = ListItemDefaults.segmentedColors(
  containerColor = MaterialTheme.colorScheme.surfaceContainer.panel(),
  selectedContainerColor = Color.Unspecified.panel(),
)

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
  ToggleButton(
    checked = selected,
    onCheckedChange = { select() },
    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = if (LocalGlass.current) 60.dp else 68.dp)
      .crystal(selected = selected).semantics { role = Role.RadioButton },
    shapes = when (index) {
      0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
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

private data class Theme(
  val mode: ThemeMode,
  @StringRes val title: Int,
  @StringRes val description: Int,
  val icon: ImageVector,
)

private val themes = listOf(
  Theme(ThemeMode.System, R.string.theme_system, R.string.settings_theme_system_desc, Icons.Rounded.BrightnessAuto),
  Theme(ThemeMode.Light, R.string.settings_theme_light, R.string.settings_theme_light_desc, Icons.Rounded.LightMode),
  Theme(ThemeMode.Dark, R.string.settings_theme_dark, R.string.settings_theme_dark_desc, Icons.Rounded.DarkMode),
  Theme(ThemeMode.Amoled, R.string.amoled, R.string.settings_theme_dark_desc, Icons.Rounded.Brightness1),
)

@Composable
private fun Heading(@StringRes title: Int) {
  Text(
    stringResource(title),
    Modifier.padding(start = 8.dp, top = if (LocalGlass.current) 12.dp else 20.dp, bottom = 10.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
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
  val backdrop = rememberGlass()
  Scaffold(
    modifier = (if (glass) modifier else modifier.nestedScroll(behavior.nestedScrollConnection)).ground(),
    containerColor = MaterialTheme.colorScheme.background.panel(),
    topBar = {
      if (glass) {
        Row(
          Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
            .statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack, modifier = Modifier.glass(backdrop)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
          Text(
            stringResource(title), Modifier.weight(1f).padding(end = 48.dp),
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
          )
        }
      } else MediumFlexibleTopAppBar(
        title = { Text(stringResource(title)) },
        navigationIcon = {
          FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    val top = padding.calculateTopPadding()
    val inset = if (glass) Modifier.padding(bottom = padding.calculateBottomPadding()) else Modifier.padding(padding)
    Box(Modifier.fillMaxSize().then(inset), contentAlignment = Alignment.TopCenter) {
      Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().source(backdrop)
          .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier.fillMaxHeight())
          .padding(start = 16.dp, end = 16.dp, top = if (glass) top else 0.dp, bottom = if (scrollable) 24.dp else 0.dp),
      ) { content() }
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
