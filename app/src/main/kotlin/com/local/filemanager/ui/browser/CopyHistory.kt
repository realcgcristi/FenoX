package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.PreferenceSwitch as Switch
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.CopyRow
import com.local.filemanager.transfer.Progress
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.CopyGlyph
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VerifyCopies() {
  val context = LocalContext.current
  var verify by remember { mutableStateOf(Receipts.verify(context)) }
  Row(
    Modifier.fillMaxWidth().toggleable(verify, role = if (LocalAero.current) Role.Checkbox else Role.Switch) {
      verify = it
      context.getSharedPreferences("copy", Context.MODE_PRIVATE).edit().putBoolean("verify", it).apply()
    }.padding(12.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(stringResource(R.string.verify_copies), style = MaterialTheme.typography.titleSmall)
      Text(stringResource(R.string.verify_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (LocalAero.current) AeroCheck(verify, Modifier.size(18.dp))
    else Switch(verify, onCheckedChange = null)
  }
}

@Composable
internal fun CopyHistory(hidden: Boolean, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  var clear by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val history by produceState<Result<List<Receipt>>?>(null, revision, hidden, busy) {
    value = withContext(Dispatchers.IO) { runCatching { Receipts.get(context).list(hidden) } }
  }
  val jobs = history?.getOrNull().orEmpty()
  BrowserSheet(stringResource(R.string.verify_history), dismiss) {
    VerifyCopies()
    when {
      busy || history == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
      history?.isFailure == true -> Detail(stringResource(R.string.paste_error_failed))
      jobs.isEmpty() -> Detail(stringResource(R.string.verify_empty))
      else -> {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
          items(jobs, key = { it.id }) { job ->
            SheetAction(
              leadingIcon = { CopyGlyph() }, onClick = { selected = job.id },
              text = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text(folderLabel(job.folder), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  val count = job.completed
                  val state = when {
                    job.remaining > 0 -> stringResource(R.string.verify_pending) + " · " + job.remaining
                    job.verify -> stringResource(R.string.verify_passed) + " · " + count
                    else -> stringResource(R.string.verify_copied) + " · " + count
                  }
                  Text(state + " · " + dates.format(Date(job.time)), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              },
            )
          }
        }
        TextButton(onClick = { clear = true }, enabled = jobs.any { !it.active }) {
          Text(stringResource(R.string.clear_history))
        }
      }
    }
  }
  jobs.find { it.id == selected }?.let { job ->
    Report(job, hidden, close = { selected = null }, dismiss = dismiss)
  }
  if (clear) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { clear = false },
    text = { Text(stringResource(R.string.verify_clear)) },
    dismissButton = { TextButton(onClick = { clear = false }) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton(onClick = {
        clear = false
        busy = true
        scope.launch {
          withContext(Dispatchers.IO) { runCatching { Receipts.get(context).clear(context, jobs) } }
          busy = false
        }
      }) { Text(stringResource(R.string.clear_history)) }
    },
  )
}

@Composable
private fun Report(job: Receipt, hidden: Boolean, close: () -> Unit, dismiss: () -> Unit) {
  val context = LocalContext.current
  val report by produceState<Result<List<CopyRow>>?>(null, job, hidden) {
    value = withContext(Dispatchers.IO) {
      runCatching { Receipts.get(context).rows(job.id).filter { hidden || ("/." !in it.source && "/." !in it.target) } }
    }
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(folderLabel(job.folder), maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
    text = {
      LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (report == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (report?.isFailure == true) item { Text(stringResource(R.string.paste_error_failed)) }
        items(report?.getOrNull().orEmpty()) { row ->
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val state = when (row.state) {
              "done" -> if (job.verify) R.string.verify_passed else R.string.verify_copied
              "skip" -> R.string.paste_skipped
              "failed" -> R.string.verify_failed
              else -> R.string.verify_pending
            }
            Text(stringResource(state, 1), style = MaterialTheme.typography.labelLarge,
              color = if (row.state == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text(row.source, style = MaterialTheme.typography.bodySmall)
            if (row.target.isNotEmpty()) Text(row.target, style = MaterialTheme.typography.titleSmall)
          }
        }
      }
    },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.player_back)) } },
    confirmButton = { if (!job.active && job.remaining > 0) Retry(job, dismiss) },
  )
}

@Composable
internal fun copyRecovery(): Boolean {
  val context = LocalContext.current
  val hidden by SettingsStore.get(context).hidden.collectAsStateWithLifecycle()
  val repository = remember(context) { FileRepository(context) }
  var access by remember { mutableStateOf(repository.hasStorageAccess()) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = repository.hasStorageAccess() }
  if (!access) return false
  var defer by remember(hidden) { mutableStateOf(true) }
  var jobs by remember(hidden) { mutableStateOf(emptyList<Receipt>()) }
  LaunchedEffect(hidden) {
    jobs = withContext(Dispatchers.IO) {
      runCatching { Receipts.get(context).list(hidden).filter { it.interrupted } }.getOrDefault(emptyList())
    }
    defer = jobs.isNotEmpty()
  }
  if (jobs.isEmpty()) return defer
  BrowserSheet(stringResource(R.string.copy_interrupted), { jobs = emptyList() }) {
    Detail(stringResource(R.string.verify_resume))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
      items(jobs, key = { it.id }) { job ->
        Resume(job) { jobs = jobs - job }
      }
    }
    TextButton(onClick = { jobs = emptyList() }) { Text(stringResource(R.string.rename_cancel)) }
  }
  return true
}

@Composable
private fun Resume(job: Receipt, done: () -> Unit) {
  val context = LocalContext.current
  val state by produceState<Result<Progress>?>(null, job) {
    value = withContext(Dispatchers.IO) {
      val scope = currentCoroutineContext()
      runCatching { Receipts.get(context).progress(job) { !scope.isActive } }
    }
  }
  val progress = state?.getOrNull()
  Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(folderLabel(job.folder), style = MaterialTheme.typography.titleMedium,
      maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    Text(stringResource(R.string.verify_copied) + " · " + job.completed + "    " +
      stringResource(R.string.verify_pending) + " · " + job.remaining,
      style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    when {
      state == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
      progress == null -> Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
      else -> {
        Text(progress.file, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        if (progress.total > 0) {
          if (LocalAqua.current) FinderMeter(progress.copy(paused = true), Modifier.height(14.dp))
          else if (LocalAero.current) AeroMeter(progress.copy(paused = true), Modifier.height(16.dp))
          else LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
          Text(progress.bytes, style = MaterialTheme.typography.labelMedium)
        }
        Retry(job, done)
      }
    }
  }
}

@Composable
private fun Retry(job: Receipt, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  Column {
    if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
    ActionButton(enabled = !busy, onClick = {
      busy = true
      scope.launch {
        failed = !Receipts.get(context).retry(context, job)
        if (!failed) dismiss()
        busy = false
      }
    }) { Text(stringResource(if (job.interrupted) R.string.transfer_resume else R.string.verify_retry)) }
  }
}
