package com.local.filemanager.ui.browser

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton as Button
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.data.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun Safe(files: List<String>, close: () -> Unit) {
  val activity = LocalActivity.current ?: return
  val title = stringResource(R.string.vault_unlock)
  val scope = rememberCoroutineScope()
  val lock = remember { activity.getSystemService(KeyguardManager::class.java) }
  val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
  var vault by remember { mutableStateOf<Vault?>(null) }
  var items by remember { mutableStateOf(emptyList<SealedFile>()) }
  var export by remember { mutableStateOf<SealedFile?>(null) }
  var deletion by remember { mutableStateOf<SealedFile?>(null) }
  var message by remember { mutableStateOf("") }
  var task by remember { mutableStateOf<Job?>(null) }
  var pending by remember { mutableStateOf<CancellationSignal?>(null) }
  var selected by remember { mutableStateOf(files) }
  var failed by remember { mutableStateOf(false) }
  var session by remember { mutableIntStateOf(0) }

  fun lock() {
    task?.cancel()
    pending?.cancel()
    export = null
    deletion = null
    vault = null
    items = emptyList()
    message = ""
    session++
  }
  fun run(block: suspend (Vault) -> String) {
    if (task != null) return
    failed = false
    val token = session
    message = ""
    task = scope.launch {
      try {
        val safe = vault ?: withContext(Dispatchers.IO) { Vault.open(activity.applicationContext) }
        val result = withContext(Dispatchers.IO) { block(safe) }
        val list = withContext(Dispatchers.IO) { safe.list() }
        if (token == session) {
          vault = safe
          items = list
          message = result
          session++
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { task = null }
    }
  }
  val credential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (it.resultCode == Activity.RESULT_OK) run { "" }
  }
  fun unlock() {
    if (Build.VERSION.SDK_INT >= 30) {
      val request = CancellationSignal()
      pending = request
      BiometricPrompt.Builder(activity).setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
        .build().authenticate(request, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            if (request.isCanceled || pending !== request) return
            pending = null
            run { "" }
          }
          override fun onAuthenticationError(code: Int, reason: CharSequence) {
            if (pending === request) pending = null
          }
        })
    } else {
      @Suppress("DEPRECATION")
      val intent = lock.createConfirmDeviceCredentialIntent(title, null)
      if (intent != null) credential.launch(intent) else failed = true
    }
  }
  DisposableEffect(Unit) { onDispose { pending?.cancel(); task?.cancel() } }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (pending == null) lock() }
  LaunchedEffect(session, task) {
    if (vault != null && task == null) {
      delay(120_000L)
      lock()
    }
  }
  val output = export
  if (output != null) {
    Destination(Environment.getExternalStorageDirectory().path, { export = null }) { path ->
      export = null
      run { it.export(output, File(path)).path }
    }
    return
  }
  val entry = deletion
  if (entry != null) {
    AlertDialog({ deletion = null }, {
      TextButton({ deletion = null; run { it.remove(entry); "" } }) { Text(stringResource(R.string.action_delete)) }
    }, title = { Text(stringResource(R.string.action_delete)) }, text = { Text(entry.name) },
      dismissButton = { TextButton({ deletion = null }) { Text(stringResource(R.string.delete_cancel)) } }, properties = secure)
    return
  }
  Dialog({ lock(); close() }, secure) {
    Surface(shape = MaterialTheme.shapes.extraLarge) {
      LazyColumn(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.vault_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton({ lock(); close() }) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
          }
        }
        if (failed) item { Text(stringResource(R.string.vault_failed), color = MaterialTheme.colorScheme.error) }
        if (message.isNotEmpty()) item { Text(message) }
        when {
          task != null -> item {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton({ task?.cancel() }) { Text(stringResource(R.string.rename_cancel)) }
          }
          vault == null -> item {
            Text(stringResource(R.string.vault_info))
            Spacer(Modifier.height(16.dp))
            if (!lock.isDeviceSecure) Text(stringResource(R.string.vault_screen))
            else Button(::unlock, Modifier.fillMaxWidth(), enabled = pending == null) { Text(title) }
          }
          else -> {
            item {
              if (selected.isNotEmpty()) {
                Text(selected.joinToString(limit = 3) { File(it).name })
                Button({
                  run { safe ->
                    for (path in selected) {
                      safe.seal(File(path))
                      selected = selected - path
                    }
                    activity.getString(R.string.provider_copied)
                  }
                }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.vault_copy)) }
              }
              OutlinedButton({ lock() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.vault_lock)) }
            }
            if (items.isEmpty()) item { Text(stringResource(R.string.empty_folder)) }
            items(items, key = { it.id }) { item ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                  Text(item.name)
                  Text(formatSize(item.size), style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ export = item }) { Icon(Icons.Rounded.FileDownload, stringResource(R.string.vault_export)) }
                IconButton({ deletion = item }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete)) }
              }
            }
          }
        }
      }
    }
  }
}
