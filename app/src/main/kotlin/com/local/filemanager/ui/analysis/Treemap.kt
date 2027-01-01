package com.local.filemanager.ui.analysis

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.AnalysisStats
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.StorageRows
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.FileOptions
import com.local.filemanager.ui.home.CatalogRow
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.viewer.QuickLook
import java.io.File
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val limit = 15
internal class Blocks(val bytes: Long, val count: Int, val name: (Int) -> String, val size: (Int) -> Long)
private class Folder(val rows: StorageRows, val bytes: Long) {
  val blocks = Blocks(bytes, rows.size, { rows.items[it].name }, { rows.items[it].bytes })
}

private suspend fun children(stats: AnalysisStats, path: String): Folder {
  val job = currentCoroutineContext()
  var bytes = 0L
  val items = ArrayList<StorageItem>()
  for (item in stats.files) {
    job.ensureActive()
    if (item.parent != path) continue
    bytes += item.bytes
    items.add(item)
  }
  val order = compareByDescending<StorageItem> { it.bytes }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
  items.sortWith { a, b -> job.ensureActive(); order.compare(a, b) }
  return Folder(StorageRows(items), bytes)
}

@Composable
internal fun Treemap(
  state: AnalysisUiState,
  viewModel: AnalysisViewModel,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
  modifier: Modifier,
) {
  val root = viewModel.root
  var path by rememberSaveable(root) { mutableStateOf(root) }
  val stats = state.stats
  val ready = !state.loading && !state.busy && state.hasAccess
  var folder by remember(stats, path) { mutableStateOf<Folder?>(null) }
  LaunchedEffect(stats, path) {
    if (stats != null) folder = withContext(Dispatchers.Default) { children(stats, path) }
  }
  fun back() {
    if (path == root) onBack() else path = File(path).parent ?: root
  }
  BackHandler(path != root) { back() }
  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      CompactBar(
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        title = {
          Column {
            Text(stringResource(R.string.treemap), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              if (path == root) stringResource(R.string.cat_internal_storage) else path.removePrefix("$root/"),
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodySmall,
            )
          }
        },
        actions = {
          IconButton(enabled = ready, onClick = { onBrowse(path) }) {
            Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location))
          }
          IconButton(enabled = ready, onClick = viewModel::refresh) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan))
          }
        },
      )
    },
    bottomBar = { if (state.batch.isNotEmpty()) Batch(state.batch, viewModel, ready) },
  ) { insets ->
    Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
      val current = folder
      when {
        !state.hasAccess -> Text(stringResource(R.string.permission_denied))
        stats == null && state.loading -> Scanning(state)
        stats == null -> Text(stringResource(R.string.analysis_failed))
        current == null -> CircularProgressIndicator()
        current.rows.isEmpty() -> Text(stringResource(R.string.empty_folder))
        else -> Contents(
          current, stats.skipped, ready, onBrowse, onOpen, { path = it }, { viewModel.move(listOf(it), null) },
        )
      }
      if (state.loading || state.busy) LoadingBar(Modifier.fillMaxWidth().align(Alignment.TopCenter))
    }
  }
}

@Composable
private fun Contents(
  folder: Folder,
  skipped: Boolean,
  ready: Boolean,
  browse: (String) -> Unit,
  open: (FileEntry, List<FileEntry>) -> Unit,
  enter: (String) -> Unit,
  remove: (StorageItem) -> Unit,
) {
  val rows = folder.rows
  val list = rememberLazyListState()
  val scope = rememberCoroutineScope()
  var options by remember(folder) { mutableStateOf<Int?>(null) }
  var preview by remember(folder) { mutableStateOf<Int?>(null) }
  var pending by remember(folder) { mutableStateOf<StorageItem?>(null) }
  fun visit(index: Int) {
    if (index == limit && rows.size > limit + 1) {
      scope.launch { list.animateScrollToItem(limit + 1) }
    } else if (rows.items[index].folder) enter(rows[index].path)
    else open(rows[index], rows)
  }

  val percent = remember { NumberFormat.getPercentInstance() }
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  val surface = colors.surfaceContainer.panel()
  BoxWithConstraints(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
    val height = (maxHeight * 0.46f).coerceIn(156.dp, 360.dp)
    LazyColumn(
      state = list,
      contentPadding = if (aqua) PaddingValues(0.dp) else PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 3.dp),
    ) {
      item {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (aqua) 12.dp else 0.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(stringResource(R.string.size_with_count, formatSize(folder.bytes), rows.size), style = MaterialTheme.typography.headlineSmall)
          if (folder.bytes > 0) Mosaic(
            folder.blocks, Modifier.fillMaxWidth().height(height), ready, ::visit, { options = it },
          )
          Text(
            stringResource(if (skipped) R.string.search_skipped else R.string.storage_scope),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
          )
        }
      }
      items(rows.size, key = { rows.items[it].path }) { index ->
        val item = rows.items[index]
        val entry = rows[index]
        CatalogRow(index, rows.size, surface,
          enabled = ready,
          onClick = { if (item.folder) enter(item.path) else open(entry, rows) },
          onLongClick = { options = index },
          onLongClickLabel = stringResource(R.string.more_options),
          leadingContent = {
            if (item.folder) FolderRowIcon(Modifier.size(40.dp))
            else Thumbnail(entry, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
          },
          supportingContent = {
            val size = formatSize(item.bytes)
            Text(if (folder.bytes > 0) "$size  ·  ${percent.format(item.bytes.toDouble() / folder.bytes)}" else size)
          },
          trailingContent = {
            IconButton(onClick = { if (item.folder) browse(item.path) else options = index }, enabled = ready) {
              if (item.folder) Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location) + " · " + item.name)
              else Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options) + " · " + item.name)
            }
          },
        ) { Text(item.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
      }
    }
  }
  options?.let { index ->
    val item = rows.items[index]
    FileOptions(
      item = item, dismiss = { options = null }, browse = browse,
      preview = { options = null; preview = index },
      move = if (item.folder) null else ({ options = null; pending = item }),
    )
  }
  preview?.let { index ->
    QuickLook(
      entries = rows.subList(maxOf(0, index - 64), minOf(rows.size, index + 65)),
      start = rows[index].path, onDismiss = { preview = null },
      onOpen = { preview = null; open(it, rows) },
    )
  }
  pending?.let { item ->
    Confirm(listOf(item), ready, { pending = null }) { pending = null; remove(item) }
  }
}

private class Cell(val index: Int, val bytes: Long, val bounds: Rect)

private fun tiles(folder: Blocks, width: Float, height: Float): List<Cell> {
  val sizes = List(minOf(limit, folder.count), folder.size).takeWhile { it > 0 }.toMutableList()
  val rest = folder.bytes - sizes.sum()
  if (rest > 0L) sizes.add(rest)
  val result = ArrayList<Cell>()

  // split the longer axis near half the bytes, keeping each area proportional to its size
  fun divide(start: Int, end: Int, total: Long, box: Rect) {
    if (end == start + 1) {
      result.add(Cell(start, total, box))
      return
    }
    var sum = sizes[start]
    var cut = start + 1
    while (cut < end - 1 && sum < total - sum - sizes[cut]) sum += sizes[cut++]
    val fraction = sum.toFloat() / total
    if (box.width >= box.height) {
      val x = box.left + box.width * fraction
      divide(start, cut, sum, Rect(box.left, box.top, x, box.bottom))
      divide(cut, end, total - sum, Rect(x, box.top, box.right, box.bottom))
    } else {
      val y = box.top + box.height * fraction
      divide(start, cut, sum, Rect(box.left, box.top, box.right, y))
      divide(cut, end, total - sum, Rect(box.left, y, box.right, box.bottom))
    }
  }
  divide(0, sizes.size, folder.bytes, Rect(0f, 0f, width, height))
  return result
}

@Composable
internal fun Mosaic(folder: Blocks, modifier: Modifier, enabled: Boolean, visit: (Int) -> Unit, hold: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  BoxWithConstraints(modifier.clip(RoundedCornerShape(24.dp))) {
    val cells = remember(folder, maxWidth, maxHeight) { tiles(folder, maxWidth.value, maxHeight.value) }
    for (cell in cells) {
      val index = cell.index
      val more = index == limit && folder.count > limit + 1
      val box = cell.bounds
      val (fill, ink) = when (index % 4) {
        0 -> colors.primary to colors.onPrimary
        1 -> colors.primaryContainer to colors.onPrimaryContainer
        2 -> colors.onSurfaceVariant to colors.surface
        else -> colors.outlineVariant to colors.onSurface
      }
      val size = minOf(box.width, box.height)
      val shape = RoundedCornerShape(if (LocalAqua.current) 2.dp else minOf(14f, size / 5).dp)
      val hit = if (size >= 50) Modifier.combinedClickable(
        enabled = enabled,
        onClick = { visit(index) },
        onLongClick = if (more) null else ({ hold(index) }),
      ) else Modifier
      Column(
        Modifier.offset(box.left.dp, box.top.dp).size(box.width.dp, box.height.dp)
          .padding(1.dp).clip(shape).background(fill).then(hit).padding(if (size > 75) 12.dp else 5.dp),
        verticalArrangement = Arrangement.Center,
      ) {
        if (size >= 50) {
          val name = if (more) stringResource(R.string.cat_others) else folder.name(index)
          val style = if (size > 95) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium
          Text(name, color = ink, style = style, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          Text(
            formatSize(cell.bytes), color = ink, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
