package com.local.filemanager.ui.analysis

import com.local.filemanager.ui.home.CatalogRow
import android.os.Environment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.AnalysisStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Tag
import com.local.filemanager.data.Tags
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.panel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class Suggestion(val page: StoragePage, val files: List<StorageItem>) {
  val bytes = files.sumOf { it.bytes }
}

internal class Candidates(private val root: String, bookmarks: List<String>, tags: List<Tag>) {
  private val downloads = "$root/${Environment.DIRECTORY_DOWNLOADS}"
  private val pictures = "$root/${Environment.DIRECTORY_PICTURES}"
  private val dcim = "$root/${Environment.DIRECTORY_DCIM}"
  private val movies = "$root/${Environment.DIRECTORY_MOVIES}"
  private val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
  private val settings = setOf("env", "cfg", "json", "xml")
  private val saved = tags.flatMapTo(bookmarks.toHashSet()) { it.paths }
  private val privateFolders = mutableMapOf<String, Boolean>()

  private fun excluded(folder: String): Boolean {
    privateFolders[folder]?.let { return it }
    val skip = folder in saved || File(folder, ".nomedia").exists() ||
      (folder != root && excluded(folder.substringBeforeLast('/')))
    privateFolders[folder] = skip
    return skip
  }

  fun group(file: StorageItem): StoragePage? {
    if (file.folder || !file.single || file.bytes == 0L || file.name.startsWith('.')) return null
    val folder = file.parent
    if (folder != root && !folder.startsWith("$root/")) return null
    val inDownloads = folder.equals(downloads, true)
    val old = file.modified in 1..cutoff
    val page = when {
      file.category == AnalysisCategory.Apks && (inDownloads || folder == root || folder.equals("$downloads/APKs", true)) ->
        StoragePage.Installers
      file.category == AnalysisCategory.Videos && file.bytes >= Size.Huge.minimum &&
        (inDownloads || folder.equals(movies, true) || folder.equals("$dcim/Camera", true)) -> StoragePage.LargeVideos
      file.category == AnalysisCategory.Images && old &&
        (folder.equals("$pictures/Screenshots", true) || folder.equals("$dcim/Screenshots", true)) -> StoragePage.Screenshots
      old && inDownloads && file.category != AnalysisCategory.Others &&
        file.name.substringAfterLast('.').lowercase() !in settings -> StoragePage.OldDownloads
      else -> return null
    }
    if (file.path in saved || excluded(folder) || TransferService.inUse(file.path)) return null
    return page
  }
}

@Composable
internal fun suggestions(stats: AnalysisStats?, root: String): List<Suggestion>? {
  if (stats == null) return null
  val context = LocalContext.current
  val tags by Tags.get(context).all.collectAsStateWithLifecycle()
  val bookmarks by SettingsStore.get(context).bookmarks.collectAsStateWithLifecycle()
  return key(stats, tags, bookmarks) {
    val result by produceState<List<Suggestion>?>(null) {
      value = withContext(Dispatchers.IO) {
        val candidates = Candidates(root, bookmarks, tags)
        val groups = mutableMapOf<StoragePage, MutableList<StorageItem>>()
        for (file in stats.files) {
          ensureActive()
          val page = candidates.group(file) ?: continue
          groups.getOrPut(page) { mutableListOf() }.add(file)
        }
        groups.map { Suggestion(it.key, it.value) }.sortedByDescending { it.bytes }
      }
    }
    result
  }
}

@Composable
internal fun Suggestions(groups: List<Suggestion>?, ready: Boolean, select: (StoragePage) -> Unit) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  val available = !groups.isNullOrEmpty()
  val open = expanded && available
  var preview by rememberSaveable { mutableStateOf(false) }
  if (preview && !groups.isNullOrEmpty()) CleanupPreview(groups) { preview = false }
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val aqua = LocalAqua.current
  Column(Modifier.fillMaxWidth().padding(bottom = if (aqua) 0.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    CatalogRow(if (aqua) 1 else 0, 1, colors.secondaryContainer.panel(),
      modifier = Modifier.semantics {
        if (ready && available) {
          if (open) collapse { expanded = false; true } else expand { expanded = true; true }
        }
      },
      onClick = { expanded = !expanded },
      enabled = ready && available,
      leadingContent = {
        if (aqua) AquaIcon("trash", Modifier.size(36.dp)) else Icon(Icons.Rounded.CleaningServices, null)
      },
      supportingContent = {
        Text(when {
          groups == null -> stringResource(R.string.analysis_scanning)
          groups.isEmpty() -> stringResource(R.string.cleanup_empty)
          else -> stringResource(R.string.cleanup_bytes, formatSize(groups.sumOf { it.bytes }))
        })
      },
      trailingContent = {
        if (available) Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
      },
    ) { Text(stringResource(R.string.cleanup_title), style = type.titleMedium) }
    AnimatedVisibility(open) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        com.local.filemanager.ui.theme.BorderButton({ preview = true }, Modifier.fillMaxWidth(), enabled = ready) {
          Text(stringResource(R.string.cleanup_preview))
        }
        groups?.forEachIndexed { index, group ->
          val page = group.page
          CatalogRow(index, groups.size, colors.surfaceContainer.panel(),
            onClick = { select(page) },
            enabled = ready,
            leadingContent = {
              if (aqua) AquaIcon(when (page) {
                StoragePage.Installers -> "apps"
                StoragePage.LargeVideos -> "movies"
                StoragePage.Screenshots -> "pictures"
                else -> "downloads"
              }, Modifier.size(32.dp))
              else Icon(when (page) {
                StoragePage.Installers -> Icons.Rounded.Android
                StoragePage.LargeVideos -> Icons.Rounded.Movie
                StoragePage.Screenshots -> Icons.Rounded.PhotoLibrary
                else -> Icons.Rounded.Download
              }, null)
            },
            supportingContent = {
              Text(pluralStringResource(R.plurals.items_count, group.files.size, group.files.size) + " · " + formatSize(group.bytes))
            },
            trailingContent = { ChevronRightGlyph() },
          ) { Text(stringResource(page.title), style = type.titleMedium) }
        }
        Text(stringResource(R.string.cleanup_protected), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          color = colors.onSurfaceVariant, style = type.bodySmall)
      }
    }
  }
}
