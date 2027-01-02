package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VerticalAlignTop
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.PasteIssue
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.CopyRecord
import com.local.filemanager.transfer.ServerLedger
import com.local.filemanager.transfer.CopyRow
import com.local.filemanager.ui.home.PendingCopy
import com.local.filemanager.transfer.Progress
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.transfer.Schedule
import com.local.filemanager.transfer.Transfer
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.CopyGlyph
import com.local.filemanager.ui.icons.CutGlyph
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ToolButton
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
internal fun Prioritize(transfer: Transfer) {
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  if (queue.indexOf(transfer) > 1) ToolButton(onClick = { TransferService.next(transfer) }) {
    Icon(Icons.Rounded.VerticalAlignTop, stringResource(R.string.transfer_next))
  }
}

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
  val settings = com.local.filemanager.data.SettingsStore.get(context)
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  var selected by rememberSaveable(omissions, hidden) { mutableStateOf<String?>(null) }
  var clear by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val history by produceState<Result<List<Receipt>>?>(null, revision, hidden, busy, omissions) {
    value = null
    value = withContext(Dispatchers.IO) {
      runCatching { Schedule.reconcile(context); Receipts.get(context).visible(settings, hidden) }
    }
  }
  val jobs = history?.getOrNull().orEmpty()
  var updates by remember { mutableIntStateOf(0) }
  val shares by produceState<List<com.local.filemanager.transfer.Imports>>(emptyList(), revision, hidden, updates, omissions) {
    value = emptyList()
    value = withContext(Dispatchers.IO) { com.local.filemanager.transfer.Imports.pending(context, hidden) }
  }
  var undo by remember { mutableStateOf(false) }
  if (undo) { UndoHistory(hidden) { undo = false }; return }
  val reveal = LocalReveal.current
  BrowserSheet(stringResource(R.string.transfer_history), dismiss) {
    VerifyCopies()
    TransferOptions()
    OfflineQueue(hidden)
    com.local.filemanager.ui.home.InterruptedCopies()
    shares.firstOrNull()?.let { share ->
      Detail(stringResource(R.string.received, share.paths.size, share.total) + " · " + folderLabel(share.folder))
      if (share.paths.size != share.total) Detail(stringResource(R.string.share_again))
      if (share.partial) Detail(stringResource(R.string.copy_staging))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 155.dp)) {
        items(share.paths) { path ->
          TextButton(onClick = {
            scope.launch {
              if (withContext(Dispatchers.IO) { share.available(path) }) {
                dismiss()
                reveal?.invoke(path)
              } else android.widget.Toast.makeText(context, R.string.not_available, android.widget.Toast.LENGTH_SHORT).show()
            }
          }, enabled = reveal != null) { Text(java.io.File(path).name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
        }
      }
      Row {
        if (share.paths.isNotEmpty()) TextButton({ undo = true }) { Text(stringResource(R.string.undo_history)) }
        TextButton({
          scope.launch {
            if (withContext(Dispatchers.IO) { share.discard() }) updates++
            else android.widget.Toast.makeText(context, R.string.action_problem, android.widget.Toast.LENGTH_SHORT).show()
          }
        }) { Text(stringResource(R.string.editor_discard)) }
      }
    }
    when {
      busy || history == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
      history?.isFailure == true -> Detail(stringResource(R.string.paste_error_failed))
      jobs.isEmpty() && shares.isEmpty() -> Detail(stringResource(R.string.verify_empty))
      jobs.isEmpty() -> Unit
      else -> {
        ExportHistory(jobs, hidden)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
          items(jobs, key = { it.id }) { job ->
            SheetAction(
              leadingIcon = { if (job.moving) CutGlyph() else CopyGlyph() }, onClick = { selected = job.id },
              text = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text(folderLabel(job.folder), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  val count = job.completed
                  val state = when {
                    job.cancelled -> stringResource(R.string.transfer_cancelled)
                    job.scheduled -> stringResource(R.string.transfer_scheduled) + " · " + job.remaining
                    job.remaining > 0 -> stringResource(R.string.verify_pending) + " · " + job.remaining
                    job.moving -> pluralStringResource(R.plurals.paste_moved_done, count, count)
                    job.verify -> stringResource(R.string.verify_passed) + " · " + count
                    else -> stringResource(R.string.verify_copied) + " · " + count
                  }
                  Text(state + " · " + dates.format(Date(job.time)), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Waiting(job)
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
    text = { Text(stringResource(R.string.transfer_clear)) },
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
internal fun Report(job: Receipt, hidden: Boolean, close: () -> Unit, dismiss: () -> Unit) {
  val context = LocalContext.current
  val settings = com.local.filemanager.data.SettingsStore.get(context)
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val report by produceState<Result<List<CopyRow>>?>(null, job, hidden, omissions) {
    value = null
    value = withContext(Dispatchers.IO) {
      runCatching { Receipts.get(context).rows(job.id).filter {
        !settings.omitted(it.source) && !settings.omitted(it.target) && !settings.omitted(it.root) &&
          (hidden || ("/." !in it.source && "/." !in it.target))
      } }
    }
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = {
      val action = stringResource(if (job.moving) R.string.transfer_move_to else R.string.transfer_copy_to)
      Text(action + " " + folderLabel(job.folder), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    },
    text = {
      LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (job.remaining > 0) item { Waiting(job, detail = true) }
        if (report == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (report?.isFailure == true) item { Text(stringResource(R.string.paste_error_failed)) }
        if (job.review && job.remaining > 0) item {
          Text(stringResource(R.string.transfer_review), style = MaterialTheme.typography.bodyMedium)
          if (job.replacements > 0) Text(stringResource(R.string.paste_replace_hint), style = MaterialTheme.typography.bodySmall)
        }
        items(report?.getOrNull().orEmpty()) { row ->
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val state = when (row.state) {
              "done" -> if (job.verify) R.string.verify_passed else R.string.verify_copied
              "skip" -> R.string.paste_skipped
              "failed" -> R.string.verify_failed
              else -> R.string.verify_pending
            }
            val label = if (row.state == "done" && job.moving) pluralStringResource(R.plurals.paste_moved_done, 1, 1)
              else stringResource(state, 1)
            Text(if (row.replacement) label + " · " + stringResource(R.string.editor_replace) else label,
              style = MaterialTheme.typography.labelLarge,
              color = if (row.state == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            if (row.reason != null) {
              val reason = when (row.reason) {
                PasteIssue.DestinationMissing.name -> R.string.folder_missing
                PasteIssue.NotFound.name -> R.string.paste_error_not_found
                PasteIssue.Changed.name -> R.string.transfer_changed
                PasteIssue.IntoItself.name -> R.string.paste_error_into_itself
                PasteIssue.CannotMove.name -> R.string.paste_cannot_move
                PasteIssue.PermissionDenied.name -> R.string.paste_error_permission
                "Space" -> R.string.transfer_full
                "Name" -> R.string.copy_bad_name
                "Case" -> R.string.copy_case
                "FAT32" -> R.string.copy_fat
                else -> R.string.paste_error_failed
              }
              Text(stringResource(reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Text(row.source, style = MaterialTheme.typography.bodySmall)
            if (row.target.isNotEmpty()) Text(row.target, style = MaterialTheme.typography.titleSmall)
            if (!job.active && (row.state == "failed" || row.state == "pending")) {
              if (row.root != row.source) Text(row.root, style = MaterialTheme.typography.bodySmall)
              if (row.backup != null) Previous(job, row, dismiss)
              else if (job.remaining > 1) Retry(job, dismiss, row.root)
            }
          }
        }
      }
    },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.player_back)) } },
    confirmButton = {
      if (job.scheduled) CancelScheduled(job, close)
      if (!job.active && report?.getOrNull()?.any { (it.state == "pending" || it.state == "failed") && it.backup == null } == true) {
        Retry(job, dismiss)
      }
    },
  )
}

@Composable
private fun Previous(job: Receipt, row: CopyRow, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  if (failed) Text(stringResource(R.string.undo_missing), color = MaterialTheme.colorScheme.error)
  TextButton(enabled = !busy, onClick = {
    busy = true
    scope.launch {
      failed = !withContext(Dispatchers.IO) { Receipts.get(context).restore(context, job, row) }
      if (!failed) dismiss()
      busy = false
    }
  }) { Text(stringResource(R.string.transfer_restore)) }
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
  var servers by remember(hidden) { mutableStateOf(emptyList<CopyRecord>()) }
  LaunchedEffect(hidden) {
    jobs = withContext(Dispatchers.IO) {
      runCatching {
        Schedule.reconcile(context)
        runCatching { com.local.filemanager.data.pruneCardPlans(context) }
        Receipts.get(context).visible(com.local.filemanager.data.SettingsStore.get(context), hidden).filter { it.interrupted }.sortedWith(
          compareByDescending<Receipt> { it.staged || it.completed > 0 }.thenByDescending { it.priority }.thenBy { it.time },
        )
      }.getOrDefault(emptyList())
    }
    servers = withContext(Dispatchers.IO) {
      runCatching { ServerLedger.get(context).pending(hidden) }.getOrDefault(emptyList())
    }
    defer = false
  }
  if (defer || jobs.isEmpty() && servers.isEmpty()) return defer
  fun dismiss() {
    jobs = emptyList()
    servers = emptyList()
  }
  BrowserSheet(stringResource(R.string.transfer_interrupted), ::dismiss) {
    Detail(stringResource(if (jobs.any { it.review }) R.string.transfer_review else R.string.verify_resume))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
      items(jobs, key = { it.id }) { job ->
        Resume(job, hidden) { jobs = jobs - job }
      }
      items(servers, key = { "server/" + it.id }) { record ->
        PendingCopy(record, null) { servers = servers - record }
      }
    }
    TextButton(onClick = ::dismiss) { Text(stringResource(R.string.rename_cancel)) }
  }
  return true
}

@Composable
private fun Resume(job: Receipt, hidden: Boolean, done: () -> Unit) {
  val context = LocalContext.current
  var review by remember { mutableStateOf(false) }
  if (review) Report(job, hidden, { review = false }, done)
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
    val completed = if (job.moving) pluralStringResource(R.plurals.paste_moved_done, job.completed, job.completed)
      else stringResource(R.string.verify_copied) + " · " + job.completed
    Text(completed + "    " +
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
        if (!job.review) Retry(job, done)
      }
    }
    if (job.review || (state != null && progress == null)) {
      ActionButton(onClick = { review = true }) { Text(stringResource(R.string.review_marked, job.remaining)) }
    }
  }
}

@Composable
private fun Retry(job: Receipt, dismiss: () -> Unit, source: String? = null) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  Column {
    if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
    val retry = {
      busy = true
      scope.launch {
        val store = Receipts.get(context)
        failed = !store.retry(context, job, source)
        if (failed && source == null && store.preview(context, job)) {
          android.widget.Toast.makeText(context, R.string.folder_recheck, android.widget.Toast.LENGTH_LONG).show()
          failed = false
        }
        if (!failed) dismiss()
        busy = false
      }
      Unit
    }
    if (source != null) TextButton(enabled = !busy, onClick = retry) { Text(stringResource(R.string.folder_retry)) }
    else ActionButton(enabled = !busy, onClick = retry) {
      Text(stringResource(if (job.interrupted) R.string.transfer_resume else R.string.verify_retry))
    }
  }
}
