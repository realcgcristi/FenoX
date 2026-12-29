package com.local.filemanager.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.CategoryStats
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.ui.theme.source
import java.io.File

@Composable
internal fun GlassHome(
  stats: HomeStats,
  hasAccess: Boolean,
  snackbarHostState: SnackbarHostState,
  onTileClick: (HomeCategory) -> Unit,
  onGrantAccess: () -> Unit,
  onRefresh: () -> Unit,
  refreshing: Boolean,
  onProviders: () -> Unit,
  onTrash: () -> Unit,
  onRemote: () -> Unit,
  onOpenSettings: () -> Unit,
  bookmarks: List<String>,
  onOpenBookmark: (String) -> Unit,
  onRemoveBookmark: (String) -> Unit,
  modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val backdrop = rememberGlass()
  val storage = stats.storage
  val ready = storage.totalBytes > 0L
  val loading = stringResource(if (refreshing) R.string.loading else R.string.unknown)
  fun size(category: CategoryStats) = if (refreshing && !ready) loading else formatSize(category.sizeBytes)

  BoxWithConstraints(modifier.fillMaxSize().background(colors.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val wide = maxWidth >= 700.dp
    val page = Modifier.widthIn(max = 1080.dp).fillMaxWidth().padding(horizontal = if (wide) 28.dp else 16.dp)
    Scaffold(
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
          Box(page.padding(top = 6.dp), contentAlignment = Alignment.CenterEnd) {
            Row(Modifier.glass(backdrop), verticalAlignment = Alignment.CenterVertically) {
              if (hasAccess) {
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                  if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                  else Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh))
                }
              }
              IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
              }
            }
          }
        }
      },
      bottomBar = {
        if (hasAccess) {
          Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            val width = 228.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
            Row(
              Modifier.widthIn(max = width).fillMaxWidth().glass(backdrop).padding(5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Action(
                R.string.cat_new_files, Icons.Outlined.History,
                stringResource(R.string.size_with_count, formatSize(stats.newFiles.sizeBytes), stats.newFiles.count),
              ) { onTileClick(HomeCategory.NewFiles) }
              VerticalDivider(Modifier.height(32.dp), thickness = Dp.Hairline, color = colors.outline)
              Action(R.string.trash, Icons.Outlined.Delete, onClick = onTrash)
            }
          }
        }
      },
    ) { padding ->
      Column(
        Modifier.fillMaxSize().source(backdrop).background(colors.surface)
          .verticalScroll(rememberScrollState()).padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Column(page.padding(top = 6.dp, bottom = 16.dp)) {
          Text(
            stringResource(R.string.app_name),
            Modifier.padding(start = 4.dp).semantics { heading() },
            style = if (wide) type.displayMedium else type.displaySmall,
          )
          val device = @Composable {
            if (hasAccess) {
              Group(R.string.glass_device, action = {
                TextButton(onClick = { onTileClick(HomeCategory.StorageAnalysis) }) {
                  Icon(Icons.Outlined.PieChart, null, Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.cat_storage_analysis), textAlign = TextAlign.End)
                }
              }) {
                Entry(
                  R.string.cat_internal_storage, Icons.Outlined.PhoneAndroid,
                  if (ready) stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)) else loading,
                  progress = if (ready) storage.usedBytes.toFloat() / storage.totalBytes else null,
                ) { onTileClick(HomeCategory.InternalStorage) }
                Line()
                Entry(R.string.cat_downloads, Icons.Outlined.Download, size(stats.downloads)) {
                  onTileClick(HomeCategory.Downloads)
                }
              }
            } else {
              Permission(onGrantAccess)
            }
          }
          val categories = @Composable {
            Group(R.string.categories) {
              Entry(R.string.cat_images, Icons.Outlined.PhotoLibrary, size(stats.images)) { onTileClick(HomeCategory.Images) }
              Line()
              Entry(R.string.cat_video, Icons.Outlined.VideoLibrary, size(stats.video)) { onTileClick(HomeCategory.Video) }
              Line()
              Entry(R.string.cat_audio, Icons.Outlined.MusicNote, size(stats.audio)) { onTileClick(HomeCategory.Audio) }
              Line()
              Entry(R.string.cat_documents, Icons.Outlined.Description, size(stats.documents)) { onTileClick(HomeCategory.Documents) }
              Line()
              Entry(R.string.cat_apps, Icons.Outlined.Apps, size(stats.apps)) { onTileClick(HomeCategory.Apps) }
            }
          }
          val saved = @Composable {
            if (hasAccess && bookmarks.isNotEmpty()) {
              Group(R.string.bookmarks) {
                bookmarks.forEachIndexed { index, path ->
                  if (index > 0) Line()
                  Bookmark(path, onOpenBookmark, onRemoveBookmark)
                }
              }
            }
          }
          val network = @Composable {
            Group(R.string.cat_network) {
              Entry(R.string.providers_title, Icons.Outlined.Cloud, onClick = onProviders)
              Line()
              Entry(R.string.cat_remote_storage, Icons.Outlined.Computer, "WebDAV · FTP(S)", onClick = onRemote)
            }
          }
          if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
              Column(Modifier.weight(1f)) {
                device()
                if (hasAccess) network()
              }
              Column(Modifier.weight(1f)) {
                if (hasAccess) categories() else network()
                saved()
              }
            }
          } else {
            device()
            if (hasAccess) categories()
            saved()
            network()
          }
        }
      }
    }
  }
}

@Composable
private fun Group(@StringRes title: Int, action: @Composable (() -> Unit)? = null, content: @Composable () -> Unit) {
  val heading = @Composable {
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
  }
  BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 12.dp, top = 14.dp)) {
    if (action != null && maxWidth.value / LocalDensity.current.fontScale < 280) {
      Column {
        heading()
        action()
      }
    } else {
      Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        heading()
        action?.invoke()
      }
    }
  }
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
    content()
  }
}

@Composable
private fun Line() {
  HorizontalDivider(
    Modifier.padding(start = 56.dp, end = 16.dp),
    thickness = Dp.Hairline,
    color = MaterialTheme.colorScheme.outlineVariant,
  )
}

@Composable
private fun Entry(
  @StringRes label: Int,
  icon: ImageVector,
  detail: String = "",
  progress: Float? = null,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
      .heightIn(min = 54.dp).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, Modifier.size(24.dp))
    Spacer(Modifier.width(16.dp))
    BoxWithConstraints(Modifier.weight(1f)) {
      val stacked = maxWidth.value / LocalDensity.current.fontScale < 214
      val name = @Composable { Text(stringResource(label), style = type.bodyLarge) }
      val info = @Composable {
        if (detail.isNotEmpty()) {
          Text(detail, color = colors.onSurfaceVariant, style = type.bodyMedium.copy(fontFeatureSettings = "tnum"))
        }
      }
      Column {
        if (stacked) {
          name()
          info()
        } else {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 8.dp)) { name() }
            info()
          }
        }
        if (progress != null) {
          Spacer(Modifier.height(9.dp))
          LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = colors.onSurface,
            trackColor = colors.surfaceContainerHighest,
            gapSize = 0.dp,
            drawStopIndicator = {},
          )
        }
      }
    }
    ChevronRightGlyph(Modifier.padding(start = 8.dp).size(20.dp), colors.outline)
  }
}

@Composable
private fun Bookmark(path: String, open: (String) -> Unit, remove: (String) -> Unit) {
  Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).clickable(role = Role.Button) { open(path) }.padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Icon(Icons.Outlined.Folder, null, Modifier.size(24.dp))
      Column {
        Text(File(path).name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Text(
          path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        )
      }
    }
    IconButton(onClick = { remove(path) }) {
      Icon(Icons.Outlined.Bookmark, stringResource(R.string.action_remove_bookmark))
    }
  }
}

@Composable
private fun RowScope.Action(@StringRes label: Int, icon: ImageVector, info: String? = null, onClick: () -> Unit) {
  Column(
    Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick)
      .semantics { if (info != null) stateDescription = info }
      .heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 5.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(icon, null, Modifier.size(24.dp))
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
  }
}

@Composable
private fun Permission(grant: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(
    Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(24.dp)).background(colors.surfaceContainer)
      .padding(22.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(38.dp))
    Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    Button(onClick = grant, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
      Text(stringResource(R.string.permission_grant))
    }
  }
}
