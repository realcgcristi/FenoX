package com.local.filemanager.ui.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.local.filemanager.playback.Streams
import com.local.filemanager.playback.PlaybackMemory
import com.local.filemanager.playback.VideoMark
import com.local.filemanager.playback.mediaPlayer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VideoPlayerUiState(
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = true,
  val hasEnded: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  /** Width / height of the video stream, used to fit the surface without stretching. */
  val videoAspect: Float = 16f / 9f,
  val error: Boolean = false,
  val errorDetail: String? = null,
  val volume: Float = 1f,
  val speed: Float = 1f,
  val looping: Boolean = false,
  val seekable: Boolean = false,
)

/** Owns the ExoPlayer instance for one built-in video playback screen. */
class VideoPlayerViewModel(
  context: Context,
  uri: String,
  val title: String?,
  private val attachment: Boolean = false,
) : ViewModel() {

  internal val source = Uri.parse(uri)
  private val settings = com.local.filemanager.data.SettingsStore.get(context)
  internal val local = !attachment && settings.recording && com.local.filemanager.playback.localMedia(source)
  internal val server = if (attachment) null else MovieHistory.forStream(context.applicationContext, Streams.find(source))
  internal val streaming = source.scheme == "fenox-stream"
  internal val memory = PlaybackMemory.get(context)
  private val offset = AtomicInteger()
  private val software = AtomicBoolean()
  private val player = mediaPlayer(context.applicationContext, offset, software).build()
  internal val tracks = VideoTracks(context.applicationContext, player, viewModelScope, source, offset, attachment)
  private val _state = MutableStateFlow(VideoPlayerUiState())
  val state: StateFlow<VideoPlayerUiState> = _state.asStateFlow()

  private var ticker: Job? = null
  private var audible = 1f
  private var started = false
  private var requested = false
  private var savedAt = 0L
  private var revision: String? = null

  init {
    val audioAttributes = AudioAttributes.Builder()
      .setUsage(C.USAGE_MEDIA)
      .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
      .build()
    player.setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
    player.setHandleAudioBecomingNoisy(true)
    player.addListener(object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) {
        refresh()
        tracks.refresh()
        syncTicker()
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY) && !player.isPlaying) save()
      }

      override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
          val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
          if (ratio.isFinite() && ratio > 0f) {
            _state.update { it.copy(videoAspect = ratio) }
          }
        }
      }

      @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
      override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED &&
          error.cause is androidx.media3.exoplayer.video.MediaCodecVideoDecoderException &&
          software.compareAndSet(false, true)) {
          player.prepare()
          return
        }
        _state.update {
          it.copy(
            error = true,
            errorDetail = if (streaming || attachment) null else error.errorCodeName + (error.cause?.message?.let { m -> " · $m" } ?: ""),
            isBuffering = false,
            isPlaying = false,
          )
        }
      }
    })
  }

  internal fun start(autoplay: Boolean) {
    if (started) return
    started = true
    requested = autoplay
    viewModelScope.launch {
      val mark = if (local) memory.mark(source) else VideoMark()
      val movie = server?.restore()
      revision = mark.revision
      if (streaming) tracks.reconnect(source, movie) else tracks.offset(mark.delay)
      player.setMediaItem(MediaItem.fromUri(source), movie?.position ?: mark.position)
      player.prepare()
      player.playWhenReady = requested
      refresh()
    }
  }

  private fun save() {
    if (attachment || !settings.recording || player.playerError != null || player.duration <= 0L) return
    savedAt = SystemClock.elapsedRealtime()
    val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
    if (streaming) server?.save(position, tracks.state.value)
    else if (local) memory.mark(source, position, tracks.state.value.offset, revision)
  }

  fun attachSurface(view: TextureView) {
    player.setVideoTextureView(view)
  }

  fun detachSurface(view: TextureView) {
    player.clearVideoTextureView(view)
  }

  fun togglePlayPause() {
    if (_state.value.error) return
    when {
      _state.value.hasEnded -> {
        player.seekTo(0L)
        player.play()
      }
      player.isPlaying -> player.pause()
      player.playbackState == Player.STATE_IDLE -> {
        player.prepare()
        player.play()
      }
      else -> player.play()
    }
  }

  internal fun retry() {
    _state.update { it.copy(error = false, errorDetail = null, isBuffering = true) }
    player.prepare()
    player.play()
  }

  fun replay() {
    if (_state.value.error) return
    player.seekTo(0L)
    player.play()
  }

  /** Pauses when the app leaves the foreground. */
  fun pause() {
    requested = false
    player.pause()
    save()
  }

  fun resume() {
    if (!_state.value.error && !_state.value.hasEnded) player.play()
  }

  fun seekTo(positionMs: Long) {
    val duration = _state.value.durationMs
    val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
    player.seekTo(target)
    _state.update { it.copy(positionMs = target) }
  }

  fun seekBy(deltaMs: Long) {
    if (!player.isCurrentMediaItemSeekable) return
    val current = player.currentPosition.takeIf { it >= 0L } ?: _state.value.positionMs
    seekTo(current + deltaMs)
  }

  fun adjust(delta: Float): Float {
    val volume = (player.volume + delta).coerceIn(0f, 1f)
    player.volume = volume
    return volume
  }

  fun mute() {
    if (player.volume == 0f) {
      player.volume = audible
    } else {
      audible = player.volume
      player.volume = 0f
    }
  }

  fun speed(value: Float) {
    player.setPlaybackSpeed(value.coerceIn(0.25f, 3f))
  }

  fun loop(enabled: Boolean) {
    player.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
  }

  private fun refresh() {
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _state.value.durationMs
    _state.update { current ->
      current.copy(
        isPlaying = player.isPlaying,
        isBuffering = !current.error && player.playbackState == Player.STATE_BUFFERING,
        hasEnded = player.playbackState == Player.STATE_ENDED,
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = duration,
        volume = player.volume,
        speed = player.playbackParameters.speed,
        looping = player.repeatMode == Player.REPEAT_MODE_ONE,
        seekable = player.isCurrentMediaItemSeekable,
      )
    }
  }

  private fun syncTicker() {
    if (player.isPlaying) {
      if (ticker?.isActive == true) return
      ticker = viewModelScope.launch {
        while (isActive) {
          refresh()
          if (SystemClock.elapsedRealtime() - savedAt >= 5000L) save()
          delay(tracks.refresh())
        }
      }
    } else {
      ticker?.cancel()
      ticker = null
    }
  }

  override fun onCleared() {
    ticker?.cancel()
    save()
    player.release()
    Streams.releaseVideo(source)
    super.onCleared()
  }
}
