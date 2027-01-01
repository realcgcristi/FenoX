package com.local.filemanager.ui.player

import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Bookmarks
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.PlayerPanel
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.playback.local
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Queue(state: AudioPlaybackState, modifier: Modifier = Modifier) {
  val tracks = state.queue
  var open by rememberSaveable(state.hasTrack) { mutableStateOf(false) }
  val label = stringResource(R.string.queue_title)
  val aqua = LocalAqua.current
  val deck = playerStyle()?.takeIf { it.deck }
  if (deck != null) Transport(deck, R.string.queue_title, { open = true }, enabled = tracks.isNotEmpty(),
    compact = true, embedded = true, modifier = modifier) { ink ->
    if (deck.classic) ClassicHeading(deck, state)
    else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(22.dp), ink)
      Text(stringResource(R.string.player_now_playing), Modifier.weight(1f, fill = false), color = ink,
        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (state.currentIndex in tracks.indices) Timecode("${state.currentIndex + 1}/${tracks.size}", ink.copy(.84f))
    }
  } else if (aqua) AquaTool(R.string.queue_title, { open = true }, tracks.isNotEmpty()) {
    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null)
  } else IconButton(enabled = tracks.isNotEmpty(), onClick = { open = true }) {
    Icon(Icons.AutoMirrored.Rounded.QueueMusic, label)
  }
  if (!open || tracks.isEmpty()) return
  val glass = LocalGlass.current
  val chapters by AudioPlayback.chapters.collectAsStateWithLifecycle()
  val export = remember(tracks) { tracks.size <= 10000 && tracks.all { it.local() } }
  var saving by rememberSaveable { mutableStateOf(false) }
  var markers by rememberSaveable { mutableStateOf(false) }
  if (saving && export) {
    Playlist(tracks) { saving = false }
    return
  }
  if (markers && chapters.isNotEmpty()) {
    Chapters(chapters, state.positionMs, AudioPlayback::seekTo) {
      markers = false
      open = false
    }
    return
  }
  var effects by rememberSaveable { mutableStateOf(false) }
  if (effects) {
    EqualizerPanel { effects = false }
    return
  }
  PlayerPanel(label, { open = false }) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(if (aqua) "" else label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      IconButton(onClick = { effects = true }) {
        Icon(Icons.Rounded.Equalizer, stringResource(R.string.sound_tools))
      }
      if (chapters.isNotEmpty() && state.seekable) IconButton(onClick = { markers = true }) {
        Icon(Icons.Rounded.Bookmarks, stringResource(R.string.media_chapters))
      }
      if (export) IconButton(onClick = { saving = true }) {
        Icon(Icons.Rounded.Save, stringResource(R.string.media_playlist))
      }
    }
    ResumePlayback()
    if (state.shuffle) {
      Text(
        stringResource(R.string.queue_shuffle),
        Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
      )
    }
    LazyColumn(
      state = rememberLazyListState(state.currentIndex.coerceIn(tracks.indices)),
      modifier = Modifier.padding(if (aqua) 0.dp else 12.dp),
      verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else if (glass) 6.dp else 2.dp),
    ) {
      itemsIndexed(tracks, key = { index, track -> "$index:${track.mediaId}" }) { index, track ->
        val current = index == state.currentIndex
        val title = track.mediaMetadata.title?.toString() ?: stringResource(R.string.player_unknown_title)
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(if (deck?.classic == true) 0.dp else if (aqua) 2.dp else 18.dp)
        Surface(
          modifier = (if (LocalMotion.current) Modifier.animateItem() else Modifier).crystal(shape, selected = current),
          shape = shape,
          color = if (glass || deck?.classic == true && current) Color.Transparent else if (current) colors.primaryContainer
            else if (aqua && index % 2 == 1) colors.surfaceContainerLow else colors.surface,
          contentColor = when {
            current && deck == Style.Walkman -> walkInk
            current && deck?.classic == true -> Color.White
            glass && current -> colors.onPrimary
            else -> colors.onSurface
          },
        ) {
          Row(
            Modifier
              .fillMaxWidth()
              .then(if (current && deck?.classic == true) Modifier.songSelection(deck) else Modifier)
              .selectable(selected = current) { AudioPlayback.play(index) }
              .heightIn(min = 60.dp)
              .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
              if (current) {
                Icon(Icons.Rounded.Equalizer, stringResource(R.string.player_now_playing))
              } else {
                Text((index + 1).toString(), style = MaterialTheme.typography.labelLarge)
              }
            }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp)) {
              Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              track.mediaMetadata.artist?.let {
                Text(it.toString(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
            Options(title, index, tracks.lastIndex)
          }
        }
      }
    }
  }
}

@Composable
private fun Options(title: String, index: Int, last: Int) {
  var open by remember { mutableStateOf(false) }
  Box {
    IconButton(onClick = { open = true }) {
      Icon(Icons.Rounded.MoreVert, stringResource(R.string.queue_options, title))
    }
    ActionMenu(open, { open = false }) {
      if (index > 0) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.queue_up)) },
          leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, null) },
          onClick = {
            open = false
            AudioPlayback.move(index, index - 1)
          },
        )
      }
      if (index < last) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.queue_down)) },
          leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null) },
          onClick = {
            open = false
            AudioPlayback.move(index, index + 1)
          },
        )
      }
      DropdownMenuItem(
        text = { Text(stringResource(R.string.queue_remove)) },
        leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null) },
        onClick = {
          open = false
          AudioPlayback.remove(index)
        },
      )
    }
  }
}
