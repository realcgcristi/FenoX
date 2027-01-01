package com.local.filemanager.ui.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Metadata(path: String, onSaved: () -> Unit = {}, readOnly: Boolean = false, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val result by produceState<Result<Photo>?>(null, path) {
    value = withContext(Dispatchers.IO) { runCatching { Photo(File(path)) } }
  }
  var editing by remember(path) { mutableStateOf(false) }
  var saving by remember(path) { mutableStateOf(false) }
  var copy by remember(path) { mutableStateOf<StorageItem?>(null) }
  var failure by remember(path) { mutableStateOf<Int?>(null) }

  val loaded = result?.getOrNull()
  if (editing && loaded != null) {
    EditMetadata(loaded, { editing = false }) {
      copy = it
      failure = null
      editing = false
      onSaved()
    }
    return
  }
  BrowserSheet(stringResource(R.string.image_metadata), onDismiss) {
    val photo = result?.getOrNull()
    val saved = copy
    if (result == null) LoadingBar(Modifier.fillMaxWidth())
    else if (photo == null) Text(stringResource(R.string.editor_read))
    else {
      val file = photo.original
      SelectionContainer {
        Column {
          Value(Icons.Rounded.Image, file.name, "${photo.type}  ·  ${photo.dimensions}  ·  ${formatSize(file.bytes)}")
          Value(Icons.Rounded.CalendarToday, photo.date, stringResource(R.string.properties_modified) + "  " + formatDate(file.modified))
          Value(Icons.Rounded.PhotoCamera, photo.camera, photo.lens, photo.settings)
          Value(Icons.Rounded.Place, photo.gps)
          Value(Icons.Rounded.Tune, photo.software)
        }
      }
      if (!readOnly && photo.editable && saved == null && !saving) {
        TextButton({ editing = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.meta_edit)) }
      }
      when {
        saving -> LoadingBar(Modifier.fillMaxWidth().padding(vertical = 12.dp))
        saved != null -> {
          Text(stringResource(R.string.editor_saved, saved.name), Modifier.padding(12.dp))
          ActionButton(
            onClick = {
              scope.launch {
                val intent = withContext(Dispatchers.IO) {
                  if (saved.matches()) FileSharing.buildShareIntent(context, listOf(File(saved.path))) else null
                }
                runCatching { context.startActivity(checkNotNull(intent)) }.onFailure { failure = R.string.share_failed }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Rounded.Share, null)
            Text(stringResource(R.string.action_share), Modifier.padding(start = 8.dp))
          }
        }
        !readOnly && photo.format != null -> ActionButton(
          onClick = {
            saving = true
            failure = null
            scope.launch {
              copy = withContext(Dispatchers.IO) {
                runCatching {
                  photo.save().also { FileRepository(context).notifyFilesChanged(listOf(it.path)) }
                }.getOrNull()
              }
              saving = false
              if (copy == null) failure = R.string.storage_failed else onSaved()
            }
          },
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text(stringResource(R.string.image_strip) + "  ·  " + photo.format) }
      }
    }
    failure?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (!LocalAqua.current) TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
      Text(stringResource(if (saving) R.string.rename_cancel else R.string.properties_close))
    }
  }
}

@Composable
private fun Value(icon: ImageVector, vararg lines: String?) {
  val text = lines.filterNotNull().filter { it.isNotBlank() }
  if (text.isEmpty()) return
  Row(
    Modifier.fillMaxWidth().crystal(RoundedCornerShape(18.dp)).padding(if (LocalAqua.current) 10.dp else 14.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    if (LocalAqua.current) Column {
      Text(text.first(), style = MaterialTheme.typography.titleSmall)
      for (detail in text.drop(1)) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else Text(text.joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
  }
  if (LocalAqua.current) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
