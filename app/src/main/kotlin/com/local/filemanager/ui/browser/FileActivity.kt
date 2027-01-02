package com.local.filemanager.ui.browser

import android.content.Context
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.Meter
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

private class Record(val time: Long, val title: Int, val detail: String = "", val origin: Int? = null,
  val folder: String? = null)

private suspend fun records(app: Context, item: FileEntry, hidden: Boolean, history: Boolean, limit: Int): List<Record> {
  val path = item.path
  val events = mutableListOf<Record>()
  if (item.lastModified > 0) events += Record(item.lastModified, R.string.properties_modified,
    if (item.isDirectory) "" else formatSize(item.sizeBytes))
  if (!item.isDirectory) {
    val added = if (item.received != null) item else FileRepository(app).arrivals(File(path).parent.orEmpty(), listOf(item)).single()
    added.received?.let { events += Record(it, R.string.query_added, added.source.orEmpty()) }
  }
  val settings = SettingsStore.get(app)
  fun visible(name: String) = !settings.omitted(name) && (hidden || "/." !in name)
  if (!history || !visible(path)) return events.sortedByDescending { it.time }
  for (action in Undo.list(app)) {
    val title = when (action.kind) {
      Undo.Kind.Copy -> R.string.verify_copied
      Undo.Kind.Move -> R.string.timeline_moved
      Undo.Kind.Rename -> R.string.timeline_renamed
    }
    for (change in action.changes) {
      if (change.before != path && change.after != path) continue
      if (!visible(change.before) || !visible(change.after)) continue
      events += Record(action.time, title, "${change.before} → ${change.after}", R.string.undo_history)
    }
  }
  val pending = events.filter { it.origin == R.string.undo_history }.toMutableList()
  val receipts = Receipts.get(app)
  val active = currentCoroutineContext()
  val matches = receipts.matches(path, limit + 1) { row ->
    active.ensureActive()
    if (!visible(row.source) || !visible(row.target)) return@matches false
    val title = if (row.moving) R.string.timeline_moved else R.string.verify_copied
    val detail = "${row.source} → ${row.target}"
    val duplicate = pending.firstOrNull { it.title == title && it.detail == detail && it.time >= row.time }
    duplicate == null || !pending.remove(duplicate)
  }
  for (row in matches) {
    val title = if (row.moving) R.string.timeline_moved else R.string.verify_copied
    events += Record(row.time, title, "${row.source} → ${row.target}", R.string.transfer_history)
  }
  for (record in Snapshots(app).timeline(path)) {
    if (!visible(record.folder)) continue
    val detail = if (record.bytes < 0) record.folder else formatSize(record.bytes) + " · " + record.folder
    events += Record(record.date, if (record.copies) R.string.timeline_backup else R.string.snapshot_save,
      detail, R.string.time_machine, record.folder)
  }
  for (trash in Trash.list()) if (trash.path == path) events += Record(trash.deleted, R.string.bin_moved)
  return events.sortedByDescending { it.time }
}

@Composable
internal fun Timeline(item: FileEntry, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val settings = SettingsStore.get(app)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val paused by settings.paused.collectAsStateWithLifecycle()
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, locale) }
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val history = settings.recording && !paused && !settings.omitted(item.path)
  var limit by remember(item.path) { mutableIntStateOf(64) }
  val result by produceState<Result<List<Record>>?>(null, item, hidden, history, revision, omissions, limit) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { records(app, item, hidden, history, limit) } }
  }
  val show = LocalPanel.current
  BrowserSheet(stringResource(R.string.storage_timeline), close) {
    Detail(item.path)
    if (history) {
      Detail(stringResource(R.string.timeline_hint))
      if (item.path in settings.opened) Detail(stringResource(R.string.recent_opened))
    }
    val rows = result?.getOrNull()
    if (rows == null) {
      if (result == null) Meter(Modifier.fillMaxWidth()) else Detail(stringResource(R.string.storage_failed))
    } else {
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
        items(rows.take(limit)) { record ->
          Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)) {
            Text(stringResource(record.title) + " · " + dates.format(Date(record.time)), style = MaterialTheme.typography.titleSmall)
            if (record.detail.isNotEmpty()) Text(record.detail, style = MaterialTheme.typography.bodySmall)
            record.origin?.let { Text(stringResource(it), style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant) }
          }
        }
      }
      if (rows.size > limit) Option(R.string.find_more, Icons.Rounded.ExpandMore) { limit += 64 }
      if (rows.any { it.origin == R.string.undo_history }) Option(R.string.undo_history, Icons.Rounded.Undo) {
        close()
        show { dismiss -> UndoHistory(hidden, dismiss) }
      }
      if (rows.any { it.origin == R.string.transfer_history }) Option(R.string.transfer_history, Icons.Rounded.History) {
        close()
        show { dismiss -> CopyHistory(hidden, dismiss) }
      }
      val folder = rows.firstNotNullOfOrNull { it.folder }
      if (folder != null) Option(R.string.time_machine, Icons.Rounded.Restore) {
        close()
        show { dismiss -> Versions(folder, reveal, dismiss) }
      }
    }
    if (!com.local.filemanager.ui.theme.LocalGlass.current) Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
