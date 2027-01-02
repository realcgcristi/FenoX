package com.local.filemanager.ui.icons

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.theme.ActionButton
import java.io.File

private val colors = listOf(
  Color.Unspecified, Color(0xFFC5414B), Color(0xFFDE7926), Color(0xFFE7B832),
  Color(0xFF359360), Color(0xFF148991), Color(0xFF456CDE), Color(0xFF9255C9),
)

private val hues = listOf(R.string.theme_system, R.string.markup_red, R.string.metro_orange, R.string.markup_yellow,
  R.string.markup_green, R.string.metro_teal, R.string.markup_blue, R.string.metro_purple)

private val labels = listOf(
  R.string.properties_type_folder, R.string.meta_camera, R.string.cat_downloads, R.string.cat_video,
  R.string.cat_audio, R.string.cat_images, R.string.cat_documents, R.string.cat_archives,
  R.string.cat_others, R.string.cat_apps,
)

@Composable
internal fun StyledFolder(path: String, modifier: Modifier, content: @Composable () -> Unit) {
  val settings = SettingsStore.get(LocalContext.current)
  val style = settings.style(path)
  val icon = style?.let { FolderBadge.entries.getOrNull(it / 10) }
  val color = style?.let { colors.getOrNull(it % 10) }
  if (icon == null || color == null) content() else FolderRowIcon(modifier, icon, color)
}

@Composable
internal fun FolderStyle(path: String, dismiss: () -> Unit) {
  val settings = SettingsStore.get(LocalContext.current)
  val style = settings.style(path) ?: 0
  var cascade by remember(path) { mutableStateOf(settings.cascade(path)) }
  var hidden by remember(path) { mutableStateOf(settings.omitted(path)) }
  var mask by remember(path) { mutableIntStateOf(settings.previewRules.value[path] ?: 0) }
  val inherited = File(path).parent?.let(settings::mask) ?: 0
  var icon by remember { mutableIntStateOf(style / 10) }
  var color by remember { mutableIntStateOf(style % 10) }
  BrowserSheet(File(path).name, dismiss) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
      FolderRowIcon(Modifier.size(84.dp), FolderBadge.entries[icon], colors[color])
      FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.Center) {
        FolderBadge.entries.forEach { badge ->
          val label = stringResource(labels[badge.ordinal])
          FilledTonalIconToggleButton(checked = icon == badge.ordinal, onCheckedChange = { icon = badge.ordinal }) {
            Box(Modifier.semantics { contentDescription = label }) {
              FolderRowIcon(Modifier.size(30.dp), badge, LocalContentColor.current)
            }
          }
        }
      }
      Swatches(color) { color = it }
      com.local.filemanager.ui.browser.Choice(R.string.folder_inherit, cascade) { cascade = it }
      settings.inherited(path)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
      Text(stringResource(R.string.icons_only), style = MaterialTheme.typography.titleSmall)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for ((bit, name) in listOf(1 to "PDF", 2 to stringResource(R.string.blades_media), 4 to "APK")) {
          FilterChip((mask or inherited) and bit != 0, { mask = mask xor bit }, label = { Text(name) },
            enabled = inherited and bit == 0)
        }
      }
      if (path != android.os.Environment.getExternalStorageDirectory().path) {
        com.local.filemanager.ui.browser.Choice(R.string.folder_omit, hidden) { hidden = it }
        if (hidden) com.local.filemanager.ui.browser.Published(path)
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
      TextButton({ settings.style(path, null); settings.defaults(path); settings.previews(path, 0); dismiss() }, Modifier.weight(1f, fill = false)) {
        Text(stringResource(R.string.reset_layout))
      }
      ActionButton({ settings.style(path, icon * 10 + color); settings.cascade(path, cascade); settings.omit(path, hidden); settings.previews(path, mask); dismiss() }) {
        Text(stringResource(R.string.editor_save))
      }
    }
  }
}

internal fun swatch(index: Int, fallback: Color): Color =
  colors.getOrElse(index) { Color.Unspecified }.takeOrElse { fallback }

@Composable
internal fun Swatches(color: Int, onChange: (Int) -> Unit) {
  Text(stringResource(R.string.folder_color), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
  FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.Center) {
    colors.forEachIndexed { index, tone ->
      val label = if (index == 0) stringResource(R.string.theme_system)
        else stringResource(hues[index]) + " #" + tone.toArgb().toUInt().toString(16).takeLast(6).uppercase()
      IconToggleButton(checked = color == index, onCheckedChange = { onChange(index) }) {
        val fill = tone.takeOrElse { MaterialTheme.colorScheme.onSurface }
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.Circle, label, Modifier.size(38.dp), tint = fill)
          if (color == index) Icon(Icons.Rounded.Check, null, Modifier.size(21.dp),
            tint = if (fill.luminance() > .179f) Color.Black else Color.White)
        }
      }
    }
  }
}
