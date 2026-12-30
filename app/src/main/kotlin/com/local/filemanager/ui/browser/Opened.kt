package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.theme.crystal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal val LocalOpened = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun Opened(
  settings: SettingsStore,
  browse: (String) -> Unit,
  open: (FileEntry, List<FileEntry>) -> Unit,
  dismiss: () -> Unit,
) {
  val root = Environment.getExternalStorageDirectory()
  val entries by produceState<List<FileEntry>?>(null) {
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
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(SearchType.Any, SearchType.Files, SearchType.Folders).forEach { option ->
        FilterChip(
          selected = type == option, onClick = { type = option },
          modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = type == option),
          label = { Text(stringResource(if (option == SearchType.Any) R.string.search_all_types else option.label)) },
        )
      }
    }
    val files = entries?.filter { type == SearchType.Any || it.isDirectory == (type == SearchType.Folders) }
    when {
      files == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
      files.isEmpty() && type != SearchType.Any -> Detail(stringResource(R.string.search_no_match))
      files.isEmpty() -> Detail(stringResource(R.string.storage_empty))
      else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        items(files, key = { it.path }) { item ->
          SheetAction(
            text = {
              Column {
                Text(if (item.path == root.path) stringResource(R.string.internal_storage) else item.name,
                  maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (item.path != root.path) Detail(File(item.path).parent.orEmpty())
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
    TextButton(onClick = { settings.clearOpened(); dismiss() }, enabled = settings.opened.isNotEmpty()) {
      Text(stringResource(R.string.clear_history))
    }
  }
}
