package com.local.filemanager.ui.browser

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.TreeGrants
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.transfer.DeviceCopies
import com.local.filemanager.transfer.DeviceCopy
import com.local.filemanager.transfer.DeviceUse
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.Icon
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun devicePicker(path: String, clear: () -> Unit): () -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var pending by rememberSaveable { mutableStateOf<String?>(null) }
  var reviewing by remember { mutableStateOf<Pair<Uri, DeviceCopy>?>(null) }
  fun unavailable() {
    Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_SHORT).show()
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
    val file = pending?.let(::File)
    pending = null
    if (tree != null && file != null) scope.launch {
      val held = mutableListOf<Uri>()
      try {
        val job = withContext(Dispatchers.IO) {
          val resolver = context.contentResolver
          val target = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
          val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_FLAGS)
          val title = checkNotNull(resolver.query(target, columns, null, null, null)).use {
            check(it.moveToFirst() && it.getInt(1) and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0)
            it.getString(0)
          }
          TreeGrants.take(context, tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
          held += tree
          DeviceCopy(Uri.fromFile(file), target, file.name, title)
        }
        reviewing = tree to job
        held.clear()
      } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
      catch (_: Exception) { unavailable() }
      finally {
        withContext(NonCancellable + Dispatchers.IO) { TreeGrants.done(context, held) }
      }
    }
  }
  val launch = {
    pending = path
    runCatching { picker.launch(null) }.onFailure { pending = null; unavailable() }
    Unit
  }
  reviewing?.let { (tree, job) ->
    DisposableEffect(tree) { onDispose { TreeGrants.done(context, listOf(tree)) } }
    DeviceReview(job, { reviewing = null }, { reviewing = null; launch() }) {
      reviewing = null
      clear()
    }
  }
  return launch
}

@Composable
internal fun DeviceFolder(uri: Uri, name: String, sending: Boolean, dismiss: () -> Unit) {
  val context = LocalContext.current
  var review by remember { mutableStateOf<DeviceCopy?>(null) }
  review?.let { job ->
    DeviceReview(job, { review = null }, queued = dismiss)
    return
  }
  val selection = if (sending) null else FileClipboardState(ClipboardMode.Copy, listOf(name))
  Destination(Environment.getExternalStorageDirectory().path, dismiss, selection, source = sending) { path ->
    val local = File(path)
    val job = if (sending) DeviceCopy(Uri.fromFile(local), uri, local.name, name)
      else DeviceCopy(uri, Uri.fromFile(local), name, local.name)
    if (sending) review = job else if (job.enqueue(context)) dismiss()
  }
}

@Composable
internal fun DeviceRetries(folder: Uri?) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val ongoing by DeviceUse.active.collectAsStateWithLifecycle()
  if (folder != null) CardActions(folder, DeviceUse.busy(folder, queue, ongoing))
  val jobs by produceState(emptyList<DeviceCopy>(), revision) {
    value = withContext(Dispatchers.IO) { runCatching { DeviceCopies.pending(context) }.getOrDefault(emptyList()) }
  }
  for (job in jobs) {
    if (queue.any { it.device?.id == job.id }) continue
    if (folder != null && (folder.authority != job.provider.authority ||
      DocumentsContract.getTreeDocumentId(folder) != DocumentsContract.getTreeDocumentId(job.provider))) continue
    key(job.id) {
      var busy by remember { mutableStateOf(false) }
      Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(job.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val target = if (job.importing) folderLabel(File(checkNotNull(job.destination.path))) else job.label
            Text(target, style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            val pending = stringResource(R.string.verify_pending) + if (job.remaining > 0) " · " + job.remaining else ""
            val done = if (job.verified > 0) "    " + stringResource(R.string.verify_copied) + " · " + job.verified else ""
            Text(pending + done, style = MaterialTheme.typography.bodySmall)
            job.partial?.let { Text(stringResource(R.string.device_partial, it), color = MaterialTheme.colorScheme.error) }
          }
          IconButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
              withContext(Dispatchers.IO) { runCatching { DeviceCopies.forget(context, job.id) } }
              busy = false
              TransferService.changed()
            }
          }) { Icon(Icons.Rounded.Close, stringResource(R.string.queue_remove)) }
        }
        TextButton(enabled = !busy, onClick = { job.enqueue(context) }) { Text(stringResource(R.string.verify_retry)) }
        HorizontalDivider()
      }
    }
  }
}
