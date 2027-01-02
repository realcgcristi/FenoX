package com.local.filemanager.ui.browser

import android.content.Context
import android.os.Environment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.util.Calendar
import java.util.UUID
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

internal data class InboxBatch(val source: String?, val items: List<FileEntry>, val later: Boolean, val outside: Boolean)

private val downloads get() = File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_DOWNLOADS)
private var inboxRevision by mutableIntStateOf(0)
private data class InboxItem(
  val item: FileEntry, val stamp: String, val rule: Rule?, val deferred: String?, val delivery: Delivery?,
) {
  val key get() = delivery?.key ?: item.name
  val until get() = deferred?.substringAfter(':')?.substringBefore(':')?.toLongOrNull()
}
private data class Change(val row: InboxItem, val value: String?)

private fun tomorrow() = Calendar.getInstance().apply {
  add(Calendar.DAY_OF_MONTH, 1)
  set(Calendar.HOUR_OF_DAY, 0)
  set(Calendar.MINUTE, 0)
  set(Calendar.SECOND, 0)
  set(Calendar.MILLISECOND, 0)
}.timeInMillis

private suspend fun arrivals(
  app: Context, visit: String? = null, visiting: (FileEntry, Boolean) -> Boolean = { _, _ -> true },
): Pair<List<InboxItem>, List<FileEntry>> {
  val job = currentCoroutineContext()
  val store = SettingsStore.get(app)
  val repo = FileRepository(app)
  val prefs = app.getSharedPreferences("download_review", Context.MODE_PRIVATE)
  val dir = downloads
  check(store.recording && repo.hasStorageAccess())
  val listed = !store.omitted(dir.path) && dir.isDirectory
  val files = if (listed) repo.listDirectory(dir.path).filterNot { it.isDirectory || store.omitted(it.path) } else emptyList()
  val receipts = store.deliveries.entries.value.associateBy { it.path }
  val added = receipts.values.mapNotNull { receipt ->
    job.ensureActive()
    val file = File(receipt.path)
    if (file.parentFile == dir || store.omitted(file.path)) return@mapNotNull null
    tagged(file.path)?.entry(file.name, file.path)
  }
  val listedFiles = if (files.isEmpty()) emptyList() else repo.arrivals(dir.path, files)
  val rules = sortingRules(store)
  val reviewed = prefs.all
  val now = System.currentTimeMillis()
  val known = mutableSetOf<String>()
  val pending = (if (added.isEmpty()) listedFiles else listedFiles + added).mapNotNull { entry ->
    job.ensureActive()
    val file = File(entry.path)
    val outside = file.parentFile != dir
    val stamp = version(file) ?: return@mapNotNull null
    val receipt = receipts[entry.path]?.takeIf { it.stamp == stamp }
    if (outside && receipt == null) return@mapNotNull null
    val item = if (receipt == null) entry else {
      val origin = app.getString(if (receipt.incoming) R.string.paste_incoming else R.string.editor_copy)
      val place = app.getString(if (outside) R.string.app_name else R.string.cat_downloads)
      entry.copy(received = receipt.time, source = "$origin · $place")
    }
    val delivery = receipt?.takeIf { outside }
    val key = delivery?.key ?: item.name
    val value = reviewed[key] as? String
    if (value == stamp) { known += key; return@mapNotNull null }
    val deferred = value?.takeIf {
      val parts = it.split(':', limit = 3)
      parts.size == 3 && parts[0] == "later" && parts[2] == stamp &&
        (parts[1].toLongOrNull()?.let { time -> time > now } ?: (visit == null || !visiting(item, outside) || parts[1] == visit))
    }
    if (deferred != null) known += key
    val rule = if (outside) null else rules.firstOrNull { it.accepts(file, now) }
    InboxItem(item, stamp, rule, deferred, delivery)
  }
  if (visit != null && store.recording) {
    val stale = (reviewed.keys - known).filter { it.startsWith('/') || listed && !store.omitted(dir.path) }
    if (stale.isNotEmpty()) withContext(Dispatchers.Main) {
      if (store.recording) {
        val current = prefs.all
        val editor = prefs.edit()
        for (key in stale) if (current[key] == reviewed[key]) editor.remove(key)
        editor.apply()
        inboxRevision++
      }
    }
  }
  val sorted = if (receipts.isEmpty()) pending else pending.sortedWith(
    compareByDescending<InboxItem> { it.item.received }.thenByDescending { it.item.lastModified })
  return sorted to files
}

private suspend fun wake(items: List<InboxItem>) {
  val time = items.mapNotNull { it.until }.minOrNull() ?: return
  delay((time - System.currentTimeMillis()).coerceAtLeast(1L))
  inboxRevision++
}

@Composable
internal fun inbox(visible: Boolean = true): List<InboxBatch>? {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val paused by store.paused.collectAsState()
  if (!visible || paused || !store.recording) return emptyList()
  val omissions by store.omissions.collectAsState()
  val changes by TransferService.revision.collectAsState()
  var revision by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  val deliveries by store.deliveries.entries.collectAsState()
  var batches by remember(omissions, deliveries) { mutableStateOf<List<InboxBatch>?>(null) }
  LaunchedEffect(omissions, deliveries, changes, revision, inboxRevision) {
    try {
      val pending = withContext(Dispatchers.IO) { arrivals(app).first }
      batches = if (store.recording) pending.groupBy { Triple(it.item.source, it.deferred != null, it.delivery != null) }
        .map { (key, rows) -> InboxBatch(key.first, rows.map { it.item }, key.second, key.third) }
        .sortedBy { it.later } else emptyList()
      wake(pending)
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { batches = null }
  }
  return batches
}

@Composable
internal fun Inbox(close: () -> Unit, batch: InboxBatch? = null) {
  val later = batch?.later == true
  val source = batch?.source
  var outside by rememberSaveable { mutableStateOf(batch?.outside == true) }
  var others by remember { mutableIntStateOf(0) }
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val prefs = remember { app.getSharedPreferences("download_review", Context.MODE_PRIVATE) }
  val dir = remember { downloads }
  val visit = rememberSaveable { UUID.randomUUID().toString() }
  var deferred by rememberSaveable { mutableStateOf(later) }
  val omissions by store.omissions.collectAsState()
  val paused by store.paused.collectAsState()
  val changes by TransferService.revision.collectAsState()
  val deliveries by store.deliveries.entries.collectAsState()
  var selected by remember(omissions, deliveries, outside) { mutableStateOf(emptySet<String>()) }
  var entries by remember(omissions, deliveries, outside) { mutableStateOf<List<InboxItem>?>(null) }
  var copies by remember { mutableStateOf<Map<String, String>?>(null) }
  val reveal = LocalReveal.current
  var elsewhere by remember { mutableStateOf(false) }
  var incomplete by remember { mutableStateOf(false) }
  var history by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var undo by remember(omissions, deliveries, outside) { mutableStateOf(emptyList<Change>()) }
  var destination by remember(omissions, deliveries, outside) { mutableStateOf<List<InboxItem>?>(null) }
  var revision by remember { mutableIntStateOf(0) }
  val scope = rememberCoroutineScope()
  if (paused || !store.recording) { LaunchedEffect(Unit) { close() }; return }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  LaunchedEffect(entries) { wake(entries.orEmpty()) }
  LaunchedEffect(revision, elsewhere, changes, omissions, deliveries, outside, inboxRevision) {
    entries = null
    selected = emptySet()
    copies = null
    failed = false
    try {
      fun includes(item: FileEntry, extra: Boolean) = extra == outside && (batch == null || item.source == source)
      val (pending, items) = withContext(Dispatchers.IO) {
        arrivals(app, visit) { file, extra -> !later && includes(file, extra) }
      }
      others = pending.count { it.delivery != null }
      val visible = pending.filter { includes(it.item, it.delivery != null) }
      entries = visible
      copies = if (outside && !elsewhere) emptyMap() else withContext(Dispatchers.IO) {
        val sizes = visible.mapTo(hashSetOf()) { it.item.sizeBytes }
        val paths = visible.mapTo(hashSetOf()) { it.item.path }
        val pendingPaths = pending.mapTo(hashSetOf()) { it.item.path }
        val candidates = if (elsewhere && visible.isNotEmpty()) {
          val snapshot = scan(FileRepository(app).root, false, { AnalysisCategory.Others }, {}, null, omissions)
          withContext(Dispatchers.Main) { incomplete = snapshot.second }
          snapshot.first.filter { !it.folder && it.bytes in sizes && (if (outside) it.path !in paths else it.parent != dir.path) }
        } else emptyList()
        val local = if (outside) visible.map { it.item } else items
        val batch = candidates + local.mapNotNull { row ->
          if (row.sizeBytes !in sizes || row.sizeBytes <= 0L) return@mapNotNull null
          val stat = tagged(row.path) ?: return@mapNotNull null
          StorageItem(File(row.path).parent ?: return@mapNotNull null, row.name, AnalysisCategory.Others, stat)
        }
        val groups = duplicates(batch, { TransferService.inUse(it) }) { _, _ -> }.first
        buildMap {
          for (group in groups) {
            val keep = group.files.firstOrNull { it.path !in pendingPaths } ?: group.keep
            for (entry in group.files) if (entry !== keep && entry.path in paths && identical(entry, keep)) {
              put(entry.path, keep.path)
            }
          }
        }
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  val rows = remember(entries, deferred, omissions) {
    entries?.filter { (it.deferred != null) == deferred && !store.omitted(it.item.path) }
  }
  val picks = remember(rows, selected) { rows.orEmpty().filter { it.item.path in selected } }
  var busy by remember { mutableStateOf(false) }
  fun act(target: File?, batch: List<InboxItem> = picks, laterUntil: String? = null, restore: Boolean = false) {
    if (batch.isEmpty() || busy) return
    busy = true
    scope.launch {
      try {
        val valid = withContext(Dispatchers.IO) {
          batch.all { row ->
            val file = File(row.item.path)
            (target == null || file.parentFile != target) && version(file) == row.stamp && !TransferService.inUse(file.path) &&
              (row.delivery == null || tagged(file.path) != null)
          } && (target == null || !store.omitted(target.path) && runCatching { target.available(FileRepository(app).root) }.getOrDefault(false))
        }
        val stale = batch.any { store.omitted(it.item.path) || it.delivery != null && it.delivery !in store.deliveries.entries.value }
        if (!valid || !store.recording || stale) { failed = true; return@launch }
        if (target == null) {
          val editor = prefs.edit()
          val current = prefs.all
          undo = batch.map { row ->
            val value = when {
              restore -> null
              laterUntil != null -> "later:$laterUntil:" + row.stamp
              else -> row.stamp
            }
            if (current[row.key] != row.deferred) { failed = true; return@launch }
            editor.putString(row.key, value)
            Change(row, value)
          }
          editor.apply()
          inboxRevision++
        } else {
          val clipboard = FileClipboardState(ClipboardMode.Cut, batch.map { it.item.path })
          if (Paste.request(app, clipboard, target) != null) close() else failed = true
        }
      } finally { busy = false }
    }
  }
  destination?.let { moving ->
    Destination(dir.parent.orEmpty(), { destination = null }, FileClipboardState(ClipboardMode.Cut, moving.map { it.item.path })) {
      destination = null
      act(File(it), moving)
    }
    return
  }
  if (history) { UndoHistory(false) { history = false; revision++ }; return }
  BrowserSheet(if (batch != null) source ?: stringResource(R.string.cat_downloads) else stringResource(R.string.download_inbox), close) {
    if (batch == null && (others > 0 || outside)) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      fun choose(extra: Boolean) {
        if (!busy && outside != extra) {
          outside = extra
          deferred = false
          elsewhere = false
        }
      }
      ScopeButton(!outside, { choose(false) }, { Text(stringResource(R.string.cat_downloads)) })
      ScopeButton(outside, { choose(true) }, { Text(stringResource(R.string.app_name) + " · " + others) })
    }
    val count = entries.orEmpty().count { it.deferred != null }
    if (count > 0 || deferred) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ScopeButton(!deferred, { deferred = false; selected = emptySet() }, { Text(stringResource(if (outside || others > 0) R.string.paste_incoming else R.string.cat_downloads)) })
      ScopeButton(deferred, { deferred = true; selected = emptySet() }, { Text(stringResource(R.string.workflow_later) + " · " + count) })
    }
    if (failed) Detail(stringResource(R.string.storage_failed))
    if (copies == null && !failed) LoadingBar(Modifier.fillMaxWidth())
    if (elsewhere && incomplete) Detail(stringResource(R.string.folder_partial))
    if (!rows.isNullOrEmpty()) ScopeButton(elsewhere, { elsewhere = !elsewhere },
      label = { Text(stringResource(R.string.already_filed)) })
    if (undo.isNotEmpty()) {
      PearlButton({
        val editor = prefs.edit()
        if (!store.recording || busy) return@PearlButton
        val current = prefs.all
        for ((row, value) in undo) if (current[row.key] == value && !store.omitted(row.item.path)) {
          editor.putString(row.key, row.deferred)
        }
        editor.apply()
        deferred = undo.first().row.deferred != null
        undo = emptyList()
        inboxRevision++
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
          item {
            Detail((source ?: stringResource(R.string.cat_downloads)) + " · " + items.size)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (deferred) PearlButton({ act(null, items, restore = true) }) { Text(stringResource(R.string.restore)) }
              else {
                PearlButton({ act(null, items, tomorrow().toString()) }) { Text(stringResource(R.string.workflow_tomorrow)) }
                PearlButton({ act(null, items, visit) }) { Text(stringResource(R.string.workflow_visit)) }
              }
            }
          }
          items(items, key = { it.item.path }) { row ->
            val file = row.item
            val checked = file.path in selected
            fun toggle() { selected = if (checked) selected - file.path else selected + file.path }
            Row(Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically) {
              Thumbnail(file, Modifier.size(40.dp))
              Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(file.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                if (row.delivery != null) Text(File(file.path).parent.orEmpty().removePrefix(dir.parent.orEmpty()),
                  Modifier.clickable(enabled = reveal != null) { close(); reveal?.invoke(file.path) }.padding(vertical = 5.dp),
                  style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
        if (deferred) BorderButton({ act(null, restore = true) }, enabled = selected.isNotEmpty()) {
          Text(stringResource(R.string.restore))
        }
        ActionButton({ act(null) }, enabled = selected.isNotEmpty()) { Text(stringResource(R.string.review_keep)) }
        BorderButton({ destination = picks }, enabled = picks.isNotEmpty()) { Text(stringResource(R.string.transfer_move_to)) }
        PearlButton(close) { Text(stringResource(R.string.paste_skip)) }
      }
    }
    Option(R.string.undo_history, Icons.Rounded.History) { history = true }
  }
}
