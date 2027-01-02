package com.local.filemanager.ui.browser

import android.content.Context
import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.R
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.data.ArchiveLocked
import com.local.filemanager.data.Batch
import com.local.filemanager.data.NameProblem
import com.local.filemanager.data.Rename
import com.local.filemanager.data.RenameResultSet
import com.local.filemanager.data.CompressOutcome
import com.local.filemanager.data.ArchiveJobs
import com.local.filemanager.data.Trash
import com.local.filemanager.data.TrashItem
import com.local.filemanager.data.Undo
import com.local.filemanager.data.EntryProperties
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.ancestor
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.localEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SearchResult
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.Companions
import com.local.filemanager.transfer.Paste
import com.local.filemanager.transfer.TransferService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

enum class SortOption { NameAsc, NameDesc, DateNewest, DateOldest, SizeLargest, SizeSmallest, CountMost, CountLeast, Captured }

enum class SearchType(val label: Int) {
  Any(R.string.properties_type),
  Files(R.string.search_files),
  Folders(R.string.search_folders),
  Images(R.string.cat_images),
  Video(R.string.cat_video),
  Audio(R.string.cat_audio),
  Documents(R.string.cat_documents),
  Code(R.string.search_code),
  Archives(R.string.cat_archives),
  Packages(R.string.cat_apks),
}

enum class Modified(val label: Int, val days: Int) {
  Anytime(R.string.properties_modified, 0),
  Day(R.string.search_day, 1),
  Week(R.string.search_week, 7),
  Month(R.string.search_month, 30),
}

data class Filters(val type: SearchType = SearchType.Any, val modified: Modified = Modified.Anytime) {
  val active get() = type != SearchType.Any || modified != Modified.Anytime

  fun matches(entry: FileEntry, now: Long): Boolean {
    if (modified.days > 0 && entry.lastModified < now - modified.days * 86_400_000L) return false
    if (type == SearchType.Any) return true
    if (entry.isDirectory) return type == SearchType.Folders
    if (type == SearchType.Files) return true
    return when (fileKindFor(entry.name)) {
      FileKind.Image -> type == SearchType.Images
      FileKind.Audio -> type == SearchType.Audio
      FileKind.Video -> type == SearchType.Video
      FileKind.Text, FileKind.Document, FileKind.Spreadsheet, FileKind.Presentation -> type == SearchType.Documents
      FileKind.Code -> type == SearchType.Code
      FileKind.Archive -> type == SearchType.Archives
      FileKind.Apk -> type == SearchType.Packages
      FileKind.Other -> false
    }
  }
}

data class BrowserSegment(val name: String, val path: String)

enum class FolderError { Missing, Unreadable }

enum class RenameError { InvalidName, AlreadyExists, Failed }

data class RenameDialogState(
  val path: String,
  val originalName: String,
  val input: String,
  val creating: Boolean = false,
  val isDirectory: Boolean = false,
  val error: RenameError? = null,
  val busy: Boolean = false,
)

/** Pending delete confirmation; [names] lines up with [paths]. */
data class DeleteDialogState(
  val paths: List<String>,
  val names: List<String>,
  val includesFolders: Boolean,
  val reviewed: Map<String, FileEntry>,
) {
  /** Set when exactly one item is being deleted, so the dialog can name it. */
  val singleName: String? get() = if (paths.size == 1) names.firstOrNull() else null
}

/** Contents of the Properties dialog; [entries] is empty while sizes are still being measured. */
data class PropertiesDialogState(
  val entries: List<EntryProperties> = emptyList(),
  val loading: Boolean = true,
)

/** One-off feedback from file operations, turned into a snackbar by the screen. */
sealed interface BrowserEvent {
  data class ClipboardChanged(val cut: Boolean, val count: Int) : BrowserEvent
  data object ClipboardCleared : BrowserEvent
  class Renamed internal constructor(
    val newName: String, internal val action: Undo.Action?, val count: Int = 1, val failed: Int = 0,
  ) : BrowserEvent
  data class Trashed(val items: List<TrashItem>, val failed: Int) : BrowserEvent
  data class Restored(val failed: Int) : BrowserEvent
  data class Extracted(val folder: String?, val source: String) : BrowserEvent
  data class Compressed(val outcome: CompressOutcome) : BrowserEvent
  data object Busy : BrowserEvent
}

data class BrowserUiState(
  val path: String = "",
  val isRoot: Boolean = true,
  val folderName: String = "",
  val segments: List<BrowserSegment> = emptyList(),
  val entries: List<FileEntry> = emptyList(),
  val storage: StorageInfo = StorageInfo(0L, 0L, 0L),
  val loading: Boolean = true,
  val revision: Int = 0,
  val error: FolderError? = null,
  val query: String = "",
  val recursive: Boolean = false,
  val added: Boolean = false,
  val source: String? = null,
  val sources: List<String> = emptyList(),
  val filters: Filters = Filters(),
  val searching: Boolean = false,
  val truncated: Boolean = false,
  val skipped: Boolean = false,
  val skips: Map<String, Int> = emptyMap(),
  val sort: SortOption = SortOption.NameAsc,
  val measured: Map<String, Long> = emptyMap(),
  val measuring: Boolean = false,
  val grid: Boolean = false,
  val hasAccess: Boolean = true,
  /** Paths of the rows currently selected in multi-select mode. */
  val selectedPaths: Set<String> = emptySet(),
  /** True while a copy / cut / paste / rename / delete / compress is running in the background. */
  val busy: Boolean = false,
  val archive: Int? = null,
  val zipPasswordError: Boolean? = null,
  val renameDialog: RenameDialogState? = null,
  val deleteDialog: DeleteDialogState? = null,
  val propertiesDialog: PropertiesDialogState? = null,
) {
  val filtering get() = query.isNotBlank() || filters.active

  val selectedEntries: List<FileEntry>
    get() = entries.filter { it.path in selectedPaths }

  fun included(path: String): String? = if (recursive) path.ancestor(selectedPaths) else null

  val selectable get() = !loading && !searching && !busy && !truncated && entries.isNotEmpty()

  val allSelected: Boolean
    get() = selectedPaths.isNotEmpty() && entries.all {
      it.path in selectedPaths || included(it.path) != null
    }
}

class BrowserViewModel(
  private val repository: FileRepository,
  startPath: String?,
  private val settings: SettingsStore,
  arrivals: Boolean = false,
) : ViewModel() {

  private val hidden = settings.hidden
  private val rootPath: String = repository.root.absolutePath
  private val currentPath = startPath?.let { File(it).normalize() }
    ?.takeIf { it.startsWith(repository.root) && !Trash.reserved(it.path) && !FileOperations.staging(it.path) }?.absolutePath ?: rootPath

  private val defaultSort = if (currentPath == File(rootPath, Environment.DIRECTORY_DOWNLOADS).path) {
    SortOption.DateNewest
  } else SortOption.NameAsc
  private val names = Collator.getInstance().apply {
    strength = Collator.SECONDARY
    (this as? RuleBasedCollator)?.setNumericCollation(true)
    freeze()
  }
  private val savedSort = settings.order(currentPath)
  private var rawEntries: List<FileEntry>? = null
  private var ordered: Job? = null
  private companion object {
    data class Recent(val path: String, val sort: SortOption, val hidden: Boolean, val version: String, val rows: List<FileEntry>)
    @Volatile var recent: Recent? = null
  }
  private var matches: List<FileEntry>? = null
  private var lookup: Job? = null
  private var archiveJob: Job? = null

  private val _uiState = MutableStateFlow(
    BrowserUiState(
      path = currentPath,
      added = arrivals,
      grid = settings.grid(currentPath),
      sort = SortOption.entries.firstOrNull { it.name == savedSort } ?: defaultSort,
      isRoot = currentPath == rootPath,
      folderName = File(currentPath).name,
      segments = repository.relativeSegments(currentPath).map { BrowserSegment(it.first, it.second) },
    ),
  )
  val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

  private val _events = Channel<BrowserEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  init {
    viewModelScope.launch {
      kotlinx.coroutines.flow.combine(hidden, settings.omissions) { show, skipped -> show to skipped }.collect {
        reload(showLoading = true)
      }
    }
  }

  fun resume() {
    if (!_uiState.value.loading || lookup?.isActive != true || !repository.hasStorageAccess()) refresh()
  }

  fun refresh() = reload(showLoading = false)

  fun setQuery(query: String) {
    if (query != _uiState.value.query) browse(query, _uiState.value.recursive)
  }

  fun filter(filters: Filters) {
    val state = _uiState.value
    if (state.filters != filters) browse(state.query, state.recursive, filters = filters)
  }

  fun clearSearch() {
    browse("", _uiState.value.recursive, filters = Filters())
  }

  fun recursive(enabled: Boolean) {
    if (enabled != _uiState.value.recursive) browse(_uiState.value.query, enabled)
  }

  fun more() {
    val all = matches ?: return
    _uiState.update { state ->
      val end = (state.entries.size * 2).coerceAtLeast(2048).coerceAtMost(all.size)
      state.copy(entries = all.subList(0, end), truncated = end < all.size)
    }
  }

  fun toggleGrid() {
    val state = _uiState.value
    settings.layout(currentPath, !state.grid, state.sort.takeUnless { it == defaultSort }?.name)
    _uiState.update { it.copy(grid = !state.grid) }
  }

  fun reset() {
    settings.defaults(currentPath)
    _uiState.update { it.copy(grid = settings.grid(currentPath)) }
    setSort(SortOption.entries.firstOrNull { it.name == settings.order(currentPath) } ?: defaultSort, persist = false)
  }

  fun arrivals(added: Boolean, source: String?) {
    val state = _uiState.value
    if (state.busy || state.searching) return
    _uiState.update { it.copy(added = added, source = source, selectedPaths = emptySet()) }
    if (added != state.added) reload(showLoading = true)
    else browse(state.query, state.recursive)
  }

  internal suspend fun measure(sizes: Boolean) {
    ordered?.join()
    val state = _uiState.value
    if (state.loading || state.searching || state.added) return
    val date = state.sort == SortOption.Captured
    val folders = sizes && state.sort in setOf(SortOption.SizeLargest, SortOption.SizeSmallest) && !state.recursive
    if (!date && !folders && state.measured.isEmpty()) return
    val rows = matches ?: rawEntries ?: state.entries
    _uiState.update { it.copy(measuring = date || folders) }
    try {
      val (values, orderedRows) = withContext(Dispatchers.IO) {
        val values = if (date || folders) measureRows(rows, date, hidden.value, settings) else emptyMap()
        values to sorted(rows, state.sort, values)
      }
      val now = _uiState.value
      if (state.revision != now.revision || state.sort != now.sort || state.query != now.query || state.filters != now.filters) return
      val visible = when {
        matches != null -> { matches = orderedRows; orderedRows.take(now.entries.size) }
        rawEntries != null -> {
          rawEntries = orderedRows
          filter(orderedRows, state.query, state.filters, System.currentTimeMillis())
        }
        else -> orderedRows
      }
      _uiState.update { it.copy(entries = visible, measured = values) }
    } finally { _uiState.update { it.copy(measuring = false) } }
  }

  fun setSort(sort: SortOption) = setSort(sort, persist = true)

  internal fun arrange(sort: SortOption) = setSort(sort, persist = false)

  private fun setSort(sort: SortOption, persist: Boolean) {
    if (_uiState.value.added) arrivals(false, null)
    if (sort == _uiState.value.sort) return
    if (persist) settings.layout(currentPath, _uiState.value.grid, sort.takeUnless { it == defaultSort }?.name)
    ordered?.cancel()
    val previous = rawEntries
    val deep = matches
    val state = _uiState.value
    _uiState.update { it.copy(sort = sort, measured = emptyMap()) }
    ordered = viewModelScope.launch {
      val (all, visible) = withContext(Dispatchers.Default) {
        val all = (deep ?: previous)?.let { sorted(it, sort) }
        val visible = when {
          deep != null -> all.orEmpty().take(state.entries.size)
          previous != null -> filter(all.orEmpty(), state.query, state.filters, System.currentTimeMillis())
          else -> sorted(state.entries, sort)
        }
        all to visible
      }
      if (_uiState.value.entries !== state.entries) return@launch
      if (deep != null) matches = all else if (previous != null) rawEntries = all
      _uiState.update { it.copy(entries = visible) }
    }
  }

  // ---- Selection & clipboard ----

  fun range(anchor: Int, end: Int, before: Set<String>) {
    val state = _uiState.value
    if (state.busy || state.searching || state.renameDialog != null || state.deleteDialog != null) return
    val entries = state.entries
    if (anchor !in entries.indices || end !in entries.indices) return
    val remove = entries[anchor].path in before
    val paths = before.toMutableSet()
    for (i in minOf(anchor, end)..maxOf(anchor, end)) {
      if (remove) paths.remove(entries[i].path) else paths.add(entries[i].path)
    }
    if (state.recursive) paths.removeAll { it.ancestor(paths) != null }
    _uiState.update { it.copy(selectedPaths = paths) }
  }

  fun toggleEntry(path: String) {
    val state = _uiState.value
    if (state.busy || state.renameDialog != null || state.deleteDialog != null) return
    if (state.included(path) != null || state.entries.none { it.path == path }) return
    val next = state.selectedPaths.toMutableSet()
    if (!next.remove(path)) {
      if (state.recursive) {
        next.removeAll { it.startsWith("$path/") }
      }
      next.add(path)
    }
    _uiState.update { it.copy(selectedPaths = next) }
  }

  fun choose(paths: Set<String>) {
    val state = _uiState.value
    if (state.busy || state.searching || state.renameDialog != null || state.deleteDialog != null) return
    val current = state.entries.mapNotNullTo(mutableSetOf()) { it.path.takeIf(paths::contains) }
    if (state.recursive) current.removeAll { it.ancestor(current) != null }
    _uiState.update { it.copy(selectedPaths = current) }
  }

  fun selectAll() {
    val state = _uiState.value
    if (!state.selectable || state.renameDialog != null || state.deleteDialog != null) return
    val paths = state.entries.mapTo(mutableSetOf()) { it.path }
    val selection = if (state.recursive) paths.filterNotTo(mutableSetOf()) { it.ancestor(paths) != null } else paths
    _uiState.update { it.copy(selectedPaths = selection) }
  }

  fun invert() {
    val state = _uiState.value
    if (!state.selectable || state.renameDialog != null || state.deleteDialog != null) return
    val excluded = state.selectedPaths.toMutableSet()
    if (state.recursive) {
      // selecting an ancestor would include the original match again
      for (path in state.selectedPaths) {
        var parent = File(path).parentFile
        while (parent != null && excluded.add(parent.path)) parent = parent.parentFile
      }
    }
    val paths = state.entries.mapNotNullTo(mutableSetOf()) { entry ->
      entry.path.takeUnless { it in excluded || state.included(it) != null }
    }
    if (state.recursive) paths.removeAll { it.ancestor(paths) != null }
    _uiState.update { it.copy(selectedPaths = paths) }
  }

  fun clearSelection() {
    _uiState.update { if (it.selectedPaths.isEmpty()) it else it.copy(selectedPaths = emptySet()) }
  }

  internal fun transfer(context: Context, selection: FileClipboardState, destination: String): Boolean {
    val selected = _uiState.value.selectedPaths
    if (selected != selection.paths.toSet()) return false
    val queued = Paste.request(context, selection, File(destination)) ?: return false
    viewModelScope.launch {
      if (queued.await() && _uiState.value.selectedPaths == selected) clearSelection()
    }
    return true
  }

  fun copySelected() = putSelectionOnClipboard(cut = false)

  fun cutSelected() = putSelectionOnClipboard(cut = true)

  private fun putSelectionOnClipboard(cut: Boolean) {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val entries = state.selectedEntries
    if (entries.isEmpty()) return
    val paths = entries.map { it.path }
    rememberCopy(repository.context, paths)
    if (cut) FileClipboard.cut(paths) else FileClipboard.copy(paths)
    _uiState.update { it.copy(selectedPaths = emptySet()) }
    send(BrowserEvent.ClipboardChanged(cut = cut, count = paths.size))
  }

  fun clearClipboard() {
    if (_uiState.value.busy) {
      send(BrowserEvent.Busy)
      return
    }
    if (!FileClipboard.state.value.isActive) return
    FileClipboard.clear()
    send(BrowserEvent.ClipboardCleared)
  }

  /** Pastes the clipboard into the folder currently shown by this screen. */
  fun pasteHere(context: Context) {
    val state = _uiState.value
    if (!repository.hasStorageAccess() || state.error != null) return refresh()
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val clipboard = FileClipboard.state.value
    if (!clipboard.isActive) return
    if (TransferService.enqueue(context, clipboard, File(currentPath))) {
      clearSelection()
    } else {
      send(BrowserEvent.Busy)
    }
  }

  // ---- Rename ----

  fun create(directory: Boolean) {
    _uiState.update {
      it.copy(renameDialog = RenameDialogState(currentPath, "", creating = true, input = "", isDirectory = directory))
    }
  }

  internal suspend fun rename(changes: List<Rename>): RenameResultSet {
    val error = when {
      _uiState.value.busy -> NameProblem.Busy
      !repository.hasStorageAccess() -> NameProblem.Failed
      else -> null
    }
    if (error != null) return RenameResultSet(emptyList(), changes.map { it.copy(problem = error) })
    _uiState.update { it.copy(busy = true) }
    try {
      return apply(changes)
    } finally {
      _uiState.update { it.copy(busy = false, selectedPaths = emptySet()) }
      reload(showLoading = false)
    }
  }

  private suspend fun apply(changes: List<Rename>) = com.local.filemanager.data.RenameLog.run(repository, changes)

  fun startRename(entry: FileEntry) {
    val state = _uiState.value
    if (state.busy || state.renameDialog != null || entry !in state.selectedEntries) return
    _uiState.update {
      it.copy(
        renameDialog = RenameDialogState(
          path = entry.path,
          originalName = entry.name,
          input = entry.name,
          isDirectory = entry.isDirectory,
        ),
      )
    }
  }

  fun setRenameInput(input: String) {
    _uiState.update { state ->
      val dialog = state.renameDialog ?: return@update state
      if (dialog.busy) return@update state
      state.copy(renameDialog = dialog.copy(input = input, error = null))
    }
  }

  fun dismissRenameDialog() {
    val state = _uiState.value
    val dialog = state.renameDialog ?: return
    if (dialog.busy) return
    _uiState.update { it.copy(renameDialog = null) }
  }

  fun confirmRename() {
    val state = _uiState.value
    val dialog = state.renameDialog ?: return
    if (state.busy || dialog.busy || state.searching) return
    if (!dialog.creating && dialog.path !in state.selectedPaths) return dismissRenameDialog()
    if (!dialog.creating && TransferService.inUse(dialog.path)) {
      dismissRenameDialog()
      return send(BrowserEvent.Busy)
    }
    val source = File(dialog.path)
    if (!source.exists()) {
      updateRenameError(RenameError.Failed)
      return
    }
    val newName = dialog.input.trim()
    if (!dialog.creating && newName == dialog.originalName) {
      _uiState.update { it.copy(renameDialog = null) }
      return
    }
    val parent = if (dialog.creating) source else source.parentFile
    if (!FileOperations.isValidName(newName) || Trash.reserved(File(parent, newName).path)) {
      updateRenameError(RenameError.InvalidName)
      return
    }
    if (dialog.creating) {
      _uiState.update { it.copy(busy = true, renameDialog = dialog.copy(busy = true)) }
      viewModelScope.launch {
        val error = withContext(Dispatchers.IO) {
          val target = File(source, newName)
          val created = runCatching {
            if (dialog.isDirectory) target.mkdir() else target.createNewFile()
          }.getOrDefault(false)
          when {
            created -> null
            target.exists() -> RenameError.AlreadyExists
            else -> RenameError.Failed
          }
        }
        if (error != null) {
          updateRenameError(error)
        } else {
          if (!dialog.isDirectory) repository.notifyFilesChanged(listOf(File(source, newName).absolutePath))
          _uiState.update { it.copy(busy = false, renameDialog = null) }
          reload(showLoading = false)
        }
      }
      return
    }
    if (File(source.parentFile, newName).let { it.exists() && !com.local.filemanager.data.alias(source, it) }) {
      updateRenameError(RenameError.AlreadyExists)
      return
    }
    _uiState.update {
      it.copy(busy = true, renameDialog = dialog.copy(error = null, busy = true))
    }
    viewModelScope.launch {
      val paired = !dialog.isDirectory && (Companions.photo(source.name) || fileKindFor(source.name) in setOf(FileKind.Video, FileKind.Audio))
      val reviewed = withContext(Dispatchers.IO) {
        val rows = listOf(Rename(source, newName))
        if (paired) Companions.rename(rows, listOf(source.path)) else rows
      }
      if (reviewed == null) {
        _uiState.update { it.copy(busy = false, renameDialog = dialog) }
        return@launch
      }
      val result = apply(reviewed)
      if (result.undo.isEmpty()) {
        updateRenameError(if (result.failed.any { it.problem == NameProblem.Conflict }) RenameError.AlreadyExists else RenameError.Failed)
      } else {
        _uiState.update { it.copy(busy = false, renameDialog = null) }
        reload(showLoading = false)
        send(BrowserEvent.Renamed(newName, result.action, result.undo.size, result.failed.size))
      }
    }
  }

  private fun updateRenameError(error: RenameError) {
    _uiState.update { state ->
      val dialog = state.renameDialog ?: return@update state
      state.copy(busy = false, renameDialog = dialog.copy(error = error, busy = false))
    }
  }

  // ---- Delete / Compress / Properties ----

  fun startDelete() {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val entries = state.selectedEntries
    if (entries.isEmpty()) return
    viewModelScope.launch {
      val reviewed = withContext(Dispatchers.IO) {
        entries.mapNotNull { item ->
          File(item.path).localEntry()?.takeIf { current ->
            current.isDirectory == item.isDirectory &&
              (item.inode == 0L || current.inode == item.inode && current.changed == item.changed)
          }?.let { item.path to it }
        }.toMap()
      }
      val now = _uiState.value
      if (now.path != state.path || now.selectedPaths != state.selectedPaths || now.busy) return@launch
      if (reviewed.size != entries.size) {
        reload(showLoading = false)
        send(BrowserEvent.Trashed(emptyList(), entries.size))
        return@launch
      }
      _uiState.update {
        it.copy(deleteDialog = DeleteDialogState(
          paths = entries.map { entry -> entry.path },
          includesFolders = entries.any { entry -> entry.isDirectory },
          names = entries.map { entry -> entry.path.removePrefix("$currentPath/") },
          reviewed = reviewed,
        ))
      }
    }
  }

  fun dismissDeleteDialog() {
    if (_uiState.value.busy) return
    _uiState.update { if (it.deleteDialog == null) it else it.copy(deleteDialog = null) }
  }

  fun confirmDelete() {
    val state = _uiState.value
    val dialog = state.deleteDialog ?: return
    if (state.busy) return
    val paths = dialog.paths
    if (paths.toSet() != state.selectedPaths) return dismissDeleteDialog()
    if (paths.any(TransferService::inUse)) {
      dismissDeleteDialog()
      return send(BrowserEvent.Busy)
    }
    _uiState.update { it.copy(busy = true, deleteDialog = null, selectedPaths = emptySet()) }
    viewModelScope.launch {
      val moved = withContext(Dispatchers.IO + NonCancellable) {
        val items = paths.sortedBy(String::length).flatMap { path ->
          Trash.move(repository.context, listOf(path)) {
            !TransferService.inUse(path) && File(path).localEntry() == dialog.reviewed.getValue(path)
          }
        }
        val removed = items.map { it.path }
        if (removed.isNotEmpty()) {
          FileClipboard.prune(removed)
          repository.notifyFilesChanged(removed + currentPath)
        }
        items
      }
      _uiState.update { it.copy(busy = false) }
      reload(showLoading = false)
      send(BrowserEvent.Trashed(moved, paths.size - moved.size))
    }
  }

  fun undo(items: List<TrashItem>) {
    if (_uiState.value.busy) return send(BrowserEvent.Busy)
    _uiState.update { it.copy(busy = true) }
    viewModelScope.launch {
      val restored = withContext(Dispatchers.IO + NonCancellable) {
        val paths = items.mapNotNull { Trash.restore(repository.context, it)?.path }
        repository.notifyFilesChanged(paths)
        paths.size
      }
      _uiState.update { it.copy(busy = false) }
      reload(showLoading = false)
      send(BrowserEvent.Restored(items.size - restored))
    }
  }

  fun cancelArchive() {
    archiveJob?.cancel()
  }

  fun dismissPassword() {
    _uiState.update { it.copy(zipPasswordError = null) }
  }

  private fun archive(title: Int, password: CharArray?, run: suspend () -> Unit) {
    _uiState.update { it.copy(busy = true, archive = title, zipPasswordError = null) }
    archiveJob = viewModelScope.launch {
      try {
        run()
      } finally {
        password?.fill('\u0000')
        _uiState.update { it.copy(busy = false, archive = null) }
      }
    }
  }

  fun compressSelected(password: CharArray? = null) {
    val state = _uiState.value
    if (state.busy) return
    val paths = state.selectedEntries.map { it.path }
    if (paths.isEmpty()) return
    val folder = File(currentPath)
    archive(R.string.compressing, password) {
      val outcome = withContext(Dispatchers.IO) {
        val files = paths.map(::File)
        val stem = files.singleOrNull()?.name?.let { if (it.endsWith(".zip", true)) it.dropLast(4) else it } ?: "Archive"
        val result = try {
          val zip = ArchiveJobs(repository, folder) {}.pack(files, ".zip", stem, password)
          CompressOutcome(zip.path, files.size)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          CompressOutcome(failedCount = files.size)
        }
        result.zipPath?.let { repository.notifyFilesChanged(listOf(it)) }
        result
      }
      if (outcome.success) {
        clearSelection()
        reload(showLoading = false)
      }
      send(BrowserEvent.Compressed(outcome))
    }
  }

  fun extract(password: CharArray? = null) {
    val state = _uiState.value
    if (state.busy) return
    val entry = state.selectedEntries.singleOrNull() ?: return
    if (entry.isDirectory || !entry.name.endsWith(".zip", ignoreCase = true)) return
    archive(R.string.extracting, password) {
      val folder = try {
        withContext(Dispatchers.IO) {
          FileOperations.extract(File(entry.path), password) { ensureActive() }
        }
      } catch (error: CancellationException) {
        throw error
      } catch (locked: ArchiveLocked) {
        _uiState.update { it.copy(zipPasswordError = locked.wrong) }
        return@archive
      } catch (_: Exception) {
        null
      }
      if (folder != null) {
        clearSelection()
        reload(showLoading = false)
      }
      send(BrowserEvent.Extracted(folder?.relativeTo(File(currentPath))?.path, entry.path))
    }
  }

  /** Measures the selected items (recursively for folders) and shows them in the Properties dialog. */
  fun showProperties() {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val paths = state.selectedEntries.map { it.path }
    if (paths.isEmpty()) return
    val dialog = PropertiesDialogState(loading = true)
    _uiState.update { it.copy(propertiesDialog = dialog) }
    viewModelScope.launch {
      val entries = withContext(Dispatchers.IO) { FileOperations.properties(paths) }
      _uiState.update { current ->
        if (current.propertiesDialog !== dialog) {
          current
        } else {
          current.copy(propertiesDialog = PropertiesDialogState(entries = entries, loading = false))
        }
      }
    }
  }

  fun dismissPropertiesDialog() {
    _uiState.update { if (it.propertiesDialog == null) it else it.copy(propertiesDialog = null) }
  }

  // ---- Loading ----

  private fun reload(showLoading: Boolean) {
    rawEntries = null
    val state = _uiState.value
    browse(state.query, state.recursive, refresh = true, clear = showLoading)
  }

  private fun browse(
    query: String,
    recursive: Boolean,
    refresh: Boolean = false,
    clear: Boolean = true,
    filters: Filters = _uiState.value.filters,
  ) {
    lookup?.cancel()
    ordered?.cancel()
    matches = null
    val access = if (refresh) repository.hasStorageAccess() else _uiState.value.hasAccess
    val deep = access && recursive && (query.isNotBlank() || filters.active)
    val now = System.currentTimeMillis()
    val added = _uiState.value.added && !deep
    val cache = rawEntries.takeIf { access && !deep }
    val reset = clear || !access
    _uiState.update { state ->
      state.copy(
        query = query,
        recursive = recursive,
        filters = filters,
        searching = deep,
        truncated = false,
        skipped = false,
        skips = emptyMap(),
        loading = access && !deep && cache == null && (reset || state.loading),
        hasAccess = access,
        error = null,
        entries = when {
          cache != null -> filter(cache, query, filters, now)
          reset -> emptyList()
          else -> state.entries
        },
        selectedPaths = if (reset) emptySet() else state.selectedPaths,
        deleteDialog = if (reset) null else state.deleteDialog,
        renameDialog = if (reset && !state.busy) null else state.renameDialog,
        propertiesDialog = if (reset) null else state.propertiesDialog,
      )
    }
    if (!access || cache != null) return
    val showHidden = hidden.value
    lookup = viewModelScope.launch {
      if (!refresh) delay(if (deep) 240L else 100L)
      try {
        val order = _uiState.value.sort
        val (result, storage) = withContext(Dispatchers.IO) {
          val result = if (deep) {
            repository.search(currentPath, query, showHidden, { filters.matches(it, now) }) { batch ->
              if (reset) {
                val partial = sorted(batch, order)
                withContext(Dispatchers.Main.immediate) { _uiState.update { it.copy(entries = partial) } }
              }
            }
          } else {
            val initial = (reset || _uiState.value.loading) && !added && query.isBlank() && !filters.active
            val orderNames = when {
              !initial -> null
              order == SortOption.NameAsc -> Comparator<String> { a, b -> names.compare(a, b).takeIf { it != 0 } ?: a.compareTo(b) }
              order == SortOption.NameDesc -> Comparator<String> { a, b -> names.compare(b, a).takeIf { it != 0 } ?: b.compareTo(a) }
              else -> null
            }
            val directory = File(currentPath)
            val stamp = com.local.filemanager.transfer.version(directory)
            suspend fun show(rows: List<FileEntry>) = withContext(Dispatchers.Main.immediate) {
              if (_uiState.value.sort == order && _uiState.value.entries.isEmpty()) _uiState.update { it.copy(entries = rows) }
            }
            if (initial && settings.recording) recent?.takeIf {
              it.path == currentPath && it.sort == order && it.hidden == showHidden && it.version == stamp
            }?.let { cached ->
              if (cached.rows.all { !settings.omitted(it.path) && File(it.path).localEntry() == it }) show(cached.rows)
            }
            SearchResult(repository.listDirectory(currentPath, showHidden, orderNames) { batch ->
              show(sorted(batch, order))
            })
          }
          val loaded = if (added) repository.arrivals(currentPath, result.entries) else sorted(result.entries, order)
          if (!deep && !added && loaded.size >= 1000 && settings.recording && !showHidden) {
            com.local.filemanager.transfer.version(File(currentPath))?.let {
              recent = Recent(currentPath, order, showHidden, it, loaded.take(96))
            }
          }
          result.copy(entries = loaded) to repository.storageInfo()
        }
        var current = order
        var rows = result.entries
        while (!added && current != _uiState.value.sort) {
          current = _uiState.value.sort
          rows = withContext(Dispatchers.Default) { sorted(result.entries, current) }
        }
        val sources = if (added) rows.mapNotNull { it.source }.distinct().sorted() else emptyList()
        if (!deep) rawEntries = rows
        if (deep && rows.size > 2048) matches = rows
        _uiState.update { state ->
          val source = state.source?.takeIf { deep || it in sources }
          val entries = matches?.subList(0, 2048) ?: if (deep) rows else filter(rows, query, filters, now, source)
          val selected = if (state.selectedPaths.isEmpty()) emptySet() else {
            val previous = state.entries.filter { it.path in state.selectedPaths }.associateBy { it.path }
            entries.mapNotNullTo(mutableSetOf()) { entry -> entry.path.takeIf { previous[it] == entry } }
          }
          val unchanged = selected == state.selectedPaths
          state.copy(
            loading = false,
            searching = false,
            truncated = matches != null,
            skipped = result.skipped,
            skips = result.skips,
            revision = state.revision + 1,
            measured = emptyMap(),
            entries = entries,
            sources = sources,
            source = source,
            selectedPaths = selected,
            deleteDialog = state.deleteDialog.takeIf { unchanged },
            renameDialog = state.renameDialog.takeIf { unchanged || state.busy },
            propertiesDialog = state.propertiesDialog.takeIf { unchanged },
            storage = storage,
          )
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        if (!isActive) return@launch
        _uiState.update {
          it.copy(
            loading = false,
            searching = false,
            entries = emptyList(),
            selectedPaths = emptySet(),
            renameDialog = null,
            deleteDialog = null,
            propertiesDialog = null,
            error = if (error is FileNotFoundException) FolderError.Missing else FolderError.Unreadable,
          )
        }
      }
    }
  }

  private fun send(event: BrowserEvent) {
    _events.trySend(event)
  }

  private fun filter(
    entries: List<FileEntry>, query: String, filters: Filters, now: Long, source: String? = _uiState.value.source,
  ): List<FileEntry> {
    val needle = query.trim()
    if (needle.isEmpty() && !filters.active && source == null) return entries
    return entries.filter {
      (source == null || it.source == source) && it.name.contains(needle, ignoreCase = true) && filters.matches(it, now)
    }
  }

  private fun sorted(entries: List<FileEntry>, sort: SortOption, values: Map<String, Long> = emptyMap()): List<FileEntry> {
    val byName = Comparator<FileEntry> { a, b ->
      val order = names.compare(a.name, b.name)
      if (order != 0) order else a.path.compareTo(b.path)
    }
    val comparator: Comparator<FileEntry> = when (sort) {
      SortOption.NameAsc -> byName
      SortOption.NameDesc -> byName.reversed()
      SortOption.DateNewest -> compareByDescending { it.lastModified }
      SortOption.DateOldest -> compareBy { it.lastModified }
      SortOption.Captured -> compareByDescending { values[it.path] ?: Long.MIN_VALUE }
      SortOption.SizeLargest -> compareByDescending { if (it.isDirectory) values[it.path] ?: -1 else it.sizeBytes }
      SortOption.SizeSmallest -> compareBy { if (it.isDirectory) values[it.path] ?: Long.MAX_VALUE else it.sizeBytes }
      SortOption.CountMost, SortOption.CountLeast -> byName
    }
    val stable = comparator.then(byName)
    return entries.sortedWith { a, b ->
      val folderOrder = (if (a.isDirectory) 0 else 1) - (if (b.isDirectory) 0 else 1)
      if (folderOrder != 0) folderOrder else stable.compare(a, b)
    }
  }
}
