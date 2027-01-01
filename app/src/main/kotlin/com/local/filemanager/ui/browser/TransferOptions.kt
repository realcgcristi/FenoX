package com.local.filemanager.ui.browser

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.CopyLimits
import com.local.filemanager.transfer.Paste
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Schedule
import com.local.filemanager.transfer.Transfer
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.PreferenceSwitch
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.launch

@Composable
internal fun TransferOptions(clipboard: FileClipboardState? = null, folder: String? = null, close: () -> Unit = {}) {
  val context = LocalContext.current
  val prefs = remember(context) { context.getSharedPreferences("copy", Context.MODE_PRIVATE) }
  var expanded by remember { mutableStateOf(false) }
  var options by remember(clipboard, folder) { mutableStateOf(CopyLimits.defaults(context)) }
  val individual = clipboard != null && folder != null
  val label = stringResource(R.string.transfer_limit)
  val title = if (folder == null) label else label + " · " + stringResource(R.string.sync_schedule)
  SheetAction(
    leadingIcon = { Icon(Icons.Rounded.Tune, null) },
    text = {
      Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Detail(rate(options.rate))
      }
    },
    onClick = { expanded = true },
  )
  if (!expanded) return
  BrowserSheet(stringResource(R.string.transfers), { expanded = false }) {
    SpeedLimit(options.rate) {
      options = options.copy(rate = it)
      if (!individual) prefs.edit().putInt("limit", it).apply()
    }
    if (!individual || (clipboard?.count ?: 0) > 1) Workers(options.workers) {
      options = options.copy(workers = it)
      if (!individual) prefs.edit().putInt("workers", it).apply()
    }
    if (clipboard != null && folder != null) {
      ActionButton({
        if (Paste.request(context, clipboard, File(folder), limits = options) == null)
          Toast.makeText(context, R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
        else {
          expanded = false
          close()
        }
      }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_copy)) }
      Timing(clipboard, File(folder), options) {
        expanded = false
        close()
      }
    }
    PearlButton({ expanded = false }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.properties_close)) }
  }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
    .padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    PreferenceSwitch(checked, null)
  }
}

@Composable
private fun rate(limit: Int) = if (limit == 0) stringResource(R.string.transfer_unlimited)
  else stringResource(R.string.copy_rate, formatSize(limit.toLong()))

@Composable
private fun SpeedLimit(limit: Int, change: (Int) -> Unit) {
  Text(stringResource(R.string.transfer_limit), style = MaterialTheme.typography.titleSmall)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (value in listOf(256, 1024, 4096, 16384, 65536, 0)) {
      val bytes = value * 1024
      ScopeButton(bytes == limit, { change(bytes) }, { Text(rate(bytes)) })
    }
  }
}

@Composable
private fun Workers(workers: Int, change: (Int) -> Unit) {
  Text(stringResource(R.string.parallel_files), style = MaterialTheme.typography.titleSmall)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (count in 1..4) ScopeButton(workers == count, { change(count) }, { Text(count.toString()) })
  }
}

@Composable
private fun Timing(clipboard: FileClipboardState, folder: File, options: CopyLimits, close: () -> Unit) {
  val context = LocalContext.current
  var charging by remember { mutableStateOf(false) }
  var time by remember { mutableLongStateOf(0L) }
  var picking by remember { mutableStateOf(false) }
  val schedule = Schedule(time, charging)
  val label = stringResource(R.string.sync_schedule)
  SheetAction(
    leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
    text = {
      Column {
        Text(if (time > 0) schedule.date else label, style = MaterialTheme.typography.titleSmall)
        Detail(folder.path)
      }
    },
    onClick = { picking = true },
  )
  if (picking) DisposableEffect(context) {
    val now = Calendar.getInstance()
    if (time > 0) now.timeInMillis = time else now.add(Calendar.MINUTE, 15)
    val picker = TimePickerDialog(context, { _, hour, minute ->
      val whenDue = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
      }
      time = whenDue.timeInMillis
    }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), DateFormat.is24HourFormat(context))
    picker.setOnDismissListener { picking = false }
    picker.show()
    onDispose { picker.dismiss() }
  }
  if (time > 0) {
    Toggle(R.string.sync_charging, charging) { charging = it }
    ActionButton({
      if (Paste.request(context, clipboard, folder, schedule, options) == null) {
        Toast.makeText(context, R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
      } else close()
    }, Modifier.fillMaxWidth()) { Text(label + " · " + stringResource(R.string.action_copy)) }
  }
}

@Composable
internal fun ActiveOptions(transfer: Transfer) {
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val index = queue.indexOf(transfer)
  val last = index > 0 && index < queue.lastIndex
  if (transfer.cut && !last) return
  var expanded by remember(transfer) { mutableStateOf(false) }
  val label = stringResource(R.string.queue_options, File(transfer.clipboard.paths.first()).name)
  ToolButton(onClick = { expanded = true }) { Icon(Icons.Rounded.Tune, label) }
  if (expanded) BrowserSheet(label, { expanded = false }) {
    if (!transfer.cut) {
      val limit by transfer.speed.limit.collectAsStateWithLifecycle()
      SpeedLimit(limit) { transfer.speed.limit.value = it }
      val allowed by transfer.canParallel.collectAsStateWithLifecycle()
      if (allowed) {
        val workers by transfer.speed.workers.collectAsStateWithLifecycle()
        Workers(workers) { transfer.speed.workers.value = it }
      }
    }
    if (last) Option(R.string.transfer_last, Icons.Rounded.VerticalAlignBottom) {
      TransferService.last(transfer)
      expanded = false
    }
    PearlButton({ expanded = false }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.properties_close)) }
  }
}

@Composable
internal fun CancelScheduled(job: Receipt, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember(job) { mutableStateOf(false) }
  PearlButton(enabled = !busy, onClick = {
    busy = true
    scope.launch {
      runCatching { Schedule.cancel(context, job) }
        .onSuccess { close() }
        .onFailure { Toast.makeText(context, R.string.paste_error_failed, Toast.LENGTH_LONG).show() }
      busy = false
    }
  }) { Text(stringResource(R.string.rename_cancel)) }
}
