package com.local.filemanager.ui.analysis

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.home.ConnectedFiles
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun delta(bytes: Long) = (if (bytes > 0) "+" else if (bytes < 0) "−" else "") + formatSize(abs(bytes))

@Composable
internal fun Growth(
  state: AnalysisUiState, viewModel: AnalysisViewModel, back: () -> Unit, browse: (String) -> Unit, modifier: Modifier,
) {
  val omissions by SettingsStore.get(LocalContext.current).omissions.collectAsStateWithLifecycle()
  key(omissions) { GrowthPanel(state, viewModel, back, browse, modifier) }
}

@Composable
private fun GrowthPanel(
  state: AnalysisUiState, viewModel: AnalysisViewModel, back: () -> Unit, browse: (String) -> Unit, modifier: Modifier,
) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  val paused by settings.paused.collectAsStateWithLifecycle()
  val visible = !paused && settings.recording
  val scope = rememberCoroutineScope()
  val reveal = LocalReveal.current
  val root = Environment.getExternalStorageDirectory().path
  val type = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme
  var revision by remember { mutableIntStateOf(0) }
  var selected by remember { mutableStateOf(FindIndex.local) }
  var path by remember { mutableStateOf<String?>(null) }
  var finding by remember { mutableStateOf(false) }
  var timeline by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var partial by remember { mutableStateOf<DriveMatches?>(null) }
  var opened by remember { mutableStateOf<Pair<Location, String>?>(null) }
  val drives by produceState(emptyList<SearchDrive>(), visible, state.indexing, revision) {
    value = if (!visible || state.indexing) emptyList() else withContext(Dispatchers.IO) {
      DriveScanner.locations(context).filter { it.key == FindIndex.local || it.root is Location.Device }
    }
  }
  val drive = drives.firstOrNull { it.key == selected }
  val local = selected == FindIndex.local
  val index = drive?.indexed
  val folder = path
  val folders by produceState<List<FolderDelta>?>(null, index, visible) {
    value = null
    if (visible && index != null) value = withContext(Dispatchers.IO) {
      runCatching { FindIndex.growth(context, index.key) }.getOrDefault(emptyList())
    }
  }
  val files by produceState<List<FileDelta>?>(null, index, folder, visible) {
    value = null
    if (visible && index != null && folder != null) value = withContext(Dispatchers.IO) {
      runCatching { FindIndex.detail(context, index.key, folder) }.getOrDefault(emptyList())
    }
  }
  fun up() {
    if (path == null) back() else path = null
  }
  fun refresh() {
    path = null
    partial = null
    if (local) {
      viewModel.refresh()
      revision++
    } else if (drive != null && visible && !busy) {
      busy = true
      scope.launch {
        try {
          val scan = withContext(Dispatchers.IO) {
            DriveScanner.scan(context, listOf(drive), "", false) {}
          }
          partial = scan.takeIf { it.offline.isNotEmpty() || it.skipped.isNotEmpty() }
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          Toast.makeText(context, R.string.analysis_failed, Toast.LENGTH_LONG).show()
        } finally {
          busy = false
          revision++
        }
      }
    }
  }
  fun open(item: FileDelta) {
    if (drive == null || busy || !drive.available || item.after == null) return
    busy = true
    scope.launch {
      try {
        if (local) {
          val file = withContext(Dispatchers.IO) {
            val file = Trash.original(item.path)
            check(file.isFile && !FileOperations.staging(file.path) && file.length() == item.after)
            file
          }
          if (reveal != null) reveal(file.path) else browse(checkNotNull(file.parent))
        } else opened = withContext(Dispatchers.IO) { DriveScanner.resolve(context, drive, item.path) }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        Toast.makeText(context, if (local) R.string.transfer_changed else R.string.provider_unavailable, Toast.LENGTH_LONG).show()
        revision++
      } finally {
        busy = false
      }
    }
  }
  BackHandler(folder != null) { up() }
  val loading = state.loading || state.indexing || busy
  Scaffold(
    modifier = modifier.ground(), containerColor = colors.background.panel(),
    topBar = {
      CompactBar(
        title = { Text(stringResource(R.string.growth_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { ToolButton(::up) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up)) } },
        actions = {
          ToolButton({ finding = true }, enabled = !loading) { Icon(Icons.Rounded.Search, stringResource(R.string.find_drives)) }
          ToolButton(::refresh, enabled = !loading && visible) { Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan)) }
          IndexButton(!loading) { path = null; partial = null; selected = FindIndex.local; revision++ }
        },
      )
    },
  ) { padding ->
    Column(Modifier.fillMaxSize().padding(padding)) {
      if (loading) LoadingBar(Modifier.fillMaxWidth())
      if (visible && drives.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (entry in drives) ScopeButton(entry.key == selected, { selected = entry.key; path = null; partial = null },
          enabled = !busy, label = { Text(entry.label, Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
          leadingIcon = if (entry.available) null else ({
            Icon(Icons.Rounded.LinkOff, stringResource(R.string.find_disconnected, entry.label))
          }))
      }
      val rows = folders.orEmpty()
      val details = files.orEmpty()
      key(selected, path) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
              if (!visible) Text(stringResource(R.string.find_paused))
              else {
                if (drive != null && (!drive.available || drive.label in partial?.offline.orEmpty()))
                  Text(stringResource(R.string.find_disconnected, drive.label), color = colors.error)
                if (partial != null || local && (state.stats?.skipped == true || state.indexFailed)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.growth_incomplete), Modifier.weight(1f))
                    SkippedButton(if (local) state.stats?.skips.orEmpty() else partial?.skipped.orEmpty())
                  }
                }
                if (index != null) {
                  if (folder == null) key(index) { StorageHistory(index) { timeline = true } }
                  Text(stringResource(R.string.find_cached, scanned(index.scanned)), style = type.bodySmall)
                  if (index.previous > 0) Text(stringResource(R.string.growth_since, scanned(index.previous)), style = type.titleMedium)
                  if (index.previous == 0L) Text(stringResource(R.string.growth_baseline))
                  else if (folders != null && rows.isEmpty()) Text(stringResource(R.string.growth_empty))
                } else if (!loading) {
                  Text(stringResource(R.string.find_privacy))
                  PearlButton(::refresh) { Text(stringResource(R.string.rescan)) }
                }
                if (folder != null && index != null) {
                  Text(folder.ifEmpty { drive?.label.orEmpty() }, style = type.titleMedium)
                  Text(stringResource(R.string.growth_files), style = type.bodySmall)
                }
              }
            }
          }
          if (index != null && visible && folder == null) items(rows, key = { it.path }) { row ->
            val label = row.path.removePrefix(if (local) root else "").ifEmpty { drive?.label.orEmpty() }
            Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).crystal().clickable { path = row.path }
              .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              FolderRowIcon()
              Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(label, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Text(pluralStringResource(R.plurals.items_count, row.count, row.count), style = type.bodySmall)
              }
              Text(delta(row.bytes), style = type.titleSmall, color = colors.primary)
            }
          }
          if (index != null && visible && folder != null) items(details, key = { it.path }) { item ->
            val name = item.path.substringAfterLast('/')
            val reason = when {
              item.after == null -> stringResource(R.string.growth_removed)
              item.moved != null -> stringResource(R.string.growth_moved, item.moved)
              item.before == null -> stringResource(R.string.growth_added)
              else -> stringResource(R.string.growth_changed, formatSize(item.before))
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).crystal()
              .clickable(enabled = !busy && drive?.available == true && item.after != null) { open(item) }
              .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              FileRowIcon(kind = fileKindFor(name))
              Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = type.titleSmall)
                Text(reason, style = type.bodySmall, color = colors.onSurfaceVariant)
              }
              Text(delta((item.after ?: 0L) - (item.before ?: 0L)), style = type.labelLarge)
            }
          }
        }
      }
    }
  }
  if (finding) Find("", { finding = false; revision++ })
  if (timeline && index != null && visible) Timeline(index, !busy && drive?.available == true, { timeline = false }, ::open)
  opened?.let { (location, focus) -> ConnectedFiles(location, false, focus) { opened = null } }
}
