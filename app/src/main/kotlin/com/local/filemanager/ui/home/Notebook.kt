package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.NewtonIcon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

@Composable
internal fun NewtonGrid(entries: List<DeskItem>, hold: ((DeskItem) -> Unit)? = null) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val count = (maxWidth / (100.dp * LocalDensity.current.fontScale)).toInt().coerceIn(2, 8)
    Column {
      for (row in entries.chunked(count)) Row(Modifier.fillMaxWidth()) {
        for (entry in row) {
          Column(Modifier.weight(1f).combinedClickable(role = Role.Button, onClick = entry.run,
            onLongClick = hold?.let { { it(entry) } }).padding(horizontal = 2.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            NewtonIcon(entry.picture, Modifier.size(36.dp))
            Text(entry.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
              textAlign = androidx.compose.ui.text.style.TextAlign.Center)
          }
        }
        if (row.size < count) Spacer(Modifier.weight((count - row.size).toFloat()))
      }
    }
  }
}

@Composable
internal fun NewtonDrawer(label: Int, entries: List<DeskItem>, close: () -> Unit) {
  BrowserSheet(stringResource(label), close) {
    NewtonGrid(entries.map { item -> DeskItem(item.label, item.picture) { close(); item.run() } })
  }
}

@Composable
internal fun Notebook(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val ink = colors.onSurface
  val scroll = rememberScrollState()
  val scope = rememberCoroutineScope()
  val show = LocalPanel.current
  val commands = LocalPalette.current
  val store = SettingsStore.get(LocalContext.current)
  var section by rememberSaveable { mutableIntStateOf(0) }
  var grid by rememberSaveable { mutableStateOf(false) }
  BackHandler(grid || section != 0) { if (section != 0) section = 0 else grid = false }
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    fun options(entry: DeskItem) = show { close ->
      BrowserSheet(entry.label, close) {
        if (entry.note.isNotEmpty()) Detail(entry.note)
        for (action in space.commands(entry)) SheetAction({ Text(action.label) },
          { NewtonIcon(action.picture, Modifier.size(25.dp)) }) { close(); action.run() }
      }
    }
    fun select(id: Int) {
      section = id
      scope.launch { scroll.scrollTo(0) }
    }
    val current = section.takeIf { it in space.groups } ?: 0
    val groups = listOf(DeskItem(stringResource(R.string.home), "home") { select(0) }) + space.groups.keys.map { id ->
      DeskItem(stringResource(id), "folder") { select(id) }
    }
    val extras = listOf(space.storage, space.search, space.refresh, space.customize, space.prefs) + space.tabs + space.windows
    val drawer = { show { close -> NewtonDrawer(R.string.newton_extras, extras, close) } }
    Box(modifier.fillMaxSize().background(colors.surface).safeDrawingPadding()) {
      Column(Modifier.fillMaxSize().border(1.dp, ink)) {
        DeskMenu(groups) { _, more -> NewtonTab(stringResource(if (current == 0) R.string.home else current), more) }
        if (refreshing) Meter(Modifier.height(3.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 6.dp)) {
          if (!access) Text(stringResource(R.string.permission_body), Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium)
          for ((id, entries) in space.groups) {
            if (current != 0 && current != id) continue
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f).heightIn(min = 42.dp).clickable { select(if (current == id) 0 else id) },
                verticalAlignment = Alignment.CenterVertically) {
                NewtonIcon("file", Modifier.size(21.dp))
                Text(stringResource(id), Modifier.padding(horizontal = 5.dp).semantics { heading() },
                  style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f).height(3.dp).background(ink))
              }
              DeskMenu(groups) { active, more -> NewtonKey(R.string.luna_folders, "folder", more, active) }
              NewtonKey(R.string.home_customize, "route", customize)
            }
            if (grid) NewtonGrid(entries, ::options)
            else for (item in entries) {
              Row(Modifier.fillMaxWidth().ruled(ink).combinedClickable(role = Role.Button,
                onClick = item.run, onLongClick = { options(item) }).heightIn(min = 46.dp).padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                NewtonIcon(item.picture, Modifier.size(25.dp))
                Text(item.label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.titleMedium)
                if (item.note.isNotBlank()) Text(item.note, Modifier.fillMaxWidth(.39f), maxLines = 2,
                  overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodySmall,
                  textAlign = androidx.compose.ui.text.style.TextAlign.End)
              }
            }
            if (id == R.string.glass_device && access) drives()
          }
        }
        NewtonStrip {
          NewtonKey(R.string.settings, "info", settings)
          NewtonKey(R.string.home_customize, "pen", customize)
          NewtonKey(R.string.search, "keyboard", space.search.run)
          if (space.tabs.isNotEmpty()) DeskMenu(space.tabs) { active, more -> NewtonKey(R.string.sync_new, "new", more, active) }
          Spacer(Modifier.weight(1f))
          DeskMenu(groups) { active, more -> NewtonKey(R.string.luna_folders, "folder", more, active) }
          NewtonKey(R.string.more_options, "route", drawer)
        }
        NewtonDock(
          names = { show { close -> NewtonDrawer(R.string.newton_names, space.places.sortedBy { it.label.lowercase() }, close) } },
          dates = { if (access) open(HomeCategory.NewFiles) else grant() }, extras = drawer,
          undo = { show { close -> UndoHistory(store.hidden.value, close) } },
          find = space.search.run, assist = commands,
          page = { step -> scope.launch { scroll.scrollTo(scroll.value + step * scroll.viewportSize * 4 / 5) } },
          overview = { grid = !grid },
        )
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
