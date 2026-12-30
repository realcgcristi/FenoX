package com.local.filemanager.ui.home

import android.content.ContentUris
import android.provider.MediaStore
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun recent(enabled: Boolean, refreshing: Boolean): ImageBitmap? {
  val context = LocalContext.current
  val photo by produceState<ImageBitmap?>(null, enabled, refreshing) {
    if (!enabled) value = null
    if (!enabled || refreshing) return@produceState
    val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val item = withContext(Dispatchers.IO) {
      runCatching {
        val fields = arrayOf("_id", "date_modified")
        context.contentResolver.query(uri, fields, "_size > 0 AND _data NOT LIKE ?", arrayOf("%/.%"), "date_modified DESC")
          ?.use { rows ->
            if (!rows.moveToFirst()) null else ContentUris.withAppendedId(uri, rows.getLong(0)) to rows.getLong(1)
          }
      }.getOrNull()
    }
    value = item?.let { (id, modified) ->
      ThumbnailLoader.load(context, id.toString(), 832, "start:$id:$modified", cover = Cover.Image)
    }
  }
  return photo.takeIf { enabled }
}

private fun HomeStats.number(category: HomeCategory?) = when (category) {
  HomeCategory.Images -> images.count
  HomeCategory.Audio -> audio.count
  HomeCategory.Video -> video.count
  HomeCategory.Documents -> documents.count
  HomeCategory.Apps -> apps.count
  HomeCategory.Downloads -> downloads.count
  HomeCategory.NewFiles -> newFiles.count
  else -> 0
}

@Composable
private fun Tile(link: HomeLink, stats: HomeStats, modifier: Modifier, small: Boolean = false, photo: ImageBitmap? = null) {
  val label = listOf(link.title, link.detail).filter(String::isNotBlank).joinToString(", ")
  val colors = MaterialTheme.colorScheme
  val number = stats.number(link.category)
  val storage = link.category == HomeCategory.InternalStorage
  val analysis = link.category == HomeCategory.StorageAnalysis && stats.storage.totalBytes > 0L
  BoxWithConstraints(
    modifier.tilt(link.open).background(colors.primaryContainer).clearAndSetSemantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    val scale = (maxHeight.value / 158f).coerceIn(.65f, 1.2f)
    val constrained = maxWidth.value / LocalDensity.current.fontScale < 123f
    if (photo != null) {
      Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.48f to Color.Transparent, 1f to Color.Black.copy(.82f))))
    } else if (small) {
      Icon(link.icon, null, Modifier.fillMaxSize(.61f), Color.White)
    } else if (analysis) {
      Text(
        "${stats.storage.usedPercent}%", Modifier.padding(bottom = 16.dp), color = Color.White,
        style = MaterialTheme.typography.displaySmall, fontSize = (42 * scale).sp, maxLines = 1,
      )
    } else {
      Column(
        Modifier.padding(start = 6.dp, end = 6.dp, bottom = if (constrained) 32.dp else 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
          Icon(link.icon, null, Modifier.size(((if (storage) 64 else 66) * scale).dp), Color.White)
          if (number in 1..999 && !constrained) {
            Text(number.toString(), color = Color.White, style = MaterialTheme.typography.headlineLarge,
              fontSize = ((if (number > 99) 29 else 37) * scale).sp, maxLines = 1)
          }
        }
        if (storage && !constrained && link.detail.isNotEmpty()) {
          Text(link.detail, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        }
      }
    }
    if (!small) Text(
      link.title, Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
      style = MaterialTheme.typography.labelLarge, maxLines = 2, color = Color.White, overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun Tiles(links: Shortcuts, stats: HomeStats, open: () -> Unit, show: Boolean, refreshing: Boolean) {
  val items = links.categories
  val storage = stats.storage
  val detail = if (storage.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)) else ""
  val phone = HomeLink(HomeCategory.InternalStorage, stringResource(R.string.cat_internal_storage), Icons.Outlined.Folder, detail, open = open)
  val cover = recent(show && items.any { it.category == HomeCategory.Images }, refreshing)
  val linksInOrder = listOf(phone) + links.pinned + items
  val slots = mutableListOf<List<HomeLink>>()
  val groups = mutableListOf<List<List<HomeLink>>>()
  fun flush() {
    if (slots.isNotEmpty()) {
      groups += slots.toList()
      slots.clear()
    }
  }
  fun add(tiles: List<HomeLink>) {
    slots += tiles
    if (slots.size == 2) flush()
  }
  for (link in linksInOrder) {
    if (link.category == HomeCategory.Images && show) {
      flush()
      groups += listOf(listOf(link))
    } else if (link in items.drop(1) && link.category != HomeCategory.Images) {
      val previous = slots.lastOrNull()
      if (previous != null && previous.size < 4 && previous.all { it in items.drop(1) && it.category != HomeCategory.Images }) {
        slots[slots.lastIndex] = previous + link
      } else slots.add(listOf(link))
    } else add(listOf(link))
    if (slots.size >= 2 && slots.last().size == 4) flush()
  }
  flush()
  links.analysis?.let { add(listOf(it)) }
  if (links.actions.isNotEmpty()) add(links.actions)
  flush()
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val gap = (maxWidth / 36).coerceIn(6.dp, 11.dp)
    val half = (maxWidth - gap) / 2
    val space = Arrangement.spacedBy(gap)
    Column(verticalArrangement = space) {
      for ((index, group) in groups.withIndex()) {
        val wide = group.size == 1
        val compact = wide && group.first().size > 1
        Row(Modifier.turn(index).fillMaxWidth().height(if (compact) (half - gap) / 2 else half), horizontalArrangement = space) {
          for (slot in group) {
            if (slot.size == 1) {
              val entry = slot.first()
              Tile(entry, stats, Modifier.weight(1f).fillMaxHeight(),
                photo = cover.takeIf { entry.category == HomeCategory.Images })
            } else {
              Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = space) {
                for (line in slot.chunked(if (compact) 4 else 2)) {
                  Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = space) {
                    for (entry in line) Tile(entry, stats, Modifier.weight(1f).fillMaxHeight(), small = true)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Place(link: HomeLink, remove: (() -> Unit)? = null) {
  Row(Modifier.turn(3).fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).tilt(link.open), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(link.icon, null, Modifier.size(36.dp), Color.White)
      }
      Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(link.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (link.detail.isNotEmpty()) Text(link.detail, style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      }
    }
    if (remove != null) IconButton(onClick = remove) {
      Icon(Icons.Rounded.Bookmark, stringResource(R.string.action_remove_bookmark))
    }
  }
}

@Composable
internal fun Start(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  storage: () -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  bookmark: (String) -> Unit,
  remove: (String) -> Unit,
  modifier: Modifier,
) {
  val cover by SettingsStore.get(LocalContext.current).cover.collectAsStateWithLifecycle()
  Scaffold(
    modifier = modifier,
    snackbarHost = { SnackbarHost(snackbar) },
    bottomBar = {
      MetroBar {
        if (access) {
          MetroButton(R.string.storage_search, search) { Icon(Icons.Rounded.Search, null) }
          Customize(links)
          MetroButton(R.string.refresh, refresh, enabled = !refreshing) { Icon(Icons.Rounded.Refresh, null) }
        }
        MetroButton(R.string.settings, settings) { Icon(Icons.Rounded.Settings, null) }
      }
    },
  ) { padding ->
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
      val fold = LocalFold.current?.takeIf { it.vertical }
      val wide = maxWidth >= 650.dp || fold != null
      val inset = (maxWidth / 20).coerceIn(12.dp, 24.dp)
      val content = @Composable {
        if (!access) {
          Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineMedium)
          Text(stringResource(R.string.permission_body), Modifier.padding(vertical = 14.dp))
          ActionButton(grant, Modifier.fillMaxWidth()) { Text(stringResource(R.string.permission_grant)) }
          Spacer(Modifier.height(20.dp))
        }
        Tiles(links, stats, storage, access && cover, refreshing)
      }
      val places = @Composable {
        if (access) drives()
        links.folders.forEach { Place(it) }
        links.bookmarks.forEach { path ->
          Place(HomeLink(null, File(path).name, Icons.Outlined.Folder, path) { bookmark(path) }) { remove(path) }
        }
        links.network.forEach { Place(it) }
      }
      val margins = Modifier.padding(start = inset, end = inset, top = 26.dp, bottom = 22.dp)
      if (wide) {
        Row(Modifier.widthIn(max = 1000.dp).fillMaxSize()) {
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(margins)) { content() }
          if (fold != null) Spacer(Modifier.width(fold.gap))
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(margins)) { places() }
        }
      } else {
        Column(Modifier.widthIn(max = 490.dp).fillMaxSize().verticalScroll(rememberScrollState()).then(margins)) {
          content()
          places()
        }
      }
      if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
    }
  }
}
