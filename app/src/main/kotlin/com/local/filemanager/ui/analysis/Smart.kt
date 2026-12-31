package com.local.filemanager.ui.analysis

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.SmartFolder
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.util.UUID

internal val LocalSmart = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun Smart(query: Query, current: SmartFolder?, done: (SmartFolder?) -> Unit) {
  val settings = SettingsStore.get(LocalContext.current)
  var open by rememberSaveable { mutableStateOf(false) }
  var remove by rememberSaveable { mutableStateOf(false) }
  val label = stringResource(R.string.smart_save)
  val valid = query.active && !query.invalid && query.text.length <= 4096
  IconButton(onClick = { open = true }, enabled = valid || current != null) {
    Icon(Icons.Outlined.FolderSpecial, label)
  }
  if (!open) return
  val details = summary(query)
  var title by rememberSaveable { mutableStateOf(current?.title ?: details.take(60)) }
  val name = title.trim()
  val folders by settings.folders.collectAsStateWithLifecycle()
  val exists = folders.any { it.id != current?.id && name.equals(it.title, true) }
  fun close() { open = false; remove = false }
  AlertDialog(
    onDismissRequest = ::close,
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(if (remove) stringResource(R.string.smart_remove) else label) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (remove) {
          Text(current?.title.orEmpty())
          Text(stringResource(R.string.smart_keep))
        } else {
          OutlinedTextField(
            title, { if (it.length <= 80) title = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.batch_name)) }, isError = exists,
            supportingText = if (exists) ({ Text(stringResource(R.string.rename_error_exists, name)) }) else null,
          )
          Text(details, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
          Text(stringResource(R.string.smart_note))
          if (current != null) TextButton(onClick = { remove = true }) { Text(stringResource(R.string.smart_remove)) }
        }
      }
    },
    confirmButton = {
      if (remove && current != null) ActionButton({
        settings.folder(current, remove = true)
        close()
        done(null)
      }) { Text(stringResource(R.string.smart_remove)) }
      else ActionButton({
        val folder = SmartFolder(current?.id ?: UUID.randomUUID().toString(), name, query.json().toString())
        settings.folder(folder)
        close()
        done(folder)
      }, enabled = name.isNotEmpty() && !exists && valid) { Text(stringResource(R.string.editor_save)) }
    },
    dismissButton = { TextButton(::close) { Text(stringResource(R.string.delete_cancel)) } },
  )
}
