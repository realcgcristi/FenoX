package com.local.filemanager.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.*

internal enum class Tool(val title: Int, val icon: ImageVector) {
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
}

@Composable
internal fun tools(settings: SettingsStore): List<Tool> {
  val names by settings.toolbar.collectAsStateWithLifecycle()
  val metro = LocalMetro.current
  return remember(names, metro) {
    names?.mapNotNull { name -> Tool.entries.find { it.name == name } }
      ?: if (metro) listOf(Tool.Folder, Tool.Select, Tool.Sort, Tool.Search) else Tool.entries.take(4)
  }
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
  more: () -> Unit,
  perform: (Tool) -> Unit,
) {
  val tools = tools(settings)
  if (tools.isEmpty()) return
  fun available(tool: Tool) = when (tool) {
    Tool.Select -> selectable
    Tool.Folder, Tool.File, Tool.Panes -> writable
    else -> true
  }
  if (LocalMetro.current) {
    MetroBar(onMore = more) {
      for (tool in tools) {
        MetroButton(label = tool.title, onClick = { perform(tool) }, enabled = available(tool)) {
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
            onClick = { perform(tool) }, enabled = enabled,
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
          IconButton(onClick = { perform(tool) }, enabled = enabled, modifier = Modifier.crystal()) {
            Icon(tool.icon, stringResource(tool.title))
          }
        }
      }
    }
  }
}

@Composable
internal fun CustomizeToolbar(settings: SettingsStore, dismiss: () -> Unit) {
  val chosen = tools(settings)
  fun save(order: List<Tool>) = settings.toolbar(order.map { it.name })
  BrowserSheet(stringResource(R.string.toolbar), dismiss) {
    (chosen + (Tool.entries - chosen.toSet())).forEach { tool ->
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
    TextButton(onClick = { settings.toolbar(null) }) { Text(stringResource(R.string.home_reset)) }
  }
}
