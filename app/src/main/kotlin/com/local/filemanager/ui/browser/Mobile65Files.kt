package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.icons.Mobile65Icon
import com.local.filemanager.ui.theme.*

@Composable
internal fun Mobile65Bar(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val tabs = LocalTabs.current
  val close = if (tabs != null && tabs.entries.any { it.tab == tabs.active }) ({ tabs.close() }) else null
  Column(Modifier.fillMaxWidth().background(Color(0xff080d33)).statusBarsPadding()) {
    if (!searching && !selecting) Mobile65Banner(stringResource(R.string.app_name), LocalPalette.current, close)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
      Row(Modifier.fillMaxWidth().background(colors.surface).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (selecting || searching) {
          navigationIcon()
          val field = if (searching) Modifier.border(1.dp, colors.primary).padding(7.dp) else Modifier
          Box(Modifier.weight(1f).then(field)) { title() }
        } else Column(Modifier.weight(1f)) { path() }
        actions()
      }
    }
    HorizontalDivider(color = colors.outline)
  }
}

@Composable
internal fun Mobile65Path(state: BrowserUiState, home: () -> Unit, open: (String) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val tabs = LocalTabs.current
  val root = Environment.getExternalStorageDirectory().path
  val places = listOf(DeskItem(stringResource(R.string.internal_storage), "drive", root) { open(root) }) +
    state.segments.map { piece -> DeskItem(piece.name, "folder", piece.path) { open(piece.path) } }
  val here = places.last()
  var expanded by remember(state.path) { mutableStateOf(false) }
  val ink = if (expanded) Color.White else colors.primary
  Box(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().then(if (expanded) Modifier.background(mobile65Selection()) else Modifier)
      .siblings(here.note, open).clickable(role = Role.Button) { expanded = true }
      .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Mobile65Icon(here.picture, Modifier.size(31.dp))
      Text(here.label, Modifier.weight(1f, fill = false), color = ink, style = MaterialTheme.typography.titleMedium,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Canvas(Modifier.size(12.dp, 7.dp)) {
        drawPath(Path().apply {
          moveTo(0f, 0f)
          lineTo(size.width, 0f)
          lineTo(size.width / 2, size.height)
          close()
        }, ink)
      }
    }
    Mobile65Menu(expanded, { expanded = false }) {
      MenuEntry({ Text(stringResource(R.string.home)) }, { expanded = false; home() },
        leadingIcon = { Mobile65Icon("home", Modifier.size(26.dp)) })
      HorizontalDivider()
      for ((index, place) in places.withIndex()) {
        val current = place === here
        MenuEntry({ Text(place.label, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
          { expanded = false; if (!current) place.run() },
          Modifier.padding(start = (index.coerceAtMost(5) * 9).dp).semantics { selected = current },
          leadingIcon = { Mobile65Icon(place.picture, Modifier.size(26.dp)) })
      }
      if (tabs != null) {
        HorizontalDivider()
        MenuEntry({ Text(stringResource(R.string.tabs)) }, { expanded = false; tabs.visible = true },
          leadingIcon = { Mobile65Icon("tabs", Modifier.size(26.dp)) })
      }
    }
  }
}

@Composable
private fun Keyboard(action: () -> Unit) {
  val label = stringResource(R.string.go_path)
  Box(Modifier.size(56.dp, 48.dp).semantics { contentDescription = label }
    .clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(26.dp, 18.dp)) {
      val unit = size.width / 26
      drawRect(Color.White, Offset(unit, unit), Size(24 * unit, 16 * unit), style = Stroke(2 * unit))
      repeat(2) { row ->
        repeat(5) { key ->
          drawRect(Color.White, Offset((3 + 4 * key + row) * unit, (4 + 4 * row) * unit), Size(2.5f * unit, 2 * unit))
        }
      }
      drawRect(Color.White, Offset(6 * unit, 12 * unit), Size(14 * unit, 2 * unit))
    }
  }
}

@Composable
internal fun Mobile65Tools(
  state: BrowserUiState, list: LazyGridState, writable: Boolean, open: (String) -> Unit,
  home: () -> Unit, settings: () -> Unit, search: () -> Unit, commands: () -> Unit, undo: () -> Unit,
  grid: () -> Unit, create: (Boolean) -> Unit, select: () -> Unit, tools: () -> Unit, panes: () -> Unit,
  sort: () -> Unit, more: () -> Unit, back: () -> Unit, preferred: List<DeskItem>,
) {
  val show = LocalPanel.current
  val tabs = LocalTabs.current
  val recent = LocalOpened.current
  var expanded by remember(state.path) { mutableStateOf(false) }
  fun address() = show { close -> Address(state.path, open, close) }
  Box(Modifier.fillMaxWidth().background(Color(0xff01031a)).navigationBarsPadding()) {
    Mobile65Softkeys(R.string.player_back, back, R.string.menu, { expanded = true }) { Keyboard(::address) }
    Box(Modifier.align(Alignment.TopEnd)) {
      Mobile65Menu(expanded, { expanded = false }) {
        @Composable
        fun command(label: Int, picture: String, action: () -> Unit) {
          val name = stringResource(label)
          if (preferred.any { it.label == name }) return
          MenuEntry({ Text(stringResource(label)) }, { expanded = false; action() },
            leadingIcon = { Mobile65Icon(picture, Modifier.size(24.dp)) })
        }
        var page by remember { mutableIntStateOf(0) }
        @Composable
        fun group(label: Int, picture: String) {
          MenuEntry({ Text(stringResource(label)) }, { page = label },
            leadingIcon = { Mobile65Icon(picture, Modifier.size(24.dp)) },
            trailingIcon = { Text(if (androidx.compose.ui.platform.LocalLayoutDirection.current ==
              androidx.compose.ui.unit.LayoutDirection.Ltr) "▸" else "◂") })
        }
        if (page != 0) {
          MenuEntry({ Text(stringResource(R.string.player_back)) }, { page = 0 },
            leadingIcon = { Mobile65Icon("folder", Modifier.size(24.dp)) })
          HorizontalDivider()
        }
        when (page) {
          R.string.luna_view -> {
            command(R.string.sort, "sort", sort)
            command(if (state.grid) R.string.list_view else R.string.grid_view, if (state.grid) "list" else "grid") {
              list.requestScrollToItem(list.firstVisibleItemIndex)
              grid()
            }
            command(R.string.dual_panes, "panes", panes)
            if (tabs != null) command(R.string.tabs, "tabs") { tabs.visible = true }
          }
          R.string.luna_places -> {
            command(R.string.home, "home", home)
            command(R.string.go_path, "edit", ::address)
            command(R.string.recent_opened, "recent", recent)
          }
          R.string.action_more -> {
            command(R.string.undo_history, "undo", undo)
            command(R.string.home_actions, "tools", commands)
            command(R.string.power_files, "preferences", tools)
            command(R.string.settings, "settings", settings)
            command(R.string.more_options, "more", more)
          }
          else -> {
            preferred.forEach { item ->
              MenuEntry({ Text(item.label) }, { expanded = false; item.run() },
                leadingIcon = { Mobile65Icon(item.picture, Modifier.size(24.dp)) })
            }
            if (writable) {
              command(R.string.new_folder, "folder") { create(true) }
              command(R.string.new_file, "file") { create(false) }
            }
            if (state.entries.isNotEmpty()) command(R.string.select_item, "check", select)
            command(R.string.search, "search", search)
            HorizontalDivider()
            group(R.string.luna_view, "grid")
            group(R.string.luna_places, "drive")
            group(R.string.action_more, "tools")
          }
        }
      }
    }
  }
}

@Composable
internal fun Mobile65Row(target: Modifier, compact: Boolean, active: Boolean, content: @Composable RowScope.() -> Unit) {
  val colors = MaterialTheme.colorScheme
  var focused by remember { mutableStateOf(false) }
  val focus = if (focused && !active) Modifier.border(1.dp, colors.primary) else Modifier
  CompositionLocalProvider(LocalContentColor provides if (active) Color.White else colors.onSurface) {
    Row(Modifier.onFocusChanged { focused = it.isFocused }.then(target).then(focus)
      .heightIn(min = if (compact) 48.dp else 56.dp).padding(horizontal = 9.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), content = content)
  }
}
