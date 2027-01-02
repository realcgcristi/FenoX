package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import com.local.filemanager.R
import com.local.filemanager.data.Cue
import com.local.filemanager.playback.mediaPlayer
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.theme.PearlButton
import java.io.File

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun Spoken(file: File, cue: Cue, folder: (() -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current
  val playback = remember(file, cue) { mediaPlayer(context).build() }
  var failed by remember(playback) { mutableStateOf(false) }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playback.pause() }
  DisposableEffect(playback) {
    playback.setAudioAttributes(AudioAttributes.DEFAULT, true)
    cue.track?.let { track ->
      playback.addListener(object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
          if (!playback.audio(tracks, track)) {
            playback.pause()
            failed = true
          }
        }
      })
    }
    playback.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), cue.start)
    playback.prepare()
    playback.play()
    onDispose { playback.release() }
  }
  BrowserSheet(file.name, close) {
    if (failed) Text(stringResource(R.string.viewer_failed))
    else AndroidView(factory = { PlayerView(it).apply { controllerShowTimeoutMs = 0 } },
      modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f), update = { it.player = playback })
    cue.sidecar?.let { Text(it) }
    cue.track?.let { Text(stringResource(R.string.video_track, it.number + 1)) }
    Text(cue.time(cue.start, true) + "   " + cue.text, Modifier.padding(12.dp))
    if (folder != null) PearlButton(folder, Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_location)) }
    com.local.filemanager.ui.browser.SheetDone(close)
  }
}
