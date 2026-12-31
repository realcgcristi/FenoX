package com.local.filemanager.ui.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.local.filemanager.ui.theme.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import com.local.filemanager.ui.theme.LoadingBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.data.MediaBucket
import com.local.filemanager.data.MediaItem
import com.local.filemanager.data.FileEntry
import com.local.filemanager.transfer.TransferService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import com.local.filemanager.data.MediaKind
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.playback.toAudioTrack
import com.local.filemanager.ui.browser.SortOption
import com.local.filemanager.ui.browser.pinch
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.home.underlay
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.CheckGlyph
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.CloseGlyph
import com.local.filemanager.ui.icons.HomeBreadcrumbIcon
import com.local.filemanager.ui.icons.MediaBadge
import com.local.filemanager.ui.icons.MediaBadgeGlyph
import com.local.filemanager.ui.icons.MediaKindGlyph
import com.local.filemanager.ui.icons.MoreGlyph
import com.local.filemanager.ui.icons.SearchGlyph
import com.local.filemanager.ui.icons.SortGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.settings.MetroHeading
import com.local.filemanager.ui.theme.DotTitle
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.FmAppBarContent
import com.local.filemanager.ui.theme.FmMediaBg
import com.local.filemanager.ui.theme.FmMediaBar
import com.local.filemanager.ui.theme.FmMediaDivider
import com.local.filemanager.ui.theme.FmMediaLabel
import com.local.filemanager.ui.theme.FmMediaSubLabel
import com.local.filemanager.ui.theme.FmSearchHint
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.AeroCommand
import com.local.filemanager.ui.theme.AeroStrip
import com.local.filemanager.ui.browser.AeroChoice
import com.local.filemanager.ui.icons.AeroIcon
import com.local.filemanager.ui.theme.MetroBar
import com.local.filemanager.ui.theme.MetroButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.rememberGlass
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MediaScreen(
  onBrowse: (String) -> Unit,
  onReview: (List<FileEntry>) -> Unit,
  viewModel: MediaViewModel,
  onBack: () -> Unit,
  onNavigateHome: () -> Unit,
  onPlayVideo: (uri: String, title: String) -> Unit,
  onPlayAudio: (tracks: List<AudioTrack>, startIndex: Int) -> Unit,
  gridColumns: Int,
  onGridColumnsChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val openFailed = stringResource(R.string.media_open_failed)
  var options by remember { mutableStateOf<Pair<MediaItem, MediaBucket?>?>(null) }

  val resources = LocalResources.current
  LaunchedEffect(viewModel, resources) {
    viewModel.events.collectLatest { change ->
      val moved = change.removed.size
      val message = when {
        change.restoring && change.failed > 0 -> resources.getString(R.string.bin_undo_failed, change.failed)
        change.restoring -> resources.getString(R.string.bin_restored)
        change.failed > 0 -> resources.getString(R.string.trash_failed, moved, moved + change.failed)
        else -> resources.getString(R.string.review_moved, moved)
      }
      snackbarHostState.currentSnackbarData?.dismiss()
      val result = snackbarHostState.showSnackbar(
        message, actionLabel = if (moved > 0) resources.getString(R.string.editor_undo) else null,
        duration = SnackbarDuration.Long,
      )
      if (result == SnackbarResult.ActionPerformed) viewModel.undo(change.removed)
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
  LaunchedEffect(viewModel) {
    TransferService.revision.drop(1).collect { viewModel.refresh() }
  }

  BackHandler(enabled = state.selectedBucket != null) { viewModel.closeBucket() }

  fun open(item: MediaItem) {
    item.path?.let(SettingsStore.get(context)::visit)
    when (state.kind) {
      MediaKind.Image -> if (!openMedia(context, item)) {
        scope.launch { snackbarHostState.showSnackbar(openFailed) }
      }
      MediaKind.Video -> onPlayVideo(item.uri, item.name)
      MediaKind.Audio -> {
        val index = state.items.indexOf(item)
        if (index >= 0) onPlayAudio(state.items.map { it.toAudioTrack() }, index)
      }
    }
  }

  options?.let { (item, bucket) ->
    key(item.uri, bucket?.id) {
      MediaOptions(
        item, bucket, state, onBrowse, ::open, onReview, viewModel::move,
        play = { onPlayAudio(it.map { track -> track.toAudioTrack() }, 0) },
        album = { id ->
          viewModel.setQuery("")
          viewModel.openBucket(id)
        },
        dismiss = { options = null },
      )
    }
  }
  MediaContent(
    state = state,
    snackbarHostState = snackbarHostState,
    onBack = {
      if (state.selectedBucket != null) viewModel.closeBucket() else onBack()
    },
    onNavigateHome = onNavigateHome,
    onOpenBucket = { viewModel.openBucket(it) },
    onCloseBucket = { viewModel.closeBucket() },
    onRefresh = { viewModel.refresh() },
    onReview = {
      val items = if (state.selectedBucket == null) state.buckets.flatMap { it.items } else state.items
      onReview(items.mapNotNull { item ->
        item.path?.let { FileEntry(item.name, it, false, item.sizeBytes, item.dateModified) }
      })
    },
    onQueryChange = { viewModel.setQuery(it) },
    onSortChange = { viewModel.setSort(it) },
    gridColumns = gridColumns,
    onGridColumnsChange = onGridColumnsChange,
    onOpenItem = { if (!state.busy) open(it) },
    onOptions = { item, bucket -> if (!state.busy) options = item to bucket },
    modifier = modifier,
  )
}

private fun openMedia(context: Context, item: MediaItem): Boolean {
  val intent = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(Uri.parse(item.uri), item.mimeType ?: "image/*")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  return runCatching { context.startActivity(intent) }.isSuccess
}

@Composable
internal fun MediaContent(
  state: MediaUiState,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onNavigateHome: () -> Unit,
  onOpenBucket: (String) -> Unit,
  onCloseBucket: () -> Unit,
  onRefresh: () -> Unit,
  onQueryChange: (String) -> Unit,
  onSortChange: (SortOption) -> Unit,
  onOpenItem: (MediaItem) -> Unit,
  onOptions: (MediaItem, MediaBucket?) -> Unit = { _, _ -> },
  onReview: () -> Unit = {},
  gridColumns: Int = SettingsStore.DEFAULT_GRID_COLUMNS,
  onGridColumnsChange: (Int) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var searchActive by rememberSaveable { mutableStateOf(false) }
  var sortExpanded by remember { mutableStateOf(false) }
  var moreExpanded by remember { mutableStateOf(false) }

  val folders = rememberLazyGridState()
  val files = key(state.selectedBucket?.id) { rememberLazyGridState() }
  val inBucket = state.selectedBucket != null
  val sort = if (inBucket && state.sort in listOf(SortOption.CountMost, SortOption.CountLeast)) {
    SortOption.DateNewest
  } else {
    state.sort
  }

  fun closeSearch() {
    onQueryChange("")
    searchActive = false
  }

  BackHandler(enabled = searchActive) { closeSearch() }
  val metro = LocalMetro.current
  val aero = LocalAero.current
  val gallery = (LocalDots.current || metro || aero) && state.kind != MediaKind.Audio
  val albums = gallery && !inBucket
  val grid = if (inBucket) files else folders
  val fixed = !albums && state.kind != MediaKind.Image
  val settings = SettingsStore.get(LocalContext.current)
  val key = "media:${state.kind}:${state.selectedBucket?.id.orEmpty()}"
  var preferred by remember(key) { mutableIntStateOf(settings.columns(key)) }
  var width by remember { mutableIntStateOf(0) }
  val density = LocalDensity.current
  val limit = if (fixed) SettingsStore.MAX_GRID_COLUMNS else with(density) {
    (width.toDp() / 64.dp).toInt().coerceIn(2, 10)
  }
  val columns = if (fixed) gridColumns.coerceIn(SettingsStore.MIN_GRID_COLUMNS, limit) else preferred.coerceAtMost(limit)
  fun resize(count: Int) {
    if (fixed) onGridColumnsChange(count)
    else {
      preferred = count
      settings.columns(key, count)
    }
  }
  val thumbnailSizePx = when (columns) {
    0 -> if (albums) 480 else 320
    2 -> 480
    3 -> 320
    else -> 240
  }
  val sortOptions = if (inBucket) {
    SortOption.entries.filter { it != SortOption.CountMost && it != SortOption.CountLeast }
  } else {
    SortOption.entries
  }

  val empty = if (inBucket) state.items.isEmpty() else state.buckets.isEmpty()
  val backdrop = rememberGlass().takeIf { state.hasAccess && !empty }
  val behavior = if (albums && !metro && !aero && !searchActive) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else null
  val gap = if (metro || aero || !gallery) 8.dp else if (albums) 4.dp else 1.dp
  val inset = if (metro) 18.dp else if (gallery && inBucket && !aero) 0.dp else 12.dp
  val pinch = if (state.kind == MediaKind.Audio) Modifier else Modifier.pinch { step, center ->
    val info = grid.layoutInfo
    val next = (info.maxSpan + step).coerceIn(2, limit)
    if (next == info.maxSpan) return@pinch
    val side = with(density) { inset.roundToPx() }
    val space = with(density) { gap.roundToPx() }
    val point = center - Offset(side.toFloat(), info.beforeContentPadding.toFloat())
    val item = info.visibleItemsInfo.minByOrNull {
      val middle = Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f)
      (point - middle).getDistanceSquared()
    } ?: return@pinch
    val newWidth = (width - 2 * side - space * (next - 1)) / next
    val ratio = if (state.kind == MediaKind.Video && !gallery) 1.4f else 1f
    val fraction = ((point.y - item.offset.y) * ratio / item.size.width).coerceIn(0f, 1f)
    val shift = (newWidth - item.size.width) * fraction / ratio
    resize(next)
    grid.requestScrollToItem(item.index, shift.roundToInt() - item.offset.y)
  }
  @Composable
  fun order() {
    DropdownMenu(
      expanded = sortExpanded, onDismissRequest = { sortExpanded = false },
      modifier = Modifier.popup(MenuDefaults.shape), containerColor = MenuDefaults.containerColor.panel(),
    ) {
      sortOptions.forEach { option ->
        DropdownMenuItem(
          text = { Text(stringResource(sortLabelRes(option))) },
          modifier = Modifier.semantics { selected = option == sort },
          trailingIcon = { if (option == sort) CheckGlyph() },
          onClick = {
            sortExpanded = false
            onSortChange(option)
          },
        )
      }
    }
  }
  @Composable
  fun options() {
    DropdownMenu(
      expanded = moreExpanded, onDismissRequest = { moreExpanded = false },
      modifier = Modifier.popup(MenuDefaults.shape), containerColor = MenuDefaults.containerColor.panel(),
    ) {
      if (fixed || !empty) {
        Text(
          text = stringResource(R.string.media_grid_section),
          style = MaterialTheme.typography.labelLarge,
          color = FmMediaSubLabel,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
        val span by remember(grid) { derivedStateOf { grid.layoutInfo.maxSpan } }
        for (option in SettingsStore.MIN_GRID_COLUMNS..limit) {
          val selected = option == (if (columns > 0) columns else span)
          DropdownMenuItem(
            text = {
              Text(
                text = stringResource(R.string.media_grid_columns, option),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              )
            },
            modifier = Modifier.semantics { this.selected = selected },
            trailingIcon = { if (selected) CheckGlyph() },
            onClick = {
              resize(option)
              moreExpanded = false
            },
          )
        }
        if (!fixed && preferred != 0) DropdownMenuItem(
          text = { Text(stringResource(R.string.reset_layout)) },
          onClick = {
            resize(0)
            moreExpanded = false
          },
        )
        HorizontalDivider(
          color = FmMediaDivider,
          modifier = Modifier.padding(vertical = 4.dp),
        )
      }
      DropdownMenuItem(
        text = { Text(stringResource(R.string.refresh)) },
        onClick = {
          moreExpanded = false
          onRefresh()
        },
      )
    }
  }
  Scaffold(
    modifier = if (behavior == null) modifier else modifier.nestedScroll(behavior.nestedScrollConnection),
    containerColor = FmMediaBg,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      if (metro && !searchActive) Box {
        MetroBar(menuOpen = moreExpanded, onMore = { moreExpanded = true }) {
          if (inBucket) MetroButton(R.string.home, onNavigateHome) { HomeBreadcrumbIcon() }
          if (!empty && state.kind != MediaKind.Audio) MetroButton(R.string.storage_review, onReview) {
            Icon(Icons.Rounded.PhotoLibrary, null)
          }
          MetroButton(R.string.search, { searchActive = true }) { SearchGlyph() }
          Box {
            MetroButton(R.string.sort, { sortExpanded = true }) { SortGlyph() }
            order()
          }
        }
        Box(Modifier.align(Alignment.TopEnd)) { options() }
      }
    },
    topBar = {
      Column {
        if (aero && !searchActive) {
          val icon = when (state.kind) {
            MediaKind.Image -> "PhotoLibrary"
            MediaKind.Audio -> "MusicNote"
            MediaKind.Video -> "VideoLibrary"
          }
          AeroHeading(state.selectedBucket?.name ?: stringResource(mediaTitleRes(state.kind)),
            if (inBucket) onCloseBucket else onBack, icon) {
            AeroCommand(R.string.search, { searchActive = true }) { AeroIcon("Search") }
          }
          AeroStrip {
            if (inBucket) AeroCommand(R.string.home, onNavigateHome) { AeroIcon("Computer") }
            Box {
              AeroChoice(R.string.sort) { sortExpanded = true }
              order()
            }
            Box(Modifier.weight(1f)) {
              if (!empty && state.kind != MediaKind.Audio) AeroChoice(R.string.storage_review, menu = false, click = onReview)
            }
            Box {
              AeroCommand(R.string.more_options, { moreExpanded = true }) { AeroIcon("GridView") }
              options()
            }
          }
        } else if (metro && !searchActive) {
          val title = stringResource(mediaTitleRes(state.kind))
          MetroHeading(if (inBucket) title else stringResource(R.string.app_name), if (inBucket) onCloseBucket else onBack)
          Text(
            state.selectedBucket?.name ?: title.lowercase(LocalResources.current.configuration.locales[0]),
            Modifier.padding(horizontal = 18.dp, vertical = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.displayMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
          )
        } else MediaBar(
          behavior = behavior,
          backdrop = backdrop,
          title = {
            if (searchActive) {
              val focus = remember { FocusRequester() }
              LaunchedEffect(Unit) { focus.requestFocus() }
              val field = if (LocalGlass.current) Modifier.crystal().padding(horizontal = 12.dp, vertical = 10.dp) else Modifier
              BasicTextField(
                value = state.query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = FmAppBarContent),
                cursorBrush = SolidColor(FmAppBarContent),
                modifier = Modifier.fillMaxWidth().then(field).focusRequester(focus).label(R.string.search),
                decorationBox = { innerTextField ->
                  Box {
                    if (state.query.isEmpty()) {
                      Text(
                        text = stringResource(R.string.media_search_hint),
                        color = FmSearchHint,
                        style = MaterialTheme.typography.bodyLarge,
                      )
                    }
                    innerTextField()
                  }
                },
              )
            } else if (gallery) {
              DotTitle(stringResource(mediaTitleRes(state.kind)))
            } else {
              Text(
                text = stringResource(mediaTitleRes(state.kind)),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          navigationIcon = {
            IconButton(
              onClick = { if (searchActive) closeSearch() else onBack() },
              modifier = Modifier.label(R.string.navigate_up),
            ) { BackArrowGlyph() }
          },
          actions = {
            if (searchActive) {
              IconButton(onClick = { closeSearch() }, modifier = Modifier.label(R.string.clear_search)) {
                CloseGlyph(tint = FmAppBarContent)
              }
            } else {
              if (!empty && state.kind != MediaKind.Audio) IconButton(onClick = onReview) {
                Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.storage_review))
              }
              IconButton(onClick = { searchActive = true }, modifier = Modifier.label(R.string.search)) { SearchGlyph() }
              Box {
                IconButton(onClick = { sortExpanded = true }, modifier = Modifier.label(R.string.sort)) { SortGlyph() }
                order()
              }
              Box {
                IconButton(onClick = { moreExpanded = true }, modifier = Modifier.label(R.string.more_options)) { MoreGlyph() }
                options()
              }
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = FmMediaBar,
            titleContentColor = FmAppBarContent,
            navigationIconContentColor = FmAppBarContent,
            actionIconContentColor = FmAppBarContent,
          ),
        )
        if (!metro && !aero && state.selectedBucket != null && !searchActive) {
          Breadcrumb(state.kind, state.selectedBucket.name, backdrop, onNavigateHome, onCloseBucket)
        }
        if (state.loading || state.busy) LoadingBar(Modifier.fillMaxWidth())
      }
    },
  ) { innerPadding ->
    val overlap = if (backdrop == null) 0.dp else innerPadding.calculateTopPadding()
    Box(
      modifier = Modifier.fillMaxSize().underlay(innerPadding, backdrop).consumeWindowInsets(innerPadding).imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      when {
        !state.hasAccess -> CenteredMessage(stringResource(R.string.permission_denied))
        empty && state.loading -> CenteredMessage(stringResource(R.string.loading))
        empty && state.query.isNotBlank() -> CenteredMessage(stringResource(R.string.no_search_results, state.query))
        empty -> CenteredMessage(stringResource(if (inBucket) R.string.media_empty_bucket else emptyRes(state.kind)))
        else -> LazyVerticalGrid(
          columns = when {
            columns > 0 -> GridCells.Fixed(columns)
            metro -> GridCells.Adaptive(if (albums) 136.dp else 72.dp)
            albums -> GridCells.Adaptive(144.dp)
            gallery -> GridCells.Adaptive(104.dp)
            else -> GridCells.Adaptive(96.dp)
          },
          state = grid,
          modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().onSizeChanged { width = it.width }.then(pinch),
          contentPadding = if (gallery && inBucket && !metro && !aero) PaddingValues(bottom = 8.dp)
          else PaddingValues(start = inset, top = overlap + 8.dp, end = inset, bottom = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(gap),
          verticalArrangement = Arrangement.spacedBy(if (gallery) gap else 12.dp),
        ) {
          if (inBucket) {
            items(state.items, key = { it.id }) { item ->
              MediaCell(item, state.kind, thumbnailSizePx, gallery, onOptions = onOptions) { onOpenItem(item) }
            }
          } else {
            items(state.buckets, key = { it.id }) { bucket ->
              MediaCell(bucket.cover, state.kind, thumbnailSizePx, gallery, bucket, onOptions) {
                if (searchActive) closeSearch()
                onOpenBucket(bucket.id)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MediaBar(
  behavior: TopAppBarScrollBehavior?,
  backdrop: LayerBackdrop?,
  title: @Composable () -> Unit,
  navigationIcon: @Composable () -> Unit,
  actions: @Composable RowScope.() -> Unit,
  colors: TopAppBarColors,
) {
  if (behavior == null) CompactBar(title, navigationIcon, actions, colors, backdrop)
  else MediumFlexibleTopAppBar(
    title = title, navigationIcon = navigationIcon, actions = actions,
    colors = colors, scrollBehavior = behavior,
  )
}

@Composable
private fun Breadcrumb(
  kind: MediaKind,
  name: String,
  backdrop: LayerBackdrop?,
  onHome: () -> Unit,
  onClose: () -> Unit,
) {
  val scroll = rememberScrollState()
  LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val glass = LocalGlass.current
  val strip = if (glass) Modifier.padding(horizontal = 12.dp, vertical = 4.dp).glass(backdrop) else Modifier
  Row(
    modifier = Modifier.fillMaxWidth().then(strip).horizontalScroll(scroll).padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onHome, modifier = Modifier.label(R.string.home)) { HomeBreadcrumbIcon() }
    ChevronRightGlyph(tint = FmMediaSubLabel)
    Surface(onClick = onClose, shape = RoundedCornerShape(24.dp), color = Color.Transparent) {
      Text(
        stringResource(mediaTitleRes(kind)),
        Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
        style = MaterialTheme.typography.labelLarge,
      )
    }
    ChevronRightGlyph(tint = FmMediaSubLabel)
    Surface(
      modifier = Modifier.crystal(selected = true), shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.secondaryContainer.panel(),
      contentColor = if (glass) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
      Text(name, Modifier.padding(horizontal = 12.dp, vertical = 14.dp), style = MaterialTheme.typography.labelLarge)
    }
  }
}

@Composable
private fun MediaCell(
  item: MediaItem,
  kind: MediaKind,
  sizePx: Int,
  gallery: Boolean,
  bucket: MediaBucket? = null,
  onOptions: (MediaItem, MediaBucket?) -> Unit,
  onClick: () -> Unit,
) {
  val touch = Modifier.combinedClickable(
    onClick = onClick,
    onLongClickLabel = stringResource(R.string.more_options),
    onLongClick = { onOptions(item, bucket) },
  )
  val metro = LocalMetro.current
  if (LocalAero.current) {
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().then(touch).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.fillMaxWidth().aspectRatio(if (kind == MediaKind.Video) 1.4f else 1f)) {
        val border = if (kind == MediaKind.Audio) Modifier else Modifier
          .border(1.dp, Color(0xFF8495A5)).padding(1.dp).border(3.dp, Color.White).padding(3.dp)
        if (bucket != null) {
          Box(Modifier.fillMaxSize().padding(start = 7.dp, bottom = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant))
        }
        MediaThumbnail(item, kind, sizePx, Modifier.fillMaxSize()
          .then(if (bucket != null) Modifier.padding(top = 8.dp, end = 7.dp) else Modifier).then(border))
      }
      Text(bucket?.name ?: item.name, Modifier.padding(top = 5.dp), style = type.bodyMedium,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis, color = FmMediaLabel)
      val detail = if (bucket != null) pluralStringResource(R.plurals.items_count, bucket.count, bucket.count)
        else if (item.durationMs > 0) formatDuration(item.durationMs) else null
      if (detail != null) Text(detail, style = type.bodySmall, color = FmMediaSubLabel)
    }
    return
  }
  if (!metro && gallery && bucket != null) {
    Column(
      Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .then(touch).padding(4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      MediaThumbnail(item, kind, sizePx, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
      Text(
        bucket.name, Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
        style = MaterialTheme.typography.bodyLarge, color = FmMediaLabel,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
      )
      val count = pluralStringResource(R.plurals.items_count, bucket.count, bucket.count)
      Text(
        String.format(LocalResources.current.configuration.locales[0], "%,d", bucket.count),
        Modifier.padding(bottom = 6.dp).clearAndSetSemantics { text = AnnotatedString(count) },
        style = MaterialTheme.typography.bodySmall, color = FmMediaSubLabel,
      )
    }
    return
  }
  val tile = if (gallery && bucket == null) touch.semantics { text = AnnotatedString(item.name) }
  else if (metro) touch
  else if (LocalGlass.current) {
    Modifier.crystal(RoundedCornerShape(20.dp)).then(touch)
      .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 10.dp)
  } else Modifier.clip(RoundedCornerShape(12.dp)).then(touch)
  Column(modifier = Modifier.fillMaxWidth().then(tile)) {
    Box(
      if (gallery || metro) Modifier.fillMaxWidth().aspectRatio(1f)
      else Modifier.fillMaxWidth().aspectRatio(if (kind == MediaKind.Video) 1.4f else 1f)
        .clip(RoundedCornerShape(if (bucket != null) 18.dp else 12.dp)),
    ) {
      MediaThumbnail(item, kind, sizePx, Modifier.fillMaxSize())
      if (metro && (bucket != null || item.durationMs > 0)) {
        val title = if (bucket != null) stringResource(R.string.media_bucket_title, bucket.name, bucket.count)
          else formatDuration(item.durationMs)
        val dense = bucket != null && sizePx <= 240
        val edge = if (dense) 4.dp else 7.dp
        Text(
          if (dense) bucket.name else title,
          Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .85f))))
            .padding(start = edge, end = edge, top = 18.dp, bottom = 5.dp)
            .clearAndSetSemantics { text = AnnotatedString(title) },
          style = when {
            dense -> MaterialTheme.typography.labelSmall
            bucket == null -> MaterialTheme.typography.bodySmall
            else -> MaterialTheme.typography.labelMedium
          },
          color = Color.White, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        )
      } else if (bucket != null) {
        MediaBadgeGlyph(
          badge = badgeFor(bucket.name),
          modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(24.dp),
        )
      } else if (item.durationMs > 0) {
        val duration = if (LocalGlass.current) Modifier.crystal(dark = true)
        else Modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
        Text(
          text = formatDuration(item.durationMs),
          color = Color.White,
          style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
          maxLines = 1,
          modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).then(duration)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
    if (gallery || metro && bucket != null) return@Column
    Spacer(Modifier.height(6.dp))
    Text(
      text = bucket?.name ?: item.name,
      color = FmMediaLabel,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.padding(horizontal = 4.dp),
    )
    if (bucket != null) {
      Text(
        text = pluralStringResource(R.plurals.items_count, bucket.count, bucket.count),
        color = FmMediaSubLabel,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 4.dp),
      )
    }
  }
}

@Composable
private fun MediaThumbnail(
  item: MediaItem,
  kind: MediaKind,
  sizePx: Int,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val inspection = LocalInspectionMode.current
  val uri = item.thumbnailUri
  val key = uri?.let { ThumbnailLoader.cacheKey(it, sizePx) }
  var bitmap by remember(key) {
    mutableStateOf(if (key != null) ThumbnailLoader.cached(key) else null)
  }
  LaunchedEffect(key, inspection) {
    // Previews (layoutlib) have no media decoders, so keep the placeholder there.
    if (!inspection && bitmap == null && uri != null) {
      bitmap = ThumbnailLoader.load(context, uri, sizePx)
    }
  }

  val metro = LocalMetro.current
  val background = if (metro) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest.panel()
  Box(
    modifier = modifier.background(background),
    contentAlignment = Alignment.Center,
  ) {
    val bmp: ImageBitmap? = bitmap
    if (bmp != null) {
      Image(
        bitmap = bmp,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else CompositionLocalProvider(LocalContentColor provides if (metro) Color.White else LocalContentColor.current) {
      MediaKindGlyph(kind = kind, modifier = Modifier.size(36.dp))
    }
  }
}

@Composable
private fun CenteredMessage(text: String) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = FmMediaSubLabel)
  }
}

private fun badgeFor(bucketName: String): MediaBadge {
  val n = bucketName.lowercase(Locale.ROOT)
  return when {
    n.contains("whatsapp") || n.contains("telegram") || n.contains("messenger") || n.contains("chat") -> MediaBadge.Chat
    n.contains("snaptube") || n.contains("snap") -> MediaBadge.Play
    n.contains("camera") || n.contains("dcim") || n.contains("screen") || n.contains("recorder") || n.contains("screenshot") -> MediaBadge.Camera
    else -> MediaBadge.Folder
  }
}

@StringRes
private fun mediaTitleRes(kind: MediaKind): Int = when (kind) {
  MediaKind.Image -> R.string.media_title_images
  MediaKind.Audio -> R.string.media_title_audio
  MediaKind.Video -> R.string.media_title_videos
}

@StringRes
private fun emptyRes(kind: MediaKind): Int = when (kind) {
  MediaKind.Image -> R.string.media_no_images
  MediaKind.Audio -> R.string.media_no_audio
  MediaKind.Video -> R.string.media_no_videos
}

private fun sortLabelRes(option: SortOption): Int = when (option) {
  SortOption.NameAsc -> R.string.sort_name_asc
  SortOption.NameDesc -> R.string.sort_name_desc
  SortOption.DateNewest -> R.string.sort_date_newest
  SortOption.DateOldest -> R.string.sort_date_oldest
  SortOption.SizeLargest -> R.string.sort_size_largest
  SortOption.SizeSmallest -> R.string.sort_size_smallest
  SortOption.CountMost -> R.string.sort_count_most
  SortOption.CountLeast -> R.string.sort_count_least
}

// ---------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------

private fun fakeBucket(id: String, name: String, count: Int, kind: MediaKind, baseTime: Long): MediaBucket {
  val mime = when (kind) {
    MediaKind.Image -> "image/jpeg"
    MediaKind.Audio -> "audio/mpeg"
    MediaKind.Video -> "video/mp4"
  }
  val items = List(count) { i ->
    MediaItem(
      id = (id.hashCode().toLong() and 0xFFFFFF) * 100 + i,
      uri = "content://preview/$id/$i",
      name = "$name ${i + 1}.${when (kind) {
        MediaKind.Image -> "jpg"
        MediaKind.Audio -> "mp3"
        MediaKind.Video -> "mp4"
      }}",
      path = null,
      bucketId = id,
      bucketName = name,
      sizeBytes = 1_500_000L + i * 230_000L,
      dateModified = baseTime - i * 86_400_000L,
      durationMs = if (kind == MediaKind.Image) 0L else (45_000L + i * 37_000L),
      mimeType = mime,
      albumArtUri = null,
    )
  }
  return MediaBucket(id = id, name = name, items = items)
}

private val previewVideoBuckets = listOf(
  fakeBucket("camera", "Camera", 35, MediaKind.Video, 1_722_528_000_000L),
  fakeBucket("whatsapp", "WhatsApp Video", 12, MediaKind.Video, 1_722_400_000_000L),
  fakeBucket("screen", "ScreenRecorder", 8, MediaKind.Video, 1_722_300_000_000L),
  fakeBucket("snaptube", "SnapTube Video", 6, MediaKind.Video, 1_722_200_000_000L),
  fakeBucket("doidegaba", "Doi Degeaba", 14, MediaKind.Video, 1_722_100_000_000L),
  fakeBucket("video", "Video", 1, MediaKind.Video, 1_722_000_000_000L),
  fakeBucket("downloads", "Downloads", 4, MediaKind.Video, 1_721_900_000_000L),
  fakeBucket("movies", "Movies", 3, MediaKind.Video, 1_721_800_000_000L),
  fakeBucket("instagram", "Instagram", 5, MediaKind.Video, 1_721_700_000_000L),
)

private val previewVideoItems = previewVideoBuckets.first().items

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaVideosPreview() {
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Video,
        loading = false,
        buckets = previewVideoBuckets,
        sort = SortOption.CountMost,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
    )
  }
}

/** Same Videos bucket page with the grid setting set to 2 columns. */
@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaVideosTwoColumnPreview() {
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Video,
        loading = false,
        buckets = previewVideoBuckets,
        sort = SortOption.CountMost,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
      gridColumns = 2,
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaVideoItemsPreview() {
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Video,
        loading = false,
        buckets = previewVideoBuckets,
        selectedBucket = previewVideoBuckets.first(),
        items = previewVideoItems,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaImagesPreview() {
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Image,
        loading = false,
        buckets = listOf(
          fakeBucket("camera", "Camera", 412, MediaKind.Image, 1_722_528_000_000L),
          fakeBucket("screenshots", "Screenshots", 96, MediaKind.Image, 1_722_400_000_000L),
          fakeBucket("whatsapp", "WhatsApp Images", 57, MediaKind.Image, 1_722_300_000_000L),
          fakeBucket("telegram", "Telegram", 31, MediaKind.Image, 1_722_200_000_000L),
          fakeBucket("pictures", "Pictures", 18, MediaKind.Image, 1_722_100_000_000L),
          fakeBucket("downloads", "Downloads", 9, MediaKind.Image, 1_722_000_000_000L),
        ),
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
    )
  }
}

private val previewAudioBuckets = listOf(
  fakeBucket("music", "Music", 12, MediaKind.Audio, 1_722_528_000_000L),
  fakeBucket("whatsapp", "WhatsApp Audio", 9, MediaKind.Audio, 1_722_400_000_000L),
  fakeBucket("recordings", "Recordings", 7, MediaKind.Audio, 1_722_300_000_000L),
  fakeBucket("ringtones", "Ringtones", 6, MediaKind.Audio, 1_722_200_000_000L),
  fakeBucket("notifications", "Notifications", 5, MediaKind.Audio, 1_722_100_000_000L),
  fakeBucket("alarms", "Alarms", 4, MediaKind.Audio, 1_722_000_000_000L),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaAudioPreview() {
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Audio,
        loading = false,
        buckets = previewAudioBuckets,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
    )
  }
}

/** Audio bucket contents are shown in the same 3-column grid as the other media categories. */
@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
fun MediaAudioItemsPreview() {
  val bucket = previewAudioBuckets.first()
  FileManagerTheme {
    MediaContent(
      state = MediaUiState(
        kind = MediaKind.Audio,
        loading = false,
        buckets = previewAudioBuckets,
        selectedBucket = bucket,
        items = bucket.items,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onNavigateHome = {},
      onOpenBucket = {},
      onCloseBucket = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
      onOpenItem = {},
    )
  }
}
