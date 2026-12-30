package com.local.filemanager.ui.player

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun PlayGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.PlayArrow, null, modifier, tint)

@Composable
fun PauseGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.Pause, null, modifier, tint)

@Composable
fun ReplayGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.Replay, null, modifier, tint)

@Composable
fun SkipPreviousGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.SkipPrevious, null, modifier, tint)

@Composable
fun SkipNextGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.SkipNext, null, modifier, tint)

@Composable
fun ShuffleGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.Shuffle, null, modifier, tint)

@Composable
fun RepeatGlyph(
  modifier: Modifier = Modifier.size(24.dp),
  tint: Color = Color.White,
  one: Boolean = false,
) = Icon(if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null, modifier, tint)

@Composable
fun RotateGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.ScreenRotation, null, modifier, tint)

@Composable
fun NoteGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.LibraryMusic, null, modifier, tint)

@Composable
fun BrightnessGlyph(modifier: Modifier = Modifier.size(24.dp), tint: Color = Color.White) =
  Icon(Icons.Rounded.BrightnessHigh, null, modifier, tint)

@Composable
fun VolumeGlyph(
  modifier: Modifier = Modifier.size(24.dp),
  tint: Color = Color.White,
  muted: Boolean = false,
) = Icon(
  if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
  null,
  modifier,
  tint,
)
