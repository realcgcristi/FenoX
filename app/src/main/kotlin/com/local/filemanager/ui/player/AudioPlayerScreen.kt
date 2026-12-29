package com.local.filemanager.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.local.filemanager.R
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.FileManagerTheme

@Composable
fun AudioPlayerScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by AudioPlayback.state.collectAsStateWithLifecycle()
  AudioPlayerContent(
    state = state,
    onBack = onBack,
    onTogglePlay = AudioPlayback::togglePlayPause,
    onPrevious = AudioPlayback::skipPrevious,
    onNext = AudioPlayback::skipNext,
    onSeek = AudioPlayback::seekTo,
    onToggleShuffle = AudioPlayback::toggleShuffle,
    onCycleRepeat = AudioPlayback::cycleRepeat,
    modifier = modifier,
  )
}

@Composable
internal fun AudioPlayerContent(
  state: AudioPlaybackState,
  onBack: () -> Unit,
  onTogglePlay: () -> Unit,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  onSeek: (Long) -> Unit,
  onToggleShuffle: () -> Unit,
  onCycleRepeat: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(stringResource(R.string.player_now_playing), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.label(R.string.player_back)) { BackArrowGlyph() }
        },
        actions = { Queue(state) },
      )
    },
  ) { padding ->
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
      contentAlignment = Alignment.Center,
    ) {
      val controls = @Composable {
        Controls(state, onTogglePlay, onPrevious, onNext, onSeek, onToggleShuffle, onCycleRepeat)
      }
      if (maxWidth >= 540.dp && maxWidth > maxHeight) {
        Row(
          Modifier.widthIn(max = 960.dp).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
          AudioCoverArt(
            artworkUri = state.artworkUri,
            cornerRadius = 32.dp,
            modifier = Modifier.weight(0.9f).aspectRatio(1f, matchHeightConstraintsFirst = true),
          )
          Box(Modifier.weight(1.1f).verticalScroll(rememberScrollState())) { controls() }
        }
      } else {
        Column(
          Modifier.widthIn(max = 480.dp).fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          BoxWithConstraints(
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            val side = minOf(maxWidth, maxHeight)
            if (side > 0.dp) {
              AudioCoverArt(state.artworkUri, Modifier.size(side), cornerRadius = 32.dp)
            }
          }
          Box(Modifier.verticalScroll(rememberScrollState())) { controls() }
        }
      }
    }
  }
}

@Composable
private fun Controls(
  state: AudioPlaybackState,
  onTogglePlay: () -> Unit,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  onSeek: (Long) -> Unit,
  onToggleShuffle: () -> Unit,
  onCycleRepeat: () -> Unit,
) {
  val type = MaterialTheme.typography
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  var scrub by remember(state.currentIndex) { mutableStateOf<Float?>(null) }
  val duration = state.durationMs
  val position = scrub?.let { (it * duration).toLong() } ?: state.positionMs
  val repeat = when (state.repeatMode) {
    Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
    else -> R.string.player_repeat_off
  }
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text = when {
        state.error -> stringResource(R.string.media_open_failed)
        !state.hasTrack -> stringResource(R.string.player_nothing_playing)
        else -> state.title ?: stringResource(R.string.player_unknown_title)
      },
      style = type.headlineSmall,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (state.hasTrack) {
      Text(
        text = listOfNotNull(state.artist ?: stringResource(R.string.player_unknown_artist), state.album)
          .joinToString(" · "),
        style = type.bodyMedium,
        color = muted,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(Modifier.height(12.dp))
    Slider(
      value = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
      onValueChange = { scrub = it },
      onValueChangeFinished = {
        scrub?.let { onSeek((it * duration).toLong()) }
        scrub = null
      },
      enabled = state.hasTrack && duration > 0,
      modifier = Modifier.fillMaxWidth().label(R.string.player_seek),
    )
    val time = type.labelMedium.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(formatDuration(position), style = time, color = muted)
      Text(if (duration > 0L) formatDuration(duration) else "--:--", style = time, color = muted)
    }
    Spacer(Modifier.height(16.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
      FilledTonalIconToggleButton(
        checked = state.shuffle,
        onCheckedChange = { onToggleShuffle() },
        enabled = state.hasTrack,
        shapes = IconButtonDefaults.toggleableShapes(),
        modifier = Modifier.label(R.string.player_shuffle),
      ) { ShuffleGlyph(tint = LocalContentColor.current) }
      IconButton(
        onClick = onPrevious,
        enabled = state.hasTrack && state.hasPrevious,
        modifier = Modifier.label(R.string.player_previous),
      ) { SkipPreviousGlyph(Modifier.size(32.dp), LocalContentColor.current) }
      Playback(state, onTogglePlay)
      IconButton(
        onClick = onNext,
        enabled = state.hasTrack && state.hasNext,
        modifier = Modifier.label(R.string.player_next),
      ) { SkipNextGlyph(Modifier.size(32.dp), LocalContentColor.current) }
      IconButton(
        onClick = onCycleRepeat,
        enabled = state.hasTrack,
        modifier = Modifier.label(repeat),
        shapes = IconButtonDefaults.shapes(shape = RoundedCornerShape(14.dp)),
        colors = if (state.repeatMode == Player.REPEAT_MODE_OFF) {
          IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        } else {
          IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          )
        },
      ) {
        RepeatGlyph(tint = LocalContentColor.current, one = state.repeatMode == Player.REPEAT_MODE_ONE)
      }
    }
  }
}

@Composable
internal fun Playback(state: AudioPlaybackState, onClick: () -> Unit, compact: Boolean = false) {
  val size = if (compact) 48.dp else 68.dp
  val glyph = Modifier.size(if (compact) 24.dp else 36.dp)
  FilledIconButton(
    onClick = onClick,
    enabled = state.hasTrack,
    modifier = Modifier.size(size).label(if (state.isPlaying) R.string.player_pause else R.string.player_play),
    shapes = IconButtonDefaults.shapes(
      shape = if (state.isPlaying) RoundedCornerShape(size / 3) else CircleShape,
      pressedShape = RoundedCornerShape(size / 5),
    ),
  ) {
    val tint = LocalContentColor.current
    when {
      state.isBuffering -> CircularProgressIndicator(modifier = glyph, color = tint, strokeWidth = 2.dp)
      state.isPlaying -> PauseGlyph(glyph, tint)
      else -> PlayGlyph(glyph, tint)
    }
  }
}

private val previewPlayingState = AudioPlaybackState(
  connected = true,
  hasTrack = true,
  isPlaying = true,
  positionMs = 61_000L,
  durationMs = 243_000L,
  title = "Midnight City",
  artist = "M83",
  album = "Hurry Up, We're Dreaming",
  repeatMode = Player.REPEAT_MODE_ALL,
  hasNext = true,
  hasPrevious = true,
)

private val previewEmptyState = AudioPlaybackState()

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun AudioPlayerLightPreview() {
  FileManagerTheme {
    AudioPlayerContent(
      state = previewPlayingState,
      onBack = {},
      onTogglePlay = {},
      onPrevious = {},
      onNext = {},
      onSeek = {},
      onToggleShuffle = {},
      onCycleRepeat = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun AudioPlayerDarkPreview() {
  FileManagerTheme(darkTheme = true) {
    AudioPlayerContent(
      state = previewPlayingState.copy(shuffle = true, repeatMode = Player.REPEAT_MODE_ONE),
      onBack = {},
      onTogglePlay = {},
      onPrevious = {},
      onNext = {},
      onSeek = {},
      onToggleShuffle = {},
      onCycleRepeat = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun AudioPlayerEmptyPreview() {
  FileManagerTheme {
    AudioPlayerContent(
      state = previewEmptyState,
      onBack = {},
      onTogglePlay = {},
      onPrevious = {},
      onNext = {},
      onSeek = {},
      onToggleShuffle = {},
      onCycleRepeat = {},
    )
  }
}
