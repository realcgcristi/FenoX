package com.local.filemanager.ui.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.ui.home.senseBody
import com.local.filemanager.ui.home.walkShadow
import com.local.filemanager.ui.icons.NewtonIcon
import com.local.filemanager.ui.theme.NewtonPaper
import com.local.filemanager.ui.theme.NewtonInk
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.stepEdge
import com.local.filemanager.ui.theme.irix
import com.local.filemanager.ui.theme.surface
import com.local.filemanager.ui.icons.StudioIcon

private val walkTitle = letter(Style.Walkman, 23, 28, 730)
private val walkAlbum = letter(Style.Walkman, 18, 22, 425)
private val podTitle = letter(Style.Ipod, 15, 17, 700)
private val podDetail = letter(Style.Ipod, 13, 15, 620)
private val phosphor = letter(Style.Ps2, 19, 24, 380).copy(shadow = Shadow(Color(0xff32a1ff), Offset.Zero, 9f))
private val jewel = Brush.linearGradient(listOf(Color.White.copy(.66f), Color(0xff7799ca), Color.White.copy(.72f)))
private val gloss = Brush.linearGradient(0f to Color.White.copy(.17f), .45f to Color.White.copy(.04f),
  .46f to Color.Transparent, 1f to Color.Black.copy(.14f))

@Composable
internal fun AudioCaption(state: AudioPlaybackState) = when {
  state.error && state.queue.getOrNull(state.currentIndex)?.mediaId?.startsWith("fenox-stream:") == true ->
    stringResource(R.string.nas_error)
  state.error -> stringResource(R.string.media_open_failed)
  !state.hasTrack -> stringResource(R.string.player_nothing_playing)
  else -> state.title ?: stringResource(R.string.player_unknown_title)
}

@Composable
internal fun ClassicHeading(style: Style, state: AudioPlaybackState) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    if (style == Style.Ios6) {
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!state.error) state.artist?.let {
          Text(it, color = Color(0xffababab), style = podDetail, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(AudioCaption(state), style = podTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!state.error) state.album?.let {
          Text(it, color = Color(0xffababab), style = podDetail, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      Box(Modifier.padding(end = 7.dp).size(37.dp, 32.dp).background(ipodKeys)
        .border(1.dp, Color.Black), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
      }
    } else {
      when (style) {
        Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier ->
          StudioIcon(style, "music", Modifier.size(26.dp).background(style.surface().panel))
        Style.Walkman -> Image(painterResource(R.drawable.walk29_splash), null, Modifier.size(43.dp, 26.dp),
          colorFilter = ColorFilter.tint(Color.White))
        Style.Beos -> com.local.filemanager.ui.icons.BeIcon("music", Modifier.size(25.dp))
        Style.Mobile65 -> com.local.filemanager.ui.icons.Mobile65Icon("music", Modifier.size(25.dp))
        Style.S60 -> com.local.filemanager.ui.icons.S60Icon("music", Modifier.size(25.dp))
        Style.Newton -> NewtonIcon("music", Modifier.size(25.dp), NewtonPaper)
        Style.Next -> Image(painterResource(R.drawable.next_music), null, Modifier.size(25.dp))
        Style.Luna -> Image(painterResource(R.drawable.luna29_music), null, Modifier.size(24.dp))
        else -> Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
      }
      val title = when (style) {
        Style.Sense -> senseBody
        Style.Ps2 -> phosphor
        Style.Walkman -> walkTitle.copy(shadow = walkShadow)
        else -> if (style.collection) androidx.compose.material3.MaterialTheme.typography.titleMedium else podTitle
      }
      Text(stringResource(R.string.player_now_playing), Modifier.weight(1f, fill = false),
        style = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (state.currentIndex in state.queue.indices) Timecode("${state.currentIndex + 1}/${state.queue.size}", Color.White.copy(.88f))
    }
  }
}

@Composable
internal fun BlankAlbum(style: Style, modifier: Modifier) {
  if (style.collection) {
    Box(modifier.background(style.surface().panel), contentAlignment = Alignment.Center) {
      StudioIcon(style, "music", Modifier.fillMaxSize(.68f))
    }
    return
  }
  if (style == Style.Tape) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
      if (maxWidth < 144.dp || maxHeight < 105.dp) {
        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color(0xff12a8d7))
      } else {
        val audio by AudioPlayback.state.collectAsState()
        com.local.filemanager.ui.home.Reels(audio.currentIndex.coerceAtLeast(0), audio.queue.size,
          Modifier.height(minOf(maxHeight, maxWidth * .65f))) {
          audio.positionMs.toFloat() / audio.durationMs.coerceAtLeast(1)
        }
      }
    }
    return
  }
  val bg = remember(style) {
    when (style) {
      Style.Beos -> SolidColor(Color(0xff336698))
      Style.Mobile65, Style.S60 -> SolidColor(Color.Transparent)
      Style.Newton -> SolidColor(NewtonInk)
      Style.Ios6 -> Brush.linearGradient(listOf(Color(0xffdbdbdb), Color(0xff848484)))
      Style.Walkman -> Brush.linearGradient(listOf(Color(0xfffd891a), Color(0xffb62500)))
      Style.Luna -> Brush.linearGradient(listOf(Color(0xff4676d4), Color(0xff08215c)))
      Style.Ps2 -> Brush.sweepGradient(listOf(Color(0xff4468b2), Color(0xff95d2ff), Color(0xff194a95),
        Color(0xffa1fff1), Color(0xff283a91), Color(0xff87a5f4), Color(0xff4468b2)))
      else -> Brush.linearGradient(listOf(Color(0xff4d4d4d), Color(0xff101010)))
    }
  }
  Box(modifier.background(bg, if (style == Style.Ps2) CircleShape else RectangleShape),
    contentAlignment = Alignment.Center) {
    when (style) {
      Style.Ps2 -> {
        Box(Modifier.fillMaxSize(.97f).border(1.dp, Color.White.copy(.46f), CircleShape))
        Box(Modifier.fillMaxSize(.38f).background(Color.Black.copy(.55f), CircleShape)
          .border(1.dp, Color.White.copy(.52f), CircleShape))
        Box(Modifier.fillMaxSize(.15f).background(Color(0xff02072a), CircleShape))
      }
      Style.Luna -> Image(painterResource(R.drawable.luna29_music), null, Modifier.fillMaxSize(.62f))
      Style.Walkman -> Image(painterResource(R.drawable.walk29_splash), null, Modifier.fillMaxSize(.7f),
        colorFilter = ColorFilter.tint(Color.White))
      Style.Beos -> com.local.filemanager.ui.icons.BeIcon("music", Modifier.fillMaxSize(.64f), large = true)
      Style.Mobile65 -> com.local.filemanager.ui.icons.Mobile65Icon("music", Modifier.fillMaxSize(.64f))
      Style.S60 -> com.local.filemanager.ui.icons.S60Icon("music", Modifier.fillMaxSize(.64f))
      Style.Newton -> NewtonIcon("music", Modifier.fillMaxSize(.64f), NewtonPaper)
      Style.Next -> Image(painterResource(R.drawable.next_music), null, Modifier.fillMaxSize(.64f))
      Style.Ios6 -> Icon(Icons.Filled.LibraryMusic, null, Modifier.fillMaxSize(.56f), Color.Black.copy(.43f))
      else -> Icon(Icons.Filled.MusicNote, null, Modifier.fillMaxSize(.63f), Color.White)
    }
  }
}

@Composable
internal fun ClassicAlbum(style: Style, uri: String?, side: Dp) {
  val compact = side <= 60.dp
  val frame = when {
    style == Style.Fsn -> Modifier.background(Color.Gray).irix(true).padding(3.dp)
    style == Style.Courier -> Modifier.rotate(-2f).shadow(3.dp).background(Color.White).padding(if (compact) 2.dp else 7.dp)
    style == Style.Risc || style == Style.Pebble -> Modifier.border(2.dp, Color.White).padding(2.dp)
    style == Style.Timescape || style == Style.Arena -> Modifier.shadow(4.dp).border(1.dp, Color.White.copy(.61f))
    style == Style.Newton -> Modifier.border(1.dp, NewtonPaper).padding(3.dp)
    style == Style.Next -> Modifier.background(Color.Gray).stepEdge(true).padding(if (compact) 2.dp else 4.dp)
    style == Style.Luna -> Modifier.shadow(4.dp).background(jewel).padding(if (compact) 2.dp else 4.dp)
    style == Style.Sense && !compact -> Modifier.graphicsLayer {
      cameraDistance = size.width.coerceAtLeast(1f) * 2.6f
      rotationY = 32f
      scaleX = .89f
      scaleY = .89f
    }.shadow(4.dp)
    else -> Modifier
  }
  Box(Modifier.size(side).then(frame)) {
    AudioCoverArt(uri, Modifier.fillMaxSize(), cornerRadius = 0.dp)
    if (style == Style.Luna || style == Style.Sense || style == Style.Timescape || style == Style.Arena) Box(Modifier.matchParentSize().background(gloss))
  }
}

@Composable
private fun WalkQueue(state: AudioPlaybackState, modifier: Modifier) {
  val tracks = state.queue
  val current = state.currentIndex
  val scroll = rememberLazyListState((current - 1).coerceAtLeast(0))
  val motion = LocalMotion.current
  LaunchedEffect(current, tracks.size) {
    if (current in tracks.indices && scroll.layoutInfo.visibleItemsInfo.none { it.index == current }) {
      val first = (current - 1).coerceAtLeast(0)
      if (motion) scroll.animateScrollToItem(first) else scroll.scrollToItem(first)
    }
  }
  LazyColumn(modifier, state = scroll) {
    itemsIndexed(tracks) { i, track ->
      val playing = i == current
      val metadata = track.mediaMetadata
      Row(Modifier.fillMaxWidth().then(if (playing) Modifier.background(walkFocus) else Modifier)
        .selectable(playing) { AudioPlayback.play(i) }.heightIn(min = 50.dp)
        .padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          val title = if (playing) AudioCaption(state) else metadata.title?.toString()
            ?: stringResource(R.string.player_unknown_title)
          Text(title, style = if (playing) walkTitle else walkTitle.copy(shadow = walkShadow),
            color = if (playing) walkInk else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (playing && !state.error) {
            Text(state.artist ?: stringResource(R.string.player_unknown_artist), style = walkAlbum,
              color = walkInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
        if (playing) {
          if (state.isPlaying) PlayGlyph(tint = Color(0xff396900)) else PauseGlyph(tint = walkInk)
        }
      }
    }
  }
}

@Composable
internal fun ClassicAudio(
  style: Style, state: AudioPlaybackState, previous: (() -> Unit)?, next: (() -> Unit)?,
  modifier: Modifier, sideKeys: @Composable () -> Unit, controls: @Composable (Boolean) -> Unit,
) {
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    ClassicBackdrop(style, Modifier.matchParentSize())
    val wide = maxWidth > maxHeight && maxWidth >= 500.dp
    val flank = style == Style.Sense && maxHeight >= (if (wide) 190.dp else 470.dp)
    val panelWidth = (maxWidth * .5f).coerceIn(280.dp, 480.dp)
    val panelHeight = maxHeight * .74f
    val stage: @Composable (Modifier) -> Unit = { area ->
      BoxWithConstraints(area, contentAlignment = Alignment.Center) {
        val walk = style == Style.Walkman
        val list = walk && state.currentIndex in state.queue.indices && state.hasTrack
        val width = maxWidth
        val height = maxHeight
        val side = minOf(width, height)
        if (list) {
          Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            if (height > 225.dp) {
              val cover = minOf(side * .68f, height * (if (state.queue.size == 1) .65f else .43f))
              if (state.artworkUri != null) {
                Box(Modifier.padding(vertical = 10.dp).shadow(4.dp)) {
                  Sleeve(state.artworkUri, state.currentIndex, cover, 0.dp, previous, next)
                }
              } else Image(painterResource(R.drawable.walk29_splash), null,
                Modifier.size(cover, cover * .66f).padding(10.dp), colorFilter = ColorFilter.tint(Color.White.copy(.91f)))
            }
            WalkQueue(state, Modifier.weight(1f, fill = false).fillMaxWidth())
          }
        } else if (side > 0.dp) {
          Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            val space = if (flank) width - 64.dp else width
            val cover = minOf(height, space).coerceAtLeast(1.dp) * when (style) {
              Style.Ps2, Style.Luna, Style.Courier, Style.Arena -> .8f
              else -> 1f
            }
            Sleeve(state.artworkUri, state.currentIndex, cover, 0.dp, previous, next)
            if (flank) Column(verticalArrangement = Arrangement.spacedBy(6.dp),
              horizontalAlignment = Alignment.CenterHorizontally) { sideKeys() }
          }
        }
      }
    }
    if (wide) {
      Row(Modifier.widthIn(max = 1060.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        stage(Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.width(panelWidth).verticalScroll(rememberScrollState())) {
          controls(flank)
        }
      }
    } else {
      Column(Modifier.widthIn(max = 580.dp).fillMaxSize()) {
        stage(Modifier.weight(1f).fillMaxWidth())
        Box(Modifier.heightIn(max = panelHeight).verticalScroll(rememberScrollState())) { controls(flank) }
      }
    }
  }
}
