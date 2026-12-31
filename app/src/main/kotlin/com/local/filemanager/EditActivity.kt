package com.local.filemanager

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
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.editor.limit
import com.local.filemanager.ui.theme.ActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private class Oversized : Exception()
private data class External(val uri: Uri, val file: File, val bytes: ByteArray, val writable: Boolean)

class EditActivity : FenoXActivity() {
  private val directory by lazy { File(cacheDir, "edit/${UUID.randomUUID()}") }

  private fun read(uri: Uri): ByteArray = checkNotNull(contentResolver.openInputStream(uri)).use { input ->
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

  private fun load(): External {
    require(intent.action == Intent.ACTION_EDIT || intent.action == Intent.ACTION_VIEW)
    val uri = requireNotNull(intent.data)
    val item = attachment(uri)
    if ((item.bytes ?: 0L) > limit) throw Oversized()
    val bytes = read(uri)
    check(directory.mkdirs())
    val file = File(directory, item.name)
    file.writeBytes(bytes)
    val writable = intent.action == Intent.ACTION_EDIT &&
      intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
    return External(uri, file, bytes, writable)
  }

  private fun save(source: External, target: Uri): Int {
    val edited = source.file.readBytes()
    if (source.uri == target) {
      if (!source.writable || !read(target).contentEquals(source.bytes)) return R.string.editor_changed
      val result = runCatching {
        checkNotNull(contentResolver.openOutputStream(target, "rwt")).use { it.write(edited) }
        check(read(target).contentEquals(edited))
      }
      if (result.isFailure) {
        return if (runCatching { read(target).contentEquals(source.bytes) }.getOrDefault(false)) {
          R.string.editor_write
        } else R.string.edit_partial
      }
    } else {
      require(target.scheme == "content")
      checkNotNull(contentResolver.openOutputStream(target, "wt")).use { it.write(edited) }
    }
    return 0
  }

  override fun onDestroy() {
    if (isFinishing) directory.deleteRecursively()
    super.onDestroy()
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    var document by remember { mutableStateOf<External?>(null) }
    var prompt by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
      val result = withContext(Dispatchers.IO) { runCatching { load() } }
      document = result.getOrElse {
        val message = if (it is Oversized) R.string.editor_limit else R.string.editor_read
        Toast.makeText(this@EditActivity, message, Toast.LENGTH_LONG).show()
        finish()
        return@LaunchedEffect
      }
    }
    val source = document
    if (source == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      return
    }
    val scope = rememberCoroutineScope()
    fun write(target: Uri) {
      if (busy) return
      busy = true
      scope.launch {
        error = withContext(Dispatchers.IO) {
          runCatching { save(source, target) }.getOrDefault(R.string.editor_write)
        }
        busy = false
        if (error == 0) {
          setResult(RESULT_OK)
          Toast.makeText(this@EditActivity, getString(R.string.editor_saved, source.file.name), Toast.LENGTH_SHORT).show()
          finish()
        }
      }
    }
    val create = rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument(intent.type?.takeUnless { '*' in it } ?: "text/plain"),
    ) { uri -> if (uri != null) write(uri) }
    Editor(source.file.path, onSaved = { prompt = true }, onBack = ::finish)
    BackHandler(busy) {}
    if (prompt) {
      val replace = source.writable && error == 0
      AlertDialog(
        onDismissRequest = { if (!busy) prompt = false },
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
            if (replace) write(source.uri) else create.launch(source.file.name)
          }, enabled = !busy) {
            Text(stringResource(if (replace) R.string.edit_replace else R.string.editor_copy))
          }
        },
        dismissButton = {
          if (replace) {
            TextButton(onClick = { create.launch(source.file.name) }, enabled = !busy) {
              Text(stringResource(R.string.editor_copy))
            }
          } else {
            TextButton(onClick = { prompt = false }, enabled = !busy) {
              Text(stringResource(R.string.rename_cancel))
            }
          }
        },
      )
    }
  }
}
