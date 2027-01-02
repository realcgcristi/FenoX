package com.local.filemanager.ui.analysis

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val kinds = mapOf(
  AnalysisCategory.Images to R.string.cat_images, AnalysisCategory.Videos to R.string.cat_video,
  AnalysisCategory.Audio to R.string.cat_audio, AnalysisCategory.Documents to R.string.cat_documents,
  AnalysisCategory.Archives to R.string.cat_archives, AnalysisCategory.Apks to R.string.cat_apps,
)
private const val mb = 1024L * 1024

@Composable
internal fun Facets(filters: Natural, enabled: Boolean, change: (Natural) -> Unit) {
  val type = stringResource(R.string.properties_type)
  var show by remember { mutableIntStateOf(0) }
  val dates = filters.from != null || filters.until != null
  val size = filters.minimum != null || filters.maximum != null
  val kind = filters.category != null || filters.suffix != null || filters.file != null
  val exclude = filters.excluding
  @Composable
  fun chip(id: Int, active: Boolean, label: String) {
    ScopeButton(active, { show = id }, enabled = enabled, label = { Text(label) })
  }
  chip(R.string.properties_type, kind, listOfNotNull(filters.suffix?.let { ".$it" },
    kinds[filters.category]?.let { stringResource(it) },
    filters.file?.let { stringResource(if (it) R.string.search_files else R.string.search_folders) }
  ).joinToString(" · ").ifBlank { type })
  chip(R.string.properties_size, size, if (size) listOfNotNull(filters.minimum?.let { "≥ " + formatSize(it) },
    filters.maximum?.let { "≤ " + formatSize(it) }).joinToString(" · ") else stringResource(R.string.properties_size))
  chip(R.string.properties_modified, dates, if (dates) listOfNotNull(filters.from?.let { "≥ " + formatDate(it) },
    filters.until?.let { "≤ " + formatDate(it - 1) }).joinToString(" · ") else stringResource(R.string.properties_modified))
  chip(R.string.sort, filters.order != null, stringResource(filters.order?.label ?: R.string.sort))
  chip(R.string.query_outside, exclude != null, stringResource(R.string.query_outside) + (exclude?.let { " " + File(it).name } ?: ""))
  if (show == R.string.query_outside) {
    Destination(exclude ?: Environment.getExternalStorageDirectory().path, { show = 0 }, source = true) {
      change(filters.copy(excluding = it)); show = 0
    }
  } else if (show != 0) BrowserSheet(stringResource(show), { show = 0 }) {
    @Composable
    fun choose(id: Int, value: () -> Natural) {
      PearlButton({ show = 0; change(value()) }, Modifier.fillMaxWidth()) { Text(stringResource(id)) }
    }
    when (show) {
      R.string.properties_type -> {
        fun type(category: AnalysisCategory? = null, file: Boolean? = null) =
          filters.copy(category = category, file = file, suffix = null)
        choose(R.string.search_all_types) { type() }
        choose(R.string.search_files) { type(file = true) }
        choose(R.string.search_folders) { type(file = false) }
        for ((key, title) in kinds) choose(title) { type(key) }
      }
      R.string.properties_size -> {
        choose(R.string.storage_any_size) { filters.copy(minimum = null, maximum = null) }
        choose(R.string.storage_small) { filters.copy(minimum = null, maximum = mb - 1) }
        for ((title, amount) in listOf(R.string.storage_medium to 1, R.string.storage_large to 10,
          R.string.storage_huge to 100, R.string.storage_gigabyte to 1024)) {
          choose(title) { filters.copy(minimum = amount * mb, maximum = null) }
        }
      }
      R.string.properties_modified -> {
        choose(R.string.search_any_time) { filters.copy(from = null, until = null) }
        for ((title, days) in listOf(R.string.search_day to 1, R.string.search_week to 7, R.string.search_month to 30)) {
          choose(title) { filters.copy(from = System.currentTimeMillis() - days * 86_400_000L, until = null) }
        }
      }
      R.string.sort -> {
        choose(R.string.sort) { filters.copy(order = null) }
        for (sort in QueryOrder.entries) choose(sort.label) { filters.copy(order = sort) }
      }
    }
  }
  if (exclude != null) ToolButton({ change(filters.copy(excluding = null)) }, enabled = enabled) {
    Icon(Icons.Rounded.Close, stringResource(R.string.query_outside))
  }
}

@Composable
internal fun Picked(hits: List<DriveHit>, revision: Int, close: () -> Unit) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  var action by remember { mutableIntStateOf(0) }
  val local by produceState<List<FileEntry>>(emptyList(), hits, revision) {
    value = emptyList()
    value = withContext(Dispatchers.IO) {
      hits.mapNotNull { hit ->
        val file = File(hit.path)
        if (hit.location !is Location.Local || settings.omitted(hit.path) || !file.canRead()) null
        else FileEntry(file.name, hit.path, file.isDirectory, file.length(), file.lastModified())
      }.distinctBy { it.path }
    }
  }
  val paths = local.map { it.path }
  val keys = paths.toHashSet()
  val unavailable = hits.filterNot { hit -> hit.location is Location.Local && hit.path in keys }
  val enabled = paths.isNotEmpty()
  ToolButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.delete_cancel)) }
  Text(stringResource(R.string.selected_count, hits.size), style = MaterialTheme.typography.titleSmall)
  if (unavailable.isNotEmpty()) ToolButton({ action = R.string.find_drives }) {
    Icon(Icons.Rounded.LinkOff, stringResource(R.string.find_drives))
  }
  ToolButton({ action = R.string.tags }, enabled = enabled) { Icon(Icons.Rounded.Label, stringResource(R.string.tags)) }
  ToolButton({ action = R.string.shelf_title }, enabled = enabled && settings.recording) {
    Icon(Icons.Rounded.Bookmarks, stringResource(R.string.shelf_add))
  }
  ToolButton({ action = R.string.action_share }, enabled = enabled) { Icon(Icons.Rounded.Share, stringResource(R.string.action_share)) }
  val done = { action = 0 }
  when (action) {
    R.string.tags -> BrowserSheet(stringResource(R.string.tags), done) { TagPicker(paths.toSet()) }
    R.string.shelf_title -> Shelf(paths, null, done)
    R.string.action_share -> ZipShare(local, done, done)
    R.string.find_drives -> BrowserSheet(stringResource(R.string.find_drives), done) {
      for (hit in unavailable) Text(hit.drive + " · " + hit.path, Modifier.padding(vertical = 6.dp))
    }
  }
}
