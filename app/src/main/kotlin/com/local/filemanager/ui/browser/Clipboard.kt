package com.local.filemanager.ui.browser

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal fun FileClipboardState.blocked(folder: String): Int? = when {
  paths.any { folder == it || folder.startsWith("$it/") } -> R.string.paste_error_into_itself
  mode == ClipboardMode.Cut && paths.all { File(it).parent == folder } -> R.string.paste_unchanged
  else -> null
}

@Composable
internal fun Collect(entries: List<FileEntry>, done: () -> Unit) {
  val start = FileClipboard.state.collectAsStateWithLifecycle().value
  if (!start.isActive) return
  val cut = start.mode == ClipboardMode.Cut
  val context = LocalContext.current
  val resources = LocalResources.current
  SheetAction(
    text = {
      val mode = stringResource(if (cut) R.string.action_cut else R.string.action_copy)
      Text(stringResource(R.string.clipboard_add) + " · " + mode)
    },
    leadingIcon = { Icon(Icons.Rounded.PostAdd, null) },
    onClick = {
      val busy = TransferService.queue.value.any { it.clipboard === start }
      val count = if (busy) null else FileClipboard.add(start, entries.map { it.path })
      if (count != null && count > 0) rememberCopy(context, entries.map { it.path })
      val message = when (count) {
        null -> resources.getString(R.string.clipboard_busy)
        0 -> resources.getString(R.string.clipboard_duplicate)
        else -> resources.getQuantityString(if (cut) R.plurals.cut_to_clipboard else R.plurals.copied_to_clipboard, count, count)
      }
      Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
      if (count != null) done()
    },
  )
}

@Composable
internal fun Clipboard(
  clipboard: FileClipboardState,
  folder: String? = null,
  backdrop: LayerBackdrop? = null,
  writable: Boolean = false,
  clear: () -> Unit = FileClipboard::clear,
  paste: () -> Unit = {},
  embedded: Boolean = false,
) {
  if (!clipboard.isActive) return
  var activity by remember { mutableStateOf(false) }
  if (activity) ActivityMenu({ activity = false })
  var expanded by remember { mutableStateOf(false) }
  var picking by remember(clipboard) { mutableStateOf(false) }
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val busy = queue.any { it.clipboard === clipboard }
  val blocked = folder?.let(clipboard::blocked)
  val cut = clipboard.mode == ClipboardMode.Cut
  val title = stringResource(R.string.clipboard)
  val action = stringResource(if (cut) R.string.move_here else R.string.copy_here)
  val first = File(clipboard.paths.first())
  val root = Environment.getExternalStorageDirectory()
  val count = pluralStringResource(R.plurals.items_count, clipboard.count, clipboard.count)
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val bytes by produceState<Long?>(null, clipboard.paths, revision, embedded) {
    value = null
    if (embedded) return@produceState
    value = withContext(Dispatchers.IO) {
      val job = currentCoroutineContext()
      runCatching { FileOperations.bytes(clipboard.paths) { !job.isActive } }.getOrNull()
    }
  }
  val size = bytes?.let { " · " + formatSize(it) }.orEmpty()
  val colors = MaterialTheme.colorScheme
  val metro = com.local.filemanager.ui.theme.LocalMetro.current
  val aero = LocalAero.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val route = LocalConsole.current == Style.Garmin
  val review: () -> Unit = if (route) ({ expanded = true }) else paste
  val flat = metro || aero || xmb || aqua
  val compact = LocalConfiguration.current.screenWidthDp < 400 || LocalDensity.current.fontScale > 1.3f
  val shape = RoundedCornerShape(if (flat) 0.dp else 32.dp)
  Box(Modifier.fillMaxWidth().then(if (aero) Modifier.aeroPane() else if (aqua) Modifier.alloy() else Modifier)
    .then(if (embedded) Modifier else Modifier.navigationBarsPadding())
    .then(if (flat || embedded) Modifier else Modifier.padding(horizontal = 12.dp, vertical = 8.dp)),
    contentAlignment = Alignment.Center) {
    Surface(
      modifier = Modifier.widthIn(max = 530.dp).fillMaxWidth().glass(backdrop, shape),
      color = if (aero || aqua) androidx.compose.ui.graphics.Color.Transparent else colors.surfaceContainerHigh.panel(), shape = shape,
      shadowElevation = if (LocalGlass.current || flat) 0.dp else 4.dp,
    ) {
      Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
          Modifier.weight(1f).heightIn(min = 52.dp)
            .clickable(onClickLabel = title, role = Role.Button) { expanded = true }.padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (!compact || embedded) PendingIcon(first)
          Column(Modifier.weight(1f)) {
            Text((if (clipboard.count == 1) first.name else count) + size, style = MaterialTheme.typography.titleSmall,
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
        if (!embedded) IconButton(onClick = { activity = true }) {
          Icon(Icons.Rounded.Queue, stringResource(R.string.file_activity))
        }
        if (folder != null && compact) {
          IconButton(onClick = review, enabled = writable && blocked == null) {
            Icon(if (cut) Icons.Rounded.DriveFileMove else Icons.Rounded.ContentPaste, action)
          }
        } else if (folder != null && aqua) {
          ActionButton(review, Modifier.widthIn(max = 132.dp), writable && blocked == null) {
            Text(action, maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        } else if (folder != null && xmb) {
          TextButton(onClick = paste, enabled = writable && blocked == null) {
            Symbol(R.drawable.xmb_glyph_cross, Modifier.size(22.dp))
            Text(action, Modifier.padding(start = 4.dp).widthIn(max = 108.dp), maxLines = 2,
              overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
          }
        } else if (folder != null && aero) {
          AeroCommand(if (cut) R.string.move_here else R.string.copy_here, paste, writable && blocked == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              AeroIcon("ContentPaste", Modifier.size(24.dp))
              Text(action, Modifier.widthIn(max = 104.dp), style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        } else if (folder != null && metro) {
          com.local.filemanager.ui.theme.MetroButton(if (cut) R.string.move_here else R.string.copy_here, paste, writable && blocked == null) {
            Icon(if (cut) Icons.Rounded.DriveFileMove else Icons.Rounded.ContentPaste, null)
          }
        } else if (folder != null) FilledIconButton(onClick = review, enabled = writable && blocked == null) {
          Icon(if (cut) Icons.Rounded.DriveFileMove else Icons.Rounded.ContentPaste, action)
        }
        IconButton(onClick = clear, enabled = !busy) {
          Icon(Icons.Rounded.Close, stringResource(R.string.action_clear_clipboard))
        }
      }
    }
  }
  if (picking) TransferTo(folder ?: root.path, clipboard, { picking = false })
  if (expanded) BrowserSheet("$title · $count$size", { expanded = false }) {
    val show = LocalPanel.current
    if (route && folder != null) {
      val origin = if (clipboard.paths.any { File(it).parent != first.parent }) stringResource(R.string.multiple_folders)
        else first.parent.orEmpty()
      listOf(stringResource(R.string.source_folder, origin), stringResource(R.string.automation_target) + "  " + folder)
        .forEachIndexed { index, text ->
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RouteStop(index > 0, index == 0)
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
          }
        }
    }
    Option(R.string.clips_title, Icons.Rounded.History) {
      expanded = false
      show { close -> ClipHistory(close) }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = if (route) 160.dp else 340.dp)) {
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
    val app = LocalContext.current
    if (!cut) {
      VerifyCopies()
      val prefs = remember { app.getSharedPreferences("copy", android.content.Context.MODE_PRIVATE) }
      var detect by remember { mutableStateOf(prefs.getBoolean("duplicates", false)) }
      ScopeButton(detect, {
        detect = !detect
        prefs.edit().putBoolean("duplicates", detect).apply()
      }, label = { Text(stringResource(R.string.existing_copy)) })
    }
    if (folder != null && writable && !busy && blocked == null) Option(R.string.dry_run, Icons.Rounded.Preview) {
      expanded = false
      com.local.filemanager.transfer.Paste.request(app, clipboard, File(folder), simulate = true)
    }
    if (!cut) TransferOptions(clipboard, folder?.takeIf { writable && !busy && blocked == null }) { expanded = false }
    TextButton(onClick = { expanded = false; picking = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
      Text(stringResource(if (cut) R.string.transfer_move_to else R.string.transfer_copy_to))
    }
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
