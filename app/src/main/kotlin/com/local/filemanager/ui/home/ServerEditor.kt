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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.export
import com.local.filemanager.data.Location
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.data.reserved
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.limit
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun RemoteEntry.editableOn(server: Location.Server) = server.writable && !directory &&
  revision != null && size in 0..limit.toLong() && FileOperations.isValidName(name) && editable(name) &&
  server.client.editable && !reserved(name)

private class ServerWork(
  private val scope: CoroutineScope, private val context: android.content.Context,
  val server: Location.Server, val item: RemoteEntry,
) : ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()
  private val folder = File(context.cacheDir, "edit-" + UUID.randomUUID())
  val file = File(folder, item.name)
  var original by mutableStateOf<ByteArray?>(null)
  var pending by mutableStateOf<File?>(null)
  var failed by mutableStateOf(false)
  var unsafe by mutableStateOf(false)
  var busy by mutableStateOf(false)
  var done by mutableStateOf(false)
  var picking = false

  private var operation = scope.launch {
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

  fun clear() {
    viewModelStore.clear()
    operation.cancel()
    operation.invokeOnCompletion { folder.deleteRecursively() }
  }

  fun save(copy: android.net.Uri?) {
    val source = pending ?: return
    val previous = original ?: return
    if (busy || done) return
    busy = true
    operation = scope.launch {
      try {
        withContext(Dispatchers.IO + NonCancellable) {
          if (copy == null) server.client.replace(context.applicationContext, server.path, item, previous, source.readBytes())
          else source.inputStream().use { input ->
            context.contentResolver.export(copy, input, source.length(), currentCoroutineContext())
          }
        }
        done = true
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        unsafe = error is com.local.filemanager.data.UnsafeRename
        failed = true
      } finally {
        busy = false
      }
    }
  }
}

private class ServerSession : ViewModel() {
  var work by mutableStateOf<ServerWork?>(null)
    private set

  fun open(context: android.content.Context, server: Location.Server, item: RemoteEntry) {
    if (work == null) work = ServerWork(viewModelScope, context, server, item)
  }

  fun release() {
    work?.clear()
    work = null
  }

  override fun onCleared() = release()
}

private typealias OpenServerEditor = (Location.Server, RemoteEntry, () -> Unit) -> Unit
private val LocalServerEditor = staticCompositionLocalOf<OpenServerEditor> { error("missing editor host") }

@Composable
internal fun ServerEditor(server: Location.Server, item: RemoteEntry, close: () -> Unit) {
  val open = LocalServerEditor.current
  val latest by rememberUpdatedState(close)
  LaunchedEffect(server, item) { open(server, item) { latest() } }
}

@Composable
internal fun ServerEditors(content: @Composable () -> Unit) {
  val app = LocalContext.current.applicationContext
  val session = viewModel<ServerSession> { ServerSession() }
  // only the work survives recreation, never an old activity callback
  var finish by remember { mutableStateOf<(() -> Unit)?>(null) }
  val open: OpenServerEditor = remember(session) {
    { server, item, close ->
      session.open(app, server, item)
      finish = close
    }
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
    val current = session.work
    if (current != null && current.picking) {
      current.picking = false
      if (uri != null) current.save(uri)
    } else if (uri != null) Toast.makeText(app, R.string.provider_copy_failed, Toast.LENGTH_LONG).show()
  }
  CompositionLocalProvider(LocalServerEditor provides open) { content() }
  val current = session.work ?: return
  fun close() {
    if (current !== session.work || current.busy) return
    session.release()
    finish?.invoke()
    finish = null
  }
  if (current.done) {
    LaunchedEffect(current) {
      Toast.makeText(app, R.string.remote_done, Toast.LENGTH_SHORT).show()
      close()
    }
  } else current.Window(::close) {
    current.picking = true
    runCatching { export.launch(current.item.name) }.onFailure {
      current.picking = false
      current.failed = true
    }
  }
}

@Composable
private fun ServerWork.Window(close: () -> Unit, copy: () -> Unit) {
  val owner = this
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
            if (failed) Text(stringResource(if (unsafe) R.string.remote_exclusive else R.string.edit_partial), color = MaterialTheme.colorScheme.error)
            BorderButton(copy, Modifier.fillMaxWidth(), enabled = !busy) {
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
