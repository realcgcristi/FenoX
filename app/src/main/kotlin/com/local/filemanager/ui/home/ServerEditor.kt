package com.local.filemanager.ui.home

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.Location
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.limit
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun RemoteEntry.editableOn(server: Location.Server) = server.writable && !directory &&
  revision != null && size in 0..limit.toLong() && FileOperations.isValidName(name) && editable(name) &&
  server.client.editable

@Composable
internal fun ServerEditor(server: Location.Server, item: RemoteEntry, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
  val folder = remember { File(context.cacheDir, "edit-" + UUID.randomUUID()) }
  val file = remember { File(folder, item.name) }
  var original by remember { mutableStateOf<ByteArray?>(null) }
  var pending by remember { mutableStateOf<File?>(null) }
  var failed by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  DisposableEffect(owner) {
    onDispose {
      owner.viewModelStore.clear()
      folder.deleteRecursively()
    }
  }
  LaunchedEffect(file) {
    try {
      check(item.editableOn(server))
      original = withContext(Dispatchers.IO) {
        val content = server.client.contents(server.path + item.name, item.size.toInt())
        check(server.client.list(server.path).single { it.name == item.name } == item)
        check(folder.mkdir())
        file.writeBytes(content)
        content
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      failed = true
    }
  }
  fun save(copy: android.net.Uri?) {
    val source = pending ?: return
    val previous = original ?: return
    if (busy) return
    busy = true
    scope.launch {
      try {
        withContext(Dispatchers.IO + NonCancellable) {
          if (copy == null) server.client.replace(server.path, item, previous, source.readBytes())
          else checkNotNull(context.contentResolver.openOutputStream(copy, "wt")).use { out ->
            source.inputStream().use { it.copyTo(out) }
          }
        }
        Toast.makeText(context, R.string.remote_done, Toast.LENGTH_SHORT).show()
        close()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failed = true
      } finally {
        busy = false
      }
    }
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
    if (it != null) save(it)
  }
  Dialog({ if (!busy && pending == null) close() },
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
    DialogBars()
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
      if (original != null) Editor(path = file.path, onSaved = { pending = it; failed = false }, onBack = close)
      else Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (failed) Text(stringResource(R.string.viewer_failed), color = MaterialTheme.colorScheme.error)
        else LoadingBar(Modifier.fillMaxWidth())
        PearlButton(close) { Text(stringResource(R.string.properties_close)) }
      }
    }
    pending?.let {
      WindowPrompt(
        onDismissRequest = { if (!busy) pending = null },
        title = { Text(stringResource(R.string.edit_original)) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(server.client.address.trimEnd('/') + "/" + (server.path + item.name).joinToString("/"))
            if (busy) LoadingBar(Modifier.fillMaxWidth())
            if (failed) Text(stringResource(R.string.edit_partial), color = MaterialTheme.colorScheme.error)
            BorderButton({ export.launch(item.name) }, Modifier.fillMaxWidth(), enabled = !busy) {
              Text(stringResource(R.string.editor_copy))
            }
          }
        },
        confirmButton = { ActionButton({ save(null) }, enabled = !busy) { Text(stringResource(R.string.edit_replace)) } },
        dismissButton = { PearlButton({ pending = null }, enabled = !busy) { Text(stringResource(R.string.delete_cancel)) } },
      )
    }
  }
}
