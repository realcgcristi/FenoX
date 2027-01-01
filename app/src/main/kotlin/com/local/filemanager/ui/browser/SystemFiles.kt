package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.topjohnwu.superuser.ipc.RootService
import org.json.JSONArray
import rikka.shizuku.Shizuku

private class BridgeEntry(val file: File, row: JSONArray) {
  val id = row.getString(1)
  val mode = row.getInt(2).toString(8).padStart(3, '0')
  val uid = row.getInt(3).toString()
  val gid = row.getInt(4).toString()
  val size = row.getLong(5)
  val directory = row.getBoolean(6)
  val regular = row.getBoolean(7)
}

@Composable
internal fun SystemFiles(shizuku: Boolean, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  var browser by remember { mutableStateOf<IBrowser?>(null) }
  var failed by remember { mutableStateOf(false) }
  var started by remember { mutableStateOf(false) }
  var waiting by remember { mutableStateOf(false) }
  var requesting by remember { mutableStateOf(false) }
  var writes by remember { mutableStateOf(false) }
  val args = remember { Shizuku.UserServiceArgs(ComponentName(app, FileBridge::class.java))
    .daemon(false).processNameSuffix("files").version(1) }
  val client = remember {
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        browser = IBrowser.Stub.asInterface(binder)
        waiting = false
        failed = false
      }
      override fun onServiceDisconnected(name: ComponentName) {
        browser = null
        waiting = false
        failed = true
      }
    }
  }
  fun connect() {
    failed = false
    waiting = true
    runCatching {
      if (!shizuku) {
        RootService.bind(Intent(app, FileRoot::class.java), client)
      } else {
        check(Shizuku.pingBinder())
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
          requesting = true
          Shizuku.requestPermission(832)
          return
        }
        Shizuku.bindUserService(args, client)
      }
      started = true
    }.onFailure { failed = true; waiting = false; requesting = false }
  }
  DisposableEffect(client) {
    val permission = Shizuku.OnRequestPermissionResultListener { request, grant ->
      if (request == 832) {
        requesting = false
        if (grant == PackageManager.PERMISSION_GRANTED) connect()
        else { failed = true; waiting = false }
      }
    }
    if (shizuku) Shizuku.addRequestPermissionResultListener(permission)
    onDispose {
      if (shizuku) Shizuku.removeRequestPermissionResultListener(permission)
      if (started) runCatching {
        if (shizuku) Shizuku.unbindUserService(args, client, true) else RootService.unbind(client)
      }
    }
  }
  LaunchedEffect(waiting, requesting) {
    if (waiting && !requesting) { delay(20000); if (browser == null) { waiting = false; failed = true } }
  }
  val service = browser
  val title = if (shizuku) R.string.shizuku else R.string.root_files
  if (service == null) {
    BrowserSheet(stringResource(title), close) {
      Choice(R.string.connected_writes, writes) { writes = it }
      if (failed) Detail(stringResource(R.string.find_disconnected, stringResource(title)))
      if (waiting) LoadingBar(Modifier.fillMaxWidth()) else Run(R.string.permission_grant) { connect() }
    }
    return
  }
  var directory by remember { mutableStateOf(File("/")) }
  var offset by remember { mutableIntStateOf(0) }
  var refresh by remember { mutableIntStateOf(0) }
  var target by remember { mutableStateOf<BridgeEntry?>(null) }
  var notice by remember { mutableStateOf("") }
  val scope = rememberCoroutineScope()
  var saving by remember { mutableStateOf(false) }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    val entry = target
    if (entry != null && uri != null) scope.launch {
      saving = true
      try {
        withContext(Dispatchers.IO) {
          ParcelFileDescriptor.AutoCloseInputStream(service.read(entry.file.path, entry.id)).use { input ->
            requireNotNull(app.contentResolver.openOutputStream(uri)).use { output ->
              val bytes = ByteArray(65536)
              var total = 0L
              while (true) {
                ensureActive()
                val count = input.read(bytes)
                if (count < 0) break
                output.write(bytes, 0, count)
                total += count
              }
              check(total == entry.size)
            }
          }
        }
        notice = app.getString(R.string.review_done)
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { notice = app.getString(R.string.action_problem) }
      finally { saving = false }
    }
  }
  fun back() {
    if (target != null) target = null
    else directory.parentFile?.let { directory = it; offset = 0 } ?: close()
    notice = ""
  }
  val selected = target
  Workshop(title, ::back) { work ->
    if (notice.isNotEmpty()) Detail(notice)
    if (selected == null) {
      Text(directory.path)
      if (directory.parentFile == null) Option(R.string.internal_storage, Icons.Rounded.Storage) {
        directory = android.os.Environment.getExternalStorageDirectory()
        offset = 0
      }
      val path = directory
      val start = offset
      var page by remember(path, start, refresh) { mutableStateOf<List<BridgeEntry>?>(null) }
      var count by remember(path, start, refresh) { mutableIntStateOf(0) }
      LaunchedEffect(path, start, refresh) {
        try {
          val raw = withContext(Dispatchers.IO) { JSONArray(service.children(path.path, start)) }
          count = raw.getInt(0)
          val rows = raw.getJSONArray(1)
          page = List(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            BridgeEntry(File(path, row.getString(0)), row)
          }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { count = -1; page = emptyList() }
      }
      if (page == null) LoadingBar(Modifier.fillMaxWidth())
      else if (count <= 0) Detail(stringResource(if (count < 0) R.string.folder_unreadable else R.string.empty_folder))
      else key(path, start) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
          items(page.orEmpty()) { row ->
            Row(Modifier.fillMaxWidth().clickable(enabled = row.regular || row.directory) {
              notice = ""
              target = row
            }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              Text(row.mode, style = MaterialTheme.typography.bodyMedium)
              Text(row.file.name + (if (row.directory) "/" else ""), Modifier.weight(1f))
            }
          }
        }
        if (start > 0) Option(R.string.player_previous, Icons.Rounded.ArrowUpward) { offset -= 96 }
        if (count > start + 96) Option(R.string.player_next, Icons.Rounded.ArrowDownward) { offset += 96 }
      }
    } else {
      var mode by remember(selected) { mutableStateOf(selected.mode) }
      var owner by remember(selected) { mutableStateOf(selected.uid) }
      var group by remember(selected) { mutableStateOf(selected.gid) }
      Text(selected.file.path)
      Detail("UID ${selected.uid}   GID ${selected.gid}   chmod ${selected.mode}")
      if (selected.directory) Run(R.string.quick_open) {
        directory = selected.file
        target = null
        offset = 0
      } else if (saving) LoadingBar(Modifier.fillMaxWidth())
      else Run(R.string.action_copy) { save.launch(selected.file.name) }
      if (writes) {
        EntryField(mode, { mode = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("chmod") })
        EntryField(owner, { owner = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("UID") })
        EntryField(group, { group = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("GID") })
        val changed = mode != selected.mode || owner != selected.uid || group != selected.gid
        Run(R.string.editor_save, changed && mode.matches(Regex("[0-7]{3}")) && (owner.toIntOrNull() ?: -1) >= 0 &&
          (group.toIntOrNull() ?: -1) >= 0 && !saving) {
          work.run({ service.change(selected.file.path, selected.id, owner.toInt(), group.toInt(), mode.toInt(8)) }) {
            refresh++
            back()
          }
        }
      }
    }
    BorderButton(::back, Modifier.fillMaxWidth()) {
      Text(stringResource(if (target != null || directory.parentFile != null) R.string.navigate_up else R.string.remote_disconnect))
    }
    if (target != null || directory.parentFile != null) BorderButton(close, Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.remote_disconnect))
    }
  }
}
