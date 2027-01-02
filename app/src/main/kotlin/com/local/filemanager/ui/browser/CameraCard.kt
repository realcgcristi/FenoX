package com.local.filemanager.ui.browser

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.local.filemanager.R
import com.local.filemanager.data.Location
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.archiveDrive
import com.local.filemanager.ui.home.LocationPicker
import com.local.filemanager.ui.home.BackupFolder
import com.local.filemanager.ui.home.Backups
import com.local.filemanager.data.CameraCard
import com.local.filemanager.data.CameraImport
import com.local.filemanager.data.CardPlan
import com.local.filemanager.data.formatSize
import com.local.filemanager.data.pruneCardPlans
import com.local.filemanager.transfer.DeviceUse
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaCheck
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.Meter
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.WindowPrompt
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CardActions(folder: Uri, occupied: Boolean) {
  if (folder.authority != "com.android.externalstorage.documents") return
  val context = LocalContext.current
  val resources = LocalResources.current
  var revision by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  val card by produceState<CameraCard?>(null, folder, revision) {
    value = withContext(Dispatchers.IO) { runCatching { CameraCard.find(context, folder) }.getOrNull() }
  }
  val source = card ?: return
  val scope = rememberCoroutineScope()
  val manager = remember { WorkManager.getInstance(context) }
  val jobs by remember(source.work) { manager.getWorkInfosForUniqueWorkFlow(source.work) }
    .collectAsStateWithLifecycle(initialValue = emptyList())
  val active = jobs.firstOrNull { !it.state.isFinished }
  var waiting by rememberSaveable(source.work) { mutableStateOf("") }
  var browse by rememberSaveable { mutableStateOf(false) }
  var backups by remember { mutableStateOf(false) }
  var target by rememberSaveable { mutableStateOf<File?>(null) }
  var eject by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val job = jobs.firstOrNull { it.id.toString() == waiting }
  val receipt by produceState<Pair<Long, Int>?>(null, source.volume, revision, active?.id, job?.state) {
    value = withContext(Dispatchers.IO) { source.receipt(context) }
  }
  LaunchedEffect(source.work, active?.id, job?.state) {
    withContext(Dispatchers.IO) { runCatching { pruneCardPlans(context) } }
  }
  LaunchedEffect(active?.id, job?.state) {
    if (active != null) waiting = active.id.toString()
    else if (job != null && job.state.isFinished) {
      val message = when (job.state) {
        WorkInfo.State.SUCCEEDED -> {
          val local = resources.getString(R.string.card_done, job.outputData.getInt("count", 0))
          val second = when (job.outputData.getInt("mirror", 0)) {
            1 -> R.string.connected_progress
            2 -> R.string.waiting_folder
            3 -> R.string.action_problem
            else -> null
          }
          if (second == null) local else local + "\n" + resources.getString(R.string.safe_backup) + " · " +
            resources.getString(second)
        }
        WorkInfo.State.CANCELLED -> resources.getString(R.string.transfer_cancelled)
        else -> resources.getString(R.string.device_retry)
      }
      Toast.makeText(context, message, Toast.LENGTH_LONG).show()
      waiting = ""
    }
  }

  fun storage() {
    runCatching { context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
      .onFailure { Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_SHORT).show() }
  }
  Column(Modifier.fillMaxWidth()) {
    if (active != null) {
      val total = active.progress.getInt("total", 0)
      val done = active.progress.getInt("done", 0)
      Text(stringResource(R.string.card_import), style = MaterialTheme.typography.titleSmall)
      if (total == 0) LoadingBar(Modifier.fillMaxWidth())
      else {
        Text(stringResource(R.string.transfer_progress, done + 1, total))
        Meter({ done.toFloat() / total }, Modifier.fillMaxWidth())
      }
      PearlButton({ manager.cancelWorkById(active.id) }) { Text(stringResource(R.string.rename_cancel)) }
    } else if (busy) LoadingBar(Modifier.fillMaxWidth())
    else {
      Option(R.string.card_import, Icons.Rounded.AddPhotoAlternate) { browse = true }
      receipt?.let { (time, count) ->
        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(time)) +
          " · " + stringResource(R.string.card_done, count), style = MaterialTheme.typography.bodyMedium)
        Option(R.string.safe_backup, Icons.Rounded.Storage) { backups = true }
        PearlButton({ source.clear(context); revision++ }) { Text(stringResource(R.string.clear_history)) }
      }
      if (!occupied) {
        if (source.eject != null) Option(R.string.card_eject, Icons.Rounded.Eject) { eject = true }
        else Option(R.string.card_storage, Icons.Rounded.SdCard, ::storage)
      }
    }
  }
  if (eject && !occupied && active == null) WindowPrompt(
    onDismissRequest = { eject = false },
    title = { Text(stringResource(R.string.card_eject)) },
    text = { Text(source.title) },
    confirmButton = {
      ActionButton({
        eject = false
        busy = true
        scope.launch {
          val success = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < 26) return@withContext false
            runCatching {
              check(CameraCard.find(context, folder)?.eject == source.eject)
              if (manager.getWorkInfosForUniqueWork(source.work).get().any { !it.state.isFinished } ||
                DeviceUse.busy(folder)) return@withContext null
              DocumentsContract.ejectRoot(context.contentResolver, checkNotNull(source.eject))
            }.isSuccess
          }
          busy = false
          revision++
          if (success == null) Toast.makeText(context, R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
          else if (!success) storage()
        }
      }) { Text(stringResource(R.string.card_eject)) }
    },
    dismissButton = { PearlButton({ eject = false }) { Text(stringResource(R.string.delete_cancel)) } },
  )
  if (backups) Backups { backups = false }
  if (browse) {
    val home = remember { Environment.getExternalStorageDirectory() }
    val pictures = remember { File(home, Environment.DIRECTORY_PICTURES).takeIf { it.isDirectory } ?: home }
    Destination(target?.path ?: pictures.path, { browse = false }) {
      target = File(it)
      browse = false
    }
  } else target?.let { destination ->
    ImportReview(folder, source, destination, busy, { target = null }, { browse = true }) { plan, secondary ->
      busy = true
      scope.launch {
        try {
          waiting = withContext(Dispatchers.IO) { plan.enqueue(context, source, secondary).toString() }
          target = null
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          Toast.makeText(context, R.string.device_retry, Toast.LENGTH_LONG).show()
        } finally {
          busy = false
        }
      }
    }
  }
}

@Composable
private fun ImportReview(
  folder: Uri, card: CameraCard, destination: File, busy: Boolean, close: () -> Unit, choose: () -> Unit,
  start: (CardPlan, Location?) -> Unit,
) {
  val context = LocalContext.current
  var dated by rememberSaveable { mutableStateOf(true) }
  var fresh by rememberSaveable { mutableStateOf(true) }
  var enabled by remember { mutableStateOf(false) }
  var selecting by remember { mutableStateOf(false) }
  var second by remember { mutableStateOf<Location?>(null) }
  var browsing by remember { mutableStateOf<Location?>(null) }
  var rejected by remember { mutableStateOf(false) }
  val drive = second
  val current = browsing
  if (selecting) {
    LocationPicker({ selecting = false }, { location, _ ->
      selecting = false
      rejected = !location.archiveDrive() || location is Location.Device &&
        location.tree.substringBefore(':').equals(card.volume, true)
      if (!rejected) browsing = location
    }, backup = true)
    return
  }
  if (current != null) {
    BackupFolder(current, { browsing = null }) {
      second = it
      browsing = null
    }
    return
  }
  val preview by produceState<Result<CardPlan>?>(null, folder, destination, dated, fresh, enabled) {
    value = null
    value = withContext(Dispatchers.IO) {
      try {
        Result.success(CameraImport(context).plan(folder, destination, dated, fresh, enabled))
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        Result.failure(error)
      }
    }
  }
  val plan = preview?.getOrNull()
  WindowPrompt(
    onDismissRequest = { if (!busy) close() },
    title = { Text(stringResource(R.string.card_import)) },
    text = {
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(card.title, style = MaterialTheme.typography.titleSmall)
        PearlButton(choose, Modifier.fillMaxWidth(), enabled = !busy) {
          Text(folderLabel(destination), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
        if (!enabled) Choice(R.string.card_new, fresh, !busy) { fresh = it }
        if (SettingsStore.get(context).recording && "/." !in destination.path) {
          Choice(R.string.camera_second, enabled, !busy) {
            enabled = it
            if (it && second == null) selecting = true
          }
        }
        if (enabled) {
          Text(stringResource(R.string.camera_separate), style = MaterialTheme.typography.bodySmall)
          PearlButton({ selecting = true }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text(when (drive) {
              is Location.Server -> drive.client.address.trimEnd('/') + "/" + drive.path.joinToString("/")
              is Location.Device -> DocumentsContract.getDocumentId(drive.folder)
              else -> stringResource(R.string.backup_target)
            }, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          }
          if (drive is Location.Server) Choice(R.string.connected_writes, drive.writable, !busy) {
            second = drive.copy(writable = it)
          }
          if (rejected) Text(stringResource(R.string.dual_same), color = MaterialTheme.colorScheme.error)
        }
        Choice(R.string.card_dated, dated, !busy) { dated = it }
        Text(stringResource(R.string.card_companions), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        when {
          preview == null || busy -> LoadingBar(Modifier.fillMaxWidth())
          plan == null -> Text(stringResource(R.string.device_retry), color = MaterialTheme.colorScheme.error)
          plan.targets.isEmpty() -> Text(stringResource(R.string.card_empty))
          else -> {
            Text(stringResource(R.string.size_with_count, formatSize(plan.bytes), plan.targets.size),
              style = MaterialTheme.typography.titleSmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 164.dp)) {
              items(plan.groups) { label ->
                Text(label, Modifier.padding(vertical = 3.dp), style = MaterialTheme.typography.bodySmall)
              }
            }
            if (plan.conflicts > 0) Text(stringResource(R.string.paste_conflict) + " · " + plan.conflicts)
            if (plan.free < plan.bytes) {
              Text(stringResource(R.string.transfer_full), color = MaterialTheme.colorScheme.error)
              Text(stringResource(R.string.analysis_free_space, formatSize(plan.free)))
            }
          }
        }
        if (plan != null && plan.skipped > 0) Text(stringResource(R.string.existing_copy) + " · " + plan.skipped)
      }
    },
    confirmButton = {
      val ready = !enabled || drive != null && (drive !is Location.Server || drive.writable)
      ActionButton({ if (plan != null) start(plan, if (enabled) drive else null) },
        enabled = ready && !busy && plan != null && plan.targets.isNotEmpty() && plan.free >= plan.bytes) {
        Text(stringResource(R.string.action_copy))
      }
    },
    dismissButton = { PearlButton(close, enabled = !busy) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

@Composable
private fun Choice(label: Int, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox, onValueChange = change),
    verticalAlignment = Alignment.CenterVertically) {
    AquaCheck(checked, null, enabled = enabled)
    Text(stringResource(label), Modifier.padding(start = 12.dp))
  }
}
