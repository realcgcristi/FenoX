package com.local.filemanager.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.playback.playlist
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.*
import java.io.File
import kotlinx.coroutines.*

internal suspend fun FileRepository.mediaFiles(
  folder: File, documents: Boolean = false, update: (Int) -> Unit,
): Pair<List<StorageItem>, Boolean> {
  require(hasStorageAccess() && folder.startsWith(root) && folder.canonicalFile == folder &&
    !Trash.reserved(folder.path) && !FileOperations.staging(folder.path))
  val (files, skipped) = scan(folder, false, StorageAnalyzer(context)::categoryFor, update)
  return files.filter { !it.folder && !Trash.reserved(it.path) &&
    if (documents) it.name.endsWith(".pdf", true) || fileKindFor(it.name) == FileKind.Image
    else playlist(it.name) || fileKindFor(it.name) in mediaKinds } to skipped
}

private val mediaKinds = setOf(FileKind.Audio, FileKind.Video)

@Composable
internal fun MediaPicker(
  folder: File, title: Int, kind: FileKind?, dismiss: () -> Unit, initial: String = "",
  create: (() -> Unit)? = null, add: ((List<FileEntry>) -> Unit)? = null, documents: Boolean = false,
  minimum: Int = 1, select: (FileEntry) -> Unit,
) {
  val context = LocalContext.current.applicationContext
  var files by remember(folder) { mutableStateOf<List<StorageItem>?>(null) }
  var query by remember { mutableStateOf(initial) }
  val selected = remember(folder) { mutableStateListOf<FileEntry>() }
  var count by remember { mutableIntStateOf(0) }
  var warning by remember(folder) { mutableIntStateOf(0) }
  LaunchedEffect(folder, kind, title, documents) {
    try {
      files = withContext(Dispatchers.IO) {
        val (all, skipped) = FileRepository(context).mediaFiles(folder, documents) { count = it }
        if (skipped) warning = R.string.search_skipped
        all.filter {
          when {
            title == R.string.video_gif -> it.name.endsWith(".gif", true) || it.name.endsWith(".webp", true)
            kind == null -> documents || playlist(it.name)
            else -> fileKindFor(it.name) == kind
          }
        }.sortedBy { it.name.lowercase() }
      }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { warning = R.string.folder_unreadable }
  }
  val matches by produceState<List<StorageItem>?>(null, query, files) {
    val term = query.trim()
    val list = files
    value = if (term.isEmpty()) list else withContext(Dispatchers.Default) {
      list?.filter { it.name.contains(term, true) || it.parent.contains(term, true) }
    }
  }
  BrowserSheet(stringResource(title), dismiss) {
    if (create != null) Option(R.string.new_file, Icons.Rounded.Add, create)
    if (warning != 0) Detail(stringResource(warning))
    val results = matches
    if (files == null && warning == 0) {
      LoadingBar(Modifier.fillMaxWidth())
      Detail("$count")
    } else if (files != null) {
      EntryField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.media_search_hint)) })
      if (results.isNullOrEmpty()) Detail(stringResource(if (query.isBlank()) R.string.media_empty_bucket else R.string.no_search_results, query))
      else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 382.dp)) {
        items(results, key = { it.path }) { row ->
          val entry = row.entry()
          Row(Modifier.fillMaxWidth().clickable {
            if (add == null) select(entry) else if (!selected.remove(entry)) selected.add(entry)
          }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Thumbnail(entry, Modifier.size(46.dp))
            Column(Modifier.weight(1f)) {
              Text(row.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              Text(row.parent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            if (add != null) Icon(if (entry in selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
              stringResource(R.string.select_item))
          }
        }
      }
    }
    if (add != null) ActionButton({ add(selected.toList()) }, Modifier.fillMaxWidth(), enabled = selected.size >= minimum) {
      Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
      Text(stringResource(R.string.selected_count, selected.size) + if (minimum > 1) "   ≥ $minimum" else "")
    }
    PearlButton(dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
  }
}

@Composable
internal fun Media31(entries: List<FileEntry>, dismiss: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val folder = entries.singleOrNull()?.takeIf { it.isDirectory }?.let { File(it.path) } ?: repo.root
  val files = remember(entries) { entries.filterNot { it.isDirectory } }
  val images = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Image } }
  val audio = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Audio } }
  val videos = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Video } }
  val lists = remember(files) { files.filter { playlist(it.name) } }
  val library = files.isEmpty()
  var mode by remember { mutableIntStateOf(0) }
  var chosen by remember { mutableStateOf<FileEntry?>(null) }
  var batch by remember { mutableStateOf(emptyList<FileEntry>()) }
  var create by remember { mutableStateOf(false) }
  fun back() {
    mode = 0
    chosen = null
    batch = emptyList()
    create = false
  }
  when (mode) {
    R.string.burst_title -> Bursts(folder, images, ::back)
    R.string.contact_title -> {
      val photos = batch.ifEmpty { images }
      if (photos.isNotEmpty()) ContactSheet(photos, false, ::back)
      else MediaPicker(folder, mode, FileKind.Image, ::back, add = { batch = it }, documents = true,
        minimum = 2) { batch = listOf(it) }
    }
    R.string.studio_media -> Media32(entries, ::back)
    R.string.audio_similar -> SimilarAudio(folder, audio, ::back)
    R.string.audio_convert -> {
      val tracks = batch.ifEmpty { audio }
      if (tracks.isEmpty()) MediaPicker(folder, mode, FileKind.Audio, ::back, add = { batch = it }) { batch = listOf(it) }
      else AudioConvert(tracks, ::back)
    }
    R.string.video_storyboard -> {
      val movie = chosen ?: videos.singleOrNull()
      if (movie == null && videos.isNotEmpty()) BrowserSheet(stringResource(mode), ::back) {
        LazyColumn(Modifier.heightIn(max = 410.dp)) {
          items(videos) { entry ->
            SheetAction({ Text(entry.name) }, { Thumbnail(entry, Modifier.size(42.dp)) }) { chosen = entry }
          }
        }
      }
      else if (movie == null) MediaPicker(folder, mode, FileKind.Video, ::back) { chosen = it }
      else Storyboard(movie, ::back)
    }
    R.string.audio_lists -> {
      val list = chosen ?: lists.singleOrNull()
      if (list != null || audio.isNotEmpty() || create) PlaylistEditor(folder, list, audio, ::back, dismiss)
      else MediaPicker(folder, mode, null, ::back, create = { create = true }) { chosen = it }
    }
    else -> BrowserSheet(stringResource(R.string.media_tools), dismiss) {
      if (library) Detail(folder.path) else Detail(stringResource(R.string.selected_count, files.size))
      if (library || audio.isNotEmpty() || lists.isNotEmpty()) Option(R.string.audio_lists, Icons.Rounded.LibraryMusic) {
        mode = R.string.audio_lists
      }
      if (library || audio.isNotEmpty()) Option(R.string.audio_convert, Icons.Rounded.GraphicEq) { mode = R.string.audio_convert }
      if (library || audio.size > 1) Option(R.string.audio_similar, Icons.Rounded.FindInPage) { mode = R.string.audio_similar }
      if (library || videos.isNotEmpty()) Option(R.string.video_storyboard, Icons.Rounded.Movie) { mode = R.string.video_storyboard }
      if (library || images.size > 1) {
        Option(R.string.burst_title, Icons.Rounded.BurstMode) { mode = R.string.burst_title }
        Option(R.string.contact_title, Icons.Rounded.GridView) { mode = R.string.contact_title }
      }
      Option(R.string.studio_media, Icons.Rounded.Tune) { mode = R.string.studio_media }
      SheetDone(dismiss)
    }
  }
}
