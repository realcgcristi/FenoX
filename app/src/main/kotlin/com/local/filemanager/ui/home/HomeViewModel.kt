package com.local.filemanager.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(private val repository: FileRepository) : ViewModel() {

  private val _stats = MutableStateFlow(HomeStats())
  val stats: StateFlow<HomeStats> = _stats.asStateFlow()

  private val _hasAccess = MutableStateFlow(repository.hasStorageAccess())
  val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

  private val _refreshing = MutableStateFlow(false)
  val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

  fun refresh() {
    viewModelScope.launch {
      _hasAccess.value = repository.hasStorageAccess()
      if (!_hasAccess.value) {
        _stats.value = HomeStats(storage = withContext(Dispatchers.IO) { repository.storageInfo() })
        return@launch
      }
      _refreshing.value = true
      try {
        _stats.value = withContext(Dispatchers.IO) { repository.loadHomeStats() }
      } finally {
        _refreshing.value = false
      }
    }
  }
}
