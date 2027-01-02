package com.local.filemanager.playback

import android.content.Context
import android.media.audiofx.Equalizer
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.kyant.taglib.TagLib
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.pow

internal data class Band(val hz: Int, val db: Float)
internal data class Loop(val a: Long, val b: Long? = null)
internal object Mixer {
  val loop = MutableStateFlow<Loop?>(null)
  val speech = MutableStateFlow<Uri?>(null)
  val source = MutableStateFlow<Uri?>(null)
  val bands = MutableStateFlow(emptyList<Band>())
  val enabled = MutableStateFlow(false)
  val replay = MutableStateFlow(false)
  val gain = MutableStateFlow<Float?>(null)
  private var eq: Equalizer? = null
  private var session = 0
  private var save: android.content.SharedPreferences? = null
  var range = -12f..12f
    private set

  private fun attach(id: Int) {
    if (id == session && eq != null) return
    release()
    if (id <= 0) return
    session = id
    try {
      val device = Equalizer(0, id)
      eq = device
      val bounds = device.bandLevelRange
      range = bounds[0] / 100f..bounds[1] / 100f
      check(range.start < range.endInclusive)
      bands.value = List(device.numberOfBands.toInt()) { i ->
        val frequency = device.getCenterFreq(i.toShort()) / 1000
        val level = (save?.getFloat("eq.$frequency", 0f) ?: 0f).coerceIn(range)
        device.setBandLevel(i.toShort(), (level * 100).toInt().toShort())
        Band(frequency, level)
      }
      toggle(save?.getBoolean("enabled", false) == true)
    } catch (_: RuntimeException) { release() }
  }

  private fun release() {
    runCatching { eq?.release() }
    session = 0
    eq = null
    bands.value = emptyList()
    enabled.value = false
  }

  fun toggle(active: Boolean) {
    val device = eq ?: return
    runCatching {
      if (device.setEnabled(active) == 0) {
        enabled.value = active
        save?.edit()?.putBoolean("enabled", active)?.apply()
      }
    }.onFailure { release() }
  }

  fun level(index: Int, db: Float) {
    val device = eq ?: return
    val rows = bands.value
    val row = rows.getOrNull(index)?.copy(db = db.coerceIn(range)) ?: return
    runCatching {
      device.setBandLevel(index.toShort(), (row.db * 100).toInt().toShort())
      bands.value = rows.toMutableList().apply { set(index, row) }
      save?.edit()?.putFloat("eq.${row.hz}", row.db)?.apply()
    }.onFailure { release() }
  }

  fun normalize(active: Boolean) {
    replay.value = active
    save?.edit()?.putBoolean("replay", active)?.apply()
  }

  private suspend fun read(context: Context, uri: Uri): Float? = withContext(Dispatchers.IO) {
    if (uri.scheme != "file" && uri.scheme != "content") return@withContext null
    runCatching {
      val handle = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
      val fields = TagLib.getMetadata(handle.detachFd())?.propertyMap ?: return@withContext null
      fun number(key: String) = fields[key]?.firstOrNull()?.trim()?.substringBefore(' ')?.toFloatOrNull()?.takeIf { it.isFinite() }
      val gain = number("REPLAYGAIN_TRACK_GAIN") ?: number("REPLAYGAIN_ALBUM_GAIN") ?: return@withContext null
      val peak = number("REPLAYGAIN_TRACK_PEAK") ?: number("REPLAYGAIN_ALBUM_PEAK")
      if (peak == null || peak <= 1f) gain else minOf(gain, -20f * kotlin.math.log10(peak))
    }.getOrNull()
  }

  @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
  fun start(context: Context, player: ExoPlayer, scope: CoroutineScope) {
    save = context.getSharedPreferences("mixer", Context.MODE_PRIVATE)
    replay.value = save?.getBoolean("replay", false) == true
    player.addListener(object : Player.Listener {
      override fun onAudioSessionIdChanged(audioSessionId: Int) = attach(audioSessionId)
      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        loop.value = null
        source.value = mediaItem?.localConfiguration?.uri
        if (speech.value != source.value) speech.value = null
      }
    })
    attach(player.audioSessionId)
    scope.launch {
      kotlinx.coroutines.flow.combine(source, replay) { uri, active -> uri to active }.collectLatest { (uri, active) ->
        player.volume = 1f
        gain.value = null
        if (active && uri != null) {
          val db = read(context, uri) ?: return@collectLatest
          if (uri != source.value || !replay.value) return@collectLatest
          val applied = db.coerceIn(-48f, 0f)
          player.volume = 10f.pow(applied / 20f)
          gain.value = applied
        }
      }
    }
    scope.launch {
      kotlinx.coroutines.flow.combine(speech, source, loop) { selected, track, segment ->
        selected != null && selected == track && segment?.b == null
      }.collectLatest { active -> player.setSkipSilenceEnabled(active) }
    }
    scope.launch {
      loop.collectLatest { segment ->
        val end = segment?.b ?: return@collectLatest
        while (isActive) {
          if (!player.isPlaying) { delay(120); continue }
          val remaining = end - player.currentPosition
          if (remaining <= 0) player.seekTo(segment.a)
          delay((remaining / player.playbackParameters.speed).toLong().coerceIn(15, 200))
        }
      }
    }
  }

  fun close() {
    loop.value = null
    source.value = null
    speech.value = null
    gain.value = null
    release()
    save = null
  }
}
