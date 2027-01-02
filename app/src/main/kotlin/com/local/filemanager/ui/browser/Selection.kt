package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.StyledFolder
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.ActionButton
import java.io.File
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
internal fun Selection(
  entries: List<FileEntry>,
  folder: String,
  remove: (String) -> Unit,
  invert: () -> Unit,
  dismiss: () -> Unit,
) {
  val folders = remember(entries) { entries.filter { it.isDirectory }.map { it.path } }
  val files = remember(entries) { entries.sumOf { if (it.isDirectory) 0L else it.sizeBytes } }
  val nested by produceState<Result<Long>?>(null, folders) {
    value = null
    value = withContext(Dispatchers.IO) {
      val job = currentCoroutineContext()
      runCatching { FileOperations.bytes(folders) { !job.isActive } }
    }
  }
  val bytes = nested?.getOrNull()?.plus(files)
  val locale = LocalResources.current.configuration.locales[0]
  val aqua = LocalAqua.current
  BrowserSheet(stringResource(R.string.selected_count, entries.size), dismiss) {
    val total = when {
      nested == null -> stringResource(R.string.loading)
      bytes == null -> stringResource(R.string.storage_failed)
      bytes < 1024 -> formatSize(bytes)
      else -> formatSize(bytes) + " · " + NumberFormat.getIntegerInstance(locale).format(bytes) + " B"
    }
    Detail(total)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
      itemsIndexed(entries, key = { _, entry -> entry.path }) { index, entry ->
        Row(
          Modifier.fillMaxWidth().then(if (aqua) Modifier.background(finderStripe(index)) else Modifier)
            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val icon = Modifier.size(40.dp)
          if (entry.isDirectory) StyledFolder(entry.path, icon) { FolderRowIcon(icon) }
          else Thumbnail(entry, icon)
          Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            val parent = File(entry.path).parent
            val size = if (entry.isDirectory) stringResource(R.string.properties_type_folder) else formatSize(entry.sizeBytes)
            Text(
              if (parent == null || parent == folder) size else "$size · $parent",
              style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            )
          }
          IconButton(onClick = { remove(entry.path) }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.deselect_item) + " " + entry.name)
          }
        }
      }
    }
    FlowRow(
      Modifier.fillMaxWidth().padding(top = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
      TextButton(onClick = invert) { Text(stringResource(R.string.selection_invert)) }
      if (!sheetClose) ActionButton(onClick = dismiss) { Text(stringResource(R.string.review_done)) }
    }
  }
}
