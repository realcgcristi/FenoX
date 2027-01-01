package com.local.filemanager.ui.viewer

import androidx.compose.foundation.verticalScroll
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun Transcribe(file: File, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val locale = LocalConfiguration.current.locales[0]
  val scope = rememberCoroutineScope()
  var pack by remember { mutableStateOf(speechPacks.firstOrNull { it.locale.language == locale.language }
    ?: speechPacks.first { it.language == "en-us" }) }
  var installed by remember(pack) { mutableStateOf(pack.installed(context)) }
  var rows by remember { mutableStateOf(emptyList<Cue>()) }
  var editing by remember { mutableStateOf<Cue?>(null) }
  var search by remember { mutableStateOf("") }
  var limit by remember(search) { mutableIntStateOf(40) }
  val filtered = remember(search, rows) { rows.filter { it.text.contains(search, true) } }
  var job by remember { mutableStateOf<Job?>(null) }
  var failure by remember { mutableIntStateOf(0) }
  var progress by remember { mutableIntStateOf(0) }
  var saved by remember { mutableStateOf<File?>(null) }
  var player by remember { mutableStateOf<ExoPlayer?>(null) }
  var playing by remember { mutableStateOf<Cue?>(null) }
  var stopAt by remember { mutableStateOf<Long?>(null) }
  var tool by remember { mutableIntStateOf(0) }
  var clip by remember { mutableStateOf<WaveCut?>(null) }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player?.pause(); playing = null }
  DisposableEffect(file) { onDispose { player?.release() } }
  fun run(error: Int, block: suspend () -> Unit) {
    if (job != null) return
    failure = 0
    progress = 0
    saved = null
    job = scope.launch {
      try {
        withContext(Dispatchers.IO) { block() }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failure = error
      } catch (_: LinkageError) {
        failure = R.string.speech_error
      } finally { job = null }
    }
  }
  var revision by remember(file) { mutableStateOf<String?>(null) }
  var stored by remember(file) { mutableStateOf(emptyList<Cue>()) }
  var sidecar by remember(file) { mutableStateOf<File?>(null) }
  var eligible by remember(file) { mutableStateOf(false) }
  val allow = eligible && SettingsStore.get(context).recording
  LaunchedEffect(file) {
    run(R.string.speech_error) {
      val plan = IndexPlan.read(context)
      eligible = plan.local && plan.filter(FindIndex.local)(file.path) && tagged(file.path) != null
      revision = com.local.filemanager.transfer.version(file)
      val existing = FindIndex.speech(context, file)
      stored = existing
      rows = existing
      sidecar = listOf("srt", "vtt", "SRT", "VTT").map { File(file.parentFile, file.nameWithoutExtension + "." + it) }
        .firstOrNull { it.isFile && it.canonicalFile == it }
    }
  }
  LaunchedEffect(playing, stopAt) {
    val end = stopAt ?: return@LaunchedEffect
    val audio = player ?: return@LaunchedEffect
    while (playing != null && audio.currentPosition < end) delay(30)
    if (playing != null) {
      audio.pause()
      playing = null
    }
  }
  fun listen(cue: Cue, bounded: Boolean = false) {
    val audio = player ?: ExoPlayer.Builder(context).build().also {
      player = it
      it.setAudioAttributes(AudioAttributes.DEFAULT, true)
      it.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
      it.addListener(object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) playing = null
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
          playing = null
          failure = R.string.viewer_failed
        }
      })
      it.prepare()
    }
    if (playing == cue && audio.playWhenReady) {
      audio.pause()
      playing = null
    } else {
      audio.seekTo(cue.start)
      audio.play()
      stopAt = cue.end.takeIf { bounded }
      playing = cue
    }
  }
  fun dismiss() {
    val active = job
    if (active == null) close() else active.cancel()
  }
  var translating by remember(file) { mutableStateOf(false) }
  var previous by remember(file) { mutableStateOf<List<Cue>?>(null) }
  fun stop() {
    player?.pause()
    playing = null
    tool = 0
  }
  clip?.let { cut ->
    WaveEditor(listOf(cut.entry), { clip = null }, cut.start..checkNotNull(cut.end))
    return
  }
  if (tool != 0) CueRange(rows, tool, playing, { listen(it, true) }, ::stop,
    trim = { start, end ->
      stop()
      run(R.string.editor_read) {
        check(revision != null && com.local.filemanager.transfer.version(file) == revision)
        clip = WaveCut(FileEntry(file.name, file.path, false, file.length(), file.lastModified()), start, end)
      }
    },
    export = { adjusted, format ->
      stop()
      run(R.string.editor_write) {
        check(revision != null && com.local.filemanager.transfer.version(file) == revision)
        saved = transcript(context, file, adjusted, format)
      }
    })
  if (translating) {
    TranslationSheet(rows, pack.locale.language, { translating = false }) {
      previous = rows
      rows = it
      saved = null
      search = ""
      translating = false
    }
    return
  }
  editing?.let { cue ->
    var text by remember(cue) { mutableStateOf(cue.text) }
    var start by remember(cue) { mutableStateOf((cue.start / 1000.0).toString()) }
    var end by remember(cue) { mutableStateOf((cue.end / 1000.0).toString()) }
    fun ms(value: String) = value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).toLong() }
    val a = ms(start)
    val b = ms(end)
    val at = rows.indexOf(cue)
    val wave = com.local.filemanager.ui.player.peaks(Uri.fromFile(file))
    val valid = a != null && b != null && a >= (rows.getOrNull(at - 1)?.end ?: 0L) && a < b &&
      b <= (rows.getOrNull(at + 1)?.start ?: wave?.length?.takeIf { it > 0 } ?: Long.MAX_VALUE)
    WindowPrompt({ editing = null }, title = {
      Text(stringResource(R.string.luna_edit) + " · " + formatDuration(cue.start))
    }, text = {
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        EntryField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true)
        Detail(stringResource(R.string.subtitle_time))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          EntryField(start, { start = it }, Modifier.weight(1f), label = { Text("A") }, singleLine = true)
          EntryField(end, { end = it }, Modifier.weight(1f), label = { Text("B") }, singleLine = true)
        }
        if (wave != null) com.local.filemanager.ui.player.Waveform(wave, a ?: cue.start, a, b) { time ->
          if (kotlin.math.abs(time - (a ?: cue.start)) <= kotlin.math.abs(time - (b ?: cue.end)))
            start = (time / 1000.0).toString()
          else end = (time / 1000.0).toString()
        }
        ToolButton({ if (a != null && b != null && valid) listen(cue.copy(start = a, end = b), true) }) {
          Text(stringResource(R.string.player_play))
        }
      }
    }, confirmButton = {
      ActionButton({
        val next = cue.copy(start = a ?: cue.start, end = b ?: cue.end, text = text.replace('\n', ' ').replace('\r', ' ').trim())
        rows = rows.map { if (it === cue) next else it }
        if (playing == cue) playing = next
        saved = null
        editing = null
      }, enabled = valid && text.isNotBlank()) { Text(stringResource(R.string.editor_save)) }
    }, dismissButton = {
      PearlButton({ editing = null }) { Text(stringResource(R.string.rename_cancel)) }
    })
  }
  BrowserSheet(stringResource(R.string.transcribe), ::dismiss) {
    Detail(file.name)
    if (job == null) {
      if (rows.isEmpty()) Detail(stringResource(R.string.speech_hint))
      if (rows.isEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (model in speechPacks) ScopeButton(pack == model, { pack = model; failure = 0 },
          { Text(model.locale.getDisplayLanguage(locale)) })
      }
      if (rows.isEmpty()) sidecar?.let { matched ->
        Option(R.string.subtitle_open, Icons.Rounded.Subtitles) {
          run(R.string.speech_error) { rows = subtitles(matched) }
        }
      }
      if (!installed && rows.isEmpty()) {
        ActionButton({
          run(R.string.ocr_download_error) {
            pack.install(context) { progress = it }
            installed = true
          }
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.remote_download) + " · " + formatSize(pack.size)) }
      } else if (rows.isEmpty()) {
        ActionButton({
          run(R.string.speech_error) {
            rows = transcribe(context, file, pack) { n, partial -> progress = n; rows = partial }
            if (rows.isEmpty()) failure = R.string.speech_none
          }
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.transcribe)) }
        PearlButton({
          run(R.string.ocr_remove_error) { pack.remove(context); installed = false }
        }) { Text(stringResource(R.string.ocr_remove)) }
      }
      if (rows.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          EntryField(search, { search = it }, Modifier.weight(1f).padding(6.dp),
            label = { Text(stringResource(R.string.search)) }, singleLine = true)
          ToolButton({ player?.pause(); playing = null; rows = emptyList(); search = ""; saved = null; previous = null }) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
          }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
          for (format in listOf("txt", "srt", "vtt")) PearlButton({
            run(R.string.editor_write) { saved = transcript(context, file, rows, format) }
          }) {
            Icon(Icons.Rounded.SaveAlt, stringResource(R.string.editor_save))
            Text(format.uppercase(), Modifier.padding(start = 4.dp))
          }
        }
        if (rows.size > 1) Option(R.string.video_delay, Icons.Rounded.Schedule) {
          stop()
          tool = R.string.video_delay
        }
        Option(R.string.studio_wave, Icons.Rounded.ContentCut) {
          stop()
          tool = R.string.studio_wave
        }
        val source = previous
        if (source == null) Option(R.string.studio_translate, Icons.Rounded.Translate) {
          player?.pause()
          playing = null
          translating = true
        } else {
          Option(R.string.editor_undo, Icons.Rounded.Restore) { rows = source; previous = null; saved = null }
          Credit()
        }
        if (allow) {
          if (rows != stored) {
            Detail(stringResource(R.string.subtitle_hint))
            Option(R.string.index_spoken, Icons.Rounded.Search) {
              val snapshot = rows
              run(R.string.editor_write) { FindIndex.store(context, file, snapshot, revision); stored = snapshot }
            }
          }
          if (stored.isNotEmpty()) Option(R.string.index_remove, Icons.Rounded.DeleteOutline) {
            run(R.string.editor_write) { FindIndex.store(context, file, emptyList(), revision); stored = emptyList() }
          }
        }
        saved?.let { output ->
          Detail(stringResource(R.string.editor_saved, output.name))
          if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(output.path) }
        }
      }
    } else {
      LoadingBar(Modifier.fillMaxWidth())
      Detail("$progress%")
      PearlButton(::dismiss) { Text(stringResource(R.string.rename_cancel)) }
    }
    if (failure != 0) Text(stringResource(failure), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
    if (rows.isNotEmpty()) {
      if (filtered.isEmpty()) Detail(stringResource(R.string.search_no_match))
      for (cue in filtered.take(limit)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.clickable { listen(cue) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (playing == cue) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(
              if (playing == cue) R.string.player_pause else R.string.player_play))
            Text(formatDuration(cue.start), Modifier.padding(end = 10.dp), color = MaterialTheme.colorScheme.primary)
          }
          SelectionContainer(Modifier.weight(1f)) { Text(cue.text, Modifier.padding(vertical = 6.dp)) }
          if (job == null) ToolButton({ editing = cue }) {
            Icon(Icons.Rounded.Edit, stringResource(R.string.luna_edit))
          }
        }
      }
      if (filtered.size > limit) PearlButton({ limit += 40 }) { Text(stringResource(R.string.find_more)) }
    }
    if (job == null) PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
