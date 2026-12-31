package com.local.filemanager.ui.home

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.Trash
import com.local.filemanager.data.TrashItem
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.viewer.Pages
import com.local.filemanager.ui.viewer.Preview
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TrashPreview(item: TrashItem) {
  val result by produceState<Result<List<FileEntry>>?>(null, item) {
    value = withContext(Dispatchers.IO) { runCatching { Trash.preview(item) } }
  }
  var child by remember(item) { mutableStateOf<FileEntry?>(null) }
  val entries = result?.getOrNull()
  val file = if (item.isDirectory) child else entries?.singleOrNull()
  when {
    result == null -> LoadingBar()
    entries == null -> Detail(stringResource(R.string.trash_unavailable))
    file != null -> {
      if (item.isDirectory) PearlButton(onClick = { child = null }) { Text(stringResource(R.string.player_back)) }
      Detail(file.name + " · " + formatSize(file.sizeBytes))
      Box(Modifier.fillMaxWidth().height(270.dp), contentAlignment = Alignment.Center) {
        if (file.name.endsWith(".pdf", true)) Pdf(file)
        else Preview(file, null)
      }
    }
    entries.isEmpty() -> Detail(stringResource(if (item.isDirectory) R.string.empty_folder else R.string.viewer_failed))
    else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 230.dp)) {
      items(entries, key = { it.path }) { entry ->
        Row(Modifier.fillMaxWidth().clickable(enabled = !entry.isDirectory) { child = entry }
          .heightIn(min = 48.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically) {
          if (entry.isDirectory) FolderRowIcon(Modifier.size(28.dp))
          else FileRowIcon(Modifier.size(28.dp), fileKindFor(entry.name))
          Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
            overflow = TextOverflow.MiddleEllipsis)
          if (!entry.isDirectory) Text(formatSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

@Composable
private fun Pdf(entry: FileEntry) {
  var page by remember(entry) { mutableIntStateOf(0) }
  val result by produceState<Result<Pair<android.graphics.Bitmap, Int>>?>(null, entry, page) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        val input = ParcelFileDescriptor.open(File(entry.path), ParcelFileDescriptor.MODE_READ_ONLY)
        ThumbnailLoader.page(input, page, 1024)
      }
    }
  }
  val image = result?.getOrNull()
  when {
    result == null -> LoadingBar()
    image == null -> Detail(stringResource(R.string.viewer_failed))
    else -> Column(Modifier.fillMaxSize()) {
      Image(image.first.asImageBitmap(), entry.name, Modifier.fillMaxWidth().weight(1f))
      if (image.second > 1) Pages(page, image.second, Modifier, compact = true) { page = it }
    }
  }
}
