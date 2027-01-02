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

internal class Siblings(
  val path: String, val left: FileEntry?, val right: FileEntry?, val state: Int,
  private val leftVersion: String?, private val rightVersion: String?,
) {
  fun source(first: Boolean): FileEntry? = when (state) {
    R.string.folder_changed, R.string.folder_added, R.string.folder_lost -> if (first) left else right
    else -> null
  }

  fun current(root: File, first: File, second: File): Boolean {
    fun valid(base: File, stamp: String?): Boolean {
      val file = File(base, path)
      return if (stamp == null) !file.exists() else file.ordinary(root) && file.isFile && file.canRead() && version(file) == stamp
    }
    return valid(first, leftVersion) && valid(second, rightVersion)
  }
}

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
    val av = a?.let(::version)
    val bv = b?.let(::version)
    val state = when {
      a != null && (av == null || !a.isFile || !a.canRead()) -> R.string.folder_unchecked
      b != null && (bv == null || !b.isFile || !b.canRead()) -> R.string.folder_unchecked
      a == null -> if (File(first, path).exists()) R.string.folder_unchecked else R.string.folder_added
      b == null -> if (File(second, path).exists()) R.string.folder_unchecked else R.string.folder_lost
      else -> {
        val same = if (a.length() == b.length()) compareBytes(a, b, a.length()) else false
        when {
          same == null || av != version(a) || bv != version(b) -> R.string.folder_unchecked
          same -> R.string.batch_unchanged
          else -> R.string.folder_changed
        }
      }
    }
    Siblings(path, a?.info(), b?.info(), state, av, bv)
  }
}

@Composable
internal fun Folders(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val reveal = LocalReveal.current
  var result by remember { mutableStateOf<List<Siblings>?>(null) }
  var filter by remember { mutableStateOf<Int?>(null) }
  var shelf by remember { mutableStateOf<List<String>?>(null) }
  var pair by remember { mutableStateOf<List<FileEntry>?>(null) }
  val first = File(entries[0].path)
  val second = File(entries[1].path)
  @Composable
  fun label(state: Int) = when (state) {
    R.string.folder_lost -> stringResource(R.string.only_in, first.name)
    R.string.folder_added -> stringResource(R.string.only_in, second.name)
    else -> stringResource(state)
  }
  shelf?.let { paths ->
    Shelf(paths, reveal, close)
    return
  }
  pair?.let { files ->
    CompareFiles(files) { pair = null }
    return
  }
  Workshop(R.string.side_compare, close) { work ->
    val all = result
    val rows = remember(all, filter) {
      all?.filter { if (filter == null) it.state != R.string.batch_unchanged else it.state == filter }.orEmpty()
    }
    if (all != null) {
      val counts = remember(all) { all.groupingBy { it.state }.eachCount() }
      FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (state in listOf(R.string.folder_lost, R.string.folder_added, R.string.folder_changed,
          R.string.folder_unchecked, R.string.batch_unchanged)) {
          val count = counts[state] ?: continue
          ScopeButton(filter == state, { filter = if (filter == state) null else state },
            { Text(label(state) + " · " + count) })
        }
      }
      Detail("${rows.size} / ${all.size}")
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      entries.forEachIndexed { index, file ->
        val count = remember(rows, index) { rows.count { it.source(index == 0) != null } }
        Column(Modifier.weight(1f)) {
          Text(file.name, style = MaterialTheme.typography.titleSmall)
          if (count > 0) {
            val size = remember(rows, index) { rows.sumOf { it.source(index == 0)?.sizeBytes ?: 0L } }
            Detail(Formatter.formatShortFileSize(context, size))
          }
          if (SettingsStore.get(context).recording && count > 0) {
            BorderButton({
              work.run({
                rows.mapNotNull { match ->
                  currentCoroutineContext().ensureActive()
                  val source = match.source(index == 0) ?: return@mapNotNull null
                  check(match.current(repo.root, first, second))
                  source.path
                }
              }) { shelf = it }
            }, Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
              Text(stringResource(R.string.shelf_add) + " · " + file.name + " ($count)")
            }
          }
        }
      }
    }
    if (all == null) {
      Detail(stringResource(R.string.twins_hint))
      Run(R.string.side_compare) {
        work.run({ differences(repo.root, first, second) { work.status = it } }) { result = it }
      }
    } else {
      if (rows.isEmpty()) Detail(stringResource(R.string.batch_unchanged))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
        items(rows, key = { it.path }) { match ->
          val files = listOfNotNull(match.left, match.right)
          val compare = match.state != R.string.folder_unchecked && comparableFiles(files)
          Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(label(match.state), style = MaterialTheme.typography.labelMedium,
              color = if (match.state == R.string.batch_unchanged) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              for (entry in listOf(match.left, match.right)) {
                if (entry == null) Spacer(Modifier.weight(1f))
                else Text(match.path + "\n" + Formatter.formatShortFileSize(context, entry.sizeBytes) + " · " + formatDate(entry.lastModified),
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

@Composable
internal fun Affected(source: File, target: File? = null, close: () -> Unit, complete: () -> Unit = {}) {
  val context = LocalContext.current
  var folder by remember { mutableStateOf(source.parentFile!!) }
  var destination by remember { mutableStateOf(target) }
  var choose by remember { mutableStateOf<Int?>(null) }
  var preview by remember(folder, destination) { mutableStateOf<FolderMove?>(null) }
  var selected by remember(preview) { mutableStateOf(emptySet<File>()) }
  var saved by remember { mutableStateOf<List<Undo.Action>?>(null) }
  val to = destination
  val plan = preview
  val records = saved
  val done = { if (records != null) complete(); close() }
  Workshop(R.string.affected_links, done) { work ->
    Detail(source.path + (to?.let { "\n→ " + it.path } ?: ""))
    if (records != null) {
      Run(R.string.editor_undo) {
        work.run({
          for (record in records) check(Undo.restore(context, record) == record.changes.size)
        }) { close() }
      }
      SheetDone(done)
    } else if (plan == null || to == null) {
      PearlButton({ choose = 1 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.storage_scope) + " · " + folderLabel(folder)) }
      if (target == null) PearlButton({ choose = 2 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.move_here)) }
      Run(R.string.sync_preview, to != null) {
        work.run({ inspectMove(context, source, checkNotNull(to), folder) { work.status = it } }) { preview = it }
      }
      choose?.let { mode ->
        Destination(source.parent!!, { choose = null }, source = true) { path ->
          choose = null
          if (mode == 1) folder = File(path) else destination = File(path, source.name)
        }
      }
    } else {
      val project = plan.edits
      val skipped = project.skipped + project.rows.sumOf { it.missing }
      if (skipped > 0) Detail(stringResource(R.string.setup_skipped, skipped))
      Detail(stringResource(R.string.references) + " · " + (plan.links.size + project.rows.count { it.count > 0 }))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 308.dp)) {
        items(plan.links) { (key, path) ->
          val label = when {
            key.startsWith("space/") -> stringResource(R.string.workspaces) + " · " + key.substringAfter('/').substringAfter('/').substringBefore('/')
            key == "bookmarks" -> stringResource(R.string.bookmarks)
            else -> stringResource(R.string.shortcuts)
          }
          Text(label, style = MaterialTheme.typography.titleSmall)
          Detail(path + "\n→ " + to.path + path.removePrefix(source.path))
        }
        items(project.rows.filter { it.count > 0 }, { it.file.path }) { patch ->
          val checked = patch.file in selected
          Row(Modifier.fillMaxWidth().clickable { selected = if (checked) selected - patch.file else selected + patch.file }
            .padding(vertical = 8.dp)) {
            androidx.compose.material3.Checkbox(checked, null)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
              Text(patch.file.relativeTo(folder).path, style = MaterialTheme.typography.titleSmall)
              Detail(patch.samples.joinToString("\n"))
            }
          }
        }
      }
      Run(R.string.move_here) { work.run({ plan.move(context, selected) { work.status = it } }) { saved = it } }
    }
  }
}
