package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import com.local.filemanager.playback.mediaPlayer
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.SoundFormat
import com.local.filemanager.data.SoundTrack
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.player.Waveform
import com.local.filemanager.ui.player.peaks
import com.local.filemanager.ui.theme.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal data class WaveCut(
  val entry: FileEntry, val start: Long = 0, val end: Long? = null, val fade: Long = 0,
  val track: SoundTrack = SoundTrack(),
)

internal suspend fun FileRepository.join(cuts: List<WaveCut>, type: SoundOutput, report: (String) -> Unit): File {
  val inputs = cuts.map { mediaInput(it.entry) }
  val first = File(cuts.first().entry.path)
  fun valid() = inputs.all { it.matches() && !TransferService.inUse(it.path) }
  return mediaCopy(checkNotNull(first.parentFile), first.nameWithoutExtension + "." + type.ext, ::valid) { stage ->
    recordCuts(stage, cuts, type, report)
  }
}

internal suspend fun FileRepository.recordCuts(
  stage: File, cuts: List<WaveCut>, type: SoundOutput, report: (String) -> Unit,
) {
  val job = currentCoroutineContext().job
  withContext(Dispatchers.IO) {
    var writer: SoundWriter? = null
    var layout: SoundFormat? = null
    var temporary = ByteBuffer.allocate(0)
    try {
      cuts.forEachIndexed { index, edit ->
        report((index + 1).toString() + "/" + cuts.size + " · " + edit.entry.name)
        var count = 0L
        File(edit.entry.path).decode(context, edit.start * 1000, edit.end?.times(1000), edit.track.number) { data, format, time, duration ->
          if (layout == null) {
            layout = format
            writer = SoundWriter(stage, type, format, 192, job)
            checkNotNull(writer).start()
          }
          require(layout == format)
          val at = (time * format.rate + 500_000L) / 1_000_000L
          val left = edit.start * format.rate / 1000
          val right = edit.end?.let { it * format.rate / 1000 }
            ?: if (edit.fade > 0 && duration > 0) duration * format.rate / 1_000_000 else Long.MAX_VALUE
          val frames = data.remaining() / format.stride
          val start = (left - at).coerceIn(0, frames.toLong()).toInt()
          val end = (right - at).coerceIn(0, frames.toLong()).toInt()
          if (end > start) {
            val size = (end - start) * format.stride
            if (temporary.capacity() < size) temporary = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            temporary.clear()
            data.position(start * format.stride)
            data.limit(end * format.stride)
            val fade = minOf(edit.fade * format.rate / 1000L, (right - left) / 2)
            if (fade <= 0) temporary.put(data)
            else for (i in start until end) {
              val gain = minOf(at + i - left, right - at - i - 1, fade).toDouble() / fade
              repeat(format.channels) { temporary.putShort((data.short * gain).roundToInt().toShort()) }
            }
            temporary.flip()
            checkNotNull(writer).write(temporary)
            count += end - start
          }
        }
        check(count > 0)
      }
      check(checkNotNull(writer).finish() > 0)
    } finally { writer?.close() }
  }
}

@Composable
internal fun WaveEditor(
  tracks: List<FileEntry>, close: () -> Unit, passage: LongRange? = null, track: SoundTrack = SoundTrack(),
) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  var cuts by remember(tracks, passage, track) {
    mutableStateOf(tracks.map { if (passage == null) WaveCut(it) else WaveCut(it, passage.first, passage.last, track = track) })
  }
  var window by remember(passage) {
    mutableStateOf(passage?.let { (it.first - 5000L).coerceAtLeast(0L)..(it.last + 5000L) })
  }
  var index by remember { mutableIntStateOf(0) }
  var type by remember { mutableStateOf(SoundOutput.WAV) }
  val cut = cuts[index]
  val uri = remember(cut.entry.path) { Uri.fromFile(File(cut.entry.path)) }
  val wave = peaks(uri, cut.track.number, window)
  val first = wave?.start ?: 0L
  val duration = first + (wave?.length ?: 0L)
  val end = cut.end ?: duration
  var saved by remember { mutableStateOf<File?>(null) }
  val player = remember { mediaPlayer(context).build().apply { setAudioAttributes(AudioAttributes.DEFAULT, true) } }
  var playing by remember { mutableStateOf(false) }
  var at by remember { mutableLongStateOf(0L) }
  fun stop() { player.pause(); playing = false }
  var supported by remember(uri) { mutableStateOf(true) }
  DisposableEffect(player) { onDispose { player.release() } }
  DisposableEffect(player, uri, cut.track) {
    val listener = object : androidx.media3.common.Player.Listener {
      override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
        supported = player.audio(tracks, cut.track)
        if (!supported) stop()
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop() }
  LaunchedEffect(uri) {
    stop()
    player.setMediaItem(MediaItem.fromUri(uri))
    player.prepare()
  }
  LaunchedEffect(playing) {
    while (playing) {
      at = player.currentPosition
      if (at >= end || player.playerError != null || player.playbackState == androidx.media3.common.Player.STATE_ENDED) stop()
      delay(40)
    }
  }
  fun change(next: WaveCut) {
    stop()
    cuts = cuts.toMutableList().apply { set(index, next) }
  }
  Workshop(R.string.studio_wave, close) { work ->
    val result = saved
    if (result != null) {
      Detail(stringResource(R.string.editor_saved, result.name) + " · " + formatSize(result.length()))
    } else {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ToolButton({ index-- }, enabled = index > 0) {
          Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous))
        }
        Text((index + 1).toString() + "/" + cuts.size + " · " + cut.entry.name, Modifier.weight(1f),
          maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        ToolButton({ index++ }, enabled = index < cuts.lastIndex) {
          Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next))
        }
      }
      if (cuts.size > 1) Detail(stringResource(R.string.studio_match))
      if (wave == null) LoadingBar(Modifier.fillMaxWidth())
      else if (!supported || duration - first < 2 || cut.start >= duration || end <= cut.start) Detail(stringResource(R.string.waveform_error))
      else {
        LaunchedEffect(end, duration) {
          if (end > duration) change(cut.copy(end = duration))
        }
        Waveform(wave, if (playing) at else cut.start, cut.start, end) { time ->
          if (time in cut.start until end) { player.seekTo(time); player.play(); playing = true }
        }
        RangeSlider(value = cut.start.toFloat()..minOf(end, duration).toFloat(), valueRange = first.toFloat()..duration.toFloat(), onValueChange = { range ->
          val a = range.start.toLong().coerceIn(first, duration - 1)
          change(cut.copy(start = a, end = range.endInclusive.toLong().coerceIn(a + 1, duration)))
        })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          ToolButton({
            if (playing) stop() else { player.seekTo(cut.start); player.play(); playing = true }
          }) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(
              if (playing) R.string.player_pause else R.string.player_play))
          }
          Text(timestamp(cut.start) + " · " + timestamp(end), Modifier.weight(1f))
          ToolButton({ window = null; change(WaveCut(cut.entry, track = cut.track)) }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
        }
        Detail(stringResource(R.string.studio_fade) + " · " + cut.fade + " ms")
        AquaSlider(cut.fade.toFloat(), { change(cut.copy(fade = it.toLong())) },
          Modifier.fillMaxWidth(), valueRange = 0f..5000f)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (kind in SoundOutput.entries) ScopeButton(type == kind, { type = kind }, { Text(kind.name) })
        }
        Run(R.string.editor_copy) {
          stop()
          val segments = cuts
          work.run({ repo.join(segments, type) { work.status = it } }) { saved = it }
        }
      }
    }
    com.local.filemanager.ui.browser.SheetDone(close)
  }
}
