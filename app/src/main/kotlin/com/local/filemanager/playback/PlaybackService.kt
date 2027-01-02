package com.local.filemanager.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.local.filemanager.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hosts the ExoPlayer instance and its MediaSession so audio keeps playing
 * while the app is in the background. Media3 provides the media notification
 * (with artwork, play/pause and skip controls) for the session automatically.
 */
class PlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null
  private val scope = MainScope()
  private var artwork: Job? = null
  private val memory by lazy { PlaybackMemory.get(this) }

  override fun onCreate() {
    super.onCreate()
    val player = mediaPlayer(this)
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
          .setUsage(C.USAGE_MEDIA)
          .build(),
        /* handleAudioFocus = */ true,
      )
      .setHandleAudioBecomingNoisy(true)
      .build()

    Mixer.start(applicationContext, player, scope)
    var changed = false
    var touched = false
    player.addListener(object : Player.Listener {
      override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
          touched = true
          changed = true
        }
      }

      override fun onEvents(player: Player, events: Player.Events) {
        if (player.playWhenReady && player.unsupported()) player.pause()
        if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
          AudioPlayback.chapters.value = player.chapters()
        }
        if (changed || events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) {
          memory.record(player, changed)
          changed = false
        }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        artwork?.cancel()
        if (mediaItem == null) AudioPlayback.deadline.value = 0L
        val item = mediaItem ?: return
        if (item.mediaMetadata.artworkUri != null) return
        val uri = item.localConfiguration?.uri ?: return
        if (uri.scheme != "file") return
        val path = uri.path ?: return
        artwork = scope.launch {
          val cover = withContext(Dispatchers.IO) { cover(path) } ?: return@launch
          if (player.currentMediaItem != item) return@launch
          val metadata = item.mediaMetadata.buildUpon().setArtworkUri(cover).build()
          player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setMediaMetadata(metadata).build())
        }
      }
    })

    // Tapping the notification brings the app back to the front.
    val sessionActivity = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      },
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    mediaSession = MediaSession.Builder(this, player)
      .setSessionActivity(sessionActivity)
      .build()

    scope.launch {
      val saved = memory.session() ?: return@launch
      if (touched || !memory.enabled.value || player.mediaItemCount > 0) return@launch
      player.playWhenReady = false
      player.setMediaItems(saved.tracks, saved.index, saved.position)
      player.shuffleModeEnabled = saved.shuffle
      player.repeatMode = saved.repeat
      player.setPlaybackSpeed(saved.speed)
    }
    scope.launch {
      memory.enabled.collectLatest { enabled ->
        if (!enabled) return@collectLatest
        if (player.mediaItemCount > 0) memory.record(player, true)
        while (isActive) {
          delay(5000L)
          if (player.isPlaying) memory.record(player, false)
        }
      }
    }

    scope.launch {
      AudioPlayback.deadline.collectLatest { deadline ->
        if (deadline == 0L) return@collectLatest
        while (true) {
          val remaining = deadline - SystemClock.elapsedRealtime()
          if (remaining <= 0L) break
          delay(minOf(remaining, 1_000L))
        }
        if (AudioPlayback.deadline.compareAndSet(deadline, 0L)) player.pause()
      }
    }
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  // folder playback lacks the album uri supplied by the media gallery
  private fun cover(path: String): Uri? {
    val album = runCatching {
      contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.AudioColumns.ALBUM_ID, MediaStore.Audio.AudioColumns.ALBUM, MediaStore.Audio.AudioColumns.ARTIST),
        "${MediaStore.MediaColumns.DATA} = ?",
        arrayOf(path),
        null,
      )?.use {
        val folder = path.substringBeforeLast('/').substringAfterLast('/')
        if (it.moveToFirst() && com.local.filemanager.data.taggedAlbum(it.getString(1), it.getString(2), folder)) it.getLong(0)
        else null
      }
    }.getOrNull() ?: return null
    if (album <= 0L) return null
    return ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), album)
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    // Background playback continues while playing; stop the service when the
    // task is swiped away and nothing is playing anymore.
    val stillPlaying = player != null &&
      player.playWhenReady &&
      player.mediaItemCount > 0 &&
      player.playbackState != Player.STATE_ENDED &&
      player.playbackState != Player.STATE_IDLE
    if (!stillPlaying) stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    Mixer.close()
    AudioPlayback.deadline.value = 0L
    AudioPlayback.chapters.value = emptyList()
    mediaSession?.run {
      if (player.mediaItemCount > 0) memory.record(player, false)
      player.release()
      release()
    }
    mediaSession = null
    Streams.releaseAudio()
    super.onDestroy()
  }
}
