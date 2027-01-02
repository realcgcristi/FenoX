package com.local.filemanager.ui.viewer

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.browser.Operation
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

private data class Passage(val line: Int, val cut: Cut)

private fun retime(rows: List<Cue>, cuts: List<Cut>) = buildList {
  var offset = 0L
  for (cut in cuts) {
    for (cue in rows) {
      val start = maxOf(cue.start, cut.start)
      val end = minOf(cue.end, cut.end)
      if (end > start && cue.text.isNotBlank()) {
        require(size < 50_000)
        add(Cue(offset + start - cut.start, offset + end - cut.start, cue.text))
      }
    }
    offset += cut.length
  }
}

private suspend fun FileRepository.combine(
  source: Footage, cuts: List<Cut>, track: SoundTrack, video: Boolean, original: () -> Unit, status: (String) -> Unit,
): File {
  original()
  val entry = source.original.entry()
  val audio = cuts.map { WaveCut(entry, it.start, it.end, track = track) }
  val file = source.file
  val folder = checkNotNull(file.parentFile)
  var suffix = "-clip"
  var n = 1
  val ext = if (video) ".mp4" else ".m4a"
  while (listOf(ext, ".srt").any { File(folder, file.nameWithoutExtension + suffix + it).exists() }) {
    require(++n < 10_000)
    suffix = "-clip-$n"
  }
  fun valid(): Boolean {
    original()
    return source.original.matches() && !TransferService.inUse(file.path)
  }
  check(valid())
  if (!video) {
    return mediaCopy(folder, file.nameWithoutExtension + suffix + ext, ::valid) { stage ->
      recordCuts(stage, audio, SoundOutput.M4A, status)
    }
  }
  // bind the requested track explicitly instead of letting transformer pick another language
  val temp = File.createTempFile("clip-", ".m4a", context.cacheDir)
  return try {
    recordCuts(temp, audio, SoundOutput.M4A, status)
    exportCuts(source, cuts, suffix, temp, ::valid) { status("$it%") }
  } finally { temp.delete() }
}

@Composable
internal fun SentenceEditor(
  file: File, rows: List<Cue>, track: SoundTrack, original: () -> Unit, close: () -> Unit,
) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  val sequence = remember { mutableStateListOf<Passage>() }
  var movie by remember { mutableStateOf<Footage?>(null) }
  var video by remember { mutableStateOf(false) }
  var tracks by remember { mutableStateOf(emptyList<SoundTrack>()) }
  var active by remember { mutableStateOf(track) }
  var keep by remember { mutableStateOf(false) }
  var arranging by remember { mutableStateOf(false) }
  var editing by remember { mutableIntStateOf(-1) }
  var preview by remember { mutableStateOf<List<Cut>?>(null) }
  var query by remember { mutableStateOf("") }
  val matches by produceState(rows.indices.toList(), query) {
    value = withContext(Dispatchers.Default) { rows.indices.filter { rows[it].text.contains(query.trim(), true) } }
  }
  var clip by remember { mutableStateOf<Pair<File, String?>?>(null) }
  var captions by remember { mutableStateOf<File?>(null) }
  LaunchedEffect(file) {
    work.run({
      original()
      val source = repo.mediaInput(file.snapshot().entry())
      val choices = file.sounds()
      require(choices.any { it.number == track.number })
      tracks = choices
      file.inspect {
        val duration = checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
        require(duration in 100..Long.MAX_VALUE / 1000)
        Footage(source, file, duration, true) to (extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
      }
    }) { (recording, hasVideo) ->
      video = hasVideo
      keep = hasVideo
      movie = recording
    }
  }
  val source = movie
  val play = preview
  val saved = clip
  fun back() {
    when {
      work.busy -> work.cancel()
      editing >= 0 -> editing = -1
      arranging && saved == null -> arranging = false
      else -> close()
    }
  }
  fun export() {
    if (source == null) return
    val plan = sequence.map { it.cut }
    work.run({
      val text = retime(rows, plan)
      require(text.isNotEmpty())
      val (result, key) = saved ?: run {
        val out = repo.combine(source, plan, active, keep, original) { work.status = it }
        (out to version(out)).also { clip = it }
      }
      check(key != null && version(result) == key)
      transcript(context, result, text, "srt")
    }) { captions = it }
  }
  if (play != null && source != null) {
    StoryPreview(source, play, active) { preview = null }
    return
  }
  val list = rememberLazyListState()
  DocumentDialog(::back) {
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.cut_text), ::back) {
        if (source != null && !work.busy && sequence.isNotEmpty() && saved == null) {
          ToolButton({ preview = sequence.map { it.cut } }) {
            Icon(Icons.Rounded.PlayArrow, stringResource(R.string.sync_preview))
          }
        }
      }
      Column(Modifier.weight(1f).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (work.busy) {
          Text(work.status)
          LoadingBar(Modifier.fillMaxWidth())
          BorderButton(work::cancel) { Text(stringResource(R.string.rename_cancel)) }
        } else if (saved != null) {
          Text(saved.first.path)
          val srt = captions
          if (srt != null) Text(srt.path)
          else {
            Text(stringResource(R.string.cut_missing), color = MaterialTheme.colorScheme.error)
            ActionButton(::export) { Text(stringResource(R.string.updates_retry)) }
          }
          BorderButton(close) { Text(stringResource(R.string.review_done)) }
        } else if (source != null) {
          if (work.failed) Text(stringResource(R.string.editor_write), color = MaterialTheme.colorScheme.error)
          Text(stringResource(R.string.video_track, active.number + 1) + "   ·   " +
            stringResource(R.string.selected_count, sequence.size) + "   ·   " + formatDuration(sequence.sumOf { it.cut.length }),
            style = MaterialTheme.typography.labelLarge)
          if (editing in sequence.indices) {
            val current = sequence[editing]
            val cut = current.cut
            val row = rows[current.line]
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
              Text(row.text, maxLines = 6, overflow = TextOverflow.Ellipsis)
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cut_edges), Modifier.weight(1f))
                ToolButton({ preview = listOf(cut) }) {
                  Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play))
                }
              }
              for (start in listOf(true, false)) {
                val position = if (start) cut.start else cut.end
                Text((if (start) "A   " else "B   ") + row.time(position, true))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                  for (ms in listOf(-5000L, -1000L, -100L, 100L, 1000L, 5000L)) {
                    val value = if (start) (position + ms).coerceIn(0L, cut.end - 100)
                      else (position + ms).coerceIn(cut.start + 100, source.length)
                    PearlButton({
                      val next = if (start) cut.copy(start = value) else cut.copy(end = value)
                      sequence[editing] = current.copy(cut = next)
                    }, enabled = value != position) {
                      Text((if (ms > 0) "+" else "") + (ms / 1000.0).toString() + " s")
                    }
                  }
                }
              }
            }
            ActionButton(::back, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
          } else if (!arranging) {
            Text(stringResource(R.string.cut_hint), style = MaterialTheme.typography.bodySmall)
            EntryField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
              label = { Text(stringResource(R.string.search)) })
            LazyColumn(Modifier.weight(1f), state = list) {
              itemsIndexed(matches) { _, i ->
                val row = rows[i]
                val index = sequence.indexOfFirst { it.line == i }
                val start = row.start.coerceIn(0, source.length - 100)
                val end = row.end.coerceIn(start + 100, source.length)
                val cut = Cut(start, end)
                val available = row.start < source.length && row.end > 0 && row.end > row.start
                val colors = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth().background(if (index < 0) colors.surface else colors.primaryContainer)
                  .semantics { selected = index >= 0 }
                  .clickable(enabled = index >= 0 || available && sequence.size < 60) {
                    if (index >= 0) sequence.removeAt(index) else sequence.add(Passage(i, cut))
                  }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                  Text(if (index < 0) "+" else (index + 1).toString(), Modifier.width(32.dp))
                  Column(Modifier.weight(1f)) {
                    Text(row.time(row.start, true), style = MaterialTheme.typography.labelSmall)
                    Text(row.text)
                  }
                  ToolButton({ preview = listOf(cut) }, enabled = available) {
                    Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play))
                  }
                }
              }
            }
            ActionButton({ arranging = true }, Modifier.fillMaxWidth(), enabled = sequence.isNotEmpty()) {
              Text(stringResource(R.string.clip_join))
            }
          } else {
            LazyColumn(Modifier.weight(1f)) {
              itemsIndexed(sequence) { index, item ->
                val row = rows[item.line]
                fun move(to: Int) { sequence.add(to, sequence.removeAt(index)) }
                Row(Modifier.fillMaxWidth().clickable { editing = index }.padding(vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                  Column(Modifier.weight(1f)) {
                    Text((index + 1).toString() + "   " + row.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(row.time(item.cut.start, true) + " → " + row.time(item.cut.end, true),
                      style = MaterialTheme.typography.labelSmall)
                  }
                  ToolButton({ editing = index }) { Icon(Icons.Rounded.ContentCut, stringResource(R.string.cut_edges)) }
                  ToolButton({ move(index - 1) }, enabled = index > 0) {
                    Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_up))
                  }
                  ToolButton({ move(index + 1) }, enabled = index < sequence.lastIndex) {
                    Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_down))
                  }
                }
              }
            }
            if (tracks.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              for (option in tracks) ScopeButton(active.number == option.number, { active = option }, {
                Text(stringResource(R.string.video_track, option.number + 1) + option.language?.let { " · $it" }.orEmpty())
              })
            }
            if (video) MediaSetting(R.string.cut_sound, keep, { keep = it })
            ActionButton(::export, Modifier.fillMaxWidth()) {
              Text(stringResource(R.string.editor_copy) + (if (keep) " · MP4" else " · M4A") + " + SRT")
            }
          }
        } else if (work.failed) Text(stringResource(R.string.viewer_failed), color = MaterialTheme.colorScheme.error)
      }
    }
  }
}
