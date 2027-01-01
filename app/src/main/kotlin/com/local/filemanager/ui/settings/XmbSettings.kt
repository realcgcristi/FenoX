package com.local.filemanager.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.CustomizeToolbar
import com.local.filemanager.ui.browser.KeyboardHelp
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.theme.*

@Composable
internal fun XmbSettings(
  mode: ThemeMode, transition: TransitionMode, language: AppLanguage, version: String,
  theme: (ThemeMode) -> Unit, motion: (TransitionMode) -> Unit, languages: () -> Unit, back: () -> Unit,
  modifier: Modifier, prefs: SettingsStore,
) {
  val memory = com.local.filemanager.playback.PlaybackMemory.get(androidx.compose.ui.platform.LocalContext.current)
  val resume by memory.enabled.collectAsStateWithLifecycle()
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val sounds by prefs.sounds.collectAsStateWithLifecycle()
  val original by prefs.original.collectAsStateWithLifecycle()
  val accent = LocalWave.current
  val panel = LocalPanel.current
  val pack = currentOcr()
  var menu by rememberSaveable { mutableIntStateOf(0) }
  val appearance = Channel(R.string.settings_appearance, R.drawable.xmb_theme_setting, listOf(
    ChannelItem(stringResource(R.string.interface_style), R.drawable.xmb_display_setting, Style.Xmb.title) {
      menu = R.string.interface_style
    },
    ChannelItem(stringResource(R.string.search), R.drawable.xmb_display_setting, stringResource(R.string.interface_style), open = stylesMenu(prefs)),
    ChannelItem(stringResource(R.string.launcher_icon), R.drawable.xmb_display_setting, stringResource(R.string.images_original),
      value = original) { prefs.original(!original) },
    ChannelItem(stringResource(R.string.metro_accent), R.drawable.xmb_theme_setting, stringResource(accents[accent].first)) {
      menu = R.string.metro_accent
    },
    ChannelItem(stringResource(R.string.settings_appearance), R.drawable.xmb_system_setting,
      stringResource(themes.first { it.mode == mode }.title)) { menu = R.string.settings_appearance },
    ChannelItem(stringResource(R.string.compact_mode), R.drawable.xmb_accessory, value = compact) { prefs.compact(!compact) },
    ChannelItem(stringResource(R.string.interface_sounds), R.drawable.xmb_mp_volume, value = sounds) { prefs.sounds(!sounds) },
    ChannelItem(stringResource(R.string.settings_transitions), R.drawable.xmb_music_setting,
      value = transition != TransitionMode.Instant) {
      motion(if (transition == TransitionMode.Instant) TransitionMode.Fade else TransitionMode.Instant)
    },
  ))
  val system = Channel(R.string.theme_system, R.drawable.xmb_setting, listOf(
    ChannelItem(stringResource(R.string.settings_language), R.drawable.xmb_network_setting, language.label(), open = languages),
    ChannelItem(stringResource(R.string.media_resume), R.drawable.xmb_music_setting, value = resume) { memory.enable(!resume) },
    ChannelItem(stringResource(R.string.ocr_packs), R.drawable.xmb_download,
      pack?.native() ?: stringResource(R.string.loading)) { panel { OcrLanguages(it) } },
    ChannelItem(stringResource(R.string.toolbar), R.drawable.xmb_setting) { panel { CustomizeToolbar(prefs, it) } },
    ChannelItem(stringResource(R.string.shortcuts), R.drawable.xmb_accessory) { panel { KeyboardHelp(it) } },
    ChannelItem(stringResource(R.string.setup_title), R.drawable.xmb_savedata) { panel { Setup(it) } },
  ))
  val about = Channel(R.string.settings_about, R.drawable.xmb_tex_info, listOf(
    ChannelItem(stringResource(R.string.whats_new), R.drawable.xmb_whatsnew,
      stringResource(R.string.settings_version, version)) { panel { WhatsNew(version, it) } },
  )) {
    Column(Modifier.padding(end = 16.dp, start = 6.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
      Text(stringResource(R.string.settings_made_by))
      Text(stringResource(R.string.settings_original))
      Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium)
      Updates()
    }
  }
  Crossbar(listOf(system, appearance, about), 1, modifier, back = back) {
    PromptKey(R.drawable.xmb_glyph_circle, R.string.player_back, back)
  }
  if (menu != 0) Options({ menu = 0 }) {
    Text(stringResource(menu), Modifier.padding(14.dp), style = MaterialTheme.typography.titleLarge)
    @Composable
    fun choice(label: String, active: Boolean, swatch: Int? = null, select: () -> Unit) {
      DropdownMenuItem(
        text = { Text(label) }, modifier = Modifier.semantics { selected = active },
        leadingIcon = if (swatch == null) null else ({
          Spacer(Modifier.size(18.dp).background(waves[swatch], CircleShape))
        }),
        trailingIcon = if (active) ({ Symbol(R.drawable.xmb_glyph_cross, Modifier.size(21.dp)) }) else null,
        onClick = { menu = 0; select() },
      )
    }
    when (menu) {
      R.string.interface_style -> for (style in Style.entries) choice(style.title, style == Style.Xmb) { prefs.style(style) }
      R.string.metro_accent -> for (index in waves.indices) choice(stringResource(accents[index].first), index == accent, index) {
        prefs.wave(index)
      }
      R.string.settings_appearance -> for (option in themes) choice(stringResource(option.title), option.mode == mode) {
        theme(option.mode)
      }
    }
  }
}
