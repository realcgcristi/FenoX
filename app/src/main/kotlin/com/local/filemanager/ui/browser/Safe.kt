package com.local.filemanager.ui.browser

import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.exifinterface.media.ExifInterface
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
  var skipped by remember { mutableIntStateOf(0) }
  var export by remember { mutableStateOf<SealedFile?>(null) }
  var deletion by remember { mutableStateOf<SealedFile?>(null) }
  var preview by remember { mutableStateOf<SealedFile?>(null) }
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
    preview = null
    vault = null
    items = emptyList()
    skipped = 0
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
        val (list, unreadable) = withContext(Dispatchers.IO) { safe.list() }
        if (token == session) {
          vault = safe
          items = list
          skipped = unreadable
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
  LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (preview != null) lock() }
  LaunchedEffect(session, task) {
    if (vault != null && task == null) {
      delay(120_000L)
      lock()
    }
  }
  val opened = preview
  if (opened != null) {
    val source = vault ?: return
    Dialog({ preview = null }, secure) {
      Surface(shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(opened.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
              maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            IconButton({ preview = null }) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
          }
          val page by produceState<Result<PrivatePage>?>(null, source, opened) {
            value = withContext(Dispatchers.IO) {
              runCatching { source.preview(opened, opened::decode) }
            }
          }
          val content = page?.getOrNull()
          when {
            page == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            content == null -> Text(stringResource(R.string.viewer_failed), color = MaterialTheme.colorScheme.error)
            content.picture != null -> Image(content.picture.asImageBitmap(), opened.name,
              Modifier.fillMaxWidth().weight(1f, fill = false), contentScale = ContentScale.Fit)
            else -> Text(content.note, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
          }
          OutlinedButton({ lock() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.vault_lock)) }
        }
      }
    }
    return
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
            if (skipped > 0) item { Text(stringResource(R.string.storage_skipped, skipped), color = MaterialTheme.colorScheme.error) }
            else if (items.isEmpty()) item { Text(stringResource(R.string.empty_folder)) }
            items(items, key = { it.id }) { item ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                  Text(item.name)
                  Text(formatSize(item.size), style = MaterialTheme.typography.bodySmall)
                }
                if (item.readable()) IconButton({ preview = item }) {
                  Icon(Icons.Rounded.Visibility, stringResource(R.string.sync_preview) + " " + item.name)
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

private class PrivatePage(val picture: Bitmap? = null, val note: String = "")
private val notes = setOf("txt", "md", "log", "csv", "json")

private fun SealedFile.readable() = when (File(name).extension.lowercase()) {
  in notes -> size <= 128 * 1024
  "jpeg", "jpg", "png", "webp" -> size in 1..8L * 1024 * 1024
  else -> false
}

private fun SealedFile.decode(bytes: ByteArray): PrivatePage {
  require(readable())
  if (File(name).extension.lowercase() in notes) {
    val note = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    require('\u0000' !in note)
    return PrivatePage(note = note)
  }
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
  BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
  require(options.outMimeType in setOf("image/jpeg", "image/png", "image/webp"))
  val edge = maxOf(options.outWidth, options.outHeight)
  require(edge in 1..32768 && options.outWidth.toLong() * options.outHeight in 1L..100_000_000L)
  while (edge / options.inSampleSize > 1600) options.inSampleSize *= 2
  options.inJustDecodeBounds = false
  val exif = runCatching { ExifInterface(bytes.inputStream()) }.getOrNull()
  val raw = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
  if (exif == null || !exif.isFlipped && exif.rotationDegrees == 0) return PrivatePage(raw)
  val matrix = Matrix().apply {
    if (exif.isFlipped) postScale(-1f, 1f)
    postRotate(exif.rotationDegrees.toFloat())
  }
  val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
  if (raw !== rotated) raw.recycle()
  return PrivatePage(rotated)
}
