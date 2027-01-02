package com.local.filemanager.ui.browser

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.BorderButton
import com.local.filemanager.ui.theme.LoadingBar
import javax.net.ssl.SSLException
import kotlinx.coroutines.*

@Composable
internal fun LocalSend(entries: List<FileEntry>, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val omissions by store.omissions.collectAsState()
  val scope = rememberCoroutineScope()
  var task by remember { mutableStateOf<Job?>(null) }
  var address by remember { mutableStateOf("") }
  val peers = remember { mutableStateMapOf<String, LocalSender.Peer>() }
  var connection by remember { mutableStateOf<LocalSender?>(null) }
  var pin by remember { mutableStateOf("") }
  var failed by remember { mutableIntStateOf(0) }
  var hidden by remember { mutableStateOf(false) }
  var bundle by remember(entries, hidden, omissions) { mutableStateOf<ShareBundle?>(null) }
  var status by remember { mutableStateOf("") }
  var completed by remember { mutableStateOf<List<String>?>(null) }
  var allowed by remember { mutableStateOf(!Offline.denied(app)) }
  val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
  val client = connection
  val sent = completed
  val busy = task != null
  val review = bundle
  val files = remember(review) { review?.entries.orEmpty().filterNot { it.folder } }
  val total = remember(files) { files.sumOf { it.size } }
  LaunchedEffect(entries, hidden, omissions) {
    failed = 0
    try {
      bundle = withContext(Dispatchers.IO) { prepareShare(app, entries, hidden) }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { failed = R.string.transfer_changed }
  }
  DisposableEffect(client) { onDispose { client?.stop() } }

  fun start(action: suspend () -> Unit) {
    if (task != null) return
    failed = 0
    task = scope.launch {
      try {
        withContext(Dispatchers.IO) { action() }
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (error: Exception) {
        ensureActive()
        failed = when (error) {
          is SSLException -> R.string.remote_certificate
          is IllegalArgumentException -> R.string.remote_address_error
          is IllegalStateException -> R.string.transfer_changed
          is RemoteError -> when (error.status) {
            401 -> R.string.remote_credentials
            403 -> R.string.localsend_declined
            else -> R.string.remote_failed
          }
          else -> R.string.remote_unreachable
        }
      } finally {
        task = null
        status = ""
      }
    }
  }

  fun connect(target: String, fingerprint: String? = null) {
    start {
      val sender = LocalSender.connect(target, fingerprint)
      try {
        withContext(Dispatchers.Main) { connection = sender }
      } catch (cancelled: CancellationException) {
        sender.stop()
        throw cancelled
      }
    }
  }

  BrowserSheet(stringResource(R.string.localsend), close) {
    if (sent != null) {
      Text(stringResource(R.string.remote_done), style = MaterialTheme.typography.titleMedium)
      val totalSent = remember(sent) {
        val accepted = sent.toHashSet()
        files.sumOf { if (it.name in accepted) it.size else 0L }
      }
      Detail(stringResource(R.string.size_with_count, formatSize(totalSent), sent.size))
      if (sent.size < files.size) Detail(stringResource(R.string.paste_skipped, files.size - sent.size))
      ReviewRows(sent)
      Run(R.string.properties_close, action = close)
      return@BrowserSheet
    }
    if (client == null) {
      OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
        label = { Text(stringResource(R.string.localsend_address)) })
      if (!allowed && Build.VERSION.SDK_INT >= 37) {
        Run(R.string.remote_local) { request.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }
      } else {
        Run(R.string.remote_connect, !busy && address.isNotBlank()) { connect(address) }
        BorderButton({
          peers.clear()
          start {
            LocalSender.discover(app) { peer ->
              scope.launch { if (peers.size < 64) peers[peer.address] = peer }
            }
          }
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.search)) }
        for (peer in peers.values) {
          BorderButton({ connect(peer.address, peer.pin) }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text(peer.name + " · " + peer.address)
          }
        }
      }
    } else {
      Text(client.peer.name, style = MaterialTheme.typography.titleMedium)
      Text(client.peer.address)
      Detail("SHA-256 · " + client.peer.pin.uppercase().chunked(8).joinToString(" "))
      Detail(stringResource(R.string.localsend_check))
      if (!busy) {
        OutlinedTextField(pin, { pin = it.take(32) }, Modifier.fillMaxWidth(),
          singleLine = true, visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          label = { Text(stringResource(R.string.localsend_pin)) })
        if (hidden || (review?.concealed ?: 0) > 0) Choice(R.string.show_hidden, hidden) { hidden = it }
        if (review != null) {
          if (review.concealed > 0) Detail(stringResource(R.string.home_hidden) + " · " +
            stringResource(R.string.paste_skipped, review.concealed))
          if (review.missing.isNotEmpty()) {
            Detail(stringResource(R.string.setup_skipped, review.missing.size))
            ReviewRows(review.missing)
          }
          Detail(stringResource(R.string.size_with_count, formatSize(total), files.size))
          ReviewRows(remember(files) { files.map { it.name } })
          val wait = stringResource(R.string.localsend_wait)
          Run(R.string.action_share, files.isNotEmpty()) {
            status = wait
            val code = pin
            start {
              review.verify(app, files)
              val result = client.send(files, code, { check(store.omissions.value == review.omitted) }) { name, done, bytes ->
                scope.launch { status = name + " · " + formatSize(done) + " / " + formatSize(bytes) }
              }
              withContext(Dispatchers.Main) { completed = result }
            }
          }
        }
        BorderButton({ connection = null; pin = ""; failed = 0 }, Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.remote_disconnect))
        }
      }
    }
    if (failed != 0) Text(stringResource(failed), color = MaterialTheme.colorScheme.error)
    if (busy || review == null && failed == 0) LoadingBar(Modifier.fillMaxWidth())
    if (busy) {
      if (status.isNotBlank()) Detail(status)
      Run(R.string.rename_cancel) { task?.cancel(); client?.stop() }
    }
  }
}
