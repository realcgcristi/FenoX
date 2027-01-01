package com.local.filemanager.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.LocalSounds
import com.local.filemanager.ui.analysis.LocalSmart
import com.local.filemanager.ui.analysis.filters
import com.local.filemanager.ui.analysis.summary
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.WindowSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.CategoryStats
import com.local.filemanager.data.HomeLayout
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AeroCommand
import com.local.filemanager.ui.theme.AeroStrip
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.AquaWindow
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.MetroButton
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.crystal
import java.io.File

internal class HomeLink(
  val category: HomeCategory?,
  val title: String,
  val icon: ImageVector,
  val detail: String,
  val key: String = category?.name ?: detail,
  val open: () -> Unit,
)

internal class Shortcuts(
  val layout: HomeLayout,
  groups: Map<Int, List<HomeLink>>,
  val save: (HomeLayout) -> Unit,
) {
  private val positions = layout.order.withIndex().associate { it.value to it.index }
  private val ordered = groups.mapValues { (_, links) -> links.sortedBy { positions[it.key] ?: -1 } }
  private val all = ordered.values.flatten().associateBy { it.key }
  val pinned = layout.pins.filterNot { it in layout.hidden }.mapNotNull(all::get)
  val sections = ordered.mapValues { (_, links) ->
    links.filterNot { it.key in layout.hidden || it.key in layout.pins }
  }
  val hidden = all.values.filter { it.key in layout.hidden }
  val categories = sections.getValue(R.string.categories)
  val actions = sections.getValue(R.string.home_actions)
  val folders = sections.getValue(R.string.smart_folders)
  val network = sections.getValue(R.string.cat_network)
  val bookmarks = sections.getValue(R.string.bookmarks).map { it.key }
  val analysis = sections.getValue(R.string.glass_device).firstOrNull()

  fun move(section: Int, from: String, to: String) {
    val pins = section == R.string.home_pinned
    val keys = (if (pins) pinned else ordered.getValue(section)).map { it.key }.toMutableList()
    java.util.Collections.swap(keys, keys.indexOf(from), keys.indexOf(to))
    save(if (pins) layout.copy(pins = keys) else layout.copy(order = (layout.order - keys.toSet()) + keys))
  }
}

@Composable
internal fun shortcuts(
  layout: HomeLayout,
  stats: HomeStats,
  refreshing: Boolean,
  bookmarks: List<String>,
  onOpenBookmark: (String) -> Unit,
  onTileClick: (HomeCategory) -> Unit,
  save: (HomeLayout) -> Unit,
): Shortcuts {
  val storage = stats.storage
  val loading = refreshing && storage.totalBytes == 0L
  @Composable
  fun link(category: HomeCategory, icon: ImageVector, detail: String = "") =
    HomeLink(category, stringResource(labelRes(category)), icon, detail) { onTileClick(category) }
  @Composable
  fun tile(category: HomeCategory, icon: ImageVector, count: CategoryStats) =
    link(category, icon, if (loading) stringResource(R.string.loading) else formatSize(count.sizeBytes))

  val downloads = tile(HomeCategory.Downloads, Icons.Outlined.Download, stats.downloads)
  val files = listOf(
    tile(HomeCategory.Documents, Icons.Outlined.Description, stats.documents),
    tile(HomeCategory.Apps, Icons.Outlined.Apps, stats.apps),
  )
  val media = listOf(
    tile(HomeCategory.Images, Icons.Outlined.PhotoLibrary, stats.images),
    tile(HomeCategory.Video, Icons.Outlined.VideoLibrary, stats.video),
    tile(HomeCategory.Audio, Icons.Outlined.MusicNote, stats.audio),
  )
  val used = if (storage.totalBytes > 0) stringResource(R.string.storage_used_percent, storage.usedPercent) else ""
  val total = stringResource(R.string.size_with_count, formatSize(stats.newFiles.sizeBytes), stats.newFiles.count)
  val folders by SettingsStore.get(LocalContext.current).folders.collectAsStateWithLifecycle()
  val open = LocalSmart.current
  val smart = mutableListOf<HomeLink>()
  for (folder in folders) {
    val filter = remember(folder) { filters(folder.query) } ?: continue
    smart.add(HomeLink(null, folder.title, Icons.Outlined.FolderSpecial, summary(filter), folder.id) { open(folder.id) })
  }
  val groups = linkedMapOf(
    R.string.smart_folders to smart,
    R.string.glass_device to listOf(link(HomeCategory.StorageAnalysis, Icons.Outlined.PieChart, used)),
    R.string.categories to listOf(downloads) + (if (LocalGlass.current || LocalDots.current || LocalMetro.current || LocalAero.current || LocalAqua.current) media + files else files + media),
    R.string.home_actions to listOf(
      link(HomeCategory.NewFiles, Icons.Outlined.NewReleases, total),
      link(HomeCategory.Opened, Icons.Outlined.History),
      link(HomeCategory.Tags, Icons.Outlined.Sell),
      link(HomeCategory.Trash, Icons.Outlined.Delete),
    ),
    R.string.bookmarks to bookmarks.map { path ->
      HomeLink(null, File(path).name, Icons.Outlined.Folder, path) { onOpenBookmark(path) }
    },
    R.string.cat_network to listOf(
      link(HomeCategory.Providers, Icons.Outlined.Cloud),
      link(HomeCategory.Remote, Icons.Outlined.Computer, "WebDAV · FTP(S) · SFTP · SMB"),
    ),
  )
  return Shortcuts(layout, groups, save)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Customize(shortcuts: Shortcuts, modifier: Modifier = Modifier, compact: Boolean = false,
  trigger: (@Composable (() -> Unit) -> Unit)? = null,
) {
  var editing by rememberSaveable { mutableStateOf(false) }
  val title = stringResource(R.string.home_customize)
  if (trigger != null) trigger { editing = true } else if (LocalAqua.current) {
    AquaTool(R.string.home_customize, { editing = true }) {
      Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
    }
  } else if (LocalXmb.current) {
    IconButton(onClick = { editing = true }, modifier = modifier.semantics { contentDescription = title }) {
      Symbol(R.drawable.xmb_custom, Modifier.size(31.dp))
    }
  } else if (LocalAero.current) {
    Organize(compact) { editing = true }
  } else if (LocalMetro.current) MetroButton(R.string.home_customize, { editing = true }) {
    Icon(Icons.Rounded.Edit, null)
  } else IconButton(onClick = { editing = true }, modifier = modifier) {
    Icon(Icons.Rounded.Edit, title)
  }
  if (!editing) return
  if (LocalConsole.current == Style.Vita) {
    val sounds = LocalSounds.current
    DisposableEffect(sounds) {
      sounds?.edit(true)
      onDispose { sounds?.edit(false) }
    }
  }
  val layout = shortcuts.layout
  val aqua = LocalAqua.current
  if (aqua) {
    val wii = if (LocalConsole.current == Style.Wii) SettingsStore.get(LocalContext.current) else null
    val positioned = wii?.channels?.collectAsStateWithLifecycle()?.value?.isNotEmpty() == true
    AquaWindow({ editing = false }, { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }, {
      AquaTool(R.string.home_reset, {
        wii?.channels(emptyList())
        shortcuts.save(HomeLayout())
      }, positioned || layout != HomeLayout()) {
        Icon(Icons.Rounded.Restore, null)
      }
      ActionButton({ editing = false }) { Text(stringResource(android.R.string.ok)) }
    }) { ShortcutList(shortcuts) }
    return
  }
  WindowSheet({ editing = false }) {
    if (LocalAero.current) AeroStrip {
      Text(title, Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
      AeroCommand(R.string.home_reset, { shortcuts.save(HomeLayout()) }, layout != HomeLayout()) {
        Icon(Icons.Rounded.Restore, null)
      }
      ActionButton({ editing = false }, Modifier.padding(end = 8.dp)) { Text(stringResource(android.R.string.ok)) }
    } else Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
      IconButton(onClick = { shortcuts.save(HomeLayout()) }, enabled = layout != HomeLayout(), modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.Restore, stringResource(R.string.home_reset))
      }
      IconButton(onClick = { editing = false }, modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.Check, stringResource(android.R.string.ok))
      }
    }
    ShortcutList(shortcuts)
  }
}

@Composable
private fun ShortcutList(shortcuts: Shortcuts) {
  val layout = shortcuts.layout
  val aqua = LocalAqua.current
  val list = rememberLazyListState()
  LaunchedEffect(layout.pins.size) {
    if (layout.pins.isNotEmpty()) list.scrollToItem(0)
  }
  LazyColumn(if (aqua) Modifier else Modifier.padding(12.dp), state = list,
    verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 4.dp)) {
    val groups = mapOf(R.string.home_pinned to shortcuts.pinned) + shortcuts.sections +
      (R.string.home_hidden to shortcuts.hidden)
    groups.forEach { (section, links) ->
      if (links.isEmpty()) return@forEach
      item(section) {
        Text(
          stringResource(section), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
          style = if (aqua) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
        )
      }
      itemsIndexed(links, key = { _, link -> link.key }) { index, link ->
        val key = link.key
        val pins = section == R.string.home_pinned
        val hidden = section == R.string.home_hidden
        androidx.compose.foundation.layout.BoxWithConstraints(
          Modifier.fillMaxWidth().animateItem().then(if (aqua) Modifier.background(stripe(index))
            else Modifier.crystal(RoundedCornerShape(18.dp))).padding(start = 12.dp),
        ) {
          @Composable fun androidx.compose.foundation.layout.RowScope.name() {
            if (aqua) AquaIcon(link.art(), Modifier.padding(end = 7.dp).size(28.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
              Text(link.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
              if (link.category == null) {
                Text(link.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              }
            }
          }
          @Composable fun controls() {
            if (!hidden) {
              if (links.size > 1) {
                IconButton(enabled = index > 0, onClick = { shortcuts.move(section, key, links[index - 1].key) }) {
                  Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.home_up, link.title))
                }
                IconButton(enabled = index < links.lastIndex, onClick = { shortcuts.move(section, key, links[index + 1].key) }) {
                  Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.home_down, link.title))
                }
              }
              IconButton(onClick = {
                shortcuts.save(layout.copy(pins = if (pins) layout.pins - key else layout.pins + key))
              }) {
                Icon(
                  if (pins) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                  stringResource(if (pins) R.string.home_unpin else R.string.home_pin, link.title),
                )
              }
            }
            IconButton(onClick = {
              val hiddenKeys = if (hidden) layout.hidden - key else layout.hidden + key
              shortcuts.save(layout.copy(pins = layout.pins - key, hidden = hiddenKeys))
            }) {
              Icon(
                if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                stringResource(if (hidden) R.string.home_show else R.string.home_hide, link.title),
              )
            }
          }
          if (!hidden && maxWidth < 390.dp && links.size > 1) {
            Column {
              Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) { name() }
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { controls() }
            }
          } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            name()
            controls()
          }
        }
      }
    }
  }
}
