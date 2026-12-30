package com.local.filemanager.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import com.local.filemanager.ui.icons.Icon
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
import androidx.compose.ui.graphics.Color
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
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.ui.theme.source
import java.io.File

@Composable
internal fun GlassHome(
  drives: @Composable () -> Unit,
  stats: HomeStats,
  hasAccess: Boolean,
  snackbarHostState: SnackbarHostState,
  onTileClick: (HomeCategory) -> Unit,
  onGrantAccess: () -> Unit,
  onRefresh: () -> Unit,
  onSearch: () -> Unit,
  refreshing: Boolean,
  links: Shortcuts,
  onOpenSettings: () -> Unit,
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
  val downloads = links.categories.firstOrNull()?.takeIf { it.category == HomeCategory.Downloads }
  val items = if (downloads == null) links.categories else links.categories.drop(1)

  BoxWithConstraints(modifier.fillMaxSize().background(colors.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val fold = com.local.filemanager.ui.theme.LocalFold.current?.takeIf { it.vertical }
    val wide = (fold != null || maxWidth >= 700.dp || maxWidth >= 620.dp && maxHeight < 500.dp) && (!hasAccess || items.isNotEmpty() || links.bookmarks.isNotEmpty())
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val split = maxHeight >= 450.dp && (maxWidth.value - 32) / scale < 72 * links.actions.size
    val page = Modifier.widthIn(max = 1080.dp).fillMaxWidth().padding(horizontal = if (wide) 28.dp else 16.dp)
    Scaffold(
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
          Box(page.padding(top = 6.dp), contentAlignment = Alignment.CenterEnd) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (hasAccess) {
                IconButton(onClick = onSearch, modifier = Modifier.glass(backdrop)) {
                  Icon(Icons.Outlined.Search, stringResource(R.string.storage_search))
                }
                Customize(links, Modifier.glass(backdrop))
                IconButton(onClick = onRefresh, modifier = Modifier.glass(backdrop), enabled = !refreshing) {
                  if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                  else Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh))
                }
              }
              IconButton(onClick = onOpenSettings, modifier = Modifier.glass(backdrop)) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
              }
            }
          }
        }
      },
      bottomBar = {
        if (hasAccess && links.actions.isNotEmpty()) {
          Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            val width = 122.dp * links.actions.size * scale.coerceAtMost(1.5f)
            val columns = if (split) 2 else links.actions.size
            Column(Modifier.widthIn(max = width), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              links.actions.chunked(columns).forEach { group ->
                Row(
                  Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  val action = Modifier.weight(1f).fillMaxHeight()
                  group.forEach { link -> Action(link, action.glass(backdrop)) }
                }
              }
            }
          }
        }
      },
    ) { padding ->
      Column(
        Modifier.fillMaxSize().source(backdrop).ground()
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
              val analysis = links.analysis
              Group(R.string.glass_device, action = {
                if (analysis != null) TextButton(onClick = analysis.open, modifier = Modifier.crystal()) {
                  Icon(analysis.icon, null, Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(analysis.title, textAlign = TextAlign.End)
                }
              }) {
                Entry(
                  stringResource(R.string.cat_internal_storage), Icons.Outlined.PhoneAndroid,
                  if (ready) stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)) else loading,
                  primary = true, progress = if (ready) storage.usedBytes.toFloat() / storage.totalBytes else null,
                ) { onTileClick(HomeCategory.InternalStorage) }
                if (downloads != null) {
                  Line()
                  Entry(downloads.title, downloads.icon, downloads.detail, primary = true, onClick = downloads.open)
                }
              }
              drives()
              Entries(R.string.home_pinned, links.pinned)
              Entries(R.string.smart_folders, links.folders)
            } else {
              Permission(onGrantAccess)
            }
          }
          val categories = @Composable {
            if (items.isNotEmpty()) Group(R.string.categories) {
              BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = if (maxWidth.value / LocalDensity.current.fontScale >= 312) minOf(3, items.size) else 0
                Column {
                  if (count > 1) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                      items.take(count).forEachIndexed { index, link ->
                        if (index > 0) VerticalDivider(Modifier.height(52.dp), Dp.Hairline, colors.outlineVariant)
                        Media(link)
                      }
                    }
                    if (count < items.size) HorizontalDivider(Modifier.padding(horizontal = 16.dp), Dp.Hairline, colors.outlineVariant)
                  }
                  Rows(if (count > 1) items.drop(count) else items)
                }
              }
            }
          }
          val saved = @Composable {
            if (hasAccess && links.bookmarks.isNotEmpty()) {
              Group(R.string.bookmarks) {
                links.bookmarks.forEachIndexed { index, path ->
                  if (index > 0) Line()
                  Bookmark(path, onOpenBookmark, onRemoveBookmark)
                }
              }
            }
          }
          val network = @Composable { Entries(R.string.cat_network, links.network) }
          if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(fold?.gap?.coerceAtLeast(24.dp) ?: 24.dp)) {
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
  BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 6.dp)) {
    if (action != null && maxWidth.value / LocalDensity.current.fontScale < 280) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        heading()
        action()
      }
    } else {
      Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        heading()
        action?.invoke()
      }
    }
  }
  Column(Modifier.fillMaxWidth().crystal(RoundedCornerShape(26.dp))) {
    content()
  }
}

@Composable
private fun Entries(@StringRes title: Int, links: List<HomeLink>) {
  if (links.isNotEmpty()) Group(title) { Rows(links) }
}

@Composable
private fun Rows(links: List<HomeLink>) {
  links.forEachIndexed { index, link ->
    if (index > 0) Line()
    Entry(link.title, link.icon, link.detail, onClick = link.open)
  }
}

@Composable
private fun RowScope.Media(link: HomeLink) {
  val type = MaterialTheme.typography
  Column(
    Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = link.open)
      .padding(horizontal = 4.dp, vertical = 13.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(link.icon, null, Modifier.size(28.dp))
    Spacer(Modifier.height(6.dp))
    Text(link.title, style = type.titleSmall, textAlign = TextAlign.Center)
    Text(
      link.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
      style = type.bodySmall.copy(fontFeatureSettings = "tnum"),
    )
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
  label: String,
  icon: ImageVector,
  detail: String = "",
  primary: Boolean = false,
  progress: Float? = null,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
      .heightIn(min = 50.dp).padding(start = 11.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (primary) {
      Icon(icon, null, Modifier.size(34.dp).crystal(RoundedCornerShape(11.dp), selected = true).padding(6.dp), colors.onPrimary)
    } else {
      Icon(icon, null, Modifier.padding(5.dp).size(24.dp))
    }
    Spacer(Modifier.width(11.dp))
    BoxWithConstraints(Modifier.weight(1f)) {
      val stacked = maxWidth.value / LocalDensity.current.fontScale < 214 || detail.startsWith('/')
      val name = @Composable { Text(label, style = if (primary) type.titleMedium else type.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
      val info = @Composable {
        if (detail.isNotEmpty()) {
          Text(detail, color = colors.onSurfaceVariant, style = type.bodyMedium.copy(fontFeatureSettings = "tnum"),
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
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
    IconButton(onClick = { remove(path) }, modifier = Modifier.crystal()) {
      Icon(Icons.Outlined.Bookmark, stringResource(R.string.action_remove_bookmark))
    }
  }
}

@Composable
private fun Action(link: HomeLink, modifier: Modifier) {
  Column(
    modifier.clickable(role = Role.Button, onClick = link.open)
      .semantics { if (link.detail.isNotEmpty()) stateDescription = link.detail }
      .heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 9.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(link.icon, null, Modifier.size(24.dp))
    Text(link.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
      maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Permission(grant: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(
    Modifier.fillMaxWidth().padding(top = 18.dp).crystal(RoundedCornerShape(26.dp)).padding(22.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(38.dp))
    Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    Button(
      onClick = grant,
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).crystal(selected = true),
      colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onPrimary),
    ) {
      Text(stringResource(R.string.permission_grant))
    }
  }
}
