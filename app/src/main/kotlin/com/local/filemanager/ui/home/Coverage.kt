package com.local.filemanager.ui.home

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.viewer.Inspect
import java.io.File
import kotlinx.coroutines.*

private enum class CopyStatus(val label: Int) {
  Current(R.string.coverage_ok), Away(R.string.coverage_away), Changed(R.string.coverage_changed),
  Local(R.string.coverage_local), Never(R.string.coverage_never)
}

private data class Snapshot(val path: String, val size: Long, val source: String?)

private suspend fun coverage(app: Context, folder: File, server: Location.Server?): Map<CopyStatus, List<Snapshot>> {
  val job = currentCoroutineContext()
  val settings = SettingsStore.get(app)
  val ledger = ServerLedger.get(app)
  val copies = Receipts.get(app).checkedCopies(folder)
  val checked = mutableMapOf<String, Pair<CopyStatus, String>>()
  val reachable = mutableMapOf<String, Result<Listing>>()
  for (record in ledger.visible(settings, false)) {
    job.ensureActive()
    if (!record.backup || !record.verified || record.hidden || !record.upload ||
      !record.root.startsWith(folder) && !folder.startsWith(record.root)) continue
    val page = reachable.getOrPut(record.destination + "|" + record.account) {
      runCatching { record.volume(server).listing(app) }
    }.getOrNull()
    val valid = record.incomplete == null && (record.health?.issues ?: 0) == 0 &&
      page?.items?.singleOrNull { it.name == record.first } != null
    for (row in ledger.files(record.id)) {
      job.ensureActive()
      val file = File(record.local, row.path)
      if (!file.startsWith(folder) || settings.omitted(file.path) || row.trashed) continue
      val status = when {
        row.signature != stamp(file.path) -> CopyStatus.Changed
        record.incomplete != null || (record.health?.issues ?: 0) > 0 -> CopyStatus.Never
        page == null -> CopyStatus.Away
        !valid -> CopyStatus.Never
        else -> CopyStatus.Current
      }
      if (status.ordinal < (checked[file.path]?.first?.ordinal ?: Int.MAX_VALUE)) checked[file.path] = status to record.target
    }
  }
  val groups = CopyStatus.entries.associateWith { mutableListOf<Snapshot>() }
  fun inspect(file: File, path: String, bytes: Long) {
    val seen = checked[file.path]
    val status = when {
      seen?.first == CopyStatus.Current || seen?.first == CopyStatus.Away -> checkNotNull(seen).first
      file.path in copies && version(file) == copies[file.path] -> CopyStatus.Local
      file.path in copies || seen?.first == CopyStatus.Changed -> CopyStatus.Changed
      else -> CopyStatus.Never
    }
    groups.getValue(status).add(Snapshot(path, bytes, seen?.second))
  }
  val remaining = ArrayDeque<File>()
  check(settings.recording && !settings.omitted(folder.path) && folder.canonicalFile == folder && "/." !in folder.path)
  if (folder.isFile) inspect(folder, folder.name, folder.length()) else remaining.add(folder)
  while (remaining.isNotEmpty()) {
    job.ensureActive()
    val from = remaining.removeFirst()
    check(settings.recording && !settings.omitted(from.path))
    for (item in Location.Local(from).listing(app, false).items) {
      job.ensureActive()
      val file = File(from, item.name)
      if (settings.omitted(file.path)) continue
      if (item.folder) {
        remaining.addLast(file)
        continue
      }
      inspect(file, file.relativeTo(folder).path, item.bytes)
    }
  }
  return groups.filterValues { it.isNotEmpty() }
}

internal suspend fun backupStatus(app: Context, file: File): Int? = withContext(Dispatchers.IO) {
  if (!file.isFile) return@withContext null
  runCatching { coverage(app, file, null).keys.single().label }.getOrNull()
}

@Composable
internal fun Coverage(folder: File, server: Location.Server?, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val omissions by store.omissions.collectAsState()
  val stopped by store.paused.collectAsState()
  var reload by remember { mutableIntStateOf(0) }
  val expanded = remember(folder) { mutableStateMapOf<CopyStatus, Boolean>() }
  if (stopped || !store.recording || store.omitted(folder.path)) {
    LaunchedEffect(Unit) { close() }
    return
  }
  key(omissions, reload, folder, server) {
    val result by produceState<Result<Map<CopyStatus, List<Snapshot>>>?>(null) {
      value = withContext(Dispatchers.IO) { runCatching { coverage(app, folder, server) } }
    }
    Inspect(stringResource(R.string.coverage_check), folder.path, close, { reload++ }) {
      val groups = result?.getOrNull()
      if (groups == null) {
        if (result == null) LoadingBar(Modifier.fillMaxWidth()) else Text(stringResource(R.string.storage_failed))
        return@Inspect
      }
      LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          val bytes = groups.filterKeys { it != CopyStatus.Current && it != CopyStatus.Away }.values.sumOf { rows -> rows.sumOf { it.size } }
          Text(stringResource(R.string.coverage_bytes, formatSize(bytes)), style = MaterialTheme.typography.titleMedium)
          Text(stringResource(R.string.coverage_hint), style = MaterialTheme.typography.bodyMedium)
          if (groups.isEmpty()) Text(stringResource(R.string.empty_folder))
        }
        for ((status, rows) in groups.entries.sortedByDescending { it.key }) {
          val shown = expanded[status] == true
          item {
            PearlButton({ expanded[status] = !shown }, Modifier.fillMaxWidth()) {
              Icon(if (shown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
              Text(stringResource(status.label), Modifier.weight(1f).padding(horizontal = 8.dp))
              Text(stringResource(R.string.size_with_count, formatSize(rows.sumOf { it.size }), rows.size))
            }
          }
          if (shown) items(rows, key = { it.path }) { row ->
            Column(Modifier.padding(start = 14.dp)) {
              Text(row.path, style = MaterialTheme.typography.bodyMedium)
              Text(listOfNotNull(formatSize(row.size), row.source).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }
    }
  }
}
