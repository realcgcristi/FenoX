package com.local.filemanager.ui.player

import android.util.TypedValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Remove
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.AquaSlider as Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import com.local.filemanager.R
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.SheetAction
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun Captions(cues: List<Cue>, size: Int, modifier: Modifier) {
  AndroidView(
    factory = { context ->
      SubtitleView(context).apply {
        setUserDefaultStyle()
        setBottomPaddingFraction(0.04f)
        setApplyEmbeddedFontSizes(false)
      }
    },
    update = { view ->
      view.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
      view.setCues(cues)
    },
    modifier = modifier,
  )
}

@Composable
internal fun SpeedPanel(speed: Float, change: (Float) -> Unit, dismiss: () -> Unit) {
  val locale = LocalConfiguration.current.locales[0]
  val numbers = remember(locale) { NumberFormat.getNumberInstance(locale) }
  var slider by remember(speed) { mutableFloatStateOf(speed) }
  val current = "${numbers.format(slider)}×"
  val title = stringResource(R.string.video_speed)
  BrowserSheet(title, dismiss) {
    Adjust(title, current, (slider * 20).roundToInt(), 5..60) { change(it / 20f) }
    Slider(
      value = slider,
      onValueChange = { slider = (it * 20).roundToInt() / 20f },
      onValueChangeFinished = { change(slider) },
      valueRange = 0.25f..3f,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).semantics {
        contentDescription = title
        stateDescription = current
      },
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
      for (preset in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f)) {
        FilterChip(
          selected = slider == preset,
          modifier = Modifier.crystal(RoundedCornerShape(12.dp)),
          label = { Text("${numbers.format(preset)}×") },
          onClick = {
            change(preset)
            dismiss()
          },
        )
      }
    }
  }
}

@Composable
private fun Adjust(label: String, value: String, number: Int, range: IntRange, change: (Int) -> Unit) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    IconButton(onClick = { change(number - 1) }, enabled = number > range.first, modifier = Modifier.crystal()) {
      Icon(Icons.Rounded.Remove, stringResource(R.string.video_less, label))
    }
    Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
    IconButton(onClick = { change(number + 1) }, enabled = number < range.last, modifier = Modifier.crystal()) {
      Icon(Icons.Rounded.Add, stringResource(R.string.video_more, label))
    }
  }
}

@Composable
private fun Heading(label: String) {
  Text(
    label,
    Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun Choice(label: String, checked: Boolean, pick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  if (com.local.filemanager.ui.theme.LocalAqua.current) {
    Row(Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton, onClick = pick)
      .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      com.local.filemanager.ui.theme.AquaRadio(checked, null)
      Text(label, style = MaterialTheme.typography.bodyMedium)
    }
    return
  }
  val shape = RoundedCornerShape(18.dp)
  Surface(
    modifier = Modifier.crystal(shape, selected = checked),
    shape = shape,
    color = (if (checked) colors.primaryContainer else colors.surfaceContainer).panel(),
    contentColor = if (LocalGlass.current && checked) colors.onPrimary else colors.onSurface,
  ) {
    Row(
      Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton, onClick = pick)
        .heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      if (checked) Icon(Icons.Rounded.Check, null)
    }
  }
}

private fun Tracks.supported(type: Int) = groups.filter { it.type == type }.flatMap { group ->
  (0 until group.length).filter { group.isTrackSupported(it) }.map { group to it }
}

@Composable
private fun NativeTracks(
  items: List<Pair<Tracks.Group, Int>>,
  player: VideoTracks,
  dismiss: () -> Unit,
) {
  val locale = LocalConfiguration.current.locales[0]
  items.forEachIndexed { order, (group, index) ->
    val format = group.getTrackFormat(index)
    val language = format.language?.takeIf { it != "und" }?.let {
      Locale.forLanguageTag(it).getDisplayName(locale).replaceFirstChar { c -> c.titlecase(locale) }
    }
    val name = listOfNotNull(language, format.label).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val label = name.ifBlank { stringResource(R.string.video_track, order + 1) }
    Choice(label, group.isTrackSelected(index)) {
      player.select(group, index)
      dismiss()
    }
  }
}

@Composable
internal fun TrackPanel(
  player: VideoTracks,
  state: TrackOptions,
  size: Int,
  resize: (Int) -> Unit,
  dismiss: () -> Unit,
  chapters: (() -> Unit)?,
  moments: (() -> Unit)?,
  server: MovieHistory?,
  remote: Boolean,
  browse: (Boolean) -> Unit,
) {
  val audio = remember(state.tracks) { state.tracks.supported(C.TRACK_TYPE_AUDIO) }
  val subtitles = remember(state.tracks) { state.tracks.supported(C.TRACK_TYPE_TEXT) }
  BrowserSheet(stringResource(R.string.video_tracks), dismiss) {
    if (moments != null) SheetAction({ Text(stringResource(R.string.moments_title)) },
      { Icon(Icons.Rounded.Bookmarks, null) }, moments)
    server?.Setting()
    if (chapters != null) SheetAction({ Text(stringResource(R.string.media_chapters)) },
      { Icon(Icons.Rounded.Bookmarks, null) }, chapters)
    if (audio.size > 1) {
      Heading(stringResource(R.string.video_audio))
      NativeTracks(audio, player, dismiss)
    }
    if (subtitles.isNotEmpty() || state.files.isNotEmpty()) {
      Heading(stringResource(R.string.video_subtitles))
      Choice(stringResource(R.string.video_captions_off), !state.primary) {
        player.select(null)
        dismiss()
      }
      NativeTracks(subtitles, player, dismiss)
      for (file in state.files) {
        Choice(file.name, state.active == file) {
          if (state.active != file) player.open(file.uri, file.name)
          dismiss()
        }
      }
    }
    SheetAction(
      text = {
        Column {
          Text(stringResource(R.string.video_browse))
          Text(
            "SRT · VTT · ASS · SSA",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
      onClick = { browse(false) },
    )
    if (state.enabled) {
      Heading(stringResource(R.string.play_secondary))
      Choice(stringResource(R.string.video_captions_off), state.secondary == null) {
        player.clearSecondary()
        dismiss()
      }
      for (file in state.files.filter { it.secondary && it.uri != state.active?.uri }) {
        Choice(file.name, state.secondary?.uri == file.uri) {
          if (state.secondary?.uri != file.uri) player.open(file.uri, file.name, secondary = true)
          dismiss()
        }
      }
      SheetAction({ Text(stringResource(R.string.video_browse) + " · SRT · VTT") },
        { Icon(Icons.Rounded.FolderOpen, null) }) { browse(true) }
      if (state.secondary != null) {
        val label = stringResource(R.string.play_secondary) + " · " + stringResource(R.string.video_delay)
        Heading(label)
        Adjust(label, stringResource(R.string.video_ms, state.secondOffset), state.secondOffset / 100, -100..100) {
          player.secondaryOffset(it * 100)
        }
      }
      val label = stringResource(R.string.video_caption_size)
      Heading(label)
      Adjust(label, size.toString(), size, 12..36, resize)
    }
    if (state.primary) {
      val label = stringResource(R.string.video_delay)
      Heading(label)
      val value = stringResource(R.string.video_ms, state.offset)
      Adjust(label, value, state.offset / 100, -100..100) { player.offset(it * 100) }
      Slider(
        value = state.offset.toFloat(),
        onValueChange = { player.offset((it / 100f).roundToInt() * 100) },
        valueRange = -10_000f..10_000f,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).semantics {
          contentDescription = label
          stateDescription = value
        },
      )
    }
    MediaSetting(R.string.media_auto_subtitles, state.automatic, player::automatic)
    if (!remote) ResumePlayback()
  }
}
