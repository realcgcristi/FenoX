package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.theme.appearance
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalSounds

@Composable
internal fun ConsoleHeading31(style: Style, title: String, back: () -> Unit) {
  val sony = style == Style.Ps4
  val ink = if (sony) Color.White else MaterialTheme.colorScheme.onSurface
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val label = stringResource(R.string.player_back)
  Column(Modifier.fillMaxWidth().background(if (sony) Color(0xff063586) else MaterialTheme.colorScheme.surface)
    .statusBarsPadding().padding(horizontal = 12.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
      if (sony) Ps4Icon("settings", Modifier.size(36.dp)) else HorizonMark("settings", Modifier.size(44.dp), ink)
      Text(title, Modifier.padding(horizontal = 8.dp).weight(1f).semantics { heading() },
        style = if (sony) orbitType else horizonType, color = ink, fontSize = if (sony) 25.sp else 20.sp,
        lineHeight = 28.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Box(Modifier.size(48.dp).background(if (down) ink.copy(.12f) else Color.Transparent)
        .clickable(source, null, role = Role.Button, onClick = back), contentAlignment = Alignment.Center) {
        Image(painterResource(if (sony) R.drawable.xmb_glyph_circle else R.drawable.switch31_key_b),
          label, Modifier.size(if (sony) 28.dp else 36.dp),
          colorFilter = if (sony) null else androidx.compose.ui.graphics.ColorFilter.tint(ink))
      }
    }
    if (!sony) Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink))
  }
}

@Composable
internal fun Console31(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  if (sections.isEmpty()) return
  val sony = style == Style.Ps4
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val language by store.appLanguage.collectAsStateWithLifecycle()
  val mode by store.themeMode.collectAsStateWithLifecycle()
  val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  var selected by rememberSaveable(style) { mutableIntStateOf(sections.first().second.firstOrNull()?.title ?: 0) }
  val colors = MaterialTheme.colorScheme
  val ink = if (sony) Color.White else colors.onSurface
  val accent = if (sony) Color(0xffbfebff) else horizonAccent(AquaNight)
  val sound = LocalSounds.current
  val type = if (sony) orbitType else horizonType

  @Composable
  fun entry(item: Preference) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val lit = item.title == selected || down
    val detail = when (item.title) {
      R.string.interface_style -> style.title
      R.string.settings_appearance -> stringResource(themes.first { it.mode == style.appearance(mode) }.title)
      R.string.settings_language -> language.label()
      R.string.settings_about -> stringResource(R.string.settings_version, version)
      else -> null
    }
    val field = if (sony) {
      if (lit) Modifier.border(2.dp, Color.White).background(Color.White.copy(if (down) .23f else .09f))
      else Modifier.background(Color.Black.copy(.1f))
    } else Modifier.horizonFrame(lit).padding(2.dp).background(when {
      down -> accent.copy(.22f)
      lit -> accent.copy(.06f)
      else -> Color.Transparent
    })
    Row(Modifier.fillMaxWidth().then(field).onFocusChanged {
      if (it.isFocused && item.title != selected) {
        selected = item.title
        sound?.move()
      }
    }.clickable(source, null, role = Role.Button) {
      selected = item.title
      item.open()
    }.heightIn(min = if (sony) 54.dp else 50.dp).padding(horizontal = 13.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      if (sony) {
        val art = when (item.title) {
          R.string.interface_style -> "new"
          R.string.settings_appearance -> "trophy"
          R.string.whats_new -> "calendar"
          R.string.setup_title -> "folder"
          else -> item.icon
        }
        Ps4Icon(art, Modifier.size(29.dp))
      }
      Text(stringResource(item.title), Modifier.weight(1f), color = ink, style = type)
      if (detail != null) {
        Text(detail, Modifier.widthIn(max = 125.dp), color = accent, style = type,
          fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
    if (!sony) Spacer(Modifier.fillMaxWidth().padding(horizontal = 7.dp).height(1.dp).background(ink.copy(.19f)))
  }

  BoxWithConstraints(Modifier.fillMaxWidth().background(if (sony) orbitBlue else colors.surface)) {
    if (sony) Ps4Backdrop(Modifier.matchParentSize())
    if (!sony && maxWidth >= 528.dp) {
      val current = sections.firstOrNull { (_, items) -> items.any { it.title == selected } } ?: sections.first()
      Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Column(Modifier.weight(.34f).selectableGroup()) {
          for ((group, items) in sections) {
            val active = current.first == group
            Row(Modifier.fillMaxWidth().background(if (active) ink.copy(.055f) else Color.Transparent)
              .selectable(selected = active, role = Role.Tab) {
                selected = items.firstOrNull()?.title ?: selected
              }.heightIn(min = 56.dp).padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
              verticalAlignment = Alignment.CenterVertically) {
              Spacer(Modifier.width(4.dp).height(32.dp).background(if (active) accent else Color.Transparent))
              Text(stringResource(group), Modifier.padding(start = 10.dp), style = type, color = if (active) accent else ink)
            }
          }
        }
        Column(Modifier.weight(.66f).padding(horizontal = 16.dp)) {
          for (item in current.second) entry(item)
        }
      }
    } else {
      Column(Modifier.fillMaxWidth().padding(horizontal = if (sony) maxWidth * .07f else 17.dp)) {
        for ((group, items) in sections) {
          val name = if (group == R.string.settings_language) R.string.settings_languages_and_input else group
          Row(Modifier.padding(top = 14.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!sony) Spacer(Modifier.padding(end = 9.dp).width(3.dp).height(19.dp).background(accent))
            Text(stringResource(name), Modifier.semantics { heading() }, color = if (sony) ink.copy(.82f) else accent,
              style = type, fontSize = 14.sp)
          }
          for (item in items) {
            entry(item)
            if (sony) Spacer(Modifier.height(2.dp))
          }
        }
      }
    }
  }
}
