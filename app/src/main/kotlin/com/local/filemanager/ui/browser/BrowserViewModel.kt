package com.local.filemanager.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.CompressOutcome
import com.local.filemanager.data.DeleteResult
import com.local.filemanager.data.EntryProperties
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.PasteIssue
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.RenameResult
import com.local.filemanager.data.StorageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class SortOption { NameAsc, NameDesc, DateNewest, DateOldest, SizeLargest, SizeSmallest, CountMost, CountLeast }

data class BrowserSegment(val name: String, val path: String)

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
  data class PasteFinished(val result: PasteResult) : BrowserEvent
  data class Renamed(val newName: String) : BrowserEvent
  data class Deleted(val result: DeleteResult) : BrowserEvent
  data class Extracted(val folder: String?) : BrowserEvent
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
  val error: String? = null,
  val query: String = "",
  val sort: SortOption = SortOption.NameAsc,
  val hasAccess: Boolean = true,
  /** Paths of the rows currently selected in multi-select mode. */
  val selectedPaths: Set<String> = emptySet(),
  /** True while a copy / cut / paste / rename / delete / compress is running in the background. */
  val busy: Boolean = false,
  val renameDialog: RenameDialogState? = null,
  val deleteDialog: DeleteDialogState? = null,
  val propertiesDialog: PropertiesDialogState? = null,
) {
  val selectedEntries: List<FileEntry>
    get() = entries.filter { it.path in selectedPaths }
}

class BrowserViewModel(
  private val repository: FileRepository,
  startPath: String?,
  private val hidden: StateFlow<Boolean>,
) : ViewModel() {

  private val rootPath: String = repository.root.absolutePath
  private val currentPath: String =
    if (startPath != null && startPath.startsWith(rootPath)) startPath else rootPath

  private var rawEntries: List<FileEntry> = emptyList()

  private val _uiState = MutableStateFlow(BrowserUiState(path = currentPath))
  val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

  private val _events = Channel<BrowserEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  init {
    viewModelScope.launch { hidden.collect { reload(showLoading = true) } }
  }

  fun refresh() = load(showLoading = false)

  fun setQuery(query: String) {
    _uiState.update { state ->
      state.copy(query = query, entries = sortAndFilter(rawEntries, query, state.sort))
    }
  }

  fun setSort(sort: SortOption) {
    _uiState.update { state ->
      state.copy(sort = sort, entries = sortAndFilter(rawEntries, state.query, sort))
    }
  }

  // ---- Selection & clipboard ----

  fun selectEntry(path: String) {
    val state = _uiState.value
    if (state.busy || state.renameDialog != null) return
    if (rawEntries.none { it.path == path }) return
    _uiState.update { it.copy(selectedPaths = it.selectedPaths + path) }
  }

  fun toggleEntry(path: String) {
    val state = _uiState.value
    if (state.busy || state.renameDialog != null) return
    _uiState.update {
      val next = it.selectedPaths.toMutableSet()
      if (!next.remove(path)) next.add(path)
      it.copy(selectedPaths = next)
    }
  }

  fun selectAll() {
    _uiState.update { state ->
      if (state.busy) state else state.copy(selectedPaths = state.entries.mapTo(mutableSetOf()) { it.path })
    }
  }

  fun clearSelection() {
    _uiState.update { if (it.selectedPaths.isEmpty()) it else it.copy(selectedPaths = emptySet()) }
  }

  fun copySelected() = putSelectionOnClipboard(cut = false)

  fun cutSelected() = putSelectionOnClipboard(cut = true)

  private fun putSelectionOnClipboard(cut: Boolean) {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val entries = rawEntries.filter { it.path in state.selectedPaths }
    if (entries.isEmpty()) return
    val paths = entries.map { it.path }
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
  fun pasteHere() {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val clipboard = FileClipboard.state.value
    if (!clipboard.isActive || clipboard.mode == null) return
    val cut = clipboard.mode == ClipboardMode.Cut
    val sources = clipboard.paths
    val destination = File(currentPath)
    _uiState.update { it.copy(busy = true, selectedPaths = emptySet()) }
    viewModelScope.launch {
      // Runs to completion even if the user leaves this folder mid-paste.
      val result = withContext(Dispatchers.IO + NonCancellable) {
        val outcome = FileOperations.paste(sources, destination, cut)
        if (cut) {
          val finished = outcome.completedSources.toMutableSet()
          outcome.failed.filter { it.issue == PasteIssue.NotFound }.forEach { finished += it.path }
          FileClipboard.remove(finished)
        }
        if (outcome.completedDestinations.isNotEmpty()) {
          repository.notifyFilesChanged(outcome.completedDestinations)
        }
        outcome
      }
      _uiState.update { it.copy(busy = false) }
      reload(showLoading = false)
      send(BrowserEvent.PasteFinished(result))
    }
  }

  // ---- Rename ----

  fun create(directory: Boolean) {
    _uiState.update {
      it.copy(renameDialog = RenameDialogState(currentPath, "", creating = true, input = "", isDirectory = directory))
    }
  }

  fun startRename(entry: FileEntry) {
    val state = _uiState.value
    if (state.busy || state.renameDialog != null) return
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
    if (state.busy || dialog.busy) return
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
    if (!FileOperations.isValidName(newName)) {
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
    if (File(source.parentFile, newName).exists()) {
      updateRenameError(RenameError.AlreadyExists)
      return
    }
    _uiState.update {
      it.copy(busy = true, renameDialog = dialog.copy(error = null, busy = true))
    }
    viewModelScope.launch {
      val result = withContext(Dispatchers.IO + NonCancellable) {
        FileOperations.rename(source, newName)
      }
      when (result) {
        is RenameResult.Success -> {
          // Scan both paths so MediaStore forgets the old name as well as learning the new one.
          repository.notifyFilesChanged(listOf(dialog.path, result.file.absolutePath))
          _uiState.update { it.copy(busy = false, renameDialog = null) }
          reload(showLoading = false)
          send(BrowserEvent.Renamed(newName))
        }
        RenameResult.Unchanged -> _uiState.update { it.copy(busy = false, renameDialog = null) }
        RenameResult.InvalidName -> updateRenameError(RenameError.InvalidName)
        RenameResult.AlreadyExists -> updateRenameError(RenameError.AlreadyExists)
        RenameResult.Failed -> updateRenameError(RenameError.Failed)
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
    val entries = rawEntries.filter { it.path in state.selectedPaths }
    if (entries.isEmpty()) return
    _uiState.update {
      it.copy(
        deleteDialog = DeleteDialogState(
          paths = entries.map { entry -> entry.path },
          names = entries.map { entry -> entry.name },
        ),
      )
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
    _uiState.update { it.copy(busy = true, deleteDialog = null, selectedPaths = emptySet()) }
    viewModelScope.launch {
      // Runs to completion even if the user leaves this folder mid-delete.
      val result = withContext(Dispatchers.IO + NonCancellable) {
        val outcome = FileOperations.delete(paths)
        if (outcome.deletedPaths.isNotEmpty()) {
          FileClipboard.prune(outcome.deletedPaths)
          // Rescan the folder too so MediaStore drops rows for deleted folders and their contents.
          repository.notifyFilesChanged(outcome.deletedPaths + currentPath)
        }
        outcome
      }
      _uiState.update { it.copy(busy = false) }
      reload(showLoading = false)
      send(BrowserEvent.Deleted(result))
    }
  }

  /** Zips the selected items into a new archive inside the current folder. */
  fun compressSelected() {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val paths = rawEntries.filter { it.path in state.selectedPaths }.map { it.path }
    if (paths.isEmpty()) return
    _uiState.update { it.copy(busy = true, selectedPaths = emptySet()) }
    viewModelScope.launch {
      val outcome = withContext(Dispatchers.IO + NonCancellable) {
        val result = FileOperations.compress(paths, File(currentPath))
        result.zipPath?.let { repository.notifyFilesChanged(listOf(it)) }
        result
      }
      _uiState.update { it.copy(busy = false) }
      reload(showLoading = false)
      send(BrowserEvent.Compressed(outcome))
    }
  }

  fun extract() {
    val state = _uiState.value
    if (state.busy) return
    val entry = state.selectedEntries.singleOrNull() ?: return
    if (entry.isDirectory || !entry.name.endsWith(".zip", ignoreCase = true)) return
    _uiState.update { it.copy(busy = true, selectedPaths = emptySet()) }
    viewModelScope.launch {
      val folder = withContext(Dispatchers.IO + NonCancellable) {
        runCatching { FileOperations.extract(File(entry.path)) }.getOrNull()
      }
      _uiState.update { it.copy(busy = false, query = "") }
      reload(showLoading = false)
      send(BrowserEvent.Extracted(folder?.name))
    }
  }

  /** Measures the selected items (recursively for folders) and shows them in the Properties dialog. */
  fun showProperties() {
    val state = _uiState.value
    if (state.busy) {
      send(BrowserEvent.Busy)
      return
    }
    val paths = rawEntries.filter { it.path in state.selectedPaths }.map { it.path }
    if (paths.isEmpty()) return
    _uiState.update { it.copy(propertiesDialog = PropertiesDialogState(loading = true)) }
    viewModelScope.launch {
      val entries = withContext(Dispatchers.IO) { FileOperations.properties(paths) }
      _uiState.update { current ->
        if (current.propertiesDialog == null) {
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

  private fun load(showLoading: Boolean) {
    viewModelScope.launch { reload(showLoading) }
  }

  private suspend fun reload(showLoading: Boolean) {
    val hasAccess = repository.hasStorageAccess()
    _uiState.update { state ->
      if (showLoading) {
        state.copy(loading = true, error = null, hasAccess = hasAccess)
      } else {
        state.copy(error = null, hasAccess = hasAccess)
      }
    }
    val loaded = withContext(Dispatchers.IO) {
      runCatching { repository.listDirectory(currentPath, hidden.value) }
    }
    if (!hasAccess) {
      rawEntries = emptyList()
      val storage = withContext(Dispatchers.IO) { repository.storageInfo() }
      _uiState.update { state ->
        state.copy(
          loading = false,
          entries = emptyList(),
          hasAccess = false,
          selectedPaths = emptySet(),
          storage = storage,
          segments = repository.relativeSegments(currentPath).map { BrowserSegment(it.first, it.second) },
          folderName = File(currentPath).name,
          isRoot = currentPath == rootPath,
        )
      }
      return
    }
    loaded.onSuccess { entries ->
      rawEntries = entries
      val storage = withContext(Dispatchers.IO) { repository.storageInfo() }
      val validPaths = entries.mapTo(HashSet()) { it.path }
      _uiState.update { state ->
        state.copy(
          loading = false,
          entries = sortAndFilter(entries, state.query, state.sort),
          selectedPaths = state.selectedPaths.filterTo(HashSet()) { it in validPaths },
          error = null,
          hasAccess = true,
          storage = storage,
          segments = repository.relativeSegments(currentPath).map { BrowserSegment(it.first, it.second) },
          folderName = File(currentPath).name,
          isRoot = currentPath == rootPath,
        )
      }
    }.onFailure { throwable ->
      rawEntries = emptyList()
      _uiState.update { state ->
        state.copy(
          loading = false,
          entries = emptyList(),
          selectedPaths = emptySet(),
          error = throwable.message ?: throwable.javaClass.simpleName,
          hasAccess = true,
          segments = repository.relativeSegments(currentPath).map { BrowserSegment(it.first, it.second) },
          folderName = File(currentPath).name,
          isRoot = currentPath == rootPath,
        )
      }
    }
  }

  private fun send(event: BrowserEvent) {
    _events.trySend(event)
  }

  private fun sortAndFilter(entries: List<FileEntry>, query: String, sort: SortOption): List<FileEntry> {
    val needle = query.trim()
    val filtered = if (needle.isEmpty()) {
      entries
    } else {
      entries.filter { it.name.contains(needle, ignoreCase = true) }
    }
    val byName = Comparator<FileEntry> { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
    val comparator: Comparator<FileEntry> = when (sort) {
      SortOption.NameAsc -> byName
      SortOption.NameDesc -> byName.reversed()
      SortOption.DateNewest -> compareByDescending { it.lastModified }
      SortOption.DateOldest -> compareBy { it.lastModified }
      SortOption.SizeLargest -> compareByDescending { it.sizeBytes }
      SortOption.SizeSmallest -> compareBy { it.sizeBytes }
      SortOption.CountMost, SortOption.CountLeast -> byName
    }
    return filtered.sortedWith { a, b ->
      val folderOrder = (if (a.isDirectory) 0 else 1) - (if (b.isDirectory) 0 else 1)
      if (folderOrder != 0) folderOrder else comparator.compare(a, b)
    }
  }
}
