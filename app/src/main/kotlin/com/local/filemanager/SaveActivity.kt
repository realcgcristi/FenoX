package com.local.filemanager

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.Attachment
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.Choice
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.folderLabel
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun valid(name: String) = FileOperations.isValidName(name) &&
  !name.equals(".FenoXTrash", true) && name.none { it.isISOControl() || it in '\u202a'..'\u202e' }

internal fun FenoXActivity.attachment(uri: Uri, index: Int = 1): Attachment {
  require(uri.scheme == "content" && !uri.authority.isNullOrEmpty())
  require(uri.authority?.substringAfterLast('@') != "$packageName.fileprovider")
  val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
  val metadata = runCatching {
    contentResolver.query(uri, fields, null, null, null)?.use { cursor ->
      if (!cursor.moveToFirst()) return@use null
      val name = cursor.getColumnIndex(fields[0]).takeIf { it >= 0 }?.let(cursor::getString)
      val size = cursor.getColumnIndex(fields[1]).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
      name to size
    }
  }.getOrNull()
  val name = metadata?.first?.takeIf(::valid) ?: run {
    val type = runCatching { contentResolver.getType(uri) }.getOrNull()
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "bin"
    "FenoX-$index.$extension"
  }
  return Attachment(name, uri, metadata?.second?.takeIf { it >= 0 })
}

class SaveActivity : FenoXActivity() {
  private fun attachments(): List<Attachment> {
    val streams = when (intent.action) {
      Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
      Intent.ACTION_SEND_MULTIPLE ->
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
      else -> error("unsupported action")
    }.ifEmpty {
      intent.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.orEmpty()
    }
    if (streams.isNotEmpty()) return streams.distinct().mapIndexed { i, uri -> attachment(uri, i + 1) }
    val text = requireNotNull(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)).toString()
    require(text.isNotEmpty())
    return listOf(Attachment(getString(R.string.share_text), null, text.toByteArray().size.toLong(), text))
  }

  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content(settings: SettingsStore) {
    val repo = remember { FileRepository(applicationContext) }
    var access by remember { mutableStateOf(repo.hasStorageAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = repo.hasStorageAccess() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      access = repo.hasStorageAccess()
    }
    val files by produceState<List<Attachment>?>(null) {
      value = withContext(Dispatchers.IO) { runCatching { attachments() }.getOrDefault(emptyList()) }
    }
    var path by rememberSaveable { mutableStateOf(File(repo.root, Environment.DIRECTORY_DOWNLOADS).path) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val note = remember(files) {
      if (files?.firstOrNull()?.uri == null) null else runCatching {
        (intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: intent.clipData?.let { clip ->
          (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).text }
        })?.toString()?.takeIf { it.isNotBlank() }
      }.getOrNull()
    }
    var include by rememberSaveable { mutableStateOf(false) }
    if (picking) Destination(path, { picking = false }, incoming = true) {
      path = it
      picking = false
    }
    Scaffold(topBar = {
      CompactBar(
        title = { Text(stringResource(R.string.save_to_fenox)) },
        navigationIcon = {
          IconButton(onClick = ::finish) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
        },
        actions = {},
      )
    }) { padding ->
      Column(
        Modifier.padding(padding).imePadding().fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        val batch = files
        if (batch == null) {
          CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
          return@Column
        }
        if (batch.isEmpty()) {
          Text(stringResource(R.string.share_error))
          return@Column
        }
        var name by rememberSaveable { mutableStateOf(batch.first().name) }
        LazyColumn(
          Modifier.weight(1f, fill = false),
          verticalArrangement = Arrangement.spacedBy(12.dp),
          contentPadding = PaddingValues(vertical = 4.dp),
        ) {
          if (batch.size == 1) item {
            OutlinedTextField(
              name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
              isError = !valid(name), label = { Text(stringResource(R.string.rename_label)) },
              leadingIcon = { FileRowIcon(Modifier.size(24.dp), fileKindFor(name)) },
              supportingText = {
                if (!valid(name)) Text(stringResource(R.string.rename_error_invalid))
                else batch.first().bytes?.let { Text(formatSize(it)) }
              },
            )
            batch.first().text?.let {
              Text(it, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
          }
          item {
            OutlinedButton(
              onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).crystal(), enabled = access,
            ) {
              Icon(Icons.Rounded.FolderOpen, null)
              Spacer(Modifier.width(10.dp))
              Text(folderLabel(File(path)), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
          item {
            Text(stringResource(if (failed) R.string.share_error else R.string.share_note),
              style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          if (note != null) item {
            Choice(R.string.share_caption, include) { include = it }
            Text(note, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
          }
          if (batch.size > 1) items(batch) { item ->
            ListItem(
              modifier = Modifier.crystal(MaterialTheme.shapes.large),
              leadingContent = { FileRowIcon(Modifier.size(28.dp), fileKindFor(item.name)) },
              headlineContent = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
              trailingContent = { item.bytes?.let { Text(formatSize(it)) } },
            )
          }
        }
        ActionButton(onClick = {
          if (!access) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              val permission = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
              runCatching { startActivity(permission) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }.onFailure { failed = true }
              }
            } else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
          } else {
            val incoming = if (batch.size == 1) mutableListOf(batch.first().copy(name = name)) else batch.toMutableList()
            if (include && note != null) {
              incoming += Attachment(getString(R.string.share_text), null, note.toByteArray().size.toLong(), note)
            }
            val selection = FileClipboardState(ClipboardMode.Copy, incoming.map { it.name })
            if (TransferService.enqueue(this@SaveActivity, selection, File(path), incoming = incoming)) {
              setResult(RESULT_OK)
              finish()
            } else failed = true
          }
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = valid(name)) {
          Text(stringResource(if (access) R.string.editor_save else R.string.permission_grant))
        }
      }
    }
  }
}
