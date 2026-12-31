package com.local.filemanager.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CenterAlignedTopAppBar
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBarDefaults
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.consoleBar
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.DotTitle
import com.local.filemanager.ui.theme.Signal
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import java.text.NumberFormat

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
  val glass = LocalGlass.current
  val style = playerStyle()
  val xmb = style == Style.Xmb
  val aqua = style == Style.Aqua
  var lyrics by rememberSaveable { mutableStateOf(false) }
  if (lyrics && state.hasTrack) {
    LyricsScreen(state, onTogglePlay, onPrevious, onNext, onSeek, { lyrics = false }, modifier)
    return
  }
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    modifier = modifier,
    topBar = {
      val commands: @Composable RowScope.() -> Unit = {
        Row(Modifier.crystal()) {
          IconButton(onClick = { lyrics = true }, enabled = state.hasTrack) {
            Icon(Icons.Rounded.Lyrics, stringResource(R.string.lyrics))
          }
          Queue(state)
        }
      }
      if (LocalAero.current) AeroHeading(stringResource(R.string.player_now_playing), onBack, "MusicNote", commands)
      else if (aqua) Column(Modifier.statusBarsPadding()) {
        AquaTitle(stringResource(R.string.player_now_playing))
        AquaBar {
          AquaTool(R.string.player_back, onBack) { BackArrowGlyph() }
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Speed(state) }
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Timer(state) }
          AquaTool(R.string.lyrics, { lyrics = true }, state.hasTrack) { Icon(Icons.Rounded.Lyrics, null) }
          Queue(state)
        }
      } else if (style != null) {
        Row(Modifier.fillMaxWidth().statusBarsPadding()
          .then(if (style.console) Modifier.consoleBar(style, true) else Modifier)
          .padding(horizontal = 4.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onBack, modifier = Modifier.label(R.string.player_back)) { BackArrowGlyph() }
          val title = stringResource(R.string.player_now_playing)
          if (xmb) Symbol(R.drawable.xmb_music, Modifier.size(36.dp))
          if (style == Style.Dots) Box(Modifier.size(8.dp).background(Signal, CircleShape))
          Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            when (style) {
              Style.Dots -> DotTitle(title)
              Style.Metro -> Text(title.uppercase(LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
              else -> Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
          commands()
        }
      } else CenterAlignedTopAppBar(
        modifier = if (glass) Modifier.padding(horizontal = 10.dp) else Modifier,
        colors = if (glass) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
          else TopAppBarDefaults.topAppBarColors(),
        title = {
          Text(stringResource(R.string.player_now_playing), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.crystal().label(R.string.player_back)) {
            BackArrowGlyph()
          }
        },
        actions = commands,
      )
    },
  ) { padding ->
    val stage = when {
      !aqua -> Modifier.padding(horizontal = 16.dp)
      MaterialTheme.colorScheme.background == Color.Black -> Modifier.background(Color.Black)
      else -> Modifier.background(remember { Brush.radialGradient(listOf(Color(0xFF303238), Color(0xFF050505))) })
    }
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().ground()
        .padding(padding).then(stage),
      contentAlignment = Alignment.Center,
    ) {
      val wide = maxWidth >= 540.dp && maxWidth > maxHeight
      val panel = @Composable {
        Controls(state, onTogglePlay, onPrevious, onNext, onSeek, onToggleShuffle, onCycleRepeat, wide)
      }
      val controls = @Composable {
        if (aqua) AquaBar { panel() } else panel()
      }
      if (wide) {
        Row(
          Modifier.widthIn(max = 960.dp).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
          Column(Modifier.weight(0.9f), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
              val side = minOf(maxWidth, maxHeight)
              if (side > 0.dp) Album(state.artworkUri, side, 24.dp)
            }
            if (!aqua) Track(state)
            Spacer(Modifier.height(8.dp))
          }
          Box(Modifier.weight(1.1f).verticalScroll(rememberScrollState())) { controls() }
        }
      } else {
        Column(
          (if (aqua) Modifier else Modifier.widthIn(max = 480.dp)).fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          if (style == Style.Metro) Track(state)
          BoxWithConstraints(
            modifier = Modifier.weight(1f).widthIn(max = 480.dp).padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            val side = minOf(maxWidth, maxHeight)
            if (side > 0.dp) {
              Album(state.artworkUri, side, 32.dp)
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
  wide: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  val glass = LocalGlass.current
  val style = playerStyle()
  val muted = colors.onSurfaceVariant
  var scrub by remember(state.currentIndex) { mutableStateOf<Float?>(null) }
  val duration = state.durationMs
  val position = scrub?.let { (it * duration).toLong() } ?: state.positionMs
  val repeat = when (state.repeatMode) {
    Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
    else -> R.string.player_repeat_off
  }
  val timeline: @Composable (Modifier) -> Unit = { track ->
    Timeline(
      value = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
      onValueChange = { scrub = it },
      onValueChangeFinished = {
        scrub?.let { onSeek((it * duration).toLong()) }
        scrub = null
      },
      colors = SliderDefaults.colors(inactiveTrackColor = colors.outline),
      enabled = state.hasTrack && state.seekable && duration > 0,
      modifier = track.label(R.string.player_seek),
    )
  }
  val total = if (duration > 0L) formatDuration(duration) else "--:--"
  val aqua = style == Style.Aqua
  val shuffle = @Composable {
    IconButton(onClick = onToggleShuffle, enabled = state.hasTrack,
      modifier = Modifier.label(R.string.player_shuffle).semantics { selected = state.shuffle }) {
      ShuffleGlyph(tint = if (state.shuffle) colors.primary else muted.copy(.72f))
    }
  }
  val cycle = @Composable {
    IconButton(onClick = onCycleRepeat, enabled = state.hasTrack, modifier = Modifier.label(repeat)) {
      RepeatGlyph(tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) muted.copy(.72f) else colors.primary,
        one = state.repeatMode == Player.REPEAT_MODE_ONE)
    }
  }
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = if (wide) 4.dp else if (aqua) 10.dp else 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (aqua) {
      Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(horizontal = 10.dp).lcd()
        .padding(top = 9.dp, start = 10.dp, end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          shuffle()
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Track(state) }
          cycle()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Timecode(formatDuration(position), colors.onSurface)
          timeline(Modifier.weight(1f))
          Timecode(total, colors.onSurface)
        }
      }
    } else {
      if (!wide && style != Style.Metro) {
        Track(state)
        Spacer(Modifier.height(12.dp))
      }
      timeline(Modifier.fillMaxWidth())
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Timecode(formatDuration(position), muted)
        Timecode(total, muted)
      }
    }
    Spacer(Modifier.height(if (wide || aqua) 6.dp else 16.dp))
    if (style != null) {
      val bar = if (aqua) Modifier.widthIn(max = 400.dp) else Modifier.controls(style)
      Row(bar.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        Transport(style, R.string.player_previous, onPrevious, state.hasTrack && (state.hasPrevious || state.seekable && position > 3_000L)) {
          SkipPreviousGlyph(Modifier.size(26.dp), it)
        }
        Transport(style, R.string.audio_rewind, { AudioPlayback.skip(false) }, state.seekable && position > 0L, compact = true) {
          Icon(Icons.Rounded.Replay10, null, Modifier.size(23.dp), it)
        }
        Playback(state, onTogglePlay)
        Transport(style, R.string.audio_forward, { AudioPlayback.skip(true) }, state.seekable && position < duration, compact = true) {
          Icon(Icons.Rounded.Forward10, null, Modifier.size(23.dp), it)
        }
        Transport(style, R.string.player_next, onNext, state.hasTrack && state.hasNext) {
          SkipNextGlyph(Modifier.size(26.dp), it)
        }
      }
    } else Row(
      modifier = Modifier.fillMaxWidth().crystal().padding(vertical = if (glass) 5.dp else 0.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
      IconButton(
        onClick = onPrevious,
        enabled = state.hasTrack && (state.hasPrevious || state.seekable && position > 3_000L),
        modifier = Modifier.label(R.string.player_previous),
      ) { SkipPreviousGlyph(Modifier.size(32.dp), LocalContentColor.current) }
      IconButton(onClick = { AudioPlayback.skip(false) }, enabled = state.seekable && position > 0L) {
        Icon(Icons.Rounded.Replay10, stringResource(R.string.audio_rewind), Modifier.size(28.dp))
      }
      Playback(state, onTogglePlay)
      IconButton(onClick = { AudioPlayback.skip(true) }, enabled = state.seekable && position < duration) {
        Icon(Icons.Rounded.Forward10, stringResource(R.string.audio_forward), Modifier.size(28.dp))
      }
      IconButton(
        onClick = onNext,
        enabled = state.hasTrack && state.hasNext,
        modifier = Modifier.label(R.string.player_next),
      ) { SkipNextGlyph(Modifier.size(32.dp), LocalContentColor.current) }
    }
    if (aqua) return@Column
    Spacer(Modifier.height(if (wide) 8.dp else 22.dp))
    val rail = if (style != null) Modifier else if (glass) Modifier.crystal() else {
      Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
    }
    Row(
      Modifier.widthIn(max = 400.dp).fillMaxWidth().then(rail).padding(horizontal = 6.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (style != null) shuffle() else FilledTonalIconToggleButton(
        checked = state.shuffle,
        onCheckedChange = { onToggleShuffle() },
        enabled = state.hasTrack,
        shapes = IconButtonDefaults.toggleableShapes(),
        modifier = Modifier.crystal(selected = state.shuffle).label(R.string.player_shuffle),
        colors = if (glass) IconButtonDefaults.filledTonalIconToggleButtonColors(
          containerColor = Color.Transparent, contentColor = colors.onSurface,
          checkedContainerColor = Color.Transparent, checkedContentColor = colors.onPrimary,
        ) else IconButtonDefaults.filledTonalIconToggleButtonColors(),
      ) { ShuffleGlyph(tint = LocalContentColor.current) }
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Speed(state) }
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Timer(state) }
      if (style != null) cycle() else IconButton(
        onClick = onCycleRepeat,
        enabled = state.hasTrack,
        modifier = Modifier.crystal(selected = state.repeatMode != Player.REPEAT_MODE_OFF).label(repeat),
        shapes = IconButtonDefaults.shapes(shape = RoundedCornerShape(14.dp)),
        colors = if (glass) {
          IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = if (state.repeatMode == Player.REPEAT_MODE_OFF) colors.onSurface else colors.onPrimary,
          )
        } else if (state.repeatMode == Player.REPEAT_MODE_OFF) {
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
private fun Track(state: AudioPlaybackState) {
  val type = MaterialTheme.typography
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val unavailable = state.error && state.queue.getOrNull(state.currentIndex)?.mediaId?.startsWith("fenox-stream:") == true
  val style = playerStyle()
  val leading = style == Style.Metro || style == Style.Dots
  val align = if (leading) TextAlign.Start else TextAlign.Center
  Column(if (leading) Modifier.fillMaxWidth() else Modifier, horizontalAlignment = if (leading) Alignment.Start else Alignment.CenterHorizontally) {
    Text(
      text = when {
        unavailable -> stringResource(R.string.nas_error)
        state.error -> stringResource(R.string.media_open_failed)
        !state.hasTrack -> stringResource(R.string.player_nothing_playing)
        else -> state.title ?: stringResource(R.string.player_unknown_title)
      },
      style = if (unavailable) type.titleMedium else when (style) {
        Style.Xmb -> type.headlineSmall.copy(shadow = Shadow(Color.Black.copy(.8f), Offset(1f, 2f), 5f))
        Style.Metro -> type.displaySmall
        Style.Dots -> type.headlineLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
        Style.Aero -> type.titleLarge
        Style.Aqua -> type.titleMedium
        else -> type.headlineSmall
      },
      textAlign = align,
      maxLines = if (unavailable) 3 else 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (state.hasTrack) {
      Text(
        text = listOfNotNull(state.artist ?: stringResource(R.string.player_unknown_artist), state.album)
          .joinToString(" · "),
        style = type.bodyMedium,
        color = when (style) {
          Style.Metro -> MaterialTheme.colorScheme.primary
          Style.Aqua -> MaterialTheme.colorScheme.onSurface.copy(.84f)
          else -> muted
        },
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun Speed(state: AudioPlaybackState) {
  var expanded by remember(state.hasTrack) { mutableStateOf(false) }
  val locale = LocalConfiguration.current.locales[0]
  val numbers = remember(locale) { NumberFormat.getNumberInstance(locale) }
  fun rate(value: Float) = numbers.format(value.toDouble()) + "×"
  val current = rate(state.speed)
  val title = stringResource(R.string.audio_speed)
  BoxWithConstraints {
    val icon = maxWidth.value / LocalDensity.current.fontScale > 92
    TextButton(
      onClick = { expanded = true },
      enabled = state.hasTrack && state.adjustable,
      contentPadding = PaddingValues(horizontal = 4.dp),
      modifier = Modifier.fillMaxWidth().label(R.string.audio_speed).semantics { stateDescription = current },
    ) {
      if (icon) {
        Icon(Icons.Rounded.Speed, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
      }
      Text(current, style = MaterialTheme.typography.labelLarge)
    }
    ActionMenu(expanded, { expanded = false }) {
      Text(title, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
      for (step in 2..8) {
        val value = step / 4f
        DropdownMenuItem(
          text = { Text(rate(value)) },
          trailingIcon = { if (state.speed == value) Icon(Icons.Rounded.Check, null) },
          modifier = Modifier.semantics { selected = state.speed == value },
          onClick = {
            AudioPlayback.speed(value)
            expanded = false
          },
        )
      }
    }
  }
}

@Composable
private fun Timer(state: AudioPlaybackState) {
  var expanded by remember(state.hasTrack) { mutableStateOf(false) }
  val active = state.sleepMs > 0L
  val label = stringResource(R.string.audio_timer)
  val remaining = formatDuration(state.sleepMs + 999L)
  val time = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
  BoxWithConstraints {
    val compact = maxWidth.value / LocalDensity.current.fontScale < 90
    TextButton(
      onClick = { expanded = true },
      enabled = state.hasTrack,
      contentPadding = PaddingValues(horizontal = 2.dp),
      modifier = Modifier.fillMaxWidth().label(R.string.audio_timer).semantics {
        if (active) stateDescription = remaining
      },
    ) {
      if (!compact || !active) Icon(Icons.Rounded.Bedtime, null, Modifier.size(20.dp))
      if (active) {
        if (!compact) Spacer(Modifier.width(4.dp))
        Text(remaining, style = time)
      }
    }
    ActionMenu(expanded, { expanded = false }) {
      Text(label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
      if (active) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.audio_cancel_timer)) },
          leadingIcon = { Icon(Icons.Rounded.Close, null) },
          trailingIcon = { Text(remaining, style = time) },
          onClick = {
            AudioPlayback.sleep(0)
            expanded = false
          },
        )
      }
      for (minutes in listOf(1, 5, 10, 15, 30, 45, 60, 90)) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.audio_minutes, minutes)) },
          onClick = {
            AudioPlayback.sleep(minutes)
            expanded = false
          },
        )
      }
    }
  }
}

@Composable
internal fun Playback(state: AudioPlaybackState, onClick: () -> Unit, compact: Boolean = false) {
  val size = if (compact) 48.dp else 68.dp
  val glyph = Modifier.size(if (compact) 24.dp else 36.dp)
  val style = playerStyle()
  if (style != null) {
    Transport(style, if (state.isPlaying) R.string.player_pause else R.string.player_play,
      onClick, state.hasTrack, main = true, compact = compact) { ink ->
      when {
        state.isBuffering -> CircularProgressIndicator(modifier = glyph, color = ink, strokeWidth = 2.dp)
        state.isPlaying -> PauseGlyph(glyph, ink)
        else -> PlayGlyph(glyph, ink)
      }
    }
    return
  }
  val shape = if (state.isPlaying) RoundedCornerShape(size / 3) else CircleShape
  FilledIconButton(
    onClick = onClick,
    enabled = state.hasTrack,
    modifier = Modifier.size(size).crystal(shape, selected = state.hasTrack)
      .label(if (state.isPlaying) R.string.player_pause else R.string.player_play),
    colors = if (LocalGlass.current) IconButtonDefaults.filledIconButtonColors(
      containerColor = Color.Transparent,
      contentColor = MaterialTheme.colorScheme.onPrimary,
    ) else IconButtonDefaults.filledIconButtonColors(),
    shapes = IconButtonDefaults.shapes(
      shape = shape,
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
  seekable = true,
  adjustable = true,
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
