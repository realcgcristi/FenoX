package com.local.filemanager.ui.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.theme.TonalTool as FilledTonalIconButton
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.ui.analysis.StoragePage
import com.local.filemanager.ui.settings.upgrade
import com.local.filemanager.ui.settings.UpdateNotice
import com.local.filemanager.data.CategoryStats
import com.local.filemanager.data.HomeLayout
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.Style
import com.local.filemanager.data.MediaKind
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.AppsIcon
import com.local.filemanager.ui.icons.AudioIcon
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.CloudIcon
import com.local.filemanager.ui.icons.RemoteStorageIcon
import com.local.filemanager.ui.icons.DocumentsIcon
import com.local.filemanager.ui.icons.DownloadIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.ImagesIcon
import com.local.filemanager.ui.icons.NewFilesIcon
import com.local.filemanager.ui.browser.LocalOpened
import com.local.filemanager.ui.browser.LocalTags
import androidx.compose.material.icons.rounded.History
import com.local.filemanager.ui.icons.StorageAnalysisIcon
import com.local.filemanager.ui.icons.StorageIcon
import com.local.filemanager.ui.icons.VideoIcon
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.Matrix
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import java.io.File

enum class HomeCategory {
  InternalStorage,
  Downloads,
  StorageAnalysis,
  Images,
  Audio,
  Video,
  Documents,
  Apps,
  NewFiles, Opened,
  Trash,
  Providers,
  Remote,
  Tags,
}

@StringRes
internal fun labelRes(category: HomeCategory): Int = when (category) {
  HomeCategory.InternalStorage -> R.string.cat_internal_storage
  HomeCategory.Downloads -> R.string.cat_downloads
  HomeCategory.StorageAnalysis -> R.string.cat_storage_analysis
  HomeCategory.Images -> R.string.cat_images
  HomeCategory.Audio -> R.string.cat_audio
  HomeCategory.Video -> R.string.cat_video
  HomeCategory.Documents -> R.string.cat_documents
  HomeCategory.Apps -> R.string.cat_apps
  HomeCategory.NewFiles -> R.string.cat_new_files
  HomeCategory.Opened -> R.string.recent_opened
  HomeCategory.Tags -> R.string.tags
  HomeCategory.Trash -> R.string.trash
  HomeCategory.Providers -> R.string.providers_title
  HomeCategory.Remote -> R.string.cat_remote_storage
}

@Composable
fun HomeScreen(
  onOpenFolder: (String?) -> Unit,
  onOpenAnalysis: (StoragePage) -> Unit,
  onSearch: () -> Unit,
  onDocuments: () -> Unit,
  onOpenMedia: (MediaKind) -> Unit,
  onOpenSettings: () -> Unit,
  onProviders: (String?) -> Unit,
  onRemote: () -> Unit,
  onLibrary: (Boolean) -> Unit,
  onTrash: () -> Unit,
  viewModel: HomeViewModel,
  onOpenFile: (FileEntry, List<FileEntry>) -> Unit,
  active: Boolean = true,
  bookmarks: List<String> = emptyList(),
  onOpenBookmark: (String) -> Unit = {},
  onRemoveBookmark: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val prefs = remember(context) { SettingsStore.get(context) }
  val recent = LocalOpened.current
  val collections = LocalTags.current
  val layout by prefs.home.collectAsStateWithLifecycle()
  val stats by viewModel.stats.collectAsStateWithLifecycle()
  val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
  val hasAccess by viewModel.hasAccess.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val upgrading = upgrade(hasAccess && active)
  UpdateNotice(hasAccess && active && !upgrading, snackbarHostState)

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

  val legacyPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestMultiplePermissions()
  ) { viewModel.refresh() }

  fun requestAccess() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      try {
        context.startActivity(
          Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
          )
        )
      } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
      }
    } else {
      legacyPermissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
    }
  }

  HomeContent(
    drives = { Drives(onProviders) },
    openDrive = onProviders,
    analysis = { if (hasAccess) onOpenAnalysis(it) else requestAccess() },
    onOpenFile = onOpenFile,
    stats = stats,
    refreshing = refreshing,
    layout = layout,
    onLayout = prefs::home,
    hasAccess = hasAccess,
    snackbarHostState = snackbarHostState,
    bookmarks = bookmarks,
    onOpenBookmark = onOpenBookmark,
    onRemoveBookmark = onRemoveBookmark,
    modifier = modifier,
    onRefresh = { viewModel.refresh() },
    onSearch = onSearch,
    onOpenSettings = onOpenSettings,
    onGrantAccess = { requestAccess() },
    onTileClick = { category ->
      when (category) {
        HomeCategory.InternalStorage -> if (hasAccess) onOpenFolder(null) else requestAccess()
        HomeCategory.Downloads ->
          if (hasAccess) {
            onOpenFolder(Environment.getExternalStorageDirectory().resolve(Environment.DIRECTORY_DOWNLOADS).absolutePath)
          } else {
            requestAccess()
          }
        HomeCategory.Documents -> if (hasAccess) onDocuments() else requestAccess()
        HomeCategory.StorageAnalysis -> if (hasAccess) onOpenAnalysis(StoragePage.Overview) else requestAccess()
        HomeCategory.Images -> if (hasAccess) onOpenMedia(MediaKind.Image) else requestAccess()
        HomeCategory.Audio -> if (hasAccess) onOpenMedia(MediaKind.Audio) else requestAccess()
        HomeCategory.Video -> if (hasAccess) onOpenMedia(MediaKind.Video) else requestAccess()
        HomeCategory.Apps -> onLibrary(true)
        HomeCategory.Opened -> if (hasAccess) recent() else requestAccess()
        HomeCategory.Tags -> if (hasAccess) collections() else requestAccess()
        HomeCategory.NewFiles -> if (hasAccess) onLibrary(false) else requestAccess()
        HomeCategory.Trash -> onTrash()
        HomeCategory.Providers -> onProviders(null)
        HomeCategory.Remote -> onRemote()
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
  drives: @Composable () -> Unit = {},
  openDrive: (String) -> Unit = {},
  analysis: (StoragePage) -> Unit = {},
  onOpenFile: ((FileEntry, List<FileEntry>) -> Unit)? = null,
  stats: HomeStats,
  hasAccess: Boolean,
  snackbarHostState: SnackbarHostState,
  onTileClick: (HomeCategory) -> Unit,
  onGrantAccess: () -> Unit,
  onRefresh: () -> Unit,
  onSearch: () -> Unit = {},
  refreshing: Boolean = false,
  layout: HomeLayout = HomeLayout(),
  onLayout: (HomeLayout) -> Unit = {},
  onOpenSettings: () -> Unit,
  bookmarks: List<String> = emptyList(),
  onOpenBookmark: (String) -> Unit = {},
  onRemoveBookmark: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val links = shortcuts(
    if (hasAccess) layout else HomeLayout(), stats, refreshing, bookmarks, onOpenBookmark, onTileClick, onLayout,
  )
  if (com.local.filemanager.ui.theme.LocalAqua.current) {
    when (com.local.filemanager.ui.theme.LocalConsole.current) {
      Style.Vita -> Vita(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.ThreeDS -> ThreeDS(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Wii -> Wii(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Blades -> Blades(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.TouchWiz -> TouchWiz(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Winamp -> Winamp(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Xbox -> Xbox(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Holo -> Holo(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Win11 -> Win11(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Newton -> Notebook(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Beos -> BeDesktop(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier ->
        StudioHome(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
          onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Mobile65 -> Mobile65Home(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.S60 -> S60Home(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Next -> Workspace(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Win98 -> Win98(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Switch -> SwitchHome(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Ps4 -> Ps4(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Ipod -> Ipod(stats, links, hasAccess, refreshing, snackbarHostState, openDrive, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Unity -> Unity(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Platinum -> Platinum(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Sense -> Sense(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Walkman -> Walkman(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Luna -> Luna(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Ios6 -> Ios6(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Ps2 -> Ps2(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess, analysis,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      Style.Palm -> Palm(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
      else -> Desktop(stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
        onTileClick, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, onOpenFile, modifier)
    }
    return
  }
  if (com.local.filemanager.ui.theme.LocalXmb.current) {
    XmbHome(
      stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
      { onTileClick(HomeCategory.InternalStorage) }, onRefresh, onSearch, onOpenSettings, onOpenBookmark, onRemoveBookmark, modifier,
    )
    return
  }
  if (com.local.filemanager.ui.theme.LocalAero.current) {
    Computer(
      stats.storage, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
      { onTileClick(HomeCategory.InternalStorage) }, onRefresh, onSearch, onOpenSettings, onRemoveBookmark, modifier,
    )
    return
  }
  if (com.local.filemanager.ui.theme.LocalMetro.current) {
    Start(
      stats, links, hasAccess, refreshing, snackbarHostState, drives, onGrantAccess,
      { onTileClick(HomeCategory.InternalStorage) }, onRefresh, onSearch, onOpenSettings, onOpenBookmark, onRemoveBookmark, modifier,
    )
    return
  }
  if (LocalGlass.current) {
    GlassHome(
      drives = drives,
      stats = stats,
      hasAccess = hasAccess,
      snackbarHostState = snackbarHostState,
      onTileClick = onTileClick,
      onGrantAccess = onGrantAccess,
      onRefresh = onRefresh,
      onSearch = onSearch,
      refreshing = refreshing,
      links = links,
      onOpenSettings = onOpenSettings,
      onOpenBookmark = onOpenBookmark,
      onRemoveBookmark = onRemoveBookmark,
      modifier = modifier,
    )
    return
  }
  val dots = LocalDots.current
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  Scaffold(
    modifier = if (dots) modifier else modifier.nestedScroll(behavior.nestedScrollConnection),
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      val actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (hasAccess) {
          if (!dots) IconButton(onClick = onSearch) {
            Icon(Icons.Rounded.Search, stringResource(R.string.storage_search))
          }
          Customize(links)
          IconButton(onClick = onRefresh, enabled = !refreshing) {
            if (refreshing) {
              CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
            }
          }
        }
        if (dots) IconButton(onClick = onOpenSettings) {
          Icon(Icons.Rounded.Settings, stringResource(R.string.settings))
        } else FilledTonalIconButton(onClick = onOpenSettings) {
          Icon(Icons.Rounded.Settings, stringResource(R.string.settings))
        }
      }
      if (dots) {
        androidx.compose.material3.TopAppBar(
          title = { Matrix("FenoX", 18.sp, stringResource(R.string.app_name)) },
          actions = actions,
        )
      } else MediumFlexibleTopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = actions,
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    Column(
      Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      BoxWithConstraints(Modifier.widthIn(max = 1080.dp).fillMaxWidth()) {
        val sidebar = links.categories.isNotEmpty() || links.actions.isNotEmpty() || links.bookmarks.isNotEmpty()
        val fold = com.local.filemanager.ui.theme.LocalFold.current?.takeIf { it.vertical }
        val wide = (fold != null || maxWidth >= 700.dp || maxWidth >= 620.dp && maxHeight < 500.dp) && hasAccess && sidebar
        val storage = stats.storage
        val ready = storage.totalBytes > 0L
        val night = colors.surface.luminance() < 0.5f
        val foreground = if (night) colors.onSurface else colors.inverseOnSurface
        val local = @Composable {
          if (dots) Storage(storage, refreshing, links.analysis) { onTileClick(HomeCategory.InternalStorage) }
          else Surface(
            onClick = { onTileClick(HomeCategory.InternalStorage) },
            shape = if (links.analysis == null) RoundedCornerShape(28.dp) else RoundedCornerShape(28.dp, 28.dp, 6.dp, 6.dp),
            color = if (night) colors.surfaceContainerHighest else colors.inverseSurface,
            contentColor = foreground,
          ) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                StorageIcon(Modifier.size(24.dp))
                Text(
                  stringResource(R.string.cat_internal_storage),
                  Modifier.weight(1f).padding(horizontal = 10.dp),
                  style = type.titleMedium,
                )
                ChevronRightGlyph(Modifier.size(24.dp))
              }
              Spacer(Modifier.height(18.dp))
              if (ready) {
                Text(
                  stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
                  style = type.headlineLarge.copy(fontFeatureSettings = "tnum"),
                )
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                  progress = { storage.usedBytes.toFloat() / storage.totalBytes },
                  modifier = Modifier.fillMaxWidth().height(10.dp),
                  color = foreground,
                  trackColor = foreground.copy(alpha = 0.24f),
                  drawStopIndicator = {},
                )
                Spacer(Modifier.height(10.dp))
                Text(
                  stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
                  style = type.labelLarge.copy(fontFeatureSettings = "tnum"),
                )
              } else {
                Text(stringResource(if (refreshing) R.string.loading else R.string.unknown))
              }
            }
          }
          if (!dots) links.analysis?.let { link ->
            Shortcut(link, first = false, last = true)
          }
          if (hasAccess) drives()
          if (links.folders.isNotEmpty()) {
            Section(R.string.smart_folders)
            links.folders.forEachIndexed { index, link ->
              Shortcut(link, first = index == 0, last = index == links.folders.lastIndex)
            }
          }
          if (links.pinned.isNotEmpty()) {
            Section(R.string.home_pinned)
            links.pinned.forEachIndexed { index, link ->
              Shortcut(link, first = index == 0, last = index == links.pinned.lastIndex)
            }
          }
        }
        val categories = @Composable categories@{
          val items = links.categories
          val actions = links.actions
          if (dots) {
            Dashboard(links, onSearch, wide)
            return@categories
          }
          if (!wide && (items.isNotEmpty() || actions.isNotEmpty())) Section(R.string.categories)
          val bottom = if (actions.isEmpty()) 24.dp else 6.dp
          val gap = 2.dp
          val corner = 6.dp
          BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp, 24.dp, bottom, bottom))) {
            val width = maxWidth.value / LocalDensity.current.fontScale
            val columns = when {
              width >= 660 -> 6
              width >= 306 && items.size != 4 -> 3
              width >= 196 -> 2
              else -> 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
              items.chunked(columns).forEach { group ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                  group.forEach { link ->
                    Surface(
                      onClick = link.open,
                      modifier = Modifier.weight(1f).fillMaxHeight(),
                      color = colors.surfaceContainer,
                      shape = RoundedCornerShape(corner),
                    ) {
                      Column(
                        Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                      ) {
                        CategoryIcon(link.category)
                        Spacer(Modifier.height(8.dp))
                        Text(link.title, style = type.titleSmall, textAlign = TextAlign.Center)
                        Text(
                          link.detail,
                          style = type.bodySmall.copy(fontFeatureSettings = "tnum"),
                          color = colors.onSurfaceVariant,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
          if (actions.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth.value / LocalDensity.current.fontScale
            val columns = if (width < 78 * actions.size) 2 else actions.size
            val top = if (items.isEmpty()) 24.dp else 6.dp
            Column(
              Modifier.padding(top = gap).clip(RoundedCornerShape(top, top, 24.dp, 24.dp)),
              verticalArrangement = Arrangement.spacedBy(gap),
            ) {
              actions.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                  row.forEach { link ->
                    Surface(
                      onClick = link.open,
                      modifier = Modifier.weight(1f).fillMaxHeight(),
                      color = colors.surfaceContainer,
                      shape = RoundedCornerShape(corner),
                    ) {
                      Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CategoryIcon(link.category, Modifier.size(24.dp))
                        Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                          Text(link.title, style = type.titleSmall, textAlign = TextAlign.Center)
                          if (link.detail.isNotEmpty()) {
                            Text(link.detail, style = type.bodySmall, color = colors.onSurfaceVariant)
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
        val saved = @Composable {
          if (links.bookmarks.isNotEmpty()) {
            Section(R.string.bookmarks)
            Column(Modifier.clip(RoundedCornerShape(24.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              links.bookmarks.forEach { path ->
                val folder = File(path)
                Row(
                  Modifier.fillMaxWidth().background(colors.surfaceContainer),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    Modifier.weight(1f).clickable { onOpenBookmark(path) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    FolderRowIcon(Modifier.size(28.dp))
                    Column(Modifier.padding(start = 16.dp)) {
                      Text(folder.name, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                      Text(path, style = type.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                  }
                  IconButton(onClick = { onRemoveBookmark(path) }) {
                    Icon(Icons.Rounded.Bookmark, stringResource(R.string.action_remove_bookmark))
                  }
                }
              }
            }
          }
        }
        val network = @Composable {
          if (links.network.isNotEmpty()) Section(R.string.cat_network)
          links.network.forEachIndexed { index, link ->
            Shortcut(link, first = index == 0, last = index == links.network.lastIndex)
          }
        }
        if (wide) {
          Row(horizontalArrangement = Arrangement.spacedBy(fold?.gap?.coerceAtLeast(20.dp) ?: 20.dp)) {
            Column(Modifier.weight(1f)) {
              local()
              network()
            }
            Column(Modifier.weight(if (fold != null) 1f else 1.15f)) {
              categories()
              saved()
            }
          }
        } else {
          Column {
            if (!hasAccess) {
              Surface(shape = RoundedCornerShape(28.dp), color = colors.surfaceContainer) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                  Icon(Icons.Rounded.FolderOpen, null, Modifier.size(44.dp))
                  Text(stringResource(R.string.permission_title), style = type.headlineSmall)
                  Text(stringResource(R.string.permission_body), style = type.bodyLarge, color = colors.onSurfaceVariant)
                  Button(onClick = onGrantAccess, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.permission_grant))
                  }
                }
              }
            } else {
              local()
              categories()
              saved()
            }
            network()
          }
        }
      }
      Spacer(Modifier.height(20.dp))
    }
  }
}

@Composable
private fun Section(@StringRes title: Int) {
  if (LocalDots.current) {
    Text(
      stringResource(title).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
      Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp).semantics { heading() },
      style = MaterialTheme.typography.labelSmall,
      fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  Text(
    stringResource(title),
    Modifier.padding(start = 8.dp, top = 24.dp, bottom = 10.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
  )
}

@Composable
private fun Shortcut(link: HomeLink, first: Boolean, last: Boolean) {
  val dots = LocalDots.current
  val outer = if (dots) 16.dp else 24.dp
  val top = if (first) outer else 6.dp
  val bottom = if (last) outer else 6.dp
  Surface(
    onClick = link.open,
    modifier = Modifier.padding(top = 2.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(top, top, bottom, bottom),
  ) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      if (dots || link.category == null) Icon(link.icon, null, Modifier.size(24.dp))
      else CategoryIcon(link.category, Modifier.size(24.dp))
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(link.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (link.detail.isNotEmpty()) {
          Text(link.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
      }
      ChevronRightGlyph(Modifier.size(20.dp))
    }
  }
}

@Composable
private fun CategoryIcon(category: HomeCategory?, modifier: Modifier = Modifier) {
  when (category) {
    HomeCategory.InternalStorage -> StorageIcon(modifier)
    HomeCategory.Downloads -> DownloadIcon(modifier)
    HomeCategory.StorageAnalysis -> StorageAnalysisIcon(modifier)
    HomeCategory.Images -> ImagesIcon(modifier)
    HomeCategory.Audio -> AudioIcon(modifier)
    HomeCategory.Video -> VideoIcon(modifier)
    HomeCategory.Documents -> DocumentsIcon(modifier)
    HomeCategory.Apps -> AppsIcon(modifier)
    HomeCategory.NewFiles -> NewFilesIcon(modifier)
    HomeCategory.Opened -> Icon(Icons.Rounded.History, null, modifier)
    HomeCategory.Tags -> Icon(Icons.Rounded.Sell, null, modifier)
    HomeCategory.Trash -> Icon(Icons.Rounded.DeleteOutline, null, modifier)
    HomeCategory.Providers -> CloudIcon(modifier)
    HomeCategory.Remote -> RemoteStorageIcon(modifier)
    null -> FolderRowIcon(modifier)
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun HomeScreenPreview() {
  FileManagerTheme {
    HomeContent(
      stats = HomeStats(
        storage = StorageInfo(
          usedBytes = 2_684_354_560L,
          totalBytes = 34_359_738_368L,
          freeBytes = 31_675_383_808L,
        ),
        images = CategoryStats(2_726_297L, 6),
        audio = CategoryStats(14_469_939L, 3),
        video = CategoryStats(13_736_345L, 1),
        documents = CategoryStats(0L, 0),
        downloads = CategoryStats(0L, 0),
        apps = CategoryStats(1_717_986_918L, 19),
        newFiles = CategoryStats(1_887_436L, 5),
      ),
      hasAccess = true,
      snackbarHostState = remember { SnackbarHostState() },
      bookmarks = listOf("/storage/emulated/0/Download", "/storage/emulated/0/DCIM/Camera"),
      onOpenBookmark = {},
      onRemoveBookmark = {},
      onTileClick = {},
      onGrantAccess = {},
      onRefresh = {},
      onOpenSettings = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun HomeScreenDarkPreview() {
  FileManagerTheme(darkTheme = true) {
    HomeContent(
      stats = HomeStats(
        storage = StorageInfo(
          usedBytes = 2_684_354_560L,
          totalBytes = 34_359_738_368L,
          freeBytes = 31_675_383_808L,
        ),
        images = CategoryStats(2_726_297L, 6),
        audio = CategoryStats(14_469_939L, 3),
        video = CategoryStats(13_736_345L, 1),
        documents = CategoryStats(0L, 0),
        downloads = CategoryStats(0L, 0),
        apps = CategoryStats(1_717_986_918L, 19),
        newFiles = CategoryStats(1_887_436L, 5),
      ),
      hasAccess = true,
      snackbarHostState = remember { SnackbarHostState() },
      onTileClick = {},
      onGrantAccess = {},
      onRefresh = {},
      onOpenSettings = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun HomeScreenNoPermissionPreview() {
  FileManagerTheme {
    HomeContent(
      stats = HomeStats(storage = StorageInfo(0L, 0L, 0L)),
      hasAccess = false,
      snackbarHostState = remember { SnackbarHostState() },
      onTileClick = {},
      onGrantAccess = {},
      onRefresh = {},
      onOpenSettings = {},
    )
  }
}
