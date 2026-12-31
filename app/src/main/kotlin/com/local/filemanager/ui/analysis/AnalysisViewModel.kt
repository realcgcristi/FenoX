package com.local.filemanager.ui.analysis

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.R
import com.local.filemanager.data.FindIndex
import com.local.filemanager.data.AnalysisStats
import com.local.filemanager.data.CacheEntry
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Photo
import com.local.filemanager.data.PhotoIndex
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Tags
import com.local.filemanager.data.identical
import com.local.filemanager.data.Trash
import com.local.filemanager.data.TrashItem
import com.local.filemanager.transfer.TransferService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Removed(val item: TrashItem, val bytes: Long, val keeper: StorageItem?)

data class AnalysisUiState(
  val loading: Boolean = true,
  val stats: AnalysisStats? = null,
  val hasAccess: Boolean = true,
  val scanned: Int = 0,
  val busy: Boolean = false,
  val batch: List<Removed> = emptyList(),
  val indexing: Boolean = false,
  val indexFailed: Boolean = false,
)

class AnalysisViewModel(private val repository: FileRepository, private val filesOnly: Boolean = false) : ViewModel() {
  internal suspend fun indexed(text: String) = repository.indexed(text)

  val root = repository.root.path
  internal val photos by lazy { PhotoIndex() }
  private val state = MutableStateFlow(AnalysisUiState())
  val uiState = state.asStateFlow()
  private val messages = Channel<Pair<Int, List<Any>>>(Channel.BUFFERED)
  internal val events = messages.receiveAsFlow()
  private var scan: Job? = null
  private var indexing: Job? = null
  private var version = -1L
  private var hidden = false
  private var updated = 0L

  private fun message(id: Int, vararg arguments: Any) {
    messages.trySend(id to arguments.toList())
  }

  fun onResume() {
    if (state.value.busy) return
    if (!repository.hasStorageAccess()) {
      scan?.cancel()
      indexing?.cancel()
      state.value = AnalysisUiState(loading = false, hasAccess = false)
      return
    }
    if (scan?.isActive != true && (state.value.stats == null || version != repository.version ||
        hidden != repository.hidden || SystemClock.elapsedRealtime() - updated > 15_000L)) {
      load(false)
    }
  }

  fun refresh() {
    if (state.value.busy) return
    if (repository.hasStorageAccess()) load(true) else onResume()
  }

  private fun load(force: Boolean) {
    scan?.cancel()
    indexing?.cancel()
    val ticket = FindIndex.token(repository.context)
    val previous = state.value.stats
    if (hidden != repository.hidden) state.update { it.copy(stats = null) }
    hidden = repository.hidden
    version = repository.version
    state.update { it.copy(loading = true, scanned = 0, hasAccess = true, indexing = false, indexFailed = false) }
    scan = viewModelScope.launch {
      val stats = try {
        withContext(Dispatchers.IO) {
          repository.loadAnalysis(force, filesOnly) { count -> state.update { it.copy(scanned = count) } }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        null
      }
      updated = SystemClock.elapsedRealtime()
      state.update { it.copy(loading = false, stats = stats, hasAccess = repository.hasStorageAccess()) }
      if (!state.value.hasAccess) onResume()
      else if (stats != null && previous !== stats && ticket != null && !stats.skipped) {
        state.update { it.copy(indexing = true) }
        indexing = viewModelScope.launch {
          val saved = try {
            withContext(Dispatchers.IO) { FindIndex.capture(repository.context, ticket, stats, filesOnly) }
            true
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Exception) {
            false
          }
          state.update { it.copy(indexing = false, indexFailed = !saved) }
        }
      }
    }
  }

  private fun change(action: suspend () -> Unit) {
    if (state.value.loading || state.value.busy) return
    if (!repository.hasStorageAccess()) return onResume()
    state.update { it.copy(busy = true) }
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) { action() }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        message(R.string.storage_failed)
      } finally {
        state.update { it.copy(busy = false) }
      }
      refresh()
    }
  }

  fun clearCache(entry: CacheEntry) = change {
    val freed = repository.clearCache(listOf(entry))
    message(R.string.analysis_cleared, com.local.filemanager.data.formatSize(freed))
  }

  internal fun movePhotos(pairs: Map<Photo, Photo>) {
    val keepers = pairs.entries.associate { it.key.file to it.value.file }
    val snapshots = pairs.keys.associateBy { it.file }
    move(keepers.keys.toList(), keepers) { file, keeper ->
      val photo = snapshots[file]
      photo != null && photo.unchanged() && pairs[photo]?.unchanged() == true && file.matches() && keeper.matches()
    }
  }

  internal fun move(
    items: List<StorageItem>,
    keepers: Map<StorageItem, StorageItem>?,
    suggestion: StoragePage? = null,
    verify: suspend (StorageItem, StorageItem) -> Boolean = ::identical,
  ) = change {
    val removed = ArrayList<Removed>()
    val selected = items.mapTo(HashSet()) { it.path }
    val candidates = suggestion?.let {
      Candidates(root, SettingsStore.get(repository.context).bookmarks.value, Tags.get(repository.context).all.value)
    }
    try {
      for (file in items.distinctBy { it.path }) {
        currentCoroutineContext().ensureActive()
        val keeper = keepers?.get(file)
        if (TransferService.inUse(file.path) || !file.matches()) continue
        if (keepers != null) {
          if (keeper == null || keeper.path in selected || TransferService.inUse(keeper.path)) continue
          if (!verify(file, keeper) || TransferService.inUse(file.path) || TransferService.inUse(keeper.path)) continue
        }
        val item = Trash.move(repository.context, listOf(file.path)) {
          !TransferService.inUse(file.path) && file.matches() &&
            (candidates == null || candidates.group(file) == suggestion)
        }.singleOrNull() ?: continue
        removed.add(Removed(item, file.bytes, keeper))
      }
    } finally {
      val paths = removed.map { it.item.path }
      if (paths.isNotEmpty()) {
        FileClipboard.prune(paths)
        repository.notifyFilesChanged(paths)
        state.update { it.copy(batch = removed) }
      }
      if (removed.size < items.size) message(R.string.storage_skipped, items.size - removed.size)
    }
  }

  fun finish(restore: Boolean) = change {
    val batch = state.value.batch
    val paths = mutableListOf<String>()
    withContext(NonCancellable) {
      val remaining = batch.filterNot { removed ->
        if (restore) {
          val path = Trash.restore(repository.context, removed.item)?.path
          if (path != null) paths.add(path)
          path != null
        } else {
          val keep = removed.keeper
          (keep == null || (!TransferService.inUse(keep.path) && keep.matches())) && Trash.delete(repository.context, removed.item)
        }
      }
      repository.notifyFilesChanged(paths)
      state.update { it.copy(batch = remaining) }
      when {
        remaining.isNotEmpty() -> message(R.string.trash_failed, batch.size - remaining.size, batch.size)
        restore -> message(R.string.bin_restored)
        else -> message(R.string.trash_deleted)
      }
    }
  }

  fun dismiss() {
    if (!state.value.busy) state.update { it.copy(batch = emptyList()) }
  }
}
