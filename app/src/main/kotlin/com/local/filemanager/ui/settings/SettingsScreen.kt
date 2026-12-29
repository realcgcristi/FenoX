package com.local.filemanager.ui.settings

import androidx.annotation.StringRes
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
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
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
import com.local.filemanager.R
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.ThemeMode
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
    }.getOrNull() ?: "1.3"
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
  val colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
  val gap = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
  val fade = transitionMode == TransitionMode.Fade

  SettingsPage(R.string.settings, onBack, modifier) {
    Heading(R.string.settings_appearance)
    Row(
      Modifier.selectableGroup().height(IntrinsicSize.Min),
      horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
      themes.forEachIndexed { index, theme ->
        Choice(index, themes.lastIndex, theme.mode == themeMode, stringResource(theme.title), theme.icon) {
          onSelectTheme(theme.mode)
        }
      }
    }
    Text(
      stringResource(themes.first { it.mode == themeMode }.description),
      Modifier.padding(start = 8.dp, top = 8.dp),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(Modifier.padding(top = 20.dp), verticalArrangement = gap) {
      SegmentedListItem(
        modifier = Modifier.semantics { role = Role.Switch },
        checked = fade,
        onCheckedChange = { onSelectTransition(if (it) TransitionMode.Fade else TransitionMode.Instant) },
        shapes = ListItemDefaults.segmentedShapes(0, 2),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Animation, null) },
        supportingContent = {
          Text(stringResource(if (fade) R.string.settings_transition_fade_desc else R.string.settings_transition_instant_desc))
        },
        trailingContent = { Switch(checked = fade, onCheckedChange = null) },
      ) { Text(stringResource(R.string.settings_transitions)) }
      SegmentedListItem(
        onClick = onOpenLanguages,
        shapes = ListItemDefaults.segmentedShapes(1, 2),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Translate, null) },
        supportingContent = { Text(stringResource(appLanguage.labelRes())) },
        trailingContent = { ChevronRightGlyph() },
      ) { Text(stringResource(R.string.settings_language)) }
    }

    Heading(R.string.settings_about)
    Column(verticalArrangement = gap) {
      SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 2),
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
        shapes = ListItemDefaults.segmentedShapes(1, 2),
        colors = colors,
        leadingContent = { Icon(Icons.Rounded.Lock, null) },
      ) { Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium) }
    }
    Updates(versionName)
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
  ToggleButton(
    checked = selected,
    onCheckedChange = { select() },
    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 68.dp).semantics { role = Role.RadioButton },
    shapes = when (index) {
      0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
      last -> ButtonGroupDefaults.connectedTrailingButtonShapes()
      else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    },
    colors = ToggleButtonDefaults.colors(
      containerColor = colors.surfaceContainer,
      contentColor = colors.onSurface,
      checkedContainerColor = colors.primary,
      checkedContentColor = colors.onPrimary,
    ),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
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
)

@Composable
private fun Heading(@StringRes title: Int) {
  Text(
    stringResource(title),
    Modifier.padding(start = 8.dp, top = 20.dp, bottom = 10.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
  )
}

@Composable
internal fun SettingsPage(
  @StringRes title: Int,
  onBack: () -> Unit,
  modifier: Modifier,
  content: @Composable () -> Unit,
) {
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  Scaffold(
    modifier = modifier.nestedScroll(behavior.nestedScrollConnection),
    topBar = {
      MediumFlexibleTopAppBar(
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
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
      Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
          .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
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
      versionName = "1.3",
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
      appLanguage = AppLanguage.Romanian,
      versionName = "1.3",
      onSelectTheme = {},
      onSelectTransition = {},
      onOpenLanguages = {},
      onBack = {},
    )
  }
}
