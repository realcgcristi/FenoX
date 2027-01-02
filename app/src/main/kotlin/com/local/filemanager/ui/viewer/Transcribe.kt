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

internal class Transcripts : androidx.lifecycle.ViewModel() {
  var draft by mutableStateOf<Transcript?>(null)
}

internal val LocalTranscripts = staticCompositionLocalOf<Transcripts?> { null }

internal class CueInput(val cue: Cue) {
  val text = mutableStateOf(cue.text)
  val start = mutableStateOf((cue.start / 1000.0).toString())
  val end = mutableStateOf((cue.end / 1000.0).toString())
  val discard = mutableStateOf(false)
}

internal class Transcript(val file: File, language: String, val locations: Boolean) {
  var pack by mutableStateOf(speechPacks.firstOrNull { it.locale.language == language }
    ?: speechPacks.first { it.language == "en-us" })
  var rows by mutableStateOf(emptyList<Cue>())
  var clean by mutableStateOf(emptyList<Cue>())
  var partial by mutableStateOf(false)
  var audioTracks by mutableStateOf(emptyList<SoundTrack>())
  var track by mutableStateOf(SoundTrack())
  var editing by mutableStateOf<CueInput?>(null)
  var search by mutableStateOf("")
  var failure by mutableIntStateOf(0)
  var progress by mutableIntStateOf(0)
  var saved by mutableStateOf<File?>(null)
  var range by mutableStateOf<CueSelection?>(null)
  val tape = TapeSelection()
  var revision by mutableStateOf<String?>(null)
  var stored by mutableStateOf(emptyList<Cue>())
  var indexed by mutableStateOf<SoundTrack?>(null)
  var sidecars by mutableStateOf(emptyList<File>())
  var eligible by mutableStateOf(false)
  var previous by mutableStateOf<List<Cue>?>(null)
  var loaded = false
}

@Composable
internal fun TranscriptsPanel(reveal: (String) -> Unit) {
  val session = LocalTranscripts.current ?: return
  val draft = session.draft ?: return
  key(draft) {
    draft.Sheet(if (draft.locations) reveal else null) { session.draft = null }
  }
}

@Composable
internal fun Transcribe(file: File, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val session = LocalTranscripts.current
  val language = LocalConfiguration.current.locales[0].language
  if (session == null) {
    remember(file) { Transcript(file, language, reveal != null) }.Sheet(reveal, close)
  } else LaunchedEffect(file) {
    if (session.draft == null) session.draft = Transcript(file, language, reveal != null)
    close()
  }
}

@Composable
private fun Transcript.Sheet(reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val locale = LocalConfiguration.current.locales[0]
  val scope = rememberCoroutineScope()
  var installed by remember(pack) { mutableStateOf(pack.installed(context)) }
  var decision by remember(file) { mutableStateOf<(() -> Unit)?>(null) }
  var limit by remember(search) { mutableIntStateOf(40) }
  val filtered = remember(search, rows) { rows.filter { it.text.contains(search, true) } }
  var job by remember { mutableStateOf<Job?>(null) }
  var player by remember { mutableStateOf<ExoPlayer?>(null) }
  var playing by remember { mutableStateOf<Cue?>(null) }
  var stopAt by remember { mutableStateOf<Long?>(null) }
  var clip by remember { mutableStateOf<WaveCut?>(null) }
  var sequence by remember { mutableStateOf(false) }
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
  val settings = SettingsStore.get(context)
  val paused by settings.paused.collectAsState()
  val omissions by settings.omissions.collectAsState()
  val visible = remember(omissions, file) { !settings.omitted(file.path) }
  val allow = eligible && !paused && settings.recording && visible
  fun original() {
    check(revision != null && com.local.filemanager.transfer.version(file) == revision && file.canonicalFile == file)
  }
  LaunchedEffect(file) {
    if (loaded) return@LaunchedEffect
    run(R.string.speech_error) {
      val plan = IndexPlan.read(context)
      val searchable = plan.local && plan.filter(FindIndex.local)(file.path) && tagged(file.path) != null
      val version = com.local.filemanager.transfer.version(file)
      val existing = if (settings.recording) FindIndex.speech(context, file) else emptyList()
      val tracks = runCatching { file.sounds() }.getOrDefault(emptyList())
      val base = file.nameWithoutExtension
      val companions = file.parentFile?.listFiles { _, name ->
        name.substringAfterLast('.').lowercase() in listOf("srt", "vtt") && sidecar(base, name)
      }.orEmpty().filter {
        !settings.omitted(it.path) && it.isFile && it.canRead() && it.length() in 1..8388608 &&
          runCatching { it.canonicalFile == it }.getOrDefault(false)
      }.sortedBy { it.name.lowercase() }
      withContext(Dispatchers.Main) {
        eligible = searchable
        revision = version
        stored = existing
        clean = existing
        rows = existing
        audioTracks = tracks
        track = existing.firstOrNull()?.track ?: tracks.firstOrNull() ?: SoundTrack()
        indexed = track
        sidecars = companions
        loaded = true
      }
    }
  }
  LaunchedEffect(player, playing, stopAt) {
    val end = stopAt ?: return@LaunchedEffect
    val audio = player ?: return@LaunchedEffect
    while (playing != null && player === audio && audio.currentPosition < end) delay(30)
    if (playing != null && player === audio) {
      audio.pause()
      playing = null
    }
  }
  var activeTrack by remember(file) { mutableStateOf(track) }
  var supported by remember(file) { mutableStateOf(true) }
  fun listen(cue: Cue, bounded: Boolean = false, audition: SoundTrack = track) {
    if (activeTrack != audition) {
      player?.release()
      player = null
      playing = null
      activeTrack = audition
    }
    val audio = player ?: ExoPlayer.Builder(context).build().also {
      val owner = it
      player = owner
      supported = true
      it.setAudioAttributes(AudioAttributes.DEFAULT, true)
      it.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
      it.addListener(object : Player.Listener {
        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
          if (player !== owner) return
          supported = owner.audio(tracks, audition)
          if (!supported) {
            owner.pause()
            playing = null
            failure = R.string.viewer_failed
          }
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
          if (player === owner && playbackState == Player.STATE_ENDED) playing = null
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
          if (player !== owner) return
          playing = null
          failure = R.string.viewer_failed
        }
      })
      it.prepare()
    }
    if (!supported) { failure = R.string.viewer_failed; return }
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
  var translating by remember(file) { mutableStateOf(false) }
  fun stop() {
    player?.pause()
    playing = null
    range = null
  }
  fun request(action: () -> Unit) {
    stop()
    if (partial || rows != clean) decision = action else action()
  }
  fun dismiss() {
    val active = job
    if (active == null) request(close) else active.cancel()
  }
  fun reset() {
    tape.move(0)
    rows = emptyList()
    clean = emptyList()
    search = ""
    saved = null
    previous = null
    partial = false
    failure = 0
    progress = 0
  }
  fun recognize() {
    stop()
    val prefix = if (partial) rows else emptyList()
    val start = prefix.lastOrNull()?.end ?: 0L
    run(R.string.speech_error) {
      original()
      partial = true
      val work = currentCoroutineContext()
      val result = transcribe(context, file, pack, track.number, start) { n, cues ->
        work.ensureActive()
        progress = n
        rows = prefix + cues
      }
      currentCoroutineContext().ensureActive()
      original()
      rows = prefix + result
      partial = false
      if (rows.isEmpty()) failure = R.string.speech_none
    }
  }
  fun save(format: String, after: (() -> Unit)? = null) {
    val snapshot = rows
    if (partial || snapshot.isEmpty()) return
    run(R.string.editor_write) {
      original()
      val copy = transcript(context, file, snapshot, format)
      saved = copy
      if (format != "txt") {
        clean = snapshot
        sidecars = (listOf(copy) + sidecars).distinct()
      }
      if (after != null) withContext(Dispatchers.Main) { after() }
    }
  }
  decision?.let { action ->
    WindowPrompt({ decision = null }, title = {
      Text(stringResource(if (partial) R.string.verify_pending else R.string.editor_unsaved))
    }, text = { Text(file.name) }, dismissButton = {
      FlowRow {
        PearlButton({ decision = null }) { Text(stringResource(R.string.rename_cancel)) }
        PearlButton({ decision = null; action() }) { Text(stringResource(R.string.editor_discard)) }
      }
    }, confirmButton = {
      if (partial) ActionButton({ decision = null; recognize() }) { Text(stringResource(R.string.transfer_resume)) }
      else ActionButton({ decision = null; save("srt", action) }) { Text(stringResource(R.string.editor_copy) + " · SRT") }
    })
    return
  }
  if (sequence) {
    SentenceEditor(file, rows, track, ::original) { sequence = false }
    return
  }
  clip?.let { cut ->
    WaveEditor(listOf(cut.entry), { clip = null }, cut.start..checkNotNull(cut.end), cut.track)
    return
  }
  fun trim(start: Long, end: Long, source: SoundTrack) {
    stop()
    run(R.string.editor_read) {
      original()
      clip = WaveCut(FileEntry(file.name, file.path, false, file.length(), file.lastModified()), start, end, track = source)
    }
  }
  range?.CueRange(playing, { listen(it, true) }, ::stop,
    trim = { start, end -> trim(start, end, track) },
    export = { adjusted, format ->
      stop()
      run(R.string.editor_write) {
        original()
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
  editing?.let { edit ->
    val cue = edit.cue
    var text by edit.text
    var start by edit.start
    var end by edit.end
    val a = seconds(start)
    val b = seconds(end)
    val at = remember(rows, edit) { rows.indexOfFirst { it === cue } }
    val window = (cue.start - 5000L).coerceAtLeast(0L)..(cue.end + 5000L)
    val wave = com.local.filemanager.ui.player.peaks(Uri.fromFile(file), track.number, window)
    // preserve existing overlaps when two speakers share a timestamp
    val earliest = minOf(cue.start, rows.getOrNull(at - 1)?.end ?: 0L)
    val nextStart = rows.getOrNull(at + 1)?.start ?: Long.MAX_VALUE
    val latest = maxOf(cue.end, minOf(nextStart, wave?.duration?.takeIf { it > 0 } ?: Long.MAX_VALUE))
    val valid = at >= 0 && a != null && b != null && a in earliest..nextStart && a < b && b <= latest
    var discard by edit.discard
    fun cancel() {
      if (text == cue.text && a == cue.start && b == cue.end) editing = null else discard = true
    }
    if (discard) {
      WindowPrompt({ discard = false }, title = { Text(stringResource(R.string.editor_unsaved)) },
        confirmButton = { ActionButton({ editing = null }) { Text(stringResource(R.string.editor_discard)) } },
        dismissButton = { PearlButton({ discard = false }) { Text(stringResource(R.string.rename_cancel)) } })
      return
    }
    WindowPrompt(::cancel, title = {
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
        rows = rows.toMutableList().apply { set(at, next) }
        if (playing == cue) playing = next
        saved = null
        editing = null
      }, enabled = valid && text.isNotBlank()) { Text(stringResource(R.string.editor_save)) }
    }, dismissButton = {
      PearlButton(::cancel) { Text(stringResource(R.string.rename_cancel)) }
    })
  }
  BrowserSheet(stringResource(R.string.transcribe), ::dismiss) {
    Detail(file.name)
    if (job == null && partial) {
      Detail(stringResource(R.string.verify_pending) + " · " + progress + "%")
      ActionButton(::recognize, Modifier.fillMaxWidth()) { Text(stringResource(R.string.transfer_resume)) }
      PearlButton({ request(::reset) }) { Text(stringResource(R.string.refresh)) }
    } else if (job == null) {
      if (audioTracks.size > 1) {
        Detail(stringResource(R.string.video_audio))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (candidate in audioTracks) {
            val label = stringResource(R.string.video_track, candidate.number + 1) +
              (candidate.language?.let { " · " + java.util.Locale.forLanguageTag(it).getDisplayName(locale) } ?: "")
            ScopeButton(candidate == track, {
              stop()
              player?.release()
              player = null
              track = candidate
              activeTrack = candidate
            }, { Text(label) })
          }
        }
      }
      if (rows.isEmpty()) Detail(stringResource(R.string.speech_hint))
      if (rows.isEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (model in speechPacks) ScopeButton(pack == model, { pack = model; failure = 0 },
          { Text(model.locale.getDisplayLanguage(locale)) })
      }
      if (rows.isEmpty() && sidecars.isNotEmpty()) {
        Detail(stringResource(R.string.subtitle_open))
        for (matched in sidecars) PearlButton({
          run(R.string.speech_error) {
            original()
            check(!settings.omitted(matched.path))
            val imported = subtitles(matched)
            rows = imported
            clean = imported
          }
        }) { Text(matched.name) }
      }
      if (!installed && rows.isEmpty()) {
        ActionButton({
          run(R.string.ocr_download_error) {
            pack.install(context) { progress = it }
            installed = true
          }
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.remote_download) + " · " + formatSize(pack.size)) }
      } else if (rows.isEmpty()) {
        ActionButton(::recognize, Modifier.fillMaxWidth()) { Text(stringResource(R.string.transcribe)) }
        PearlButton({
          run(R.string.ocr_remove_error) { pack.remove(context); installed = false }
        }) { Text(stringResource(R.string.ocr_remove)) }
      }
      if (rows.isNotEmpty()) {
        if (LocalConsole.current == Style.Tape) TapeTranscript(
          file, rows, tape, track, audioTracks.firstOrNull { it != track }, previous, activeTrack, playing,
          { player?.currentPosition }, { cue, lane -> listen(cue, true, lane) }, ::stop,
          { editing = CueInput(it) }, { translating = true }, ::trim,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          EntryField(search, { search = it }, Modifier.weight(1f).padding(6.dp),
            label = { Text(stringResource(R.string.search)) }, singleLine = true)
          ToolButton({ request(::reset) }) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
          }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
          for (format in listOf("txt", "srt", "vtt")) PearlButton({
            save(format)
          }) {
            Icon(Icons.Rounded.SaveAlt, stringResource(R.string.editor_save))
            Text(format.uppercase(), Modifier.padding(start = 4.dp))
          }
        }
        Option(R.string.cut_text, Icons.Rounded.MovieCreation) {
          stop()
          sequence = true
        }
        if (rows.size > 1) Option(R.string.video_delay, Icons.Rounded.Schedule) {
          stop()
          range = CueSelection(rows, R.string.video_delay)
        }
        Option(R.string.studio_wave, Icons.Rounded.ContentCut) {
          stop()
          range = CueSelection(rows, R.string.studio_wave)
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
          if (rows != stored || indexed != track) {
            Detail(stringResource(R.string.subtitle_hint))
            Option(R.string.index_spoken, Icons.Rounded.Search) {
              val snapshot = rows
              val audio = track
              run(R.string.editor_write) {
                FindIndex.store(context, file, snapshot, revision, audio)
                indexed = audio
                stored = snapshot
              }
            }
          }
          if (stored.isNotEmpty()) Option(R.string.index_remove, Icons.Rounded.DeleteOutline) {
            run(R.string.editor_write) { FindIndex.store(context, file, emptyList(), revision); stored = emptyList() }
          }
        }
        saved?.let { output ->
          Detail(stringResource(R.string.editor_saved, output.name))
          if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { request { close(); reveal(output.path) } }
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
          if (job == null && !partial) ToolButton({ editing = CueInput(cue) }) {
            Icon(Icons.Rounded.Edit, stringResource(R.string.luna_edit))
          }
        }
      }
      if (filtered.size > limit) PearlButton({ limit += 40 }) { Text(stringResource(R.string.find_more)) }
    }
    if (job == null) com.local.filemanager.ui.browser.SheetDone(::dismiss)
  }
}
