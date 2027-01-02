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
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.transfer.CopyRecord
import com.local.filemanager.transfer.RemoteCopies
import com.local.filemanager.transfer.Download
import com.local.filemanager.transfer.Downloads
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
  val downloads: Int, val saved: List<Download>, val backups: List<CopyRecord>, val nas: List<NasPair>,
  val local: List<Pair<SyncPair, SyncRun>>, val jobs: List<Receipt>, val incomplete: Boolean,
) {
  val empty get() = jobs.isEmpty() && downloads == 0 && saved.isEmpty() && backups.isEmpty() && nas.isEmpty() && local.isEmpty()
}

private suspend fun outstanding(app: Context, hidden: Boolean): Outstanding {
  val job = currentCoroutineContext()
  val settings = SettingsStore.get(app)
  fun visible(path: String) = !settings.omitted(path) && (hidden || "/." !in path)
  var incomplete = false
  fun <T> read(fallback: T, block: () -> T): T = try { block() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { incomplete = true; fallback }
  val saved = read(emptyList<Download>()) { Downloads.saved(app, hidden) }
  val downloads = read(0) { RemoteCopies.unfinished(app) }
  val backups = read(emptyList<CopyRecord>()) {
    val ledger = ServerLedger.get(app)
    ledger.visible(settings, hidden).filter { row ->
      job.ensureActive()
      (!row.verified || row.incomplete != null || (row.health?.issues ?: 0) > 0) &&
        (hidden || !row.hidden) && visible(row.local.path) &&
        ledger.roots(row.id).keys.all { visible(File(row.local, it).path) } &&
        (row.health?.paths.orEmpty() + row.incomplete?.paths.orEmpty()).all { visible(File(row.local, it).path) }
    }
  }
  val nas = read(emptyList<NasPair>()) {
    Nas.get(app).pairs().filter { pair ->
      val waits = pair.hours > 0 && pair.last + pair.hours * 3600000L <= System.currentTimeMillis() &&
        app.waiting(pair.charging, true) != null
      (pair.failed || pair.pending > 0 || waits) && visible(pair.local) &&
        !settings.conceals(File(pair.local)) && (hidden || "/." !in pair.target)
    }
  }
  val local = read(emptyList<Pair<SyncPair, SyncRun>>()) {
    val book = SyncPairs.get(app)
    book.list(hidden).mapNotNull { pair ->
      job.ensureActive()
      if (pair.id == book.active.value || !visible(pair.first) || !visible(pair.second)) return@mapNotNull null
      if (settings.conceals(File(pair.first)) || settings.conceals(File(pair.second))) return@mapNotNull null
      val run = book.history(pair).firstOrNull() ?: return@mapNotNull null
      val waits = pair.hours > 0 && run.time + pair.hours * 3600000L <= System.currentTimeMillis() &&
        app.waiting(pair.charging, pair.unmetered) != null
      if (run.state != SyncState.Cancelled && (waits || run.pending > 0 || run.state == SyncState.Failed ||
        run.state == SyncState.Limited)) pair to run else null
    }
  }
  val jobs = read(emptyList<Receipt>()) {
    Receipts.get(app).visible(settings, hidden).filter { it.scheduled || it.interrupted }
  }
  return Outstanding((downloads - saved.count { it.bytes > 0 }).coerceAtLeast(0), saved, backups, nas, local, jobs, incomplete)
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
  var download by remember(hidden, omissions) { mutableStateOf<Download?>(null) }
  var transfer by remember(hidden, omissions) { mutableStateOf<Receipt?>(null) }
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
  transfer?.let { row ->
    Report(row, hidden, { transfer = null; refresh() }, { transfer = null; refresh() })
    return
  }
  download?.let { row ->
    ResumeDownload(row) { download = null; refresh() }
    return
  }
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
    OfflineQueue(hidden)
    val rows = pending
    if (failed) Detail(stringResource(R.string.transfer_changed))
    if (rows == null) LoadingBar(Modifier.fillMaxWidth()) else {
      if (rows.incomplete) Detail(stringResource(R.string.storage_failed))
      else if (rows.empty) Detail(stringResource(R.string.review_finish))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rows.jobs, key = { "transfer:" + it.id }) { row ->
          Text(folderLabel(row.folder), style = MaterialTheme.typography.titleSmall)
          Detail(stringResource(if (row.scheduled) R.string.transfer_scheduled else R.string.verify_pending) +
            " · " + formatDate(row.time))
          Waiting(row)
          BorderButton({ transfer = row }) { Text(stringResource(R.string.transfer_more)) }
        }
        items(rows.saved, key = { "download:" + it.key }) { row ->
          Text(row.name, style = MaterialTheme.typography.titleSmall)
          Detail(row.place.address.trimEnd('/') + "/" + row.place.path.joinToString("/") + " → " + row.destination)
          Detail(if (row.bytes > 0) formatSize(row.bytes) + " / " + formatSize(row.size)
            else stringResource(R.string.resume_reset))
          BorderButton({ download = row }) { Text(stringResource(R.string.transfer_more)) }
        }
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
          if (pair.hours > 0) app.waiting(pair.charging, true)?.let { Detail(stringResource(it)) }
          Detail(stringResource(if (pair.failed) R.string.remote_failed else R.string.sync_pending) + " · " + pair.pending)
          Detail(stringResource(R.string.find_unavailable, pair.address))
          BorderButton({ nas = pair }) { Text(stringResource(R.string.remote_connect)) }
        }
        items(rows.local, key = { "local:" + it.first.id }) { (pair, run) ->
          Text(stringResource(R.string.sync_folders), style = MaterialTheme.typography.titleSmall)
          Detail(pair.first + "\n↕ " + pair.second)
          if (pair.hours > 0 && run.state != SyncState.Cancelled)
            app.waiting(pair.charging, pair.unmetered)?.let { Detail(stringResource(it)) }
          val message = when (run.state) {
            SyncState.Failed -> R.string.storage_failed
            SyncState.Limited -> R.string.sync_over
            SyncState.Cancelled -> R.string.transfer_cancelled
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

@Composable
private fun ResumeDownload(row: Download, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var choosing by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var count by remember { mutableLongStateOf(row.bytes) }
  var source by remember { mutableStateOf<Pair<Location.Server, RemoteEntry>?>(null) }
  fun run(block: suspend () -> Boolean) {
    if (job != null) return
    error = 0
    job = scope.launch {
      try {
        if (withContext(Dispatchers.IO) { block() }) {
          android.widget.Toast.makeText(app, R.string.remote_done, android.widget.Toast.LENGTH_SHORT).show()
          close()
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        error = when {
          e is IncompleteExport -> R.string.export_incomplete
          e is Offline.Space -> R.string.archive_space
          e is SecurityException -> R.string.waiting_folder
          RemoteCopies.transient(e) -> R.string.remote_unreachable
          else -> R.string.transfer_changed
        }
      } finally { job = null }
    }
  }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    val pair = source
    if (uri != null && pair != null) run {
      val task = currentCoroutineContext()
      val copy = RemoteCopies(app, pair.first)
      copy.deliver(pair.second, { task.ensureActive() }, Downloads.destination(uri, row.name)) { input ->
        try { app.contentResolver.export(uri, input, row.size, task) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { throw IncompleteExport(e) }
      }
      true
    }
  }
  if (choosing) {
    LocationPicker({ choosing = false }, { location, _ ->
      choosing = false
      if (location !is Location.Server || !row.place.matches(location)) error = R.string.offline_account
      else run {
        val task = currentCoroutineContext()
        val (item, checked) = RemoteCopies(app, location).reconnect(row) { task.ensureActive() }
        count = checked
        source = location to item
        false
      }
    }, reconnect = row.place)
    return
  }
  BrowserSheet(row.name, { job?.cancel(); close() }) {
    Detail(row.place.address.trimEnd('/') + "/" + row.place.path.joinToString("/"))
    Detail("→ " + row.destination)
    if (error != 0) Detail(stringResource(error))
    if (job != null) {
      LoadingBar(Modifier.fillMaxWidth())
      Detail(formatSize(count) + " / " + formatSize(row.size))
      BorderButton({ job?.cancel() }) { Text(stringResource(R.string.delete_cancel)) }
    } else {
      if (count > 0) Detail(formatSize(count) + " / " + formatSize(row.size))
      else Detail(stringResource(R.string.resume_reset))
      Column {
        if (source == null) {
          Detail(stringResource(R.string.resume_record))
          BorderButton({ choosing = true }) { Text(stringResource(R.string.remote_connect)) }
        } else {
          if (count > 0) Detail(stringResource(R.string.verify_passed))
          if (count > 0 && row.place.address.substringBefore(':').lowercase() !in setOf("https", "s3", "cloud", "nfs"))
            Detail(stringResource(R.string.resume_compare))
          ActionButton({
            val pair = source ?: return@ActionButton
            run {
              val task = currentCoroutineContext()
              RemoteCopies(app, pair.first).receive(pair.second, { task.ensureActive() }, { count = it }, row.destination, keep = true) {}
              withContext(Dispatchers.Main) {
                runCatching { save.launch(row.name) }.onFailure { error = R.string.provider_unavailable }
              }
              false
            }
          }) {
            Text(stringResource(R.string.transfer_resume))
          }
        }
      }
      PearlButton({ run { Downloads.forget(app, row.key); true } }) { Text(stringResource(R.string.editor_discard)) }
    }
  }
}
