package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.crystal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal val noRecent: () -> Unit = {}
internal val LocalOpened = staticCompositionLocalOf { noRecent }

@Composable
internal fun Opened(
  settings: SettingsStore,
  browse: (String) -> Unit,
  open: (FileEntry, List<FileEntry>) -> Unit,
  dismiss: () -> Unit,
) {
  val root = Environment.getExternalStorageDirectory()
  val resources = LocalResources.current
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val paused by settings.paused.collectAsState()
  val destinations by settings.destinations.collectAsState()
  val deliveries by settings.deliveries.entries.collectAsState()
  val visible = !paused && settings.recording
  val removed = remember { mutableStateListOf<String>() }
  fun forget(path: String, name: String) {
    val restore = settings.forget(path)
    removed.add(path)
    scope.launch {
      snackbar.currentSnackbarData?.dismiss()
      val result = snackbar.showSnackbar(
        resources.getString(R.string.recent_removed) + " · " + name,
        resources.getString(R.string.editor_undo), duration = SnackbarDuration.Long,
      )
      if (result == SnackbarResult.ActionPerformed) {
        restore()
        removed.remove(path)
      }
    }
  }
  val entries by produceState<List<FileEntry>?>(null, visible) {
    if (!visible) {
      value = null
      return@produceState
    }
    value = withContext(Dispatchers.IO) {
      settings.opened.mapNotNull { path ->
        val file = File(path)
        if (!file.canRead() || file.isHidden || path.contains("/.")) return@mapNotNull null
        FileEntry(file.name, path, file.isDirectory, file.length(), file.lastModified())
      }
    }
  }
  BrowserSheet(stringResource(R.string.recent_opened), dismiss) {
    var type by rememberSaveable { mutableStateOf(SearchType.Any) }
    val glass = com.local.filemanager.ui.theme.LocalGlass.current
    if (glass) {
      RecentSegments(type) { type = it }
    } else {
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SearchType.Any, SearchType.Files, SearchType.Folders).forEach { option ->
          FilterChip(
            selected = type == option, onClick = { type = option },
            modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = type == option),
            label = { Text(stringResource(if (option == SearchType.Any) R.string.search_all_types else option.label)) },
          )
        }
      }
    }
    SnackbarHost(snackbar)
    val files = entries?.filter {
      it.path !in removed && (type == SearchType.Any || it.isDirectory == (type == SearchType.Folders))
    }
    when {
      !visible -> Detail(stringResource(R.string.find_paused))
      files == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
      files.isEmpty() && type != SearchType.Any -> Detail(stringResource(R.string.search_no_match))
      files.isEmpty() -> Detail(stringResource(R.string.storage_empty))
      else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        items(files, key = { it.path }) { item ->
          SheetAction(
            text = {
              val name = if (item.path == root.path) stringResource(R.string.internal_storage) else item.name
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                  Text(name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  if (item.path != root.path) Text(File(item.path).parent.orEmpty().removePrefix(root.path).ifEmpty { stringResource(R.string.internal_storage) },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                IconButton(onClick = { forget(item.path, name) }) {
                  Icon(Icons.Rounded.Close, stringResource(R.string.recent_remove) + " " + name)
                }
              }
            },
            leadingIcon = {
              val icon = Modifier.size(36.dp)
              if (item.isDirectory) StyledFolder(item.path, icon) { FolderRowIcon(icon) }
              else Thumbnail(item, icon)
            },
            onClick = {
              dismiss()
              if (item.isDirectory) browse(item.path) else open(item, files)
            },
          )
        }
      }
    }
    TextButton(onClick = { settings.clearOpened(); dismiss() },
      enabled = settings.opened.isNotEmpty() || settings.hasPositions || destinations.isNotEmpty() || deliveries.isNotEmpty()) {
      Text(stringResource(R.string.clear_history))
    }
  }
}
