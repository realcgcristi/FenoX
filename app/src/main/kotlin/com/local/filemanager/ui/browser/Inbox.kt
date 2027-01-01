package com.local.filemanager.ui.browser

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Paste
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

private data class InboxItem(val item: FileEntry, val stamp: String, val rule: Rule?)

@Composable
internal fun Inbox(close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val prefs = remember { app.getSharedPreferences("download_review", Context.MODE_PRIVATE) }
  val dir = remember { File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_DOWNLOADS) }
  var selected by remember { mutableStateOf(emptySet<String>()) }
  var entries by remember { mutableStateOf<List<InboxItem>?>(null) }
  var copies by remember { mutableStateOf<Map<String, String>?>(null) }
  val reveal = LocalReveal.current
  var elsewhere by remember { mutableStateOf(false) }
  var incomplete by remember { mutableStateOf(false) }
  var history by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var undo by remember { mutableStateOf(emptyList<InboxItem>()) }
  var destination by remember { mutableStateOf(false) }
  var revision by remember { mutableIntStateOf(0) }
  val scope = rememberCoroutineScope()
  if (!store.recording) { LaunchedEffect(Unit) { close() }; return }
  LaunchedEffect(revision, elsewhere) {
    entries = null
    selected = emptySet()
    copies = null
    failed = false
    try {
      val (pending, items) = withContext(Dispatchers.IO) {
        val repo = FileRepository(app)
        val rules = sortingRules(store)
        val reviewed = prefs.all
        val files = repo.listDirectory(dir.path).filterNot { it.isDirectory }
        val ordered = repo.arrivals(dir.path, files)
        val now = System.currentTimeMillis()
        val known = mutableSetOf<String>()
        val pending = ordered.mapNotNull { item ->
          ensureActive()
          val file = File(item.path)
          val stamp = version(file) ?: return@mapNotNull null
          if (reviewed[item.name] == stamp) { known.add(item.name); return@mapNotNull null }
          InboxItem(item, stamp, rules.firstOrNull { it.accepts(file, now) })
        }
        val stale = reviewed.keys - known
        if (stale.isNotEmpty()) prefs.edit().also { stale.forEach(it::remove) }.apply()
        pending to files
      }
      entries = pending
      copies = withContext(Dispatchers.IO) {
        val sizes = pending.mapTo(hashSetOf()) { it.item.sizeBytes }
        val pendingPaths = pending.mapTo(hashSetOf()) { it.item.path }
        val candidates = if (elsewhere && pending.isNotEmpty()) {
          val snapshot = scan(FileRepository(app).root, false, { AnalysisCategory.Others }) {}
          withContext(Dispatchers.Main) { incomplete = snapshot.second }
          snapshot.first.filter { !it.folder && it.bytes in sizes && it.parent != dir.path }
        } else emptyList()
        val batch = candidates + items.mapNotNull { row ->
          if (row.sizeBytes !in sizes || row.sizeBytes <= 0L) return@mapNotNull null
          val stat = tagged(row.path) ?: return@mapNotNull null
          StorageItem(dir.path, row.name, AnalysisCategory.Others, stat)
        }
        val groups = duplicates(batch, { TransferService.inUse(it) }) { _, _ -> }.first
        buildMap {
          for (group in groups) {
            val keep = group.files.firstOrNull { it.path !in pendingPaths } ?: group.keep
            for (entry in group.files) if (entry !== keep && entry.path in pendingPaths && identical(entry, keep)) {
              put(entry.path, keep.path)
            }
          }
        }
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  val picks = remember(entries, selected) { entries.orEmpty().filter { it.item.path in selected } }
  fun act(target: File?) {
    if (picks.isEmpty()) return
    scope.launch {
      val valid = withContext(Dispatchers.IO) {
        picks.all { version(File(it.item.path)) == it.stamp && !TransferService.inUse(it.item.path) } &&
          (target == null || target != dir && runCatching { target.available(FileRepository(app).root) }.getOrDefault(false))
      }
      if (!valid || !store.recording) { failed = true; return@launch }
      if (target == null) {
        val editor = prefs.edit()
        for (row in picks) editor.putString(row.item.name, row.stamp)
        editor.apply()
        undo = picks
        selected = emptySet()
        entries = entries.orEmpty() - picks.toSet()
      } else {
        val batch = FileClipboardState(ClipboardMode.Cut, picks.map { it.item.path })
        if (Paste.request(app, batch, target) != null) close() else failed = true
      }
    }
  }
  if (destination) {
    Destination(dir.parent.orEmpty(), { destination = false }, FileClipboardState(ClipboardMode.Cut, selected.toList())) {
      destination = false
      act(File(it))
    }
    return
  }
  if (history) { UndoHistory(false) { history = false; revision++ }; return }
  BrowserSheet(stringResource(R.string.download_inbox), close) {
    val rows = entries
    if (failed) Detail(stringResource(R.string.storage_failed))
    if (copies == null && !failed) LoadingBar(Modifier.fillMaxWidth())
    if (elsewhere && incomplete) Detail(stringResource(R.string.folder_partial))
    if (!rows.isNullOrEmpty()) ScopeButton(elsewhere, { elsewhere = !elsewhere },
      label = { Text(stringResource(R.string.already_filed)) })
    if (undo.isNotEmpty()) {
      PearlButton({
        val editor = prefs.edit()
        undo.forEach { editor.remove(it.item.name) }
        editor.apply()
        undo = emptyList()
        revision++
      }) { Text(stringResource(R.string.editor_undo) + " · " + undo.size) }
    }
    if (rows != null && rows.isEmpty()) Detail(stringResource(R.string.review_finish))
    else if (!rows.isNullOrEmpty()) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.selected_count, picks.size) + " / " + rows.size, Modifier.weight(1f))
        ToolButton({ selected = if (selected.isEmpty()) rows.mapTo(mutableSetOf()) { it.item.path } else emptySet() }) {
          Icon(Icons.Rounded.SelectAll, stringResource(if (selected.isEmpty()) R.string.select_all else R.string.archive_none))
        }
      }
      val groups = remember(rows) { rows.groupBy { it.item.source } }
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
        groups.forEach { (source, items) ->
          if (source != null) item { Detail(source) }
          items(items, key = { it.item.path }) { row ->
            val file = row.item
            val checked = file.path in selected
            fun toggle() { selected = if (checked) selected - file.path else selected + file.path }
            Row(Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically) {
              Thumbnail(file, Modifier.size(40.dp))
              Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(file.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Text(listOfNotNull(file.received?.let { formatDate(it) }, formatSize(file.sizeBytes), row.rule?.name)
                  .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                copies?.get(file.path)?.let { match ->
                  Text(stringResource(R.string.storage_duplicates) + " · " + stringResource(R.string.review_keep) +
                    " " + match.removePrefix(dir.parent.orEmpty() + "/"),
                    Modifier.clickable(enabled = reveal != null) { close(); reveal?.invoke(match) }.padding(vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
              }
              AquaCheck(checked, { toggle() })
            }
          }
        }
      }
      val rule = picks.map { it.rule }.distinct().singleOrNull()
      if (rule != null) BorderButton({ act(rule.folder) }, Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.transfer_move_to) + " " + rule.folder.path.removePrefix(dir.parent.orEmpty()))
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton({ act(null) }, enabled = selected.isNotEmpty()) { Text(stringResource(R.string.review_keep)) }
        BorderButton({ destination = true }, enabled = selected.isNotEmpty()) { Text(stringResource(R.string.transfer_move_to)) }
        PearlButton(close) { Text(stringResource(R.string.paste_skip)) }
      }
    }
    Option(R.string.undo_history, Icons.Rounded.History) { history = true }
  }
}
