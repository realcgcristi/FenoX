package com.local.filemanager.ui.viewer

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun Media32(entries: List<FileEntry>, dismiss: () -> Unit) {
  val context = LocalContext.current
  val repo = remember(context) { FileRepository(context.applicationContext) }
  val folder = entries.singleOrNull()?.takeIf { it.isDirectory }?.let { File(it.path) } ?: repo.root
  val files = remember(entries) { entries.filterNot { it.isDirectory } }
  val music = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Audio } }
  val images = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Image } }
  val movies = remember(files) { files.filter { fileKindFor(it.name) == FileKind.Video } }
  val pdfs = remember(files) { files.filter { it.name.endsWith(".pdf", true) } }
  val browse = files.isEmpty()
  var mode by remember { mutableIntStateOf(0) }
  var picked by remember { mutableStateOf(emptyList<FileEntry>()) }
  var mediaKind by remember { mutableStateOf<FileKind?>(null) }
  fun back() {
    mode = 0
    mediaKind = null
    picked = emptyList()
  }
  when (mode) {
    R.string.studio_cast, R.string.action_open_with -> {
      val file = picked.firstOrNull() ?: (music + movies).singleOrNull()
      val kind = mediaKind
      if (file != null) {
        if (mode == R.string.studio_cast) Receiver(file, ::back)
        else Engines(file, ::back)
      } else if (kind == null) BrowserSheet(stringResource(mode), ::back) {
        Option(R.string.cat_audio, Icons.Rounded.MusicNote) { mediaKind = FileKind.Audio }
        Option(R.string.cat_video, Icons.Rounded.Movie) { mediaKind = FileKind.Video }
      } else MediaPicker(folder, mode, kind, { mediaKind = null }) { picked = listOf(it) }
    }
    R.string.studio_library -> Albums(folder, ::back)
    R.string.studio_wave -> {
      val tracks = picked.ifEmpty { music }
      if (tracks.isEmpty()) MediaPicker(folder, mode, FileKind.Audio, ::back,
        add = { picked = it }) { picked = listOf(it) }
      else WaveEditor(tracks, ::back)
    }
    R.string.meta_edit -> {
      val batch = picked.ifEmpty { images + pdfs }
      if (batch.isEmpty()) MediaPicker(folder, mode, null, ::back, add = { picked = it },
        documents = true) { picked = listOf(it) }
      else BatchMetadata(batch, ::back)
    }
    R.string.audio_tags -> AudioTags(music, null, ::back)
    R.string.video_tools, R.string.video_gif, R.string.studio_lock -> {
      val kind = when (mode) {
        R.string.video_tools -> FileKind.Video
        R.string.video_gif -> FileKind.Image
        else -> FileKind.Document
      }
      val file = picked.firstOrNull() ?: when (kind) {
        FileKind.Video -> movies
        FileKind.Image -> images
        else -> pdfs
      }.singleOrNull()
      if (file == null) MediaPicker(folder, mode, kind, ::back, documents = kind != FileKind.Video) { picked = listOf(it) }
      else when (mode) {
        R.string.video_tools -> VideoTools(File(file.path), null, ::back)
        R.string.video_gif -> AnimatedEditor(file, ::back)
        else -> ProtectPdf(file, ::back)
      }
    }
    else -> BrowserSheet(stringResource(R.string.studio_media), dismiss) {
      if (browse) Detail(folder.path) else Detail(stringResource(R.string.selected_count, files.size))
      if (browse || music.isNotEmpty()) {
        Option(R.string.studio_library, Icons.Rounded.Album) { mode = R.string.studio_library }
        Option(R.string.studio_wave, Icons.Rounded.GraphicEq) { mode = R.string.studio_wave }
      }
      if (music.isNotEmpty()) Option(R.string.audio_tags, Icons.Rounded.Label) { mode = R.string.audio_tags }
      if (browse || movies.isNotEmpty()) Option(R.string.video_tools, Icons.Rounded.Movie) { mode = R.string.video_tools }
      if (browse || images.isNotEmpty()) Option(R.string.video_gif, Icons.Rounded.GifBox) { mode = R.string.video_gif }
      if (browse || images.isNotEmpty() || pdfs.isNotEmpty()) Option(R.string.meta_edit, Icons.Rounded.Edit) { mode = R.string.meta_edit }
      if (browse || pdfs.isNotEmpty()) Option(R.string.studio_lock, Icons.Rounded.Lock) { mode = R.string.studio_lock }
      if (browse || music.isNotEmpty() || movies.isNotEmpty()) {
        Option(R.string.studio_cast, Icons.Rounded.Cast) { mode = R.string.studio_cast }
        Option(R.string.action_open_with, Icons.Rounded.VideoSettings) { mode = R.string.action_open_with }
      }
      val prefs = remember { context.getSharedPreferences("codecs", 0) }
      var prefer by remember { mutableStateOf(prefs.getBoolean("ffmpeg", false)) }
      Row(Modifier.fillMaxWidth().clickable {
        prefer = !prefer
        prefs.edit().putBoolean("ffmpeg", prefer).apply()
      }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("FFmpeg · " + stringResource(R.string.cat_audio), Modifier.weight(1f))
        AquaCheck(prefer, null)
      }
      PearlButton(dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
    }
  }
}

@Composable
private fun Engines(item: FileEntry, close: () -> Unit) {
  val context = LocalContext.current
  val packages = remember { mapOf("VLC" to "org.videolan.vlc", "mpv" to "is.xyz.mpv") }
  var failed by remember { mutableStateOf(false) }
  val file = remember(item) { File(item.path) }
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
  var revision by remember { mutableIntStateOf(0) }
  DisposableEffect(lifecycle) {
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
      if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) revision++
    }
    lifecycle.lifecycle.addObserver(observer)
    onDispose { lifecycle.lifecycle.removeObserver(observer) }
  }
  BrowserSheet(stringResource(R.string.action_open_with), close) {
    Detail(item.name)
    if (failed) Detail(stringResource(R.string.open_with_failed))
    for ((name, app) in packages) {
      val intent = remember(item, app, revision) {
        runCatching {
          val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
          Intent(Intent.ACTION_VIEW).setPackage(app).setDataAndType(uri, FileSharing.mimeTypeFor(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.getOrNull()
      }
      val installed = remember(intent, revision) { intent?.resolveActivity(context.packageManager) != null }
      BorderButton({
        failed = runCatching {
          if (installed) context.startActivity(intent!!)
          else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + app)))
        }.isFailure
      }, Modifier.fillMaxWidth()) {
        Text(name + " · " + stringResource(if (installed) R.string.player_play else R.string.remote_download))
      }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}

private data class AlbumTrack(val track: AudioTrack, val genre: String?, val number: Int)

private suspend fun android.content.Context.library(folder: File, genres: Boolean): List<AlbumTrack> {
  val job = currentCoroutineContext()
  val songs = mutableListOf<AlbumTrack>()
  val modern = Build.VERSION.SDK_INT >= 30
  val fields = mutableListOf("_id", "_data", "_display_name", "title", "artist", "album", "album_id", "track", "duration")
  if (genres && modern) fields.add("genre")
  val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
  val covers = Uri.parse("content://media/external/audio/albumart")
  contentResolver.query(uri, fields.toTypedArray(), playable(uri), null, null)?.use { cursor ->
    while (cursor.moveToNext()) {
      job.ensureActive()
      val path = cursor.getString(1) ?: continue
      if (!File(path).startsWith(folder) || "/." in path || Trash.reserved(path)) continue
      val id = cursor.getLong(0)
      val item = ContentUris.withAppendedId(uri, id)
      val genre = when {
        !genres -> null
        modern -> cursor.getString(9)
        else -> runCatching {
          contentResolver.query(MediaStore.Audio.Genres.getContentUriForAudioId("external", id.toInt()),
            arrayOf("name"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
      }
      fun field(at: Int) = cursor.getString(at)?.takeUnless { it.isBlank() || it == "<unknown>" }
      songs.add(AlbumTrack(AudioTrack(item.toString(), field(3) ?: File(path).nameWithoutExtension,
        field(4), field(5), ContentUris.withAppendedId(covers, cursor.getLong(6)).toString(), cursor.getLong(8)),
        genre, cursor.getInt(7)))
    }
  }
  return songs.sortedWith(compareBy({ it.track.album }, { it.number }, { it.track.title }))
}

@Composable
private fun Albums(folder: File, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  var group by remember { mutableIntStateOf(R.string.audio_album) }
  var query by remember { mutableStateOf("") }
  var current by remember { mutableStateOf<String?>(null) }
  val genre = group == R.string.audio_genre
  var songs by remember(genre) { mutableStateOf<List<AlbumTrack>?>(null) }
  var failed by remember(genre) { mutableStateOf(false) }
  LaunchedEffect(folder, genre) {
    try { songs = withContext(Dispatchers.IO) { app.library(folder, genre) } }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  fun back() {
    if (current == null) close() else { current = null; query = "" }
  }
  val groups = remember(songs, group) {
    songs.orEmpty().groupBy {
      when (group) {
        R.string.audio_album -> it.track.album
        R.string.meta_artist -> it.track.artist
        else -> it.genre
      }.orEmpty().ifBlank { "?" }
    }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
  }
  BrowserSheet(current ?: stringResource(R.string.studio_library), ::back) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (id in listOf(R.string.audio_album, R.string.meta_artist, R.string.audio_genre)) {
        ScopeButton(id == group, { group = id; query = ""; current = null }, { Text(stringResource(id)) })
      }
    }
    if (failed) Detail(stringResource(R.string.folder_unreadable))
    else if (songs == null) LoadingBar(Modifier.fillMaxWidth())
    else if (groups.isEmpty()) Detail(stringResource(R.string.media_no_audio))
    else {
      EntryField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.search)) })
      val tracks = remember(groups, current, query) {
        current?.let { groups[it] }.orEmpty().map { it.track }.filter { it.title.contains(query, true) }
      }
      val keys = remember(groups, query) { groups.keys.filter { it.contains(query, true) } }
      LazyColumn(Modifier.heightIn(max = 400.dp)) {
        if (current == null) itemsIndexed(keys) { _, title ->
          val items = groups.getValue(title)
          Row(Modifier.fillMaxWidth().clickable { current = title; query = "" }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(items.size.toString() + " · " + formatDuration(items.sumOf { it.track.durationMs }),
                style = MaterialTheme.typography.bodySmall)
            }
            ToolButton({ AudioPlayback.playQueue(items.map { it.track }, 0) }) {
              Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play))
            }
          }
        }
        else itemsIndexed(tracks) { i, track ->
          Column(Modifier.fillMaxWidth().clickable { AudioPlayback.playQueue(tracks, i) }.padding(10.dp)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(track.artist, formatDuration(track.durationMs)).joinToString(" · "),
              style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
    PearlButton(::back, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
