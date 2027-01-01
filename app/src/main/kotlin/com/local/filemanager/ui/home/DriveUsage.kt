package com.local.filemanager.ui.home

import android.content.Context
import android.provider.DocumentsContract.Document
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.analysis.Blocks
import com.local.filemanager.ui.analysis.Mosaic
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.security.MessageDigest
import kotlinx.coroutines.*

private class UsageEntry(
  val origin: Location, val item: LinkedItem, val name: String, val writable: Boolean, val children: List<UsageEntry>,
) {
  var group = 0
  val bytes: Long = if (item.folder) children.sumOf { it.bytes } else item.bytes.coerceAtLeast(0)
}

private class Usage {
  var partial = false
  val files = mutableListOf<UsageEntry>()
  var rows = emptyList<UsageEntry>()
  var progress by mutableIntStateOf(0)
  private var visited = 0

  suspend fun walk(context: Context, location: Location, hidden: Boolean, prefix: String = "", depth: Int = 0): List<UsageEntry> {
    currentCoroutineContext().ensureActive()
    val page = try {
      check(depth < 75)
      location.listing(context, hidden)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      partial = true
      return emptyList()
    }
    val entries = mutableListOf<UsageEntry>()
    for (item in page.items) {
      currentCoroutineContext().ensureActive()
      if (++visited > 50_000) {
        partial = true
        break
      }
      if (visited % 20 == 0) progress = visited
      if (!item.folder && item.bytes < 0) partial = true
      val name = prefix + item.name
      val children = if (!item.folder) emptyList() else try {
        walk(context, location.child(item), hidden, "$name/", depth + 1)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        partial = true
        emptyList()
      }
      val row = UsageEntry(location, item, name, page.writable, children)
      if (!item.folder) files.add(row)
      entries.add(row)
    }
    return entries.sortedByDescending { it.bytes }
  }

  suspend fun duplicates(context: Context, groups: List<List<UsageEntry>>): List<UsageEntry> {
    val job = currentCoroutineContext()
    val result = mutableListOf<UsageEntry>()
    val buffer = ByteArray(64 * 1024)
    progress = 0
    var group = 0
    for (candidates in groups) {
      val matches = mutableMapOf<String, MutableList<UsageEntry>>()
      for (row in candidates) {
        job.ensureActive()
        val digest = MessageDigest.getInstance("SHA-256")
        row.origin.current(context, row.item)
        row.origin.read(context, row.item) { source ->
          var total = 0L
          while (true) {
            job.ensureActive()
            val n = source.read(buffer)
            if (n < 0) break
            total += n
            check(total <= row.bytes)
            digest.update(buffer, 0, n)
          }
          check(total == row.bytes)
        }
        row.origin.current(context, row.item)
        val hash = android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP)
        matches.getOrPut(hash) { mutableListOf() }.add(row)
        progress++
      }
      for (matching in matches.values) if (matching.size > 1) {
        group++
        matching.forEach { it.group = group }
        result.addAll(matching)
      }
    }
    return result
  }
}

@Composable
internal fun DriveUsage(location: Location, finished: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var loading by remember { mutableStateOf(true) }
  var revision by remember { mutableIntStateOf(0) }
  val usage = remember(revision) { Usage() }
  var busy by remember { mutableStateOf(false) }
  var hashing by remember { mutableStateOf<Job?>(null) }
  var failed by remember { mutableStateOf(false) }
  var mode by remember { mutableIntStateOf(R.string.treemap) }
  var directory by remember { mutableStateOf<UsageEntry?>(null) }
  var pending by remember { mutableStateOf<UsageEntry?>(null) }
  var preview by remember { mutableStateOf<UsageEntry?>(null) }
  var duplicates by remember { mutableStateOf<List<UsageEntry>?>(null) }
  val pages = remember { mutableStateListOf<UsageEntry>() }
  fun reset() {
    loading = true
    failed = false
    directory = null
    pages.clear()
    duplicates = null
    revision++
  }
  LaunchedEffect(usage) {
    val hidden = SettingsStore.get(context).hidden.value
    withContext(Dispatchers.IO) {
      usage.rows = usage.walk(context, location, hidden)
      usage.files.sortByDescending { it.bytes }
    }
    loading = false
  }
  fun back() {
    if (busy) { hashing?.cancel(); return }
    if (pages.isNotEmpty()) {
      pages.removeAt(pages.lastIndex)
      directory = pages.lastOrNull()
    } else finished()
  }
  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding().padding(horizontal = 12.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ToolButton(::back, enabled = !busy || hashing != null) {
          Icon(if (pages.isEmpty()) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
            stringResource(R.string.navigate_up))
        }
        Text(directory?.name ?: stringResource(R.string.cat_storage_analysis), Modifier.weight(1f),
          style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        ToolButton(::reset, enabled = !busy && !loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan)) }
      }
      if (loading || busy) {
        LoadingBar(Modifier.fillMaxWidth())
        Text(stringResource(if (loading) R.string.analysis_scanning else R.string.storage_checking) + " · " + usage.progress)
        return@Column
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (next in listOf(R.string.treemap, R.string.analysis_large_files, R.string.storage_duplicates)) {
          ScopeButton(mode == next, { mode = next; directory = null; pages.clear() }, label = { Text(stringResource(next)) })
        }
      }
      if (usage.partial) Text(stringResource(R.string.folder_partial), color = colors.error)
      if (failed) Text(stringResource(R.string.action_problem), color = colors.error)
      if (mode == R.string.storage_duplicates && duplicates == null) {
        val groups = remember(usage) {
          usage.files.filter { it.bytes > 0 }.groupBy { it.bytes }.values.filter { it.size > 1 }
        }
        if (groups.isEmpty()) Text(stringResource(R.string.storage_no_duplicates))
        else {
          val bytes = groups.sumOf { it.sumOf { file -> file.bytes } }
          ActionButton({
            busy = true
            failed = false
            hashing = scope.launch {
              try {
                duplicates = withContext(Dispatchers.IO) { usage.duplicates(context, groups) }
              } catch (cancelled: CancellationException) {
                throw cancelled
              } catch (_: Exception) {
                failed = true
              } finally {
                hashing = null
                busy = false
              }
            }
          }) {
            Text(stringResource(R.string.storage_duplicates_hint) + " · " + formatSize(bytes))
          }
        }
        return@Column
      }
      val rows = when (mode) {
        R.string.treemap -> directory?.children ?: usage.rows
        R.string.analysis_large_files -> usage.files
        else -> duplicates.orEmpty()
      }
      if (rows.isEmpty()) Text(stringResource(if (mode == R.string.storage_duplicates)
        R.string.storage_no_duplicates else R.string.empty_folder))
      else key(directory, mode, usage) {
        val list = rememberLazyListState()
        val chart = remember(rows) { Blocks(rows.sumOf { it.bytes }, rows.size, { rows[it].item.name }, { rows[it].bytes }) }
        fun visit(row: UsageEntry) {
          if (row.item.folder) { pages.add(row); directory = row }
          else preview = row
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
          item {
            Text(stringResource(R.string.size_with_count, formatSize(chart.bytes), rows.size),
              style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 10.dp))
            if (mode == R.string.treemap && chart.bytes > 0) {
              val select: (Int) -> Unit = { index ->
                if (index == 15 && rows.size > 16) scope.launch { list.animateScrollToItem(16) }
                else visit(rows[index])
              }
              Mosaic(chart, Modifier.fillMaxWidth().height(220.dp), true, select, select)
            }
          }
          itemsIndexed(rows) { index, row ->
            if (mode == R.string.storage_duplicates && row.group != rows.getOrNull(index - 1)?.group)
              Text("#" + row.group, style = MaterialTheme.typography.labelLarge, color = colors.primary,
                modifier = Modifier.padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth().clickable { visit(row) }.padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(if (mode == R.string.treemap) row.item.name else row.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Text(if (row.item.bytes < 0 && !row.item.folder) stringResource(R.string.unknown) else formatSize(row.bytes),
                  style = MaterialTheme.typography.bodySmall)
              }
              if (row.item.folder) Icon(Icons.Rounded.FolderOpen, null)
              else if (row.writable && row.item.supports(Document.FLAG_SUPPORTS_DELETE))
                ToolButton({ pending = row }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete)) }
            }
          }
        }
      }
    }
    preview?.let { row -> DrivePreview(DriveSample(row.origin, row.item)) { preview = null } }
    pending?.let { row ->
      val local = row.origin is Location.Local
      WindowPrompt(onDismissRequest = { pending = null },
        title = { Text(stringResource(if (local) R.string.delete_title else R.string.connected_delete)) },
        text = {
          Text(if (local) stringResource(R.string.delete_message_single, row.name)
          else row.name + "\n" + stringResource(R.string.connected_permanent))
        },
        confirmButton = {
          ActionButton({
            pending = null
            busy = true
            scope.launch {
              try {
                withContext(Dispatchers.IO + NonCancellable) { row.origin.change(context, row.item, null) }
                reset()
              } catch (cancelled: CancellationException) {
                throw cancelled
              } catch (_: Exception) {
                failed = true
              } finally {
                busy = false
              }
            }
          }) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = { PearlButton({ pending = null }) { Text(stringResource(R.string.delete_cancel)) } },
      )
    }
  }
}
