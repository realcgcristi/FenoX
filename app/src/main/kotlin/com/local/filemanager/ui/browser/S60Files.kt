package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.home.S60Options
import com.local.filemanager.ui.icons.S60Icon
import com.local.filemanager.ui.theme.*

@Composable
internal fun S60Bar(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().background(S60Blue).statusBarsPadding()) {
    if (!searching && !selecting) S60Banner(folder, leading = { S60Icon("folder", Modifier.size(42.dp)) })
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainerHighest)))
      .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
      if (searching || selecting) {
        navigationIcon()
        Box(Modifier.weight(1f).then(if (searching) Modifier.background(scheme.surface).border(1.dp, scheme.primary)
          .padding(7.dp) else Modifier)) { title() }
      } else Column(Modifier.weight(1f)) { path() }
      actions()
    }
    HorizontalDivider(color = scheme.outline)
  }
}

@Composable
internal fun S60Path(state: BrowserUiState, home: () -> Unit, open: (String) -> Unit) {
  val scroll = rememberScrollState()
  val root = stringResource(R.string.internal_storage)
  val tabs = LocalTabs.current
  val places = listOf(DeskItem(root, "drive") { open(Environment.getExternalStorageDirectory().path) }) +
    state.segments.map { DeskItem(it.name, "folder") { open(it.path) } }
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val homeLabel = stringResource(R.string.home)
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = home)
      .semantics { contentDescription = homeLabel }, contentAlignment = Alignment.Center) {
      S60Icon("home", Modifier.size(33.dp))
    }
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      places.forEachIndexed { index, place ->
        if (index > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp))
        Box(Modifier.clickable(role = Role.Button, onClick = place.run).heightIn(min = 48.dp)
          .widthIn(max = 210.dp).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
          if (index == 0 && places.size > 1)
            S60Icon("drive", Modifier.size(30.dp).semantics { contentDescription = root })
          else Text(place.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            color = if (index == places.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall)
        }
      }
    }
    if (tabs != null) {
      val label = stringResource(R.string.tabs)
      Box(Modifier.size(48.dp).clickable(role = Role.Button) { tabs.visible = true }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        S60Icon("tabs", Modifier.size(32.dp))
      }
    }
  }
}

@Composable
internal fun S60Tools(
  state: BrowserUiState, list: LazyGridState, writable: Boolean, open: (String) -> Unit,
  home: () -> Unit, settings: () -> Unit, search: () -> Unit, commands: () -> Unit, undo: () -> Unit,
  grid: () -> Unit, create: (Boolean) -> Unit, select: () -> Unit, tools: () -> Unit, panes: () -> Unit,
  sort: () -> Unit, more: () -> Unit, back: () -> Unit, preferred: List<DeskItem>,
) {
  val show = LocalPanel.current
  val tabs = LocalTabs.current
  val find = stringResource(R.string.search)
  val menu = stringResource(R.string.s60_options)
  val entries = listOfNotNull(
    if (writable && state.entries.isNotEmpty()) DeskItem(stringResource(R.string.select_item), "check", run = select) else null,
    if (writable) DeskItem(stringResource(R.string.new_folder), "folder") { create(true) } else null,
    if (writable) DeskItem(stringResource(R.string.new_file), "file") { create(false) } else null,
    DeskItem(find, "search", run = search),
    DeskItem(stringResource(R.string.sort), "sort", run = sort),
    DeskItem(stringResource(if (state.grid) R.string.list_view else R.string.grid_view),
      if (state.grid) "list" else "grid") {
      list.requestScrollToItem(list.firstVisibleItemIndex)
      grid()
    },
    DeskItem(stringResource(R.string.go_path), "edit") { show { close -> Address(state.path, open, close) } },
    DeskItem(stringResource(R.string.home), "home", run = home),
    tabs?.let { DeskItem(stringResource(R.string.tabs), "tabs") { it.visible = true } },
    DeskItem(stringResource(R.string.dual_panes), "folders", run = panes),
    DeskItem(stringResource(R.string.recent_opened), "recent", run = LocalOpened.current),
    DeskItem(stringResource(R.string.undo_history), "undo", run = undo),
    DeskItem(stringResource(R.string.home_actions), "tools", run = commands),
    DeskItem(stringResource(R.string.power_files), "preferences", run = tools),
    DeskItem(stringResource(R.string.settings), "settings", run = settings),
    DeskItem(stringResource(R.string.more_options), "more", run = more),
  )
  Box(Modifier.fillMaxWidth().background(Color(0xff052865)).navigationBarsPadding()) {
    S60Softkeys(R.string.s60_options, { show { close -> S60Options((preferred + entries).distinctBy { it.label }, close, menu) } }, R.string.player_back, back) {
      Box(Modifier.size(58.dp, 50.dp).clickable(role = Role.Button, onClick = search)
        .semantics { contentDescription = find }, contentAlignment = Alignment.Center) {
        S60Icon("search", Modifier.size(36.dp))
      }
    }
  }
}

@Composable
internal fun S60Row(target: Modifier, compact: Boolean, active: Boolean, content: @Composable RowScope.() -> Unit) {
  val colors = MaterialTheme.colorScheme
  var focused by remember { mutableStateOf(false) }
  val edge = if (focused && !active) Modifier.border(2.dp, colors.primary) else Modifier
  CompositionLocalProvider(LocalContentColor provides if (active) Color.White else colors.onSurface) {
    Row(Modifier.onFocusChanged { focused = it.isFocused }.then(target).then(edge)
      .heightIn(min = if (compact) 48.dp else 59.dp).padding(horizontal = 11.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    HorizontalDivider(color = colors.outlineVariant.copy(.55f), thickness = .5.dp)
  }
}
