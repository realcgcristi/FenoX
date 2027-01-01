package com.local.filemanager.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.IconToggleButton
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.Photo
import com.local.filemanager.data.SimilarResult
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tags
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.CheckGlyph
import com.local.filemanager.ui.icons.SelectionCheckGlyph
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun Similar(
  state: AnalysisUiState,
  viewModel: AnalysisViewModel,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
  modifier: Modifier,
) {
  val stats = state.stats
  val context = LocalContext.current.applicationContext
  val ready = state.hasAccess && !state.loading && !state.busy
  var result by remember(stats) { mutableStateOf<SimilarResult?>(null) }
  var progress by remember(stats) { mutableStateOf(0 to 0) }
  LaunchedEffect(stats) {
    if (stats == null) return@LaunchedEffect
    result = withContext(Dispatchers.IO) {
      val scan = viewModel.photos.scan(stats.files, TransferService::inUse) { done, total -> progress = done to total }
      val store = SettingsStore.get(context)
      val saved = Tags.get(context).all.value.flatMapTo(store.bookmarks.value.toHashSet()) { it.paths }
      val folders = mutableMapOf<String, Boolean>()
      val soft = scan.soft.filter { photo ->
        val file = photo.file
        file.path !in saved && !store.omitted(file.path) && folders.getOrPut(file.parent) {
          generateSequence(File(file.parent)) { it.parentFile }.takeWhile { it.path.startsWith(viewModel.root) }
            .none { it.path in saved || File(it, ".nomedia").exists() }
        }
      }
      SimilarResult(scan.groups, scan.skipped, soft)
    }
  }
  var soft by remember(result) { mutableStateOf(false) }
  val candidates = result?.soft.orEmpty()
  val groups = if (soft) listOf(candidates) else result?.groups
  val keepers = remember(result) { mutableStateMapOf<Photo, Photo>() }
  val selected = remember(result) { mutableStateMapOf<Photo, Photo>() }
  var pending by remember(result) { mutableStateOf<Map<Photo, Photo>?>(null) }
  var preview by remember(result) { mutableStateOf<Pair<List<Photo>, String>?>(null) }
  val picking = selected.isNotEmpty()
  fun toggle(photo: Photo, keeper: Photo) {
    if (!ready || (!soft && photo == keeper)) return
    if (photo in selected) selected.remove(photo) else selected[photo] = keeper
  }
  fun back() {
    if (picking) selected.clear() else if (soft) soft = false else onBack()
  }
  BackHandler(picking || soft) { back() }
  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      CompactBar(
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(if (picking) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        title = {
          Column {
            Text(
              if (picking) stringResource(R.string.selected_count, selected.size) else stringResource(R.string.similar_photos),
              maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (picking) Text(formatSize(selected.keys.sumOf { it.file.bytes }), style = MaterialTheme.typography.bodySmall)
          }
        },
        actions = {
          if (!picking) IconButton(onClick = viewModel::refresh, enabled = ready) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan))
          }
        },
      )
    },
    bottomBar = {
      if (picking) {
        Actions(selected.keys.map { it.file }, ready, onBrowse) { pending = selected.toMap() }
      } else if (state.batch.isNotEmpty()) {
        Batch(state.batch, viewModel, ready)
      }
    },
  ) { insets ->
    Column(Modifier.fillMaxSize().ground().padding(insets), horizontalAlignment = Alignment.CenterHorizontally) {
      if (state.loading || state.busy) LoadingBar(Modifier.fillMaxWidth())
      if (stats?.skipped == true || (result?.skipped ?: 0) > 0) {
        Text(stringResource(R.string.search_skipped), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
      }
      if (candidates.isNotEmpty()) ScopeButton(soft, { soft = !soft },
        { Text(stringResource(R.string.media_soft) + " · " + candidates.size) }, enabled = !picking && ready)
      Box(Modifier.widthIn(max = 760.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
          !state.hasAccess -> Text(stringResource(R.string.permission_denied), Modifier.padding(24.dp))
          stats == null && state.loading -> Scanning(state)
          stats == null -> Text(stringResource(R.string.analysis_failed), Modifier.padding(24.dp))
          groups == null -> Column(
            Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(stringResource(R.string.similar_scanning))
            if (progress.second == 0) LoadingBar() else {
              LoadingBar(progress = { progress.first.toFloat() / progress.second })
              Text(stringResource(R.string.quick_position, progress.first + 1, progress.second))
            }
          }
          groups.isEmpty() -> Text(stringResource(R.string.similar_none), Modifier.padding(24.dp))
          else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(136.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!soft) item(span = { GridItemSpan(maxLineSpan) }) {
              Text(stringResource(R.string.similar_review), style = MaterialTheme.typography.bodyMedium)
            }
            for (group in groups) {
              val first = group.first()
              if (!soft) item(span = { GridItemSpan(maxLineSpan) }) {
                val keeper = keepers[first] ?: first
                val all = group.all { it == keeper || it in selected }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                    Text(formatDate(first.file.modified), style = MaterialTheme.typography.titleMedium)
                    Text(pluralStringResource(R.plurals.items_count, group.size, group.size), style = MaterialTheme.typography.bodySmall)
                  }
                  TextButton(
                    modifier = Modifier.crystal(),
                    enabled = ready,
                    onClick = {
                      for (photo in group) {
                        if (all) selected.remove(photo) else if (photo != keeper) selected[photo] = keeper
                      }
                    },
                  ) { Text(stringResource(if (all) R.string.archive_none else R.string.storage_select_copies)) }
                }
              }
              items(group, key = { it.file.path }) { photo ->
                val keeper = keepers[first] ?: first
                Shot(
                  photo, ready, !soft && photo == keeper, photo in selected, soft,
                  compare = { preview = group to photo.file.path },
                  toggle = { toggle(photo, keeper) },
                  keep = {
                    keepers[first] = photo
                    selected.remove(photo)
                    for (member in group) if (member in selected) selected[member] = photo
                  },
                )
              }
            }
          }
        }
      }
    }
  }
  preview?.let { (group, start) ->
    val keeper = keepers[group.first()] ?: group.first()
    val entries = remember(group) { group.map { it.file.entry() } }
    QuickLook(
      entries, start,
      onDismiss = { preview = null },
      onOpen = { preview = null; onOpen(it, entries) },
      selected = group.mapNotNullTo(mutableSetOf()) { if (it in selected) it.file.path else null },
      keeper = if (soft) null else keeper.file.path,
      onSelect = if (ready) ({ path -> group.find { it.file.path == path }?.let { toggle(it, keeper) } }) else null,
    )
  }
  pending?.let { pairs ->
    Confirm(pairs.keys.map { it.file }, ready, dismiss = { pending = null }) {
      pending = null
      selected.clear()
      if (soft) viewModel.move(pairs.keys.map { it.file }, null) else viewModel.movePhotos(pairs)
    }
  }
}

@Composable
private fun Shot(
  photo: Photo,
  ready: Boolean,
  kept: Boolean,
  selected: Boolean,
  soft: Boolean,
  compare: () -> Unit,
  toggle: () -> Unit,
  keep: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val shape = if (LocalAqua.current) RoundedCornerShape(3.dp) else MaterialTheme.shapes.large
  val file = photo.file
  val look = stringResource(R.string.quick_look) + " · " + file.name
  val frame = if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier
  Column(Modifier.fillMaxWidth().then(frame).crystal(shape).background(colors.surfaceContainer.panel(), shape).padding(6.dp)) {
    Box {
      Thumbnail(
        file.entry(),
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20))
          .clickable(enabled = ready, role = Role.Button, onClick = compare).semantics { contentDescription = look },
      )
      if (!kept) {
        val label = stringResource(if (selected) R.string.deselect_item else R.string.select_item) + " · " + file.name
        IconToggleButton(
          checked = selected, enabled = ready, onCheckedChange = { toggle() },
          modifier = Modifier.align(Alignment.TopEnd).background(colors.surface, CircleShape)
            .semantics { contentDescription = label },
        ) { SelectionCheckGlyph(selected) }
      }
    }
    Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
      Text(file.name, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(
        photo.width.toString() + "×" + photo.height + " · " + formatSize(file.bytes),
        style = type.bodySmall, color = colors.onSurfaceVariant,
      )
    }
    if (soft) return@Column
    val label = stringResource(if (kept) R.string.storage_kept else R.string.storage_keep)
    if (kept) {
      Row(
        Modifier.fillMaxWidth().crystal(selected = true).background(colors.primary.panel(), if (LocalAqua.current) shape else CircleShape)
          .padding(horizontal = 6.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
      ) {
        CheckGlyph(tint = colors.onPrimary)
        Text(label, color = colors.onPrimary, style = type.labelLarge)
      }
    } else {
      TextButton(
        modifier = Modifier.fillMaxWidth().crystal().semantics { contentDescription = label + " · " + file.name },
        enabled = ready, onClick = keep,
      ) { Text(label) }
    }
  }
}
