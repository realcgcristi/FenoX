package com.local.filemanager.ui.home

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.random.Random

private fun Modifier.galaxy() = drawWithCache {
  val w = size.width
  val h = size.height
  val field = Brush.radialGradient(listOf(Color(0xFFDE9CE8), Color(0xFF953C99),
    Color(0xFF4F286A), Color(0xFF221535), Color(0xFF080B1D)), Offset(.25f * w, .71f * h), .86f * size.maxDimension)
  val haze = Brush.linearGradient(listOf(Color.Transparent, Color(0x669CA3FF), Color.Transparent),
    Offset(w * .47f, h * .65f), Offset(w * .74f, h * .84f))
  val random = Random(26)
  val stars = List(3) { i -> List(110 * (3 - i)) { Offset(random.nextFloat() * w, random.nextFloat() * h) } }
  onDrawBehind {
    drawRect(field)
    drawRect(haze)
    stars.forEachIndexed { i, points ->
      drawPoints(points, PointMode.Points, Color.White.copy(.34f + i * .2f),
        (.45f + .27f * i) * density, StrokeCap.Round)
    }
  }
}

internal fun HomeLink.art() = when (category) {
  HomeCategory.InternalStorage -> "drive"
  HomeCategory.StorageAnalysis -> "storage"
  HomeCategory.Downloads -> "downloads"
  HomeCategory.Images -> "pictures"
  HomeCategory.Audio -> "music"
  HomeCategory.Video -> "movies"
  HomeCategory.Documents -> "documents"
  HomeCategory.Apps -> "applications"
  HomeCategory.NewFiles -> "new"
  HomeCategory.Opened -> "recent"
  HomeCategory.Tags -> "tags"
  HomeCategory.Trash -> "trash"
  HomeCategory.Providers -> "network"
  HomeCategory.Remote -> "remote"
  null -> if (key.startsWith('/')) "folder" else "smart"
}

@Composable
private fun Shelf(title: Int, links: List<HomeLink>, columns: Int = 1, remove: ((String) -> Unit)? = null) {
  if (links.isEmpty()) return
  val palette = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  Text(stringResource(title), Modifier.fillMaxWidth().background(palette.surfaceVariant)
    .padding(horizontal = 12.dp, vertical = 4.dp).semantics { heading() },
    style = type.labelSmall, color = palette.onSurfaceVariant)
  if (columns > 1) {
    for (row in links.chunked(columns)) {
      Row(Modifier.fillMaxWidth()) {
        for (link in row) {
          Column(Modifier.weight(1f).clickable(onClick = link.open).padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            AquaIcon(link.art(), Modifier.size(60.dp))
            Text(link.title, style = type.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center)
            if (link.detail.isNotBlank()) Text(link.detail, style = type.bodySmall,
              color = palette.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
        if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
      }
    }
  } else {
    links.forEachIndexed { index, link ->
      val background = if (index % 2 == 0) Color.Transparent else palette.primary.copy(.055f)
      Row(Modifier.fillMaxWidth().background(background).clickable(onClick = link.open)
        .heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AquaIcon(link.art(), Modifier.size(32.dp))
        Column(Modifier.weight(1f).padding(horizontal = 9.dp, vertical = 4.dp)) {
          Text(link.title, style = type.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
          if (link.detail.isNotBlank()) Text(link.detail, style = type.bodySmall, color = palette.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (remove != null && link.category == null && link.key.startsWith('/')) {
          IconButton({ remove(link.key) }) {
            Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.action_remove_bookmark))
          }
        }
      }
    }
  }
}

@Composable
internal fun AquaMeter(used: Long, total: Long, modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(8.dp)
  val fraction = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
  Box(modifier.fillMaxWidth().height(10.dp).clip(shape).progressSemantics(fraction)
    .background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, Color.Black.copy(.35f), shape)) {
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(aquaBlue))
  }
}

@Composable
private fun Disk(stats: HomeStats, shortcuts: Shortcuts, open: (HomeCategory) -> Unit) {
  val disk = stats.storage
  val palette = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().clickable { open(HomeCategory.InternalStorage) }
    .padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
    AquaIcon("drive", Modifier.size(56.dp))
    Column(Modifier.padding(horizontal = 10.dp).weight(1f)) {
      Text(stringResource(R.string.cat_internal_storage), style = MaterialTheme.typography.titleMedium)
      if (disk.totalBytes > 0) {
        AquaMeter(disk.usedBytes, disk.totalBytes, Modifier.padding(vertical = 5.dp))
        Text(stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)),
          style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
      }
    }
    shortcuts.analysis?.let { link ->
      IconButton(link.open) {
        AquaIcon("storage", Modifier.size(34.dp).semantics { contentDescription = link.title })
      }
    }
  }
}

@Composable
private fun RowScope.Launcher(art: String, label: Int, launch: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val motion = LocalMotion.current
  val lift by animateFloatAsState(if (down) 1f else 0f, if (motion) spring(.48f, 650f) else snap(), label = "lift")
  val name = stringResource(label)
  Box(Modifier.weight(1f).height(66.dp).semantics { contentDescription = name }
    .clickable(source, null, role = Role.Button, onClick = launch), contentAlignment = Alignment.TopCenter) {
    AquaIcon(art, Modifier.size(48.dp).graphicsLayer {
      translationY = -7.dp.toPx() * lift
      scaleX = 1f + lift * .1f
      scaleY = scaleX
    })
    Box(Modifier.align(Alignment.BottomCenter).height(17.dp).fillMaxWidth().clipToBounds(),
      contentAlignment = Alignment.TopCenter) {
      AquaIcon(art, Modifier.wrapContentHeight(Alignment.Top, unbounded = true).size(48.dp).graphicsLayer {
        scaleY = -1f
        alpha = .23f - .16f * lift
      })
    }
    if (art == "drive") Canvas(Modifier.align(Alignment.BottomCenter).size(13.dp)) {
      drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF98D6FF), Color.Transparent)))
    }
  }
}

@Composable
private fun Dock(open: (HomeCategory) -> Unit, settings: () -> Unit, stack: () -> Unit) {
  Row(Modifier.widthIn(max = 442.dp).fillMaxWidth().drawWithCache {
    val h = size.height
    val w = size.width
    val base = Path().apply {
      moveTo(0f, h - 4.dp.toPx())
      lineTo(18.dp.toPx(), h * .5f)
      lineTo(w - 18.dp.toPx(), h * .5f)
      lineTo(w, h - 4.dp.toPx())
      close()
    }
    val glass = Brush.verticalGradient(listOf(Color(0x65BAC9D8), Color(0xA6FBF7FD)), h * .5f, h)
    onDrawBehind {
      drawPath(base, glass)
      drawPath(base, Color.White.copy(.65f), style = Stroke(1.dp.toPx()))
      drawRect(Color(0xFF9293A0), Offset(0f, h - 3.dp.toPx()), Size(w, 2.dp.toPx()))
    }
  }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Launcher("drive", R.string.cat_internal_storage) { open(HomeCategory.InternalStorage) }
    Launcher("image", R.string.cat_images) { open(HomeCategory.Images) }
    Launcher("disc", R.string.cat_audio) { open(HomeCategory.Audio) }
    Launcher("settings", R.string.settings, settings)
    Spacer(Modifier.width(1.dp).height(36.dp).background(Color.White.copy(.62f)))
    Launcher("downloads", R.string.cat_downloads, stack)
    Launcher("trash", R.string.trash) { open(HomeCategory.Trash) }
  }
}

@Composable
private fun Stack(open: () -> Unit, dismiss: () -> Unit, launch: (FileEntry, List<FileEntry>) -> Unit) {
  val context = LocalContext.current
  val recent by produceState<List<FileEntry>?>(null) {
    value = withContext(Dispatchers.IO) {
      val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
      try {
        FileRepository(context).listDirectory(downloads.path).asSequence()
          .filterNot { it.isDirectory }.sortedByDescending { it.lastModified }.take(5).toList()
      } catch (_: IOException) {
        emptyList()
      } catch (_: SecurityException) {
        emptyList()
      }
    }
  }
  var preview by remember { mutableStateOf<String?>(null) }
  BackHandler(enabled = preview == null, onBack = dismiss)
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.matchParentSize().background(Color.Black.copy(.35f))
      .clickable(remember { MutableInteractionSource() }, null, onClick = dismiss))
    Column(Modifier.widthIn(max = 442.dp).fillMaxWidth().padding(end = 58.dp, bottom = 8.dp)
      .verticalScroll(rememberScrollState(), reverseScrolling = true), horizontalAlignment = Alignment.End) {
      val files = recent.orEmpty()
      if (recent == null) {
        CircularProgressIndicator(Modifier.padding(12.dp).size(28.dp), color = Color.White)
      }
      for ((index, item) in files.asReversed().withIndex()) {
        val step = files.size - index
        Row(Modifier.padding(end = (step * step).dp).clickable { preview = item.path },
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
          Text(item.name, Modifier.weight(1f, fill = false).background(Color.Black.copy(.83f),
            RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
            color = Color.White, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
          Thumbnail(item, Modifier.padding(5.dp).size(48.dp).rotate(-step * 2.8f))
        }
      }
      Row(Modifier.clickable(onClick = open).heightIn(min = 52.dp)
        .background(Color.Black.copy(.86f), RoundedCornerShape(25.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.cat_downloads), style = MaterialTheme.typography.labelLarge, color = Color.White)
        AquaIcon("downloads", Modifier.padding(start = 8.dp).size(38.dp))
      }
    }
  }
  preview?.let { path ->
    QuickLook(recent.orEmpty(), path, { preview = null }, { entry ->
      dismiss()
      launch(entry, recent.orEmpty())
    })
  }
}

@Composable
internal fun Desktop(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  open: (HomeCategory) -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  var grid by rememberSaveable { mutableStateOf(true) }
  var fan by remember { mutableStateOf(false) }
  val motion = LocalMotion.current
  val palette = MaterialTheme.colorScheme
  val window = RoundedCornerShape(8.dp)
  val bg = if (palette.surface == Color.Black) Modifier.background(Color.Black) else Modifier.galaxy()
  Box(modifier.fillMaxSize().background(palette.surfaceVariant).windowInsetsPadding(WindowInsets.safeDrawing).then(bg), contentAlignment = Alignment.BottomCenter) {
    Column(Modifier.widthIn(max = 1140.dp).fillMaxSize().padding(horizontal = 7.dp, vertical = 5.dp),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Column(Modifier.fillMaxWidth().weight(1f).shadow(10.dp, window).background(palette.surface)) {
        AquaTitle(stringResource(R.string.app_name))
        AquaBar {
          Spacer(Modifier.width(6.dp))
          AquaTool(R.string.refresh, refresh, enabled = access && !refreshing) {
            Icon(Icons.Rounded.Refresh, null, Modifier.size(20.dp))
          }
          AquaTool(R.string.grid_view, { grid = true }, selected = grid) {
            Icon(Icons.Rounded.GridView, null, Modifier.size(19.dp))
          }
          AquaTool(R.string.list_view, { grid = false }, selected = !grid) {
            Icon(Icons.AutoMirrored.Rounded.ViewList, null, Modifier.size(21.dp))
          }
          Customize(links)
          val capsule = RoundedCornerShape(18.dp)
          Row(Modifier.weight(1f).padding(end = 9.dp).clickable(onClick = search).padding(vertical = 8.dp)
            .background(palette.surface, capsule).border(1.dp, palette.outline, capsule)
            .heightIn(min = 32.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = palette.onSurfaceVariant)
            Text(stringResource(R.string.storage_search), Modifier.padding(start = 5.dp), color = palette.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
          val fold = LocalFold.current?.takeIf { it.vertical }
          val wide = maxWidth >= 630.dp || fold != null
          val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
          val width = if (wide) maxWidth * (if (fold != null) .5f else .62f) else maxWidth
          val columns = if (grid) (width.value / (100f * scale)).toInt().coerceIn(2, 6) else 1
          val devices = @Composable {
            if (!access) {
              Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyMedium)
                ActionButton(grant) { Text(stringResource(R.string.permission_grant)) }
              }
            } else {
              Disk(stats, links, open)
              drives()
            }
            Shelf(R.string.home_pinned, links.pinned, remove = remove)
          }
          val places = @Composable {
            Shelf(R.string.smart_folders, links.folders)
            Shelf(R.string.bookmarks, links.sections.getValue(R.string.bookmarks), remove = remove)
            Shelf(R.string.cat_network, links.network)
          }
          val folders = @Composable {
            Shelf(R.string.categories, links.categories, columns)
            Shelf(R.string.home_actions, links.actions, columns)
          }
          if (wide) {
            Row(Modifier.fillMaxSize()) {
              Column(Modifier.weight(if (fold == null) .38f else .5f).fillMaxHeight()
                .background(palette.surfaceVariant.copy(.55f)).verticalScroll(rememberScrollState())) {
                devices()
                places()
              }
              if (fold == null) VerticalDivider() else Spacer(Modifier.width(fold.gap))
              Column(Modifier.weight(if (fold == null) .62f else .5f).verticalScroll(rememberScrollState())) { folders() }
            }
          } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
              devices()
              folders()
              places()
            }
          }
        }
      }
      Spacer(Modifier.height(12.dp))
      Dock({ fan = false; open(it) }, { fan = false; settings() }) {
        if (access && launch != null) fan = !fan else open(HomeCategory.Downloads)
      }
    }
    if (launch != null) AnimatedVisibility(fan && access, Modifier.fillMaxSize().padding(bottom = 71.dp),
      enter = if (motion) expandVertically(expandFrom = Alignment.Bottom) + fadeIn() else fadeIn(snap()),
      exit = if (motion) shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut() else fadeOut(snap())) {
      Stack({ fan = false; open(HomeCategory.Downloads) }, { fan = false }, launch)
    }
    SnackbarHost(snackbar, Modifier.padding(bottom = 73.dp))
  }
}
