package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.edit
import com.local.filemanager.ui.icons.FolderStyle
import com.local.filemanager.ui.icons.StyledFolder
import com.local.filemanager.ui.icons.BookmarkGlyph

private val actions = listOf(
  R.string.shelf_add, R.string.localsend, R.string.coverage_check, R.string.media_tools, R.string.scan_tools, R.string.archive_tools,
  R.string.list_export, R.string.time_edit, R.string.file_links, R.string.project_title, R.string.project_links,
  R.string.compare_zip, R.string.offline_check, R.string.references, R.string.affected_links, R.string.templates, R.string.folder_twins, R.string.flatten_here, R.string.checksums,
  R.string.automation, R.string.snapshot_title, R.string.git_open, R.string.folder_style,
  R.string.go_path, R.string.integrity_scan, R.string.wifi_drop, R.string.select_pattern, R.string.saved_groups, R.string.file_handlers, R.string.mtp,
  R.string.root_files, R.string.shizuku, R.string.offline_packs, R.string.merge_three, R.string.side_compare,
)

private class Order(context: Context) {
  val store = context.getSharedPreferences("file_actions", Context.MODE_PRIVATE)
  val ids = actions.associateBy { context.resources.getResourceEntryName(it) }
  val keys = (store.getString("order", "").orEmpty().split(',').filter { it in ids } + ids.keys).distinct()
  val hidden = store.getStringSet("hidden", emptySet()).orEmpty()
}

internal class ToolList {
  internal class Action(val label: Int, val icon: ImageVector, val run: () -> Unit)
  val tools = mutableListOf<Action>()
  fun add(label: Int, icon: ImageVector, action: () -> Unit) { tools += Action(label, icon, action) }
}

@Composable
internal fun Ordered(block: ToolList.() -> Unit) {
  val context = LocalContext.current
  val order = remember { Order(context) }
  val tools = ToolList().apply(block).tools.associateBy { it.label }
  for (key in order.keys) {
    val option = tools[order.ids[key]] ?: continue
    if (key !in order.hidden) Option(option.label, option.icon, option.run)
  }
}

@Composable
internal fun Orders(close: () -> Unit) {
  val context = LocalContext.current
  val order = remember { Order(context) }
  val rows = remember { order.keys.toMutableStateList() }
  var hidden by remember { mutableStateOf(order.hidden) }
  BrowserSheet(stringResource(R.string.menu_order), close) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 410.dp)) {
      items(rows, key = { it }) { key ->
        val index = rows.indexOf(key)
        val label = order.ids.getValue(key)
        Row(Modifier.fillMaxWidth().animateItem(), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) {
            Choice(label, key !in hidden) { hidden = if (it) hidden - key else hidden + key }
          }
          ToolButton({ rows.add(index - 1, rows.removeAt(index)) }, enabled = index > 0) {
            androidx.compose.material3.Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_up))
          }
          ToolButton({ rows.add(index + 1, rows.removeAt(index)) }, enabled = index < rows.lastIndex) {
            androidx.compose.material3.Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_down))
          }
        }
      }
    }
    Run(R.string.editor_save) {
      order.store.edit { putString("order", rows.joinToString(",")).putStringSet("hidden", hidden) }
      close()
    }
    BorderButton({ rows.clear(); rows.addAll(order.ids.keys); hidden = emptySet() }, Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.setup_defaults))
    }
  }
}

@Composable
internal fun SelectionActions(entries: List<FileEntry>, dismiss: () -> Unit) {
  val single = entries.singleOrNull()
  val recording = SettingsStore.get(LocalContext.current).recording
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  val audio = entries.any {
    com.local.filemanager.ui.icons.fileKindFor(it.name) in listOf(
      com.local.filemanager.ui.icons.FileKind.Audio, com.local.filemanager.ui.icons.FileKind.Video,
      com.local.filemanager.ui.icons.FileKind.Image, com.local.filemanager.ui.icons.FileKind.Document) ||
      com.local.filemanager.playback.playlist(it.name)
  }
  Ordered {
    fun tool(title: Int, icon: ImageVector, panel: Panel) = add(title, icon) { dismiss(); show(panel) }
    tool(R.string.offline_check, Icons.Rounded.OfflinePin) { close -> Offline(entries.associate { it.path to null }, close = close) }
    tool(R.string.localsend, Icons.Rounded.Send) { LocalSend(entries, it) }
    if (single != null && recording && "/." !in single.path)
      tool(R.string.coverage_check, Icons.Rounded.Verified) { com.local.filemanager.ui.home.Coverage(File(single.path), null, it) }
    if (recording) tool(R.string.shelf_add, Icons.Rounded.CollectionsBookmark) { Shelf(entries.map { e -> e.path }, reveal, it) }
    if (single?.isDirectory == true || entries.all { it.name.endsWith(".pdf", true) ||
        com.local.filemanager.ui.icons.fileKindFor(it.name) == com.local.filemanager.ui.icons.FileKind.Image })
      tool(R.string.scan_tools, Icons.Rounded.DocumentScanner) { Scan31(entries, it) }
    if (entries.size > 1 && entries.all { it.isDirectory })
      tool(R.string.flatten_here, Icons.Rounded.FolderOpen) { Flatten(entries.map { e -> e.path }, it) }
    if (audio || single?.isDirectory == true)
      tool(R.string.media_tools, Icons.Rounded.LibraryMusic) { Media31(entries, it) }
    tool(R.string.archive_tools, Icons.Rounded.FolderZip) { ArchiveTools(entries, it) }
    tool(R.string.time_edit, Icons.Rounded.Schedule) { Attributes(entries, it) }
    tool(R.string.list_export, Icons.Rounded.List) { FileList(entries, it) }
    if (entries.size == 3 && entries.all { !it.isDirectory && com.local.filemanager.ui.editor.editable(it.name) })
      tool(R.string.merge_three, Icons.Rounded.Merge) { com.local.filemanager.ui.viewer.MergeThree(entries, it) }
    if (entries.size == 2 && entries.all { !it.isDirectory && it.name.endsWith(".zip", true) })
      tool(R.string.compare_zip, Icons.Rounded.CompareArrows) { close ->
        ZipCheck(File(entries.first().path), close, second = File(entries.last().path))
      }
    if (entries.size == 2 && entries.all { it.isDirectory })
      tool(R.string.side_compare, Icons.Rounded.CompareArrows) { Folders(entries, it) }
    if (single != null && single.isDirectory)
      tool(R.string.affected_links, Icons.Rounded.Link) { Affected(File(single.path), close = it) }
    if (single != null && !single.isDirectory)
      tool(R.string.references, Icons.Rounded.Link) { References(File(single.path), it) }
    if (single != null) tool(R.string.file_links, Icons.Rounded.Link) { Links(single, it) }
  }
}

@Composable
internal fun FileTools(state: BrowserUiState, open: (String) -> Unit, select: (Set<String>) -> Unit, close: () -> Unit) {
  var tool by remember { mutableStateOf<Panel?>(null) }
  val panel = tool
  if (panel != null) {
    panel { tool = null }
    return
  }
  BrowserSheet(stringResource(R.string.power_files), close) {
    Detail(state.path)
    Ordered {
      fun route(label: Int, icon: ImageVector, block: Panel) = add(label, icon) { tool = block }
      route(R.string.go_path, Icons.Rounded.FolderOpen) { Address(state.path, { close(); open(it) }, it) }
      route(R.string.wifi_drop, Icons.Rounded.Wifi) { Receive(File(state.path), it) }
      route(R.string.integrity_scan, Icons.Rounded.FactCheck) { Examine(File(state.path), it) }
      if (state.entries.isNotEmpty()) {
        route(R.string.select_pattern, Icons.Rounded.Checklist) { SelectPattern(state.entries, { select(it); close() }, it) }
        route(R.string.list_export, Icons.Rounded.List) { FileList(state.selectedEntries.ifEmpty { state.entries }, it) }
      }
      route(R.string.saved_groups, Icons.Rounded.Bookmarks) { Groups({ close(); open(it) }, it) }
      route(R.string.file_handlers, Icons.Rounded.OpenInNew) { Handlers(null, it) }
      route(R.string.archive_tools, Icons.Rounded.FolderZip) { ArchiveTools(state.selectedEntries, it) }
      route(R.string.offline_packs, Icons.Rounded.Language) { Packs(it) }
      route(R.string.mtp, Icons.Rounded.Usb) { Portable(it) }
      route(R.string.root_files, Icons.Rounded.AdminPanelSettings) { SystemFiles(false, it) }
      route(R.string.shizuku, Icons.Rounded.AdminPanelSettings) { SystemFiles(true, it) }
    }
    Option(R.string.menu_order, Icons.Rounded.Tune) { tool = { Orders(it) } }
  }
}

@Composable
internal fun Groups(open: (String) -> Unit, close: () -> Unit) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  val paths by settings.bookmarks.collectAsStateWithLifecycle()
  var target by remember { mutableStateOf<String?>(null) }
  var editing by remember { mutableStateOf(false) }
  val groups = paths.groupBy { settings.group(it) }.toSortedMap()
  val selected = target
  if (selected != null && editing) {
    FolderStyle(selected) { editing = false }
    return
  }
  BrowserSheet(stringResource(R.string.saved_groups), close) {
    if (selected == null) {
      if (paths.isEmpty()) Detail(stringResource(R.string.empty_folder))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 405.dp)) {
        groups.forEach { (group, files) ->
          item { Text(group.ifEmpty { stringResource(R.string.bookmarks) }, style = MaterialTheme.typography.titleMedium) }
          items(files) { path ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f).clickable { close(); open(path) }.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StyledFolder(path, Modifier.size(26.dp)) { BookmarkGlyph(Modifier.size(26.dp), filled = true) }
                Text(File(path).name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
              }
              ToolButton({ target = path }) {
                androidx.compose.material3.Icon(Icons.Rounded.Edit, stringResource(R.string.folder_style))
              }
            }
          }
        }
      }
    } else {
      Detail(selected)
      var name by remember(selected) { mutableStateOf(settings.group(selected)) }
      ShortField(R.string.saved_groups, name) { name = it.take(64) }
      for (group in groups.keys.filter { it.isNotBlank() }.take(8)) {
        Text(group, Modifier.fillMaxWidth().clickable { name = group }.padding(14.dp))
      }
      Option(R.string.folder_style, Icons.Rounded.Palette) { editing = true }
      Run(R.string.editor_save) {
        settings.group(selected, name)
        target = null
      }
    }
  }
}
