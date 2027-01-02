package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.CopyRecord
import com.local.filemanager.transfer.RemoteCopies
import com.local.filemanager.transfer.ServerLedger
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.home.LocationPicker
import com.local.filemanager.ui.home.NasSync
import com.local.filemanager.ui.home.PendingCopy
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

internal val LocalReconnect = staticCompositionLocalOf<(() -> Unit)?> { null }

internal fun Commands.workflows(
  recording: Boolean, panel: (Panel) -> Unit, reveal: (String) -> Unit, remote: () -> Unit,
) {
  add(R.string.workflow_picker) { panel { close -> Publications(close) } }
  add(R.string.workflow_companions) { panel { close -> CompanionAudit(close, reveal) } }
  if (recording) add(R.string.workflow_attention) { panel { close -> Attention(close, remote) } }
}

private class Outstanding(
  val downloads: Int, val backups: List<CopyRecord>, val nas: List<NasPair>,
  val local: List<Pair<SyncPair, SyncRun>>, val incomplete: Boolean,
) {
  val empty get() = downloads == 0 && backups.isEmpty() && nas.isEmpty() && local.isEmpty()
}

private suspend fun outstanding(app: Context, hidden: Boolean): Outstanding {
  val job = currentCoroutineContext()
  val settings = SettingsStore.get(app)
  fun visible(path: String) = !settings.omitted(path) && (hidden || "/." !in path)
  var incomplete = false
  fun <T> read(fallback: T, block: () -> T): T = try { block() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { incomplete = true; fallback }
  val downloads = read(0) { RemoteCopies.unfinished(app) }
  val backups = read(emptyList<CopyRecord>()) {
    val ledger = ServerLedger.get(app)
    ledger.records().filter { row ->
      job.ensureActive()
      (!row.verified || row.incomplete != null || (row.health?.issues ?: 0) > 0) &&
        (hidden || !row.hidden) && visible(row.local.path) &&
        ledger.roots(row.id).keys.all { visible(File(row.local, it).path) } &&
        (row.health?.paths.orEmpty() + row.incomplete?.paths.orEmpty()).all { visible(File(row.local, it).path) }
    }
  }
  val nas = read(emptyList<NasPair>()) {
    Nas.get(app).pairs().filter { (it.failed || it.pending > 0) && visible(it.local) && (hidden || "/." !in it.target) }
  }
  val local = read(emptyList<Pair<SyncPair, SyncRun>>()) {
    val book = SyncPairs.get(app)
    book.list(hidden).mapNotNull { pair ->
      job.ensureActive()
      if (pair.id == book.active.value || !visible(pair.first) || !visible(pair.second)) return@mapNotNull null
      val run = book.history(pair).firstOrNull() ?: return@mapNotNull null
      if (run.pending > 0 || run.state == SyncState.Failed || run.state == SyncState.Limited ||
        run.state == SyncState.Cancelled) pair to run else null
    }
  }
  return Outstanding(downloads, backups, nas, local, incomplete)
}

@Composable
internal fun Attention(close: () -> Unit, remote: (() -> Unit)?) {
  val app = LocalContext.current.applicationContext
  val settings = SettingsStore.get(app)
  val paused by settings.paused.collectAsState()
  val hidden by settings.hidden.collectAsState()
  val omissions by settings.omissions.collectAsState()
  if (paused || !settings.recording) { LaunchedEffect(Unit) { close() }; return }
  val changes by TransferService.revision.collectAsState()
  val queue by TransferService.queue.collectAsState()
  val network by Nas.get(app).revision.collectAsState()
  var revision by remember { mutableIntStateOf(0) }
  var pending by remember(hidden, omissions) { mutableStateOf<Outstanding?>(null) }
  var local by remember(hidden, omissions) { mutableStateOf<SyncPair?>(null) }
  var backup by remember(hidden, omissions) { mutableStateOf<CopyRecord?>(null) }
  var nas by remember(hidden, omissions) { mutableStateOf<NasPair?>(null) }
  var server by remember(nas) { mutableStateOf<Location.Server?>(null) }
  var failed by remember { mutableStateOf(false) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  LaunchedEffect(revision, hidden, omissions, queue, changes, network) {
    pending = withContext(Dispatchers.IO) { outstanding(app, hidden) }
  }
  fun refresh() { failed = false; revision++ }
  val title = stringResource(R.string.workflow_attention)
  local?.let { row ->
    SyncDialog(row.first, row.second, row.hidden, ::refresh) { local = null; refresh() }
    return
  }
  backup?.let { row ->
    fun back() { backup = null; refresh() }
    BrowserSheet(title, ::back) {
      PendingCopy(row, null, ::back)
      Option(R.string.properties_close, Icons.Rounded.Close, ::back)
    }
    return
  }
  nas?.let { pair ->
    val connection = server
    if (connection == null) {
      LocationPicker({ nas = null }, { location, _ ->
        if (location is Location.Server && pair.matches(location)) server = location
        else { failed = true; nas = null }
      }, reconnect = pair.place())
    } else {
      var valid by remember(connection) { mutableStateOf<Boolean?>(null) }
      LaunchedEffect(connection) {
        valid = withContext(Dispatchers.IO) {
          runCatching {
            settings.recording && !settings.omitted(pair.local) && FileRepository(app).hasStorageAccess() &&
              stamp(pair.local, true) == pair.identity && pair in Nas.get(app).pairs() && pair.matches(connection)
          }.getOrDefault(false)
        }
        if (valid == false) { failed = true; nas = null }
      }
      if (valid == true) NasSync(connection, File(pair.local)) { nas = null; refresh() }
      else BrowserSheet(title, { nas = null }) { LoadingBar(Modifier.fillMaxWidth()) }
    }
    return
  }
  BrowserSheet(title, close) {
    val rows = pending
    if (failed) Detail(stringResource(R.string.transfer_changed))
    if (rows == null) LoadingBar(Modifier.fillMaxWidth()) else {
      if (rows.incomplete) Detail(stringResource(R.string.storage_failed))
      else if (rows.empty) Detail(stringResource(R.string.review_finish))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (rows.downloads > 0) item {
          Text(stringResource(R.string.remote_download) + " · " + stringResource(R.string.verify_pending) +
            " (" + rows.downloads + ")", style = MaterialTheme.typography.titleSmall)
          Detail(stringResource(R.string.workflow_reconnect))
          if (remote != null) BorderButton({ close(); remote() }) { Text(stringResource(R.string.cat_remote_storage)) }
        }
        items(rows.backups, key = { "backup:" + it.id }) { row ->
          Text(row.first, style = MaterialTheme.typography.titleSmall)
          Detail(row.source + "\n→ " + row.target)
          Detail(stringResource(if (row.verified) R.string.health_attention else R.string.transfer_interrupted) +
            " · " + formatDate(row.time))
          if (row.place.server) Detail(stringResource(R.string.find_unavailable, row.place.address))
          BorderButton({ backup = row }) { Text(stringResource(R.string.transfer_more)) }
        }
        items(rows.nas, key = { "nas:" + it.id }) { pair ->
          Text("NAS · " + pair.target, style = MaterialTheme.typography.titleSmall)
          Detail(pair.local)
          Detail(stringResource(if (pair.failed) R.string.remote_failed else R.string.sync_pending) + " · " + pair.pending)
          Detail(stringResource(R.string.find_unavailable, pair.address))
          BorderButton({ nas = pair }) { Text(stringResource(R.string.remote_connect)) }
        }
        items(rows.local, key = { "local:" + it.first.id }) { (pair, run) ->
          Text(stringResource(R.string.sync_folders), style = MaterialTheme.typography.titleSmall)
          Detail(pair.first + "\n↕ " + pair.second)
          val message = when (run.state) {
            SyncState.Failed -> R.string.storage_failed
            SyncState.Limited -> R.string.sync_over
            SyncState.Cancelled -> R.string.transfer_interrupted
            else -> R.string.sync_pending
          }
          Detail(stringResource(message) + " · " + run.pending + " · " + formatDate(run.time))
          BorderButton({ local = pair }) { Text(stringResource(R.string.sync_preview)) }
        }
      }
    }
    Option(R.string.refresh, Icons.Rounded.Refresh, ::refresh)
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
