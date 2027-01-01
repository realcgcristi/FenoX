package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.data.Mounts
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun Mounted(source: File?, open: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { Mounts(context.applicationContext) }
  val scope = rememberCoroutineScope()
  var mounts by remember { mutableStateOf(repo.list()) }
  var job by remember { mutableStateOf<Job?>(null) }
  var error by remember { mutableStateOf(false) }
  fun run(block: suspend () -> Unit) {
    if (job != null) return
    error = false
    job = scope.launch {
      try { withContext(Dispatchers.IO) { block() } }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { error = true }
      finally { mounts = repo.list(); job = null }
    }
  }
  BrowserSheet(stringResource(R.string.mount_list), { job?.cancel(); close() }) {
    Detail(stringResource(R.string.mount_hint))
    if (error) Detail(stringResource(R.string.archive_unreadable))
    if (job != null) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
      Option(R.string.delete_cancel, Icons.Rounded.Close) { job?.cancel() }
      return@BrowserSheet
    }
    if (source != null && mounts.none { it.path == source.path }) {
      Detail(source.name)
      Option(R.string.mount_archive, Icons.Rounded.FolderOpen) {
        run {
          val task = currentCoroutineContext()
          repo.mount(source) { task.ensureActive() }
        }
      }
    }
    for (mount in mounts) {
      Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(mount.path, Modifier.weight(1f))
        if (open != null) IconButton({ close(); open(mount.path) }) {
          Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location))
        }
        IconButton({ run { repo.remove(mount) } }) { Icon(Icons.Rounded.Eject, stringResource(R.string.unmount_archive)) }
      }
    }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
