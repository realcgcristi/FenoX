package com.local.filemanager.ui.home

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.local.filemanager.R
import com.local.filemanager.data.ConnectedPlace
import com.local.filemanager.data.ConnectedPlaces
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.WindowPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ContentResolver.availableFolder(uri: Uri): Boolean = runCatching {
  val columns = arrayOf(Document.COLUMN_MIME_TYPE)
  query(uri, columns, null, null, null)?.use {
    it.moveToFirst() && it.getString(0) == Document.MIME_TYPE_DIR
  } == true
}.getOrDefault(false)

internal fun ContentResolver.access(uri: Uri): Int = runCatching {
  val grant = persistedUriPermissions.firstOrNull {
    it.isReadPermission && it.uri.authority == uri.authority && DocumentsContract.isTreeUri(it.uri) &&
      DocumentsContract.getTreeDocumentId(it.uri) == DocumentsContract.getTreeDocumentId(uri)
  } ?: return R.string.access_expired
  val columns = arrayOf(Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS)
  checkNotNull(query(uri, columns, null, null, null)).use {
    check(it.moveToFirst() && it.getString(0) == Document.MIME_TYPE_DIR)
    if (grant.isWritePermission && it.getInt(1) and Document.FLAG_DIR_SUPPORTS_CREATE != 0) R.string.access_write
    else R.string.connected_readonly
  }
}.getOrDefault(R.string.provider_unavailable)

internal fun ContentResolver.keepTree(tree: Uri, flags: Int) {
  require(DocumentsContract.isTreeUri(tree) && flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  val allowed = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
  try {
    takePersistableUriPermission(tree, allowed)
  } catch (_: SecurityException) {
    takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
}

private fun ContentResolver.resolve(place: ConnectedPlace, chosen: Uri? = null): ConnectedPlace? {
  val old = place.device()
  val documents = old.trail.map(DocumentsContract::getDocumentId)
  val trees = if (chosen != null) listOf(chosen) else persistedUriPermissions.filter { it.isReadPermission }
    .map { it.uri }.filter { DocumentsContract.isTreeUri(it) }
    .sortedByDescending { DocumentsContract.getTreeDocumentId(it) == old.tree }
  for (tree in trees) {
    if (tree.authority != old.folder.authority) continue
    val root = DocumentsContract.getTreeDocumentId(tree)
    val ids = if (root in documents) documents.dropWhile { it != root } else listOf(root, documents.last())
    val path = ids.map { DocumentsContract.buildDocumentUriUsingTree(tree, it) }
    if (availableFolder(path.last())) return place.copy(path = path.map { it.toString() })
  }
  return null
}

@Composable
internal fun portable(place: ConnectedPlace, open: (ConnectedPlace) -> Unit): () -> Unit {
  val context = LocalContext.current
  val resolver = context.contentResolver
  val scope = rememberCoroutineScope()
  var busy by remember(place) { mutableStateOf(false) }
  var prompt by remember(place) { mutableStateOf(false) }
  fun unavailable() = Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_LONG).show()
  fun browse(intent: Intent? = null) {
    if (busy) return
    busy = true
    scope.launch {
      val next = withContext(Dispatchers.IO) {
        runCatching {
          val selected = intent?.data
          if (selected != null) require(selected.authority == place.device().folder.authority)
          val rebound = checkNotNull(resolver.resolve(place, selected))
          if (selected != null) resolver.keepTree(selected, checkNotNull(intent).flags)
          if (rebound != place) ConnectedPlaces.save(context, rebound, expected = place)
          rebound
        }.getOrNull()
      }
      busy = false
      if (next != null) open(next) else if (intent == null) prompt = true else unavailable()
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (it.resultCode == Activity.RESULT_OK && it.data?.data != null) browse(it.data)
  }
  if (prompt) WindowPrompt({ prompt = false }, title = { Text(place.name) },
    text = { Text(stringResource(R.string.provider_unavailable) + "\n\n" + DocumentsContract.getDocumentId(place.device().folder)) },
    dismissButton = { PearlButton({ prompt = false }) { Text(stringResource(R.string.rename_cancel)) } },
    confirmButton = {
      ActionButton({
        prompt = false
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        if (Build.VERSION.SDK_INT >= 26) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, place.device().folder)
        runCatching { picker.launch(intent) }.onFailure { unavailable() }
      }) { Text(stringResource(R.string.provider_add)) }
    })
  return { browse() }
}
