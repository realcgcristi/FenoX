package com.local.filemanager.ui.player

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.Peaks
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.playback.mediaRevision
import com.local.filemanager.playback.local
import com.local.filemanager.data.Style
import com.local.filemanager.data.waveform
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.Loop
import com.local.filemanager.playback.Mixer
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private data class WaveKey(val uri: Uri, val revision: String, val track: Int, val range: LongRange?)
private val waves = android.util.LruCache<WaveKey, Peaks>(16)

@Composable
internal fun peaks(uri: Uri?, track: Int = 0, range: LongRange? = null): Peaks? {
  val context = LocalContext.current.applicationContext
  var result by remember(uri, track, range) { mutableStateOf<Peaks?>(null) }
  LaunchedEffect(uri, track, range) {
    if (uri != null && uri.scheme in listOf("file", "content")) {
      result = try {
        withContext(Dispatchers.IO) {
          val settings = SettingsStore.get(context)
          val revision = mediaRevision(context, uri)
          val key = revision?.takeIf { settings.recording }?.let { WaveKey(uri, it, track, range) }
          if (key != null) waves.get(key)?.let { return@withContext it }
          val wave = waveform(context, uri, track, range)
          if (revision != null) check(mediaRevision(context, uri) == revision)
          if (key != null && settings.recording) waves.put(key, wave)
          wave
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { Peaks(FloatArray(0), 0) }
    }
  }
  return result
}

@Composable
internal fun Waveform(wave: Peaks, time: Long, a: Long? = null, b: Long? = null, seek: (Long) -> Unit) {
  val bars = wave.bins
  if (bars.isEmpty()) {
    Detail(stringResource(R.string.waveform_error))
    return
  }
  val label = stringResource(R.string.waveform)
  val colors = MaterialTheme.colorScheme
  val length = wave.length.coerceAtLeast(1)
  val value = ((time - wave.start).toFloat() / length).coerceIn(0f, 1f)
  val latest by rememberUpdatedState(seek)
  Canvas(Modifier.fillMaxWidth().height(78.dp).background(colors.surfaceContainer)
    .semantics {
      contentDescription = label
      progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
      setProgress { latest(wave.start + (it.coerceIn(0f, 1f) * length).toLong()); true }
    }.pointerInput(length, wave.start) {
      fun move(x: Float) = latest(wave.start + (length * (x / size.width).coerceIn(0f, 1f)).toLong())
      detectTapGestures(onTap = { move(it.x) })
    }) {
    val width = size.width / bars.size
    if (a != null && b != null && b > a) drawRect(colors.primary.copy(.17f),
      Offset(size.width * (a - wave.start).coerceIn(0L, length) / length, 0f),
      androidx.compose.ui.geometry.Size(size.width * (minOf(b, wave.start + length) - maxOf(a, wave.start)).coerceAtLeast(0L) / length, size.height))
    bars.forEachIndexed { index, amplitude ->
      val x = index * width
      val dy = maxOf(1f, amplitude * size.height * .44f)
      drawLine(if (x < size.width * value) colors.primary else colors.onSurfaceVariant.copy(.55f),
        Offset(x, center.y - dy), Offset(x, center.y + dy), maxOf(width, 1f))
    }
    val x = size.width * value
    drawLine(colors.onSurface, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
  }
}

private fun seconds(ms: Long) = "%d:%02d.%01d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)

@Composable
internal fun EqualizerPanel(dismiss: () -> Unit) {
  val rows by Mixer.bands.collectAsStateWithLifecycle()
  val state by AudioPlayback.state.collectAsStateWithLifecycle()
  val uri by Mixer.source.collectAsStateWithLifecycle()
  val enabled by Mixer.enabled.collectAsStateWithLifecycle()
  val normalize by Mixer.replay.collectAsStateWithLifecycle()
  val gain by Mixer.gain.collectAsStateWithLifecycle()
  val loop by Mixer.loop.collectAsStateWithLifecycle()
  val speech by Mixer.speech.collectAsStateWithLifecycle()
  val style = LocalConsole.current
  val current = state.queue.getOrNull(state.currentIndex)
  var bookmarks by remember(uri) { mutableStateOf(false) }
  val local = current?.local() == true && current.mediaId == uri?.toString()
  if (bookmarks && local && uri != null) {
    Moments(requireNotNull(uri), AudioPlayback.position(), state.durationMs, loop, AudioPlayback::seekTo) { bookmarks = false }
    return
  }
  val wave = peaks(uri)
  val playing = loop
  BrowserSheet(stringResource(R.string.sound_tools), dismiss) {
    if (state.seekable) {
      if (wave != null) Waveform(wave, state.positionMs, playing?.a, playing?.b, AudioPlayback::seekTo)
      else AquaSlider((state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f),
        { AudioPlayback.seekTo((state.durationMs * it).toLong()) })
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BorderButton({ Mixer.loop.value = Loop(AudioPlayback.position()) }, Modifier.weight(1f)) {
          Text("A " + (playing?.let { seconds(it.a) } ?: ""))
        }
        BorderButton({
          val end = AudioPlayback.position()
          if (playing != null && end > playing.a + 150) {
            Mixer.loop.value = playing.copy(b = end)
            AudioPlayback.seekTo(playing.a)
          }
        }, Modifier.weight(1f), enabled = playing != null && state.positionMs > playing.a + 150) {
          Text("B " + (playing?.b?.let(::seconds) ?: ""))
        }
        ToolButton({ Mixer.loop.value = null }) { Text(stringResource(R.string.analysis_clear)) }
      }
      if (local) BorderButton({ bookmarks = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.moments_title)) }
    }
    @Composable fun choice(label: String, on: Boolean, change: (Boolean) -> Unit) {
      Row(Modifier.fillMaxWidth().clickable { change(!on) }.heightIn(min = 50.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        PreferenceSwitch(on, null)
      }
    }
    if (uri != null && uri?.scheme in listOf("file", "content") && playing?.b == null) {
      choice(stringResource(R.string.play_silence), speech == uri) { Mixer.speech.value = if (it) uri else null }
    }
    choice(stringResource(R.string.gain_reduce) + (gain?.let { " · %.1f dB".format(it) } ?: ""), normalize, Mixer::normalize)
    if (rows.isEmpty()) Detail(stringResource(R.string.eq_none))
    else {
      choice("EQ", enabled, Mixer::toggle)
      if (style == Style.Winamp) {
        val sheet = ImageBitmap.imageResource(R.drawable.winamp30_eqmain)
        Canvas(Modifier.fillMaxWidth().aspectRatio(275f / 14)) {
          drawImage(sheet, IntOffset(0, 134), IntSize(275, 14), dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.None)
        }
      }
      rows.forEachIndexed { index, row ->
        val frequency = if (row.hz < 1000) "${row.hz} Hz" else "%.1f k".format(row.hz / 1000f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(frequency, Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
          AquaSlider(row.db, { Mixer.level(index, (it * 2).roundToInt() / 2f) },
            Modifier.weight(1f).semantics { contentDescription = frequency }, enabled = enabled, valueRange = Mixer.range)
          Text("%+.1f".format(row.db), Modifier.width(50.dp).padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
      }
      ToolButton({ rows.indices.forEach { Mixer.level(it, 0f) } }) { Text("0 dB") }
    }
    com.local.filemanager.ui.browser.SheetDone(dismiss)
  }
}
