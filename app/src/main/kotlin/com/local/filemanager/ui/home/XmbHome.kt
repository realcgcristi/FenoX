package com.local.filemanager.ui.home

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun glyph(link: HomeLink) = when (link.category) {
  HomeCategory.Downloads -> R.drawable.xmb_download
  HomeCategory.StorageAnalysis -> R.drawable.xmb_system_setting
  HomeCategory.Images -> R.drawable.xmb_photo
  HomeCategory.Audio -> R.drawable.xmb_music
  HomeCategory.Video -> R.drawable.xmb_video
  HomeCategory.Documents -> R.drawable.xmb_item_tex_ps3game_folder
  HomeCategory.Providers -> R.drawable.xmb_accessory
  HomeCategory.Remote -> R.drawable.xmb_network
  HomeCategory.NewFiles -> R.drawable.xmb_whatsnew
  HomeCategory.Opened -> R.drawable.xmb_playlist
  HomeCategory.Trash -> R.drawable.xmb_mp_delete
  HomeCategory.Tags -> R.drawable.xmb_user
  HomeCategory.Apps -> R.drawable.xmb_game
  else -> R.drawable.xmb_folder
}

@Composable
internal fun XmbHome(
  stats: HomeStats, shortcuts: Shortcuts, access: Boolean, refreshing: Boolean,
  snackbar: SnackbarHostState, drives: @Composable () -> Unit, grant: () -> Unit,
  storage: () -> Unit, refresh: () -> Unit, search: () -> Unit, settings: () -> Unit,
  browse: (String) -> Unit, remove: (String) -> Unit, modifier: Modifier,
) {
  var options by rememberSaveable { mutableStateOf<String?>(null) }
  val saved = shortcuts.sections.getValue(R.string.bookmarks)
  val info = stats.storage
  val detail = when {
    info.totalBytes > 0L -> stringResource(R.string.analysis_free_space, formatSize(info.freeBytes))
    refreshing -> stringResource(R.string.loading)
    else -> ""
  }
  val device = if (access) ChannelItem(stringResource(R.string.cat_internal_storage), R.drawable.xmb_storage, detail, open = storage)
  else ChannelItem(stringResource(R.string.permission_grant), R.drawable.xmb_accessory, stringResource(R.string.permission_body), open = grant)
  fun link(entry: HomeLink) = ChannelItem(entry.title, glyph(entry), entry.detail,
    options = { options = entry.key }, open = entry.open)
  val setup = ChannelItem(stringResource(R.string.settings), R.drawable.xmb_system_setting, open = settings)
  val find = ChannelItem(stringResource(R.string.storage_search), R.drawable.xmb_inet_search, open = search)
  val reload = ChannelItem(stringResource(R.string.refresh), R.drawable.xmb_update, open = refresh)
  val folders by produceState(emptyList<File>(), access, refreshing) {
    if (access) value = withContext(Dispatchers.IO) {
      listOf(Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES, Environment.DIRECTORY_MUSIC,
        Environment.DIRECTORY_PODCASTS, Environment.DIRECTORY_MOVIES)
        .map { File(Environment.getExternalStorageDirectory(), it) }.filter { it.isDirectory }
    }
  }
  val sections = buildList {
    add(Channel(R.string.settings, R.drawable.xmb_setting, if (access) listOf(setup, find, reload) else listOf(setup)))
    val files = mutableListOf(device)
    if (access) {
      files += shortcuts.categories.filter { it.category == HomeCategory.Downloads }.map(::link)
      files += shortcuts.pinned.map(::link)
      files += shortcuts.categories.filter { it.category == HomeCategory.Documents || it.category == HomeCategory.Apps }.map(::link)
      shortcuts.analysis?.let { files += link(it) }
      files += shortcuts.folders.map(::link)
    }
    add(Channel(R.string.glass_device, R.drawable.xmb_folder, files, drives))
    if (access) {
      fun media(kind: HomeCategory, folder: Int, vararg paths: String) {
        val entry = shortcuts.categories.find { it.category == kind } ?: return
        val rows = folders.filter { it.name in paths }.map { file ->
          ChannelItem(file.name, folder) { browse(file.path) }
        }
        add(Channel(labelRes(kind), glyph(entry), listOf(link(entry)) + rows))
      }
      media(HomeCategory.Images, R.drawable.xmb_photo_folder, Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES)
      media(HomeCategory.Audio, R.drawable.xmb_music_folder, Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_PODCASTS)
      media(HomeCategory.Video, R.drawable.xmb_video_folder, Environment.DIRECTORY_MOVIES)
      if (shortcuts.actions.isNotEmpty()) add(Channel(R.string.home_actions, R.drawable.xmb_playlist, shortcuts.actions.map(::link)))
      if (saved.isNotEmpty()) add(Channel(R.string.bookmarks, R.drawable.xmb_user, saved.map(::link)))
      if (shortcuts.network.isNotEmpty()) add(Channel(R.string.cat_network, R.drawable.xmb_network, shortcuts.network.map(::link)))
    }
  }
  Box(modifier.fillMaxSize()) {
    Crossbar(sections, 1, search = search.takeIf { access }, settings = settings, commands = {
      if (access) {
        PromptKey(R.drawable.xmb_glyph_square, R.string.search, search)
        Customize(shortcuts)
        val label = stringResource(R.string.refresh)
        IconButton(onClick = refresh, enabled = !refreshing, modifier = Modifier.semantics { contentDescription = label }) {
          Symbol(R.drawable.xmb_update, Modifier.size(32.dp))
        }
      }
      PromptKey(R.drawable.xmb_glyph_triangle, R.string.settings, settings)
    })
    val height = LocalWindowInfo.current.containerSize.height
    if (height >= with(LocalDensity.current) { 540.dp.roundToPx() }) Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      if (refreshing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
      Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, color = Color.White)
      if (info.totalBytes > 0) Text(stringResource(R.string.storage_used_percent, info.usedPercent),
        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(.85f))
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
  }
  val entry = shortcuts.sections.values.flatten().plus(shortcuts.pinned).find { it.key == options }
  if (entry != null) {
    val layout = shortcuts.layout
    val pinned = entry in shortcuts.pinned
    Options({ options = null }) {
      Text(entry.title, Modifier.padding(14.dp), style = MaterialTheme.typography.titleLarge,
        maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      DropdownMenuItem(text = { Text(stringResource(if (pinned) R.string.home_unpin else R.string.home_pin, entry.title)) },
        onClick = {
          options = null
          shortcuts.save(layout.copy(pins = if (pinned) layout.pins - entry.key else layout.pins + entry.key))
        })
      DropdownMenuItem(text = { Text(stringResource(R.string.home_hide, entry.title)) }, onClick = {
        options = null
        shortcuts.save(layout.copy(hidden = layout.hidden + entry.key))
      })
      if (entry.category == null && entry.key.startsWith("/")) {
        DropdownMenuItem(text = { Text(stringResource(R.string.action_remove_bookmark)) }, onClick = {
          options = null
          remove(entry.key)
        })
      }
    }
  }
}
