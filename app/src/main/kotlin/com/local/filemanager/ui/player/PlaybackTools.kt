package com.local.filemanager.ui.player

import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.Marker
import com.local.filemanager.playback.PlaybackMemory
import com.local.filemanager.playback.savePlaylist
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.SheetAction
import com.local.filemanager.ui.browser.folderLabel
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.PlayerPanel
import com.local.filemanager.ui.theme.PreferenceSwitch
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MediaSetting(title: Int, checked: Boolean, change: (Boolean) -> Unit, detail: Int? = null) {
  Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
    .heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) {
      Text(stringResource(title), style = MaterialTheme.typography.bodyMedium)
      if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    PreferenceSwitch(checked, null)
  }
}

@Composable
internal fun ResumePlayback() {
  val memory = PlaybackMemory.get(LocalContext.current)
  val enabled by memory.enabled.collectAsStateWithLifecycle()
  MediaSetting(R.string.media_resume, enabled, memory::enable, R.string.media_resume_detail)
  MovieHistory.Forget(LocalContext.current.applicationContext)
}

@Composable
internal fun Chapters(markers: List<Marker>, position: Long, seek: (Long) -> Unit, dismiss: () -> Unit) {
  val current = markers.indexOfLast { it.time <= position }
  val label = stringResource(R.string.media_chapters)
  PlayerPanel(label, dismiss) {
    if (!LocalAqua.current) Text(label, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
    LazyColumn(state = rememberLazyListState(current.coerceAtLeast(0))) {
      itemsIndexed(markers, key = { _, mark -> mark.time }) { index, mark ->
        Row(Modifier.fillMaxWidth().selectable(index == current) {
          seek(mark.time)
          dismiss()
        }.heightIn(min = 52.dp).padding(vertical = 8.dp, horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          val color = if (index == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
          Timecode(formatDuration(mark.time), color)
          Text(mark.title ?: stringResource(R.string.media_chapter, index + 1), color = color,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
internal fun Playlist(tracks: List<MediaItem>, dismiss: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val root = Environment.getExternalStorageDirectory()
  var path by rememberSaveable {
    val first = Uri.parse(tracks.first().mediaId)
    val parent = first.path?.takeIf { first.scheme == "file" }?.let { File(it).parentFile }
    mutableStateOf(parent?.takeIf { it.startsWith(root) }?.path ?: root.path)
  }
  var name by rememberSaveable { mutableStateOf("FenoX") }
  var selecting by rememberSaveable { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  if (selecting) {
    Destination(path, { selecting = false }) {
      path = it
      selecting = false
    }
    return
  }
  BrowserSheet(stringResource(R.string.media_playlist), { if (!saving) dismiss() }) {
    val file = if (name.endsWith(".m3u8", true)) name else "$name.m3u8"
    val valid = name.isNotBlank() && FileOperations.isValidName(file) && name.none(Char::isISOControl)
    EntryField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !saving,
      label = { Text(stringResource(R.string.batch_name)) }, singleLine = true,
      suffix = { if (!name.endsWith(".m3u8", true)) Text(".m3u8") }, isError = !valid)
    SheetAction({ Text(folderLabel(File(path)), maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
      { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.choose_destination)) }, { if (!saving) selecting = true })
    Text(stringResource(R.string.media_playlist_info), style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.padding(vertical = 8.dp))
    ActionButton({
      saving = true
      scope.launch {
        try {
          val result = savePlaylist(context, tracks, path, file)
          Toast.makeText(context, resources.getString(R.string.editor_saved, result.name), Toast.LENGTH_SHORT).show()
          dismiss()
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          Toast.makeText(context, R.string.editor_failed, Toast.LENGTH_LONG).show()
        } finally {
          saving = false
        }
      }
    }, Modifier.fillMaxWidth(), enabled = valid && !saving) { Text(stringResource(R.string.editor_save)) }
  }
}
