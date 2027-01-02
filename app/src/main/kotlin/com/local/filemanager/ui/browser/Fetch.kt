package com.local.filemanager.ui.browser

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.ServerCopy
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONArray

internal data class Fetch(val key: String, val label: String, val path: String, val bytes: Long, val modified: Long) {
  val id get() = "$key\n$path"
  fun valid(): Boolean = runCatching {
    val tree = Uri.parse(key)
    val volume = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
    tree.authority == "com.android.externalstorage.documents" && volume.isNotBlank() &&
      !volume.equals("primary", true) && !volume.equals("home", true) &&
      path.trimStart('/').split('/').all { !it.startsWith('.') && FileOperations.isValidName(it) }
  }.getOrDefault(false)

  fun save(app: Context) {
    check(valid() && SettingsStore.get(app).recording)
    prefs(app).edit().putString(id, JSONArray(listOf(key, label, path, bytes, modified)).toString()).apply()
  }

  fun forget(app: Context) { prefs(app).edit().remove(id).apply() }

  companion object {
    private fun prefs(app: Context) = app.getSharedPreferences("drive_requests", Context.MODE_PRIVATE)
    fun all(app: Context) = prefs(app).all.values.mapNotNull {
      runCatching {
        val row = JSONArray(it as String)
        Fetch(row.getString(0), row.getString(1), row.getString(2), row.getLong(3), row.getLong(4)).takeIf { it.valid() }
      }.getOrNull()
    }

    fun clear(app: Context, key: String?) {
      all(app).filter { key == null || it.key == key }.forEach { it.forget(app) }
    }
  }
}

@Composable
internal fun RequestFile(file: Fetch, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  WindowPrompt(close, title = { Text(stringResource(R.string.fetch_on_return)) }, text = {
    Text(file.label + "\n" + file.path + "\n" + formatSize(file.bytes))
  }, confirmButton = {
    ActionButton({
      if (SettingsStore.get(app).recording) file.save(app)
      close()
    }) { Text(stringResource(R.string.rename_confirm)) }
  }, dismissButton = { PearlButton(close) { Text(stringResource(R.string.rename_cancel)) } })
}

private data class Ready(val file: Fetch, val parent: Location, val item: LinkedItem)

private suspend fun Fetch.resolve(app: Context, drive: SearchDrive): Ready {
  check(drive.available && drive.key == key && drive.root is Location.Device)
  val (parent, id) = DriveScanner.resolve(app, drive, path)
  val item = parent.listing(app, false).items.single {
    it.id == id && it.name == path.substringAfterLast('/') && !it.folder && it.bytes >= 0
  }
  check(parent is Location.Device && parent.tree == DocumentsContract.getTreeDocumentId(Uri.parse(key)))
  return Ready(this, parent, item)
}

@Composable
internal fun FetchRequests(manual: Boolean = false, close: () -> Unit = {}) {
  val app = LocalContext.current.applicationContext
  var revision by remember { mutableIntStateOf(0) }
  var dismissed by remember { mutableStateOf(false) }
  var entries by remember { mutableStateOf(emptyList<Fetch>()) }
  var drives by remember { mutableStateOf(emptyList<SearchDrive>()) }
  var review by remember { mutableStateOf<Ready?>(null) }
  var destination by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var issue by remember { mutableStateOf<Int?>(null) }
  val scope = rememberCoroutineScope()
  LifecycleResumeEffect(app) {
    revision++
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        dismissed = false
        revision++
      }
    }
    val filter = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply {
      addAction(Intent.ACTION_MEDIA_UNMOUNTED)
      addDataScheme("file")
    }
    ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    onPauseOrDispose { app.unregisterReceiver(receiver) }
  }
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val recording = SettingsStore.get(app).recording
  LaunchedEffect(revision, queue, recording) {
    val active = queue.mapNotNull { it.server?.request }.toSet()
    val requests = if (recording) Fetch.all(app).filterNot { it.id in active } else emptyList()
    if (requests.isEmpty()) { entries = emptyList(); review = null; return@LaunchedEffect }
    drives = withContext(Dispatchers.IO) { DriveScanner.locations(app).filter { it.available && it.root is Location.Device } }
    entries = requests.filter { request -> manual || drives.any { it.key == request.key } }
    if (review?.file !in entries) review = null
  }
  if (dismissed || (!manual && entries.isEmpty())) return
  fun dismiss() { dismissed = true; close() }
  val current = review
  fun checkFile(file: Fetch, target: File? = null) {
    busy = true
    issue = null
    scope.launch {
      try {
        val fresh = withContext(Dispatchers.IO) {
          check(file in Fetch.all(app) && SettingsStore.get(app).recording)
          val drive = DriveScanner.locations(app).single { it.key == file.key }
          file.resolve(app, drive)
        }
        if (target == null || current?.item != fresh.item) {
          review = fresh
          if (target != null) issue = R.string.not_available
        } else {
          check(withContext(Dispatchers.IO) {
            target.available(FileRepository(app).root) && target.usableSpace > fresh.item.bytes &&
              !File(target, fresh.item.name).exists()
          })
          check(ServerCopy(fresh.parent, Location.Local(target), listOf(fresh.item), target.name, request = file.id) {
            if (file in Fetch.all(app)) file.forget(app)
          }.enqueue(app))
          Toast.makeText(app, R.string.connected_progress, Toast.LENGTH_SHORT).show()
          dismiss()
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { issue = if (target != null) R.string.provider_copy_failed else R.string.skip_unreadable }
      finally { busy = false }
    }
  }
  if (destination && current != null) {
    Destination(Environment.getExternalStorageDirectory().path, { destination = false }) {
      destination = false
      checkFile(current.file, File(it))
    }
    return
  }
  BrowserSheet(stringResource(R.string.fetch_on_return), ::dismiss) {
    issue?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (busy) LoadingBar(Modifier.fillMaxWidth())
    else if (current != null) {
      val file = current.file
      val item = current.item
      Detail(file.label + " · " + file.path)
      if (item.bytes != file.bytes || item.modified != file.modified || file.modified <= 0L) {
        Text(stringResource(R.string.folder_changed), color = MaterialTheme.colorScheme.error)
        Detail(formatSize(file.bytes) + " · " + formatDate(file.modified))
      }
      Detail(formatSize(item.bytes) + " · " + formatDate(item.modified))
      Run(R.string.transfer_copy_to) { destination = true }
      PearlButton({ review = null }) { Text(stringResource(R.string.rename_cancel)) }
    } else {
      if (entries.isEmpty()) Detail(stringResource(R.string.review_finish))
      for (file in entries) {
        val live = drives.any { it.key == file.key }
        Row(Modifier.fillMaxWidth()) {
          PearlButton({ checkFile(file) }, Modifier.weight(1f), enabled = live) {
            Text(file.label + " · " + file.path + "\n" + formatSize(file.bytes))
          }
          ToolButton({ file.forget(app); revision++ }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " " + file.path)
          }
        }
      }
    }
    Option(R.string.properties_close, Icons.Rounded.Close, ::dismiss)
  }
}
