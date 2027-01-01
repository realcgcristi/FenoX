package com.local.filemanager.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoundEffectOnInteraction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

@Composable
internal fun MetroHeading(title: String, back: () -> Unit) {
  Row(
    Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      title.uppercase(LocalResources.current.configuration.locales[0]), Modifier.weight(1f).semantics { heading() },
      style = MaterialTheme.typography.labelLarge,
    )
    IconButton(onClick = back) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
    }
  }
}

@Composable
internal fun MetroToggle(checked: Boolean) {
  val colors = MaterialTheme.colorScheme
  val track = if (checked) colors.primaryContainer else colors.surfaceContainerHighest
  Canvas(Modifier.width(58.dp).height(24.dp)) {
    val h = size.height
    val w = size.width
    drawRect(colors.onSurface, Offset(0f, h * .08f), Size(w, h * .84f))
    drawRect(colors.surface, Offset(h * .09f, h * .17f), Size(w - h * .18f, h * .66f))
    drawRect(track, Offset(h * .17f, h * .25f), Size(w - h * .34f, h * .50f))
    val end = checked == (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr)
    drawRect(colors.onSurface, Offset(if (end) w - h * .49f else 0f, 0f), Size(h * .49f, h))
  }
}

@Composable
private fun Toggle(@StringRes label: Int, checked: Boolean, change: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Switch, onValueChange = change)
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(stringResource(label), Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.titleMedium)
    MetroToggle(checked)
  }
}

@Composable
private fun Link(@StringRes label: Int, detail: String? = null, open: () -> Unit) {
  Column(Modifier.fillMaxWidth().heightIn(min = 58.dp).tilt(open).padding(vertical = 6.dp),
    verticalArrangement = Arrangement.Center) {
    Text(stringResource(label).lowercase(LocalResources.current.configuration.locales[0]), style = MaterialTheme.typography.headlineSmall)
    detail?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
  }
}

@Composable
private fun Picker(
  @StringRes label: Int,
  choices: List<String>,
  selected: Int,
  palette: Boolean = false,
  choose: (Int) -> Unit,
) {
  var opened by remember { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme
  val animate = LocalMotion.current
  val title = stringResource(label)
  BackHandler(opened) { opened = false }
  Column(Modifier.padding(bottom = 16.dp).then(if (animate) Modifier.animateContentSize(tween(160)) else Modifier)) {
    Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    Row(
      Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { opened = !opened }
        .semantics { contentDescription = title }.padding(vertical = 4.dp)
        .border(2.5.dp, colors.onSurface).padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (palette) Box(Modifier.padding(end = 10.dp).size(20.dp).background(accents[selected].second))
      Text(choices[selected], style = MaterialTheme.typography.titleMedium)
    }
    if (opened) {
      val select = { index: Int -> opened = false; choose(index) }
      if (palette) {
        FlowRow(
          Modifier.fillMaxWidth().selectableGroup().padding(top = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          accents.forEachIndexed { index, (_, fill) ->
            Box(
              Modifier.size(60.dp).background(fill).selectable(selected == index, role = Role.RadioButton) { select(index) }
                .semantics { contentDescription = choices[index] },
              contentAlignment = Alignment.Center,
            ) {
              if (index == selected) Icon(Icons.Rounded.Check, null, tint = Color.White)
            }
          }
        }
      } else Column(Modifier.selectableGroup()) {
        choices.forEachIndexed { index, name ->
          Box(Modifier.fillMaxWidth().heightIn(min = 50.dp)
            .selectable(selected == index, role = Role.RadioButton) { select(index) }
            .padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text(name, style = MaterialTheme.typography.headlineSmall,
              color = if (index == selected) colors.primary else colors.onSurface)
          }
        }
      }
    }
  }
}

@Composable
internal fun MetroSettings(
  mode: ThemeMode,
  transition: TransitionMode,
  language: AppLanguage,
  version: String,
  theme: (ThemeMode) -> Unit,
  motion: (TransitionMode) -> Unit,
  languages: () -> Unit,
  back: () -> Unit,
  modifier: Modifier,
  prefs: SettingsStore,
) {
  val pager = rememberPagerState { 2 }
  ticks { pager.currentPage }
  val controls = rememberCoroutineScope()
  val animate = LocalMotion.current
  val colors = MaterialTheme.colorScheme
  val panel = LocalPanel.current
  val accent by prefs.accent.collectAsStateWithLifecycle()
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val sounds by prefs.sounds.collectAsStateWithLifecycle()
  val photo by prefs.cover.collectAsStateWithLifecycle()
  val pack = currentOcr()
  val locale = LocalResources.current.configuration.locales[0]
  val tabs = listOf(stringResource(R.string.theme_system), stringResource(R.string.settings_about)).map { it.lowercase(locale) }
  Box(modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
      MetroHeading(stringResource(R.string.settings), back)
      BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        val display = MaterialTheme.typography.displayMedium
        val style = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
          display.copy(fontFamily = FontFamily.SansSerif, letterSpacing = 0.sp)
        } else display
        val measure = rememberTextMeasurer()
        val density = LocalDensity.current
        val base = 46f / density.fontScale.coerceAtLeast(1f)
        val width = tabs.sumOf { measure.measure(it, style.copy(fontSize = base.sp)).size.width }
        val room = with(density) { (maxWidth - 26.dp).toPx() }
        val size = (base * (room / width).coerceIn(.60f, 1f)).sp
        val scroll = rememberScrollState()
        LaunchedEffect(pager.currentPage, scroll.maxValue) {
          val edge = if (pager.currentPage == 0) 0 else scroll.maxValue
          if (animate) scroll.animateScrollTo(edge) else scroll.scrollTo(edge)
        }
        Row(Modifier.horizontalScroll(scroll).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
          SoundEffectOnInteraction(enabled = false) {
            tabs.forEachIndexed { index, label ->
              Text(
                label,
                Modifier.heightIn(min = 48.dp).graphicsLayer {
                  val distance = kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - index)
                  alpha = 1f - .34f * distance.coerceIn(0f, 1f)
                }.selectable(
                  selected = index == pager.currentPage, role = Role.Tab,
                ) {
                  controls.launch { if (animate) pager.animateScrollToPage(index) else pager.scrollToPage(index) }
                },
                style = style, maxLines = 1, softWrap = false,
                fontSize = size,
                color = colors.onSurface,
              )
            }
          }
        }
      }
      HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top) { page ->
        Column(
          Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
          if (page == 0) {
            Picker(R.string.settings_appearance, themes.map { stringResource(it.title) },
              themes.indexOfFirst { it.mode == mode }) { theme(themes[it].mode) }
            Picker(R.string.metro_accent, accents.map { stringResource(it.first) }, accent.coerceIn(accents.indices),
              palette = true, choose = prefs::accent)
            Picker(R.string.interface_style, Style.entries.map { it.title },
              Style.Metro.ordinal) { prefs.style(Style.entries[it]) }
            Link(R.string.interface_style, stringResource(R.string.search), stylesMenu(prefs))
            Original(prefs)
            Toggle(R.string.metro_cover, photo, prefs::cover)
            Toggle(R.string.compact_mode, compact, prefs::compact)
            com.local.filemanager.ui.player.ResumePlayback()
            Toggle(R.string.interface_sounds, sounds, prefs::sounds)
            Toggle(R.string.settings_transitions, transition != TransitionMode.Instant) {
              motion(if (it) TransitionMode.Fade else TransitionMode.Instant)
            }
            Link(R.string.settings_language, language.label(), languages)
            Link(R.string.ocr_packs, pack?.native() ?: stringResource(R.string.loading)) { panel { OcrLanguages(it) } }
            Link(R.string.toolbar) { panel { CustomizeToolbar(prefs, it) } }
            Link(R.string.shortcuts) { panel { KeyboardHelp(it) } }
            Link(R.string.setup_title) { panel { Setup(it) } }
          } else {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.settings_version, version), color = colors.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.settings_made_by))
            Text(stringResource(R.string.settings_original))
            Link(R.string.whats_new) { panel { WhatsNew(version, it) } }
            Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium)
            Updates()
          }
        }
      }
    }
  }
}
