package com.local.filemanager.ui.home

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.viewer.Inspect
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

@Composable
private fun period(hours: Int) = stringResource(when (hours) {
  1 -> R.string.sync_hourly
  24 -> R.string.sync_daily
  else -> R.string.sync_manual
})

@Composable
internal fun NasSchedules(server: Location.Server? = null, select: ((NasPair) -> Unit)? = null) {
  val store = Nas.get(LocalContext.current)
  val revision by store.revision.collectAsStateWithLifecycle()
  var reload by remember { mutableIntStateOf(0) }
  val entries by produceState<List<NasPair>>(emptyList(), revision, server, reload) {
    value = withContext(Dispatchers.IO) {
      runCatching { store.pairs().filter { server == null || it.matches(server) } }.getOrDefault(emptyList())
    }
  }
  if (entries.isEmpty()) return
  var show by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf<NasPair?>(null) }
  var failed by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  fun stop(pair: NasPair, forget: Boolean) {
    scope.launch {
      failed = withContext(Dispatchers.IO) { runCatching { store.stop(pair, forget) }.isFailure }
    }
  }
  PearlButton({ show = true }, Modifier.fillMaxWidth()) {
    Text("NAS · " + stringResource(R.string.sync_pairs) + " (${entries.size})")
  }
  if (!show) return
  val title = stringResource(R.string.sync_schedule)
  Inspect("NAS", title, { show = false }, { failed = false; reload++ }) {
    if (failed) Text(stringResource(R.string.storage_failed), Modifier.padding(12.dp))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)) {
      items(entries, key = { it.id }) { row ->
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh,
          MaterialTheme.shapes.medium).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(row.target, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
          Text(row.local, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
          Text(period(row.hours) + " · " + stringResource(if (row.automatic) R.string.sync_auto else R.string.sync_preview),
            style = MaterialTheme.typography.labelLarge)
          if (row.last > 0) Text(DateFormat.getDateTimeInstance().format(Date(row.last)) + " · " +
            stringResource(R.string.sync_pending) + " ${row.pending}", style = MaterialTheme.typography.bodySmall)
          if (row.failed) Text(stringResource(R.string.remote_failed), color = MaterialTheme.colorScheme.error)
          Row(Modifier.horizontalScroll(rememberScrollState())) {
            if (select != null) PearlButton({ show = false; select(row) }) {
              Text(stringResource(if (server == null) R.string.remote_connect else R.string.sync_preview))
            }
            if (row.hours > 0) PearlButton({ stop(row, false) }) { Text(stringResource(R.string.sync_manual)) }
            PearlButton({ removing = row }) { Text(stringResource(R.string.sync_remove)) }
          }
        }
      }
    }
    removing?.let { row ->
      WindowPrompt({ removing = null }, title = { Text(stringResource(R.string.sync_remove)) },
        text = { Text(row.local + "\n↕\n" + row.target) },
        dismissButton = { PearlButton({ removing = null }) { Text(stringResource(R.string.rename_cancel)) } },
        confirmButton = {
          ActionButton({ removing = null; stop(row, true) }) { Text(stringResource(R.string.sync_remove)) }
        })
    }
  }
}

@Composable
internal fun NasSync(server: Location.Server, initial: File?, close: () -> Unit) {
  val context = LocalContext.current
  val root = Environment.getExternalStorageDirectory()
  val store = Nas.get(context)
  val revision by store.revision.collectAsStateWithLifecycle()
  val interrupted by produceState(emptyList<String>(), server, revision) {
    value = withContext(Dispatchers.IO) { runCatching { store.interrupted(server) }.getOrDefault(emptyList()) }
  }
  val scope = rememberCoroutineScope()
  var writable by remember { mutableStateOf(server.writable) }
  var folder by remember { mutableStateOf(initial?.takeIf { it != root }) }
  var picking by remember { mutableStateOf(false) }
  var hours by remember { mutableIntStateOf(0) }
  var backup by remember { mutableStateOf(false) }
  var full by remember { mutableStateOf(false) }
  var auto by remember { mutableStateOf(false) }
  var charging by remember { mutableStateOf(true) }
  var plan by remember { mutableStateOf<NasPlan?>(null) }
  var progress by remember { mutableStateOf("") }
  val choices = remember { mutableStateMapOf<String, Boolean>() }
  var completed by remember { mutableStateOf<NasResult?>(null) }
  var worker by remember { mutableStateOf<Job?>(null) }
  var failed by remember { mutableStateOf(false) }
  var ask by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf(false) }
  var conflicts by remember { mutableStateOf(false) }
  val running = worker != null
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  fun dismiss() {
    if (worker == null) close() else worker?.cancel()
  }
  fun run(block: suspend () -> Unit) {
    if (worker != null) return
    failed = false
    saved = false
    progress = ""
    completed = null
    worker = scope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        failed = true
      } finally {
        worker = null
      }
    }
  }
  fun preview() {
    val directory = folder ?: return
    if (!writable) return
    run {
      plan = null
      conflicts = false
      val next = withContext(Dispatchers.IO) {
        store.preview(directory, server.copy(writable = true), full) { progress = it }
      }
      choices.clear()
      choices.putAll(next.rows.filter { it.fresh }.associate { it.relative to (it.local != null) })
      hours = next.pair.hours
      auto = next.pair.automatic
      charging = next.pair.charging
      plan = next
    }
  }
  fun apply() {
    val current = plan ?: return
    val selected = choices.toMap()
    run {
      completed = withContext(Dispatchers.IO) { store.apply(current, selected, false) { progress = it } }
      plan = null
    }
  }
  Inspect(stringResource(R.string.sync_folders), "NAS · " + stringResource(R.string.sync_both), ::dismiss, ::preview) {
    if (backup) Backups(server) { backup = false }
    if (picking) Destination(folder?.path ?: root.path, { picking = false }) {
      folder = File(it)
      picking = false
      plan = null
      completed = null
      saved = false
      failed = false
    }
    val current = plan
    if (running) {
      LoadingBar(Modifier.fillMaxWidth())
      Column(Modifier.padding(14.dp)) {
        Text(stringResource(if (current == null) R.string.storage_checking else R.string.sync_folders))
        Text(progress, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
        PearlButton(::dismiss) { Text(stringResource(R.string.rename_cancel)) }
      }
      return@Inspect
    }
    val rows = remember(current, conflicts) { current?.rows.orEmpty().filter { !conflicts || it.conflict } }
    val count = remember(current) { current?.rows?.count { it.conflict } ?: 0 }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp)) {
      item {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(server.client.address.trimEnd('/') + "/" + server.path.joinToString("/"),
            style = type.titleMedium, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
          Text(folder?.path ?: stringResource(R.string.choose_destination), style = type.bodyMedium)
          if (!server.writable) ScopeButton(writable, {
            writable = !writable
            plan = null
          }, { Text(stringResource(R.string.connected_writes)) })
          ScopeButton(full, {
            full = !full
            plan = null
          }, { Text(stringResource(R.string.full_check)) })
          if (server.client.address.substringBefore(':').lowercase() in setOf("https", "smb"))
            PearlButton({ backup = true }) { Text(stringResource(R.string.safe_backup)) }
          NasSchedules(server) {
            folder = File(it.local)
            plan = null
            saved = false
            preview()
          }
          for (path in interrupted) PearlButton({
            folder = File(path)
            preview()
          }, enabled = writable) { Text(stringResource(R.string.copy_interrupted) + " · " + path) }
          Row(Modifier.horizontalScroll(rememberScrollState())) {
            PearlButton({ picking = true }) { Text(stringResource(R.string.choose_destination)) }
            ActionButton(::preview, enabled = folder != null && folder != root && writable) {
              Text(stringResource(R.string.sync_preview))
            }
          }
          if (failed) Text(stringResource(R.string.remote_failed), color = colors.error)
          if (saved) Text(stringResource(R.string.sync_pairs) + " · " + period(hours), color = colors.primary)
          completed?.let { result ->
            Text(stringResource(R.string.connected_finished, result.copied, result.skipped, result.failed))
          }
        }
      }
      if (current != null && current.interrupted.isNotEmpty()) {
        items(current.interrupted) { row ->
          Text(stringResource(R.string.nas_recover), color = colors.error)
          Text((if (row.upload) "NAS" else stringResource(R.string.internal_storage)) + " · " +
            row.path + "\n" + row.backup, style = type.bodySmall)
          fun resolve(keep: Boolean) = run {
            withContext(Dispatchers.IO) { store.recover(current, row, keep) }
            plan = null
          }
          PearlButton({ resolve(false) }) { Text(stringResource(R.string.restore)) }
          PearlButton({ resolve(true) }) { Text(stringResource(R.string.nas_keep)) }
        }
      } else if (current != null) {
        item {
          Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(12.dp)) {
            Text(stringResource(R.string.sync_schedule), style = type.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              for (n in listOf(0, 1, 24)) ScopeButton(hours == n, { hours = n; saved = false }, { Text(period(n)) })
            }
            if (hours > 0) {
              Text(stringResource(R.string.sync_unmetered), style = type.labelLarge)
              ScopeButton(charging, { charging = !charging; saved = false }, { Text(stringResource(R.string.sync_charging)) })
              ScopeButton(auto, { auto = !auto; saved = false }, { Text(stringResource(R.string.sync_auto)) })
              Text(stringResource(R.string.offline_login), style = type.bodySmall)
              Text(stringResource(R.string.sync_dry), style = type.bodySmall)
            }
            PearlButton({
              run {
                plan = withContext(Dispatchers.IO) { store.save(current, hours, auto, charging) }
                saved = true
              }
            }) { Text(stringResource(R.string.sync_save)) }
          }
        }
        item {
          if (current.rows.isEmpty()) Text(stringResource(R.string.sync_equal), style = type.titleMedium)
          else Column {
            Text(stringResource(R.string.sync_review), style = type.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              ScopeButton(!conflicts, { conflicts = false }, {
                Text(stringResource(R.string.sync_preview) + " · " + current.rows.size)
              })
              ScopeButton(conflicts, { conflicts = true }, {
                Text(stringResource(R.string.sync_conflicts) + " · " + count)
              }, enabled = count > 0)
            }
          }
        }
        items(rows, key = { it.relative }) { row ->
          Change(row, choices[row.relative]) {
            if (it == null) choices.remove(row.relative) else choices[row.relative] = it
          }
        }
      }
    }
    if (current != null && current.rows.isNotEmpty()) {
      ActionButton({
        if (current.rows.any { it.backup != null && it.relative in choices }) ask = true else apply()
      }, Modifier.fillMaxWidth().padding(10.dp), enabled = choices.isNotEmpty()) {
        Text(stringResource(R.string.sync_folders) + " · " + choices.size)
      }
      if (ask) WindowPrompt({ ask = false }, title = { Text(stringResource(R.string.sync_changed)) },
        text = {
          Column {
            Text(stringResource(R.string.sync_versions))
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
              items(current.rows.filter { it.backup != null && it.relative in choices }) { item ->
                Text(item.relative + " → " + item.backup, Modifier.padding(vertical = 5.dp), style = type.bodySmall)
              }
            }
          }
        }, dismissButton = { PearlButton({ ask = false }) { Text(stringResource(R.string.rename_cancel)) } },
        confirmButton = { ActionButton({ ask = false; apply() }) { Text(stringResource(R.string.sync_folders)) } })
    }
  }
}

@Composable
private fun Change(row: NasChange, choice: Boolean?, select: (Boolean?) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val style = MaterialTheme.typography
  Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(12.dp)) {
    Text(row.relative, style = style.titleSmall, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
    fun size(file: LinkedItem?) = when {
      file == null -> "∅"
      file.folder -> "/"
      file.bytes < 0 -> "?"
      else -> formatSize(file.bytes)
    }
    Text(stringResource(R.string.internal_storage) + " · " + size(row.local) + "   ↔   NAS · " + size(row.remote),
      style = style.bodySmall)
    val label = when {
      row.blocked -> R.string.batch_conflict
      row.conflict && row.last != null && row.local != null && row.remote != null -> R.string.sync_independent
      row.conflict && (row.local == null || row.remote == null) -> R.string.folder_lost
      row.conflict -> R.string.sync_conflicts
      row.fresh -> R.string.sync_new
      row.recommended == true -> R.string.remote_upload
      else -> R.string.remote_download
    }
    Text(stringResource(label), style = style.labelMedium, color = if (row.conflict) colors.error else colors.primary)
    if (!row.blocked) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      ScopeButton(choice == null, { select(null) }, { Text(stringResource(R.string.paste_skip)) })
      if (row.can(true)) ScopeButton(choice == true, { select(true) }, { Text(stringResource(R.string.remote_upload)) })
      if (row.can(false)) ScopeButton(choice == false, { select(false) }, { Text(stringResource(R.string.remote_download)) })
    }
    if (choice != null && row.backup != null) Text(stringResource(R.string.sync_versions) + " · " + row.backup,
      style = style.bodySmall, color = colors.onSurfaceVariant)
  }
}
