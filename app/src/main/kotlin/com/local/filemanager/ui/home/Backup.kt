package com.local.filemanager.ui.home

import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Backup
import com.local.filemanager.transfer.BackupExists
import com.local.filemanager.transfer.CopyRecord
import com.local.filemanager.transfer.CopySet
import com.local.filemanager.transfer.Health
import com.local.filemanager.transfer.RestoreList
import com.local.filemanager.transfer.ServerCopy
import com.local.filemanager.transfer.ServerLedger
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.archiveDrive
import com.local.filemanager.transfer.prepareBackup
import com.local.filemanager.transfer.verify
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.Inspect
import java.io.File
import kotlinx.coroutines.*

private fun Location.label() = when (this) {
  is Location.Local -> directory.path
  is Location.Server -> client.address.trimEnd('/') + "/" + path.joinToString("/")
  is Location.Device -> DocumentsContract.getDocumentId(folder)
}

@Composable
internal fun verified(): Map<String, Pair<Long, Long>> {
  val context = LocalContext.current
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val totals by produceState(emptyMap<String, Pair<Long, Long>>(), revision) {
    value = withContext(Dispatchers.IO) { runCatching { ServerLedger.get(context).totals() }.getOrDefault(emptyMap()) }
  }
  return totals
}

@Composable
private fun records(reload: Int = 0): List<CopyRecord> {
  val context = LocalContext.current
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val settings = SettingsStore.get(context)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val paused by settings.paused.collectAsStateWithLifecycle()
  val entries by produceState(emptyList<CopyRecord>(), reload, revision, queue, hidden, omissions, paused) {
    value = emptyList()
    value = withContext(Dispatchers.IO) { runCatching { ServerLedger.get(context).visible(settings, hidden) }.getOrDefault(emptyList()) }
  }
  return entries
}

@Composable
internal fun InterruptedCopies(server: Location.Server? = null) {
  var reload by remember { mutableIntStateOf(0) }
  val hidden by SettingsStore.get(LocalContext.current).hidden.collectAsStateWithLifecycle()
  val pending = records(reload).filter { !it.verified && it.place.server && (hidden || !it.hidden) &&
    (server == null || it.matches(server)) }
  var show by remember { mutableStateOf(false) }
  if (pending.isEmpty()) return
  val title = stringResource(R.string.transfer_interrupted)
  PearlButton({ show = true }) { Text("$title · ${pending.size}") }
  if (show) Inspect(title, stringResource(R.string.cat_remote_storage), { show = false }, { reload++ }) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)) {
      item { Text(stringResource(R.string.verify_resume), style = MaterialTheme.typography.bodyMedium) }
      items(pending, key = { it.id }) { PendingCopy(it, server) }
    }
  }
}

@Composable
internal fun PendingCopy(record: CopyRecord, server: Location.Server?, done: () -> Unit = {}) {
  val resources = androidx.compose.ui.platform.LocalResources.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val type = MaterialTheme.typography
  var bound by remember(record.id, server) { mutableStateOf(server?.takeIf(record::matches)) }
  var review by remember(record.id, bound) { mutableStateOf<ServerCopy?>(null) }
  var problem by remember { mutableIntStateOf(R.string.transfer_changed) }
  var wrong by remember { mutableStateOf(false) }
  var connecting by remember { mutableStateOf(false) }
  var details by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf<String?>(null) }
  val busy = task != null
  val connected = !record.place.server || bound != null
  fun queue(transfer: ServerCopy, skip: Boolean? = null) {
    review = null
    problem = R.string.clipboard_busy
    failed = !transfer.enqueue(context, skip)
    if (!failed) {
      done()
      val names = if (skip == true) transfer.conflicts.filterNot { it.folder }.mapTo(hashSetOf()) { it.name.lowercase() } else emptySet()
      val count = transfer.items.count { it.name.lowercase() !in names }
      if (count > 0) Toast.makeText(context, resources.getString(R.string.transfer_queued_copy, count), Toast.LENGTH_SHORT).show()
    }
  }
  fun run(work: suspend () -> Unit) {
    if (task != null) return
    failed = false
    task = scope.launch {
      try {
        work()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        problem = when {
          error is RemoteError && error.status == 401 -> R.string.remote_credentials
          error is RemoteError && error.status == 409 -> R.string.remote_relink
          error is RemoteError && error.status == 403 -> R.string.remote_denied
          com.local.filemanager.transfer.RemoteCopies.transient(error) -> R.string.remote_unreachable
          else -> R.string.transfer_changed
        }
        failed = true
      } finally {
        progress = null
        task = null
      }
    }
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
    if (file != null) run {
      withContext(Dispatchers.IO) { RestoreList.export(context, record, file) }
      Toast.makeText(context, R.string.review_done, Toast.LENGTH_SHORT).show()
    }
  }

  Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
    .padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(record.first, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    Text(record.source + "\n→ " + record.target, style = type.bodySmall)
    val health = record.health
    val issues = health?.issues ?: 0
    val status = stringResource(when {
      !record.verified -> R.string.transfer_interrupted
      record.incomplete != null -> R.string.health_attention
      issues > 0 -> R.string.health_attention
      else -> R.string.verify_passed
    })
    Text("$status · ${record.completed - issues}/${record.files}", style = type.labelLarge)
    Text(if (record.verified) stringResource(R.string.health_originals, record.remaining, formatSize(record.bytes))
      else formatSize(record.bytes), style = type.bodySmall)
    Text(formatDate(record.time), style = type.bodySmall)
    record.incomplete?.let { partial ->
      Text(stringResource(R.string.verify_pending) + " · ${record.progress ?: 0}/${record.files} · " + formatDate(record.attempted),
        color = MaterialTheme.colorScheme.error, style = type.bodyMedium)
      if (partial.issues > 0) Text(stringResource(R.string.health_issues, partial.damaged, partial.missing, partial.unreadable))
      if (partial.paths.isNotEmpty()) Text(partial.paths.joinToString("\n"), style = type.bodySmall)
    }
    if (health != null) {
      Text(stringResource(R.string.health_checked, formatDate(health.time)), style = type.bodySmall)
      if (issues > 0) {
        Text(stringResource(R.string.health_issues, health.damaged, health.missing, health.unreadable),
          color = MaterialTheme.colorScheme.error, style = type.bodyMedium)
        if (health.paths.isNotEmpty()) Text(health.paths.joinToString("\n") +
          if (issues > health.paths.size) "\n…" else "", style = type.bodySmall)
      }
    }
    if (busy) LoadingBar(Modifier.fillMaxWidth())
    progress?.let { path ->
      Text(path, style = type.bodySmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      PearlButton({ task?.cancel() }) { Text(stringResource(R.string.delete_cancel)) }
    }
    if (wrong) Text(stringResource(R.string.find_unavailable, record.place.address), color = MaterialTheme.colorScheme.error)
    if (failed) Text(stringResource(problem), color = MaterialTheme.colorScheme.error)
    if (record.backup && record.verified && record.files > 0) PearlButton({
      runCatching { export.launch(record.first.take(80) + ".fenox.json") }.onFailure { failed = true }
    }, enabled = !busy) { Text(stringResource(R.string.recovery_export)) }
    val write = !record.verified && record.upload && record.place.server
    if (connected && write) ScopeButton(bound?.writable == true, {
      bound = bound?.copy(writable = bound?.writable != true)
    }, { Text(stringResource(R.string.connected_writes)) }, enabled = !busy)
    if (record.verified && record.files > 0 && (connected || record.weekly)) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (connected) PearlButton({
          run {
            progress = record.first
            withContext(Dispatchers.IO) { record.verify(context, bound) { progress = it } }
          }
        }, enabled = !busy) { Text(stringResource(R.string.health_check)) }
        ScopeButton(record.weekly, {
          run { withContext(Dispatchers.IO) { ServerLedger.get(context).schedule(record, bound, !record.weekly) } }
        }, { Text(stringResource(R.string.health_weekly)) }, enabled = !busy)
      }
      if (record.place.server) Text(stringResource(R.string.health_login), style = type.bodySmall)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      if (!connected) ActionButton({ connecting = true }) { Text(stringResource(R.string.remote_connect)) }
      else if (record.verified) ActionButton({ details = true }, enabled = !busy) { Text(stringResource(R.string.storage_reclaim)) }
      else ActionButton({
        run {
          val transfer = withContext(Dispatchers.IO) { record.retry(context, bound) }
          if (transfer.conflicts.isEmpty()) queue(transfer) else review = transfer
        }
      }, enabled = !busy && (!write || bound?.writable == true)) { Text(stringResource(R.string.transfer_resume)) }
      if (!record.verified) PearlButton({ details = true }, enabled = !busy) { Text(stringResource(R.string.transfer_more)) }
      PearlButton({ removing = true }, enabled = !busy) { Text(stringResource(R.string.recent_remove)) }
    }
  }
  review?.let { transfer ->
    WindowPrompt(onDismissRequest = { review = null }, title = { Text(stringResource(R.string.sync_conflicts)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(record.target, style = type.bodySmall)
          Text(stringResource(if (transfer.conflicts.any { it.folder }) R.string.cloud_merge else R.string.verify_resume))
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
            items(transfer.conflicts) { entry ->
              val size = if (entry.bytes >= 0) formatSize(entry.bytes) else stringResource(R.string.unknown)
              Text(entry.name + if (entry.folder) "/" else " · " + size, style = type.bodyMedium)
            }
          }
        }
      },
      confirmButton = {
        ActionButton({ queue(transfer, false) }) {
          Text(stringResource(if (transfer.conflicts.any { it.folder }) R.string.paste_merge else R.string.transfer_resume))
        }
      },
      dismissButton = {
        FlowRow {
          PearlButton({ queue(transfer, true) }) { Text(stringResource(R.string.paste_skip)) }
          PearlButton({ review = null }) { Text(stringResource(R.string.delete_cancel)) }
        }
      })
  }
  if (connecting) LocationPicker({ connecting = false }, { next, _ ->
    connecting = false
    bound = (next as? Location.Server)?.takeIf(record::matches)
    wrong = bound == null
  }, reconnect = record.place.copy(owner = record.account))
  if (details) {
    if (record.verified) ReviewBackup(record, bound) { details = false }
    else {
      var index by remember { mutableIntStateOf(0) }
      val hidden by SettingsStore.get(context).hidden.collectAsStateWithLifecycle()
      val files by produceState<List<Pair<String, Boolean>>?>(null, index, hidden) {
        value = withContext(Dispatchers.IO) {
          runCatching { ServerLedger.get(context).progress(record.id).filter {
            hidden || !it.first.startsWith('.') && "/." !in it.first
          } }.getOrDefault(emptyList())
        }
      }
      Inspect(record.first, record.target, { details = false }, { index++ }) {
        if (files == null) LoadingBar(Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp)) {
          if (files?.isEmpty() == true) item { Text(stringResource(R.string.verify_pending)) }
          items(files.orEmpty(), key = { it.first }) { (name, checked) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.Schedule,
                stringResource(if (checked) R.string.verify_passed else R.string.verify_pending))
              Text(name, style = type.bodyMedium)
            }
          }
        }
      }
    }
  }
  if (removing) WindowPrompt({ removing = false }, title = { Text(stringResource(R.string.recent_remove)) },
    text = { Text(record.first + "\n" + record.target) },
    dismissButton = { PearlButton({ removing = false }) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({
        removing = false
        run {
          withContext(Dispatchers.IO) { ServerLedger.get(context).forget(record.id) }
          done()
          TransferService.changed()
        }
      }) { Text(stringResource(R.string.recent_remove)) }
    })
}

@Composable
internal fun Backups(initial: Location? = null, close: () -> Unit) {
  val resources = androidx.compose.ui.platform.LocalResources.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var source by remember { mutableStateOf<File?>(null) }
  var target by remember { mutableStateOf(initial) }
  var local by remember { mutableStateOf(false) }
  var coverage by remember { mutableStateOf(false) }
  var select by remember { mutableStateOf(false) }
  var browser by remember { mutableStateOf<Location?>(null) }
  var reload by remember { mutableIntStateOf(0) }
  var error by remember { mutableIntStateOf(0) }
  var busy by remember { mutableStateOf(false) }
  val saved = records(reload).filter { it.backup }
  val label = stringResource(R.string.safe_backup)
  val root = Environment.getExternalStorageDirectory()
  val type = MaterialTheme.typography
  Inspect(label, "USB · SD · SMB · WebDAV", close, { reload++ }) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)) {
      item {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.backup_skip), style = type.bodyMedium)
          Recovery()
          PearlButton({ local = true }, Modifier.fillMaxWidth(), enabled = !busy) {
            Icon(Icons.Rounded.FolderOpen, null)
            Text(stringResource(R.string.automation_source), Modifier.padding(start = 8.dp))
          }
          source?.let { directory ->
            Text(directory.path, style = type.bodyMedium)
            if (coverage) Coverage(directory, target as? Location.Server) { coverage = false }
            PearlButton({ coverage = true }, enabled = !busy) {
              Icon(Icons.Rounded.FactCheck, null)
              Text(stringResource(R.string.coverage_check), Modifier.padding(start = 8.dp))
            }
          }
          PearlButton({ select = true }, Modifier.fillMaxWidth(), enabled = !busy) {
            Icon(Icons.Rounded.Storage, null)
            Text(stringResource(R.string.backup_target), Modifier.padding(start = 8.dp))
          }
          val drive = target
          if (drive != null) {
            Text(drive.label(), style = type.bodyMedium)
            if (drive is Location.Server) ScopeButton(drive.writable, {
              target = drive.copy(writable = !drive.writable)
            }, { Text(stringResource(R.string.connected_writes)) }, enabled = !busy)
            Text(stringResource(R.string.connected_copy), style = type.bodySmall)
          }
          Text(stringResource(R.string.verify_hint), style = type.bodySmall)
          if (busy) LoadingBar(Modifier.fillMaxWidth())
          if (error != 0) Text(if (error == R.string.rename_error_exists) stringResource(error, source?.name.orEmpty())
            else stringResource(error), color = MaterialTheme.colorScheme.error)
          ActionButton({
            val directory = source ?: return@ActionButton
            val chosen = target ?: return@ActionButton
            error = 0
            busy = true
            scope.launch {
              try {
                val job = withContext(Dispatchers.IO) { prepareBackup(context, directory, chosen) }
                if (job.enqueue(context)) {
                  Toast.makeText(context, resources.getString(R.string.transfer_queued_copy, 1), Toast.LENGTH_LONG).show()
                  source = null
                } else error = R.string.clipboard_busy
              } catch (e: CancellationException) {
                throw e
              } catch (_: BackupExists) {
                error = R.string.rename_error_exists
              } catch (_: Exception) {
                error = R.string.action_problem
              } finally {
                busy = false
              }
            }
          }, Modifier.fillMaxWidth(), enabled = !busy && source != null && drive != null &&
            (drive !is Location.Server || drive.writable)) { Text(stringResource(R.string.version_save)) }
        }
      }
      if (saved.isNotEmpty()) item { Text(stringResource(R.string.verify_history), style = type.titleMedium) }
      items(saved, key = { it.id }) { PendingCopy(it, target as? Location.Server) }
    }
    if (local) Destination(source?.path ?: root.path, { local = false }, source = true) {
      local = false
      source = File(it).takeIf { folder -> folder != root && "/." !in folder.path }
      error = if (source == null) R.string.dual_same else 0
    }
    if (select) LocationPicker({ select = false }, { location, _ ->
      select = false
      if (location.archiveDrive()) {
        browser = location
        error = 0
      } else error = R.string.dual_same
    }, backup = true)
    browser?.let { location ->
      BackupFolder(location, { browser = null }) {
        target = it
        browser = null
      }
    }
  }
}

@Composable
internal fun BackupFolder(initial: Location, close: () -> Unit, reading: Boolean = false, select: (Location) -> Unit) {
  val scope = rememberCoroutineScope()
  var here by remember { mutableStateOf(initial) }
  var name by remember { mutableStateOf("") }
  var create by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var reload by remember { mutableIntStateOf(0) }
  val context = LocalContext.current
  val page by produceState<Result<Listing>?>(null, here, reload) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { here.browser(context, false) } }
  }
  val listing = page?.getOrNull()
  Inspect(stringResource(R.string.backup_target), here.label(), close, { reload++ }) {
    if (page == null || busy) LoadingBar(Modifier.fillMaxWidth())
    if (create) WindowPrompt({ create = false }, title = { Text(stringResource(R.string.new_folder)) },
      text = { EntryField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.rename_label)) }) },
      dismissButton = { PearlButton({ create = false }) { Text(stringResource(R.string.rename_cancel)) } },
      confirmButton = {
        ActionButton({
          create = false
          busy = true
          failed = false
          val parent = here
          val title = name
          scope.launch {
            try {
              here = withContext(Dispatchers.IO) { parent.create(context, title) }
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              failed = true
            } finally {
              busy = false
            }
          }
        }, enabled = FileOperations.isValidName(name) && !name.startsWith('.')) { Text(stringResource(R.string.create)) }
      })
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
      item {
        Text(here.label())
        if (page?.isFailure == true) Text(stringResource(R.string.provider_unavailable), color = MaterialTheme.colorScheme.error)
        if (failed) Text(stringResource(R.string.create_failed), color = MaterialTheme.colorScheme.error)
        val server = here as? Location.Server
        if (server != null && !reading) ScopeButton(server.writable, {
          here = server.copy(writable = !server.writable)
        }, { Text(stringResource(R.string.connected_writes)) }, enabled = !busy)
        FlowRow {
          here.parent()?.let { parent ->
            PearlButton({ here = parent }, enabled = !busy) {
              Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up))
            }
          }
          if (!reading && listing?.writable == true) PearlButton({ name = ""; create = true }, enabled = !busy) {
            Icon(Icons.Rounded.CreateNewFolder, null)
            Text(stringResource(R.string.new_folder))
          }
        }
      }
      items(listing?.items.orEmpty().filter { it.folder }, key = { it.id }) { entry ->
        PearlButton({ here = here.child(entry) }, Modifier.fillMaxWidth(), enabled = !busy) {
          Icon(Icons.Rounded.Folder, null)
          Text(entry.name, Modifier.weight(1f).padding(start = 10.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
      }
    }
    ActionButton({ select(here) }, Modifier.fillMaxWidth().padding(12.dp),
      enabled = !busy && listing != null && (reading || here is Location.Server || listing.writable)) {
      Text(stringResource(R.string.use_folder))
    }
  }
}

@Composable
private fun Recovery() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var manifest by remember { mutableStateOf<RestoreList?>(null) }
  var drive by remember { mutableStateOf<Location?>(null) }
  var folder by remember { mutableStateOf<Location?>(null) }
  var choosing by remember { mutableStateOf(false) }
  var destination by remember { mutableStateOf(false) }
  var result by remember { mutableStateOf<File?>(null) }
  var report by remember { mutableStateOf<Health?>(null) }
  val omitted = remember { mutableStateMapOf<String, Boolean>() }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf("") }
  var failed by remember { mutableStateOf(false) }
  fun run(block: suspend () -> Unit) {
    if (task != null) return
    failed = false
    progress = ""
    task = scope.launch {
      try { withContext(Dispatchers.IO) { block() } }
      catch (cancel: CancellationException) { throw cancel }
      catch (_: Exception) { failed = true }
      finally { task = null }
    }
  }
  val issues = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
    val problems = report?.paths
    if (uri != null && !problems.isNullOrEmpty()) run {
      val bytes = problems.joinToString("\n", postfix = "\n").toByteArray()
      context.contentResolver.export(uri, bytes.inputStream(), bytes.size.toLong(), currentCoroutineContext())
    }
  }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      manifest = null
      drive = null
      report = null
      result = null
      run { manifest = RestoreList.read(context, uri) }
    }
  }
  if (task != null) {
    LoadingBar(Modifier.fillMaxWidth())
    Text(progress, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    PearlButton({ task?.cancel() }) { Text(stringResource(R.string.delete_cancel)) }
    return
  }
  BorderButton({ runCatching { pick.launch(arrayOf("*/*")) }.onFailure { failed = true } }) {
    Text(stringResource(R.string.recovery_open))
  }
  if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
  val list = manifest ?: return
  Text(stringResource(R.string.recovery_source, list.root), style = MaterialTheme.typography.bodyMedium)
  Text(stringResource(R.string.selected_count, list.files.size) + " · " + formatSize(list.bytes))
  PearlButton({ choosing = true }) { Text(stringResource(R.string.choose_destination)) }
  if (choosing) LocationPicker({ choosing = false }, { location, _ ->
    choosing = false
    if (location.archiveDrive()) folder = location else failed = true
  }, backup = true)
  folder?.let { here ->
    BackupFolder(here, { folder = null }, reading = true) { selected ->
      folder = null
      drive = selected
      report = null
      result = null
      omitted.clear()
      run { report = Backup(context, selected).verify({ progress = it }, list.files) }
    }
  }
  val source = drive ?: return
  Text(source.label(), style = MaterialTheme.typography.bodySmall)
  val health = report ?: return
  val rejected = remember(health) { health.paths.toHashSet() }
  val available = list.files.size - rejected.size
  if (health.issues > 0) {
    Text(stringResource(R.string.health_issues, health.damaged, health.missing, health.unreadable),
      color = MaterialTheme.colorScheme.error)
    PearlButton({ runCatching { issues.launch("FenoX - " + list.root + ".txt") }.onFailure { failed = true } }) {
      Text(stringResource(R.string.recovery_issues))
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
      items(list.files, key = { it.path }) { entry ->
        val enabled = entry.path !in rejected
        val checked = enabled && entry.path !in omitted
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox) {
          if (it) omitted.remove(entry.path) else omitted[entry.path] = true
        }, verticalAlignment = Alignment.CenterVertically) {
          if (enabled) AquaCheck(checked, null)
          else Icon(Icons.Rounded.ErrorOutline, stringResource(R.string.verify_failed), tint = MaterialTheme.colorScheme.error)
          Text(entry.path, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    if (available == 0) return
    FlowRow {
      PearlButton({ omitted.clear() }) { Text(stringResource(R.string.select_all)) }
      PearlButton({ omitted.putAll(list.files.filterNot { it.path in rejected }.associate { it.path to true }) }) {
        Text(stringResource(R.string.archive_none))
      }
    }
    Text(stringResource(R.string.selected_count, available - omitted.size))
  } else Text(stringResource(R.string.verify_passed))
  ActionButton({ destination = true }, enabled = available > omitted.size) {
    Text(stringResource(if (health.issues > 0) R.string.recovery_verified else R.string.recovery_new))
  }
  if (destination) Destination(Environment.getExternalStorageDirectory().path, { destination = false }) { path ->
    destination = false
    result = null
    val skip = rejected + omitted.keys
    run { result = Backup(context, source).restore(list.subset(skip), File(path)) { progress = it } }
  }
  result?.let { Text(stringResource(R.string.trash_restored, it.path)) }
}

@Composable
private fun ReviewBackup(record: CopyRecord, server: Location.Server?, close: () -> Unit) {
  val resources = androidx.compose.ui.platform.LocalResources.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val session = remember(record.id, server) { Backup(context.applicationContext, record, server) }
  val type = MaterialTheme.typography
  var reload by remember { mutableIntStateOf(0) }
  val data by produceState<Result<List<CopySet>>?>(null, session, reload) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { session.groups() } }
  }
  val groups = data?.getOrNull().orEmpty()
  var restored by remember(session) { mutableStateOf<File?>(null) }
  var sample by remember { mutableStateOf<CopySet?>(null) }
  val selected = remember(data) { mutableStateMapOf<String, CopySet>() }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf("") }
  var failed by remember { mutableStateOf(false) }
  var prompt by remember { mutableStateOf(false) }
  fun dismiss() {
    if (task != null) task?.cancel() else close()
  }
  fun perform(block: suspend () -> Unit) {
    if (task != null) return
    failed = false
    progress = ""
    task = scope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        failed = true
      } finally {
        task = null
      }
    }
  }
  Inspect(record.first, record.target, ::dismiss, { if (task == null) reload++ }) {
    if (task != null) {
      LoadingBar(Modifier.fillMaxWidth())
      Column(Modifier.padding(14.dp)) {
        Text(stringResource(R.string.verify_checking))
        Text(progress, maxLines = 4, overflow = TextOverflow.MiddleEllipsis)
        PearlButton(::dismiss) { Text(stringResource(R.string.delete_cancel)) }
      }
      return@Inspect
    }
    if (data == null) LoadingBar(Modifier.fillMaxWidth())
    if (failed || data?.isFailure == true) Text(stringResource(R.string.transfer_changed),
      Modifier.padding(14.dp), color = MaterialTheme.colorScheme.error)
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(record.root.path + "\n→ " + record.target, style = type.bodySmall)
          val copy = restored
          if (copy == null) Text(stringResource(R.string.proof_restore), style = type.titleSmall)
          else Text(stringResource(R.string.verify_passed) + " · " + copy.path, style = type.bodyMedium)
          Text(stringResource(R.string.trash_hint), style = type.bodySmall)
          if (copy != null) PearlButton({
            if (selected.isNotEmpty()) selected.clear()
            else selected.putAll(groups.filter { it.available }.associateBy { it.name })
          }) { Text(stringResource(if (selected.isEmpty()) R.string.select_all else R.string.archive_none)) }
        }
      }
      if (data?.isSuccess == true && groups.isEmpty()) item { Text(stringResource(R.string.empty_folder)) }
      items(groups, key = { it.name }) { group ->
        val checked = group.name in selected
        val enabled = restored != null && group.available
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
          .padding(12.dp)) {
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled, Role.Checkbox) {
              if (it) selected[group.name] = group else selected.remove(group.name)
            }, verticalAlignment = Alignment.CenterVertically) {
            if (enabled) AquaCheck(checked, null, Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
              for (entry in group.files) {
                Text(entry.path, style = type.bodyMedium)
                if (group.available && entry.trashed) Text(stringResource(R.string.bin_moved), style = type.labelLarge)
              }
              Text(formatSize(group.size), style = type.bodySmall)
              if (!group.available) Text(stringResource(R.string.bin_moved), style = type.labelLarge)
            }
          }
          PearlButton({ sample = group }) { Text(stringResource(R.string.version_restore)) }
        }
      }
    }
    if (selected.isNotEmpty()) {
      val chosen = selected.values.toList()
      val size = formatSize(chosen.sumOf { group -> group.remaining.sumOf { it.bytes } })
      val count = chosen.sumOf { it.remaining.size }
      ActionButton({ prompt = true }, Modifier.fillMaxWidth().padding(12.dp)) {
        Text(stringResource(R.string.bin_move) + " · $count · $size")
      }
      if (prompt) WindowPrompt({ prompt = false }, title = { Text(stringResource(R.string.delete_title)) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(record.root.path)
            Text(stringResource(R.string.delete_message_multiple, count))
            Text(stringResource(R.string.trash_hint), style = type.bodySmall)
            Text(stringResource(R.string.verify_hint), style = type.bodySmall)
          }
        },
        dismissButton = { PearlButton({ prompt = false }) { Text(stringResource(R.string.delete_cancel)) } },
        confirmButton = {
          ActionButton({
            prompt = false
            perform {
              try {
                withContext(Dispatchers.IO) { session.trash(chosen) { progress = it } }
                Toast.makeText(context, R.string.bin_moved, Toast.LENGTH_LONG).show()
              } finally {
                selected.clear()
                reload++
              }
            }
          }) { Text(stringResource(R.string.bin_move)) }
        })
    }
    sample?.let { group ->
      Destination(Environment.getExternalStorageDirectory().path, { sample = null }) { path ->
        sample = null
        perform {
          val copy = withContext(Dispatchers.IO) { session.restore(group, File(path)) { progress = it } }
          restored = copy
          Toast.makeText(context, resources.getString(R.string.trash_restored, copy.path), Toast.LENGTH_LONG).show()
        }
      }
    }
  }
}
