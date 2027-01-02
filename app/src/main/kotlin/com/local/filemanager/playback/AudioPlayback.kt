package com.local.filemanager.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun Player.unsupported(): Boolean {
  if (playbackState != Player.STATE_READY || !isCommandAvailable(Player.COMMAND_GET_TRACKS)) return false
  val tracks = currentTracks
  return tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)
}

/** Snapshot of what the background audio service is doing, for the UI to render. */
data class AudioPlaybackState(
  val connected: Boolean = false,
  val hasTrack: Boolean = false,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val seekable: Boolean = false,
  val speed: Float = 1f,
  val adjustable: Boolean = false,
  val sleepMs: Long = 0L,
  val title: String? = null,
  val artist: String? = null,
  val album: String? = null,
  val artworkUri: String? = null,
  val shuffle: Boolean = false,
  val repeatMode: Int = Player.REPEAT_MODE_OFF,
  val hasNext: Boolean = false,
  val hasPrevious: Boolean = false,
  val error: Boolean = false,
  val queue: List<MediaItem> = emptyList(),
  val currentIndex: Int = 0,
)

/**
 * App-wide bridge between the Compose UI and [PlaybackService].
 *
 * The service owns the real player and queue, so music keeps playing when the
 * player screen is closed and the app goes to the background. This object only
 * holds a [MediaController] connection and mirrors the player state into [state].
 */
object AudioPlayback {
  private var appContext: Context? = null
  private var controller: MediaController? = null
  private var connecting = false
  private var pendingQueue: Pair<List<AudioTrack>, Int>? = null
  private var tickerStarted = false

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  internal val deadline = MutableStateFlow(0L)
  internal val chapters = MutableStateFlow<List<Marker>>(emptyList())

  private val _state = MutableStateFlow(AudioPlaybackState())
  val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

  private val playerListener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) {
      refresh(queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
    }

    override fun onPlayerError(error: PlaybackException) {
      _state.update { it.copy(error = true, isBuffering = false, isPlaying = false) }
    }
  }

  /** Connects to the playback service. Safe to call repeatedly. */
  fun init(context: Context) {
    if (appContext == null) {
      appContext = context.applicationContext
    }
    ensureConnected()
    if (!tickerStarted) {
      tickerStarted = true
      scope.launch {
        while (isActive) {
          val c = controller
          if (c != null && (c.isPlaying || _state.value.sleepMs > 0L)) refresh()
          delay(300L)
        }
      }
    }
  }

  private fun ensureConnected() {
    val context = appContext ?: return
    if (controller != null || connecting) return
    connecting = true
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val future: ListenableFuture<MediaController> =
      MediaController.Builder(context, token)
        .setListener(
          object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
              if (this@AudioPlayback.controller === controller) {
                this@AudioPlayback.controller = null
                pendingQueue = null
                _state.value = AudioPlaybackState()
              }
            }
          }
        )
        .buildAsync()
    future.addListener(
      {
        connecting = false
        try {
          val c = future.get()
          controller = c
          c.addListener(playerListener)
          _state.update { it.copy(connected = true) }
          val pending = pendingQueue
          pendingQueue = null
          if (pending != null) {
            startQueue(c, pending.first, pending.second)
          } else {
            refresh()
          }
        } catch (_: Exception) {
          _state.update { it.copy(connected = false) }
        }
      },
      ContextCompat.getMainExecutor(context),
    )
  }

  /** Replaces the queue with [tracks] and starts playing at [startIndex]. */
  fun playQueue(tracks: List<AudioTrack>, startIndex: Int) {
    if (tracks.isEmpty()) return
    if (!tracks.first().uri.startsWith("fenox-stream:")) Streams.releaseAudio()
    val index = startIndex.coerceIn(0, tracks.lastIndex)
    val context = appContext ?: return
    init(context)
    val queue = if (com.local.filemanager.data.SettingsStore.get(context).recording) tracks else
      tracks.map { it.copy(attachment = true) }
    val c = controller
    if (c != null) {
      startQueue(c, queue, index)
    } else {
      pendingQueue = queue to index
    }
  }

  private fun startQueue(controller: MediaController, tracks: List<AudioTrack>, startIndex: Int) {
    val index = startIndex.coerceIn(0, tracks.lastIndex)
    controller.setMediaItems(tracks.map { it.toPlaybackItem() }, index, 0L)
    controller.prepare()
    controller.play()
    refresh()
  }

  internal fun dismiss() {
    pendingQueue = null
    deadline.value = 0L
    appContext?.let { PlaybackMemory.get(it).clear() }
    controller?.run {
      stop()
      clearMediaItems()
    }
    Streams.releaseAudio()
    refresh()
  }

  internal fun stopRemote() {
    if (pendingQueue?.first?.firstOrNull()?.uri?.startsWith("fenox-stream:") == true) pendingQueue = null
    val player = controller ?: return
    if (player.currentMediaItem?.mediaId?.startsWith("fenox-stream:") == true) {
      player.stop()
      player.clearMediaItems()
    }
  }

  fun togglePlayPause() {
    val c = controller ?: return
    when {
      c.isPlaying -> c.pause()
      c.playerError != null && c.currentMediaItem?.mediaId?.startsWith("fenox-stream:") == true -> {
        c.prepare()
        c.play()
      }
      c.playbackState == Player.STATE_ENDED || c.playbackState == Player.STATE_IDLE -> {
        if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0L)
        c.prepare()
        c.play()
      }
      else -> c.play()
    }
    refresh()
  }

  /**
   * Next track. Uses the player's own navigation so shuffle order and
   * repeat-all wrapping are respected; repeat-one is ignored for manual
   * skips (it still repeats the track when it ends naturally).
   */
  fun skipNext() {
    val c = controller ?: return
    if (!c.hasNextMediaItem()) return
    c.seekToNextMediaItem()
    refresh()
  }

  fun previousTrack() {
    val c = controller ?: return
    if (!c.hasPreviousMediaItem()) return
    c.seekToPreviousMediaItem()
    refresh()
  }

  /** Previous track in shuffle/queue order, or restarts the current one when past a few seconds. */
  fun skipPrevious() {
    val c = controller ?: return
    if (c.mediaItemCount == 0) return
    c.seekToPrevious()
    refresh()
  }

  fun seekTo(positionMs: Long) {
    val c = controller ?: return
    if (!c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) || !c.isCurrentMediaItemSeekable) return
    val duration = c.duration
    val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
    c.seekTo(target)
    _state.update { it.copy(positionMs = target) }
  }

  internal fun position(): Long = controller?.currentPosition?.coerceAtLeast(0) ?: state.value.positionMs

  fun skip(forward: Boolean) {
    val c = controller ?: return
    seekTo(c.currentPosition + if (forward) 10_000L else -10_000L)
  }

  fun speed(rate: Float) {
    val c = controller ?: return
    if (rate !in 0.5f..2f || !c.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) return
    c.setPlaybackSpeed(rate)
    refresh()
  }

  fun sleep(minutes: Int) {
    if (minutes !in 0..90 || (minutes > 0 && !_state.value.hasTrack)) return
    deadline.value = if (minutes == 0) 0L else SystemClock.elapsedRealtime() + minutes * 60_000L
    refresh()
  }

  fun toggleShuffle() {
    val c = controller ?: return
    c.shuffleModeEnabled = !c.shuffleModeEnabled
    refresh()
  }

  fun play(index: Int) {
    val c = controller ?: return
    if (index !in 0 until c.mediaItemCount) return
    c.seekToDefaultPosition(index)
    if (c.playbackState == Player.STATE_IDLE) c.prepare()
    c.play()
  }

  fun move(from: Int, to: Int) {
    val c = controller ?: return
    val indices = 0 until c.mediaItemCount
    if (from in indices && to in indices) c.moveMediaItem(from, to)
  }

  fun remove(index: Int) {
    val c = controller ?: return
    if (index in 0 until c.mediaItemCount) {
      if (c.mediaItemCount == 1) Streams.releaseAudio()
      c.removeMediaItem(index)
    }
  }

  /** Repeat cycles off → all → one → off. */
  fun cycleRepeat() {
    val c = controller ?: return
    c.repeatMode = when (c.repeatMode) {
      Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
      Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
      else -> Player.REPEAT_MODE_OFF
    }
    refresh()
  }

  /** Copies the controller's current state into [state]. Must run on the main thread. */
  private fun refresh(queueChanged: Boolean = false) {
    val c = controller ?: return
    val count = c.mediaItemCount
    val metadata = c.mediaMetadata
    val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    _state.update { previous ->
      AudioPlaybackState(
        connected = true,
        hasTrack = count > 0 && c.currentMediaItem != null,
        isPlaying = c.isPlaying,
        isBuffering = c.playbackState == Player.STATE_BUFFERING,
        positionMs = c.currentPosition.coerceAtLeast(0L),
        durationMs = duration,
        seekable = c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) && c.isCurrentMediaItemSeekable,
        speed = c.playbackParameters.speed,
        adjustable = c.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH),
        sleepMs = (deadline.value - SystemClock.elapsedRealtime()).coerceAtLeast(0L),
        title = metadata.title?.toString()?.takeIf { t -> t.isNotBlank() },
        artist = metadata.artist?.toString()?.takeIf { a -> a.isNotBlank() },
        album = metadata.albumTitle?.toString()?.takeIf { a -> a.isNotBlank() },
        artworkUri = metadata.artworkUri?.toString() ?: c.currentMediaItem?.mediaId?.takeIf {
          metadata.artworkData != null && (it.startsWith("file:///") || it.startsWith("content://media/") && "/audio/media/" in it)
        },
        queue = if (queueChanged || previous.queue.size != count) List(count, c::getMediaItemAt) else previous.queue,
        currentIndex = c.currentMediaItemIndex,
        shuffle = c.shuffleModeEnabled,
        repeatMode = c.repeatMode,
        hasNext = count > 0 && c.hasNextMediaItem(),
        hasPrevious = count > 0 && c.hasPreviousMediaItem(),
        error = c.playerError != null || c.unsupported(),
      )
    }
  }
}
