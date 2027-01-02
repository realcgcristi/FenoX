package com.local.filemanager.ui.analysis

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.Settings
import android.widget.Toast
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sort
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.IconToggleButton
import com.local.filemanager.ui.theme.LoadingBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.Tags
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.AnalysisStats
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.InstalledApp
import com.local.filemanager.data.Copies
import com.local.filemanager.data.duplicates
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.data.Recognition
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.data.SettingsStore
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import com.local.filemanager.data.StorageAnalyzer
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.StorageRows
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.AppOptions
import com.local.filemanager.ui.browser.BrowserUiState
import com.local.filemanager.ui.browser.FileOptions
import com.local.filemanager.ui.browser.FastScroll
import com.local.filemanager.ui.browser.SortOption
import com.local.filemanager.ui.browser.SearchType
import com.local.filemanager.ui.browser.Modified
import com.local.filemanager.ui.browser.range
import com.local.filemanager.ui.browser.sortLabelRes
import com.local.filemanager.ui.editor.limit
import com.local.filemanager.ui.home.AppIcon
import com.local.filemanager.ui.home.CatalogRow
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.home.stripe
import com.local.filemanager.ui.icons.CheckGlyph
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.SelectionCheckGlyph
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.viewer.QuickLook
import com.local.filemanager.ui.viewer.photoImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private fun StorageItem.stamp() = "${identity ?: path}:${bytes}:${modified}"

private class Matches(
  val rows: StorageRows,
  val bytes: Long,
  val media: StorageRows,
  val groups: Map<StorageItem, Copies> = emptyMap(),
  val skipped: Int = 0,
  val hits: Map<StorageItem, Hit> = emptyMap(),
  val invalid: Boolean = false,
)

private suspend fun copies(stats: AnalysisStats, progress: (Int, Int) -> Unit): Matches {
  val (groups, skipped) = duplicates(stats.files, TransferService::inUse, progress)
  val lookup = LinkedHashMap<StorageItem, Copies>()
  for (group in groups) for (file in group.files) lookup[file] = group
  return Matches(
    StorageRows(lookup.keys.toList()), groups.sumOf { it.extra },
    StorageRows(emptyList()), lookup, skipped,
  )
}

private suspend fun matches(
  stats: AnalysisStats,
  page: StoragePage,
  suggestion: Suggestion?,
  sort: SortOption,
  query: Query,
  constraints: Constraints,
  recognition: Recognition,
  stopped: AtomicBoolean,
  partial: (Matches) -> Unit,
  progress: (Int, Int) -> Unit,
): Matches {
  val now = System.currentTimeMillis()
  val job = currentCoroutineContext()
  if (page == StoragePage.Search && query.invalid) {
    val empty = StorageRows(emptyList())
    return Matches(empty, 0, empty, invalid = true)
  }
  val items = if (page.reviewHint != null) ArrayList(suggestion?.files.orEmpty()) else stats.files.filterTo(ArrayList()) {
    job.ensureActive()
    when (page) {
      StoragePage.Search -> query.accepts(it, now) && constraints.accepts(it)
      StoragePage.Recent -> !it.folder && it.modified >= now - 7L * 86_400_000L
      StoragePage.Large -> !it.folder && it.bytes >= StorageAnalyzer.LARGE_FILE_THRESHOLD
      StoragePage.Folders -> it.folder
      else -> it.category == page.category
    }
  }
  var skipped = if (constraints.unavailable) 1 else 0
  val hits = HashMap<StorageItem, Hit>()
  if (page == StoragePage.Search && query.scanning && query.ocr) {
    items.sortByDescending { it.modified }
    val found = ArrayList<StorageItem>()
    var bytes = 0L
    recognition.scan {
      for ((index, item) in items.withIndex()) {
        job.ensureActive()
        if (stopped.get()) break
        progress(index, items.size)
        if (!item.matches() || TransferService.inUse(item.path)) {
          skipped++
          continue
        }
        try {
          val file = File(item.path)
          var number = 0
          do {
            val recognized = read(file, number)
            val hit = query.hit(recognized.text, number++)
            if (!item.matches()) {
              skipped++
              break
            }
            if (hit != null) {
              hits[item] = hit
              found += item
              bytes += item.bytes
              partial(Matches(StorageRows(found.toList()), bytes, StorageRows(emptyList()), hits = hits.toMap()))
              break
            }
          } while (number < recognized.count && !stopped.get())
        } catch (_: Exception) {
          job.ensureActive()
          skipped++
        }
      }
    }
    items.retainAll(hits.keys)
  } else if (page == StoragePage.Search && query.scanning) {
    for ((index, item) in items.withIndex()) {
      job.ensureActive()
      if (index % 16 == 0) progress(index, items.size)
      if (item.bytes > limit || TransferService.inUse(item.path) || !item.matches()) {
        skipped++
        continue
      }
      val hit = runCatching { query.hit(item) }.onFailure { skipped++ }.getOrNull() ?: continue
      if (item.matches()) hits[item] = hit else skipped++
    }
    items.retainAll(hits.keys)
  }
  val byName = compareBy<StorageItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.parent }
  val order = when (sort) {
    SortOption.DateNewest -> compareByDescending<StorageItem> { it.modified }.then(byName)
    SortOption.DateOldest -> compareBy<StorageItem> { it.modified }.then(byName)
    SortOption.SizeLargest -> compareByDescending<StorageItem> { it.bytes }.then(byName)
    SortOption.SizeSmallest -> compareBy<StorageItem> { it.bytes }.then(byName)
    SortOption.NameDesc -> byName.reversed()
    else -> byName
  }
  items.sortWith { a, b ->
    job.ensureActive()
    order.compare(a, b)
  }
  val rows = StorageRows(items)
  val media = when (page) {
    StoragePage.Images, StoragePage.Videos, StoragePage.Screenshots, StoragePage.LargeVideos -> rows
    StoragePage.Large -> StorageRows(items.filter {
      it.category == AnalysisCategory.Images || it.category == AnalysisCategory.Videos
    })
    else -> StorageRows(emptyList())
  }
  return Matches(rows, items.sumOf { if (it.folder) 0L else it.bytes }, media, skipped = skipped, hits = hits)
}

@Composable
internal fun Results(
  page: StoragePage,
  state: AnalysisUiState,
  viewModel: AnalysisViewModel,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
  onReview: ((List<FileEntry>) -> Unit)?,
  modifier: Modifier,
  onMatch: ((String, Int, Boolean) -> Unit)?,
  suggestions: List<Suggestion>?,
  folderId: String?,
  request: String?,
) {
  val context = LocalContext.current
  val compact by SettingsStore.get(context).compact.collectAsStateWithLifecycle()
  val ready = !state.busy && state.hasAccess && !state.loading
  val apps = page == StoragePage.Apps
  val duplicates = page == StoragePage.Duplicates
  val list = rememberLazyGridState()
  val search = page == StoragePage.Search
  var id by rememberSaveable { mutableStateOf(folderId) }
  val folders by SettingsStore.get(context).folders.collectAsStateWithLifecycle()
  val folder = folders.find { it.id == id }
  val initial = remember(folder, request) { (folder?.query ?: request)?.let(::filters) }
  var editing by rememberSaveable { mutableStateOf(false) }
  val fields = search && (editing || folder == null || initial == null)
  var text by rememberSaveable { mutableStateOf(initial?.text.orEmpty()) }
  var type by rememberSaveable { mutableStateOf(initial?.type ?: SearchType.Any) }
  var date by rememberSaveable { mutableStateOf(initial?.modified ?: Modified.Anytime) }
  var size by rememberSaveable { mutableStateOf(initial?.size ?: Size.Any) }
  var contents by rememberSaveable { mutableStateOf(initial?.contents == true) }
  var pattern by rememberSaveable { mutableStateOf(initial?.pattern == true) }
  var ocr by rememberSaveable { mutableStateOf(initial?.ocr == true) }
  var encoded by rememberSaveable { mutableStateOf(initial?.rules.orEmpty().encoded()) }
  val rules = remember(encoded) { conditions(org.json.JSONArray(encoded)) }
  val tags = if (rules.any { it.tags.isNotEmpty() }) Tags.get(context).all.collectAsStateWithLifecycle().value else emptyList()
  val pack = if (ocr) currentOcr() else null
  val language = when (val code = pack?.code) {
    null -> null
    "eng" -> if (text.any { it.lowercaseChar() in "ăâîșțşţ" }) "ron+eng" else "eng+ron"
    else -> "$code+eng"
  }
  val recognition = remember(language) { Recognition(context.applicationContext, language.orEmpty()) }
  val query = remember(text, type, date, size, contents, pattern, ocr, rules) {
    Query(if (contents || ocr || pattern) text else text.trim(), type, date, size, contents, pattern, ocr, rules)
  }
  val scanning = search && query.scanning
  var sort by rememberSaveable {
    mutableStateOf(if (search || page == StoragePage.Recent) SortOption.DateNewest else SortOption.SizeLargest)
  }
  var early by remember(query, page, state.stats) { mutableStateOf<AnalysisStats?>(null) }
  LaunchedEffect(query, state.loading, page) {
    if (search && state.loading && state.stats == null && state.hasAccess && query.text.isNotBlank() &&
      !query.scanning && !query.pattern) {
      delay(60)
      early = withContext(Dispatchers.IO) { viewModel.indexed(query.text) }
    }
  }
  val stats = state.stats ?: early
  val constraints = remember(stats, rules, tags) { Constraints(rules, tags) }
  val suggestion = suggestions?.firstOrNull { it.page == page }
  var result by remember(stats, page, sort, query, language, suggestion, constraints) { mutableStateOf<Matches?>(null) }
  var progress by remember(stats, page, sort, query, language) { mutableStateOf(0 to 0) }
  val stopped = remember(stats, page, sort, query, language, suggestion, constraints) { AtomicBoolean() }
  var running by remember(stats, page, sort, query, language) { mutableStateOf(scanning && ocr) }
  LaunchedEffect(stats, page, sort, query, language, suggestion, constraints) {
    if (apps || stats == null || ocr && pack == null) return@LaunchedEffect
    if (search && text.isNotEmpty() && early == null) delay(if (scanning) 400L else 60L)
    if (search) constraints.prepare(context)
    result = withContext(if (scanning || duplicates) Dispatchers.IO else Dispatchers.Default) {
      if (duplicates) copies(stats) { done, total -> progress = done to total }
      else matches(stats, page, suggestion, sort, query, constraints, recognition, stopped, { result = it }) { done, total -> progress = done to total }
    }
    running = false
  }
  val complete = ready && !fields && search && folder != null && !running && !stopped.get() &&
    state.stats?.skipped == false && result?.skipped == 0 && result?.invalid == false &&
    SettingsStore.get(context).recording
  val raw = result?.rows
  var onlyNew by remember(folder) { mutableStateOf(false) }
  var marked by remember(folder) { mutableStateOf(0) }
  var saving by remember(folder) { mutableStateOf(false) }
  var shelf by remember(folder) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val seen = remember { context.getSharedPreferences("seen_folders", android.content.Context.MODE_PRIVATE) }
  val changes by produceState<StorageRows?>(null, raw, folder, complete, marked) {
    value = null
    if (complete && raw != null && folder != null) value = withContext(Dispatchers.Default) {
      val known = seen.getStringSet(folder.id, null) ?: return@withContext null
      StorageRows(raw.items.filter { it.stamp() !in known })
    }
  }
  val rows = if (onlyNew && complete) changes ?: raw else raw
  var selection by remember(stopped) { mutableStateOf(emptyMap<String, StorageItem>()) }
  var keepers by remember(result) { mutableStateOf(emptyMap<Copies, StorageItem>()) }
  fun keeper(file: StorageItem) = result?.groups?.get(file)?.let { keepers[it] ?: it.keep }
  val picking = selection.isNotEmpty()
  var pending by remember(stopped) { mutableStateOf<List<StorageItem>?>(null) }
  var options by remember(stopped) { mutableStateOf<StorageItem?>(null) }
  var preview by remember(stopped) { mutableStateOf<StorageItem?>(null) }
  fun toggle(item: StorageItem) {
    if (item.folder || keeper(item) == item) return
    selection = if (item.path in selection) selection - item.path else selection + (item.path to item)
  }
  fun back() {
    if (picking) selection = emptyMap() else onBack()
  }
  BackHandler(picking) { back() }
  val aqua = LocalAqua.current
  val count = if (apps) stats?.applications?.size else rows?.size
  val bytes = if (onlyNew && rows === changes) remember(rows) { rows?.items?.sumOf { it.bytes } } else result?.bytes
  Scaffold(
    modifier = modifier.imePadding(),
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      CompactBar(
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(if (picking) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        title = {
          if (fields && !picking) SearchField(text, request == null) {
            text = it
            list.requestScrollToItem(0)
          } else Column {
            Text(
              if (picking) stringResource(R.string.selected_count, selection.size) else folder?.title ?: stringResource(page.title),
              maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (count != null) {
              val summary = when {
                picking -> formatSize(selection.values.sumOf { it.bytes })
                apps -> stringResource(R.string.storage_packages)
                duplicates -> stringResource(R.string.storage_extras, formatSize(bytes ?: 0L))
                else -> pluralStringResource(R.plurals.items_count, count, count) +
                  if (bytes != null && bytes > 0) " · " + formatSize(bytes) else ""
              }
              Text(summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        },
        actions = {
          if (!picking) {
            if (search && !fields) IconButton(onClick = { editing = true }) {
              Icon(Icons.Rounded.Edit, stringResource(R.string.smart_save))
            }
            val review = result?.media
            if (onReview != null && !review.isNullOrEmpty()) IconButton(
              enabled = ready, onClick = { onReview(review) },
            ) {
              Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.storage_review))
            }
            if (!apps && !duplicates) Order(sort) {
              sort = it
              list.requestScrollToItem(0)
            }
            IconButton(onClick = viewModel::refresh, enabled = !state.loading && !state.busy) {
              Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan))
            }
          }
        },
      )
    },
    bottomBar = {
      if (picking) {
        Actions(selection.values.toList(), ready, onBrowse) { pending = selection.values.toList() }
      } else if (state.batch.isNotEmpty()) {
        Batch(state.batch, viewModel, ready)
      }
    },
  ) { insets ->
    Column(Modifier.fillMaxSize().ground().padding(insets), horizontalAlignment = Alignment.CenterHorizontally) {
      if (search && !picking) {
        if (complete && folder != null && raw != null) {
          Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            changes?.let { fresh ->
              FilterChip(onlyNew, { onlyNew = !onlyNew; list.requestScrollToItem(0) },
                label = { Text(stringResource(R.string.just_added) + " · " + fresh.size) })
              if (fresh.isNotEmpty()) TextButton({ shelf = true }) { Text(stringResource(R.string.shelf_add)) }
              if (shelf) com.local.filemanager.ui.browser.Shelf(fresh.items.map { it.path }, null, { shelf = false })
            }
            TextButton({
              saving = true
              scope.launch {
                try {
                  val stamps = withContext(Dispatchers.Default) { raw.items.mapTo(hashSetOf()) { it.stamp() } }
                  if (SettingsStore.get(context).recording && raw === result?.rows &&
                    SettingsStore.get(context).folders.value.contains(folder)) {
                    seen.edit().putStringSet(folder.id, stamps).apply()
                    marked++
                    onlyNew = false
                  }
                } finally { saving = false }
              }
            }, enabled = !saving && changes?.isEmpty() != true) { Text(stringResource(R.string.mark_seen)) }
          }
        }
        if (fields) Choices(query, valid = result?.invalid == false, skips = stats?.skips.orEmpty(), folder = {
          Smart(query, folder) {
            if (it == null) onBack()
            else {
              id = it.id
              editing = false
            }
          }
        }) {
          text = it.text
          type = it.type
          date = it.modified
          size = it.size
          contents = it.contents
          ocr = it.ocr
          pattern = it.pattern
          encoded = it.rules.encoded()
          list.requestScrollToItem(0)
        }
        if (ocr) Row(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OcrButton(pack, Modifier.weight(1f, fill = false))
          if (running && progress.second > 0) {
            Text(stringResource(R.string.storage_usage, progress.first.toString(), progress.second.toString()),
              style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { stopped.set(true) }) { Text(stringResource(R.string.delete_cancel)) }
          }
        }
        if (!fields) Text(summary(query), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (fields && count != null && count > 0) Text(
          pluralStringResource(R.plurals.items_count, count, count) + " · " + formatSize(bytes ?: 0L),
          Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 8.dp),
          style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (page == StoragePage.Recent || page.reviewHint != null) Text(
        stringResource(page.reviewHint ?: R.string.last_week), Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 10.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (state.loading || state.busy) LoadingBar(Modifier.fillMaxWidth())
      if (duplicates && !rows.isNullOrEmpty()) {
        Row(
          Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(stringResource(R.string.storage_protect), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
          if (!picking) TextButton(
            enabled = ready,
            modifier = Modifier.crystal(),
            onClick = {
              selection = rows.items.filterNot { keeper(it) == it }.associateBy { it.path }
            },
          ) { Text(stringResource(R.string.storage_select_copies)) }
        }
      }
      if (stats?.skipped == true || (result?.skipped ?: 0) > 0) Text(
        stringResource(R.string.search_skipped), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
      )
      Box(Modifier.widthIn(max = 760.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
          !state.hasAccess -> Text(stringResource(R.string.permission_denied), Modifier.padding(24.dp))
          state.loading && (stats == null || early != null && rows.isNullOrEmpty()) -> Scanning(state)
          stats == null -> Text(stringResource(R.string.analysis_failed), Modifier.padding(24.dp))
          page.reviewHint != null && suggestions == null -> CircularProgressIndicator()
          result?.invalid == true -> Text(stringResource(R.string.search_invalid), color = MaterialTheme.colorScheme.error)
          count == 0 && stopped.get() -> Text(stringResource(R.string.ocr_stopped))
          count == 0 -> Text(stringResource(when {
            apps -> R.string.no_apps
            page == StoragePage.Recent -> R.string.no_recent_files
            page == StoragePage.Large -> R.string.analysis_no_large_files
            page != StoragePage.Search && !duplicates -> R.string.storage_empty
            duplicates -> R.string.storage_no_duplicates
            else -> R.string.search_no_match
          }))
          (duplicates || scanning) && rows == null -> Column(
            Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator()
            Text(stringResource(R.string.storage_checking))
            if (!ocr && progress.second > 0) Text(stringResource(R.string.storage_usage, progress.first.toString(), progress.second.toString()))
          }
          apps -> Applications(stats)
          rows == null -> CircularProgressIndicator()
          else -> {
            val browser = BrowserUiState(entries = rows, selectedPaths = selection.keys, busy = !ready)
            var base by remember(stopped) { mutableStateOf(emptyMap<String, StorageItem>()) }
            LazyVerticalGrid(
              columns = GridCells.Fixed(1),
              state = list,
              verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 3.dp),
              modifier = Modifier.fillMaxSize().range(list, browser, inset = false, select = { start, end, before ->
                if (start == end && selection.keys == before) base = selection
                val remove = rows[start].path in before
                val changed = base.toMutableMap()
                for (i in minOf(start, end)..maxOf(start, end)) {
                  val file = rows.items[i]
                  if (file.folder || keeper(file) == file) continue
                  if (remove) changed.remove(file.path) else changed[file.path] = file
                }
                selection = changed
              }, hold = { options = rows.items[it] }),
            ) {
              items(rows.size, key = { rows[it].path }) { index ->
                val item = rows.items[index]
                val entry = rows[index]
                val group = result?.groups?.get(item)
                val hit = result?.hits?.get(item)
                val keeping = keeper(item) == item
                Column {
                  if (group?.keep == item) {
                    Text(
                      stringResource(R.string.storage_group, group.files.size, formatSize(group.extra)),
                      Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp),
                      style = MaterialTheme.typography.labelLarge,
                    )
                  }
                  ResultRow(
                    index, entry, item.parent.removePrefix(viewModel.root).trimStart('/'), ready || early != null, compact, picking,
                    selected = entry.path in selection,
                    cleanup = page.reviewHint != null,
                    onSelect = { toggle(item) },
                    onOptions = { options = item },
                    onPreview = { preview = item },
                    hit = hit,
                    onOpen = {
                      when {
                        item.folder -> onBrowse(entry.path)
                        hit != null && onMatch != null && !photoImage(entry.name) -> onMatch(entry.path, hit.line, query.ocr)
                        else -> onOpen(entry, rows)
                      }
                    },
                    onDelete = { pending = listOf(item) },
                    kept = keeping,
                    onKeep = if (group == null) null else ({
                      keepers = keepers + (group to item)
                      selection = selection - item.path
                    }),
                  )
                }
              }
            }
            if (!duplicates) FastScroll(list, rows, sort, 0, emptyMap(), Modifier.align(Alignment.TopEnd))
          }
        }
      }
    }
  }
  options?.let { item ->
    val changeable = !item.folder && keeper(item) != item
    FileOptions(
      item = item,
      dismiss = { options = null },
      browse = onBrowse,
      preview = {
        options = null
        preview = item
      },
      move = if (changeable) ({
        options = null
        pending = listOf(item)
      }) else null,
      select = if (changeable) ({ toggle(item) }) else null,
    )
  }
  preview?.let { item ->
    val index = remember(result, item) { rows?.items?.indexOf(item) ?: -1 }
    if (rows != null && index >= 0) {
      val nearby = result?.groups?.get(item)?.files
        ?: rows.items.subList(maxOf(0, index - 64), minOf(rows.size, index + 65))
      QuickLook(
        entries = remember(nearby) { StorageRows(nearby) },
        start = item.path,
        onDismiss = { preview = null },
        onOpen = { preview = null; onOpen(it, rows) },
        selected = selection.keys,
        keeper = keeper(item)?.path,
        onSelect = if (ready) ({ path -> nearby.find { it.path == path }?.let(::toggle) }) else null,
      )
    }
  }
  pending?.let { items ->
    Confirm(items, ready, { pending = null }) {
      pending = null
      selection = emptyMap()
      val checks = if (duplicates) items.mapNotNull { item -> keeper(item)?.let { item to it } }.toMap() else null
      viewModel.move(items, checks, page.takeIf { it.reviewHint != null })
    }
  }
}

@Composable
private fun ResultRow(
  index: Int,
  entry: FileEntry,
  parent: String,
  ready: Boolean,
  compact: Boolean,
  picking: Boolean,
  hit: Hit?,
  selected: Boolean,
  cleanup: Boolean,
  onSelect: () -> Unit,
  onOptions: () -> Unit,
  onPreview: () -> Unit,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
  kept: Boolean,
  onKeep: (() -> Unit)?,
) {
  val label = stringResource(when {
    !picking -> R.string.more_options
    selected -> R.string.deselect_item
    else -> R.string.select_item
  })
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  val shape = RoundedCornerShape(if (aqua) 0.dp else 20.dp)
  val enabled = ready && (!picking || !entry.isDirectory)
  val glass = LocalGlass.current
  val fill = if (selected) colors.secondaryContainer else if (aqua) stripe(index) else colors.surfaceContainerLow
  Row(
    Modifier.padding(horizontal = if (aqua) 0.dp else 12.dp).fillMaxWidth().clip(shape).crystal(shape)
      .background(if (selected) fill else fill.panel())
      .semantics {
        if (picking) this.selected = selected
        if (enabled && !(picking && kept)) onLongClick(label) {
          if (picking) onSelect() else onOptions()
          true
        }
      }
      .clickable(enabled = enabled && !(picking && kept), onClick = if (picking) onSelect else onOpen)
      .padding(start = 12.dp, end = 6.dp, top = if (compact) 2.dp else 8.dp, bottom = if (compact) 2.dp else 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (entry.isDirectory) FolderRowIcon(Modifier.size(42.dp)) else {
      val icon = Modifier.size(if (compact || aqua) 36.dp else 44.dp)
      val look = stringResource(R.string.quick_look) + " · " + entry.name
      Thumbnail(entry, if (picking || photoImage(entry.name)) icon else icon.clip(RoundedCornerShape(if (aqua) 2.dp else 12.dp))
        .semantics { contentDescription = look }
        .clickable(enabled = enabled, role = Role.Button, onClick = onPreview))
    }
    Column(Modifier.weight(1f)) {
      Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      if (cleanup && entry.lastModified > 0) Text(
        remember(entry.lastModified) { formatDate(entry.lastModified) },
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
      )
      Text(
        parent.ifEmpty { stringResource(R.string.cat_internal_storage) },
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
      )
      if (hit != null) {
        Text(
          buildAnnotatedString {
            append(hit.line.toString() + " · ")
            val prefix = length
            append(hit.excerpt)
            if (hit.end > hit.start) addStyle(
              SpanStyle(background = colors.primaryContainer, color = colors.onPrimaryContainer),
              prefix + hit.start, prefix + hit.end,
            )
          },
          style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
          maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
      }
      if (onKeep != null) {
        FilterChip(
          selected = kept, onClick = onKeep, enabled = ready,
          label = { Text(stringResource(if (kept) R.string.storage_kept else R.string.storage_keep)) },
          leadingIcon = if (kept) ({ CheckGlyph() }) else null,
        )
      }
    }
    Text(formatSize(entry.sizeBytes), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    if (entry.isDirectory) ChevronRightGlyph(Modifier.padding(12.dp))
    else if (cleanup) {
      val action = stringResource(if (selected) R.string.deselect_item else R.string.select_item) + " · " + entry.name
      IconToggleButton(
        checked = selected, enabled = ready, onCheckedChange = { onSelect() },
        modifier = Modifier.crystal().semantics { contentDescription = action },
      ) { SelectionCheckGlyph(selected) }
    } else if (kept) Box(Modifier.size(48.dp))
    else if (picking) SelectionCheckGlyph(selected, Modifier.padding(12.dp).size(24.dp))
    else IconButton(onClick = onDelete, enabled = ready, modifier = if (glass) Modifier.crystal() else Modifier) {
      Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.bin_move) + " · " + entry.name)
    }
  }
}

@Composable
private fun Order(sort: SortOption, select: (SortOption) -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  val description = stringResource(sortLabelRes(sort))
  Box {
    IconButton(onClick = { expanded = true }, modifier = Modifier.semantics { stateDescription = description }) {
      Icon(Icons.Rounded.Sort, stringResource(R.string.sort))
    }
    ActionMenu(expanded, { expanded = false }) {
      for (option in listOf(SortOption.SizeLargest, SortOption.SizeSmallest, SortOption.DateNewest,
        SortOption.DateOldest, SortOption.NameAsc, SortOption.NameDesc)) {
        DropdownMenuItem(
          text = { Text(stringResource(sortLabelRes(option))) },
          trailingIcon = { if (option == sort) CheckGlyph() },
          onClick = { expanded = false; select(option) },
        )
      }
    }
  }
}

@Composable
private fun Applications(stats: AnalysisStats) {
  val context = LocalContext.current
  var options by remember(stats) { mutableStateOf<InstalledApp?>(null) }
  options?.let { app -> AppOptions(app.name, app.packageName) { options = null } }
  val aqua = LocalAqua.current
  LazyColumn(Modifier.fillMaxSize().padding(horizontal = if (aqua) 0.dp else 12.dp),
    verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 3.dp)) {
    itemsIndexed(stats.applications, key = { _, app -> app.packageName }) { index, app ->
      CatalogRow(index, stats.applications.size, MaterialTheme.colorScheme.surfaceContainer.panel(),
        leadingContent = { AppIcon(app.packageName) },
        supportingContent = { Text(app.packageName, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        trailingContent = { Text(formatSize(app.bytes)) },
        onClick = { manage(context, app.packageName) },
        onLongClick = { options = app },
        onLongClickLabel = stringResource(R.string.more_options),
      ) { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
  }
}

private fun manage(context: Context, packageName: String) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val opened = runCatching {
      context.getSystemService(StorageManager::class.java)?.getManageSpaceActivityIntent(packageName, 0)?.send()
    }.getOrNull()
    if (opened != null) return
  }
  runCatching {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
  }.onFailure { Toast.makeText(context, R.string.app_details_error, Toast.LENGTH_SHORT).show() }
}
