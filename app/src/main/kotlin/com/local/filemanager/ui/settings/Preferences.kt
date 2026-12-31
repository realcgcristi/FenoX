package com.local.filemanager.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaRadio as RadioButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.ui.browser.CustomizeToolbar
import com.local.filemanager.ui.browser.KeyboardHelp
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.*

@Composable
internal fun AquaHeading(title: String, back: () -> Unit, root: Boolean = false) {
  val edge = if (LocalConsole.current != null) MaterialTheme.colorScheme.surfaceContainer else if (AquaNight) Color(0xFF626368) else Color(0xFFE9E9E9)
  Column(Modifier.background(edge).statusBarsPadding()) {
    AquaTitle(title)
    AquaBar {
      AquaTool(R.string.navigate_up, back) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null) }
      Text(stringResource(if (root) R.string.home else R.string.settings),
        Modifier.clickable(onClick = back).padding(horizontal = 10.dp, vertical = 14.dp),
        style = MaterialTheme.typography.titleSmall)
    }
  }
}

private class Preference(@param:StringRes val title: Int, val icon: String, val open: () -> Unit)

@Composable
private fun Pane(@StringRes section: Int, items: List<Preference>) {
  val colors = MaterialTheme.colorScheme
  val console = LocalConsole.current
  if (console != null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 15.dp),
      verticalArrangement = Arrangement.spacedBy(7.dp)) {
      Text(stringResource(section), Modifier.padding(start = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = colors.primary)
      items.forEach { item ->
        val shape = RoundedCornerShape(console.radius())
        Row(Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.outlineVariant, shape)
          .clickable(role = Role.Button, onClick = item.open).heightIn(min = 55.dp).padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          AquaIcon(item.icon, Modifier.size(40.dp))
          Text(stringResource(item.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.primary)
        }
      }
    }
    return
  }
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 14.dp)) {
    Text(stringResource(section), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    HorizontalDivider(Modifier.padding(top = 4.dp), color = colors.outlineVariant)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val n = (maxWidth.value / (88f * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 5)
      Column {
        items.chunked(n).forEach { group ->
          Row(Modifier.fillMaxWidth()) {
            for (item in group) {
              Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = item.open).padding(6.dp, 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                AquaIcon(item.icon, Modifier.size(50.dp))
                Text(stringResource(item.title), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
              }
            }
            if (group.size < n) Spacer(Modifier.weight((n - group.size).toFloat()))
          }
        }
      }
    }
  }
}

@Composable
private fun Tick(@StringRes title: Int, active: Boolean, change: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(active, role = Role.Checkbox, onValueChange = change)
    .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    AquaMark(active)
    Text(stringResource(title), Modifier.padding(start = 9.dp), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun Picker(prefs: SettingsStore) {
  val tint by prefs.tint.collectAsStateWithLifecycle()
  val colors = MaterialTheme.colorScheme
  BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
    val n = (maxWidth.value / (116f * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Style.entries.chunked(n).forEach { group ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          for (style in group) {
            val active = style == (LocalConsole.current ?: Style.Aqua)
            val shape = RoundedCornerShape(6.dp)
            Column(Modifier.weight(1f).border(if (active) 2.dp else 1.dp,
              if (active) colors.primary else colors.outlineVariant, shape).background(colors.surface, shape)
              .selectable(active, role = Role.RadioButton) { prefs.style(style) }.padding(vertical = 8.dp),
              horizontalAlignment = Alignment.CenterHorizontally) {
              Sample(style, glassColors.getOrElse(tint) { glassColors.first() })
              Text(style.title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                color = if (active) colors.primary else colors.onSurface)
            }
          }
          if (group.size < n) Spacer(Modifier.weight((n - group.size).toFloat()))
        }
      }
    }
  }
}

@Composable
internal fun Preferences(
  mode: ThemeMode, transition: TransitionMode, language: AppLanguage, version: String,
  theme: (ThemeMode) -> Unit, motion: (TransitionMode) -> Unit, languages: () -> Unit, back: () -> Unit,
  modifier: Modifier, prefs: SettingsStore,
) {
  val colors = MaterialTheme.colorScheme
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val panel = LocalPanel.current
  var page by rememberSaveable { mutableIntStateOf(0) }
  fun up() { if (page == 0) back() else page = 0 }
  BackHandler(page != 0) { up() }
  Scaffold(modifier, containerColor = colors.surfaceContainer, topBar = {
    AquaHeading(stringResource(if (page == 0) R.string.settings else page), ::up, root = page == 0)
  }) { padding ->
    key(page) {
      Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 690.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
          when (page) {
            R.string.interface_style -> Box(Modifier.padding(14.dp)) { Picker(prefs) }
            R.string.settings_appearance -> {
              Column(Modifier.padding(14.dp).selectableGroup().background(colors.surface, RoundedCornerShape(6.dp))) {
                for (choice in themes) {
                  Row(Modifier.fillMaxWidth().selectable(choice.mode == mode, role = Role.RadioButton) { theme(choice.mode) },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(choice.mode == mode, null, Modifier.padding(12.dp))
                    Text(stringResource(choice.title))
                  }
                }
              }
              Tick(R.string.compact_mode, compact, prefs::compact)
              com.local.filemanager.ui.player.ResumePlayback()
              if (LocalConsole.current != null) {
                val sounds by prefs.sounds.collectAsStateWithLifecycle()
                Tick(R.string.interface_sounds, sounds, prefs::sounds)
              }
              Tick(R.string.settings_transitions, transition == TransitionMode.Fade) {
                motion(if (it) TransitionMode.Fade else TransitionMode.Instant)
              }
            }
            R.string.settings_about -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.titleLarge)
              Text(stringResource(R.string.settings_made_by))
              Text(stringResource(R.string.settings_original))
              Text(stringResource(R.string.settings_privacy))
            }
            R.string.check_updates -> Column(Modifier.padding(16.dp)) { Updates() }
            else -> {
              Pane(R.string.settings_appearance, listOf(
                Preference(R.string.interface_style, "preferences") { page = R.string.interface_style },
                Preference(R.string.settings_appearance, "appearance") { page = R.string.settings_appearance },
                Preference(R.string.toolbar, "settings") { panel { CustomizeToolbar(prefs, it) } },
              ))
              Pane(R.string.settings_language, listOf(
                Preference(R.string.settings_language, "language", languages),
                Preference(R.string.ocr_packs, "text") { panel { OcrLanguages(it) } },
                Preference(R.string.shortcuts, "tags") { panel { KeyboardHelp(it) } },
              ))
              Text(language.label(), Modifier.padding(horizontal = 16.dp), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
              Pane(R.string.settings_about, listOf(
                Preference(R.string.settings_about, "details") { page = R.string.settings_about },
                Preference(R.string.whats_new, "recent") { panel { WhatsNew(version, it) } },
                Preference(R.string.check_updates, "update") { page = R.string.check_updates },
              ))
            }
          }
        }
      }
    }
  }
}
