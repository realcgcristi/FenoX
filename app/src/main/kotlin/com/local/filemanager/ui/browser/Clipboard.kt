package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun FileClipboardState.blocked(folder: String): Int? = when {
  paths.any { folder == it || folder.startsWith("$it/") } -> R.string.paste_error_into_itself
  mode == ClipboardMode.Cut && paths.all { File(it).parent == folder } -> R.string.paste_unchanged
  else -> null
}

@Composable
internal fun Clipboard(
  clipboard: FileClipboardState,
  folder: String? = null,
  backdrop: LayerBackdrop? = null,
  writable: Boolean = false,
  clear: () -> Unit = FileClipboard::clear,
  paste: () -> Unit = {},
) {
  if (!clipboard.isActive) return
  var expanded by remember { mutableStateOf(false) }
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val busy = queue.any { it.clipboard === clipboard }
  val blocked = folder?.let(clipboard::blocked)
  val cut = clipboard.mode == ClipboardMode.Cut
  val title = stringResource(R.string.clipboard)
  val action = stringResource(if (cut) R.string.move_here else R.string.copy_here)
  val first = File(clipboard.paths.first())
  val root = Environment.getExternalStorageDirectory()
  val count = pluralStringResource(R.plurals.items_count, clipboard.count, clipboard.count)
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(32.dp)
  Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center) {
    Surface(
      modifier = Modifier.widthIn(max = 530.dp).fillMaxWidth().glass(backdrop, shape),
      color = colors.surfaceContainerHigh.panel(), shape = shape,
      shadowElevation = if (LocalGlass.current) 0.dp else 4.dp,
    ) {
      Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
          Modifier.weight(1f).heightIn(min = 52.dp)
            .clickable(onClickLabel = title, role = Role.Button) { expanded = true }.padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          PendingIcon(first)
          Column(Modifier.weight(1f)) {
            Text(if (clipboard.count == 1) first.name else count, style = MaterialTheme.typography.titleSmall,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val source = when {
              clipboard.paths.any { File(it).parent != first.parent } -> stringResource(R.string.multiple_folders)
              first.parentFile == root -> stringResource(R.string.internal_storage)
              else -> first.parent.orEmpty().removePrefix(root.path)
            }
            Text(if (blocked != null) stringResource(blocked, clipboard.count) else stringResource(R.string.source_folder, source),
              style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
              maxLines = if (blocked == null) 1 else 2, overflow = TextOverflow.MiddleEllipsis)
          }
        }
        if (folder != null) FilledIconButton(onClick = paste, enabled = writable && blocked == null) {
          Icon(if (cut) Icons.Rounded.DriveFileMove else Icons.Rounded.ContentPaste, action)
        }
        IconButton(onClick = clear, enabled = !busy, modifier = Modifier.crystal()) {
          Icon(Icons.Rounded.Close, stringResource(R.string.action_clear_clipboard))
        }
      }
    }
  }
  if (expanded) BrowserSheet("$title · $count", { expanded = false }) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
      items(clipboard.paths, key = { it }) { path ->
        val file = File(path)
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          PendingIcon(file)
          Column(Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Detail(file.parent.orEmpty())
          }
          IconButton(onClick = { FileClipboard.discard(path) }, enabled = !busy) {
            Icon(Icons.Rounded.Close, stringResource(R.string.deselect_item) + " " + file.name)
          }
        }
      }
    }
    if (!cut) VerifyCopies()
    if (folder != null) ActionButton({ expanded = false; paste() }, Modifier.fillMaxWidth(), enabled = writable && blocked == null) {
      Text(action)
    }
  }
}

@Composable
private fun PendingIcon(file: File) {
  val entry by produceState<FileEntry?>(null, file) {
    value = withContext(Dispatchers.IO) { FileEntry(file.name, file.path, file.isDirectory, file.length(), file.lastModified()) }
  }
  val icon = Modifier.size(36.dp)
  val item = entry
  if (item == null) Spacer(icon)
  else if (item.isDirectory) StyledFolder(item.path, icon) { FolderRowIcon(icon) }
  else Thumbnail(item, icon)
}
