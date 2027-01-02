package com.local.filemanager.ui.player

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material3.CircularProgressIndicator
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.radius
import com.local.filemanager.ui.theme.trim

@Composable
private fun Modifier.swipe(): Modifier {
  val drag = remember { AnchoredDraggableState(false) }
  val fling = AnchoredDraggableDefaults.flingBehavior(drag,
    positionalThreshold = { it * .4f }, animationSpec = if (LocalMotion.current) tween(150) else snap())
  LaunchedEffect(drag.settledValue) {
    if (drag.settledValue) AudioPlayback.dismiss()
  }
  return onSizeChanged { size ->
    drag.updateAnchors(DraggableAnchors { false at 0f; true at size.height.toFloat() })
  }.anchoredDraggable(drag, Orientation.Vertical, flingBehavior = fling)
    .graphicsLayer {
      translationY = drag.offset.takeUnless { it.isNaN() } ?: 0f
      alpha = (1f - translationY / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }.semantics {
      dismiss {
        AudioPlayback.dismiss()
        true
      }
    }
}

@Composable
fun MiniPlayerBar(
  state: AudioPlaybackState,
  onOpen: () -> Unit,
  onTogglePlay: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = playerStyle()
  val glass = LocalGlass.current
  val material = style == null && !glass
  val metro = style == Style.Metro
  val edge = metro || style?.classic == true
  val aqua = style == Style.Aqua
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(when (style) {
    Style.Palm -> 24.dp
    Style.Blades -> 7.dp
    Style.Vita, Style.ThreeDS, Style.Wii, Style.Luna, Style.Ios6, Style.Walkman, Style.Sense, Style.Ps2,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> style.radius()
    Style.Aero -> 8.dp
    Style.Aqua -> 7.dp
    Style.Xmb -> 2.dp
    Style.Metro -> 0.dp
    Style.Dots -> 24.dp
    else -> if (glass) 22.dp else 32.dp
  })
  val progress = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else null
  val chrome = style == Style.Aero || style == Style.Xmb
  val pre = style == Style.Palm || style == Style.Walkman
  val ink = if (chrome || style.deck) Color.White else colors.onSurface
  BoxWithConstraints(
    modifier.fillMaxWidth().ground().navigationBarsPadding()
      .padding(horizontal = if (edge) 0.dp else if (style.deck) 6.dp else 12.dp, vertical = if (edge) 0.dp else 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    val previous = style.deck && maxWidth >= 336.dp
    Surface(
      modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().swipe().controls(style).crystal(shape),
      onClick = onOpen,
      shape = shape,
      contentColor = ink,
      color = when {
        glass || chrome || aqua || style?.console == true -> Color.Transparent
        metro -> colors.surfaceContainerHigh
        style == Style.Dots -> colors.surfaceContainer
        else -> colors.surfaceContainerHighest
      },
    ) {
      Row(
        modifier = Modifier.padding(horizontal = if (metro) 14.dp else 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (style.deck) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (material) {
          Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            AudioCoverArt(state.artworkUri, Modifier.size(40.dp), cornerRadius = 24.dp, glyphFraction = .48f)
            if (progress != null) CircularProgressIndicator(
              progress = { progress }, modifier = Modifier.size(48.dp), strokeWidth = 2.dp,
            )
          }
        } else Album(state.artworkUri, if (chrome) 54.dp else 48.dp, 12.dp)
        val display = if (aqua) Modifier.lcd().padding(horizontal = 8.dp, vertical = 6.dp) else Modifier
        Column(Modifier.weight(1f).then(display)) {
          Text(
            text = state.title ?: stringResource(R.string.player_unknown_title),
            style = if (metro) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.sleepMs > 0L) {
              Icon(Icons.Rounded.Bedtime, stringResource(R.string.audio_timer), Modifier.size(14.dp))
              Text(
                formatDuration(state.sleepMs + 999L),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
              )
            }
            Text(
              text = state.artist ?: stringResource(R.string.player_unknown_artist),
              style = MaterialTheme.typography.bodySmall,
              color = if (chrome || aqua || style.deck) ink.copy(.83f) else colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!material && progress != null) {
            Spacer(Modifier.height(5.dp))
            val accent = when (style) {
              Style.Vita, Style.ThreeDS, Style.Wii -> style.trim()
              Style.Aero -> Color(0xFF36BDFF)
              Style.Metro -> colors.primaryContainer
              else -> ink
            }
            Rail(style, progress, ink, accent, compact = true)
          }
        }
        if (previous && style != null) {
          Transport(style, R.string.player_previous, AudioPlayback::skipPrevious,
            enabled = state.hasPrevious || state.seekable && state.positionMs > 3_000L, compact = true, embedded = pre) {
            SkipPreviousGlyph(tint = it)
          }
        }
        Playback(state, onTogglePlay, compact = true, embedded = pre)
        val forward = !state.hasNext && state.seekable
        val label = if (forward) R.string.audio_forward else R.string.player_next
        val enabled = if (forward) state.positionMs < state.durationMs else state.hasNext
        val action = if (forward) ({ AudioPlayback.skip(true) }) else onNext
        @Composable fun Advance(tint: Color) {
          if (forward) Icon(Icons.Rounded.Forward10, null, tint = tint)
          else SkipNextGlyph(tint = tint)
        }
        if (style != null) Transport(style, label, action, enabled = enabled, compact = true, embedded = pre) { Advance(it) }
        else IconButton(onClick = action, enabled = enabled, modifier = Modifier.crystal().label(label)) {
          Advance(LocalContentColor.current)
        }
      }
    }
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 70)
@Composable
fun MiniPlayerLightPreview() {
  FileManagerTheme {
    MiniPlayerBar(
      state = AudioPlaybackState(
        hasTrack = true,
        isPlaying = true,
        title = "Midnight City",
        artist = "M83",
        hasNext = true,
      ),
      onOpen = {},
      onTogglePlay = {},
      onNext = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 70)
@Composable
fun MiniPlayerDarkPreview() {
  FileManagerTheme(darkTheme = true) {
    MiniPlayerBar(
      state = AudioPlaybackState(
        hasTrack = true,
        isPlaying = false,
        title = "Midnight City",
        artist = "M83",
        hasNext = true,
      ),
      onOpen = {},
      onTogglePlay = {},
      onNext = {},
    )
  }
}
