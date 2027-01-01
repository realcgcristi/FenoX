package com.local.filemanager.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.Revision
import com.local.filemanager.data.SyncPair
import com.local.filemanager.data.SyncPairs
import com.local.filemanager.data.SyncRun
import com.local.filemanager.data.SyncState
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.PreferenceSwitch
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.WindowPrompt
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val mib = 1024L * 1024L

private class Pairs(
  val saved: Map<SyncPair, List<SyncRun>>,
  val versions: List<Revision>,
)

@Composable
private fun Condition(title: Int, checked: Boolean, toggle: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = toggle)
    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    PreferenceSwitch(checked, onCheckedChange = null)
  }
}

@Composable
private fun Limit(title: Int, text: String, suffix: String = "", error: Boolean = false, edit: (String) -> Unit) {
  EntryField(text, { if (it.length <= 9 && it.all(Char::isDigit)) edit(it) }, Modifier.fillMaxWidth(),
    label = { Text(stringResource(title) + suffix) }, singleLine = true, isError = error,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
internal fun syncCounts(copied: Int, moved: Int): String {
  val copies = if (copied > 0 || moved == 0) pluralStringResource(R.plurals.paste_copied_done, copied, copied) else null
  val moves = if (moved > 0) pluralStringResource(R.plurals.paste_moved_done, moved, moved) else null
  return listOfNotNull(copies, moves).joinToString(" · ")
}

@Composable
private fun Summary(run: SyncRun, dates: DateFormat) {
  val state = when (run.state) {
    SyncState.Preview -> stringResource(R.string.sync_preview)
    SyncState.Applied -> syncCounts(run.copied, run.moved)
    SyncState.Cancelled -> stringResource(R.string.transfer_cancelled)
    SyncState.Failed -> stringResource(R.string.storage_failed)
    SyncState.Limited -> stringResource(R.string.sync_over)
  }
  Text(dates.format(Date(run.time)) + " · " + state, style = MaterialTheme.typography.bodySmall)
  if (run.pending > 0) Text(stringResource(R.string.sync_pending) + " · " + run.pending,
    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
  if (run.skipped > 0) Text(stringResource(R.string.storage_skipped, run.skipped),
    style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun PairSettings(
  pair: SyncPair, hidden: Boolean, dismiss: () -> Unit, refresh: () -> Unit, choose: (SyncPair) -> Unit,
) {
  val context = LocalContext.current.applicationContext
  val store = remember(context) { SyncPairs.get(context) }
  val revision by store.revision.collectAsStateWithLifecycle()
  val active by store.active.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
  val state by produceState<Result<Pairs>?>(null, pair, revision, hidden) {
    value = withContext(Dispatchers.IO) {
      runCatching { Pairs(store.list(hidden).associateWith(store::history), store.versions(pair)) }
    }
  }
  val saved = state?.getOrNull()?.saved.orEmpty()
  val versions = state?.getOrNull()?.versions.orEmpty()
  var hours by rememberSaveable { mutableIntStateOf(pair.hours) }
  var charging by rememberSaveable { mutableStateOf(pair.charging) }
  var unmetered by rememberSaveable { mutableStateOf(pair.unmetered) }
  var automatic by rememberSaveable { mutableStateOf(pair.automatic) }
  var exclusions by rememberSaveable { mutableStateOf(pair.exclusions) }
  var direction by rememberSaveable { mutableStateOf(pair.forward) }
  fun amount(bytes: Long) = if (bytes > 0) (bytes / mib).toString() else ""
  var budget by rememberSaveable { mutableStateOf(amount(pair.budget)) }
  var retention by rememberSaveable { mutableStateOf(amount(pair.retention)) }
  var minimum by rememberSaveable { mutableStateOf(amount(pair.minimum)) }
  var maximum by rememberSaveable { mutableStateOf(amount(pair.maximum)) }
  var days by rememberSaveable { mutableStateOf(pair.days.takeIf { it > 0 }?.toString().orEmpty()) }
  val minBytes = (minimum.toLongOrNull() ?: 0L) * mib
  val maxBytes = (maximum.toLongOrNull() ?: 0L) * mib
  val invalid = maxBytes > 0 && minBytes > maxBytes
  val budgetBytes = (budget.toLongOrNull() ?: 0L) * mib
  val retentionBytes = (retention.toLongOrNull() ?: 0L) * mib
  val kept = versions.sumOf { it.bytes }
  val running = active == pair.id
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var restored by remember { mutableStateOf<String?>(null) }
  var removing by remember { mutableStateOf(false) }
  var history by remember { mutableStateOf(false) }
  var showing by remember { mutableStateOf(false) }
  fun <T> run(block: suspend () -> T, done: (T) -> Unit) {
    if (busy) return
    busy = true
    failed = false
    scope.launch {
      try {
        done(withContext(Dispatchers.IO) { block() })
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        failed = true
      } finally {
        busy = false
      }
    }
  }
  fun stop() {
    run({
      store.stop(pair)
      store.list(hidden).first { it.id == pair.id }
    }, choose)
  }
  fun save() {
    val edited = pair.copy(forward = direction, exclusions = exclusions, hours = hours,
      charging = charging, unmetered = unmetered, automatic = hours > 0 && automatic,
      retention = retentionBytes, budget = budgetBytes, minimum = minBytes, maximum = maxBytes,
      days = days.toIntOrNull() ?: 0)
    run({ store.save(edited) }, choose)
  }

  BrowserSheet(stringResource(R.string.sync_pairs), dismiss) {
    com.local.filemanager.ui.home.NasSchedules()
    if (busy || state == null) LoadingBar(Modifier.fillMaxWidth())
    if (failed || state?.isFailure == true) Detail(stringResource(R.string.storage_failed))
    restored?.let { Detail(stringResource(R.string.trash_restored, it)) }
    if (saved.isNotEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
      items(saved.keys.toList(), key = { it.id }) { row ->
        val flow = when (row.forward) { true -> " → "; false -> " ← "; null -> " ↔ " }
        Column(Modifier.fillMaxWidth().clickable(enabled = !busy) { choose(row) }.padding(12.dp)) {
          Text(File(row.first).name + flow + File(row.second).name, style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          if (active == row.id) LoadingBar(Modifier.fillMaxWidth())
          saved[row]?.firstOrNull()?.let { run ->
            Summary(run, dates)
            if (row.budget > 0) Text(formatSize(run.bytes) + " / " + formatSize(row.budget),
              style = MaterialTheme.typography.labelMedium)
          }
        }
      }
    }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("A   " + pair.first, style = MaterialTheme.typography.bodyMedium)
      Text("B   " + pair.second, style = MaterialTheme.typography.bodyMedium)
      if (running) {
        LoadingBar(Modifier.fillMaxWidth())
        ActionButton(onClick = ::stop, enabled = !busy) { Text(stringResource(R.string.rename_cancel)) }
      }
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (value in listOf(true, false, null)) ScopeButton(
          selected = if (budgetBytes > 0) value == true else direction == value,
          onClick = { direction = value }, enabled = budgetBytes == 0L,
          label = { Text(when (value) { true -> "A → B"; false -> "B → A"; null -> stringResource(R.string.sync_both) }) },
        )
      }
      EntryField(exclusions, { exclusions = it.take(4096) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.sync_exclusions)) }, maxLines = 5,
        supportingText = { Text(stringResource(R.string.sync_patterns)) })
      Limit(R.string.properties_size, minimum, " ≥ (MiB)", invalid) { minimum = it }
      Limit(R.string.properties_size, maximum, " ≤ (MiB)", invalid) { maximum = it }
      Limit(R.string.sync_age, days) { days = it }
      Text(stringResource(R.string.sync_filter_hint), style = MaterialTheme.typography.bodySmall)
      if (invalid) Text("$minimum MiB > $maximum MiB", color = MaterialTheme.colorScheme.error)
      Text(stringResource(R.string.sync_schedule), style = MaterialTheme.typography.titleMedium)
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((interval, label) in listOf(0 to R.string.sync_manual, 1 to R.string.sync_hourly, 24 to R.string.sync_daily)) {
          ScopeButton(selected = hours == interval, onClick = { hours = interval }, label = { Text(stringResource(label)) })
        }
      }
      if (hours > 0) {
        Condition(R.string.sync_charging, charging) { charging = it }
        Condition(R.string.sync_unmetered, unmetered) { unmetered = it }
        Condition(R.string.sync_auto, automatic) { automatic = it }
        Text(stringResource(R.string.sync_dry), style = MaterialTheme.typography.bodySmall)
      }
      Limit(R.string.sync_budget, budget) { budget = it }
      Text(stringResource(R.string.sync_mirror), style = MaterialTheme.typography.bodySmall)
      Limit(R.string.sync_version_limit, retention) { retention = it }
      Text(stringResource(R.string.sync_retention), style = MaterialTheme.typography.bodySmall)
      val over = retentionBytes > 0 && kept > retentionBytes
      if (over) Text(stringResource(R.string.sync_over), color = MaterialTheme.colorScheme.error)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PearlButton(onClick = dismiss) { Text(stringResource(R.string.player_back)) }
        ActionButton(onClick = ::save, enabled = !busy && !running && !over && !invalid) {
          Text(stringResource(R.string.sync_save))
        }
      }
      if (pair.id.isNotEmpty()) {
        val runs = saved.entries.firstOrNull { it.key.id == pair.id }?.value.orEmpty()
        PearlButton(onClick = { history = !history }) {
          Text(stringResource(R.string.sync_runs) + " · " + runs.size)
        }
        if (history && runs.isNotEmpty()) {
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(runs) { run -> Summary(run, dates) }
          }
          PearlButton(onClick = { run({ store.clear(pair) }) { history = false } }, enabled = !busy) {
            Text(stringResource(R.string.clear_history))
          }
        }
        PearlButton(onClick = { showing = !showing }, enabled = versions.isNotEmpty()) {
          Text(stringResource(R.string.sync_versions) + " · " + formatSize(kept))
        }
        if (showing) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
          items(versions, key = { it.item.id }) { version ->
            Text(version.item.path, style = MaterialTheme.typography.bodyMedium)
            Text(dates.format(Date(version.item.deleted)) + " · " + formatSize(version.bytes),
              style = MaterialTheme.typography.labelMedium)
            PearlButton(enabled = !busy && !running, onClick = {
              run({ store.restore(pair, version) }) { restored = it.path; refresh() }
            }) { Text(stringResource(R.string.sync_separate)) }
          }
        }
        PearlButton(onClick = { removing = true }, enabled = !busy && !running) {
          Text(stringResource(R.string.sync_remove))
        }
      }
    }
  }
  if (removing) WindowPrompt(
    onDismissRequest = { removing = false },
    title = { Text(stringResource(R.string.sync_remove)) },
    text = { Text(stringResource(R.string.sync_preserve)) },
    confirmButton = {
      ActionButton(onClick = {
        removing = false
        run({ store.forget(pair) }) { choose(SyncPair(pair.first, pair.second, hidden)) }
      }) { Text(stringResource(R.string.sync_remove)) }
    },
    dismissButton = { PearlButton(onClick = { removing = false }) { Text(stringResource(R.string.rename_cancel)) } },
  )
}
