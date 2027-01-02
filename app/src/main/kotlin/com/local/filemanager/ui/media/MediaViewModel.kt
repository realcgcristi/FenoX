package com.local.filemanager.ui.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.MediaBucket
import com.local.filemanager.data.MediaItem
import com.local.filemanager.data.MediaKind
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Trash
import com.local.filemanager.data.TrashItem
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.SortOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MediaUiState(
  val kind: MediaKind,
  val loading: Boolean = true,
  val hasAccess: Boolean = true,
  val busy: Boolean = false,
  /** Buckets after sorting & search filtering. */
  val buckets: List<MediaBucket> = emptyList(),
  val selectedBucket: MediaBucket? = null,
  /** Items of [selectedBucket] after sorting & search filtering. */
  val items: List<MediaItem> = emptyList(),
  val query: String = "",
  val sort: SortOption = SortOption.DateNewest,
  val unavailable: Boolean = false,
)

internal data class MediaChange(val removed: List<TrashItem>, val failed: Int, val restoring: Boolean)

class MediaViewModel(
  private val repository: FileRepository,
  val kind: MediaKind,
) : ViewModel() {

  private var rawBuckets: List<MediaBucket> = emptyList()
  private var version = -1L
  private var loading: Job? = null
  private val changes = Channel<MediaChange>(Channel.BUFFERED)
  internal val events = changes.receiveAsFlow()

  private val _uiState = MutableStateFlow(MediaUiState(kind = kind))
  val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

  init {
    load()
  }

  fun onResume() {
    val access = repository.hasStorageAccess()
    val state = _uiState.value
    if (state.hasAccess != access || (access && (state.unavailable || version != repository.version) && !state.loading)) {
      load()
    }
  }

  fun refresh() = load()

  internal fun move(files: List<StorageItem>) = change {
    val removed = files.mapNotNull { item ->
      if (TransferService.inUse(item.path) || !item.matches()) null else Trash.move(repository.context, listOf(item.path)).singleOrNull()
    }
    val paths = removed.map { it.path }
    FileClipboard.prune(paths)
    notify(paths)
    MediaChange(removed, files.size - removed.size, false)
  }

  internal fun undo(items: List<TrashItem>) = change {
    val restored = items.mapNotNull { Trash.restore(repository.context, it)?.path }
    notify(restored)
    MediaChange(emptyList(), items.size - restored.size, true)
  }

  private fun notify(paths: List<String>) {
    if (paths.isNotEmpty()) repository.notifyFilesChanged(paths) { viewModelScope.launch { load() } }
  }

  private fun change(action: () -> MediaChange) {
    if (_uiState.value.busy) return
    if (!repository.hasStorageAccess()) return onResume()
    _uiState.value = _uiState.value.copy(busy = true)
    viewModelScope.launch {
      try {
        changes.trySend(withContext(Dispatchers.IO) { action() })
      } finally {
        _uiState.value = _uiState.value.copy(busy = false)
        load()
      }
    }
  }

  private var sorting: Job? = null

  private fun display(state: MediaUiState) {
    sorting?.cancel()
    val source = rawBuckets
    _uiState.value = state
    sorting = viewModelScope.launch {
      val (buckets, items) = withContext(Dispatchers.Default) {
        val buckets = sortBuckets(source, state.sort, state.query)
        val items = state.selectedBucket?.let { sortItems(it.items, state.sort, state.query) }.orEmpty()
        buckets to items
      }
      _uiState.value = _uiState.value.copy(buckets = buckets, items = items)
    }
  }

  fun setQuery(query: String) = display(_uiState.value.copy(query = query))

  fun setSort(sort: SortOption) = display(_uiState.value.copy(sort = sort))

  fun openBucket(bucketId: String) {
    val bucket = rawBuckets.firstOrNull { it.id == bucketId } ?: return
    display(_uiState.value.copy(selectedBucket = bucket, items = emptyList()))
  }

  fun closeBucket() {
    if (_uiState.value.selectedBucket != null)
      display(_uiState.value.copy(selectedBucket = null, items = emptyList(), query = ""))
  }

  private fun load() {
    if (_uiState.value.busy) return
    loading?.cancel()
    loading = viewModelScope.launch {
      version = repository.version
      val hasAccess = repository.hasStorageAccess()
      _uiState.value = _uiState.value.copy(loading = true, hasAccess = hasAccess, unavailable = false)
      if (!hasAccess) {
        sorting?.cancel()
        rawBuckets = emptyList()
        _uiState.value = _uiState.value.copy(
          loading = false,
          buckets = emptyList(),
          selectedBucket = null,
          items = emptyList(),
        )
        return@launch
      }
      val buckets = try {
        withContext(Dispatchers.IO) { repository.loadMediaBuckets(kind) }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        if (!isActive) return@launch
        sorting?.cancel()
        rawBuckets = emptyList()
        _uiState.value = _uiState.value.copy(
          loading = false, hasAccess = repository.hasStorageAccess(), unavailable = true,
          buckets = emptyList(), selectedBucket = null, items = emptyList(),
        )
        return@launch
      }
      rawBuckets = buckets
      val state = _uiState.value
      val selected = state.selectedBucket?.let { old -> buckets.firstOrNull { it.id == old.id } }
      val query = if (state.selectedBucket != null && selected == null) "" else state.query
      display(state.copy(
        query = query,
        loading = false,
        hasAccess = true,
        selectedBucket = selected,
        items = if (selected == null) emptyList() else state.items,
      ))
    }
  }

  private fun sortBuckets(buckets: List<MediaBucket>, sort: SortOption, query: String): List<MediaBucket> {
    val needle = query.trim()
    val filtered = if (needle.isEmpty()) buckets else buckets.filter { it.name.contains(needle, ignoreCase = true) }
    val byName = Comparator<MediaBucket> { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
    val comparator: Comparator<MediaBucket> = when (sort) {
      SortOption.NameAsc -> byName
      SortOption.NameDesc -> byName.reversed()
      SortOption.Captured -> compareByDescending { it.items.maxOfOrNull { photo -> photo.taken ?: 0L } ?: 0L }
      SortOption.DateNewest -> compareByDescending { it.latestModified }
      SortOption.DateOldest -> compareBy { it.latestModified }
      SortOption.SizeLargest -> compareByDescending { it.sizeBytes }
      SortOption.SizeSmallest -> compareBy { it.sizeBytes }
      SortOption.CountMost -> compareByDescending { it.count }
      SortOption.CountLeast -> compareBy { it.count }
    }
    return filtered.sortedWith(comparator.then(byName))
  }

  private fun sortItems(items: List<MediaItem>, sort: SortOption, query: String): List<MediaItem> {
    val needle = query.trim()
    val filtered = if (needle.isEmpty()) items else items.filter { it.name.contains(needle, ignoreCase = true) }
    val byName = Comparator<MediaItem> { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
    val comparator: Comparator<MediaItem> = when (sort) {
      SortOption.NameAsc -> byName
      SortOption.NameDesc -> byName.reversed()
      SortOption.Captured -> compareByDescending { it.taken ?: 0L }
      SortOption.DateNewest -> compareByDescending { it.dateModified }
      SortOption.DateOldest -> compareBy { it.dateModified }
      SortOption.SizeLargest -> compareByDescending { it.sizeBytes }
      SortOption.SizeSmallest -> compareBy { it.sizeBytes }
      SortOption.CountMost, SortOption.CountLeast -> compareByDescending { it.dateModified }
    }
    return filtered.sortedWith(comparator.then(byName))
  }
}
