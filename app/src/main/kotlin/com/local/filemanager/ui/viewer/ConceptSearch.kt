package com.local.filemanager.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*

@Composable
internal fun ConceptSearch(close: () -> Unit, reveal: (String) -> Unit) {
  val omissions by SettingsStore.get(LocalContext.current).omissions.collectAsStateWithLifecycle()
  key(omissions) { ConceptsPanel(close, reveal) }
}

@Composable
private fun ConceptsPanel(close: () -> Unit, reveal: (String) -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val settings = remember { SettingsStore.get(context) }
  val storage = remember { ConceptIndex(context) }
  val scope = rememberCoroutineScope()
  val paused by settings.paused.collectAsStateWithLifecycle()
  val active = !paused && settings.recording
  var access by remember { mutableStateOf(false) }
  var loading by remember { mutableStateOf(true) }
  var picker by remember { mutableStateOf(false) }
  var index by remember { mutableStateOf<Concepts?>(null) }
  var query by remember { mutableStateOf("") }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableIntStateOf(0) }
  var error by remember { mutableIntStateOf(0) }
  LaunchedEffect(active) {
    if (!active) {
      task?.cancel()
      picker = false
      index = null
      query = ""
      return@LaunchedEffect
    }
    loading = true
    try {
      access = repo.hasStorageAccess()
      if (access) index = withContext(Dispatchers.IO) { storage.load() }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = R.string.analysis_failed }
    finally { loading = false }
  }
  val current = index
  fun update(folder: String?) {
    if (!settings.recording || task != null) return
    error = 0
    progress = 0
    task = scope.launch {
      try {
        index = withContext(Dispatchers.IO) {
          if (folder == null) {
            storage.clear()
            null
          } else storage.build(folder, current) { progress = it }
        }
        query = ""
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { error = R.string.analysis_failed }
      finally { task = null }
    }
  }
  if (picker && active && access) {
    Destination(current?.folder ?: repo.root.path, { picker = false }, source = true) { path ->
      picker = false
      update(path)
    }
    return
  }
  val text = query.trim()
  var color by remember(current) { mutableIntStateOf(0) }
  var shape by remember(current) { mutableIntStateOf(0) }
  val mask = color or shape
  var results by remember(current, text, mask) { mutableStateOf<List<Topic>?>(null) }
  LaunchedEffect(current, text, mask) {
    if ((text.isNotBlank() || mask != 0) && current != null) {
      delay(230)
      results = withContext(Dispatchers.IO) { current.search(text, mask) }
    }
  }
  BrowserSheet(stringResource(R.string.concept_search), close) {
    when {
      !active -> Detail(stringResource(R.string.find_paused))
      loading -> LoadingBar(Modifier.fillMaxWidth())
      !access -> Detail(stringResource(R.string.permission_denied))
      task != null -> {
        LoadingBar(Modifier.fillMaxWidth())
        Detail(pluralStringResource(R.plurals.items_count, progress, progress))
        BorderButton({ task?.cancel() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
      }
      else -> {
        Detail(stringResource(R.string.concept_help))
        if (error != 0) Detail(stringResource(error))
        if (current != null) {
          Detail(current.folder + "   ·   " + pluralStringResource(R.plurals.items_count, current.rows.size, current.rows.size))
          if (current.truncated) Detail(stringResource(R.string.search_truncated))
          if (current.skipped) Detail(stringResource(R.string.search_skipped))
          EntryField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.search)) })
          if (current.rows.any { it.palette != 0 }) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
              val ink = MaterialTheme.colorScheme.onSurface
              listOf("1:1", "16:9", "9:16").forEachIndexed { index, label ->
                val key = 1 shl (9 + index)
                Box(Modifier.size(52.dp, 48.dp).toggleable(shape == key) { shape = if (it) key else 0 },
                  contentAlignment = Alignment.Center) {
                  Text(label, Modifier.border(if (shape == key) 2.dp else 1.dp,
                    if (shape == key) ink else ink.copy(.36f)).padding(4.dp), style = MaterialTheme.typography.labelMedium)
                }
              }
              val names = listOf(R.string.markup_black, R.string.settings_theme_light, R.string.markup_red, R.string.metro_orange,
                R.string.markup_yellow, R.string.markup_green, R.string.markup_blue, R.string.metro_purple, R.string.markup_pink)
              listOf(0xff171717, 0xffdddddd, 0xffe14639, 0xffe78337, 0xffffce35, 0xff429948, 0xff3176d6,
                0xff7c46c8, 0xffea579a).forEachIndexed { index, paint ->
                val key = 1 shl index
                val label = stringResource(names[index])
                Box(Modifier.size(48.dp).semantics { contentDescription = label }
                  .toggleable(color == key) { color = if (it) key else 0 }, contentAlignment = Alignment.Center) {
                  Box(Modifier.size(32.dp).border(if (color == key) 2.dp else 1.dp,
                    if (color == key) ink else ink.copy(.28f), CircleShape).padding(4.dp).background(Color(paint), CircleShape))
                }
              }
            }
          }
          if (text.isNotEmpty() || mask != 0) {
            val matches = results
            when {
              matches == null -> LoadingBar(Modifier.fillMaxWidth())
              matches.isEmpty() -> Detail(stringResource(R.string.search_no_match))
              else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 346.dp)) {
                items(matches, key = { it.path }) { result ->
                  val entry = FileEntry(result.name, result.path, false, result.size, result.modified * 1000)
                  Row(Modifier.fillMaxWidth().clickable { close(); reveal(result.path) }.padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(entry, Modifier.size(56.dp))
                    Column(Modifier.weight(1f)) {
                      Text(entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                      if (result.labels.isNotEmpty()) Text(result.labels, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      Text(entry.path.removePrefix(current.folder + "/"), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                  }
                }
              }
            }
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BorderButton({ update(current.folder) }, Modifier.weight(1f)) { Text(stringResource(R.string.rescan)) }
            BorderButton({ update(null) }, Modifier.weight(1f)) { Text(stringResource(R.string.analysis_clear)) }
          }
        }
        ActionButton({ picker = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.concept_index)) }
      }
    }
    com.local.filemanager.ui.browser.SheetDone(close)
  }
}
