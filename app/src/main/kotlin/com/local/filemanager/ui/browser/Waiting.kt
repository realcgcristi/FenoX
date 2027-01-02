package com.local.filemanager.ui.browser

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.transfer.Schedule
import com.local.filemanager.ui.home.LocationPicker
import com.local.filemanager.ui.home.RememberLocation
import com.local.filemanager.ui.home.keepTree
import com.local.filemanager.ui.theme.BorderButton
import java.util.UUID
import kotlinx.coroutines.*

internal fun Context.waiting(charging: Boolean, unmetered: Boolean): Int? {
  if (charging && getSystemService(BatteryManager::class.java)?.isCharging == false) return R.string.waiting_charging
  if (unmetered) {
    val net = getSystemService(ConnectivityManager::class.java)
    if (net?.activeNetwork == null || net.isActiveNetworkMetered) return R.string.waiting_unmetered
  }
  return null
}

private fun Context.settings(action: String, data: Uri? = null) {
  runCatching { startActivity(Intent(action, data)) }.onFailure {
    runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
  }
}

@Composable
internal fun Waiting(job: Receipt, detail: Boolean = false) {
  if (job.remaining <= 0 || job.active && !job.scheduled || job.cancelled) return
  val app = LocalContext.current
  val scope = rememberCoroutineScope()
  var revision by remember(job) { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  var busy by remember(job) { mutableStateOf(false) }
  var failed by remember(job) { mutableStateOf(false) }
  val state by produceState<Pair<Int?, Boolean>?>(null, job, revision) {
    value = null
    while (true) {
      value = withContext(Dispatchers.IO) {
        runCatching {
          val work = if (job.scheduled) WorkManager.getInstance(app).getWorkInfoById(UUID.fromString(job.id)).get() else null
          val reason = when {
            !FileRepository(app).hasStorageAccess() -> R.string.permission_title
            !job.folder.isDirectory || !job.folder.canWrite() -> R.string.waiting_folder
            Receipts.get(app).changed(job) -> R.string.transfer_changed
            work?.state == WorkInfo.State.ENQUEUED -> app.waiting(work.constraints.requiresCharging(), false)
            job.interrupted -> R.string.transfer_interrupted
            else -> null
          }
          val canRun = (reason == R.string.waiting_charging || reason == null) &&
            work?.state == WorkInfo.State.ENQUEUED && work.tags.any { it.startsWith("transfer:") }
          reason to canRun
        }.getOrNull()
      }
      if (!job.scheduled) break
      delay(15000)
    }
  }
  val current = state ?: return
  current.first?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
  if (!detail) return
  when {
    current.first == R.string.permission_title -> BorderButton({
      val open = if (Build.VERSION.SDK_INT >= 30) Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
        else Settings.ACTION_APPLICATION_DETAILS_SETTINGS
      app.settings(open, Uri.parse("package:" + app.packageName))
    }) { Text(stringResource(R.string.permission_grant)) }
    current.first == R.string.waiting_folder -> BorderButton({ app.settings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }) {
      Text(stringResource(R.string.settings))
    }
    current.second -> BorderButton({
      busy = true
      scope.launch {
        failed = runCatching { Schedule.now(app, job) }.isFailure
        revision++
        busy = false
      }
    }, enabled = !busy) { Text(stringResource(R.string.automation_run)) }
  }
  if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
}

private fun reason(app: Context, place: ConnectedPlace): Int? {
  if (!place.pinned) return null
  return when {
    place.review != null -> R.string.offline_review
    place.server && place.owner.isEmpty() -> R.string.offline_account
    place.server && Offline.local(place.address) && Offline.denied(app) -> R.string.remote_local
    place.hours > 0 && place.server && place.login.isEmpty() -> R.string.remote_credentials
    place.failed -> when (place.reason) {
      "connection" -> R.string.remote_unreachable
      "login" -> R.string.remote_credentials
      "provider" -> R.string.waiting_folder
      "limit" -> R.string.connected_limit
      "space" -> R.string.archive_space
      else -> R.string.connected_offline_error
    }
    place.hours > 0 && System.currentTimeMillis() >= place.updated + place.hours * 3600000L -> app.waiting(false, true)
    else -> null
  }
}

@Composable
internal fun OfflineQueue(hidden: Boolean) {
  val app = LocalContext.current
  val settings = SettingsStore.get(app)
  val paused by settings.paused.collectAsState()
  val omitted by settings.omissions.collectAsState()
  val changes by ConnectedPlaces.revision.collectAsState()
  var reload by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reload++ }
  if (paused || !settings.recording) return
  val blocked by produceState(emptyList<Pair<ConnectedPlace, Int>>(), hidden, omitted, changes, reload) {
    value = emptyList()
    value = withContext(Dispatchers.IO) {
      ConnectedPlaces.all(app).mapNotNull { item ->
        val title = if (item.server) item.address + "/" + item.path.joinToString("/") else item.device().folder.lastPathSegment.orEmpty()
        if (!hidden && ("/." in title || ":." in title || item.name.startsWith('.'))) return@mapNotNull null
        if (!item.server && item.device().onPhone()?.let(settings::conceals) == true) return@mapNotNull null
        reason(app, item)?.let { item to it }
      }
    }
  }
  var shown by remember(hidden, omitted) { mutableStateOf(false) }
  if (blocked.isEmpty()) return
  BorderButton({ shown = true }) { Text(stringResource(R.string.offline_manage) + " · " + blocked.size) }
  if (!shown) return
  var reconnect by remember { mutableStateOf<ConnectedPlace?>(null) }
  var location by remember { mutableStateOf<Pair<Location, String>?>(null) }
  var failed by remember { mutableStateOf(false) }
  val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload++ }
  var device by remember { mutableStateOf<ConnectedPlace?>(null) }
  val tree = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
    val intent = response.data ?: return@rememberLauncherForActivityResult
    val selected = intent.data ?: return@rememberLauncherForActivityResult
    val row = device ?: return@rememberLauncherForActivityResult
    if (response.resultCode == Activity.RESULT_OK) {
      failed = runCatching {
        val original = row.device()
        check(selected.authority == original.folder.authority && DocumentsContract.getTreeDocumentId(selected) == original.tree)
        app.contentResolver.keepTree(selected, intent.flags)
        location = original to row.name
      }.isFailure
    }
  }
  location?.let { (drive, name) ->
    RememberLocation(drive, name, pin = true) { location = null; reload++ }
    return
  }
  reconnect?.let { row ->
    LocationPicker({ reconnect = null }, { drive, _ ->
      failed = drive !is Location.Server || drive.client.address != row.address || drive.path != row.path ||
        row.owner.isNotEmpty() && !row.matches(drive)
      if (!failed) location = drive to row.name
      reconnect = null
    }, reconnect = row)
    return
  }
  BrowserSheet(stringResource(R.string.offline_manage), { shown = false }) {
    if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      items(blocked, key = { it.first.id }) { (item, message) ->
        Text(item.name, style = MaterialTheme.typography.titleSmall)
        Detail(stringResource(message))
        when {
          message == R.string.remote_local && Build.VERSION.SDK_INT >= 37 ->
            BorderButton({ grant.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }) { Text(stringResource(R.string.permission_grant)) }
          message == R.string.waiting_unmetered -> BorderButton({ app.settings(Settings.ACTION_WIFI_SETTINGS) }) {
            Text(stringResource(R.string.settings))
          }
          message == R.string.archive_space -> BorderButton({ app.settings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }) {
            Text(stringResource(R.string.settings))
          }
          item.server -> BorderButton({ reconnect = item }) { Text(stringResource(R.string.remote_connect)) }
          message == R.string.waiting_folder -> BorderButton({
            device = item
            failed = runCatching { tree.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }.isFailure
          }) { Text(stringResource(R.string.permission_grant)) }
          else -> BorderButton({ location = item.device() to item.name }) { Text(stringResource(R.string.refresh)) }
        }
      }
    }
    BorderButton({ shown = false }) { Text(stringResource(R.string.properties_close)) }
  }
}
