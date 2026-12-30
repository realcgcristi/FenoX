package com.local.filemanager.ui.media

import android.os.Environment
import android.system.Os
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.local.filemanager.R
import com.local.filemanager.ui.viewer.ImageOption
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.MediaBucket
import com.local.filemanager.data.MediaItem
import com.local.filemanager.data.MediaKind
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Trash
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.analysis.Confirm
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.External
import com.local.filemanager.ui.browser.FileOptions
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.viewer.QuickLook
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private fun MediaItem.snapshot(kind: MediaKind): StorageItem? {
  val path = path ?: return null
  if (!path.startsWith("${Environment.getExternalStorageDirectory().path}/") || Trash.reserved(path)) return null
  val file = File(path)
  if (name != file.name || file.normalize().path != path) return null
  val category = when (kind) {
    MediaKind.Image -> AnalysisCategory.Images
    MediaKind.Video -> AnalysisCategory.Videos
    MediaKind.Audio -> AnalysisCategory.Audio
  }
  val stat = runCatching { Os.lstat(path) }.getOrNull() ?: return null
  val item = StorageItem(file.parent ?: return null, name, category, stat)
  // mediastore can index the rename time when a file returns from trash
  val indexed = dateModified == item.modified || dateModified == stat.st_ctime * 1000L
  return item.takeIf { indexed && it.bytes == sizeBytes && it.matches() }
}

@Composable
internal fun MediaOptions(
  item: MediaItem,
  bucket: MediaBucket?,
  state: MediaUiState,
  browse: (String) -> Unit,
  open: (MediaItem) -> Unit,
  review: (List<FileEntry>) -> Unit,
  move: (List<StorageItem>) -> Unit,
  play: (List<MediaItem>) -> Unit,
  album: (String) -> Unit,
  dismiss: () -> Unit,
) {
  var removing by remember { mutableStateOf(false) }
  var preview by remember { mutableStateOf(false) }
  val title = bucket?.name ?: item.name
  val items = bucket?.items ?: listOf(item)
  val files by produceState<List<StorageItem>?>(null, item, bucket, removing && bucket != null) {
    if (bucket == null || removing) value = withContext(Dispatchers.IO) {
      items.mapNotNull {
        ensureActive()
        it.snapshot(state.kind)
      }
    }
  }
  val available = files
  if (preview) {
    val nearby = remember(state.items, item) {
      val index = state.items.indexOf(item)
      if (index < 0) listOf(item)
      else state.items.subList(maxOf(0, index - 64), minOf(state.items.size, index + 65))
    }
    QuickLook(
      entries = remember(nearby) { nearby.mapNotNull { it.entry() } },
      start = item.path.orEmpty(),
      onDismiss = dismiss,
      onOpen = { file ->
        dismiss()
        nearby.firstOrNull { it.path == file.path }?.let(open)
      },
    )
  } else if (available == null && (bucket == null || removing)) {
    BackHandler(onBack = dismiss)
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
      delay(150)
      waiting = true
    }
    if (waiting) BrowserSheet(title, dismiss) {
      LinearWavyProgressIndicator()
      Text(stringResource(R.string.loading))
    }
  } else if (removing && available != null) {
    if (available.size == items.size) Confirm(available, state.hasAccess && !state.busy, dismiss) {
      dismiss()
      move(available)
    } else BrowserSheet(title, dismiss) {
      Detail(stringResource(R.string.storage_failed))
    }
  } else if (bucket != null) {
    val parent = remember(bucket) {
      val path = item.path?.let { File(it).parent }
      val root = Environment.getExternalStorageDirectory().path
      path?.takeIf { folder ->
        (folder == root || folder.startsWith("$root/")) && !Trash.reserved(folder) &&
          items.all { it.path != null && File(it.path).parent == folder }
      }
    }
    BrowserSheet(title, dismiss) {
      Detail(pluralStringResource(R.plurals.items_count, items.size, items.size) + " · " + formatSize(bucket.sizeBytes))
      Option(R.string.quick_open, Icons.Rounded.Folder) { dismiss(); album(bucket.id) }
      if (state.kind == MediaKind.Image && parent != null) {
        ImageOption(remember(items) { items.mapNotNull { it.entry() } }, dismiss)
      }
      if (state.kind == MediaKind.Audio) {
        Option(R.string.player_play, Icons.Rounded.PlayArrow) { dismiss(); play(items) }
      } else if (items.any { it.path != null }) {
        Option(R.string.storage_review, Icons.Rounded.PhotoLibrary) { dismiss(); review(items.mapNotNull { it.entry() }) }
      }
      if (parent != null) {
        Option(R.string.open_location, Icons.Rounded.FolderOpen) { dismiss(); browse(parent) }
        Option(R.string.bin_move, Icons.Rounded.DeleteOutline) { removing = true }
      }
    }
  } else if (available?.size == 1) {
    FileOptions(available.single(), dismiss, browse, preview = { preview = true }, move = { removing = true })
  } else BrowserSheet(item.name, dismiss) {
    Detail(formatSize(item.sizeBytes))
    External(item.name, item.uri.toUri(), item.mimeType ?: "*/*", dismiss)
  }
}

private fun MediaItem.entry() = path?.let { FileEntry(name, it, false, sizeBytes, dateModified) }
