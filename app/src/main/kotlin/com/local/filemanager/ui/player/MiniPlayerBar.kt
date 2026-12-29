package com.local.filemanager.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.FileManagerTheme

@Composable
fun MiniPlayerBar(
  state: AudioPlaybackState,
  onOpen: () -> Unit,
  onTogglePlay: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
      onClick = onOpen,
      shape = RoundedCornerShape(32.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
      Row(
        modifier = Modifier.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AudioCoverArt(
          artworkUri = state.artworkUri,
          cornerRadius = 24.dp,
          glyphFraction = 0.48f,
          modifier = Modifier.size(48.dp),
        )
        Column(Modifier.weight(1f)) {
          Text(
            text = state.title ?: stringResource(R.string.player_unknown_title),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
          )
          Text(
            text = state.artist ?: stringResource(R.string.player_unknown_artist),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Playback(state, onTogglePlay, compact = true)
        IconButton(onClick = onNext, enabled = state.hasNext, modifier = Modifier.label(R.string.player_next)) {
          SkipNextGlyph(tint = LocalContentColor.current)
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
