package com.local.filemanager.ui.player

import android.net.Uri
import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.theme.TonalAction as FilledTonalButton
import com.local.filemanager.ui.theme.TonalTool as FilledTonalIconButton
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.PlayerPanel
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.PreferenceSwitch as Switch
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.playback.LyricLine
import com.local.filemanager.playback.betterLyrics
import com.local.filemanager.playback.localLyrics
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private data class Lyrics(
  val source: Int,
  val lines: List<LyricLine> = emptyList(),
) {
  val timed = lines.firstOrNull()?.time != null
  val words = lines.any { it.karaoke }
}

@Composable
private fun lyricsInk(style: Style?): Color = when {
  style == Style.Blades && !AquaNight -> bladeInk
  style.deck -> Color.White
  else -> MaterialTheme.colorScheme.onSurface
}

@Composable
internal fun LyricsScreen(
  state: AudioPlaybackState,
  play: () -> Unit,
  previous: () -> Unit,
  next: () -> Unit,
  seek: (Long) -> Unit,
  close: () -> Unit,
  modifier: Modifier,
) {
  BackHandler(onBack = close)
  val aqua = LocalAqua.current
  val deck = playerStyle()?.takeIf { it.deck }
  val panel = deck ?: if (aqua) Style.Aqua else null
  val ink = lyricsInk(deck)
  val context = LocalContext.current.applicationContext
  val settings = remember { SettingsStore.get(context) }
  val id = state.queue.getOrNull(state.currentIndex)?.mediaId
  var online by remember { mutableStateOf(settings.onlineLyrics) }
  var options by rememberSaveable { mutableStateOf(false) }
  var offset by rememberSaveable(id) { mutableIntStateOf(0) }
  var attempt by remember(id) { mutableIntStateOf(0) }
  var lyrics by remember(id) { mutableStateOf(Lyrics(R.string.loading)) }
  LaunchedEffect(id, online, attempt) {
    if (id.isNullOrBlank()) return@LaunchedEffect
    lyrics = Lyrics(R.string.loading)
    lyrics = withContext(Dispatchers.IO) {
      val uri = Uri.parse(id)
      val local = localLyrics(context, uri)
      when {
        local != null -> Lyrics(if (local.first == "embedded") R.string.lyrics_embedded else R.string.lyrics_file, local.second)
        !online -> Lyrics(R.string.lyrics_empty)
        else -> try {
          val found = betterLyrics(context, uri, state)
          when {
            found == null -> Lyrics(R.string.lyrics_missing_tags)
            found.isEmpty() -> Lyrics(R.string.lyrics_no_match)
            else -> Lyrics(R.string.lyrics_provider, found)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          Lyrics(R.string.lyrics_failed)
        }
      }
    }
  }

  fun enable(value: Boolean) {
    settings.onlineLyrics = value
    online = value
  }

  Scaffold(
    modifier = modifier.stage(deck),
    containerColor = if (deck != null) Color.Transparent else MaterialTheme.colorScheme.background,
    contentColor = if (deck != null) ink else MaterialTheme.colorScheme.onBackground,
    topBar = {
      val title = @Composable {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(state.title ?: stringResource(R.string.lyrics), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium)
          if (lyrics.lines.isNotEmpty()) {
            val sync = when {
              lyrics.words -> R.string.lyrics_words
              lyrics.timed -> R.string.lyrics_lines
              else -> R.string.lyrics_plain
            }
            Text(
              stringResource(lyrics.source) + " · " + stringResource(sync),
              style = MaterialTheme.typography.labelMedium,
              color = if (deck?.classic == true) Color.White.copy(.84f) else if (deck != null) Color(0xFFDEEBFF) else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      if (deck != null) DeckTitle(deck, close) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { title() }
        Transport(deck, R.string.lyrics_options, { options = true }, compact = true, embedded = true) {
          Icon(Icons.Rounded.Tune, null, tint = it)
        }
      } else if (aqua) Column(Modifier.statusBarsPadding()) {
        AquaTitle(stringResource(R.string.lyrics))
        AquaBar {
          AquaTool(R.string.player_back, close) { BackArrowGlyph() }
          Box(Modifier.weight(1f).padding(4.dp).lcd().padding(6.dp), contentAlignment = Alignment.Center) { title() }
          AquaTool(R.string.lyrics_options, { options = true }) { Icon(Icons.Rounded.Tune, null) }
        }
      } else CenterAlignedTopAppBar(
        navigationIcon = {
          IconButton(onClick = close, modifier = Modifier.crystal().label(R.string.player_back)) { BackArrowGlyph() }
        },
        title = title,
        actions = {
          IconButton(onClick = { options = true }, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.Tune, stringResource(R.string.lyrics_options))
          }
        },
      )
    },
  ) { padding ->
    if (deck?.classic == true) ClassicBackdrop(deck, Modifier.fillMaxSize().padding(padding))
    Column(
      Modifier.fillMaxSize().ground().padding(padding).padding(horizontal = if (deck == Style.Blades) 20.dp else 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(Modifier.weight(1f).widthIn(max = 660.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
          lyrics.source == R.string.loading -> CircularProgressIndicator()
          lyrics.lines.isEmpty() -> {
            Column(
              Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(Icons.Rounded.Lyrics, null, Modifier.size(36.dp), ink)
              Text(stringResource(lyrics.source), color = ink, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
              if (!online) {
                Text(stringResource(R.string.lyrics_consent), style = MaterialTheme.typography.bodyMedium,
                  color = if (deck != null) ink.copy(.89f) else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                FilledTonalButton(onClick = { enable(true) }) { Text(stringResource(R.string.lyrics_enable)) }
              } else {
                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.folder_retry)) }
              }
            }
          }
          else -> key(id) { Lines(lyrics, state.isPlaying, state.seekable, offset, seek) }
        }
      }
      val buttons = @Composable {
        if (panel != null) Transport(panel, R.string.player_previous, previous, enabled = state.hasPrevious || state.seekable,
          compact = true, embedded = deck == Style.Palm) {
          SkipPreviousGlyph(tint = it)
        } else IconButton(onClick = previous, enabled = state.hasPrevious || state.seekable, modifier = Modifier.label(R.string.player_previous)) {
          SkipPreviousGlyph(Modifier.size(24.dp), LocalContentColor.current)
        }
        Playback(state, play, compact = true, embedded = deck == Style.Palm)
        if (panel != null) Transport(panel, R.string.player_next, next, enabled = state.hasNext, compact = true, embedded = deck == Style.Palm) {
          SkipNextGlyph(tint = it)
        } else IconButton(onClick = next, enabled = state.hasNext, modifier = Modifier.label(R.string.player_next)) {
          SkipNextGlyph(Modifier.size(24.dp), LocalContentColor.current)
        }
      }
      val timeline: @Composable RowScope.() -> Unit = {
        var scrub by remember(id) { mutableStateOf<Float?>(null) }
        val duration = state.durationMs.coerceAtLeast(1L)
        val fraction = scrub ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        Timeline(
          value = fraction, onValueChange = { scrub = it }, enabled = state.seekable && state.durationMs > 0,
          onValueChangeFinished = { scrub?.let { seek((it * duration).toLong()) }; scrub = null },
          modifier = Modifier.weight(1f).label(R.string.player_seek),
        )
        Timecode(formatDuration((fraction * duration).toLong()), if (deck != null) Color.White else MaterialTheme.colorScheme.onSurface)
      }
      BoxWithConstraints(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 8.dp)
        .controls(panel).crystal().padding(horizontal = 8.dp)) {
        val gap = Arrangement.spacedBy(if (deck != null) 2.dp else 6.dp)
        if (deck != null && maxWidth < 218.dp + 58.dp * LocalDensity.current.fontScale) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) { buttons() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap, content = timeline)
          }
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
          buttons()
          timeline()
        }
      }
    }
  }
  if (options) {
    Options(online, ::enable, lyrics.timed, offset, { offset = it }, { options = false })
  }
}

@Composable
private fun Lines(lyrics: Lyrics, playing: Boolean, seekable: Boolean, offset: Int, seek: (Long) -> Unit) {
  val style = playerStyle()
  val scroll = rememberLazyListState()
  val drag by scroll.interactionSource.collectIsDraggedAsState()
  var follow by remember { mutableStateOf(true) }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  var position by remember { mutableLongStateOf(AudioPlayback.position()) }
  val clock = remember(offset) { { position - offset } }
  val lines = lyrics.lines
  val active by remember(lines, offset) {
    derivedStateOf {
      val match = lines.binarySearch { (it.time ?: Long.MAX_VALUE).compareTo(position - offset) }
      if (match >= 0) match else -match - 2
    }
  }
  LaunchedEffect(lifecycle, playing, lyrics) {
    if (lyrics.timed) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (isActive) {
        position = AudioPlayback.position()
        delay(if (playing && lyrics.words) 32L else 100L)
      }
    }
  }
  LaunchedEffect(drag) { if (drag && lyrics.timed) follow = false }
  val motion = LocalMotion.current
  LaunchedEffect(active, follow, motion) {
    if (follow && lyrics.timed) {
      if (motion) scroll.animateScrollToItem(active.coerceAtLeast(0)) else scroll.scrollToItem(active.coerceAtLeast(0))
    }
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val inset = if (lyrics.timed) maxHeight * .32f else 10.dp
    LazyColumn(
      state = scroll, modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(top = inset, bottom = if (lyrics.timed) maxHeight * .55f else 10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      itemsIndexed(lines) { index, line ->
        val current = index == active || line.time != null && line.time == lines.getOrNull(active)?.time
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(when (style) {
          Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> 0.dp
          Style.Palm -> 10.dp
          Style.Blades -> 3.dp
          else -> 20.dp
        })
        val fill by animateColorAsState(when {
          !current || LocalGlass.current || style?.classic == true -> Color.Transparent
          style == Style.Palm -> Color.Black.copy(.52f)
          style == Style.Blades -> Color(0xFFE0F1FF)
          else -> colors.primary.copy(.13f)
        })
        val time = line.time
        val action = if (time != null && seekable) Modifier.clickable(onClickLabel = stringResource(R.string.lyrics_seek)) {
          position = (time + offset).coerceAtLeast(0)
          seek(position)
          follow = true
        } else Modifier
        Column(
          modifier = Modifier.fillMaxWidth().clip(shape).background(fill)
            .then(if (current && style?.classic == true) Modifier.songSelection(style) else Modifier)
            .then(if (current) Modifier.crystal(shape) else Modifier)
            .then(action).semantics { selected = current }.padding(horizontal = 16.dp, vertical = 11.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          if (line.text.isNotEmpty()) Lyric(line, current, lyrics.timed, clock)
          for (part in line.backing) Lyric(part, current, lyrics.timed, clock, backing = true, voice = part.voice ?: line.voice)
        }
      }
    }
    if (!follow) {
      FilledTonalButton(onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomCenter)) {
        Text(stringResource(R.string.lyrics_follow))
      }
    }
  }
}

@Composable
internal fun Lyric(
  line: LyricLine, current: Boolean, timed: Boolean, clock: () -> Long,
  backing: Boolean = false, voice: Int? = line.voice,
) {
  val colors = MaterialTheme.colorScheme
  val singing by remember(line, current, clock, backing) {
    derivedStateOf {
      val start = line.words.firstOrNull()?.time ?: line.time
      val end = line.words.lastOrNull()?.end
      when {
        !backing || start == null -> current
        end == null -> current && clock() >= start
        else -> clock() in start until end
      }
    }
  }
  val style = playerStyle()
  val blade = style == Style.Blades && current
  val focus = when {
    blade -> bladeInk
    current && style == Style.Walkman -> walkInk
    else -> lyricsInk(style)
  }
  val muted = if (style.deck) focus.copy(if (style?.classic == true && !current) .71f else .85f) else colors.onSurfaceVariant
  val accent = when {
    blade -> Color(0xFF154B18)
    style == Style.Walkman && current -> Color(0xff9f2400)
    style?.classic == true -> style.light()
    style == Style.Palm -> Color(0xFF87D8FF)
    else -> colors.primary
  }
  val ink by animateColorAsState(when {
    singing && backing -> accent
    singing || !timed && !backing -> focus
    else -> muted
  })
  val wrap = backing && !(line.text.startsWith('(') && line.text.endsWith(')') ||
    line.text.startsWith('（') && line.text.endsWith('）'))
  val text = if (singing && line.words.size > 1) {
    val word by remember(line, clock) {
      derivedStateOf { line.words.indexOfLast { it.time <= clock() } }
    }
    buildAnnotatedString {
      if (wrap) append('(')
      append(line.text.take((line.text.length - line.words.sumOf { it.text.length }).coerceAtLeast(0)))
      line.words.forEachIndexed { i, part ->
        val color = if (i <= word) accent else muted.copy(alpha = .72f)
        withStyle(SpanStyle(color = color)) { append(part.text) }
      }
      if (wrap) append(')')
    }
  } else AnnotatedString(if (wrap) "(${line.text})" else line.text)
  Text(text, Modifier.fillMaxWidth(), color = ink,
    style = when {
      backing -> MaterialTheme.typography.bodyLarge
      style == Style.Sense -> com.local.filemanager.ui.home.senseBody
      timed -> MaterialTheme.typography.headlineSmall
      else -> MaterialTheme.typography.titleLarge
    },
    textAlign = when (voice) {
      1 -> TextAlign.Left
      2 -> TextAlign.Right
      else -> TextAlign.Start
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Options(
  online: Boolean, change: (Boolean) -> Unit, timed: Boolean, offset: Int, adjust: (Int) -> Unit, close: () -> Unit,
) {
  PlayerPanel(stringResource(R.string.lyrics_options), close) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
      if (!LocalAqua.current) Text(stringResource(R.string.lyrics_options), style = MaterialTheme.typography.titleLarge)
      Row(
        Modifier.fillMaxWidth().toggleable(online, role = Role.Switch, onValueChange = change).padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.lyrics_auto), style = MaterialTheme.typography.titleMedium)
          Text(stringResource(R.string.lyrics_consent), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(online, onCheckedChange = null)
      }
      if (timed) {
        Text(stringResource(R.string.lyrics_delay), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween) {
          FilledTonalIconButton(onClick = { adjust(offset - 100) }, enabled = offset > -10_000) {
            Icon(Icons.Rounded.Remove, stringResource(R.string.lyrics_earlier))
          }
          TextButton(onClick = { adjust(0) }, modifier = Modifier.label(R.string.lyrics_reset)) {
            Text(stringResource(R.string.lyrics_millis, offset))
          }
          FilledTonalIconButton(onClick = { adjust(offset + 100) }, enabled = offset < 10_000) {
            Icon(Icons.Rounded.Add, stringResource(R.string.lyrics_later))
          }
        }
      }
      Spacer(Modifier.height(20.dp))
    }
  }
}
