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

internal class Siblings(val path: String, val left: FileEntry?, val right: FileEntry?, val state: Int)

internal suspend fun differences(root: File, first: File, second: File, status: (String) -> Unit): List<Siblings> {
  suspend fun index(folder: File) = visibleFiles(root, folder, status).associateBy { it.relativeTo(folder).path }
  val left = index(first)
  val right = index(second)
  fun File.info() = FileEntry(name, path, false, length(), lastModified())
  return (left.keys + right.keys).sorted().mapIndexed { i, path ->
    currentCoroutineContext().ensureActive()
    if (i % 16 == 0) status(path)
    val a = left[path]
    val b = right[path]
    val state = when {
      a == null -> R.string.folder_added
      b == null -> R.string.folder_lost
      !a.canRead() || !b.canRead() -> R.string.folder_unchecked
      else -> {
        val av = version(a)
        val bv = version(b)
        val same = a.length() == b.length() && sameBytes(a, b, a.length())
        when {
          av == null || bv == null || av != version(a) || bv != version(b) -> R.string.folder_unchecked
          same -> R.string.batch_unchanged
          else -> R.string.folder_changed
        }
      }
    }
    Siblings(path, a?.info(), b?.info(), state)
  }
}

@Composable
internal fun Folders(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val reveal = LocalReveal.current
  var result by remember { mutableStateOf<List<Siblings>?>(null) }
  var showSame by remember { mutableStateOf(false) }
  var pair by remember { mutableStateOf<List<FileEntry>?>(null) }
  pair?.let { files ->
    CompareFiles(files) { pair = null }
    return
  }
  Workshop(R.string.side_compare, close) { work ->
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      for (file in entries) Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    }
    val all = result
    if (all == null) {
      Detail(stringResource(R.string.twins_hint))
      Run(R.string.side_compare) {
        work.run({ differences(repo.root, File(entries[0].path), File(entries[1].path)) { work.status = it } }) { result = it }
      }
    } else {
      val rows = remember(all, showSame) { if (showSame) all else all.filter { it.state != R.string.batch_unchanged } }
      Detail("${rows.size} / ${all.size}")
      Choice(R.string.batch_unchanged, showSame) { showSame = it }
      if (rows.isEmpty()) Detail(stringResource(R.string.batch_unchanged))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
        items(rows, key = { it.path }) { match ->
          val files = listOfNotNull(match.left, match.right)
          val compare = comparableFiles(files)
          Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(stringResource(match.state), style = MaterialTheme.typography.labelMedium,
              color = if (match.state == R.string.batch_unchanged) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              for (entry in listOf(match.left, match.right)) {
                if (entry == null) Spacer(Modifier.weight(1f))
                else Text(match.path + "\n" + Formatter.formatShortFileSize(context, entry.sizeBytes),
                  Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = compare || reveal != null) {
                    if (compare) pair = files else { close(); reveal?.invoke(entry.path) }
                  }.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
              }
            }
          }
        }
      }
    }
  }
}
