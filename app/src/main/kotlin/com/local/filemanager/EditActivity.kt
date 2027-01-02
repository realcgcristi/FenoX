package com.local.filemanager

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.export
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.editor.limit
import com.local.filemanager.ui.theme.ActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private class Oversized : Exception()
private data class External(val uri: Uri, val file: File, val bytes: ByteArray, val writable: Boolean)

private class ExternalEdit : ViewModel() {
  var document by mutableStateOf<External?>(null)
  var snapshot by mutableStateOf<File?>(null)
  var waiting = false
  var busy by mutableStateOf(false)
  var error by mutableIntStateOf(0)
  var complete by mutableStateOf(false)

  fun write(resolver: ContentResolver, target: Uri) {
    val source = document ?: return
    val edited = snapshot ?: return
    if (busy) return
    busy = true
    viewModelScope.launch {
      error = withContext(Dispatchers.IO) {
        runCatching { resolver.save(source, edited, target) }.getOrDefault(R.string.editor_write)
      }
      complete = error == 0
      busy = false
    }
  }

  override fun onCleared() {
    document?.file?.parentFile?.deleteRecursively()
  }

  fun ContentResolver.read(uri: Uri): ByteArray = checkNotNull(openInputStream(uri)).use { input ->
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
      val count = input.read(buffer)
      if (count < 0) break
      if (output.size() + count > limit) throw Oversized()
      output.write(buffer, 0, count)
    }
    output.toByteArray()
  }

  private suspend fun ContentResolver.save(source: External, snapshot: File, target: Uri): Int {
    val edited = snapshot.readBytes()
    if (source.uri == target) {
      if (!source.writable || !read(target).contentEquals(source.bytes)) return R.string.editor_changed
      val result = runCatching {
        checkNotNull(openOutputStream(target, "rwt")).use { it.write(edited) }
        check(read(target).contentEquals(edited))
      }
      if (result.isFailure) {
        return if (runCatching { read(target).contentEquals(source.bytes) }.getOrDefault(false)) {
          R.string.editor_write
        } else R.string.edit_partial
      }
    } else {
      require(target.scheme == "content")
      edited.inputStream().use { export(target, it, edited.size.toLong(), currentCoroutineContext()) }
    }
    return 0
  }
}

class EditActivity : FenoXActivity() {
  private fun ExternalEdit.load(): External {
    require(intent.action == Intent.ACTION_EDIT || intent.action == Intent.ACTION_VIEW)
    val uri = requireNotNull(intent.data)
    val item = attachment(uri)
    if ((item.bytes ?: 0L) > limit) throw Oversized()
    val bytes = contentResolver.read(uri)
    check((item.bytes ?: 0L) <= 0L || item.bytes == bytes.size.toLong())
    val directory = File(cacheDir, "edit/${UUID.randomUUID()}")
    check(directory.mkdirs())
    val file = File(directory, item.name)
    try {
      file.writeBytes(bytes)
    } catch (problem: Throwable) {
      directory.deleteRecursively()
      throw problem
    }
    val writable = intent.action == Intent.ACTION_EDIT &&
      intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
    return External(uri, file, bytes, writable)
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val state = viewModel<ExternalEdit> { ExternalEdit() }
    val busy = state.busy
    val error = state.error
    val create = rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument(intent.type?.takeUnless { '*' in it } ?: "text/plain"),
    ) { uri ->
      val valid = state.waiting && state.snapshot != null && uri != state.document?.uri
      state.waiting = false
      if (uri != null) {
        if (valid) state.write(applicationContext.contentResolver, uri)
        else Toast.makeText(this, R.string.provider_copy_failed, Toast.LENGTH_LONG).show()
      }
    }
    LaunchedEffect(state) {
      if (state.document != null) return@LaunchedEffect
      var cached: External? = null
      val result = try {
        withContext(Dispatchers.IO) { runCatching { state.load().also { cached = it } } }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { cached?.file?.parentFile?.deleteRecursively() }
        throw cancelled
      }
      state.document = result.getOrElse {
        val message = if (it is Oversized) R.string.editor_limit else R.string.editor_read
        Toast.makeText(this@EditActivity, message, Toast.LENGTH_LONG).show()
        finish()
        return@LaunchedEffect
      }
    }
    val source = state.document
    if (source == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      return
    }
    if (state.complete) {
      LaunchedEffect(Unit) {
        setResult(RESULT_OK)
        Toast.makeText(this@EditActivity, getString(R.string.editor_saved, source.file.name), Toast.LENGTH_SHORT).show()
        finish()
      }
      return
    }
    fun copy() {
      state.waiting = true
      runCatching { create.launch(source.file.name) }.onFailure {
        state.waiting = false
        state.error = R.string.provider_copy_failed
      }
    }
    Editor(source.file.path, onSaved = { state.snapshot = it }, onBack = ::finish)
    BackHandler(busy) {}
    if (state.snapshot != null) {
      val replace = source.writable && error == 0
      AlertDialog(
        onDismissRequest = { if (!busy) state.snapshot = null },
        title = { Text(stringResource(when {
          error != 0 -> R.string.editor_failed
          replace -> R.string.edit_original
          else -> R.string.editor_copy
        })) },
        text = {
          when {
            busy -> CircularProgressIndicator()
            error != 0 -> Text(stringResource(error))
            replace -> Text(source.file.name)
            else -> Text(stringResource(R.string.edit_readonly))
          }
        },
        confirmButton = {
          ActionButton(onClick = {
            if (replace) state.write(applicationContext.contentResolver, source.uri) else copy()
          }, enabled = !busy) {
            Text(stringResource(if (replace) R.string.edit_replace else R.string.editor_copy))
          }
        },
        dismissButton = {
          if (replace) {
            TextButton(onClick = ::copy, enabled = !busy) {
              Text(stringResource(R.string.editor_copy))
            }
          } else {
            TextButton(onClick = { state.snapshot = null }, enabled = !busy) {
              Text(stringResource(R.string.rename_cancel))
            }
          }
        },
      )
    }
  }
}
