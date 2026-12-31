package com.local.filemanager.ui.browser

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.util.BitSet
import kotlinx.coroutines.*

@Composable
internal fun ZipEditor(
  index: ArchiveIndex, current: ArchiveItem, selected: BitSet, password: CharArray?,
  close: () -> Unit, done: (File) -> Unit,
) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val entries = remember(selected) {
    val chosen = mutableListOf<ArchiveItem>()
    fun visit(item: ArchiveItem) {
      if (item.checked(selected) && (item.path.substringBeforeLast('/', "") == current.path || !item.folder)) {
        chosen.add(item)
      } else item.children.forEach(::visit)
    }
    index.items.getValue("").children.forEach(::visit)
    chosen.toList()
  }
  var name by remember { mutableStateOf(entries.singleOrNull()?.name.orEmpty()) }
  var action by remember { mutableStateOf<Int?>(null) }
  var additions by remember { mutableStateOf(emptyList<Uri>()) }
  var error by remember { mutableStateOf<Int?>(null) }
  var task by remember { mutableStateOf<Job?>(null) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { result ->
    if (result.isNotEmpty()) {
      additions = result.distinct()
      action = R.string.file_import
      error = null
    }
  }
  fun save(replace: Boolean) {
    if (task != null) return
    val change = ZipChanges(index, current.path, if (action == R.string.file_import) emptyList() else entries,
      name.takeIf { action == R.string.action_rename }, if (action == R.string.file_import) additions else emptyList())
    error = null
    task = scope.launch {
      try {
        done(withContext(Dispatchers.IO) { change.save(context, password, replace) })
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (failure: Exception) {
        error = when (failure) {
          is ArchiveConflict -> R.string.batch_conflict
          is ArchiveSpace -> R.string.archive_space
          is ArchiveChanged -> R.string.transfer_changed
          else -> R.string.editor_write
        }
      } finally {
        task = null
      }
    }
  }
  fun dismiss() {
    val running = task
    if (running == null) close() else running.cancel()
  }
  BrowserSheet(stringResource(R.string.zip_edit), ::dismiss) {
    Detail(index.file.name + "/" + current.path)
    if (task != null) {
      LoadingBar(Modifier.fillMaxWidth().padding(12.dp))
      PearlButton(::dismiss) { Text(stringResource(R.string.rename_cancel)) }
      return@BrowserSheet
    }
    if (action == null) {
      Detail(stringResource(R.string.zip_hint))
      Option(R.string.file_import, Icons.Rounded.NoteAdd) {
        runCatching { picker.launch(arrayOf("*/*")) }.onFailure { error = R.string.provider_unavailable }
      }
      if (entries.isNotEmpty()) {
        Detail(entries.take(5).joinToString("\n") { it.path })
        if (entries.size == 1) Option(R.string.action_rename, Icons.Rounded.Edit) { action = R.string.action_rename }
        Option(R.string.action_delete, Icons.Rounded.DeleteOutline) { action = R.string.action_delete }
      }
    } else {
      val rename = action == R.string.action_rename
      val ready = !rename || FileOperations.isValidName(name) && name != entries.single().name
      Text(stringResource(checkNotNull(action)), Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
      if (rename) EntryField(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        label = { Text(stringResource(R.string.batch_name)) }, singleLine = true)
      else {
        val count = if (action == R.string.file_import) additions.size else entries.size
        Detail(stringResource(R.string.selected_count, count))
        if (action == R.string.action_delete) Detail(entries.take(8).joinToString("\n") { it.path })
      }
      Detail(stringResource(R.string.zip_replace))
      ActionButton({ save(false) }, Modifier.fillMaxWidth(), enabled = ready) { Text(stringResource(R.string.editor_copy)) }
      PearlButton({ save(true) }, Modifier.fillMaxWidth(), enabled = ready) { Text(stringResource(R.string.edit_replace)) }
      PearlButton({ action = null; error = null }) { Text(stringResource(R.string.rename_cancel)) }
    }
    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
  }
}
