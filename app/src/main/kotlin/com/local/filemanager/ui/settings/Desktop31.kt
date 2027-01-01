package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*

@Composable
internal fun Desktop31Heading(style: Style, title: String, back: () -> Unit) {
  val ubuntu = style == Style.Unity
  val top = if (ubuntu) Color(0xff34332f) else Shell98.face
  val frame = if (ubuntu) Modifier else Modifier.bevel98(dark = Shell98.dark).padding(3.dp)
  Box(Modifier.fillMaxWidth().background(top).statusBarsPadding().then(frame)) {
    DeskCaption31(ubuntu, title, "settings", back)
  }
}

private fun Preference.artwork() = when (title) {
  R.string.shortcuts -> "keyboard"
  R.string.setup_title -> "restore"
  R.string.whats_new -> "clock"
  R.string.toolbar -> "tools"
  R.string.settings_appearance -> "appearance"
  R.string.settings_about -> "details"
  else -> icon
}

@Composable
internal fun Desktop31(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val language by store.appLanguage.collectAsStateWithLifecycle()
  val theme by store.themeMode.collectAsStateWithLifecycle()
  val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  val values = mapOf(
    R.string.interface_style to style.title,
    R.string.settings_appearance to stringResource(themes.first { it.mode == theme }.title),
    R.string.settings_language to language.label(),
    R.string.settings_about to version,
  )
  if (style == Style.Unity) SystemPanel(sections, values) else ControlPanel(sections, values)
}

@Composable
private fun PanelItems(ubuntu: Boolean, items: List<Preference>, values: Map<Int, String>, list: Boolean = false) {
  val label = if (ubuntu) Ambiance.label else Shell98.label
  val small = if (ubuntu) Ambiance.small else Shell98.small
  val normal = if (ubuntu) Ambiance.ink else Shell98.ink
  val selected = if (ubuntu) Ambiance.accent else Shell98.active
  val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val n = if (list) 1 else (maxWidth / (105.dp * scale)).toInt().coerceIn(1, 6)
    Column(Modifier.fillMaxWidth()) {
      for (row in items.chunked(n)) Row(Modifier.fillMaxWidth()) {
        for (entry in row) {
          val detail = values[entry.title]
          DeskButton31("", entry.open, Modifier.weight(1f)) { active ->
            val fill = if (active) selected else Color.Transparent
            val ink = if (active) Color.White else normal
            if (list) Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).background(fill)
              .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Win98Icon(entry.artwork(), Modifier.size(24.dp))
              Text(stringResource(entry.title), Modifier.weight(1f), color = ink, style = label)
              if (detail != null) Text(detail, Modifier.widthIn(max = 102.dp), color = ink,
                style = small, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else Column(Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 3.dp),
              horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
              if (ubuntu) UnityIcon(entry.artwork(), Modifier.size(43.dp)) else Win98Icon(entry.artwork(), Modifier.size(35.dp))
              Text(stringResource(entry.title), Modifier.background(fill).padding(horizontal = 2.dp), color = ink,
                style = label, textAlign = TextAlign.Center)
              if (ubuntu && detail != null) Text(detail, color = normal.copy(.78f), style = small, textAlign = TextAlign.Center)
            }
          }
        }
        if (row.size < n) Spacer(Modifier.weight((n - row.size).toFloat()))
      }
    }
  }
}

@Composable
private fun ControlPanel(sections: List<Pair<Int, List<Preference>>>, values: Map<Int, String>) {
  var selected by rememberSaveable { mutableIntStateOf(0) }
  var list by rememberSaveable { mutableStateOf(false) }
  val all = sections.flatMap { it.second }
  val items = if (selected == 0) all else sections.firstOrNull { it.first == selected }?.second ?: all
  val home = DeskItem(stringResource(R.string.settings), "settings") { selected = 0 }
  val choices = mutableListOf(home)
  for ((id, entries) in sections) choices += DeskItem(stringResource(id), entries.first().artwork()) { selected = id }
  val current = choices.getOrElse(sections.indexOfFirst { it.first == selected } + 1) { home }
  val count = pluralStringResource(R.plurals.items_count, items.size, items.size)
  val dark = Shell98.dark
  Column(Modifier.fillMaxWidth().background(Shell98.face).bevel98(dark = dark).padding(3.dp)) {
    Row(Modifier.fillMaxWidth().bevel98(thin = true, dark = dark).horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
      DeskKey31(false, home.label, "up", home.run, enabled = selected != 0)
      for (id in listOf(R.string.interface_style, R.string.settings_language, R.string.check_updates)) {
        val link = all.firstOrNull { it.title == id } ?: continue
        DeskKey31(false, stringResource(id), link.artwork(), link.open)
      }
      Spacer(Modifier.size(2.dp, 23.dp).bevel98(true, true, dark))
      DeskKey31(false, stringResource(R.string.grid_view), "grid", { list = false }, active = !list)
      DeskKey31(false, stringResource(R.string.list_view), "list", { list = true }, active = list)
    }
    Address98(current, choices)
    BoxWithConstraints(Modifier.fillMaxWidth().background(Shell98.paper).bevel98(true, dark = dark).padding(3.dp)) {
      val wide = maxWidth > 525.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
      if (wide) Row(Modifier.fillMaxWidth()) {
        Pane98(current.label, current.picture, values[R.string.interface_style].orEmpty(), true, Modifier.width(150.dp))
        Column(Modifier.weight(1f)) { PanelItems(false, items, values, list) }
      } else Column {
        Pane98(current.label, current.picture, count, false)
        PanelItems(false, items, values, list)
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(count, Modifier.weight(1f).bevel98(true, true, dark).padding(5.dp), color = Shell98.ink, style = Shell98.small)
      Text(stringResource(R.string.settings_version, values[R.string.settings_about].orEmpty()),
        Modifier.weight(1f).bevel98(true, true, dark).padding(5.dp), color = Shell98.ink, style = Shell98.small)
    }
  }
}

@Composable
private fun SystemPanel(sections: List<Pair<Int, List<Preference>>>, values: Map<Int, String>) {
  var query by rememberSaveable { mutableStateOf("") }
  val resources = LocalResources.current
  val focus = LocalFocusManager.current
  val shown = sections.mapNotNull { (id, entries) ->
    val items = entries.filter { resources.getString(it.title).contains(query.trim(), true) ||
      values[it.title]?.contains(query.trim(), true) == true }
    if (items.isEmpty()) null else id to items
  }
  Column(Modifier.fillMaxWidth().background(Ambiance.paper)) {
    val hint = stringResource(R.string.search)
    val shape = RoundedCornerShape(6.dp)
    Row(Modifier.fillMaxWidth().background(Ambiance.chrome).padding(8.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      UnityIcon("settings", Modifier.size(34.dp))
      BasicTextField(query, { query = it }, Modifier.weight(1f).background(Ambiance.surface, shape)
        .border(1.dp, Ambiance.edge, shape).semantics { contentDescription = hint }, singleLine = true,
        cursorBrush = SolidColor(Ambiance.accent), textStyle = Ambiance.label.copy(color = Ambiance.ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { input ->
          Row(Modifier.fillMaxWidth().heightIn(min = 41.dp).padding(start = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
              if (query.isBlank()) Text(hint, style = Ambiance.label, color = Ambiance.ink.copy(.71f))
              input()
            }
            if (query.isEmpty()) UnityIcon("preview", Modifier.padding(end = 9.dp).size(23.dp))
            else DeskButton31(stringResource(R.string.clear_search), { query = "" }, Modifier.size(40.dp)) {
              UnityIcon("close", Modifier.size(18.dp))
            }
          }
        })
    }
    if (shown.isEmpty()) Text(stringResource(R.string.no_search_results, query), Modifier.padding(16.dp),
      color = Ambiance.ink, style = Ambiance.label)
    for ((id, items) in shown) {
      Spacer(Modifier.fillMaxWidth().height(1.dp).background(Ambiance.edge))
      Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 11.dp)) {
        Text(stringResource(if (id == R.string.settings_language) R.string.settings_languages_and_input else id),
          Modifier.padding(start = 6.dp, bottom = 5.dp).semantics { heading() }, color = Ambiance.ink, style = Ambiance.bold)
        PanelItems(true, items, values)
      }
    }
  }
}
