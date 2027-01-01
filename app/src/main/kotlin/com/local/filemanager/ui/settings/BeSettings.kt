package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.home.BeDeskbar
import com.local.filemanager.ui.home.BeItems
import com.local.filemanager.ui.home.DeskButton31
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.icons.BeIcon
import com.local.filemanager.ui.theme.*

@Composable
internal fun BeHeading(title: String, back: () -> Unit) {
  val entries = listOf(
    DeskItem(stringResource(R.string.home_actions), "apps", run = LocalPalette.current),
    DeskItem(stringResource(R.string.properties_close), "back", run = back),
  )
  Row(Modifier.fillMaxWidth().background(Be.sky).statusBarsPadding().padding(start = 5.dp),
    verticalAlignment = Alignment.Bottom) {
    Box(Modifier.weight(1f)) {
      BeTab(back) { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
    BeDeskbar(entries, Modifier.width(124.dp))
  }
}

@Composable
internal fun BeSettings(sections: List<Pair<Int, List<Preference>>>) {
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val language by store.appLanguage.collectAsStateWithLifecycle()
  val theme by store.themeMode.collectAsStateWithLifecycle()
  val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  val values = mapOf(
    R.string.interface_style to Style.Beos.title,
    R.string.settings_appearance to stringResource(themes.first { it.mode == theme }.title),
    R.string.settings_language to language.label(),
    R.string.settings_about to version,
  )
  var list by rememberSaveable { mutableStateOf(false) }
  var query by rememberSaveable { mutableStateOf("") }
  val focus = LocalFocusManager.current
  val hint = stringResource(R.string.search)
  val views = listOf(
    DeskItem(stringResource(R.string.grid_view), "grid") { list = false },
    DeskItem(stringResource(R.string.list_view), "list") { list = true },
  )
  val groups = sections.map { (section, links) ->
    section to links.map { entry ->
      val image = when (entry.title) {
        R.string.interface_style -> "appearance"
        R.string.settings_appearance -> "computer"
        R.string.shortcuts -> "keyboard"
        R.string.setup_title -> "restore"
        R.string.whats_new -> "recent"
        R.string.check_updates -> "downloads"
        else -> entry.icon
      }
      DeskItem(stringResource(entry.title), image, values[entry.title].orEmpty()) {
        focus.clearFocus()
        entry.open()
      }
    }
  }
  val all = groups.flatMap { it.second }
  val term = query.trim()
  val visible = groups.map { (key, items) ->
    val label = stringResource(key)
    label to items.filter { label.contains(term, true) || it.label.contains(term, true) || it.note.contains(term, true) }
  }.filter { it.second.isNotEmpty() }
  val count = visible.sumOf { it.second.size }
  Column(Modifier.fillMaxWidth().beEdge(outline = true).padding(4.dp)) {
    Row(Modifier.fillMaxWidth().beEdge().horizontalScroll(rememberScrollState()).padding(horizontal = 3.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Row {
        BeChoice(stringResource(R.string.settings), all)
        BeChoice(stringResource(R.string.luna_view), views, if (list) views.last() else views.first())
      }
      Row {
        for (choice in views) DeskButton31(choice.label, choice.run, Modifier.size(43.dp, 40.dp),
          active = list == (choice === views.last())) { on ->
          Box(Modifier.size(38.dp, 32.dp).beKey(on), contentAlignment = Alignment.Center) {
            BeIcon(choice.picture, Modifier.size(23.dp))
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(Be.paper)
      .beEdge(sunken = true, outline = true).padding(horizontal = 8.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      BeIcon("search", Modifier.size(22.dp))
      BasicTextField(query, { query = it }, Modifier.weight(1f).heightIn(min = 40.dp)
        .semantics { contentDescription = hint }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        cursorBrush = SolidColor(Be.ink), textStyle = Be.label.copy(color = Be.ink),
        decorationBox = { field ->
          Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(hint, style = Be.label, color = Be.muted)
            field()
          }
        })
      if (query.isNotEmpty()) DeskButton31(stringResource(R.string.clear_search), { query = "" }, Modifier.size(40.dp)) { on ->
        Box(Modifier.size(24.dp).beKey(on), contentAlignment = Alignment.Center) { BeMark(true) }
      }
    }
    Column(Modifier.fillMaxWidth().background(Be.paper).beEdge(sunken = true).padding(2.dp)) {
      for ((title, items) in visible) {
        Row(Modifier.fillMaxWidth().background(Be.grey).beEdge().padding(horizontal = 8.dp, vertical = 6.dp)
          .semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
          Text(title, Modifier.weight(1f), style = Be.title, color = Be.ink)
          Text(pluralStringResource(R.plurals.items_count, items.size, items.size), style = Be.small, color = Be.muted)
        }
        BeItems(items, list = list)
      }
      if (visible.isEmpty()) Text(stringResource(R.string.no_search_results, term),
        Modifier.padding(12.dp), style = Be.label, color = Be.ink)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).beEdge().padding(horizontal = 8.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(pluralStringResource(R.plurals.items_count, count, count), Modifier.weight(1f), color = Be.ink, style = Be.small)
      Text(stringResource(R.string.settings_version, version), color = Be.ink, style = Be.small)
    }
  }
}
