package com.local.filemanager.ui.analysis

import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.ViewQuilt
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ViewQuilt
import com.local.filemanager.ui.theme.TonalAction as FilledTonalButton
import com.local.filemanager.ui.theme.TonalTool as FilledTonalIconButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.ui.unit.sp
import com.local.filemanager.ui.theme.DotTitle
import com.local.filemanager.ui.theme.Matrix
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.LoadingBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.ui.theme.actionColors
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.AnalysisCategoryStat
import com.local.filemanager.data.AnalysisStats
import com.local.filemanager.data.CacheEntry
import com.local.filemanager.data.FileEntry
import com.local.filemanager.transfer.TransferService
import kotlinx.coroutines.flow.drop
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.AquaMeter
import com.local.filemanager.ui.home.Backups
import com.local.filemanager.ui.home.verified
import com.local.filemanager.ui.home.CatalogRow
import com.local.filemanager.ui.home.GlassBar
import com.local.filemanager.ui.home.itemStyle
import com.local.filemanager.ui.home.XmbBar
import com.local.filemanager.ui.home.XmbReload
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.home.underlay
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.CategoryGlyph
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.settings.MetroHeading
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.AeroCommand
import com.local.filemanager.ui.icons.AeroIcon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.local.filemanager.ui.theme.MetroBar
import com.local.filemanager.ui.theme.MetroButton
import com.local.filemanager.ui.theme.tilt
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.DotMeter
import com.local.filemanager.ui.theme.gauge
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.rememberGlass

enum class StoragePage(val title: Int, val category: AnalysisCategory? = null, val reviewHint: Int? = null) {
  Overview(R.string.cat_storage_analysis),
  Search(R.string.storage_search),
  Recent(R.string.cat_new_files),
  Large(R.string.analysis_large_files),
  Duplicates(R.string.storage_duplicates),
  Similar(R.string.similar_photos),
  Folders(R.string.storage_folders),
  Growth(R.string.growth_title),
  Treemap(R.string.treemap),
  OldDownloads(R.string.cleanup_downloads, reviewHint = R.string.cleanup_age),
  Screenshots(R.string.cleanup_shots, reviewHint = R.string.cleanup_age),
  Installers(R.string.cleanup_installers, reviewHint = R.string.cleanup_installer_hint),
  LargeVideos(R.string.cleanup_videos, reviewHint = R.string.storage_huge),
  Images(R.string.media_title_images, AnalysisCategory.Images),
  Videos(R.string.media_title_videos, AnalysisCategory.Videos),
  Audio(R.string.cat_audio, AnalysisCategory.Audio),
  Documents(R.string.cat_documents, AnalysisCategory.Documents),
  Archives(R.string.cat_archives, AnalysisCategory.Archives),
  Apks(R.string.cat_apks, AnalysisCategory.Apks),
  Others(R.string.cat_others, AnalysisCategory.Others),
  Apps(R.string.cat_apps, AnalysisCategory.Apps),
}

@Composable
fun AnalysisScreen(
  viewModel: AnalysisViewModel,
  onBack: () -> Unit,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
  modifier: Modifier = Modifier,
  page: StoragePage = StoragePage.Overview,
  folderId: String? = null,
  onReview: ((List<FileEntry>) -> Unit)? = null,
  onMatch: ((String, Int, Boolean) -> Unit)? = null,
  request: String? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val resources = LocalResources.current
  val snackbar = remember { SnackbarHostState() }
  val holder = rememberSaveableStateHolder()
  var current by rememberSaveable(page) { mutableStateOf(page) }
  val suggestions = if (page == StoragePage.Overview && state.hasAccess) suggestions(state.stats, viewModel.root) else null
  fun back() {
    if (current == page) onBack() else current = page
  }
  BackHandler(current != page) { back() }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
  LaunchedEffect(viewModel) {
    TransferService.revision.drop(1).collect { viewModel.onResume() }
  }
  LaunchedEffect(resources, viewModel) {
    viewModel.events.collect { (id, args) ->
      snackbar.currentSnackbarData?.dismiss()
      snackbar.showSnackbar(resources.getString(id, *args.toTypedArray()))
    }
  }

  holder.SaveableStateProvider(current.name) {
    if (current == StoragePage.Overview) {
      AnalysisContent(
        state = state,
        snackbarHostState = snackbar,
        onBack = ::back,
        onRefresh = viewModel::refresh,
        onClearCache = viewModel::clearCache,
        onSelect = { current = it },
        suggestions = suggestions,
        bottom = { if (state.batch.isNotEmpty()) Batch(state.batch, viewModel, !state.loading && !state.busy) },
        modifier = modifier,
      )
    } else if (current == StoragePage.Growth) {
      Growth(state, viewModel, ::back, onBrowse, modifier)
    } else if (current == StoragePage.Similar) {
      Similar(state, viewModel, snackbar, ::back, onBrowse, onOpen, modifier)
    } else if (current == StoragePage.Treemap) {
      Treemap(state, viewModel, snackbar, ::back, onBrowse, onOpen, modifier)
    } else {
      Results(current, state, viewModel, snackbar, ::back, onBrowse, onOpen, onReview, modifier, onMatch, suggestions, folderId, request)
    }
  }
}

@Composable
internal fun AnalysisContent(
  state: AnalysisUiState,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onClearCache: (CacheEntry) -> Unit,
  onSelect: (StoragePage) -> Unit,
  suggestions: List<Suggestion>? = null,
  bottom: @Composable () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val ready = !state.loading && !state.busy
  val metro = LocalMetro.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val backdrop = rememberGlass().takeIf { state.hasAccess && state.stats != null }
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    modifier = if (xmb || metro || aqua || LocalGlass.current) modifier else modifier.nestedScroll(behavior.nestedScrollConnection),
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      if (metro) Column {
        Box(Modifier.consumeWindowInsets(WindowInsets.navigationBars)) { bottom() }
        MetroBar {
          MetroButton(R.string.rescan, onRefresh, enabled = ready && state.hasAccess) {
            Icon(Icons.Rounded.Refresh, null)
          }
        }
      } else bottom()
    },
    topBar = {
      if (xmb) XmbBar(stringResource(R.string.cat_storage_analysis), R.drawable.xmb_system_setting, onBack) {
        XmbReload(onRefresh, ready && state.hasAccess, R.string.rescan)
      } else if (aqua) AquaHeader(stringResource(R.string.cat_storage_analysis), onBack) {
        AquaTool(R.string.rescan, onRefresh, ready && state.hasAccess) { Icon(Icons.Rounded.Refresh, null) }
      } else if (LocalAero.current) AeroHeading(stringResource(R.string.cat_storage_analysis), onBack, "PhoneAndroid") {
        AeroCommand(R.string.rescan, onRefresh, ready && state.hasAccess) { AeroIcon("Refresh") }
      } else if (metro) MetroHeading(stringResource(R.string.cat_storage_analysis), onBack)
      else if (LocalGlass.current) {
        GlassBar(
          backdrop, stringResource(R.string.cat_storage_analysis), onBack,
          enabled = ready && state.hasAccess, refreshLabel = stringResource(R.string.rescan),
          onRefresh = onRefresh,
        )
      } else MediumFlexibleTopAppBar(
        title = {
          val title = stringResource(R.string.cat_storage_analysis)
          if (LocalDots.current) DotTitle(title) else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          if (LocalDots.current) IconButton(onClick = onBack, modifier = Modifier.label(R.string.navigate_up)) { BackArrowGlyph() }
          else FilledTonalIconButton(onClick = onBack, modifier = Modifier.label(R.string.navigate_up)) { BackArrowGlyph() }
        },
        actions = {
          if (LocalDots.current) IconButton(onClick = onRefresh, enabled = ready && state.hasAccess) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan))
          } else FilledTonalIconButton(onClick = onRefresh, enabled = ready && state.hasAccess) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.rescan))
          }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    val overlap = if (backdrop == null) 0.dp else padding.calculateTopPadding()
    Box(Modifier.fillMaxSize().underlay(padding, backdrop), contentAlignment = Alignment.TopCenter) {
      val stats = state.stats
      val scale = if (LocalDots.current) Modifier.gauge(stats?.storage, dial = false) else Modifier
      when {
        !state.hasAccess -> Text(stringResource(R.string.permission_denied), Modifier.align(Alignment.Center).padding(24.dp))
        stats != null -> AnalysisBody(stats, overlap, ready, onClearCache, onSelect, suggestions, scale)
        state.loading -> Scanning(state, Modifier.align(Alignment.Center))
        else -> Text(stringResource(R.string.analysis_failed), Modifier.align(Alignment.Center).padding(24.dp))
      }
      if (!ready) {
        val progress = Modifier.padding(top = overlap).fillMaxWidth()
        if (metro) LinearProgressIndicator(modifier = progress, strokeCap = StrokeCap.Butt) else LoadingBar(progress)
      }
    }
  }
}

@Composable
internal fun Scanning(state: AnalysisUiState, modifier: Modifier = Modifier) {
  Column(modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(stringResource(R.string.analysis_scanning))
    if (state.scanned > 0) Text(
      androidx.compose.ui.res.pluralStringResource(R.plurals.items_count, state.scanned, state.scanned),
      style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun AnalysisBody(
  stats: AnalysisStats,
  overlap: Dp,
  ready: Boolean,
  onClearCache: (CacheEntry) -> Unit,
  onSelect: (StoragePage) -> Unit,
  suggestions: List<Suggestion>?,
  modifier: Modifier,
) {
  var moreCache by rememberSaveable { mutableStateOf(false) }
  var backup by remember { mutableStateOf(false) }
  val copies = verified()
  if (backup) Backups { backup = false }
  val storage = stats.storage
  val categories = stats.categories
  val caches = if (moreCache) stats.cacheEntries else stats.cacheEntries.take(3)
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val dots = LocalDots.current
  val metro = LocalMetro.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val inset = if (aqua) 0.dp else if (metro) 18.dp else 16.dp
  val aero = LocalAero.current
  val label = itemStyle(if (aqua) type.labelLarge else type.titleMedium)
  val rows = if (xmb) Color.Transparent else if (metro || aero) colors.surface else colors.surfaceContainer.panel()
  val sizeStyle = type.labelLarge.copy(fontFeatureSettings = "tnum")
  LazyColumn(
    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
    contentPadding = PaddingValues(start = inset, end = inset, top = overlap + 8.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 2.dp),
  ) {
    item {
      if (xmb && storage.totalBytes > 0) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 16.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          Symbol(R.drawable.xmb_savedata, Modifier.size(58.dp))
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.storage_used_percent, storage.usedPercent), style = type.headlineSmall)
            Meter(storage.usedBytes, storage.totalBytes, 5.dp)
            Text(stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
              style = type.bodyMedium)
            Text(stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
              style = type.bodySmall, color = colors.onSurfaceVariant)
          }
        }
        return@item
      }
      if (aqua && storage.totalBytes > 0) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          AquaIcon("drive", Modifier.size(62.dp))
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.cat_internal_storage), style = type.titleMedium)
            Text(stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
              style = sizeStyle)
            AquaMeter(storage.usedBytes, storage.totalBytes)
            Text(stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)) + " · " +
              stringResource(R.string.storage_used_percent, storage.usedPercent), style = type.bodySmall,
              color = colors.onSurfaceVariant)
          }
        }
        return@item
      }
      if (aero && storage.totalBytes > 0) {
        Disk(storage)
        return@item
      }
      if (metro) {
        Phone(storage)
        return@item
      }
      if (dots && storage.totalBytes > 0) {
        Gauge(storage, modifier)
        return@item
      }
      val summary = if (LocalGlass.current) Modifier.crystal(RoundedCornerShape(24.dp)).padding(18.dp) else Modifier
      Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).then(summary)) {
        if (storage.totalBytes > 0) {
          val usage = stringResource(R.string.storage_used_percent, storage.usedPercent)
          Text(
            text = usage,
            style = type.displaySmall.copy(fontFeatureSettings = "tnum"),
          )
          LinearProgressIndicator(
            progress = { storage.usedBytes.toFloat() / storage.totalBytes },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(18.dp),
            trackColor = colors.outlineVariant,
          )
          FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
              stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
              style = sizeStyle,
            )
            Text(
              stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
              style = sizeStyle,
              color = colors.onSurfaceVariant,
            )
          }
        } else {
          Text(stringResource(R.string.unknown), style = type.titleMedium)
        }
      }
    }
    item {
      TextButton({ backup = true }, Modifier.fillMaxWidth(), enabled = ready) {
        Icon(Icons.Rounded.FileCopy, null)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
          Text(stringResource(R.string.safe_backup), style = label)
          val date = copies.values.maxOfOrNull { it.second }
          Text(if (date == null) "USB · SD · SMB · WebDAV" else stringResource(R.string.verify_passed) + " · " +
            formatSize(copies.values.sumOf { it.first }) + " · " + com.local.filemanager.data.formatDate(date),
            style = type.bodySmall)
        }
        ChevronRightGlyph()
      }
    }
    if (!metro) item {
      if (dots && suggestions?.isEmpty() == true) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.CleaningServices, stringResource(R.string.cleanup_title), Modifier.size(18.dp), colors.onSurfaceVariant)
          Text(stringResource(R.string.cleanup_empty), style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
      } else Suggestions(suggestions, ready, onSelect)
    }
    item { GrowthWarning { onSelect(StoragePage.Growth) } }
    val shortcuts = listOf(StoragePage.Large, StoragePage.Duplicates, StoragePage.Similar, StoragePage.Folders)
    val tools = listOf(StoragePage.Treemap, StoragePage.Growth) + if (dots) emptyList() else shortcuts
    if (!metro) itemsIndexed(tools) { index, page ->
      CatalogRow(index, tools.size, rows,
        onClick = { onSelect(page) },
        leadingContent = {
          if (aqua) AquaIcon(when (page) {
            StoragePage.Folders -> "folder"
            StoragePage.Treemap, StoragePage.Growth -> "storage"
            StoragePage.Similar -> "pictures"
            StoragePage.Duplicates -> "smart"
            else -> "search"
          }, Modifier.size(36.dp))
          else if (xmb) Symbol(page.symbol(), Modifier.size(46.dp)) else Icon(page.icon(dots), null)
        },
        supportingContent = { Text(stringResource(page.hint())) },
        trailingContent = {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (page == StoragePage.Large) Text(formatSize(stats.large.sizeBytes), style = sizeStyle)
            ChevronRightGlyph()
          }
        },
      ) { Text(stringResource(page.title), style = label, color = if (aero) colors.primary else Color.Unspecified) }
    }
    if (dots) item { Shortcuts(shortcuts, stats.large.sizeBytes, onSelect) }
    item {
      Section(
        stringResource(R.string.categories),
        "",
        stringResource(if (stats.skipped) R.string.search_skipped else R.string.storage_scope),
      )
    }
    itemsIndexed(categories, key = { _, stat -> stat.category.name }) { index, stat ->
      val page = StoragePage.entries.first { it.category == stat.category }
      if (metro) {
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).tilt { onSelect(page) }.padding(vertical = 9.dp)) {
          FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(page.title), Modifier.padding(end = 8.dp), style = type.headlineSmall)
            Text(stringResource(R.string.size_with_count, formatSize(stat.sizeBytes), stat.count),
              Modifier.align(Alignment.Bottom).padding(bottom = 2.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
          }
          if (page == StoragePage.Apps) {
            Text(stringResource(R.string.storage_packages), style = type.bodyMedium, color = colors.onSurfaceVariant)
          } else if (storage.totalBytes > 0) Meter(stat.sizeBytes, storage.totalBytes, 6.dp)
        }
        return@itemsIndexed
      }
      CatalogRow(index, categories.size, rows,
        onClick = { onSelect(page) },
        leadingContent = {
          if (aqua) AquaIcon(when (stat.category) {
            AnalysisCategory.Images -> "pictures"
            AnalysisCategory.Videos -> "movies"
            AnalysisCategory.Audio -> "music"
            AnalysisCategory.Archives -> "zips"
            AnalysisCategory.Apps, AnalysisCategory.Apks -> "applications"
            AnalysisCategory.Documents -> "documents"
            AnalysisCategory.Others -> "folder"
          }, Modifier.size(36.dp))
          else if (xmb) Symbol(page.symbol(), Modifier.size(46.dp)) else CategoryGlyph(stat.category, Modifier.size(24.dp))
        },
        trailingContent = { ChevronRightGlyph() },
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(page.title), style = label)
            Text(stringResource(R.string.size_with_count, formatSize(stat.sizeBytes), stat.count),
              style = sizeStyle, color = colors.onSurfaceVariant)
          }
          if (page == StoragePage.Apps) {
            Text(stringResource(R.string.storage_packages), style = type.bodySmall)
          } else if (storage.totalBytes > 0) {
            if (aqua) AquaMeter(stat.sizeBytes, storage.totalBytes)
            else if (xmb) Meter(stat.sizeBytes, storage.totalBytes, 3.dp)
            else if (LocalDots.current) DotMeter(
              stat.sizeBytes.toFloat() / storage.totalBytes, Modifier.fillMaxWidth().height(8.dp), false,
            ) else LinearProgressIndicator(
              progress = { stat.sizeBytes.toFloat() / storage.totalBytes },
              modifier = Modifier.fillMaxWidth(),
              trackColor = colors.outlineVariant,
            )
          }
        }
      }
    }
    if (metro) {
      item {
        Spacer(Modifier.height(18.dp))
        Suggestions(suggestions, ready, onSelect)
      }
      itemsIndexed(tools) { _, page ->
        Column(Modifier.fillMaxWidth().tilt { onSelect(page) }.padding(vertical = 8.dp)) {
          FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(page.title).lowercase(LocalResources.current.configuration.locales[0]), style = type.headlineSmall)
            if (page == StoragePage.Large) Text(formatSize(stats.large.sizeBytes), style = type.bodyMedium, color = colors.primary)
          }
          Text(stringResource(page.hint()), style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
      }
    }
    item {
      Section(
        stringResource(R.string.analysis_cache_files),
        formatSize(stats.cacheTotal),
        stringResource(if (caches.isEmpty()) R.string.analysis_no_cache else R.string.analysis_cache_files_desc),
      )
    }
    itemsIndexed(caches, key = { _, cache -> cache.packageName ?: cache.appName }, contentType = { _, _ -> "cache" }) { index, cache ->
      CatalogRow(index, caches.size, rows,
        leadingContent = {
          if (aqua) AquaIcon("apps", Modifier.size(32.dp))
          else if (xmb) Symbol(R.drawable.xmb_game, Modifier.size(46.dp)) else Icon(Icons.Rounded.Apps, null)
        },
        supportingContent = { Text(formatSize(cache.sizeBytes), style = sizeStyle) },
        trailingContent = {
          if (cache.isOwn && cache.sizeBytes > 0) {
            if (aqua) ActionButton({ onClearCache(cache) }, enabled = ready) {
              Text(stringResource(R.string.analysis_clear))
            }
            else if (metro) TextButton(
              onClick = { onClearCache(cache) }, enabled = ready, shape = RectangleShape,
            ) { Text(stringResource(R.string.analysis_clear)) }
            else FilledTonalButton(
              modifier = Modifier.crystal(), colors = actionColors(tonal = true), onClick = { onClearCache(cache) }, enabled = ready,
            ) { Text(stringResource(R.string.analysis_clear)) }
          }
        },
      ) {
        Text(cache.appName, style = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (stats.cacheEntries.size > 3) item {
      MoreButton(moreCache) { moreCache = !moreCache }
    }
  }
}

@Composable
private fun Disk(info: StorageInfo) {
  val used = Color(0xFF274ADD)
  val free = Color(0xFFCC47CD)
  val colors = MaterialTheme.colorScheme
  val usage = stringResource(R.string.storage_used_percent, info.usedPercent)
  val occupied = stringResource(R.string.storage_usage, formatSize(info.usedBytes), formatSize(info.totalBytes))
  val space = stringResource(R.string.analysis_free_space, formatSize(info.freeBytes))
  Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      AeroIcon("PhoneAndroid", Modifier.size(44.dp))
      Text(stringResource(R.string.cat_internal_storage), style = MaterialTheme.typography.titleLarge, color = colors.primary)
    }
    androidx.compose.material3.HorizontalDivider(color = colors.outlineVariant)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      Canvas(Modifier.weight(.41f).height(90.dp)) {
        val ratio = (info.usedBytes.toDouble() / info.totalBytes).coerceIn(0.0, 1.0).toFloat()
        val body = Size(size.width, minOf(size.width * .49f, size.height * .8f))
        val top = Offset(0f, (size.height - body.height) / 2f - 3.dp.toPx())
        val base = top + Offset(0f, 7.dp.toPx())
        drawOval(Color(0xFF7F2182), base, body)
        drawRect(Color(0xFF7F2182), top + Offset(0f, body.height / 2f), Size(body.width, base.y - top.y))
        drawOval(free, top, body)
        drawArc(used, 180f, ratio * 360f, true, top, body)
        drawOval(Color(0xFF512359), top, body, style = Stroke(1f))
      }
      Column(Modifier.weight(.59f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((swatch, text) in listOf(used to usage, free to space)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.size(13.dp).background(swatch))
            Text(text, style = MaterialTheme.typography.bodyMedium)
          }
        }
        Text(occupied, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun Phone(storage: StorageInfo) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val ready = storage.totalBytes > 0
  FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(stringResource(R.string.metro_phone).lowercase(LocalResources.current.configuration.locales[0]), Modifier.padding(end = 12.dp),
      style = type.displayMedium)
    if (ready) Text(stringResource(R.string.storage_used_percent, storage.usedPercent),
      Modifier.align(Alignment.Bottom).padding(bottom = 4.dp), style = type.headlineSmall, color = colors.primary)
  }
  if (ready) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
        Modifier.padding(end = 8.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
      Text(stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
        style = type.bodyMedium, color = colors.onSurfaceVariant)
    }
    Meter(storage.usedBytes, storage.totalBytes, 10.dp)
  } else Text(stringResource(R.string.unknown), style = type.titleMedium)
}

@Composable
private fun Meter(bytes: Long, total: Long, height: Dp) {
  val colors = MaterialTheme.colorScheme
  LinearProgressIndicator(
    progress = { bytes.toFloat() / total },
    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(height),
    color = colors.primary,
    trackColor = colors.secondaryContainer,
    strokeCap = StrokeCap.Butt,
    gapSize = 0.dp,
    drawStopIndicator = {},
  )
}

@Composable
private fun Gauge(storage: StorageInfo, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer, contentColor = colors.onSurface) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.cat_internal_storage), Modifier.padding(end = 8.dp), style = type.titleMedium)
        Text(stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
          style = type.bodyMedium, color = colors.onSurfaceVariant)
      }
      Spacer(Modifier.height(16.dp))
      Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().then(modifier).padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Matrix("${storage.usedPercent}%", 32.sp, stringResource(R.string.storage_used_percent, storage.usedPercent))
        Text(stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
          style = type.bodyMedium, textAlign = TextAlign.Center)
      }
    }
  }
}

private fun StoragePage.symbol() = when (this) {
  StoragePage.Images -> R.drawable.xmb_photo
  StoragePage.Videos -> R.drawable.xmb_video
  StoragePage.Audio -> R.drawable.xmb_music
  StoragePage.Documents -> R.drawable.xmb_item_tex_ps3game_folder
  StoragePage.Apps, StoragePage.Apks -> R.drawable.xmb_game
  StoragePage.Treemap, StoragePage.Growth -> R.drawable.xmb_display_setting
  StoragePage.Large -> R.drawable.xmb_savedata
  StoragePage.Duplicates -> R.drawable.xmb_playlist
  StoragePage.Similar -> R.drawable.xmb_photo_folder
  StoragePage.Folders, StoragePage.Archives -> R.drawable.xmb_item_tex_ps3game_folder
  else -> R.drawable.xmb_tex_info
}

private fun StoragePage.icon(outline: Boolean) = when (this) {
  StoragePage.Growth -> if (outline) Icons.Outlined.TrendingUp else Icons.Rounded.TrendingUp
  StoragePage.Treemap -> if (outline) Icons.Outlined.ViewQuilt else Icons.Rounded.ViewQuilt
  StoragePage.Large -> if (outline) Icons.Outlined.InsertDriveFile else Icons.Rounded.InsertDriveFile
  StoragePage.Duplicates -> if (outline) Icons.Outlined.FileCopy else Icons.Rounded.FileCopy
  StoragePage.Similar -> if (outline) Icons.Outlined.PhotoLibrary else Icons.Rounded.PhotoLibrary
  else -> if (outline) Icons.Outlined.Folder else Icons.Rounded.Folder
}

private fun StoragePage.hint() = when (this) {
  StoragePage.Growth -> R.string.growth_detail
  StoragePage.Treemap -> R.string.storage_scope
  StoragePage.Large -> R.string.analysis_large_files_desc
  StoragePage.Duplicates -> R.string.storage_duplicates_hint
  StoragePage.Similar -> R.string.similar_hint
  else -> R.string.storage_folders_hint
}

@Composable
private fun Shortcuts(pages: List<StoragePage>, large: Long, onSelect: (StoragePage) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp)) {
    val width = maxWidth.value / LocalDensity.current.fontScale
    val columns = if (width >= 600) 4 else if (width >= 274) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      pages.chunked(columns).forEach { group ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          for (page in group) {
            Surface(
              onClick = { onSelect(page) }, modifier = Modifier.weight(1f).fillMaxHeight(),
              color = colors.surfaceContainer, contentColor = colors.onSurface, shape = RoundedCornerShape(16.dp),
            ) {
              Column(Modifier.padding(14.dp)) {
                Text(stringResource(page.title), style = type.titleMedium)
                Text(stringResource(page.hint()), style = type.bodySmall, color = colors.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween) {
                  Icon(page.icon(true), null, Modifier.size(22.dp))
                  if (page == StoragePage.Large) Text(formatSize(large), style = type.labelLarge)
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
private fun Section(title: String, value: String, description: String) {
  if (LocalAqua.current) {
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
      .padding(horizontal = 12.dp, vertical = 6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = type.labelLarge)
        if (value.isNotEmpty()) Text(value, style = type.labelMedium)
      }
      Text(description, style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    return
  }
  Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 10.dp)) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      val type = MaterialTheme.typography
      if (LocalMetro.current) Text(title.lowercase(LocalResources.current.configuration.locales[0]), Modifier.semantics { heading() }, style = type.headlineMedium)
      else Text(title, Modifier.semantics { heading() }, style = if (LocalDots.current) type.titleMedium else type.titleLarge)
      Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
    Spacer(Modifier.height(4.dp))
    Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun MoreButton(expanded: Boolean, onClick: () -> Unit) {
  TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().crystal()) {
    val label = stringResource(if (expanded) R.string.analysis_less else R.string.analysis_more)
    Text(label.lowercase().replaceFirstChar { it.titlecase() })
    Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
  }
}

private val previewStats = AnalysisStats(
  storage = StorageInfo(
    usedBytes = 14_354_169_036L,
    totalBytes = 31_782_408_806L,
    freeBytes = 17_428_239_770L,
  ),
  categories = listOf(
    AnalysisCategoryStat(AnalysisCategory.Images, 3_973_083_545L, 755),
    AnalysisCategoryStat(AnalysisCategory.Audio, 518_979_584L, 68),
    AnalysisCategoryStat(AnalysisCategory.Videos, 388_999_577L, 58),
    AnalysisCategoryStat(AnalysisCategory.Documents, 60_817_408L, 138),
    AnalysisCategoryStat(AnalysisCategory.Archives, 1_073_741_824L, 12),
    AnalysisCategoryStat(AnalysisCategory.Others, 6_119_208_550L, 421),
    AnalysisCategoryStat(AnalysisCategory.Apps, 1_717_986_918L, 19),
    AnalysisCategoryStat(AnalysisCategory.Apks, 84_934_656L, 3),
  ),
  large = com.local.filemanager.data.CategoryStats(1_825_361_100L, 4),
  cacheEntries = listOf(
    CacheEntry("FenoX", "com.local.filemanager", emptyList(), 52_428_800L, true),
    CacheEntry("Gallery", "com.android.gallery", emptyList(), 31_457_280L, false),
    CacheEntry("Music", "com.android.music", emptyList(), 23_068_672L, false),
  ),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 740)
@Composable
fun AnalysisScreenPreview() {
  FileManagerTheme {
    AnalysisContent(
      state = AnalysisUiState(loading = false, stats = previewStats, hasAccess = true),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onRefresh = {},
      onClearCache = {},
      onSelect = {},
    )
  }
}
