package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.local.filemanager.playback.audioTitleFromFileName
import com.local.filemanager.playback.playlist
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.DataInputStream
import java.io.File
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.*

private const val listLimit = 4 * 1024 * 1024

private data class ListSong(
  val path: String, val item: FileEntry?, val title: String = "", val duration: String = "-1",
) {
  val label get() = title.ifBlank { item?.name ?: path.substringAfterLast('/') }
}

private data class SheetMusic(val rows: List<ListSong>, val source: StorageItem?, val relative: Boolean)

private fun FileRepository.resolveSong(dir: File, path: String): FileEntry? = runCatching {
  require(path.length <= 4096 && path.none(Char::isISOControl))
  val file = if (path.startsWith("file://", true)) {
    val uri = Uri.parse(path)
    require(uri.authority.isNullOrEmpty())
    File(requireNotNull(uri.path))
  } else {
    require("://" !in path && !path.startsWith("//"))
    val entry = File(path)
    if (entry.isAbsolute) entry else File(dir, path)
  }.canonicalFile
  require(file.startsWith(root) && fileKindFor(file.name) == FileKind.Audio && !Trash.reserved(file.path))
  require(file.canRead() && !TransferService.inUse(file.path))
  file.snapshot().entry()
}.getOrNull()

private suspend fun FileRepository.loadList(input: FileEntry?, extra: List<FileEntry>): SheetMusic {
  val rows = mutableListOf<ListSong>()
  val original = input?.let { mediaInput(it) }
  var relative = true
  if (input != null && original != null) {
    val file = File(input.path)
    require(playlist(file.name) && original.bytes in 0..listLimit.toLong())
    val directory = checkNotNull(file.parentFile)
    val data = ByteArray(original.bytes.toInt())
    DataInputStream(file.inputStream()).use { it.readFully(data) }
    val legacy = file.extension.equals("m3u", true)
    val raw = if (legacy && data.size >= 2 && (
        data[0] == 0xff.toByte() && data[1] == 0xfe.toByte() ||
          data[0] == 0xfe.toByte() && data[1] == 0xff.toByte())) String(data, Charsets.UTF_16)
    else try { data.decodeToString(throwOnInvalidSequence = true) }
    catch (error: CharacterCodingException) {
      if (!legacy) throw error
      String(data, charset("windows-1252"))
    }
    var title = ""
    var duration = "-1"
    for (line in raw.removePrefix("\uFEFF").lineSequence()) {
      currentCoroutineContext().ensureActive()
      val path = line.trim()
      if (path.isEmpty()) continue
      require(!path.startsWith("#EXT-X-", true))
      if (path.startsWith("#EXTINF:", true)) {
        title = path.substringAfter(',', "").trim().take(512)
        duration = path.substringAfter(':').substringBefore(',').trim().takeIf {
          it.length < 16 && it.toDoubleOrNull()?.isFinite() == true
        } ?: "-1"
      }
      if (path.startsWith('#')) continue
      require(rows.size < 10000 && path.length <= 4096)
      val normalized = path.replace('\\', '/')
      val song = resolveSong(directory, normalized)
      if (rows.isEmpty()) relative = !normalized.startsWith('/') && !normalized.startsWith("file://", true)
      rows.add(ListSong(normalized, song, title, duration))
      title = ""
      duration = "-1"
    }
    check(original.matches())
  }
  for (track in extra) {
    currentCoroutineContext().ensureActive()
    rows += ListSong(track.path, mediaInput(track).entry())
  }
  require(rows.size <= 10000)
  return SheetMusic(rows, original, relative)
}

private suspend fun FileRepository.publishList(
  folder: File, name: String, relative: Boolean, rows: List<ListSong>, original: StorageItem?, progress: (Int) -> Unit,
): File {
  require(playlist(name) && rows.size in 1..10000 && name.none(Char::isISOControl))
  val job = currentCoroutineContext()
  return mediaCopy(folder, name, { original?.matches() != false }) { stage ->
    var bytes = 0
    stage.outputStream().use { output ->
      fun append(line: String) {
        val data = (line + "\n").encodeToByteArray()
        bytes += data.size
        require(bytes <= listLimit)
        output.write(data)
      }
      append("#EXTM3U")
      rows.forEachIndexed { index, row ->
        job.ensureActive()
        val entry = checkNotNull(row.item)
        mediaInput(entry)
        val file = File(entry.path)
        val path = if (relative) "./" + file.relativeTo(folder).invariantSeparatorsPath else file.path
        require(path.length <= 4096 && path.none(Char::isISOControl) && '\\' !in path && path == path.trim())
        val title = row.title.filterNot(Char::isISOControl).trim()
        if (title.isNotEmpty() || row.duration != "-1") append("#EXTINF:" + row.duration + "," + title)
        append(path)
        if (index % 16 == 0) progress(index + 1)
      }
      output.fd.sync()
    }
    check(bytes.toLong() == stage.length())
  }
}

private suspend fun FileRepository.replacements(rows: List<ListSong>, count: (Int) -> Unit): Map<Int, FileEntry> {
  val missing = rows.withIndex().filter { it.value.item == null }
  if (missing.isEmpty()) return emptyMap()
  val names = missing.mapTo(mutableSetOf()) { it.value.path.substringAfterLast('/').lowercase() }
  val media = mediaFiles(root, update = count).first
  val candidates = media.filter { fileKindFor(it.name) == FileKind.Audio && it.name.lowercase() in names }
    .groupBy { it.name.lowercase() }
  val result = mutableMapOf<Int, FileEntry>()
  for ((index, song) in missing) {
    currentCoroutineContext().ensureActive()
    val key = song.path.substringAfterLast('/').lowercase()
    val candidate = candidates[key]?.singleOrNull() ?: continue
    if (candidate.matches() && !TransferService.inUse(candidate.path)) result[index] = candidate.entry()
  }
  return result
}

private fun ListSong.relinked(entry: FileEntry) = copy(item = entry, path = entry.path)

@Composable
internal fun PlaylistEditor(
  scopeFolder: File, input: FileEntry?, extra: List<FileEntry>, close: () -> Unit, finish: () -> Unit,
) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val scope = rememberCoroutineScope()
  val initial = (input ?: extra.firstOrNull())?.let { File(it.path).parentFile } ?: scopeFolder
  var folder by remember { mutableStateOf(initial) }
  var name by remember { mutableStateOf(input?.let { File(it.name).nameWithoutExtension }.orEmpty()) }
  var ext by remember { mutableStateOf(input?.let { File(it.name).extension.lowercase() } ?: "m3u8") }
  var relative by remember { mutableStateOf(true) }
  var original by remember { mutableStateOf<StorageItem?>(null) }
  var saved by remember { mutableStateOf<File?>(null) }
  var directory by remember { mutableStateOf(false) }
  var picker by remember { mutableStateOf<Int?>(null) }
  var editing by remember { mutableStateOf<Int?>(null) }
  var proposals by remember { mutableStateOf<Map<Int, FileEntry>?>(null) }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableIntStateOf(0) }
  var error by remember { mutableIntStateOf(0) }
  var loaded by remember { mutableStateOf(false) }
  var dirty by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  val rows = remember { mutableStateListOf<ListSong>() }
  val missing by remember { derivedStateOf { rows.count { it.item == null } } }
  val list = rememberLazyListState()
  val base = name.trim().let { if (playlist(it)) it.substringBeforeLast('.') else it }
  val targetName = "$base.$ext"

  fun changed() {
    dirty = true
    saved = null
    error = 0
  }
  fun run(message: Int, work: suspend () -> Unit) {
    if (task != null) return
    error = 0
    progress = 0
    task = scope.launch(start = CoroutineStart.LAZY) {
      try { work() }
      catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { error = message }
      finally { task = null }
    }
    task?.start()
  }
  LaunchedEffect(Unit) {
    run(R.string.editor_read) {
      val data = withContext(Dispatchers.IO) { repo.loadList(input, extra) }
      original = data.source
      rows.addAll(data.rows)
      relative = data.relative
      loaded = true
    }
  }
  fun dismiss() {
    when {
      task != null -> if (loaded) task?.cancel() else close()
      editing != null -> editing = null
      proposals != null -> proposals = null
      dirty && !leaving -> leaving = true
      else -> close()
    }
  }
  fun play(at: Int) {
    val snapshot = rows.toList()
    run(R.string.media_open_failed) {
      val tracks = withContext(Dispatchers.IO) {
        snapshot.mapIndexedNotNull { i, song ->
          ensureActive()
          val entry = song.item ?: return@mapIndexedNotNull null
          repo.mediaInput(entry)
          if (i % 16 == 0) progress = i + 1
          AudioTrack(Uri.fromFile(File(entry.path)).toString(), song.title.ifBlank { audioTitleFromFileName(entry.name) })
        }
      }
      AudioPlayback.init(context)
      AudioPlayback.playQueue(tracks, snapshot.take(at).count { it.item != null })
      if (!dirty) finish()
    }
  }
  fun save() {
    val copy = rows.toList()
    run(R.string.editor_write) {
      saved = withContext(Dispatchers.IO) {
        repo.publishList(folder, targetName, relative, copy, original) { progress = it }
      }
      dirty = false
    }
  }
  fun add(tracks: List<FileEntry>) {
    if (tracks.isNotEmpty() && rows.size + tracks.size <= 10000) {
      rows.addAll(tracks.map { ListSong(it.path, it) })
      changed()
      scope.launch { list.scrollToItem(rows.size - tracks.size) }
    } else error = R.string.editor_limit
    picker = null
  }
  if (directory) {
    Destination(folder.path, { directory = false }) {
      folder = File(it)
      changed()
      directory = false
    }
    return
  }
  val replace = picker
  if (replace != null) {
    val query = rows.getOrNull(replace)?.path?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty()
    MediaPicker(if (replace < 0) scopeFolder else repo.root, R.string.cat_audio, FileKind.Audio, { picker = null }, initial = query,
      add = if (replace < 0) ::add else null) { entry ->
      if (replace < 0) add(listOf(entry)) else {
        rows[replace] = rows[replace].relinked(entry)
        picker = null
        editing = null
        changed()
      }
    }
    return
  }
  BrowserSheet(stringResource(R.string.audio_lists), ::dismiss) {
    val index = editing
    val batch = proposals
    if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    when {
      leaving -> {
        Detail(stringResource(R.string.editor_unsaved))
        ActionButton({ leaving = false }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_continue)) }
        PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.editor_discard)) }
      }
      task != null -> {
        LoadingBar(Modifier.fillMaxWidth())
        if (progress > 0) Detail(progress.toString())
        PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
      }
      !loaded -> PearlButton(close) { Text(stringResource(R.string.properties_close)) }
      batch != null -> {
        val options = remember(batch) { batch.entries.toList() }
        val picks = remember(batch) { mutableStateMapOf<Int, Boolean>() }
        Detail(stringResource(R.string.audio_repair) + " · " + options.size + " / " + missing)
        if (options.isEmpty()) Detail(stringResource(R.string.paste_unmatched))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
          itemsIndexed(options) { _, choice ->
            val checked = picks[choice.key] == true
            Row(Modifier.fillMaxWidth().clickable { picks[choice.key] = !checked }.padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically) {
              Icon(if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                stringResource(R.string.select_item))
              Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Text(rows[choice.key].path, style = MaterialTheme.typography.bodySmall)
                Text("→ " + choice.value.path)
              }
            }
          }
        }
        if (options.isNotEmpty()) {
          PearlButton({ batch.keys.forEach { picks[it] = true } }) { Text(stringResource(R.string.select_all)) }
          ActionButton({
            for ((i, candidate) in batch) if (picks[i] == true) rows[i] = rows[i].relinked(candidate)
            proposals = null
            changed()
          }, Modifier.fillMaxWidth(), enabled = picks.any { it.value }) { Text(stringResource(R.string.editor_replace)) }
        }
        PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.player_back)) }
      }
      index != null -> {
        val row = rows[index]
        var title by remember(index) { mutableStateOf(row.title) }
        Detail(row.path)
        EntryField(title, { title = it.take(512) }, Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.meta_title)) }, singleLine = true)
        ActionButton({
          rows[index] = row.copy(title = title.trim())
          changed()
          editing = null
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.editor_save)) }
        Option(R.string.editor_replace, Icons.Rounded.FindReplace) { picker = index }
        if (row.item != null) Option(R.string.player_play, Icons.Rounded.PlayArrow) { play(index) }
        Option(R.string.queue_remove, Icons.Rounded.RemoveCircleOutline) {
          rows.removeAt(index)
          editing = null
          changed()
        }
        PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.player_back)) }
      }
      else -> {
        saved?.let { Detail(stringResource(R.string.editor_saved, it.path)) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          EntryField(name, { name = it; changed() }, Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(R.string.batch_name)) })
          for (format in listOf("m3u8", "m3u")) ScopeButton(format == ext, { ext = format; changed() },
            { Text(format.uppercase()) })
        }
        SheetAction({ Text(folder.path, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
          { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.choose_destination)) }) { directory = true }
        MediaSetting(R.string.audio_relative, relative, { relative = it; changed() })
        if (missing > 0) {
          SheetAction({ Text(stringResource(R.string.audio_repair) + " · " + missing) },
            { Icon(Icons.Rounded.LinkOff, null) }) {
            val current = rows.toList()
            run(R.string.analysis_failed) {
              proposals = withContext(Dispatchers.IO) { repo.replacements(current) { progress = it } }
            }
          }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.queue_title) + " · " + rows.size, Modifier.weight(1f))
          ToolButton({ picker = -1 }, enabled = rows.size < 10000) {
            Icon(Icons.Rounded.Add, stringResource(R.string.cat_audio))
          }
          ToolButton({ play(0) }, enabled = rows.size > missing) {
            Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play))
          }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), state = list) {
          itemsIndexed(rows) { i, row ->
            fun move(to: Int) {
              rows.add(to, rows.removeAt(i))
              changed()
              scope.launch { list.animateScrollToItem(maxOf(to - 1, 0)) }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f).clickable { editing = i }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (row.item == null) Icon(Icons.Rounded.LinkOff, stringResource(R.string.audio_repair),
                  tint = MaterialTheme.colorScheme.error)
                else Thumbnail(row.item, Modifier.size(40.dp))
                Column(Modifier.weight(1f)) {
                  Text((i + 1).toString() + ". " + row.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(row.item?.path ?: row.path, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    style = MaterialTheme.typography.bodySmall)
                }
              }
              ToolButton({ move(i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_up)) }
              ToolButton({ move(i + 1) }, enabled = i < rows.lastIndex) {
                Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_down))
              }
            }
          }
        }
        val valid = base.isNotBlank() && FileOperations.isValidName(targetName) && rows.isNotEmpty() && missing == 0
        ActionButton(::save, Modifier.fillMaxWidth(), enabled = valid) {
          Text(stringResource(if (input == null) R.string.media_playlist else R.string.editor_copy))
        }
        PearlButton(::dismiss, Modifier.fillMaxWidth()) {
          Text(stringResource(if (saved == null) R.string.rename_cancel else R.string.review_done))
        }
      }
    }
  }
}
