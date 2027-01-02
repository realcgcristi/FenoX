package com.local.filemanager.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.home.NewtonGrid
import com.local.filemanager.ui.home.bladeSelection
import com.local.filemanager.ui.home.bladeArt
import com.local.filemanager.ui.home.silverInk
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.*

@Composable
internal fun AquaHeading(title: String, back: () -> Unit, root: Boolean = false) {
  val style = LocalConsole.current
  if (style != null && style.custom) return StudioHeading(style, title, back)
  when (style) {
    Style.Beos -> return BeHeading(title, back)
    Style.Mobile65 -> return Mobile65Heading(title, back)
    Style.S60 -> return S60Heading(title, back)
    Style.Newton -> return Column(Modifier.fillMaxWidth().statusBarsPadding()) {
      NewtonTab(title)
      NewtonStrip {
        NewtonKey(R.string.navigate_up, "up", back)
        Text(stringResource(if (root) R.string.home else R.string.settings),
          Modifier.background(MaterialTheme.colorScheme.surface).clickable(onClick = back).padding(5.dp),
          style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.weight(1f))
        NewtonKey(R.string.properties_close, "close", back)
      }
    }
    Style.Next -> return Box(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding()) {
      StepTitle(title, R.string.navigate_up, back)
    }
    Style.Win98, Style.Unity -> return Desktop31Heading(style, title, back)
    Style.Ps4, Style.Switch -> return ConsoleHeading31(style, title, back)
    Style.Ipod -> return IpodHeading(title, back)
    Style.Luna, Style.Win11, Style.Platinum, Style.Ios6 -> return WindowHeading(style, title, back)
    Style.Winamp, Style.Xbox, Style.Ps2, Style.Walkman -> return AudioHeading(style, title, back)
    Style.Holo, Style.TouchWiz, Style.Sense -> return PhoneHeading(style, title, back)
    else -> Unit
  }
  if (style == Style.Palm) {
    PalmHeading(title, back)
    return
  }
  if (style == Style.Blades) {
    BladeHeading(title, back)
    return
  }
  if (style == Style.Wii || style == Style.Vita) {
    val wii = style == Style.Wii
    val band = if (wii) listOf(Color(0xff171717), Color(0xff464646))
      else listOf(Color(0xff202914), Color(0xff52673b), Color(0xff233419))
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(band)).statusBarsPadding().heightIn(min = 60.dp)) {
      if (wii) Image(painterResource(R.drawable.wii27_settings_topbar), null, Modifier.matchParentSize(),
        contentScale = ContentScale.FillBounds)
      Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        AquaTool(R.string.navigate_up, back) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null) }
        Text(title, Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
          color = Color.White, style = MaterialTheme.typography.titleLarge)
        if (wii) Image(painterResource(R.drawable.wii27_button), null, Modifier.size(43.dp))
        else Image(painterResource(R.drawable.vita27_setting), null, Modifier.size(38.dp))
      }
    }
    return
  }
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

internal class Preference(@param:StringRes val title: Int, val icon: String, val open: () -> Unit)

@Composable
private fun Pane(@StringRes section: Int, items: List<Preference>) {
  val colors = MaterialTheme.colorScheme
  val console = LocalConsole.current
  if (console == Style.Palm) {
    val shape = RoundedCornerShape(15.dp)
    val night = AquaNight
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 14.dp)) {
      Text(stringResource(section), Modifier.padding(start = 11.dp, bottom = 5.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
      Column(Modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, Color.Black.copy(.34f), shape)) {
        items.forEachIndexed { index, item ->
          val source = remember { MutableInteractionSource() }
          val down by source.collectIsPressedAsState()
          val focus by source.collectIsFocusedAsState()
          val active = down || focus
          val face = if (active) Modifier.background(console.active()) else Modifier
          val row = if (index == items.lastIndex) face else face.palmLine()
          Row(Modifier.fillMaxWidth().then(row).clickable(source, null, role = Role.Button, onClick = item.open)
            .heightIn(min = 52.dp).padding(horizontal = 11.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AquaIcon(item.icon, Modifier.size(39.dp))
            Text(stringResource(item.title), Modifier.weight(1f), color = if (active) Color.White else colors.onSurface,
              style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(21.dp),
              tint = (if (active || night) Color.White else Color.Black).copy(.54f))
          }
        }
      }
    }
    return
  }
  if (console == Style.Blades) {
    val dark = AquaNight
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 12.dp)) {
      Text(stringResource(section), Modifier.padding(start = 9.dp, bottom = 5.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
      for (item in items) {
        val source = remember { MutableInteractionSource() }
        val down by source.collectIsPressedAsState()
        val focus by source.collectIsFocusedAsState()
        val selected = down || focus
        Row(Modifier.fillMaxWidth().bladeRidge().then(if (selected) Modifier.bladeSelection(dark) else Modifier)
          .clickable(source, null, role = Role.Button, onClick = item.open).heightIn(min = 50.dp)
          .padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(11.dp),
          verticalAlignment = Alignment.CenterVertically) {
          bladeArt(item.icon)?.let { Image(painterResource(it), null, Modifier.size(26.dp), colorFilter = silverInk) }
          Text(stringResource(item.title), Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
          if (selected) com.local.filemanager.ui.home.BladeButton('A', Modifier.size(22.dp))
        }
      }
    }
    return
  }
  if (console == Style.Wii) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(stringResource(section), Modifier.padding(start = 11.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = Color(0xff82ddff))
      items.forEach { item ->
        val source = remember { MutableInteractionSource() }
        val down by source.collectIsPressedAsState()
        val focus by source.collectIsFocusedAsState()
        val edge = if (down || focus) Color(0xff50deff) else Color(0xff9fabb7)
        val shape = RoundedCornerShape(14.dp)
        val face = Brush.verticalGradient(0f to Color(0xff57585b), .44f to Color(0xff373737),
          .53f to Color(0xff242424), 1f to Color(0xff39393a))
        Box(Modifier.fillMaxWidth().background(face, shape).border(1.5.dp, edge, shape)
          .clickable(source, null, role = Role.Button, onClick = item.open).heightIn(min = 52.dp)
          .padding(horizontal = 10.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
          Text(stringResource(item.title), style = MaterialTheme.typography.titleMedium, color = Color.White,
            textAlign = TextAlign.Center)
        }
      }
    }
    return
  }
  if (console == Style.Vita) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp).padding(top = 12.dp)) {
      Text(stringResource(section), Modifier.padding(start = 12.dp, bottom = 5.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = Color(0xffd5ecaa))
      for (item in items) {
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)
          .background(Brush.verticalGradient(listOf(Color.White.copy(.22f), Color.White.copy(.07f), Color.Black.copy(.13f))))
          .clickable(role = Role.Button, onClick = item.open).heightIn(min = 54.dp)
          .padding(horizontal = 9.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          AquaIcon(item.icon, Modifier.size(39.dp))
          Text(stringResource(item.title), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodyLarge)
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White)
        }
      }
    }
    return
  }
  if (console == Style.ThreeDS) {
    val ink = if (AquaNight) Color(0xffffd989) else Color(0xff744717)
    val frame = RoundedCornerShape(13.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(stringResource(section), Modifier.padding(start = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = ink)
      items.forEach { item ->
        val face = if (AquaNight) listOf(Color(0xff494136), Color(0xff322f2c))
          else listOf(Color.White, Color(0xfffff8dd), Color(0xffffe39f))
        Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(face), frame)
          .border(1.3.dp, Color(0xffdb9a36), frame)
          .clickable(role = Role.Button, onClick = item.open).heightIn(min = 54.dp)
          .padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically) {
          AquaIcon(item.icon, Modifier.size(40.dp))
          Text(stringResource(item.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ink)
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ink)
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
  val style = LocalConsole.current
  if (style == Style.Palm || style == Style.Ios6 || style == Style.Sense || style == Style.Walkman) {
    Row(Modifier.fillMaxWidth().toggleable(active, role = Role.Switch, onValueChange = change)
      .heightIn(min = 52.dp).palmLine().padding(horizontal = 16.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
      PreferenceSwitch(active, null)
    }
    return
  }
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
  val current = LocalConsole.current
  val palm = current == Style.Palm
  if (palm || current == Style.Blades) {
    val dark = AquaNight
    val shape = RoundedCornerShape(15.dp)
    val group = if (palm) Modifier.clip(shape).background(colors.surface).border(1.dp, Color.Black.copy(.35f), shape)
      else Modifier
    Column(group.fillMaxWidth().selectableGroup()) {
      for (style in Style.entries) {
        val active = style == current
        val source = remember { MutableInteractionSource() }
        val down by source.collectIsPressedAsState()
        val focus by source.collectIsFocusedAsState()
        val light = when {
          !active && !down && !focus -> Modifier
          palm -> Modifier.background(Style.Palm.active())
          else -> Modifier.bladeSelection(dark)
        }
        val row = if (palm) Modifier.palmLine() else Modifier.bladeRidge()
        Row(row.fillMaxWidth().then(light)
          .selectable(active, source, null, role = Role.RadioButton) { prefs.style(style) }
          .heightIn(min = 55.dp).padding(horizontal = 8.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Sample(style, glassColors.getOrElse(tint) { glassColors.first() }, framed = false)
          val ink = if (palm && (active || down || focus)) Color.White else colors.onSurface
          Text(style.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = ink)
          if (active && palm) AquaMark(true)
          else if (active) com.local.filemanager.ui.home.BladeButton('A', Modifier.size(22.dp))
        }
      }
    }
    return
  }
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
  val console = LocalConsole.current
  val mobile = console == Style.Mobile65 && page == 0
  val wii = console == Style.Wii && page == 0
  val vita = console == Style.Vita
  val screen = when {
    console == Style.Blades -> Color.Transparent
    wii -> Color(0xff222325)
    vita -> Color(0xff253119)
    console == Style.ThreeDS && !AquaNight -> Color(0xfffff6db)
    else -> colors.surfaceContainer
  }
  val area = if (console == Style.Blades) modifier.bladeFrame(3) else modifier
  Scaffold(area, containerColor = screen, contentColor = if (wii) Color.White else colors.onSurface, topBar = {
    AquaHeading(stringResource(if (page == 0) R.string.settings else page), ::up, root = page == 0)
  }) { padding ->
    key(page) {
      Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (mobile) Spacer(Modifier.matchParentSize().mobile65Sky(colors.surface == Color.Black).background(Color.Black.copy(.45f)))
        if (console == Style.Ios6) Spacer(Modifier.matchParentSize().pinstripe(AquaNight))
        if (console == Style.Ps2) Spacer(Modifier.matchParentSize().background(Brush.radialGradient(
          listOf(Color(0xff112862), Color(0xff020526)))))
        if (wii) Image(painterResource(R.drawable.wii27_settings_main_bg), null, Modifier.matchParentSize(),
          contentScale = ContentScale.FillBounds)
        if (vita) Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
          listOf(Color(0xff19280f), Color(0xff34482c), Color(0xff38552e)))))
        Column(Modifier.widthIn(max = 690.dp).fillMaxWidth().then(
          if (mobile) Modifier.fillMaxHeight() else Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)
        )) {
          when (page) {
            R.string.interface_style -> Column(Modifier.padding(14.dp)) {
              BrowseStyles(prefs)
              val show = com.local.filemanager.ui.browser.LocalPanel.current
              BorderButton({ show { close -> Studio(prefs, close) } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.style_studio)) }
              Picker(prefs)
            }
            R.string.settings_appearance -> {
              val choices = themes.filter { console == null || console.appearance(it.mode) == it.mode }
              val selected = console?.appearance(mode) ?: mode
              if (choices.size > 1) Column(Modifier.padding(14.dp).selectableGroup().background(colors.surface, RoundedCornerShape(6.dp))) {
                for (choice in choices) {
                  Row(Modifier.fillMaxWidth().selectable(choice.mode == selected, role = Role.RadioButton) { theme(choice.mode) },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(choice.mode == selected, null, Modifier.padding(12.dp))
                    Text(stringResource(choice.title))
                  }
                }
              }
              Tick(R.string.compact_mode, compact, prefs::compact)
              FileDisplay(prefs)
              com.local.filemanager.ui.player.ResumePlayback()
              if (console != null && console != Style.Winamp) {
                val sounds by prefs.sounds.collectAsStateWithLifecycle()
                Tick(R.string.interface_sounds, sounds, prefs::sounds)
                if (console == Style.Wii || console == Style.ThreeDS || console == Style.Vita) {
                  val music by prefs.music.collectAsStateWithLifecycle()
                  Tick(R.string.menu_music, music, prefs::music)
                }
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
              val quick = com.local.filemanager.ui.browser.LocalPalette.current
              val sections = listOf(
                R.string.settings_appearance to listOf(
                  Preference(R.string.interface_style, "preferences") { page = R.string.interface_style },
                  Preference(R.string.settings_appearance, "appearance") { page = R.string.settings_appearance },
                  Preference(R.string.home_actions, "search", quick),
                  Preference(R.string.toolbar, "settings") { panel { CustomizeToolbar(prefs, it) } },
                ),
                R.string.settings_language to listOf(
                  Preference(R.string.settings_language, "language", languages),
                  Preference(R.string.ocr_packs, "text") { panel { OcrLanguages(it) } },
                  Preference(R.string.shortcuts, "tags") { panel { KeyboardHelp(it) } },
                  Preference(R.string.setup_title, "drive") { panel { Setup(it) } },
                ),
                R.string.settings_about to listOf(
                  Preference(R.string.settings_about, "details") { page = R.string.settings_about },
                  Preference(R.string.whats_new, "recent") { panel { WhatsNew(version, it) } },
                  Preference(R.string.check_updates, "update") { page = R.string.check_updates },
                ),
              )
              when (console) {
                Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
                Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> StudioPrefs(requireNotNull(console), sections)
                Style.Mobile65 -> {
                  com.local.filemanager.ui.home.Mobile65Grid(
                    sections.flatMap { it.second }.map { DeskItem(stringResource(it.title), it.icon, run = it.open) },
                    Modifier.weight(1f)
                  )
                  Mobile65Softkeys(R.string.player_back, ::up, R.string.interface_style, { page = R.string.interface_style })
                }
                Style.Beos -> BeSettings(sections)
                Style.S60 -> S60Settings(sections)
                Style.Newton -> Column(Modifier.padding(8.dp)) {
                  for ((section, items) in sections) {
                    Text(stringResource(section), Modifier.fillMaxWidth().ruled(colors.onSurface).padding(5.dp)
                      .semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    NewtonGrid(items.map { DeskItem(stringResource(it.title), it.icon, run = it.open) })
                  }
                  Text(stringResource(R.string.newton_hint), Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                }
                Style.Next -> NextSettings(sections)
                Style.Win98, Style.Unity -> Desktop31(console, sections)
                Style.Ps4, Style.Switch -> Console31(console, sections)
                Style.Ipod -> IpodSections(sections)
                Style.Luna, Style.Win11, Style.Platinum, Style.Ios6 -> WindowPreferences(console, sections)
                Style.Winamp, Style.Xbox, Style.Ps2, Style.Walkman -> AudioPreferences(console, sections)
                Style.Holo, Style.TouchWiz, Style.Sense -> PhonePreferences(console, sections)
                else -> for ((section, items) in sections) {
                  Pane(section, items)
                  if (section == R.string.settings_language) {
                    Text(language.label(), Modifier.padding(horizontal = 16.dp), color = if (wii) Color.White else colors.onSurfaceVariant,
                      style = MaterialTheme.typography.bodySmall)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NextSettings(sections: List<Pair<Int, List<Preference>>>) {
  val colors = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().padding(10.dp)) {
    for ((section, items) in sections) {
      Text(stringResource(section), Modifier.fillMaxWidth().semantics { heading() }.background(Color.Black)
        .stepEdge().padding(horizontal = 10.dp, vertical = 7.dp), color = Color.White, style = MaterialTheme.typography.titleSmall)
      BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surface).stepEdge(true).padding(5.dp)) {
        val n = (maxWidth.value / (100f * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 4)
        Column {
          for (row in items.chunked(n)) Row(Modifier.fillMaxWidth()) {
            for (item in row) StepItem(stringResource(item.title), item.icon,
              Modifier.weight(1f).heightIn(min = 93.dp), click = item.open)
            if (row.size < n) Spacer(Modifier.weight((n - row.size).toFloat()))
          }
        }
      }
      Spacer(Modifier.height(12.dp))
    }
  }
}
