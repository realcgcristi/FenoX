package com.local.filemanager.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.ui.theme.FileManagerTheme

@Composable
fun LanguageSettingsScreen(
  appLanguage: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LanguageSettingsContent(
    appLanguage = appLanguage,
    onSelectLanguage = onSelectLanguage,
    onBack = onBack,
    modifier = modifier,
  )
}

@Composable
internal fun LanguageSettingsContent(
  appLanguage: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  SettingsPage(R.string.settings_language, onBack, modifier) {
    Column(
      Modifier.padding(top = 16.dp).selectableGroup(),
      verticalArrangement = Arrangement.spacedBy(if (LocalGlass.current) 5.dp else ListItemDefaults.SegmentedGap),
    ) {
      val colors = settingsColors()
      AppLanguage.entries.forEachIndexed { index, language ->
        val selected = appLanguage == language
        SegmentedListItem(
          modifier = Modifier.crystal(rowShape),
          selected = selected,
          onClick = { onSelectLanguage(language) },
          shapes = ListItemDefaults.segmentedShapes(index, AppLanguage.entries.size),
          colors = colors,
          supportingContent = if (language == AppLanguage.System) {
            { Text(stringResource(R.string.language_system_desc)) }
          } else null,
          trailingContent = { RadioButton(selected, onClick = null) },
        ) { Text(stringResource(language.labelRes())) }
      }
    }
  }
}

internal fun AppLanguage.labelRes(): Int = when (this) {
  AppLanguage.System -> R.string.language_system
  AppLanguage.English -> R.string.language_english
  AppLanguage.SimplifiedChinese -> R.string.language_chinese
  AppLanguage.Romanian -> R.string.language_romanian
  AppLanguage.Russian -> R.string.language_russian
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
fun LanguageSettingsPreview() {
  FileManagerTheme(darkTheme = true) {
    LanguageSettingsContent(
      appLanguage = AppLanguage.Russian,
      onSelectLanguage = {},
      onBack = {},
    )
  }
}
