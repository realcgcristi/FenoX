package com.local.filemanager.ui.browser

import android.content.Context
import androidx.core.content.edit
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.*

internal interface ToolbarItem {
  val title: Int
  val icon: ImageVector
}

internal enum class Tool(override val title: Int, override val icon: ImageVector) : ToolbarItem {
  Tabs(R.string.tabs, Icons.Rounded.Tab),
  Folder(R.string.new_folder, Icons.Rounded.CreateNewFolder),
  Recent(R.string.recent_opened, Icons.Rounded.History),
  Panes(R.string.dual_panes, Icons.Rounded.VerticalSplit),
  File(R.string.new_file, Icons.Rounded.NoteAdd),
  Search(R.string.search, Icons.Rounded.Search),
  Refresh(R.string.refresh, Icons.Rounded.Refresh),
  History(R.string.folder_history, Icons.Rounded.FolderOpen),
  Settings(R.string.settings, Icons.Rounded.Settings),
  Select(R.string.select_item, Icons.Rounded.Checklist),
  Sort(R.string.sort, Icons.Rounded.SwapVert),
  Activity(R.string.file_activity, Icons.Rounded.Queue),
}

internal enum class Pick(override val title: Int, override val icon: ImageVector) : ToolbarItem {
  Copy(R.string.action_copy, Icons.Rounded.ContentCopy),
  Cut(R.string.action_cut, Icons.Rounded.ContentCut),
  Delete(R.string.action_delete, Icons.Rounded.Delete),
  Share(R.string.action_share, Icons.Rounded.Share),
  Rename(R.string.action_rename, Icons.Rounded.DriveFileRenameOutline),
  Tags(R.string.tags, Icons.Rounded.Sell),
  Images(R.string.images_tools, Icons.Rounded.PhotoSizeSelectLarge),
  Compress(R.string.action_compress, Icons.Rounded.FolderZip),
  Properties(R.string.action_properties, Icons.Rounded.Info),
  Path(R.string.copy_path, Icons.Rounded.Link),
}

internal val Context.preferences get() = getSharedPreferences("selection_toolbar", Context.MODE_PRIVATE)

@Composable
internal fun picks(): List<Pick> {
  val prefs = LocalContext.current.preferences
  val metro = LocalMetro.current
  val saved by produceState(prefs.getString("order", null), prefs) {
    val update = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> value = prefs.getString("order", null) }
    prefs.registerOnSharedPreferenceChangeListener(update)
    awaitDispose { prefs.unregisterOnSharedPreferenceChangeListener(update) }
  }
  return remember(saved, metro) {
    saved?.split(',')?.mapNotNull { name -> Pick.entries.find { it.name == name } }
      ?: if (metro) listOf(Pick.Delete, Pick.Cut, Pick.Copy, Pick.Share) else Pick.entries.take(3)
  }
}

@Composable
internal fun tools(settings: SettingsStore): List<Tool> {
  val names by settings.toolbar.collectAsStateWithLifecycle()
  val metro = LocalMetro.current
  val aero = LocalAero.current
  return remember(names, metro, aero) {
    names?.mapNotNull { name -> Tool.entries.find { it.name == name } }
      ?: when {
        metro -> listOf(Tool.Folder, Tool.Select, Tool.Sort, Tool.Search, Tool.Activity)
        aero -> listOf(Tool.Tabs, Tool.Recent, Tool.Panes, Tool.Refresh, Tool.Settings, Tool.Activity)
        else -> Tool.entries.take(4) + Tool.Activity
      }
  }
}

@Composable
internal fun slots(selection: Boolean): Int {
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val insets = WindowInsets.safeDrawing
  val margin = (insets.getLeft(density, direction) + insets.getRight(density, direction)) / density.density
  val width = LocalConfiguration.current.screenWidthDp - margin
  val scale = density.fontScale.coerceAtLeast(1f)
  val count = when {
    LocalXmb.current -> (width - 16) / 114
    LocalMetro.current -> (width - 92).coerceAtMost(332f) / 68
    LocalAqua.current -> (width - 40) / 51
    selection -> (width - 40) / (74 * scale)
    LocalAero.current -> (width - 24) / 48
    else -> (width - 40) / 56
  }
  val reserved = when {
    !selection || LocalMetro.current -> 0
    LocalConsole.current == Style.Gear -> 2
    else -> 1
  }
  return (count.toInt() - reserved).coerceAtLeast(1)
}

@Composable
internal fun Modifier.dock(): Modifier {
  if (!LocalDots.current) return this
  val surface = MaterialTheme.colorScheme.surface
  return background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface.copy(alpha = .8f))))
}

@Composable
internal fun Dock(actions: @Composable RowScope.() -> Unit) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = CircleShape,
    color = colors.surfaceContainerHigh,
    contentColor = colors.onSurface,
    shadowElevation = 3.dp,
    border = BorderStroke(0.5.dp, colors.onSurface.copy(alpha = .09f)),
  ) {
    Row(
      Modifier.horizontalScroll(rememberScrollState()).padding(4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      content = actions,
    )
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Toolbar(
  settings: SettingsStore,
  backdrop: LayerBackdrop?,
  writable: Boolean,
  selectable: Boolean,
  menuOpen: Boolean,
  more: () -> Unit,
  perform: (Tool) -> Unit,
) {
  val chosen = tools(settings)
  if (chosen.isEmpty()) return
  val capacity = slots(false)
  val tools = if (chosen.size <= capacity) chosen else chosen.filterNot { it == Tool.Activity }.take(capacity - 1) + Tool.Activity
  var expanded by rememberSaveable { mutableStateOf(false) }
  fun available(tool: Tool) = when (tool) {
    Tool.Select -> selectable
    Tool.Folder, Tool.File, Tool.Panes -> writable
    else -> true
  }
  fun select(tool: Tool) {
    if (tool == Tool.Activity && chosen.size > capacity) expanded = true else perform(tool)
  }
  if (expanded) ActivityMenu({ expanded = false }) {
    for (tool in chosen - tools.toSet()) {
      if (tool == Tool.Recent && settings.recording && LocalOpened.current !== noRecent) continue
      if (available(tool)) Option(tool.title, tool.icon) {
        expanded = false
        perform(tool)
      }
    }
  }
  if (LocalXmb.current) {
    XmbDock {
      for (tool in tools) XmbCommand(tool, available(tool)) { select(tool) }
    }
    return
  }
  if (LocalAqua.current) {
    FinderDock {
      for (tool in tools) AquaTool(tool.title, { select(tool) }, available(tool)) {
        Icon(tool.icon, null, Modifier.size(21.dp))
      }
    }
    return
  }
  if (LocalAero.current) {
    AeroToolbar {
      for (tool in tools) {
        AeroCommand(tool.title, { select(tool) }, available(tool)) {
          Icon(tool.icon, null, Modifier.size(24.dp))
        }
      }
    }
    return
  }
  if (LocalMetro.current) {
    MetroBar(menuOpen = menuOpen, onMore = more) {
      for (tool in tools) {
        MetroButton(label = tool.title, onClick = { select(tool) }, enabled = available(tool)) {
          Icon(tool.icon, null, Modifier.size(20.dp))
        }
      }
    }
    return
  }
  val colors = MaterialTheme.colorScheme
  Box(Modifier.fillMaxWidth().dock().navigationBarsPadding()
    .padding(horizontal = 12.dp, vertical = if (LocalDots.current) 12.dp else 6.dp),
    contentAlignment = Alignment.Center) {
    if (LocalDots.current) {
      val tabs = LocalTabs.current
      Dock {
        for (tool in tools) {
          val enabled = available(tool)
          val active = tool == Tool.Tabs && tabs != null && tabs.entries.any { it.tab == tabs.active }
          IconButton(
            onClick = { select(tool) }, enabled = enabled,
            modifier = Modifier.size(48.dp), shapes = IconButtonDefaults.shapes(shape = CircleShape),
            colors = IconButtonDefaults.iconButtonColors(
              containerColor = if (active) colors.onSurface.copy(alpha = .13f) else Color.Transparent,
              contentColor = colors.onSurface,
            ),
          ) {
            Icon(tool.icon, stringResource(tool.title), Modifier.size(22.dp))
          }
        }
      }
      return@Box
    }
    HorizontalFloatingToolbar(
      expanded = true, modifier = Modifier.glass(backdrop),
      contentPadding = PaddingValues(horizontal = 8.dp),
      colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
        toolbarContainerColor = colors.surfaceContainerHigh.panel(), toolbarContentColor = colors.onSurface,
      ),
    ) {
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tools.forEach { tool ->
          val enabled = available(tool)
          IconButton(onClick = { select(tool) }, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(tool.icon, stringResource(tool.title))
          }
        }
      }
    }
  }
}

@Composable
internal fun CustomizeToolbar(settings: SettingsStore, dismiss: () -> Unit) {
  val prefs = LocalContext.current.preferences
  val fixed = LocalConsole.current in listOf(Style.S60, Style.Newton, Style.Mobile65)
  var selection by rememberSaveable(fixed) { mutableStateOf(fixed) }
  BrowserSheet(stringResource(R.string.toolbar), dismiss) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(selected = !selection, onClick = { selection = false },
        label = { Text(stringResource(R.string.toolbar)) })
      FilterChip(selected = selection, onClick = { selection = true },
        label = { Text(stringResource(R.string.selection_toolbar)) })
    }
    if (selection) {
      EditTools(picks(), Pick.entries) { order ->
        prefs.edit { putString("order", order?.joinToString(",") { it.name }) }
      }
    } else {
      EditTools(tools(settings), Tool.entries) { order -> settings.toolbar(order?.map { it.name }) }
    }
  }
}

@Composable
private fun <T : ToolbarItem> EditTools(chosen: List<T>, all: List<T>, save: (List<T>?) -> Unit) {
  (chosen + (all - chosen.toSet())).forEach { tool ->
    val index = chosen.indexOf(tool)
    val title = stringResource(tool.title)
    fun shift(delta: Int) = save(chosen.toMutableList().apply { add(index + delta, removeAt(index)) })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Checkbox(index >= 0, { enabled -> save(if (enabled) chosen + tool else chosen - tool) },
        modifier = Modifier.semantics { contentDescription = title })
      Icon(tool.icon, null, Modifier.size(20.dp))
      Text(title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleSmall)
      if (index >= 0) {
        IconButton({ shift(-1) }, enabled = index > 0) {
          Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.home_up, title))
        }
        IconButton({ shift(1) }, enabled = index < chosen.lastIndex) {
          Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.home_down, title))
        }
      }
    }
  }
  TextButton(onClick = { save(null) }) { Text(stringResource(R.string.home_reset)) }
}
