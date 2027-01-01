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
  val audio = remember(file) { mediaPlayer(context).build() }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { audio.pause() }
  DisposableEffect(audio) {
    audio.setAudioAttributes(AudioAttributes.DEFAULT, true)
    audio.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), cue.start)
    audio.prepare()
    audio.play()
    onDispose { audio.release() }
  }
  BrowserSheet(file.name, close) {
    AndroidView(factory = { PlayerView(it).apply { player = audio; controllerShowTimeoutMs = 0 } },
      modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    Text(cue.time(cue.start, true) + "   " + cue.text, Modifier.padding(12.dp))
    if (folder != null) PearlButton(folder, Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_location)) }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
