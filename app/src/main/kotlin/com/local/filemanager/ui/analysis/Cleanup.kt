package com.local.filemanager.ui.analysis

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Choice
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.ShortField
import com.local.filemanager.data.FileRepository
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Actions(files: List<StorageItem>, enabled: Boolean, browse: (String) -> Unit, remove: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  Row(
    Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
  ) {
    val reveal = LocalReveal.current
    files.singleOrNull()?.let { file ->
      IconButton(onClick = { reveal?.invoke(file.path) ?: browse(file.parent) }, enabled = enabled, modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location))
      }
    }
    IconButton(onClick = {
      scope.launch {
        val intent = withContext(Dispatchers.IO) {
          if (files.all { it.matches() }) FileSharing.buildShareIntent(context, files.map { File(it.path) }) else null
        }
        if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
          Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
        }
      }
    }, enabled = enabled, modifier = Modifier.crystal()) {
      Icon(Icons.Rounded.Share, stringResource(R.string.action_share))
    }
    ActionButton(onClick = remove, enabled = enabled) { Text(stringResource(R.string.bin_move)) }
  }
}

@Composable
internal fun Confirm(files: List<StorageItem>, ready: Boolean, dismiss: () -> Unit, move: () -> Unit) {
  ReviewDialog(
    title = stringResource(R.string.delete_title),
    description = stringResource(R.string.trash_hint),
    paths = remember(files) { files.map { it.path } },
    bytes = files.sumOf { it.bytes },
    label = stringResource(R.string.bin_move),
    enabled = ready,
    dismiss = dismiss,
    confirm = move,
  )
}

@Composable
internal fun Batch(batch: List<Removed>, viewModel: AnalysisViewModel, ready: Boolean) {
  var review by remember(batch) { mutableStateOf(false) }
  val bytes = remember(batch) { batch.sumOf { it.bytes } }
  Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(R.string.bin_moved) + " · " + formatSize(bytes), Modifier.weight(1f),
        style = MaterialTheme.typography.titleSmall)
      IconButton(onClick = viewModel::dismiss) {
        Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
      }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      TextButton(onClick = { viewModel.finish(true) }, enabled = ready, modifier = Modifier.crystal()) {
        Text(stringResource(R.string.editor_undo))
      }
      ActionButton(onClick = { review = true }, enabled = ready) {
        Text(stringResource(R.string.storage_reclaim))
      }
    }
  }
  if (review) ReviewDialog(
    title = stringResource(R.string.trash_permanent),
    description = stringResource(R.string.storage_warning),
    paths = remember(batch) { batch.map { it.item.path } },
    bytes = bytes,
    label = stringResource(R.string.trash_permanent),
    enabled = ready,
    dismiss = { review = false },
    confirm = {
      review = false
      viewModel.finish(false)
    },
  )
}

@Composable
private fun ReviewDialog(
  title: String,
  description: String,
  paths: List<String>,
  bytes: Long,
  label: String,
  enabled: Boolean,
  dismiss: () -> Unit,
  confirm: () -> Unit,
) {
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(title) },
    text = {
      LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
          Text(pluralStringResource(R.plurals.items_count, paths.size, paths.size) + " · " + formatSize(bytes),
            style = MaterialTheme.typography.titleMedium)
          Text(description, Modifier.padding(top = 8.dp))
        }
        items(paths.size) { index ->
          Text(paths[index], style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.MiddleEllipsis)
        }
      }
    },
    confirmButton = { ActionButton(onClick = confirm, enabled = enabled) { Text(label) } },
    dismissButton = {
      TextButton(onClick = dismiss, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) }
    },
  )
}

@Composable
internal fun CleanupPreview(groups: List<Suggestion>, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val storage by produceState<com.local.filemanager.data.StorageInfo?>(null) {
    value = withContext(Dispatchers.IO) { FileRepository(app).storageInfo() }
  }
  var include by remember(groups) { mutableStateOf(groups.map { it.page }.toSet()) }
  var excluded by remember(groups) { mutableStateOf(emptySet<String>()) }
  var query by remember { mutableStateOf("") }
  val files = remember(groups, include) {
    groups.filter { it.page in include }.flatMap { it.files }.distinctBy { it.path }.sortedByDescending { it.bytes }
  }
  val visible = remember(files, query) { files.filter { it.path.contains(query.trim(), true) } }
  val selected = remember(files, excluded) { files.filterNot { it.path in excluded } }
  val bytes = remember(selected) { selected.sumOf { it.bytes } }
  BrowserSheet(stringResource(R.string.cleanup_preview), close) {
    Detail(stringResource(R.string.size_with_count, formatSize(bytes), selected.size))
    storage?.let { Detail(stringResource(R.string.cleanup_after, formatSize((it.freeBytes + bytes).coerceAtMost(it.totalBytes)))) }
    for (group in groups) Choice(group.page.title, group.page in include) { checked ->
      include = if (checked) include + group.page else include - group.page
    }
    ShortField(R.string.narrow_hits, query) { query = it }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 270.dp)) {
      items(visible.size, key = { visible[it].path }) { index ->
        val file = visible[index]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          com.local.filemanager.ui.theme.AquaCheck(file.path !in excluded, { checked ->
            excluded = if (checked) excluded - file.path else excluded + file.path
          })
          Column(Modifier.weight(1f)) {
            Text(file.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            Text(formatSize(file.bytes) + " · " + file.parent, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
    ActionButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
