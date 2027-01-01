package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import android.text.format.Formatter
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.viewer.CompareFiles
import com.local.filemanager.ui.viewer.comparableFiles

@Composable
internal fun References(file: File, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val reveal = LocalReveal.current
  var folder by remember { mutableStateOf(file.parent.orEmpty()) }
  var name by remember { mutableStateOf(file.name) }
  var preview by remember(folder, name) { mutableStateOf<Redirect?>(null) }
  Workshop(R.string.references, close) { work ->
    val plan = preview
    val project = plan?.project
    val rename = name.trim() != file.name
    ShortField(R.string.properties_path, folder) { folder = it }
    ShortField(R.string.rename_label, name) { name = it }
    if (plan == null || project == null) {
      Detail(stringResource(R.string.project_help))
      Run(R.string.sync_preview, FileOperations.isValidName(name.trim()) && folder.isNotBlank()) {
        work.run({ references(repo.root, File(folder).canonicalFile, file, name.trim()) { work.status = it } }) { preview = it }
      }
    } else {
      if (project.skipped > 0) Detail(stringResource(R.string.setup_skipped, project.skipped))
      if (project.rows.isEmpty()) Detail(stringResource(R.string.no_search_results, file.name))
      else {
        Detail(stringResource(R.string.references) + " · " + project.rows.size)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 238.dp)) {
          items(project.rows, { it.file.path }) { patch ->
            Column(Modifier.fillMaxWidth().clickable(enabled = reveal != null) { close(); reveal?.invoke(patch.file.path) }
              .padding(vertical = 8.dp)) {
              Text(patch.file.relativeTo(project.folder).path, style = MaterialTheme.typography.titleSmall)
              Detail(patch.samples.joinToString("\n"))
            }
          }
        }
        if (rename) Run(R.string.project_save) {
          work.run({ plan.commit(context) { work.status = it } }) { close() }
        }
      }
    }
  }
}
