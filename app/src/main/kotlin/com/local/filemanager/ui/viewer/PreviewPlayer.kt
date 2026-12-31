package com.local.filemanager.ui.viewer

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.data.formatDuration
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.player.*
import com.local.filemanager.ui.theme.Spinner
import com.local.filemanager.ui.theme.ToolButton
import java.io.File

@Composable
internal fun PreviewPlayer(file: File, thumbnail: ImageBitmap?, video: Boolean) {
  val context = LocalContext.current.applicationContext
  var launched by remember(file) { mutableStateOf(false) }
  val model = if (launched) {
    val owner = remember(file) { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
    val player: VideoPlayerViewModel = viewModel(viewModelStoreOwner = owner) {
      VideoPlayerViewModel(context, Uri.fromFile(file).toString(), file.name, attachment = true)
    }
    DisposableEffect(owner) {
      player.start(true)
      onDispose { owner.viewModelStore.clear() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    player
  } else null
  val state = model?.state?.collectAsStateWithLifecycle()?.value
  val loading = state?.isBuffering == true
  val playing = state?.isPlaying == true
  val action = when {
    playing -> R.string.player_pause
    state?.hasEnded == true -> R.string.player_replay
    else -> R.string.player_play
  }
  val click = {
    when {
      model == null -> launched = true
      state?.error == true -> model.retry()
      else -> model.togglePlayPause()
    }
  }
  val style = playerStyle()
  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      if (video && model != null && state != null && !state.error) {
        AndroidView(
          factory = { TextureView(it).also(model::attachSurface) },
          onRelease = model::detachSurface,
          modifier = Modifier.aspectRatio(state.videoAspect),
        )
      } else if (thumbnail != null) {
        Image(thumbnail, file.name, if (video) Modifier.fillMaxSize() else Modifier.sizeIn(maxWidth = 340.dp, maxHeight = 340.dp).fillMaxSize())
      } else Icon(if (video) Icons.Rounded.Videocam else Icons.Rounded.MusicNote, null,
        Modifier.size(112.dp), MaterialTheme.colorScheme.onSurfaceVariant)
      if (loading) Spinner(Modifier.size(42.dp))
      if (state?.error == true) Text(stringResource(R.string.viewer_failed),
        Modifier.background(MaterialTheme.colorScheme.surface).padding(10.dp))
    }
    Row(Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(8.dp).controls(style).padding(horizontal = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      if (style != null) Transport(style, action, click, main = true, compact = true) {
        if (playing) PauseGlyph(tint = it) else PlayGlyph(tint = it)
      } else ToolButton(click, Modifier.label(action).background(MaterialTheme.colorScheme.primary, CircleShape)) {
        if (playing) PauseGlyph(tint = MaterialTheme.colorScheme.onPrimary) else PlayGlyph(tint = MaterialTheme.colorScheme.onPrimary)
      }
      val ink = if (style == com.local.filemanager.data.Style.Aero || style == com.local.filemanager.data.Style.Xmb)
        Color.White else MaterialTheme.colorScheme.onSurface
      var seek by remember(file) { mutableStateOf<Float?>(null) }
      val duration = state?.durationMs ?: 0L
      val position = seek?.let { (it * duration).toLong() } ?: state?.positionMs ?: 0L
      Timecode(formatDuration(position), ink)
      Timeline(seek ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
        { seek = it }, {
          seek?.let { model?.seekTo((it * duration).toLong()) }
          seek = null
        }, Modifier.weight(1f).label(R.string.player_seek), state?.seekable == true && duration > 0)
      Timecode(if (duration > 0L) formatDuration(duration) else "--:--", ink)
    }
  }
}
