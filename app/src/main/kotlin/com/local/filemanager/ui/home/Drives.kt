package com.local.filemanager.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Drive(
  val volume: StorageVolume, val title: String, val free: Long?, val readOnly: Boolean, val folder: Uri?,
)

private fun Uri.belongs(uuid: String?): Boolean =
  authority == "com.android.externalstorage.documents" && DocumentsContract.isTreeUri(this) &&
    uuid != null && DocumentsContract.getTreeDocumentId(this).substringBefore(':').equals(uuid, true)

private fun Context.drives(): List<Drive> {
  val manager = getSystemService(StorageManager::class.java) ?: return emptyList()
  val volumes = manager.storageVolumes
  val grants = contentResolver.persistedUriPermissions.filter { it.isReadPermission }.sortedByDescending { it.persistedTime }
  return volumes.mapNotNull { volume ->
    if (volume.isPrimary || !volume.isRemovable) return@mapNotNull null
    val readOnly = volume.state == Environment.MEDIA_MOUNTED_READ_ONLY
    if (!readOnly && volume.state != Environment.MEDIA_MOUNTED) return@mapNotNull null
    val directory = if (Build.VERSION.SDK_INT >= 30) volume.directory
    else volume.uuid?.let { id ->
      getExternalFilesDirs(null).firstOrNull { it != null && manager.getStorageVolume(it)?.uuid.equals(id, true) }
    }
    val free = directory?.takeIf { it.totalSpace > 0 }?.usableSpace
    val tree = grants.firstOrNull { grant ->
      val uri = grant.uri
      uri.belongs(volume.uuid) && contentResolver.availableFolder(
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)))
    }?.uri
    Drive(volume, volume.getDescription(this), free, readOnly, tree)
  }
}

internal class Volume(val title: String, val detail: String, val open: () -> Unit, val choose: (() -> Unit)?)

@Composable
internal fun volumes(open: (String) -> Unit): List<Volume> {
  val context = LocalContext.current
  val resolver = context.contentResolver
  var revision by remember { mutableIntStateOf(0) }
  val drives by produceState(emptyList<Drive>(), revision) {
    value = withContext(Dispatchers.IO) { runCatching { context.drives() }.getOrDefault(emptyList()) }
  }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  DisposableEffect(context) {
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) { revision++ }
    }
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_MEDIA_MOUNTED)
      addAction(Intent.ACTION_MEDIA_UNMOUNTED)
      addAction(Intent.ACTION_MEDIA_EJECT)
      addAction(Intent.ACTION_MEDIA_REMOVED)
      addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
      addDataScheme("file")
    }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    onDispose { context.unregisterReceiver(receiver) }
  }
  var wanted by rememberSaveable { mutableStateOf<String?>(null) }
  fun unavailable() {
    Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_SHORT).show()
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val intent = result.data ?: return@rememberLauncherForActivityResult
    val tree = intent.data ?: return@rememberLauncherForActivityResult
    if (result.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
    runCatching {
      check(wanted == null || tree.belongs(wanted))
      check(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
      resolver.keepTree(tree, intent.flags)
      revision++
      open(tree.toString())
    }.onFailure { unavailable() }
  }
  return drives.map { drive ->
    fun connect() {
      wanted = drive.volume.uuid
      val intent = if (Build.VERSION.SDK_INT >= 29) drive.volume.createOpenDocumentTreeIntent()
        else Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
      runCatching { picker.launch(intent) }.onFailure { unavailable() }
    }
    val tree = drive.folder
    val folder = tree?.let { DocumentsContract.getTreeDocumentId(it).substringAfter(':').trim('/') }
    val detail = listOfNotNull(
      folder?.takeIf { it.isNotBlank() },
      drive.free?.let { stringResource(R.string.analysis_free_space, formatSize(it)) },
      if (drive.readOnly) stringResource(R.string.drive_read_only) else null,
    ).joinToString(" · ")
    Volume(drive.title, detail.ifBlank { stringResource(R.string.drive_access) },
      { if (tree == null) connect() else open(tree.toString()) }, if (tree != null) ::connect else null)
  }
}

@Composable
internal fun Drives(open: (String) -> Unit) {
  for (drive in volumes(open)) {
    if (LocalAqua.current) {
      Row(Modifier.fillMaxWidth().clickable(onClick = drive.open)
        .heightIn(min = 52.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AquaIcon("drive", Modifier.size(40.dp))
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).weight(1f)) {
          Text(drive.title, style = MaterialTheme.typography.labelLarge)
          Text(drive.detail,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (drive.choose != null) AquaTool(R.string.choose_destination, drive.choose) { Icon(Icons.Rounded.FolderOpen, null) }
      }
      continue
    }
    if (com.local.filemanager.ui.theme.LocalAero.current) {
      Removable(drive.title, drive.detail, drive.open, drive.choose)
      continue
    }
    val shape = RoundedCornerShape(if (com.local.filemanager.ui.theme.LocalMetro.current) 0.dp else 22.dp)
    Surface(
      onClick = drive.open,
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp).crystal(shape),
      shape = shape, color = MaterialTheme.colorScheme.surfaceContainer.panel(),
    ) {
      Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.SdStorage, null)
        Column(Modifier.weight(1f)) {
          Text(drive.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(drive.detail, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
        if (drive.choose != null) IconButton(onClick = drive.choose, modifier = Modifier.crystal()) {
          Icon(Icons.Rounded.FolderOpen, stringResource(R.string.choose_destination))
        } else ChevronRightGlyph(Modifier.padding(end = 8.dp))
      }
    }
  }
}
