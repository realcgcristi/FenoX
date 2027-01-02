package com.local.filemanager.ui.browser

import androidx.compose.ui.semantics.onLongClick
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tag
import com.local.filemanager.data.Tags
import android.Manifest
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.local.filemanager.ui.viewer.QuickLook
import com.local.filemanager.ui.viewer.Scan
import androidx.compose.material.icons.rounded.VerticalSplit
import kotlinx.coroutines.CoroutineScope
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.local.filemanager.ui.theme.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Queue
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.LocalContentColor
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.ui.viewer.ImageOption
import com.local.filemanager.ui.viewer.imageAction
import com.local.filemanager.Browser
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.TabUnselected
import androidx.compose.runtime.DisposableEffect
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.Archives
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.CompressOutcome
import com.local.filemanager.data.EntryProperties
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.PasteIssue
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.playback.fileEntryToTrack
import com.local.filemanager.transfer.Progress
import com.local.filemanager.transfer.Transfer
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.analysis.SearchAll
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.BookmarkGlyph
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.CheckGlyph
import com.local.filemanager.ui.icons.CloseGlyph
import com.local.filemanager.ui.icons.CompressGlyph
import com.local.filemanager.ui.icons.CopyGlyph
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.FolderBadge
import com.local.filemanager.ui.icons.FolderThumbnail
import com.local.filemanager.ui.icons.StyledFolder
import com.local.filemanager.ui.icons.rememberFolder
import com.local.filemanager.ui.icons.HomeBreadcrumbIcon
import com.local.filemanager.ui.icons.InfoGlyph
import com.local.filemanager.ui.icons.MoreGlyph
import com.local.filemanager.ui.icons.OpenWithGlyph
import com.local.filemanager.ui.icons.PasteGlyph
import com.local.filemanager.ui.icons.RenameGlyph
import com.local.filemanager.ui.icons.SearchGlyph
import com.local.filemanager.ui.icons.SelectionCheckGlyph
import com.local.filemanager.ui.icons.SettingsGlyph
import com.local.filemanager.ui.icons.ShareGlyph
import com.local.filemanager.ui.icons.SortGlyph
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.media.reviewable
import com.local.filemanager.ui.icons.label
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.ui.theme.LocalGlass
import androidx.compose.foundation.border
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.veil
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.ui.theme.source
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.FmError
import com.local.filemanager.ui.theme.FmAppBar
import com.local.filemanager.ui.theme.DotMeter
import com.local.filemanager.ui.theme.DotTitle
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.bladeFrame
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.AeroAddress
import com.local.filemanager.ui.theme.AeroCommand
import com.local.filemanager.ui.theme.AeroButton
import com.local.filemanager.ui.theme.AeroDialog
import com.local.filemanager.ui.theme.AeroFrame
import com.local.filemanager.ui.theme.AeroOrb
import com.local.filemanager.ui.theme.AeroStrip
import com.local.filemanager.ui.theme.aeroItem
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.MetroBar
import com.local.filemanager.ui.theme.MetroButton
import com.local.filemanager.ui.theme.Matrix
import com.local.filemanager.ui.theme.Signal
import com.local.filemanager.ui.theme.FmAppBarContent
import com.local.filemanager.ui.theme.FmBarTrack
import com.local.filemanager.ui.theme.FmCardBg
import com.local.filemanager.ui.theme.FmChipBorder
import com.local.filemanager.ui.theme.FmDivider
import com.local.filemanager.ui.theme.FmSearchHint
import com.local.filemanager.ui.theme.FmPrimary
import com.local.filemanager.ui.theme.FmTextPrimary
import com.local.filemanager.ui.theme.FmTextSecondary
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.typescript
import com.local.filemanager.ui.viewer.viewable
import com.local.filemanager.ui.viewer.photoImage
import com.local.filemanager.ui.viewer.photoViewed
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

@Composable
internal fun BrowserScreen(
  tab: Browser,
  onReview: (List<FileEntry>) -> Unit,
  viewModel: BrowserViewModel,
  onDual: (String) -> Unit,
  onArchive: (String) -> Unit,
  trail: Trail,
  previous: (() -> Unit)?,
  next: (() -> Unit)?,
  onPreview: (String, List<FileEntry>) -> Unit,
  onEdit: (String) -> Unit,
  hidden: Boolean,
  onToggleHidden: () -> Unit,
  onBack: () -> Unit,
  onNavigateHome: () -> Unit,
  onOpenPath: (String) -> Unit,
  onPlayVideo: (uri: String, title: String) -> Unit,
  onPlayAudio: (tracks: List<AudioTrack>, startIndex: Int) -> Unit,
  bookmarkedPaths: List<String>,
  onAddBookmark: (String) -> Unit,
  onRemoveBookmark: (String) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val clipboard by FileClipboard.state.collectAsStateWithLifecycle()
  val transfers by TransferService.queue.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val resources = LocalResources.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var batch by remember { mutableStateOf<List<FileEntry>?>(null) }
  BatchActions(batch, state.busy, snackbarHostState, { batch = null }, viewModel::rename)
  var compress by remember(viewModel) { mutableStateOf(false) }
  if (compress) {
    val selected = state.selectedEntries
    ZipDialog(
      name = selected.singleOrNull()?.name ?: pluralStringResource(R.plurals.items_count, selected.size, selected.size),
      creating = true,
      dismiss = { compress = false },
    ) {
      compress = false
      viewModel.compressSelected(it)
    }
  }
  state.zipPasswordError?.let { wrong ->
    ZipDialog(
      name = state.selectedEntries.singleOrNull()?.name.orEmpty(),
      wrong = wrong,
      dismiss = viewModel::dismissPassword,
      submit = viewModel::extract,
    )
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }

  LaunchedEffect(viewModel) {
    TransferService.revision.drop(1).collect {
      if (!viewModel.uiState.value.busy) viewModel.refresh()
    }
  }

  LaunchedEffect(viewModel) {
    viewModel.events.collect { event ->
      snackbarHostState.currentSnackbarData?.dismiss()
      launch {
        val undo = (event as? BrowserEvent.Trashed)?.items?.takeIf { it.isNotEmpty() }
        val action = (event as? BrowserEvent.Renamed)?.action
        val retry = (event as? BrowserEvent.Extracted)?.takeIf { it.folder == null }
        val result = snackbarHostState.showSnackbar(
          message = browserEventMessage(context, event),
          actionLabel = when {
            retry != null -> resources.getString(R.string.folder_retry)
            undo != null || action != null -> resources.getString(R.string.editor_undo)
            else -> null
          },
          duration = if (undo != null || action != null || retry != null) {
            SnackbarDuration.Long
          } else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) {
          if (undo != null) viewModel.undo(undo)
          if (action != null) snackbarHostState.restore(context, action)
          if (retry != null && state.selectedPaths.singleOrNull() == retry.source) viewModel.extract()
        }
      }
    }
  }

  fun showMessage(text: String) {
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(message = text, duration = SnackbarDuration.Short)
    }
  }

  val sharePanel = LocalPanel.current
  fun shareSelected() {
    val selected = state.selectedEntries
    if (selected.size > 1 || selected.any { it.isDirectory }) {
      sharePanel { close -> ZipShare(selected, close) { viewModel.clearSelection() } }
      return
    }
    val files = selected.map { File(it.path) }
    if (files.isEmpty()) {
      showMessage(resources.getString(R.string.share_no_files))
      return
    }
    val intent = FileSharing.buildShareIntent(context, files)
    if (intent != null && runCatching { context.startActivity(intent) }.isSuccess) {
      viewModel.clearSelection()
    } else {
      showMessage(resources.getString(R.string.share_failed))
    }
  }

  fun open(entry: FileEntry) {
    if (entry.isDirectory) return
    val intent = FileSharing.buildOpenIntent(context, File(entry.path))
    if (intent != null && runCatching { context.startActivity(intent) }.isSuccess) {
      viewModel.clearSelection()
    } else {
      showMessage(resources.getString(R.string.open_with_failed))
    }
  }

  state.archive?.let { title ->
    AlertDialog(
      modifier = Modifier.popup(MaterialTheme.shapes.extraLarge),
      containerColor = FmCardBg.panel(),
      onDismissRequest = viewModel::cancelArchive,
      title = { Text(stringResource(title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          val selected = state.selectedEntries
          Text(
            selected.singleOrNull()?.name ?: pluralStringResource(R.plurals.items_count, selected.size, selected.size),
            maxLines = 2,
            overflow = TextOverflow.MiddleEllipsis,
          )
          LinearProgressIndicator(Modifier.fillMaxWidth())
        }
      },
      confirmButton = {
        ActionButton(onClick = viewModel::cancelArchive) { Text(stringResource(R.string.rename_cancel)) }
      },
    )
  }

  val isCurrentBookmarked = state.path in bookmarkedPaths
  fun toggleBookmark() {
    if (isCurrentBookmarked) {
      onRemoveBookmark(state.path)
      showMessage(resources.getString(R.string.bookmark_removed))
    } else {
      onAddBookmark(state.path)
      showMessage(resources.getString(R.string.bookmark_added))
    }
  }

  Locations(
    modifier, state.path, bookmarkedPaths,
    navigate = {
      viewModel.clearSelection()
      onOpenPath(it)
    },
  ) {
    BrowserContent(
      state = state,
      tab = tab,
      onDual = { onDual(state.path) },
      onReview = onReview,
      trail = trail,
      previous = previous,
      next = next,
      clipboard = if (transfers.any { it.matches(clipboard, state.path) }) FileClipboardState() else clipboard,
      snackbarHostState = snackbarHostState,
      onOpenPath = onOpenPath,
      onBack = onBack,
      onNavigateHome = onNavigateHome,
      onRefresh = { viewModel.refresh() },
      onQueryChange = { viewModel.setQuery(it) },
      onRecursive = viewModel::recursive,
      onMore = viewModel::more,
      onFilters = viewModel::filter,
      onArrivals = viewModel::arrivals,
      onClearSearch = viewModel::clearSearch,
      onSortChange = viewModel::setSort,
      onReset = viewModel::reset,
      onOpenFile = { entry ->
        if (photoImage(entry.path)) photoViewed(context, entry.path) else SettingsStore.get(context).visit(entry.path)
        if (!context.preferred(entry.path)) scope.openFile(entry, state.entries, onEdit, onPreview, onPlayVideo, onPlayAudio, onArchive, ::open)
      },
      onEdit = {
        viewModel.clearSelection()
        onEdit(it)
      },
      onCreate = viewModel::create,
      onSelectAll = viewModel::selectAll,
      onChoose = viewModel::choose,
      onInvert = viewModel::invert,
      grid = state.grid,
      onToggleGrid = viewModel::toggleGrid,
      measure = viewModel::measure,
      hidden = hidden,
      onToggleHidden = onToggleHidden,
      onRange = viewModel::range,
      onToggleEntry = { viewModel.toggleEntry(it) },
      onClearSelection = { viewModel.clearSelection() },
      onTransfer = { selection, path -> viewModel.transfer(context, selection, path) },
      onCopySelected = { viewModel.copySelected() },
      onCutSelected = { viewModel.cutSelected() },
      onPasteHere = {
        snackbarHostState.currentSnackbarData?.dismiss()
        viewModel.pasteHere(context)
      },
      onClearClipboard = { viewModel.clearClipboard() },
      onStartRename = { viewModel.startRename(it) },
      onBatch = { batch = state.selectedEntries },
      onShareSelected = { shareSelected() },
      onCopyPath = { path ->
        val manager = context.getSystemService(ClipboardManager::class.java)
        rememberCopy(context, listOf(path), true)
        manager?.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.properties_path), path))
        viewModel.clearSelection()
        if (android.os.Build.VERSION.SDK_INT < 33) showMessage(resources.getString(R.string.copied_path))
      },
      onOpenSelectedWith = { state.selectedEntries.singleOrNull()?.let(::open) },
      onRenameInputChange = { viewModel.setRenameInput(it) },
      onConfirmRename = { viewModel.confirmRename() },
      onDismissRename = { viewModel.dismissRenameDialog() },
      isCurrentBookmarked = isCurrentBookmarked,
      onStartDelete = { viewModel.startDelete() },
      onConfirmDelete = { viewModel.confirmDelete() },
      onDismissDelete = { viewModel.dismissDeleteDialog() },
      onToggleBookmark = { toggleBookmark() },
      onArchive = {
        viewModel.clearSelection()
        onArchive(it)
      },
      onExtract = { viewModel.extract() },
      onCompressSelected = { compress = true },
      onShowProperties = { viewModel.showProperties() },
      onDismissProperties = { viewModel.dismissPropertiesDialog() },
      onOpenSettings = {
        viewModel.clearSelection()
        onOpenSettings()
      },
    )
  }
}

internal fun CoroutineScope.openFile(
  entry: FileEntry,
  entries: List<FileEntry>,
  onEdit: (String) -> Unit,
  onPreview: (String, List<FileEntry>) -> Unit,
  onPlayVideo: (String, String) -> Unit,
  onPlayAudio: (List<AudioTrack>, Int) -> Unit,
  onArchive: (String) -> Unit,
  open: (FileEntry) -> Unit,
) {
  if (com.local.filemanager.playback.playlist(entry.name)) {
    launch {
      val tracks = com.local.filemanager.playback.readPlaylist(entry.path)
      if (tracks.isEmpty()) onEdit(entry.path) else onPlayAudio(tracks, 0)
    }
    return
  }
  if (com.local.filemanager.ui.viewer.readableDocument(entry.name)) return onPreview(entry.path, entries)
  if (Archives.suffix(entry.name).isNotEmpty()) return onArchive(entry.path)
  when (fileKindFor(entry.name)) {
    FileKind.Video -> launch {
      if (entry.name.endsWith(".ts", true) && typescript(entry.path)) onEdit(entry.path)
      else onPlayVideo(Uri.fromFile(File(entry.path)).toString(), entry.name)
    }
    FileKind.Audio -> {
      val queue = entries
        .filter { !it.isDirectory && fileKindFor(it.name) == FileKind.Audio }
        .map { fileEntryToTrack(it) }
      val uri = Uri.fromFile(File(entry.path)).toString()
      val index = queue.indexOfFirst { it.uri == uri }
      if (index >= 0) onPlayAudio(queue, index)
    }
    else -> when {
      editable(entry.name) -> onEdit(entry.path)
      viewable(entry.name) -> onPreview(entry.path, entries)
      else -> open(entry)
    }
  }
}

private fun browserEventMessage(context: Context, event: BrowserEvent): String = when (event) {
  is BrowserEvent.ClipboardChanged -> context.resources.getQuantityString(
    if (event.cut) R.plurals.cut_to_clipboard else R.plurals.copied_to_clipboard,
    event.count,
    event.count,
  )
  BrowserEvent.ClipboardCleared -> context.getString(R.string.clipboard_cleared)
  BrowserEvent.Busy -> context.getString(R.string.clipboard_busy)
  is BrowserEvent.Renamed -> when {
    event.failed > 0 -> context.getString(R.string.batch_failed, event.count, event.failed)
    event.count > 1 -> context.getString(R.string.batch_done, event.count)
    else -> context.getString(R.string.renamed_to, event.newName)
  }
  is BrowserEvent.Trashed -> if (event.failed > 0) context.getString(R.string.bin_failed, event.failed)
    else context.getString(R.string.bin_moved)
  is BrowserEvent.Restored -> if (event.failed > 0) context.getString(R.string.bin_undo_failed, event.failed)
    else context.getString(R.string.bin_restored)
  is BrowserEvent.Extracted -> event.folder?.let { context.getString(R.string.extracted, it) }
    ?: context.getString(R.string.extract_failed)
  is BrowserEvent.Compressed -> compressResultMessage(context, event.outcome)
}

private fun compressResultMessage(context: Context, outcome: CompressOutcome): String {
  val zipPath = outcome.zipPath ?: return context.getString(R.string.compress_failed)
  val done = context.getString(R.string.compress_done, File(zipPath).name)
  return if (outcome.failedCount > 0) {
    done + ", " + context.getString(R.string.paste_partial_failed, outcome.failedCount)
  } else {
    done
  }
}

@Composable
internal fun TransferBar(transfers: List<Transfer>, modifier: Modifier = Modifier) {
  val active = transfers.first()
  val progress by active.progress.collectAsStateWithLifecycle()
  var expanded by rememberSaveable { mutableStateOf(false) }
  val target = if (active.destination == Environment.getExternalStorageDirectory()) {
    stringResource(R.string.internal_storage)
  } else active.destination.name
  if (LocalAqua.current) {
    FinderTransfers(transfers, progress, status(active, progress), target, modifier)
    return
  }
  if (LocalAero.current) {
    AeroTransfers(transfers, progress, status(active, progress), target, modifier)
    return
  }
  Row(
    modifier.fillMaxWidth().ground().then(if (LocalXmb.current) Modifier.background(FmCardBg)
      else Modifier.padding(horizontal = 12.dp, vertical = 6.dp).crystal(RoundedCornerShape(28.dp)))
      .clickable(role = Role.Button, onClickLabel = stringResource(R.string.transfers)) { expanded = true }
      .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      if (LocalXmb.current) com.local.filemanager.ui.theme.Symbol(R.drawable.xmb_download, Modifier.size(34.dp))
      else Icon(Icons.Rounded.Queue, null)
      if (transfers.size > 1) Text(transfers.size.toString(), style = MaterialTheme.typography.labelSmall)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(progress.file, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(
        status(active, progress) + " · " + target,
        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
      )
      Meter(progress)
    }
    Controls(active, progress)
  }
  if (expanded) ActivityMenu({ expanded = false })
}

@Composable
internal fun ActivityMenu(dismiss: () -> Unit, more: @Composable () -> Unit = {}) {
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val clipboard by FileClipboard.state.collectAsStateWithLifecycle()
  val settings = SettingsStore.get(LocalContext.current)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val paused by settings.paused.collectAsStateWithLifecycle()
  val panel = LocalPanel.current
  val recent = LocalOpened.current
  val reconnect = LocalReconnect.current
  BrowserSheet(stringResource(R.string.file_activity), dismiss) {
    more()
    if (clipboard.isActive) Clipboard(clipboard, embedded = true)
    if (queue.isNotEmpty()) {
      val progress by queue.first().progress.collectAsStateWithLifecycle()
      Text(stringResource(R.string.transfers), style = MaterialTheme.typography.titleSmall)
      queue.forEachIndexed { index, transfer ->
        if (index > 0) HorizontalDivider()
        val current = index == 0
        val file = if (current) progress.file else File(transfer.clipboard.paths.first()).name
        Text(file, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        Text(transfer.destination.path, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        if (current) Meter(progress)
        val label = when {
          current -> status(transfer, progress)
          transfer.cut -> stringResource(R.string.transfer_queued_move, transfer.clipboard.count)
          else -> stringResource(R.string.transfer_queued_copy, transfer.clipboard.count)
        }
        val size = if (current && progress.total > 0) {
          "\n" + progress.bytes + if (!progress.paused && progress.speed > 0L)
            " · " + stringResource(R.string.copy_rate, formatSize(progress.speed)) else ""
        } else ""
        Text(label + size, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          Controls(transfer, progress.takeIf { current })
        }
      }
    }
    Option(R.string.workflow_picker, Icons.Rounded.PhoneAndroid) { dismiss(); panel { close -> Publications(close) } }
    if (!paused && settings.recording) {
      Option(R.string.workflow_attention, Icons.Rounded.Queue) { dismiss(); panel { close -> Attention(close, reconnect) } }
      Option(R.string.clips_title, Icons.Rounded.History) { dismiss(); panel { close -> ClipHistory(close) } }
      Option(R.string.transfer_history, Icons.Rounded.Queue) { dismiss(); panel { close -> CopyHistory(hidden, close) } }
      Option(R.string.undo_history, Icons.AutoMirrored.Rounded.Undo) { dismiss(); panel { close -> UndoHistory(hidden, close) } }
      if (recent !== noRecent) Option(R.string.recent_opened, Icons.Rounded.History) { dismiss(); recent() }
    } else Detail(stringResource(R.string.find_paused))
    if (!LocalGlass.current) TextButton(dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.properties_close)) }
  }
}

@Composable
private fun status(transfer: Transfer, progress: Progress): String = when {
  progress.finishing -> stringResource(R.string.transfer_finishing)
  progress.stopping -> stringResource(R.string.transfer_stopping)
  progress.paused -> stringResource(R.string.transfer_paused)
  progress.checking -> stringResource(R.string.verify_checking)
  else -> stringResource(transfer.label, progress.index + 1, progress.count ?: transfer.clipboard.count)
}

@Composable
private fun Meter(progress: Progress) {
  if (LocalDots.current && progress.total > 0) {
    DotMeter(progress.fraction, Modifier.fillMaxWidth().height(8.dp), !progress.paused && !progress.stopping)
  } else if (progress.total > 0 || progress.paused || progress.stopping) {
    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
  } else {
    LinearProgressIndicator(Modifier.fillMaxWidth())
  }
}

@Composable
internal fun Controls(transfer: Transfer, progress: Progress?) {
  ActiveOptions(transfer)
  if (progress == null) Prioritize(transfer)
  if (progress != null) {
    IconButton(onClick = { transfer.pause(!progress.paused) }, enabled = progress.controllable) {
      if (progress.paused) Icon(Icons.Rounded.PlayArrow, stringResource(R.string.transfer_resume))
      else Icon(Icons.Rounded.Pause, stringResource(R.string.player_pause))
    }
  }
  val cancel = stringResource(R.string.transfer_cancel, File(transfer.clipboard.paths.first()).name)
  IconButton(
    onClick = { TransferService.cancel(transfer) },
    enabled = progress?.controllable != false,
    modifier = Modifier.semantics { contentDescription = cancel },
  ) { CloseGlyph() }
}

@Composable
internal fun transferFeedback(active: Boolean): SnackbarHostState {
  PasteReview()
  val host = remember { SnackbarHostState() }
  val context = LocalContext.current
  val undoLabel = stringResource(R.string.editor_undo)
  var requested by rememberSaveable { mutableStateOf(false) }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(active) {
    if (active && !requested && Build.VERSION.SDK_INT >= 33 &&
      context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      delay(1000)
      if (lifecycle.currentState == Lifecycle.State.RESUMED && TransferService.queue.value.isNotEmpty()) {
        requested = true
        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }
  LaunchedEffect(host, lifecycle) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      TransferService.finished.collect { (result, retry, action) ->
        val answer = host.showSnackbar(
          message = pasteResultMessage(context, result, retry == FileClipboard.state.value),
          actionLabel = action?.let { undoLabel },
          withDismissAction = true,
          duration = if (action != null || result.stopped || result.failedCount > 0) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (action != null && answer == SnackbarResult.ActionPerformed) host.restore(context, action)
      }
    }
  }
  return host
}

private fun pasteResultMessage(context: Context, result: PasteResult, retry: Boolean): String {
  val failure = result.failed.firstOrNull()?.let { item ->
    val reason = when (item.issue) {
      PasteIssue.DestinationMissing -> context.getString(R.string.folder_missing)
      PasteIssue.NotFound -> context.getString(R.string.paste_error_not_found)
      PasteIssue.Changed -> context.getString(R.string.transfer_changed)
      PasteIssue.IntoItself -> context.getString(R.string.paste_error_into_itself)
      PasteIssue.CannotMove -> context.getString(R.string.paste_cannot_move)
      PasteIssue.PermissionDenied -> context.getString(R.string.paste_error_permission)
      PasteIssue.Failed -> context.getString(R.string.paste_error_failed)
    }
    File(item.path).name + " · " + reason
  }
  val parts = ArrayList<String>()
  if (result.pastedCount > 0) {
    parts += context.resources.getQuantityString(
      if (result.cut) R.plurals.paste_moved_done else R.plurals.paste_copied_done,
      result.pastedCount,
      result.pastedCount,
    )
    if (result.verified) parts += context.getString(R.string.verify_passed)
  }
  if (failure != null) {
    if (result.failedCount > 1) parts += context.getString(R.string.paste_partial_failed, result.failedCount)
    parts += failure
  }
  if (result.skipped.isNotEmpty()) parts += context.getString(R.string.paste_skipped, result.skipped.size)
  if (result.unchanged.isNotEmpty()) {
    parts += context.getString(R.string.paste_unchanged, result.unchanged.size)
  }
  if (result.stopped && retry) {
    val action = context.getString(if (result.cut) R.string.move_here else R.string.copy_here)
    parts += context.getString(R.string.transfer_stopped, action)
  } else if (result.stopped) {
    parts += context.getString(R.string.transfer_cancelled)
  }
  return if (parts.isEmpty()) context.getString(R.string.paste_error_failed) else parts.joinToString(". ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserContent(
  state: BrowserUiState,
  tab: Browser? = null,
  snackbarHostState: SnackbarHostState,
  onOpenPath: (String) -> Unit,
  onNavigateHome: () -> Unit,
  onRefresh: () -> Unit,
  onQueryChange: (String) -> Unit,
  onSortChange: (SortOption) -> Unit,
  onReset: () -> Unit = {},
  onDual: () -> Unit = {},
  onReview: (List<FileEntry>) -> Unit = {},
  trail: Trail = remember { Trail() },
  previous: (() -> Unit)? = null,
  next: (() -> Unit)? = null,
  clipboard: FileClipboardState = FileClipboardState(),
  onBack: () -> Unit = onNavigateHome,
  onOpenFile: (FileEntry) -> Unit = {},
  onRecursive: (Boolean) -> Unit = {},
  onMore: () -> Unit = {},
  onFilters: (Filters) -> Unit = {},
  onArrivals: (Boolean, String?) -> Unit = { _, _ -> },
  onClearSearch: () -> Unit = {},
  grid: Boolean = false,
  onToggleGrid: () -> Unit = {},
  measure: suspend (Boolean) -> Unit = {},
  hidden: Boolean = false,
  onToggleHidden: () -> Unit = {},
  onEdit: (String) -> Unit = {},
  onCreate: (Boolean) -> Unit = {},
  onSelectAll: () -> Unit = {},
  onChoose: (Set<String>) -> Unit = {},
  onInvert: () -> Unit = {},
  onRange: (Int, Int, Set<String>) -> Unit = { _, _, _ -> },
  onToggleEntry: (String) -> Unit = {},
  onClearSelection: () -> Unit = {},
  onTransfer: (FileClipboardState, String) -> Boolean = { _, _ -> false },
  onCopySelected: () -> Unit = {},
  onCutSelected: () -> Unit = {},
  onPasteHere: () -> Unit = {},
  onClearClipboard: () -> Unit = {},
  onStartRename: (FileEntry) -> Unit = {},
  onBatch: () -> Unit = {},
  onShareSelected: () -> Unit = {},
  onOpenSelectedWith: () -> Unit = {},
  onCopyPath: (String) -> Unit = {},
  onRenameInputChange: (String) -> Unit = {},
  onConfirmRename: () -> Unit = {},
  onDismissRename: () -> Unit = {},
  isCurrentBookmarked: Boolean = false,
  onStartDelete: () -> Unit = {},
  onConfirmDelete: () -> Unit = {},
  onDismissDelete: () -> Unit = {},
  onToggleBookmark: () -> Unit = {},
  onArchive: (String) -> Unit = {},
  onExtract: () -> Unit = {},
  onCompressSelected: () -> Unit = {},
  onShowProperties: () -> Unit = {},
  onDismissProperties: () -> Unit = {},
  onOpenSettings: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var preview by rememberSaveable(state.path) { mutableStateOf<String?>(null) }
  var origin by remember { mutableStateOf<Rect?>(null) }
  val thumbnails = remember(state.path) { mutableMapOf<String, LayoutCoordinates>() }
  fun inspect(entry: FileEntry) {
    origin = thumbnails[entry.path]?.takeIf { it.isAttached }?.boundsInWindow()
    preview = entry.path
  }
  preview?.let { start ->
    if (state.entries.isNotEmpty() || !state.loading && !state.searching) QuickLook(
      entries = state.entries,
      start = start,
      onDismiss = { preview = null },
      onOpen = {
        preview = null
        onOpenFile(it)
      },
      origin = origin,
      selected = state.selectedPaths,
      onSelect = onToggleEntry.takeUnless { state.busy || state.searching },
    )
  }
  var searchActive by rememberSaveable { mutableStateOf(false) }
  var sizes by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(sizes, state.path, state.sort, state.revision, state.recursive, state.query, state.filters, state.added) {
    measure(sizes)
  }
  val tabs = LocalTabs.current
  val reveal = LocalReveal.current
  val position = remember(tab) { tab?.let { tabs?.position(it) } }
  val list = rememberLazyGridState(position?.index ?: 0, position?.offset ?: 0)
  val browsing = state.hasAccess && !state.loading && state.error == null && !searchActive && !state.filtering
  if (tab != null && tabs != null && browsing) DisposableEffect(tab, list) {
    onDispose { if (list.isScrollInProgress) tabs.remember(tab, list) }
  }
  val store = SettingsStore.get(LocalContext.current)
  val compact by store.compact.collectAsStateWithLifecycle()
  val height by store.height.collectAsStateWithLifecycle()
  val tags by Tags.get(LocalContext.current).all.collectAsStateWithLifecycle()
  val collections = LocalTags.current
  var preferred by remember(state.path) { mutableIntStateOf(store.columns(state.path)) }
  var width by remember { mutableIntStateOf(0) }
  val density = LocalDensity.current
  val available = with(density) { width.toDp().value - 24f }
  val scale = density.fontScale.coerceAtLeast(1f)
  val limit = (available / (74f * scale)).toInt().coerceIn(2, 10)
  val default = (available / ((if (compact) 88f else 104f) * scale)).toInt().coerceIn(2, limit)
  val columns = if (preferred == 0) default else preferred.coerceIn(2, limit)
  fun resize(delta: Int) {
    if (!grid) {
      if (delta > 0) onToggleGrid()
      return
    }
    val count = (columns + delta).coerceIn(2, limit)
    if (count == columns) return
    preferred = count
    store.columns(state.path, count)
  }
  var sortExpanded by remember { mutableStateOf(false) }
  var moreExpanded by remember { mutableStateOf(false) }
  var history by rememberSaveable { mutableStateOf(false) }
  var organizing by remember { mutableStateOf(false) }
  val messages = rememberCoroutineScope()
  val local = LocalContext.current
  val resources = LocalResources.current
  val metro = LocalMetro.current
  val aero = LocalAero.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val newton = LocalConsole.current == Style.Newton
  val studio = LocalConsole.current?.takeIf { it.custom }
  val mobile65 = LocalConsole.current == Style.Mobile65
  val s60 = LocalConsole.current == Style.S60
  var covers by rememberSaveable(state.path) { mutableStateOf(false) }
  val details = if ((aero || aqua && LocalConsole.current == null) && !grid) remember(available, scale) { AeroColumns(available, scale) } else null
  val downloads = state.path == File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_DOWNLOADS).path
  val hint = !state.isRoot && !searchActive && !clipboard.isActive && when {
    aero || xmb || aqua -> downloads && state.added && state.sources.isNotEmpty()
    metro -> downloads
    else -> true
  }
  val anchor = position?.file
  var restored by rememberSaveable(tab) { mutableStateOf(false) }
  LaunchedEffect(tab, browsing) {
    if (tabs == null || tab == null || !browsing) return@LaunchedEffect
    if (!restored && tab.reveal == null && anchor != null) {
      val index = state.entries.indexOfFirst { it.path == anchor }
      if (index >= 0) list.scrollToItem(index + if (hint) 1 else 0, position?.offset ?: 0)
    }
    restored = true
    androidx.compose.runtime.snapshotFlow { list.isScrollInProgress }.collect { moving ->
      if (!moving && list.layoutInfo.totalItemsCount > 0) tabs.remember(tab, list)
    }
  }
  var landed by rememberSaveable(tab) { mutableStateOf(false) }
  var marked by remember(tab) { mutableStateOf<String?>(null) }
  LaunchedEffect(tab, state.loading) {
    val target = tab?.reveal ?: return@LaunchedEffect
    if (landed || state.loading) return@LaunchedEffect
    val index = state.entries.indexOfFirst { it.path == target }
    if (index < 0) {
      landed = true
      snackbarHostState.showSnackbar(resources.getString(R.string.paste_error_not_found))
    } else {
      list.scrollToItem(index + if (hint) 1 else 0)
      landed = true
      marked = target
      try {
        delay(2200)
      } finally {
        marked = null
      }
    }
  }
  val undoLabel = stringResource(R.string.editor_undo)
  var scanning by rememberSaveable(state.path) { mutableStateOf(tab?.scan == true) }
  if (scanning) Scan(File(state.path), { scanning = false }) { file ->
    scanning = false
    onRefresh()
    messages.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      val result = snackbarHostState.showSnackbar(
        resources.getString(R.string.editor_saved, file.name), resources.getString(R.string.quick_open), duration = SnackbarDuration.Long,
      )
      if (result == SnackbarResult.ActionPerformed) {
        onOpenFile(FileEntry(file.name, file.path, false, file.length(), file.lastModified()))
      }
    }
  }
  if (organizing) Organize(state.path, { organizing = false }) { message, action ->
    organizing = false
    onRefresh()
    messages.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      val result = snackbarHostState.showSnackbar(
        message, actionLabel = action?.let { undoLabel }, duration = SnackbarDuration.Long,
      )
      if (action != null && result == SnackbarResult.ActionPerformed) snackbarHostState.restore(local, action)
    }
  }
  var undoHistory by rememberSaveable { mutableStateOf(false) }
  if (undoHistory) UndoHistory(hidden) { undoHistory = false }
  var copyHistory by rememberSaveable { mutableStateOf(false) }
  if (copyHistory) CopyHistory(hidden) { copyHistory = false }
  var activity by rememberSaveable { mutableStateOf(false) }
  if (activity) ActivityMenu({ activity = false })
  if (history) {
    History(trail, state.path, previous, next, onOpenPath) { history = false }
  }

  val glass = LocalGlass.current
  val dots = LocalDots.current
  val metroTools = if (metro && !clipboard.isActive && state.hasAccess) tools(store) else emptyList()
  val backdrop = rememberGlass().takeIf {
    state.entries.isNotEmpty() && !searchActive && !state.busy && state.hasAccess && state.error == null
  }
  val keyboard = LocalSoftwareKeyboardController.current
  val deep = state.recursive && state.filtering
  var choosing by rememberSaveable(state.path) { mutableStateOf(false) }
  val selectionMode = choosing || state.selectedPaths.isNotEmpty()
  val pager = if (aqua && covers && !grid && !selectionMode && !searchActive &&
    state.entries.isNotEmpty() && state.hasAccess && state.error == null) {
    rememberPagerState(initialPage = (list.firstVisibleItemIndex - if (hint) 1 else 0)
      .coerceIn(0, state.entries.lastIndex)) { state.entries.size }
  } else null
  val motion = LocalMotion.current
  LaunchedEffect(choosing, state.selectedPaths.isEmpty(), state.entries.isEmpty()) {
    if (choosing && (state.selectedPaths.isNotEmpty() || state.entries.isEmpty())) choosing = false
  }
  fun cancelSelection() {
    choosing = false
    onClearSelection()
  }
  val writable = !state.busy && !state.searching && !state.loading && state.hasAccess && state.error == null
  val captions = labels(state.entries)
  val selectedEntries = remember(state.entries, state.selectedPaths) {
    if (state.selectedPaths.isEmpty()) emptyList() else state.selectedEntries
  }
  var reviewing by rememberSaveable(state.path, selectedEntries.isEmpty()) { mutableStateOf(false) }
  if (reviewing && selectedEntries.isNotEmpty()) {
    Selection(selectedEntries, state.path, onToggleEntry, onInvert) { reviewing = false }
  }

  var focusIndex by remember(state.entries) { mutableIntStateOf(-1) }
  var originIndex by remember(state.entries) { mutableIntStateOf(-1) }
  var extent by remember(state.entries) { mutableIntStateOf(-1) }
  var pane by rememberSaveable { mutableStateOf(false) }
  var importing by remember { mutableStateOf(false) }
  val drop = imports(state.path, writable && !selectionMode && !searchActive, importing) { importing = false }
    .then(if (writable && !searchActive) Modifier.landing(state.path) else Modifier)
  var panelWidth by remember { mutableIntStateOf(0) }
  val screen = with(density) { panelWidth.toDp().value.toInt() }.takeIf { it > 0 } ?: LocalConfiguration.current.screenWidthDp
  val short = LocalConfiguration.current.screenHeightDp < 420 * scale.coerceAtMost(1.3f)
  val narrow = screen < 290 * scale
  val collapse = narrow && !aero && !aqua
  val split = screen >= 680 * scale
  val side = if (split && pane && state.hasAccess && !state.loading && !searchActive) (screen / 3).dp else 0.dp
  val ipod = if (state.hasAccess && state.error == null) com.local.filemanager.ui.home.ipodGrid(
    list, state.entries.size, if (hint) 1 else 0, pager,
  ) { index ->
    val entry = state.entries[index]
    if (writable && (!selectionMode || state.included(entry.path) == null)) {
      focusIndex = index
      when {
        selectionMode -> onToggleEntry(entry.path)
        entry.isDirectory -> onOpenPath(entry.path)
        else -> onOpenFile(entry)
      }
    }
  } else null
  fun extend(index: Int) {
    if (index !in state.entries.indices) return
    if (originIndex < 0) {
      originIndex = state.entries.indexOfFirst { it.path in state.selectedPaths }.takeIf { it >= 0 }
        ?: focusIndex.takeIf { it >= 0 } ?: index
    }
    extent = index
    focusIndex = index
    onRange(originIndex, index, emptySet())
  }
  fun shift(direction: Int) {
    if (state.entries.isEmpty()) return
    val current = extent.takeIf { it >= 0 } ?: focusIndex.takeIf { it >= 0 }
      ?: state.entries.indexOfLast { it.path in state.selectedPaths }.takeIf { it >= 0 }
      ?: (list.firstVisibleItemIndex - if (hint) 1 else 0).coerceIn(state.entries.indices)
    if (originIndex < 0) originIndex = current
    val to = (current + direction * if (grid) columns else 1).coerceIn(state.entries.indices)
    extend(to)
    val index = to + if (hint) 1 else 0
    if (list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.requestScrollToItem(index)
  }
  LaunchedEffect(state.selectedPaths) {
    if (state.selectedPaths.size <= 1 && (extent < 0 || state.entries.getOrNull(extent)?.path !in state.selectedPaths)) {
      extent = -1
      originIndex = -1
    }
  }
  val secret = tabs != null && tabs.isPrivate(tabs.active)
  var commands by remember { mutableStateOf(false) }
  val panel = LocalPanel.current
  val picture = LocalPicture.current
  val binary = LocalHex.current
  val inbox = downloads && !secret && store.recording
  fun reviewDownloads() { panel { close -> Inbox(close) } }
  fun previewEntry(): FileEntry? {
    val index = (list.firstVisibleItemIndex - if (hint) 1 else 0).coerceAtLeast(0)
    val entry = if (selectionMode) selectedEntries.singleOrNull() else state.entries.getOrNull(focusIndex)
      ?: state.entries.asSequence().drop(index).firstOrNull { !it.isDirectory }
    return entry?.takeUnless { it.isDirectory }
  }
  fun peek() {
    previewEntry()?.let { inspect(it) }
  }
  val latest by rememberUpdatedState(state)
  fun fileTools() {
    panel { close ->
      FileTools(latest, onOpenPath, onChoose, close)
    }
  }
  val revealVersion = LocalReveal.current
  if (commands) Commands(tabs, store, onOpenPath, { commands = false }) {
    add(R.string.power_files) { fileTools() }
    add(R.string.file_activity) { activity = true }
    if (inbox) add(R.string.download_inbox, ::reviewDownloads)
    add(R.string.go_path) { panel { close -> Address(state.path, onOpenPath, close) } }
    if (state.entries.isNotEmpty()) {
      add(R.string.select_pattern) { panel { close -> SelectPattern(state.entries, onChoose, close) } }
      add(R.string.list_export) { panel { close -> FileList(selectedEntries.ifEmpty { state.entries }, close) } }
    }
    if (!secret && selectedEntries.isNotEmpty()) add(R.string.localsend) {
      panel { close -> LocalSend(selectedEntries, close) }
    }
    val single = selectedEntries.singleOrNull()
    val folder = single?.takeIf { it.isDirectory }?.path ?: state.path
    if (com.local.filemanager.ui.viewer.repository(File(folder))) {
      add(R.string.git_open) { panel { close -> com.local.filemanager.ui.viewer.Repository(File(folder), close) } }
    }
    if (single?.isDirectory == true || !selectionMode) {
      place(resources.getString(R.string.folder_style), folder, Icons.Rounded.Palette) {
        panel { close -> com.local.filemanager.ui.icons.FolderStyle(folder, close) }
      }
      place(resources.getString(R.string.checksums), folder, Icons.Rounded.Fingerprint) {
        panel { close -> com.local.filemanager.ui.viewer.Checksums(folder, close) }
      }
      if (!secret && writable) place(resources.getString(R.string.automation), folder, Icons.Rounded.Autorenew) {
        panel { close -> Automations(folder, close) }
      }
    }
    if (writable && (single?.isDirectory == true || !selectionMode)) {
      add(R.string.project_title) { panel { close -> ProjectReview(folder, false, close) } }
      add(R.string.project_links) { panel { close -> ProjectReview(folder, true, close) } }
      add(R.string.templates) { panel { close -> Templates(folder, close) } }
      add(R.string.folder_twins) { panel { close -> DuplicateFolders(folder, close) } }
      add(R.string.flatten_here) { panel { close -> Flatten(listOf(folder), close) } }
    }
    if (!secret) add(R.string.clips_title) { panel { close -> ClipHistory(close) } }
    if (!secret) add(R.string.snapshot_title) { panel { close -> Versions(folder, revealVersion, close) } }
    if (selectedEntries.isNotEmpty()) {
      if (writable) {
        add(R.string.action_rename) { single?.let(onStartRename) ?: onBatch() }
        add(R.string.action_copy, onCopySelected)
        add(R.string.action_cut, onCutSelected)
      }
      if (!secret && store.recording) add(R.string.shelf_add) {
        panel { close -> Shelf(selectedEntries.map { it.path }, revealVersion, close) }
      }
      add(R.string.action_properties, onShowProperties)
      add(if (selectedEntries.any { it.isDirectory }) R.string.share_zip else R.string.action_share, onShareSelected)
      if (single != null && !single.isDirectory) {
        add(R.string.quick_look) { peek() }
        add(R.string.edit_text_file) { onEdit(single.path) }
        add(R.string.hex_viewer) { binary(single.path) }
        add(R.string.image_as) { picture(single.path) }
        add(R.string.archive_browse) { onArchive(single.path) }
        if (writable && single.name.endsWith(".zip", true)) add(R.string.extract, onExtract)
        if (single.name.endsWith(".pdf", true)) {
          fun process(searchable: Boolean) {
            panel { close ->
              com.local.filemanager.ui.viewer.PdfProcess(File(single.path), searchable, close) {
                close()
                picture(it.path)
              }
            }
          }
          add(R.string.pdf_compress) { process(false) }
          add(R.string.pdf_searchable) { process(true) }
        }
      }
      if (writable) {
        add(R.string.action_compress, onCompressSelected)
        add(R.string.action_delete, onStartDelete)
      }
    } else {
      add(R.string.search) { searchActive = true }
      if (writable) {
        add(R.string.new_file) { onCreate(false) }
        add(R.string.paste_file) { panel { close -> PasteFile(state.path, close) } }
        add(R.string.new_folder) { onCreate(true) }
        add(R.string.file_import) { importing = true }
        add(R.string.scan_document) { scanning = true }
        add(R.string.organize_folder) { organizing = true }
        if (clipboard.isActive && clipboard.blocked(state.path) == null) add(R.string.action_paste_here, onPasteHere)
      }
      if (state.selectable) add(R.string.select_all, onSelectAll)
      add(R.string.refresh, onRefresh)
      add(if (isCurrentBookmarked) R.string.action_remove_bookmark else R.string.action_add_bookmark, onToggleBookmark)
      add(R.string.dual_panes, onDual)
      add(R.string.undo_history) { undoHistory = true }
    }
    val path = single?.takeIf { it.isDirectory }?.path ?: state.path
    if (split) add(R.string.pane_preview) { pane = !pane }
    add(R.string.folder_window) { window(local, path, secret) }
    if (tabs != null) {
      add(R.string.new_tab) { tabs.new(path, secret = secret) }
      add(R.string.tab_private) { tabs.new(path, secret = true) }
      if (tabs.canReopen) add(R.string.tab_reopen) { tabs.reopen() }
    }
    add(R.string.settings, onOpenSettings)
  }

  fun enabled(command: Command): Boolean {
    if (commands || activity || preview != null || reviewing || state.busy || state.renameDialog != null || state.deleteDialog != null ||
      sortExpanded || moreExpanded || history || undoHistory || copyHistory || organizing || scanning ||
      (searchActive && command != Command.Escape)) return false
    return when (command) {
      Command.ExtendUp, Command.ExtendDown -> state.entries.isNotEmpty()
      Command.Pane -> split
      Command.Peek -> previewEntry() != null
      Command.Search -> !selectionMode
      Command.Select -> state.selectable
      Command.Copy, Command.Cut, Command.Rename, Command.Trash -> selectionMode
      Command.Paste -> writable && !selectionMode && clipboard.isActive && clipboard.blocked(state.path) == null
      Command.Undo -> writable
      Command.Folder -> writable && !selectionMode
      Command.Up -> !state.isRoot
      Command.Forward -> next != null
      Command.Tab, Command.Private -> tabs != null
      Command.Close -> tabs != null && tabs.entries.any { it.tab == tabs.active }
      Command.Reopen -> tabs?.canReopen == true
      Command.Next, Command.Previous -> (tabs?.entries?.size ?: 0) > 1
      else -> true
    }
  }
  fun vim(event: android.view.KeyEvent): Boolean {
    if (searchActive || commands || state.busy || state.loading) return false
    val current = focusIndex.takeIf { it in state.entries.indices }
      ?: (list.firstVisibleItemIndex - if (hint) 1 else 0).coerceAtLeast(0)
    val file = state.entries.getOrNull(current)
    when (event.unicodeChar.toChar()) {
      ':' -> commands = true
      '/' -> searchActive = true
      'h' -> if (!state.isRoot) File(state.path).parent?.let(onOpenPath) else onNavigateHome()
      'l', '\n' -> if (file != null && !selectionMode) {
        if (file.isDirectory) onOpenPath(file.path) else onOpenFile(file)
      } else return false
      'v' -> if (file != null && writable) onToggleEntry(file.path) else return false
      'p' -> if (writable && clipboard.isActive && clipboard.blocked(state.path) == null) onPasteHere() else return false
      'j', 'k', 'g', 'G' -> {
        if (file == null) return false
        focusIndex = when (event.unicodeChar.toChar()) {
          'j' -> minOf(current + 1, state.entries.lastIndex)
          'k' -> maxOf(0, current - 1)
          'G' -> state.entries.lastIndex
          else -> 0
        }
        val slot = focusIndex + if (hint) 1 else 0
        if (list.layoutInfo.visibleItemsInfo.none { it.index == slot }) list.requestScrollToItem(slot)
      }
      else -> return false
    }
    return true
  }
  Shortcuts({ enabled(it) }, if (studio == Style.Vim) ({ event -> vim(event) }) else null) { command ->
    if (!enabled(command)) return@Shortcuts false
    when (command) {
      Command.ExtendUp -> shift(-1)
      Command.ExtendDown -> shift(1)
      Command.Pane -> pane = !pane
      Command.Actions -> commands = true
      Command.Peek -> peek()
      Command.Window -> window(local, state.path, secret)
      Command.Search -> searchActive = true
      Command.Select -> onSelectAll()
      Command.Copy -> onCopySelected()
      Command.Cut -> onCutSelected()
      Command.Paste -> onPasteHere()
      Command.Undo -> undoHistory = true
      Command.Folder -> onCreate(true)
      Command.Rename -> selectedEntries.singleOrNull()?.let(onStartRename) ?: onBatch()
      Command.Trash -> onStartDelete()
      Command.Refresh -> onRefresh()
      Command.Up -> File(state.path).parent?.takeUnless { state.isRoot }?.let(onOpenPath)
      Command.Back -> (previous ?: onBack)()
      Command.Forward -> next?.invoke()
      Command.Tab -> tabs?.new()
      Command.Reopen -> tabs?.reopen()
      Command.Private -> tabs?.new(state.path, secret = true)
      Command.Close -> tabs?.close()
      Command.Next -> tabs?.step(1)
      Command.Previous -> tabs?.step(-1)
      Command.Settings -> onOpenSettings()
      Command.Escape -> when {
        selectionMode -> cancelSelection()
        searchActive -> {
          onClearSearch()
          searchActive = false
        }
        else -> onBack()
      }
    }
    true
  }

  BackHandler(enabled = selectionMode) { cancelSelection() }
  BackHandler(enabled = !selectionMode && searchActive) {
    onClearSearch()
    searchActive = false
  }

  val path = @Composable {
    if (studio != null) StudioPath(studio, state, onNavigateHome, onOpenPath, { searchActive = true }, grid, onToggleGrid)
    else if (mobile65) Mobile65Path(state, onNavigateHome, onOpenPath)
    else if (s60) S60Path(state, onNavigateHome, onOpenPath)
    else if (newton) NewtonPath(state, onNavigateHome, onOpenPath)
    else if (aqua) FinderToolbar(
      if (state.isRoot) stringResource(R.string.internal_storage) else state.folderName,
      previous ?: onBack, next, grid, covers, { searchActive = true },
    ) { icons, flow ->
      covers = flow
      if (grid != icons) onToggleGrid()
    }
    if (aero) AeroPath(
      state, previous ?: onBack, next, { history = true }, onNavigateHome,
      { cancelSelection(); onOpenPath(it) }, { cancelSelection(); searchActive = true },
    )
    if (tabs != null && !searchActive && !short) {
      if (studio == Style.Tape) TapeTabs(tabs, state.path, store.recording && !secret)
      else if (tabs.entries.size > 1) TabStrip(tabs)
    }
    if (xmb) XmbPath(state, onNavigateHome, onOpenPath, grid, onToggleGrid)
    else if (metro) MetroPath(state, onNavigateHome, onOpenPath, grid, onToggleGrid)
    else if (!aero && !aqua) BreadcrumbBar(
      state = state,
      onNavigateHome = onNavigateHome,
      onSegmentClick = onOpenPath,
      searching = searchActive,
      backdrop = backdrop,
      grid = grid,
      onToggleGrid = onToggleGrid,
    )
  }
  val blades = LocalConsole.current == Style.Blades
  Scaffold(
    modifier = if (blades) modifier.bladeFrame(1) else modifier,
    containerColor = if (xmb || blades) Color.Transparent else if (glass || dots || metro || aero || aqua) MaterialTheme.colorScheme.surface else FmCardBg,
    snackbarHost = { if (aqua) FinderFeedback(snackbarHostState, true) else SnackbarHost(snackbarHostState) },
    topBar = {
      val inspecting = selectionMode && LocalConsole.current == Style.Next
      BrowserBar(
        selecting = selectionMode && (!searchActive || inspecting),
        searching = searchActive && !inspecting,
        backdrop = backdrop,
        path = path,
        folder = if (state.isRoot) stringResource(R.string.internal_storage) else state.folderName,
        finder = {
          if (newton) NewtonTitle(state.entries.size, onBack)
          else FinderPath(state, Modifier.weight(1f), onNavigateHome, onOpenPath)
        },
        title = {
          when {
            metro && !searchActive -> Text(
              if (state.isRoot) stringResource(R.string.metro_phone).lowercase(resources.configuration.locales[0])
              else state.folderName,
              style = when {
                short || narrow -> MaterialTheme.typography.titleLarge
                compact -> MaterialTheme.typography.headlineLarge
                else -> MaterialTheme.typography.displayMedium
              },
              maxLines = 1,
              overflow = TextOverflow.MiddleEllipsis,
            )
            selectionMode -> SelectionTitle(selectedEntries) { reviewing = true }
            searchActive -> {
              val focus = remember { FocusRequester() }
              LaunchedEffect(Unit) { focus.requestFocus() }
              BasicTextField(
                value = state.query,
                onValueChange = onQueryChange,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = FmAppBarContent),
                cursorBrush = SolidColor(FmAppBarContent),
                modifier = Modifier.fillMaxWidth().crystal().then(if (glass) Modifier.padding(horizontal = 12.dp, vertical = 13.dp) else Modifier).focusRequester(focus),
                decorationBox = { innerTextField ->
                  Box {
                    if (state.query.isEmpty()) {
                      Text(
                        text = stringResource(R.string.search_hint),
                        color = FmSearchHint,
                        fontSize = 16.sp,
                      )
                    }
                    innerTextField()
                  }
                },
              )
            }
            else -> {
              val title = if (state.isRoot) stringResource(R.string.internal_storage) else state.folderName
              if (studio == Style.Garmin) RouteTitle(title, state, onNavigateHome, onOpenPath, isCurrentBookmarked, onToggleBookmark)
              else if (dots) DotTitle(title) else Text(
                text = title,
                style = if (glass) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        },
        navigationIcon = {
          if (aero && searchActive && !selectionMode) {
            AeroOrb(true, R.string.navigate_up) {
              onClearSearch()
              searchActive = false
            }
          } else IconButton(
            onClick = when {
              selectionMode -> ::cancelSelection
              searchActive -> ({
                onClearSearch()
                searchActive = false
              })
              else -> onBack
            },
            modifier = Modifier.label(if (selectionMode) R.string.rename_cancel else R.string.navigate_up),
          ) {
            if (selectionMode) CloseGlyph(tint = FmAppBarContent) else BackArrowGlyph()
          }
        },
        actions = {
          when {
            selectionMode -> {
              if (LocalConsole.current == Style.Next) AquaTool(R.string.action_properties, onShowProperties, enabled = !state.busy) {
                com.local.filemanager.ui.icons.AquaIcon("details", Modifier.size(24.dp))
              }
              if (metro && !searchActive) SelectionTitle(selectedEntries) { reviewing = true }
              if (narrow) IconButton(onSelectAll, enabled = state.selectable && !state.allSelected) {
                Icon(Tool.Select.icon, stringResource(R.string.select_all))
              } else TextButton(
                enabled = state.selectable && !state.allSelected,
                onClick = onSelectAll,
              ) { Text(stringResource(R.string.select_all)) }
            }
            searchActive -> {
              IconButton(
                modifier = Modifier.label(R.string.clear_search),
                enabled = state.query.isNotEmpty() || state.filters.active,
                onClick = {
                  onClearSearch()
                  keyboard?.show()
                }
              ) {
                CloseGlyph(tint = FmAppBarContent)
              }
            }
            else -> {
              if (!aero && !aqua && !collapse && Tool.Search !in metroTools) IconButton(onClick = { searchActive = true }, modifier = Modifier.label(R.string.search)) {
                SearchGlyph()
              }
              Box {
                val order = stringResource(if (state.added) R.string.just_added else sortLabelRes(state.sort))
                if (aqua) AquaTool(R.string.sort, { sortExpanded = true }, selected = sortExpanded) { SortGlyph() }
                else if (aero) AeroChoice(R.string.sort, active = sortExpanded,
                  modifier = Modifier.widthIn(max = 108.dp).semantics { stateDescription = order }) { sortExpanded = true }
                else if (!collapse && Tool.Sort !in metroTools) IconButton(
                  onClick = { sortExpanded = true },
                  modifier = Modifier.label(R.string.sort).semantics { stateDescription = order },
                ) {
                  SortGlyph()
                }
                ActionMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                  SortOption.entries
                    .filter { it != SortOption.CountMost && it != SortOption.CountLeast }
                    .forEach { option ->
                      DropdownMenuItem(
                        modifier = Modifier.semantics { selected = !state.added && option == state.sort },
                        trailingIcon = { if (!state.added && option == state.sort) CheckGlyph() },
                        text = {
                          Text(
                            text = stringResource(sortLabelRes(option)),
                            fontWeight = if (!state.added && option == state.sort) FontWeight.SemiBold else FontWeight.Normal,
                          )
                        },
                        onClick = {
                          sortExpanded = false
                          list.requestScrollToItem(0)
                          onSortChange(option)
                        },
                      )
                    }
                  if (grid && width > 0) {
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                      IconButton(onClick = { resize(-1) }, enabled = columns > 2, modifier = Modifier.crystal()) {
                        Icon(Icons.Rounded.Remove, stringResource(R.string.fewer_columns))
                      }
                      Text(stringResource(R.string.media_grid_columns, columns), style = MaterialTheme.typography.labelLarge)
                      IconButton(onClick = { resize(1) }, enabled = columns < limit, modifier = Modifier.crystal()) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.more_columns))
                      }
                    }
                  }
                  HorizontalDivider()
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.reset_layout)) },
                    onClick = {
                      sortExpanded = false
                      list.requestScrollToItem(0)
                      preferred = 0
                      store.columns(state.path, 0)
                      onReset()
                    },
                  )
                }
              }
              if (aero) {
                AeroActions(Modifier.weight(1f), downloads, state, writable, arrivals = {
                  list.requestScrollToItem(0)
                  onArrivals(!state.added, null)
                }, folder = { onCreate(true) })
                AeroCommand(if (grid) R.string.list_view else R.string.grid_view, onToggleGrid) {
                  Icon(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView, null, Modifier.size(22.dp))
                }
              }
              Box {
                if (aqua) AquaTool(R.string.more_options, { moreExpanded = true }, selected = moreExpanded) { MoreGlyph() }
                else if (aero) AeroChoice(R.string.action_more, active = moreExpanded,
                  modifier = Modifier.widthIn(max = 108.dp).label(R.string.more_options)) { moreExpanded = true }
                else if (metroTools.isEmpty()) IconButton(onClick = { moreExpanded = true }, modifier = Modifier.label(R.string.more_options)) {
                  MoreGlyph()
                }
                ActionMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                  if (collapse) {
                    if (Tool.Search !in metroTools) DropdownMenuItem(
                      text = { Text(stringResource(R.string.search)) }, leadingIcon = { SearchGlyph() },
                      onClick = { moreExpanded = false; searchActive = true },
                    )
                    if (Tool.Sort !in metroTools) DropdownMenuItem(
                      text = { Text(stringResource(R.string.sort)) }, leadingIcon = { SortGlyph() },
                      onClick = { moreExpanded = false; sortExpanded = true },
                    )
                  }
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_actions)) },
                    leadingIcon = { SearchGlyph() },
                    onClick = {
                      moreExpanded = false
                      commands = true
                    },
                  )
                  if (split) DropdownMenuItem(
                    text = { Text(stringResource(R.string.pane_preview)) },
                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
                    trailingIcon = if (pane) ({ CheckGlyph() }) else null,
                    onClick = {
                      moreExpanded = false
                      pane = !pane
                    },
                  )
                  if (inbox) DropdownMenuItem(
                    text = { Text(stringResource(R.string.download_inbox)) },
                    leadingIcon = { Icon(Icons.Rounded.History, null) },
                    onClick = { moreExpanded = false; reviewDownloads() },
                  )
                  if (downloads && (xmb || aqua)) {
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.just_added)) },
                      leadingIcon = { if (xmb) com.local.filemanager.ui.theme.Symbol(R.drawable.xmb_whatsnew, Modifier.size(28.dp)) else Icon(Icons.Rounded.History, null) },
                      trailingIcon = if (state.added) ({ CheckGlyph() }) else null,
                      onClick = {
                        moreExpanded = false
                        list.requestScrollToItem(0)
                        onArrivals(!state.added, null)
                      },
                    )
                  }
                  if (state.hasAccess) {
                    DropdownMenuItem(
                      text = { Text(stringResource(if (downloads) R.string.smart_downloads else R.string.organize_folder)) },
                      leadingIcon = { Icon(Icons.Rounded.FolderSpecial, null) },
                      enabled = writable,
                      onClick = {
                        moreExpanded = false
                        organizing = true
                      },
                    )
                  }
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.power_files)) },
                    leadingIcon = { Icon(Icons.Rounded.DriveFileMove, null) },
                    onClick = {
                      moreExpanded = false
                      fileTools()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.new_folder)) },
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                    enabled = writable,
                    onClick = {
                      moreExpanded = false
                      onCreate(true)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.paste_file)) },
                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                    enabled = writable,
                    onClick = {
                      moreExpanded = false
                      panel { close -> PasteFile(state.path, close) }
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.new_file)) },
                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                    enabled = writable,
                    onClick = {
                      moreExpanded = false
                      onCreate(false)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.scan_document)) },
                    leadingIcon = { Icon(Icons.Rounded.DocumentScanner, null) },
                    enabled = writable,
                    onClick = {
                      moreExpanded = false
                      scanning = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.select_all)) },
                    enabled = state.selectable,
                    onClick = {
                      moreExpanded = false
                      onSelectAll()
                    },
                  )
                  if (state.entries.any { it.reviewable() }) DropdownMenuItem(
                    text = { Text(stringResource(R.string.storage_review)) },
                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
                    enabled = !state.busy,
                    onClick = {
                      moreExpanded = false
                      onReview(state.entries.filter { it.reviewable() })
                    },
                  )
                  HorizontalDivider()
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.tags)) },
                    leadingIcon = { Icon(Icons.Rounded.Sell, null) },
                    onClick = {
                      moreExpanded = false
                      collections()
                    },
                  )
                  if (tabs != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.tabs)) },
                    leadingIcon = { Icon(Icons.Rounded.Tab, null) },
                    onClick = {
                      moreExpanded = false
                      tabs.visible = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.dual_panes)) },
                    leadingIcon = { Icon(Icons.Rounded.VerticalSplit, null) },
                    enabled = writable,
                    onClick = {
                      moreExpanded = false
                      onDual()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.file_activity)) },
                    leadingIcon = { Icon(Icons.Rounded.Queue, null) },
                    onClick = { moreExpanded = false; activity = true },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.folder_history)) },
                    leadingIcon = { Icon(Icons.Rounded.History, null) },
                    onClick = {
                      moreExpanded = false
                      history = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.undo_history)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, null) },
                    enabled = !state.busy && state.hasAccess,
                    onClick = {
                      moreExpanded = false
                      undoHistory = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.transfer_history)) },
                    leadingIcon = { CopyGlyph() },
                    enabled = state.hasAccess,
                    onClick = {
                      moreExpanded = false
                      copyHistory = true
                    },
                  )
                  DropdownMenuItem(
                    modifier = Modifier.semantics { toggleableState = ToggleableState(sizes) },
                    text = { Text(stringResource(R.string.folder_sizes)) },
                    trailingIcon = { Checkbox(checked = sizes, onCheckedChange = null) },
                    onClick = {
                      moreExpanded = false
                      sizes = !sizes
                    },
                  )
                  DropdownMenuItem(
                    modifier = Modifier.semantics { toggleableState = ToggleableState(hidden) },
                    text = { Text(stringResource(R.string.show_hidden)) },
                    trailingIcon = { Checkbox(checked = hidden, onCheckedChange = null) },
                    onClick = {
                      moreExpanded = false
                      onToggleHidden()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(if (isCurrentBookmarked) R.string.action_remove_bookmark else R.string.action_add_bookmark)) },
                    leadingIcon = { BookmarkGlyph(filled = isCurrentBookmarked) },
                    onClick = {
                      moreExpanded = false
                      onToggleBookmark()
                    },
                  )
                  HorizontalDivider()
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings)) },
                    leadingIcon = { SettingsGlyph() },
                    onClick = {
                      moreExpanded = false
                      onOpenSettings()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.refresh)) },
                    onClick = {
                      moreExpanded = false
                      onRefresh()
                    },
                  )
                }
              }
            }
          }
        },
      )
    },
    bottomBar = {
      val dock = @Composable {
        if (selectionMode) {
          SelectionActionBar(
            backdrop = backdrop,
            selectedEntries = selectedEntries,
            clear = onClearSelection,
            onTransfer = onTransfer,
            onReview = {
              onClearSelection()
              onReview(selectedEntries.filter { it.reviewable() })
            },
            enabled = !state.busy && !state.searching && selectedEntries.isNotEmpty(),
            onCopy = onCopySelected,
            onCut = onCutSelected,
            onRename = { selectedEntries.singleOrNull()?.let(onStartRename) ?: onBatch() },
            onDelete = onStartDelete,
            onQuickShare = onShareSelected,
            onOpenWith = onOpenSelectedWith,
            onCopyPath = onCopyPath,
            onPreview = ::peek,
            onLocate = { path ->
              onClearSelection()
              reveal?.invoke(path) ?: File(path).parent?.let(onOpenPath)
            },
            folder = state.path,
            onEdit = onEdit,
            onArchive = onArchive,
            onExtract = onExtract,
            onCompress = onCompressSelected,
            onProperties = onShowProperties,
            onCommands = { commands = true },
          )
        } else if (clipboard.isActive) {
          Clipboard(clipboard, state.path, backdrop, writable, onClearClipboard, onPasteHere)
        } else if (!searchActive && state.hasAccess) {
          val recent = LocalOpened.current
          fun perform(tool: Tool) {
            when (tool) {
              Tool.Tabs -> tabs?.visible = true
              Tool.Folder -> onCreate(true)
              Tool.File -> onCreate(false)
              Tool.Panes -> onDual()
              Tool.Search -> searchActive = true
              Tool.Sort -> sortExpanded = true
              Tool.Select -> choosing = true
              Tool.Refresh -> onRefresh()
              Tool.Recent -> recent()
              Tool.Activity -> activity = true
              Tool.History -> history = true
              Tool.Settings -> onOpenSettings()
            }
          }
          val preferred = if (mobile65 || s60 || newton) {
            val names by store.toolbar.collectAsStateWithLifecycle()
            if (names == null) emptyList() else tools(store).mapNotNull { tool ->
              val enabled = when (tool) {
                Tool.Folder, Tool.File, Tool.Panes -> writable
                Tool.Select -> writable && state.entries.isNotEmpty()
                Tool.Tabs -> tabs != null
                Tool.Recent -> store.recording
                else -> true
              }
              if (enabled) com.local.filemanager.ui.home.DeskItem(stringResource(tool.title), tool.name.lowercase()) { perform(tool) }
              else null
            }
          } else emptyList()
          if (mobile65) {
            Mobile65Tools(state, list, writable, onOpenPath, onNavigateHome, onOpenSettings, { searchActive = true },
              { commands = true }, { undoHistory = true }, onToggleGrid, onCreate, { choosing = true },
              ::fileTools, onDual, { sortExpanded = true }, { moreExpanded = true }, previous ?: onBack, preferred)
          } else if (s60) {
            S60Tools(state, list, writable, onOpenPath, onNavigateHome, onOpenSettings, { searchActive = true },
              { commands = true }, { undoHistory = true }, onToggleGrid, onCreate, { choosing = true },
              ::fileTools, onDual, { sortExpanded = true }, { moreExpanded = true }, previous ?: onBack, preferred)
          } else if (newton) {
            NewtonTools(state, list, writable, onOpenPath, onNavigateHome, onOpenSettings, { searchActive = true },
              { commands = true }, { undoHistory = true }, onToggleGrid, onCreate, { choosing = true },
              ::fileTools, onDual, { sortExpanded = true }, { moreExpanded = true }, preferred)
          } else Toolbar(store, backdrop, writable, selectable = writable && state.entries.isNotEmpty(),
            menuOpen = moreExpanded, more = { moreExpanded = true }, perform = ::perform)
        }
      }
      if ((studio == Style.Kin || studio == Style.Courier) && !secret && state.hasAccess && !searchActive && !short) {
        Column(Modifier.fillMaxWidth().background(FmCardBg), horizontalAlignment = Alignment.CenterHorizontally) {
          com.local.filemanager.ui.home.Spot(checkNotNull(studio), selectedEntries)
          dock()
        }
      } else if (aero && (selectionMode || (!searchActive && !clipboard.isActive))) {
        Column(Modifier.fillMaxWidth().background(FmCardBg).navigationBarsPadding()) {
          if (!short && !searchActive && state.hasAccess && !state.loading && state.error == null) {
            AeroDetails(state, selectedEntries, onShowProperties)
          }
          dock()
        }
      } else dock()
    },
  ) { innerPadding ->
    val overlay = backdrop != null
    val floating = dots && state.hasAccess && !state.loading && !searchActive && !clipboard.isActive && state.entries.isNotEmpty()
    val direction = LocalLayoutDirection.current
    val insets = if (floating) PaddingValues(
      start = innerPadding.calculateStartPadding(direction),
      top = innerPadding.calculateTopPadding(),
      end = innerPadding.calculateEndPadding(direction),
    ) else innerPadding
    Column(
      modifier = Modifier.fillMaxSize().onSizeChanged { panelWidth = it.width }.then(drop).then(if (overlay) Modifier else Modifier.ground().padding(insets)).padding(end = side)
        .then(if (searchActive) Modifier.imePadding() else Modifier),
    ) {
      if (!glass && !metro && !aero && !xmb && !aqua && !(short && searchActive)) path()
      if (pager != null) FinderFlow(state.entries, pager, list, if (hint) 1 else 0, writable) { entry ->
        if (entry.isDirectory) onOpenPath(entry.path) else {
          origin = null
          preview = entry.path
        }
      }
      if (aqua && details != null && !searchActive && state.hasAccess && state.error == null) {
        FinderHead(state, details, enabled = !selectionMode && writable) {
          list.requestScrollToItem(0)
          onSortChange(it)
        }
      } else if (details != null && details.date > 0.dp && !searchActive && state.hasAccess && state.error == null) {
        AeroHead(state, details, enabled = !selectionMode && writable) {
          list.requestScrollToItem(0)
          onSortChange(it)
        }
      }
      if (searchActive) {
        Row(
          Modifier.fillMaxWidth().then(if (aqua) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = state.recursive,
            enabled = !selectionMode,
            onClick = { onRecursive(!state.recursive) },
            label = { Text(stringResource(R.string.search_subfolders)) },
            leadingIcon = { SelectionCheckGlyph(state.recursive, Modifier.size(18.dp)) },
          )
          val filters = state.filters
          SearchChoice(SearchType.entries, filters.type, { it.label }, R.string.search_all_types, enabled = !selectionMode) {
            onFilters(filters.copy(type = it))
          }
          SearchChoice(Modified.entries, filters.modified, { it.label }, R.string.search_any_time, enabled = !selectionMode) {
            onFilters(filters.copy(modified = it))
          }
        }
        if (state.filtering) {
          Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
              if (state.searching) stringResource(R.string.search_scanning)
              else pluralStringResource(R.plurals.items_count, state.entries.size, state.entries.size),
              Modifier.weight(1f).padding(vertical = 4.dp),
              style = MaterialTheme.typography.labelLarge,
              color = FmTextSecondary,
            )
            SearchAll(state.query, state.filters)
          }
        }
        if (state.skipped) {
          Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(stringResource(R.string.search_skipped), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            com.local.filemanager.ui.analysis.SkippedButton(state.skips)
            TextButton(onClick = onRefresh, modifier = Modifier.crystal()) { Text(stringResource(R.string.folder_retry)) }
          }
        }
        if (state.truncated) TextButton(onClick = onMore, enabled = !state.searching) {
          Text(stringResource(R.string.find_more))
        }
      }
      if (deep && remember(state.entries) { state.entries.any { it.isDirectory } }) {
        Text(
          stringResource(R.string.folder_contents),
          Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      if (state.busy || state.measuring || state.searching || state.loading && state.entries.isNotEmpty()) {
        LinearProgressIndicator(
          modifier = Modifier
            .fillMaxWidth()
            .height(3.dp),
          color = FmPrimary,
          trackColor = FmBarTrack,
        )
      }
      StepColumns(state, hidden, onNavigateHome, onOpenPath) {
      val navigate = !searchActive && !selectionMode && !state.busy
      StudioPull(studio, { !list.canScrollBackward }, navigate, writable, onRefresh, { onCreate(true) }, { searchActive = true }) {
      val folders = Modifier.fillMaxSize().swipe(previous.takeIf { navigate }, next.takeIf { navigate }).aeroView(grid)
      when {
        !state.hasAccess -> Column(
          Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Text(stringResource(R.string.permission_denied))
          ActionButton(onClick = onNavigateHome) { Text(stringResource(R.string.home)) }
        }
        (state.loading || state.searching) && state.entries.isEmpty() ->
          Loading(if (grid) columns else 1, compact, Modifier.onSizeChanged { width = it.width })
        state.error != null -> Column(
          Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Text(stringResource(if (state.error == FolderError.Missing) R.string.folder_missing else R.string.folder_unreadable))
          ActionButton(onClick = onRefresh, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.folder_retry)) }
          TextButton(modifier = Modifier.crystal(), onClick = onNavigateHome) { Text(stringResource(R.string.home)) }
        }
        state.entries.isEmpty() -> Column(
          folders.verticalScroll(rememberScrollState()).padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          if (state.filtering) {
            if (!state.skipped && !state.truncated) {
              Text(if (state.query.isBlank()) stringResource(R.string.search_no_match)
                else stringResource(R.string.no_search_results, state.query))
            }
            TextButton(modifier = Modifier.crystal(), onClick = { onClearSearch() }) { Text(stringResource(R.string.clear_search)) }
          } else {
            Text(stringResource(R.string.empty_folder))
            TextButton(modifier = Modifier.crystal(), onClick = { onCreate(true) }, enabled = !state.busy) { Text(stringResource(R.string.new_folder)) }
          }
        }
        else -> Box(folders) {
          val inset = grid || glass || dots
          LazyVerticalGrid(
            state = list,
            columns = GridCells.Fixed(if (grid) columns else 1),
            modifier = Modifier.fillMaxSize().onSizeChanged { width = it.width }.source(backdrop)
              .pinch { step, _ -> resize(step) }
              .then(if (newton) Modifier.lasso(list, state, grid, onChoose, onCopySelected)
                else Modifier.range(list, state, inset, onRange)).then(if (glass) {
                if (overlay) Modifier.ground() else Modifier
              } else if (dots || metro || aero || xmb || aqua) Modifier else Modifier.background(FmCardBg)),
            verticalArrangement = Arrangement.spacedBy(when {
              metro && grid -> 8.dp
              dots -> if (grid) 4.dp else 0.dp
              glass && grid -> 8.dp
              else -> 0.dp
            }),
            horizontalArrangement = Arrangement.spacedBy(when {
              dots && grid -> 4.dp
              (glass || metro) && grid -> 8.dp
              else -> 0.dp
            }),
            contentPadding = PaddingValues(
              start = if (inset) 12.dp else 0.dp,
              end = if (inset) 12.dp else 0.dp,
              top = if (overlay) innerPadding.calculateTopPadding() + 10.dp else if (aqua && !grid) 0.dp else if (dots || aero) 4.dp else 10.dp,
              bottom = if (overlay || floating) innerPadding.calculateBottomPadding() + 12.dp else 10.dp,
            ),
          ) {
            if (hint) {
              item(span = { GridItemSpan(maxLineSpan) }) {
                if (downloads) {
                  Arrivals(state, if (dots) 0 else if (inset) 4 else 16, !state.busy && !selectionMode, if (inbox) ::reviewDownloads else null) { active, source ->
                    list.requestScrollToItem(0)
                    onArrivals(active, source)
                  }
                } else Box(Modifier.padding(start = if (inset) 8.dp else 20.dp, end = 12.dp, bottom = 8.dp)) {
                  for (active in listOf(false, true)) {
                    Text(
                      stringResource(if (active) R.string.range_hint else R.string.selection_hint),
                      if (selectionMode == active) Modifier else Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = 0f },
                      color = FmTextSecondary,
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                }
              }
            }
            itemsIndexed(state.entries, key = { _, entry -> entry.path }) { index, entry ->
              val grouped = state.added && !grid && !deep
              val day = if (grouped) entry.received?.let(::formatDate) else null
              val section = if (grouped && !entry.isDirectory) {
                val previous = state.entries.getOrNull(index - 1)?.received?.let(::formatDate)
                if (index == 0 || day != previous) day ?: stringResource(R.string.properties_modified) else null
              } else null
              val ancestor = if (selectionMode) state.included(entry.path) else null
              val focused = xmb && !grid && remember(list, index, hint) {
                androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex == index + if (hint) 1 else 0 }
              }.value
              FileRow(
                shorthand = captions[entry.path],
                number = index + 1,
                desktop = if (!writable || ancestor != null) Modifier else Modifier
                  .then(if (entry.isDirectory) Modifier.landing(entry.path) { onOpenPath(entry.path) } else Modifier)
                  .mouse(
                  focus = { focusIndex = index }, range = { extend(index) },
                  toggle = {
                    extent = -1
                    originIndex = index
                    focusIndex = index
                    onToggleEntry(entry.path)
                  },
                  menu = {
                    if (entry.path !in state.selectedPaths) onRange(index, index, emptySet())
                    focusIndex = index
                    commands = true
                  },
                ),
                focused = focused || pager?.currentPage == index || ipod == index || studio == Style.Vim && focusIndex == index,
                striped = index % 2 == 1,
                section = section,
                first = index == 0 || section != null,
                last = index == state.entries.lastIndex ||
                  ((glass || dots) && grouped && day != state.entries.getOrNull(index + 1)?.received?.let(::formatDate)),
                marked = marked == entry.path,
                added = state.added && !deep,
                tags = tags,
                enabled = !state.busy && !state.searching,
                included = ancestor?.let { stringResource(R.string.included_in, File(it).name) },
                entry = entry,
                grid = grid,
                compact = compact,
                height = height,
                wide = !grid && available >= 490f * scale,
                columns = details,
                parent = if (deep) {
                  val relative = entry.path.removePrefix(state.path + "/").substringBeforeLast('/', "")
                  relative.ifEmpty { if (state.isRoot) stringResource(R.string.internal_storage) else state.folderName }
                } else null,
                sizes = sizes,
                measured = state.measured[entry.path],
                captured = !state.added && state.sort == SortOption.Captured,
                sizing = sizes && !state.recursive && state.sort in setOf(SortOption.SizeLargest, SortOption.SizeSmallest),
                measuring = state.measuring,
                hidden = hidden,
                revision = state.revision,
                selectionMode = selectionMode,
                selected = ancestor != null || entry.path in state.selectedPaths,
                onClick = {
                  if (!state.busy) {
                    when {
                      selectionMode -> onToggleEntry(entry.path)
                      pager != null && pager.currentPage != index -> messages.launch { pager.focus(index, motion) }
                      entry.isDirectory -> onOpenPath(entry.path)
                      side > 0.dp && focusIndex != index -> focusIndex = index
                      else -> onOpenFile(entry)
                    }
                  }
                },
                onSelect = { onToggleEntry(entry.path) },
                thumbnails = thumbnails,
                onQuickLook = { inspect(entry) },
              )
            }
          }
          FastScroll(
            list, state.entries, if (state.added && !deep) SortOption.DateNewest else state.sort, if (hint) 1 else 0,
            state.measured,
            Modifier.align(Alignment.TopEnd).then(when {
              overlay -> Modifier.padding(innerPadding)
              floating -> Modifier.padding(bottom = innerPadding.calculateBottomPadding())
              else -> Modifier
            }),
          )
        }
      }
      }
      }
    }
    if (side > 0.dp) {
      val visible = (list.firstVisibleItemIndex - if (hint) 1 else 0).coerceAtLeast(0)
      val item = selectedEntries.singleOrNull() ?: state.entries.getOrNull(focusIndex)
        ?: state.entries.getOrNull(visible)
      Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.CenterEnd) {
        SidePreview(item?.takeUnless { it.isDirectory }, Modifier.width(side).fillMaxHeight(),
          { pane = false }, onOpenFile)
      }
    }
    if (newton && writable && clipboard.isActive && !selectionMode && !searchActive) {
      Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.CenterEnd) {
        NewtonClip(clipboard, state.path)
      }
    }
  }

  val renameDialog = state.renameDialog
  if (renameDialog != null) {
    RenameDialog(
      dialog = renameDialog,
      parent = if (deep) File(renameDialog.path).parent?.removePrefix(state.path)?.trimStart('/') else null,
      busy = state.busy || state.searching,
      onNameChange = onRenameInputChange,
      onConfirm = onConfirmRename,
      onDismiss = onDismissRename,
    )
  }

  val deleteDialog = state.deleteDialog
  if (deleteDialog != null) {
    DeleteDialog(
      dialog = deleteDialog,
      busy = state.busy,
      onConfirm = onConfirmDelete,
      onDismiss = onDismissDelete,
    )
  }

  val propertiesDialog = state.propertiesDialog
  if (propertiesDialog != null) {
    PropertiesDialog(
      dialog = propertiesDialog,
      onDismiss = onDismissProperties,
    )
  }
}

@Composable
private fun Loading(columns: Int, compact: Boolean, modifier: Modifier) {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(170L)
    visible = true
  }
  if (!visible) return
  val shape = RoundedCornerShape(14.dp)
  val fill = FmTextPrimary.copy(alpha = 0.075f)
  val title = stringResource(R.string.loading)
  LazyVerticalGrid(
    columns = GridCells.Fixed(columns),
    modifier = modifier.fillMaxSize().progressSemantics().semantics { contentDescription = title },
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 22.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    userScrollEnabled = false,
  ) {
    items(24) { index ->
      if (columns == 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Spacer(Modifier.size(if (compact) 34.dp else 44.dp).background(fill, shape))
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.fillMaxWidth(0.35f + 0.13f * (index % 4)).height(14.dp).background(fill, shape))
            Spacer(Modifier.fillMaxWidth(0.22f).height(10.dp).background(fill, shape))
          }
        }
      } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Spacer(Modifier.fillMaxWidth().aspectRatio(1f).background(fill, shape))
          Spacer(Modifier.fillMaxWidth(0.65f).height(12.dp).background(fill, shape))
        }
      }
    }
  }
}

@Composable
internal fun <T> SearchChoice(
  options: List<T>, value: T, label: (T) -> Int, reset: Int, enabled: Boolean = true, onSelect: (T) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  val keyboard = LocalSoftwareKeyboardController.current
  Box {
    FilterChip(
      selected = value != options.first(),
      enabled = enabled,
      onClick = {
        keyboard?.hide()
        expanded = true
      },
      label = { Text(stringResource(label(value))) },
      trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
    )
    ActionMenu(expanded, { expanded = false }) {
      options.forEachIndexed { index, option ->
        DropdownMenuItem(
          modifier = Modifier.semantics { selected = option == value },
          text = { Text(stringResource(if (index == 0) reset else label(option))) },
          trailingIcon = { if (option == value) CheckGlyph() },
          onClick = {
            expanded = false
            onSelect(option)
          },
        )
      }
    }
  }
}

@Composable
private fun BrowserBar(
  selecting: Boolean,
  searching: Boolean,
  backdrop: LayerBackdrop?,
  path: @Composable () -> Unit,
  folder: String,
  finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit,
  navigationIcon: @Composable () -> Unit,
  actions: @Composable RowScope.() -> Unit,
) {
  if (LocalConsole.current == Style.Ps4 || LocalConsole.current == Style.Switch)
    return GameBar31(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (LocalConsole.current.windowed) return WindowBar(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (LocalAqua.current) {
    val console = LocalConsole.current
    val top = when (console) {
      Style.Luna -> Color(0xff1958cb)
      Style.Ios6 -> Color(0xff344969)
      Style.Walkman -> Color(0xff812200)
      Style.Sense, Style.Ps2, Style.Ipod -> Color.Black
      else -> Color.Transparent
    }
    val header = Modifier.fillMaxWidth().background(top).statusBarsPadding()
    Column(if (console == Style.Ipod) header.background(MaterialTheme.colorScheme.surface) else header) {
      if (console == Style.Ipod) com.local.filemanager.ui.home.IpodTitle(folder)
      if (console == null || console == Style.Vita) AquaTitle(folder)
      if (!selecting && !searching) path()
      AquaBar {
        if (searching || selecting) {
          navigationIcon()
          val field = if (!searching) Modifier else Modifier.background(MaterialTheme.colorScheme.surface, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(.65f), CircleShape)
            .heightIn(min = 34.dp).padding(horizontal = 12.dp, vertical = 5.dp)
          Box(Modifier.weight(1f).then(field), contentAlignment = Alignment.CenterStart) { title() }
        } else finder()
        actions()
      }
    }
    return
  }
  if (LocalXmb.current) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp)) {
      Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        navigationIcon()
        Box(Modifier.weight(1f)) { title() }
        actions()
      }
      if (!searching) path()
    }
    return
  }
  if (LocalAero.current) {
    Column {
      if (searching) {
        AeroFrame {
          navigationIcon()
          AeroAddress(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).padding(start = 9.dp)) { title() }
            actions()
          }
        }
      } else {
        path()
        AeroStrip {
          if (selecting) {
            navigationIcon()
            Box(Modifier.weight(1f)) { title() }
          }
          actions()
        }
      }
    }
    return
  }
  if (LocalMetro.current) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 4.dp)) {
      Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) { path() }
        navigationIcon()
      }
      val header = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 8.dp)
      if (selecting) {
        FlowRow(header, horizontalArrangement = Arrangement.SpaceBetween) {
          Box(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)) { title() }
          Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
      } else Row(header, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { title() }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
      }
    }
    return
  }
  if (!LocalGlass.current) {
    TopAppBar(
      title = title,
      navigationIcon = navigationIcon,
      actions = actions,
      colors = TopAppBarDefaults.topAppBarColors(
        containerColor = FmAppBar,
        titleContentColor = FmAppBarContent,
        navigationIconContentColor = FmAppBarContent,
        actionIconContentColor = FmAppBarContent,
      ),
    )
    return
  }
  Column(Modifier.fillMaxWidth().veil(backdrop).statusBarsPadding()) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.glass(backdrop)) { navigationIcon() }
      Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { title() }
      Row(Modifier.glass(backdrop), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
    path()
  }
}

@Composable
private fun SelectionTitle(files: List<FileEntry>, review: () -> Unit) {
  val count = files.size
  val metro = LocalMetro.current
  val available = count > 0
  Row(
    Modifier.outbound(files, review).then(if (metro) Modifier.widthIn(max = 140.dp) else Modifier)
      .heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.weight(1f, fill = false)) {
      if (LocalDots.current) DotCount(count) else Text(
        stringResource(R.string.selected_count, count),
        style = when {
          metro -> MaterialTheme.typography.bodyMedium
          LocalAqua.current -> MaterialTheme.typography.titleSmall
          LocalGlass.current -> MaterialTheme.typography.titleMedium
          else -> MaterialTheme.typography.titleLarge
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (available) Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(20.dp))
  }
}

@Composable
private fun DotCount(count: Int) {
  val label = stringResource(R.string.selected_count, count)
  val number = count.toString()
  val first = label.startsWith("$number ")
  if (!first && !label.endsWith(" $number")) {
    Text(label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    return
  }
  Row(
    Modifier.clearAndSetSemantics { contentDescription = label },
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (first) Matrix(number, 19.sp, number)
    Text(
      if (first) label.removePrefix("$number ") else label.removeSuffix(" $number"),
      Modifier.weight(1f, fill = false),
      style = MaterialTheme.typography.titleLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (!first) Matrix(number, 19.sp, number)
  }
}

@Composable
private fun SelectionActionBar(
  clear: () -> Unit,
  onTransfer: (FileClipboardState, String) -> Boolean,
  onReview: () -> Unit,
  backdrop: LayerBackdrop?,
  selectedEntries: List<FileEntry>,
  enabled: Boolean,
  onCopy: () -> Unit,
  onCut: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  onQuickShare: () -> Unit,
  onOpenWith: () -> Unit,
  onCopyPath: (String) -> Unit,
  onPreview: () -> Unit,
  onLocate: (String) -> Unit,
  folder: String,
  onEdit: (String) -> Unit,
  onArchive: (String) -> Unit,
  onExtract: () -> Unit,
  onCompress: () -> Unit,
  onProperties: () -> Unit,
  onCommands: () -> Unit,
) {
  val single = selectedEntries.singleOrNull()
  var expanded by remember { mutableStateOf(false) }
  var transfer by remember { mutableStateOf<FileClipboardState?>(null) }
  transfer?.let { TransferTo(folder, it, { transfer = null }, onTransfer) }
  val send = if (single?.isDirectory == true) devicePicker(single.path, clear) else null
  val canShare = selectedEntries.none { it.isDirectory }
  val chosen = picks().take(slots(true))
  val images = if (Pick.Images in chosen) imageAction(selectedEntries, clear) else null
  val tags = if (Pick.Tags in chosen) tagAction(remember(selectedEntries) { selectedEntries.map { it.path } }) {} else null
  val metro = LocalMetro.current
  val xmb = LocalXmb.current
  val inset = if (metro || xmb || LocalAero.current || LocalAqua.current) Modifier else Modifier.dock().navigationBarsPadding().padding(12.dp)
  Box(Modifier.fillMaxWidth().then(inset), contentAlignment = Alignment.Center) {
    SelectionDock(backdrop, expanded, more = { if (enabled) expanded = true }) {
      if (LocalConsole.current == Style.Gear) GearActions(selectedEntries, enabled, onCopy, onRename, onQuickShare, onProperties) { expanded = true }
      for (tool in chosen) {
        val click: (() -> Unit)? = when (tool) {
          Pick.Copy -> onCopy
          Pick.Cut -> onCut
          Pick.Delete -> onDelete
          Pick.Share -> onQuickShare
          Pick.Rename -> onRename
          Pick.Compress -> onCompress
          Pick.Properties -> onProperties
          Pick.Path -> single?.let { file -> { onCopyPath(file.path) } }
          Pick.Images -> images
          Pick.Tags -> tags
        }
        if (LocalAqua.current) AquaTool(tool.title, click ?: {}, enabled && click != null) {
          Icon(tool.icon, null, Modifier.size(21.dp))
        } else if (xmb) XmbCommand(tool, enabled && click != null, click ?: {})
        else if (metro) {
          MetroButton(label = tool.title, onClick = click ?: {}, enabled = enabled && click != null) {
            Icon(tool.icon, null, Modifier.size(20.dp))
          }
        } else {
          SelectionAction(stringResource(tool.title), enabled && click != null, click ?: {}, destructive = tool == Pick.Delete) {
            Icon(tool.icon, null)
          }
        }
      }
      Box {
        if (LocalAqua.current) AquaTool(R.string.action_more, { expanded = true }, enabled) { MoreGlyph() }
        else if (xmb) XmbCommand(null, enabled) { expanded = true }
        else if (!metro) SelectionAction(stringResource(R.string.action_more), enabled, { expanded = true }) { MoreGlyph() }
        if (expanded) BrowserSheet(
          title = single?.name ?: stringResource(R.string.selected_count, selectedEntries.size),
          dismiss = { expanded = false },
        ) {
          fun run(action: () -> Unit) {
            expanded = false
            action()
          }
          if (single != null) {
            Option(R.string.copy_path, Icons.Rounded.Link) { run { onCopyPath(single.path) } }
            if (!single.isDirectory) Option(R.string.quick_look, Icons.Rounded.Visibility) { run(onPreview) }
          }
          SheetAction({ Text(stringResource(R.string.home_actions)) }, { SearchGlyph() }) { run(onCommands) }
          if (Pick.Copy !in chosen) Option(R.string.action_copy, Pick.Copy.icon) { run(onCopy) }
          if (Pick.Cut !in chosen) Option(R.string.action_cut, Pick.Cut.icon) { run(onCut) }
          if (Pick.Delete !in chosen) Option(R.string.action_delete, Pick.Delete.icon) { run(onDelete) }
          SheetAction(
            text = { Text(stringResource(R.string.action_rename)) },
            leadingIcon = { RenameGlyph() },
            onClick = { run(onRename) },
          )
          TagOption(selectedEntries.map { it.path }) { expanded = false }
          if (canShare && selectedEntries.size == 2 && !com.local.filemanager.ui.viewer.comparableFiles(selectedEntries)) {
            CompareOption(File(selectedEntries[0].path), File(selectedEntries[1].path)) { expanded = false }
          }
          SheetAction(
            text = { Text(stringResource(if (canShare) R.string.action_share else R.string.share_zip)) },
            leadingIcon = { ShareGlyph() },
            onClick = { run(onQuickShare) },
          )
          Collect(selectedEntries) { run(clear) }
          SheetAction(
            text = { Text(stringResource(R.string.transfer_copy_to)) },
            leadingIcon = { CopyGlyph() },
            onClick = { run { transfer = FileClipboardState(ClipboardMode.Copy, selectedEntries.map { it.path }) } },
          )
          if (send != null) Option(R.string.device_send, Icons.Rounded.SdStorage) { run(send) }
          Option(R.string.transfer_move_to, Icons.Rounded.DriveFileMove) {
            run { transfer = FileClipboardState(ClipboardMode.Cut, selectedEntries.map { it.path }) }
          }
          Tools(selectedEntries) { run(clear) }
          ImageOption(selectedEntries) { run(clear) }
          if (selectedEntries.any { it.reviewable() }) SheetAction(
            text = { Text(stringResource(R.string.storage_review)) },
            leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
            onClick = { run(onReview) },
          )
          if (single?.isDirectory == false) OpenAs(single.path, onEdit, onArchive) { expanded = false }
          if (single?.isDirectory == false) SheetAction(
            text = { Text(stringResource(R.string.action_open_with)) },
            leadingIcon = { OpenWithGlyph() },
            onClick = { run(onOpenWith) },
          )
          if (single != null) {
            val parent = File(single.path).parent
            if (parent != null && parent != folder) {
              SheetAction(
                text = { Text(stringResource(R.string.open_location)) },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                onClick = { run { onLocate(single.path) } },
              )
            }
          }
          if (single != null && !single.isDirectory) {
            SheetAction(
              text = { Text(stringResource(R.string.edit_text_file)) },
              leadingIcon = { Icon(Icons.Rounded.Edit, null) },
              onClick = { run { onEdit(single.path) } },
            )
          }
          if (single?.isDirectory == true) {
            val tabs = LocalTabs.current
            if (tabs != null) Option(R.string.new_tab, Icons.Rounded.TabUnselected) {
              run { tabs.new(single.path, secret = tabs.isPrivate(tabs.active)) }
            }
            StyleOption(single.path) { expanded = false }
          }
          if (single?.isDirectory == false) Inspect(single.path) { expanded = false }
          HorizontalDivider(Modifier.padding(vertical = 6.dp))
          if (single?.isDirectory == false && Archives.suffix(single.name).isNotEmpty()) {
            SheetAction(
              text = { Text(stringResource(R.string.archive_browse)) },
              leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
              onClick = { run { onArchive(single.path) } },
            )
          }
          if (single != null && !single.isDirectory && single.name.endsWith(".zip", ignoreCase = true)) {
            SheetAction(
              text = { Text(stringResource(R.string.extract)) },
              leadingIcon = { CompressGlyph() },
              onClick = { run(onExtract) },
            )
          }
          SheetAction(
            text = { Text(stringResource(R.string.action_compress)) },
            leadingIcon = { CompressGlyph() },
            onClick = { run(onCompress) },
          )
          SheetAction(
            text = { Text(stringResource(R.string.action_properties)) },
            leadingIcon = { InfoGlyph() },
            onClick = { run(onProperties) },
          )
        }
      }
    }
  }
}

@Composable
private fun SelectionDock(backdrop: LayerBackdrop?, menuOpen: Boolean, more: () -> Unit, actions: @Composable RowScope.() -> Unit) {
  if (LocalAqua.current) {
    FinderDock(actions)
    return
  }
  if (LocalXmb.current) {
    XmbDock(actions)
    return
  }
  if (LocalAero.current) {
    AeroToolbar(actions)
    return
  }
  if (LocalMetro.current) {
    MetroBar(menuOpen = menuOpen, onMore = more, content = actions)
    return
  }
  if (LocalDots.current) {
    Dock(actions)
    return
  }
  val glass = LocalGlass.current
  HorizontalFloatingToolbar(
    expanded = true,
    modifier = Modifier.glass(backdrop),
    contentPadding = PaddingValues(horizontal = 8.dp),
    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
      toolbarContainerColor = if (glass) Color.Transparent else MaterialTheme.colorScheme.inverseSurface,
      toolbarContentColor = if (glass) FmTextPrimary else MaterialTheme.colorScheme.inverseOnSurface,
    ),
  ) {
    Row(Modifier.horizontalScroll(rememberScrollState()), content = actions)
  }
}

@Composable
private fun SelectionAction(
  label: String,
  enabled: Boolean,
  onClick: () -> Unit,
  destructive: Boolean = false,
  icon: @Composable () -> Unit,
) {
  if (LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenHeightDp < 420) {
    IconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = label }, enabled = enabled) {
      if (destructive && enabled) CompositionLocalProvider(LocalContentColor provides FmError, content = icon)
      else icon()
    }
    return
  }
  if (LocalAero.current) {
    Column(
      Modifier.widthIn(min = 60.dp).heightIn(min = 52.dp).graphicsLayer { alpha = if (enabled) 1f else .5f }
        .aeroPress(onClick, enabled = enabled).padding(horizontal = 8.dp, vertical = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      icon()
      Text(label, color = if (destructive) FmError else FmTextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
    return
  }
  if (LocalDots.current) {
    val ink = if (!enabled) FmTextSecondary else if (destructive) Signal else FmTextPrimary
    Column(
      Modifier.widthIn(min = 58.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(24.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
      CompositionLocalProvider(LocalContentColor provides ink, content = icon)
      Text(label, Modifier.padding(horizontal = 6.dp), color = if (enabled) FmTextPrimary else FmTextSecondary,
        style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
    return
  }
  Column(
    modifier = Modifier.widthIn(min = 60.dp).heightIn(min = 60.dp)
      .graphicsLayer { alpha = if (enabled) 1f else .4f }
      .then(if (LocalGlass.current) Modifier.padding(3.dp).clip(RoundedCornerShape(27.dp)) else Modifier.clip(RoundedCornerShape(20.dp)))
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    icon()
    Text(label, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
  }
}

@Composable
private fun Prompt(
  title: Int,
  icon: String,
  dismiss: () -> Unit,
  busy: Boolean = false,
  action: Int = R.string.properties_close,
  confirm: () -> Unit = dismiss,
  cancel: Int? = null,
  text: @Composable () -> Unit,
) {
  val tone = if (action == R.string.bin_move) FmError else FmPrimary
  if (LocalAero.current) {
    AeroDialog(stringResource(title), dismiss, icon, enabled = !busy, buttons = {
      AeroButton(confirm, Modifier.widthIn(min = 84.dp), !busy) {
        Text(stringResource(action), color = if (busy) FmTextSecondary else tone)
      }
      if (cancel != null) AeroButton(dismiss, Modifier.widthIn(min = 84.dp), !busy) { Text(stringResource(cancel)) }
    }) { text() }
    return
  }
  AlertDialog(
    modifier = Modifier.popup(MaterialTheme.shapes.extraLarge),
    onDismissRequest = { if (!busy) dismiss() },
    containerColor = FmCardBg.panel(),
    titleContentColor = FmTextPrimary,
    textContentColor = FmTextPrimary,
    shape = MaterialTheme.shapes.extraLarge,
    title = {
      if (LocalAqua.current) Text(stringResource(title))
      else Text(stringResource(title), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    },
    text = text,
    confirmButton = {
      if (LocalAqua.current && action != R.string.bin_move) {
        ActionButton(onClick = confirm, enabled = !busy) { Text(stringResource(action)) }
      } else TextButton(modifier = Modifier.crystal(), onClick = confirm, enabled = !busy) {
        Text(stringResource(action), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
          color = if (busy) (if (action == R.string.bin_move) FmError else FmTextSecondary).copy(alpha = 0.5f) else tone)
      }
    },
    dismissButton = if (cancel != null) ({
      TextButton(modifier = Modifier.crystal(), onClick = dismiss, enabled = !busy) {
        Text(stringResource(cancel), fontSize = 14.sp, color = if (busy) FmTextSecondary.copy(alpha = 0.5f) else FmTextSecondary)
      }
    }) else null,
  )
}

@Composable
private fun DeleteDialog(
  dialog: DeleteDialogState,
  busy: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val single = dialog.singleName
  Prompt(R.string.delete_title, "Delete", onDismiss, busy, R.string.bin_move, onConfirm, R.string.delete_cancel) {
    Text(
      text = buildString {
        append(if (single != null) stringResource(R.string.delete_message_single, single)
          else stringResource(R.string.delete_message_multiple, dialog.paths.size))
        if (dialog.includesFolders) append("\n\n" + stringResource(R.string.folder_contents))
      },
      fontSize = 14.5.sp,
      lineHeight = 20.sp,
      color = FmTextSecondary,
    )
  }
}

@Composable
private fun PropertiesDialog(
  dialog: PropertiesDialogState,
  onDismiss: () -> Unit,
) {
  Prompt(R.string.action_properties, "Info", onDismiss) {
    if (dialog.loading) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = FmPrimary, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.loading), fontSize = 14.sp, color = FmTextSecondary)
      }
    } else {
      Column(modifier = if (LocalAero.current) Modifier else Modifier.verticalScroll(rememberScrollState())) {
        dialog.entries.forEachIndexed { index, entry ->
          if (index > 0) {
            HorizontalDivider(color = FmDivider, modifier = Modifier.padding(vertical = 10.dp))
          }
          PropertySection(entry)
          if (dialog.entries.size == 1 && !entry.isDirectory) com.local.filemanager.ui.viewer.Identify(entry)
        }
      }
    }
  }
}

@Composable
private fun PropertySection(entry: EntryProperties) {
  Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Text(
      text = entry.name,
      fontSize = 15.sp,
      fontWeight = FontWeight.SemiBold,
      color = FmTextPrimary,
    )
    PropertyRow(
      label = stringResource(R.string.properties_type),
      value = stringResource(
        if (entry.isDirectory) R.string.properties_type_folder else R.string.properties_type_file
      ),
    )
    PropertyRow(
      label = stringResource(R.string.properties_size),
      value = formatSize(entry.sizeBytes),
    )
    if (entry.isDirectory) {
      PropertyRow(
        label = stringResource(R.string.properties_contains),
        value = stringResource(R.string.properties_contains_value, entry.fileCount, entry.folderCount),
      )
    }
    PropertyRow(
      label = stringResource(R.string.properties_modified),
      value = formatDateTime(entry.lastModified),
    )
    PropertyRow(
      label = stringResource(R.string.properties_path),
      value = entry.path,
    )
  }
}

@Composable
private fun PropertyRow(label: String, value: String) {
  Row {
    Text(
      text = label,
      fontSize = 13.sp,
      color = FmTextSecondary,
      modifier = Modifier.width(78.dp),
    )
    Spacer(Modifier.width(6.dp))
    Text(
      text = value,
      fontSize = 13.sp,
      lineHeight = 18.sp,
      color = FmTextPrimary,
      modifier = Modifier.weight(1f),
    )
  }
}

private fun formatDateTime(millis: Long): String =
  java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RenameDialog(
  dialog: RenameDialogState,
  parent: String?,
  busy: Boolean,
  onNameChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val focusRequester = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val inspection = LocalInspectionMode.current
  // Start with the base name highlighted (like File Manager+), so typing replaces
  // "photo" in "photo.jpg" while keeping the extension.
  var value by remember(dialog.path) {
    val name = dialog.originalName
    val dot = name.lastIndexOf('.')
    val selectEnd = if (!dialog.isDirectory && dot > 0) dot else name.length
    val selection = if (dialog.input == name) TextRange(0, selectEnd) else TextRange(dialog.input.length)
    mutableStateOf(TextFieldValue(dialog.input, selection = selection))
  }

  LaunchedEffect(Unit) {
    if (!inspection) {
      focusRequester.requestFocus()
      keyboard?.show()
    }
  }

  val title = when {
    !dialog.creating -> R.string.rename_title
    dialog.isDirectory -> R.string.new_folder
    else -> R.string.new_file
  }
  val icon = if (!dialog.creating) "Edit" else if (dialog.isDirectory) "CreateNewFolder" else "Description"
  Prompt(title, icon, onDismiss, busy, if (dialog.creating) R.string.create else R.string.rename_confirm,
    onConfirm, R.string.rename_cancel) {
    Column {
      if (!parent.isNullOrEmpty()) {
        Text(parent, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      }
      val message = when (dialog.error) {
        null -> null
        RenameError.InvalidName -> stringResource(R.string.rename_error_invalid)
        RenameError.AlreadyExists -> stringResource(R.string.rename_error_exists, value.text.trim())
        RenameError.Failed -> stringResource(when {
          !dialog.creating -> R.string.rename_error_failed
          dialog.isDirectory -> R.string.create_failed
          else -> R.string.file_failed
        })
      }
      OutlinedTextField(
        value = value,
        onValueChange = { updated ->
          value = updated
          if (updated.text != dialog.input) onNameChange(updated.text)
        },
        singleLine = true,
        enabled = !busy,
        isError = dialog.error != null,
        label = { Text(stringResource(R.string.rename_label)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (!busy) onConfirm() }),
        colors = OutlinedTextFieldDefaults.colors(
          focusedTextColor = FmTextPrimary,
          unfocusedTextColor = FmTextPrimary,
          disabledTextColor = FmTextSecondary,
          cursorColor = FmPrimary,
          focusedBorderColor = FmPrimary,
          unfocusedBorderColor = FmChipBorder,
          disabledBorderColor = FmDivider,
          focusedLabelColor = FmPrimary,
          unfocusedLabelColor = FmTextSecondary,
          errorBorderColor = MaterialTheme.colorScheme.error,
          errorLabelColor = MaterialTheme.colorScheme.error,
          errorCursorColor = MaterialTheme.colorScheme.error,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .focusRequester(focusRequester)
          .semantics { if (message != null) error(message) },
      )
      if (message != null) {
        Spacer(Modifier.height(6.dp))
        Text(
          text = message,
          fontSize = 12.5.sp,
          lineHeight = 16.sp,
          color = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

@Composable
private fun BreadcrumbBar(
  state: BrowserUiState,
  onNavigateHome: () -> Unit,
  onSegmentClick: (String) -> Unit,
  searching: Boolean,
  backdrop: LayerBackdrop?,
  grid: Boolean,
  onToggleGrid: () -> Unit,
) {
  val scroll = rememberScrollState()
  val dots = LocalDots.current
  LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(
    modifier = if (dots) Modifier.fillMaxWidth().padding(horizontal = 4.dp)
    else if (LocalGlass.current) Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp)
      .glass(backdrop)
    else Modifier.fillMaxWidth().background(FmAppBar)
      .padding(start = 8.dp, end = 8.dp, bottom = 12.dp, top = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onNavigateHome, modifier = Modifier.label(R.string.home)) {
      HomeBreadcrumbIcon()
    }
    Row(
      Modifier.weight(1f)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
          drawContent()
          if (scroll.canScrollBackward || scroll.canScrollForward) {
            val edge = (24.dp.toPx() / size.width).coerceIn(0f, 0.4f)
            drawRect(
              Brush.horizontalGradient(
                0f to if (scroll.canScrollBackward) Color.Transparent else Color.Black,
                edge to Color.Black, 1f - edge to Color.Black,
                1f to if (scroll.canScrollForward) Color.Transparent else Color.Black,
              ),
              blendMode = BlendMode.DstIn,
            )
          }
        }.horizontalScroll(scroll),
      verticalAlignment = Alignment.CenterVertically,
    ) path@{
      if (state.isRoot) {
        val total = state.entries.size
        val count = pluralStringResource(R.plurals.items_count, total, total)
        Text(
          when {
            searching || state.error != null || !state.hasAccess -> stringResource(R.string.internal_storage)
            total == 0 || state.selectedPaths.isNotEmpty() || state.busy -> count
            else -> count + " · " + stringResource(R.string.hold_to_select)
          },
          if (LocalGlass.current) Modifier.padding(horizontal = 8.dp, vertical = 14.dp) else Modifier.padding(start = 4.dp),
          style = if (LocalGlass.current) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
          color = FmTextSecondary,
        )
        return@path
      }
      val root = Environment.getExternalStorageDirectory().absolutePath
      val segments = listOf(BrowserSegment(stringResource(R.string.internal_storage), root)) + state.segments
      segments.forEachIndexed { index, segment ->
        val current = index == segments.lastIndex
        if (index == 0 && segments.size > 2) {
          IconButton(onClick = { onSegmentClick(root) }) {
            Icon(Icons.Rounded.PhoneAndroid, segment.name, tint = FmTextPrimary)
          }
          return@forEachIndexed
        }
        if (index != 0 || (!LocalGlass.current && !dots)) ChevronRightGlyph(tint = FmTextSecondary)
        Surface(
          modifier = Modifier.siblings(segment.path, onSegmentClick).padding(horizontal = if (dots) 0.dp else 4.dp),
          enabled = !current,
          onClick = { onSegmentClick(segment.path) },
          shape = RoundedCornerShape(24.dp),
          color = if (current && !dots && !LocalGlass.current) MaterialTheme.colorScheme.secondaryContainer
            else Color.Transparent,
          contentColor = if (!current && dots) FmTextSecondary else if (!current && LocalGlass.current) FmPrimary else FmTextPrimary,
        ) {
          Text(
            segment.name,
            Modifier.padding(horizontal = if (dots) 6.dp else if (LocalGlass.current) 8.dp else 12.dp, vertical = 14.dp),
            style = if (dots) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
            fontWeight = when {
              current && dots -> FontWeight.Medium
              current && LocalGlass.current -> FontWeight.Bold
              else -> null
            },
          )
        }
      }
    }
    IconButton(
      onClick = onToggleGrid,
      modifier = Modifier.label(if (grid) R.string.list_view else R.string.grid_view),
    ) {
      Icon(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView, null, tint = FmAppBarContent)
    }
  }
}

@Composable
internal fun Modifier.pinch(resize: (Int, Offset) -> Unit): Modifier {
  val change by rememberUpdatedState(resize)
  return pointerInput(Unit) {
    awaitEachGesture {
      awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      var zoom = 1f
      var pinching = false
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } > 1) {
          pinching = true
          zoom *= event.calculateZoom()
          if (zoom < 0.79f || zoom > 1.26f) {
            change(if (zoom < 1f) 1 else -1, event.calculateCentroid())
            zoom = 1f
          }
        }
        if (pinching) event.changes.forEach { it.consume() }
        if (event.changes.none { it.pressed }) break
      }
    }
  }
}

private val statistics = Dispatchers.IO.limitedParallelism(2)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Arrivals(state: BrowserUiState, inset: Int, enabled: Boolean, inbox: (() -> Unit)?, change: (Boolean, String?) -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth().padding(horizontal = inset.dp, vertical = if (LocalDots.current) 0.dp else 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (!LocalAero.current && !LocalXmb.current) FilterChip(
      selected = state.added, onClick = { change(!state.added, null) }, enabled = enabled,
      shape = if (LocalDots.current) CircleShape else FilterChipDefaults.shape,
      colors = if (LocalDots.current) FilterChipDefaults.filterChipColors(
        containerColor = FmCardBg,
        selectedContainerColor = FmTextPrimary,
        selectedLabelColor = FmAppBar,
        selectedLeadingIconColor = FmAppBar,
      ) else FilterChipDefaults.filterChipColors(),
      border = if (LocalDots.current) null else FilterChipDefaults.filterChipBorder(enabled, state.added),
      label = { Text(stringResource(R.string.just_added), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      leadingIcon = if (state.added) ({ CheckGlyph() }) else null,
    )
    if (inbox != null && state.added) IconButton(onClick = inbox, enabled = enabled) {
      Icon(Icons.Rounded.History, stringResource(R.string.download_inbox))
    }
    if (state.added && state.sources.isNotEmpty()) Box(Modifier.weight(1f, fill = false)) {
      FilterChip(
        selected = state.source != null, onClick = { expanded = true }, enabled = enabled,
        shape = if (LocalDots.current) CircleShape else FilterChipDefaults.shape,
        label = { Text(state.source ?: stringResource(R.string.all_apps), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) },
      )
      ActionMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        for (app in listOf(null) + state.sources) DropdownMenuItem(
          text = { Text(app ?: stringResource(R.string.all_apps)) },
          trailingIcon = { if (state.source == app) CheckGlyph() },
          onClick = { expanded = false; change(true, app) },
        )
      }
    }
  }
}

@Composable
internal fun SampleRow(number: Int, entry: FileEntry, first: Boolean, last: Boolean, selected: Boolean,
  selection: Boolean, toggle: () -> Unit, preview: () -> Unit,
) {
  CompositionLocalProvider(LocalInspectionMode provides true) {
    FileRow(number = number, desktop = Modifier, focused = false, striped = number % 2 == 0,
      section = null, first = first, last = last, added = false, marked = false, tags = emptyList(),
      entry = entry, grid = false, compact = false, height = 0, wide = false, columns = null,
      parent = null, included = null, enabled = true, sizes = false, measured = null,
      captured = false, sizing = false, measuring = false, hidden = false, revision = 0,
      selected = selected, selectionMode = selection, onClick = toggle, onSelect = toggle,
      thumbnails = remember { mutableMapOf() }, onQuickLook = preview)
  }
}

@Composable
private fun FileRow(
  number: Int,
  shorthand: String? = null,
  desktop: Modifier,
  focused: Boolean,
  striped: Boolean,
  section: String?,
  first: Boolean,
  last: Boolean,
  added: Boolean,
  marked: Boolean,
  tags: List<Tag>,
  entry: FileEntry,
  grid: Boolean,
  compact: Boolean,
  height: Int,
  wide: Boolean,
  columns: AeroColumns?,
  parent: String?,
  included: String?,
  enabled: Boolean,
  sizes: Boolean,
  measured: Long?,
  captured: Boolean,
  sizing: Boolean,
  measuring: Boolean,
  hidden: Boolean,
  revision: Int,
  selected: Boolean,
  selectionMode: Boolean,
  onClick: () -> Unit,
  onSelect: () -> Unit,
  thumbnails: MutableMap<String, LayoutCoordinates>,
  onQuickLook: () -> Unit,
) {
  val label = stringResource(R.string.dual_select, stringResource(if (selected) R.string.deselect_item else R.string.select_item), entry.name)
  val dots = LocalDots.current
  val metro = LocalMetro.current
  val aero = LocalAero.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val blue = aqua && (selected || focused || marked)
  val highlight = if (dots) MaterialTheme.colorScheme.surfaceContainerHighest
    else MaterialTheme.colorScheme.secondaryContainer
  val glass = LocalGlass.current
  val motion = LocalMotion.current
  val scale by animateFloatAsState(
    if (xmb && !grid) { if (focused) 1.12f else .88f } else if (selected && !metro && !aero && motion) 0.88f else 1f,
    animationSpec = if (motion) spring(dampingRatio = 0.62f, stiffness = 520f) else snap(),
  )
  val shape = if ((glass || dots) && !grid) {
    val radius = if (glass) 24.dp else 22.dp
    val top = if (first) radius else 0.dp
    val bottom = if (last) radius else 0.dp
    RoundedCornerShape(top, top, bottom, bottom)
  } else RoundedCornerShape(if (dots) 16.dp else if (grid) 24.dp else 22.dp)
  val source = if (aero) remember { androidx.compose.foundation.interaction.MutableInteractionSource() } else null
  val surface = if (aqua) {
    Modifier.finderSurface(grid, striped, blue)
  } else if (xmb) {
    if (selected || marked) Modifier.background(Brush.horizontalGradient(listOf(
      Color.Transparent, Color.White.copy(.29f), Color.White.copy(.12f), Color.Transparent,
    ))) else Modifier
  } else if (aero) {
    Modifier.padding(horizontal = if (grid) 2.dp else 6.dp).aeroItem(selected || marked, source)
  } else if (metro) {
    if (marked) Modifier.border(2.dp, FmPrimary) else Modifier
  } else if (glass) {
    val fill = if (selected || marked) highlight else if (grid) Color.Transparent else FmCardBg
    Modifier.clip(shape).background(fill).then(if (marked) Modifier.border(2.dp, FmPrimary, shape) else Modifier)
  } else {
    val tile = when {
      dots -> Modifier.clip(shape)
      grid -> Modifier.padding(4.dp).clip(RoundedCornerShape(20.dp))
      else -> Modifier
    }
    val tone = if (selected || marked) highlight else FmCardBg
    val fill = if (motion) animateColorAsState(tone).value else tone
    tile.background(fill).then(if (marked) Modifier.border(2.dp, FmPrimary, shape) else Modifier)
  }
  val target = surface.fillMaxWidth().then(desktop)
    .semantics {
      if (marked) liveRegion = LiveRegionMode.Polite
      if (selectionMode) this.selected = selected
      if (included != null) stateDescription = included
      else if (enabled) onLongClick(label) {
        onSelect()
        true
      }
    }
    .then(if (source != null) Modifier.clickable(source, null, enabled = enabled && included == null, onClick = onClick)
      else Modifier.clickable(enabled = enabled && included == null, onClick = onClick))
    .heightIn(min = if (grid || height == 0) 0.dp else height.dp)
  val folder = if (entry.isDirectory) rememberFolder(entry, hidden, revision) else null
  val date = if (captured && !entry.isDirectory) measured ?: 0L else entry.received ?: entry.lastModified
  val dateText = if (captured && !entry.isDirectory) measured?.let { formatDate(it) } ?: stringResource(R.string.unknown)
    else formatDate(entry.received ?: entry.lastModified)
  val raw = when {
    !entry.isDirectory -> formatSize(entry.sizeBytes)
    sizing -> measured?.let(::formatSize) ?: stringResource(if (measuring) R.string.loading else R.string.unknown)
    sizes && included == null && parent == null -> {
      val size by produceState<Long?>(null, entry, revision) {
        value = withContext(statistics) {
          FileOperations.properties(listOf(entry.path)).firstOrNull()?.sizeBytes
        }
      }
      size?.let(::formatSize) ?: stringResource(R.string.loading)
    }
    else -> null
  }
  val bytes = if (aero) raw?.amount() else raw
  val separate = columns?.let { it.size > 0.dp } ?: (wide && !xmb)
  val summary = included ?: parent ?: if (entry.isDirectory) {
    val count = folder?.count?.let { pluralStringResource(R.plurals.items_count, it, it) }
      ?: stringResource(R.string.properties_type_folder)
    if (!separate && bytes != null) "$count · $bytes" else count
  } else if (added) {
    listOfNotNull(
      bytes.takeUnless { separate }, entry.source,
      if (entry.received == null) stringResource(R.string.properties_modified) else null,
      if (grid) dateText else null,
    ).joinToString(" · ").ifEmpty { null }
  } else bytes.takeUnless { separate }
  val console = LocalConsole.current
  val detail = if ((columns?.date == 0.dp || (console != null && !grid && !wide) || (xmb && !grid && !added)) && included == null && parent == null) {
    listOfNotNull(summary, dateText).joinToString(" · ")
  } else summary

  @Composable
  fun visual() {
    val icon = Modifier.graphicsLayer {
      scaleX = scale
      scaleY = scale
    }
    val side = if (compact) 44.dp else 64.dp
    if (entry.isDirectory) {
      val size = when {
        (aero || aqua) && grid -> icon.fillMaxSize()
        aqua -> icon.size(if (compact) 30.dp else 36.dp)
        aero -> icon.size(if (compact) 32.dp else 41.dp)
        (metro || xmb) && grid -> icon.fillMaxSize()
        metro || xmb -> icon.size(side)
        else -> icon.size(if (grid) 80.dp else if (compact) 34.dp else if (glass || dots || wide) 44.dp else 40.dp)
      }
      StyledFolder(entry.path, size) {
        if (xmb) FolderRowIcon(size, badgeFor(entry.name))
        else if (metro) MetroFolder(folder?.count, size)
        else FolderThumbnail(folder, size, badgeFor(entry.name))
      }
    } else {
      DisposableEffect(thumbnails, entry.path) { onDispose { thumbnails.remove(entry.path) } }
      val frame = if (grid) icon.fillMaxSize() else icon.size(if (metro || xmb) side else if (compact) 34.dp else 44.dp)
      val anchor = frame.onGloballyPositioned { thumbnails[entry.path] = it }
      if (selectionMode || !enabled) Thumbnail(entry, anchor)
      else {
        val label = stringResource(R.string.quick_look) + " · " + entry.name
        if (grid) Box(Modifier.fillMaxSize()) {
          Thumbnail(entry, anchor)
          Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(28.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(.92f))
            .clickable(role = Role.Button, onClick = onQuickLook), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Visibility, label, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurface)
          }
        } else Thumbnail(entry, anchor.semantics { contentDescription = label }
          .clip(RoundedCornerShape(if (metro || xmb) 0.dp else if (aero || aqua) 2.dp else 14.dp))
          .clickable(role = Role.Button, onClick = onQuickLook))
      }
    }
  }

  @Composable
  fun check(modifier: Modifier = Modifier.size(22.dp)) {
    val size by animateFloatAsState(
      if (selected) 1.12f else 0.9f,
      animationSpec = if (motion) spring(dampingRatio = 0.52f, stiffness = 530f) else snap(),
    )
    val scaled = modifier.graphicsLayer {
      scaleX = size
      scaleY = size
    }
    when {
      console == Style.Newton -> Box(scaled, contentAlignment = Alignment.Center) {
        com.local.filemanager.ui.theme.NewtonMark(selected)
      }
      !dots -> SelectionCheckGlyph(selected, scaled)
      !selected -> Box(scaled.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
      else -> Box(scaled.background(Signal, CircleShape), contentAlignment = Alignment.Center) {
        CheckGlyph(Modifier.size(16.dp), Color.White)
      }
    }
  }

  @Composable
  fun caption(modifier: Modifier) {
    Column(modifier, horizontalAlignment = if (grid) Alignment.CenterHorizontally else Alignment.Start) {
      Text(
        shorthand ?: entry.name,
        modifier = if (shorthand == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = entry.name },
        style = when {
          aqua && (console == Style.Blades || console == Style.Palm || console?.classic == true) && !grid -> MaterialTheme.typography.bodyLarge
          aqua -> MaterialTheme.typography.bodyMedium
          focused && !compact -> MaterialTheme.typography.titleLarge
          xmb && !grid -> MaterialTheme.typography.bodyLarge
          aero && (compact || grid) -> MaterialTheme.typography.bodyMedium
          aero -> MaterialTheme.typography.bodyLarge
          glass && !grid -> if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
          grid -> MaterialTheme.typography.labelLarge
          compact -> MaterialTheme.typography.titleSmall
          else -> MaterialTheme.typography.titleMedium
        },
        color = if (blue && console == Style.Newton) MaterialTheme.colorScheme.surface else if (blue) Color.White else FmTextPrimary,
        maxLines = if (grid && !compact) 2 else 1,
        overflow = if (grid && !compact) TextOverflow.Ellipsis else TextOverflow.MiddleEllipsis,
      )
      if (detail != null) Text(
        detail,
        style = MaterialTheme.typography.bodySmall,
        color = if (blue && console == Style.Newton) MaterialTheme.colorScheme.surface else if (blue) Color.White.copy(.91f) else FmTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
      )
      TagLabels(tags, entry.path, grid)
    }
  }

  if (grid) {
    if (console == Style.Wii) {
      Column(target.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        com.local.filemanager.ui.home.WiiScreen(Modifier.fillMaxWidth().aspectRatio(1.6f), lit = blue) {
          Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) { visual() }
          if (selectionMode) check(Modifier.align(Alignment.TopEnd).size(24.dp))
        }
        caption(Modifier.fillMaxWidth().padding(vertical = 5.dp))
      }
      return
    }
    Column(target.padding(if (glass) 7.dp else 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        visual()
        if (selectionMode && aero) {
          AeroCheck(selected, Modifier.align(Alignment.TopStart).size(20.dp))
        } else if (selectionMode && metro) {
          MetroCheck(selected, Modifier.align(Alignment.TopStart).background(FmAppBar).padding(3.dp).size(22.dp))
        } else if (selectionMode) {
          check(Modifier.align(Alignment.TopEnd).size(28.dp)
            .background(FmCardBg, RoundedCornerShape(50)).padding(3.dp))
        }
      }
      caption(Modifier.fillMaxWidth().padding(vertical = 6.dp))
    }
  } else {
    Column(if (glass) Modifier.padding(horizontal = 4.dp) else Modifier) {
      if (section != null) Text(
        section, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = FmTextSecondary,
      )
      if (xmb) {
        Row(target.padding(start = if (compact) 19.dp else 32.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
          visual()
          caption(Modifier.weight(1f))
          if (selectionMode) check()
        }
        return@Column
      }
      if (console != null && console.custom) {
        StudioRow(console, entry, target, compact, blue, selected, number) {
          visual()
          caption(Modifier.weight(1f))
          if (wide) FileColumns(bytes, date, Modifier, LocalContentColor.current)
          if (selectionMode) check()
        }
        return@Column
      }
      if (console == Style.Mobile65) {
        Mobile65Row(target, compact, blue) {
          visual()
          caption(Modifier.weight(1f))
          if (wide) FileColumns(bytes, date, Modifier, LocalContentColor.current)
          if (selectionMode) check()
        }
        return@Column
      }
      if (console == Style.S60) {
        S60Row(target, compact, blue) {
          visual()
          caption(Modifier.weight(1f))
          if (wide) FileColumns(bytes, date, Modifier, LocalContentColor.current)
          if (selectionMode) check()
        }
        return@Column
      }
      if (console == Style.Newton) {
        NewtonRow(target, compact, blue, selected, enabled && included == null, label, onSelect) {
          visual()
          caption(Modifier.weight(1f))
          if (wide) FileColumns(bytes, date, Modifier, LocalContentColor.current)
        }
        return@Column
      }
      if (console != null) {
        Row(target.heightIn(min = if (compact) 48.dp else 62.dp).padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          if (selectionMode) check()
          visual()
          caption(Modifier.weight(1f))
          if (wide) FileColumns(bytes, date, Modifier)
        }
        return@Column
      }
      if (aqua && columns != null) {
        FinderRow(columns, target, wide, date, bytes, selectionMode, blue, { visual() }, { caption(it) }, { check() })
        return@Column
      }
      if (columns != null) {
        AeroRow(columns, target, compact, wide, date, bytes, selectionMode, selected, { visual() }, { caption(it) })
        return@Column
      }
      if (metro) {
        Row(
          target.padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          androidx.compose.animation.AnimatedVisibility(
            visible = selectionMode,
            enter = if (motion) androidx.compose.animation.expandHorizontally(expandFrom = Alignment.Start) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) androidx.compose.animation.shrinkHorizontally(shrinkTowards = Alignment.Start) else androidx.compose.animation.ExitTransition.None,
          ) { MetroCheck(selected, Modifier.size(22.dp)) }
          visual()
          if (wide) {
            caption(Modifier.weight(1f).align(Alignment.CenterVertically))
            FileColumns(bytes, date, Modifier.align(Alignment.CenterVertically))
          } else Column(Modifier.weight(1f)) {
            val show = !entry.isDirectory || sizes || included != null || parent != null
            MetroDetails(shorthand ?: entry.name, entry.isDirectory, date, detail.takeIf { show }, compact)
            TagLabels(tags, entry.path, false)
          }
        }
        return@Column
      }
      Row(
        target.padding(horizontal = if (glass || dots) 12.dp else 16.dp, vertical = when {
          compact -> 6.dp
          dots -> 11.dp
          glass -> 6.dp
          else -> 12.dp
        }),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        visual()
        Spacer(Modifier.width(12.dp))
        caption(Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        if (wide) FileColumns(bytes, date, Modifier.padding(end = if (selectionMode) 12.dp else 0.dp))
        if (selectionMode) {
          check()
        } else if (!wide) {
          Text(dateText, style = MaterialTheme.typography.bodySmall, color = FmTextSecondary, maxLines = 1)
        }
        if (glass && entry.isDirectory && !selectionMode) {
          ChevronRightGlyph(Modifier.padding(start = 5.dp).size(20.dp), MaterialTheme.colorScheme.outline)
        }
      }
      if (glass && !last) HorizontalDivider(
        Modifier.background(FmCardBg).padding(start = if (compact) 58.dp else 68.dp),
        thickness = androidx.compose.ui.unit.Dp.Hairline, color = FmDivider,
      ) else if (!glass && !dots) HorizontalDivider(Modifier.padding(start = if (compact) 62.dp else 68.dp), color = FmDivider)
    }
  }
}

@Composable
private fun FileColumns(bytes: String?, modified: Long, modifier: Modifier, color: Color = FmTextSecondary) {
  val locale = LocalResources.current.configuration.locales[0]
  val stamp = remember(modified, locale) {
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
      .format(Date(modified))
  }
  val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", textAlign = TextAlign.End)
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(bytes.orEmpty(), Modifier.width(88.dp * scale), style = style, color = color,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(stamp, Modifier.width(144.dp * scale), style = style, color = color,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

internal fun badgeFor(folderName: String): FolderBadge {
  val name = folderName.lowercase()
  return when {
    name == "dcim" || name == "camera" -> FolderBadge.Camera
    name == "download" || name == "downloads" -> FolderBadge.Download
    name == "movies" || name == "movie" || name == "video" || name == "videos" -> FolderBadge.Film
    name == "music" || name == "audio" || name == "recordings" || name == "podcasts" -> FolderBadge.Music
    name == "pictures" || name == "screenshots" || name == "images" || name == "photos" -> FolderBadge.Picture
    name == "documents" || name == "docs" || name == "document" -> FolderBadge.Document
    name == "alarms" || name == "notifications" || name == "ringtones" -> FolderBadge.Bell
    name == "applications" || name == "apps" -> FolderBadge.Apps
    else -> FolderBadge.None
  }
}

internal fun sortLabelRes(option: SortOption): Int = when (option) {
  SortOption.NameAsc -> R.string.sort_name_asc
  SortOption.NameDesc -> R.string.sort_name_desc
  SortOption.DateNewest -> R.string.sort_date_newest
  SortOption.DateOldest -> R.string.sort_date_oldest
  SortOption.SizeLargest -> R.string.file_size_largest
  SortOption.Captured -> R.string.meta_taken
  SortOption.SizeSmallest -> R.string.file_size_smallest
  SortOption.CountMost -> R.string.sort_count_most
  SortOption.CountLeast -> R.string.sort_count_least
}

private val previewState = BrowserUiState(
  path = "/storage/emulated/0",
  isRoot = true,
  folderName = "",
  segments = emptyList(),
  entries = listOf(
    FileEntry("Movies", "/storage/emulated/0/Movies", true, 0L, 1598400000000L, 2),
    FileEntry("Music", "/storage/emulated/0/Music", true, 0L, 1598400000000L, 6),
    FileEntry("Notifications", "/storage/emulated/0/Notifications", true, 0L, 1570665600000L, 2),
    FileEntry("Pictures", "/storage/emulated/0/Pictures", true, 0L, 1598400000000L, 7),
    FileEntry("Ringtones", "/storage/emulated/0/Ringtones", true, 0L, 1553817600000L, 2),
    FileEntry("Alarms", "/storage/emulated/0/Alarms", true, 0L, 1598400000000L, 0),
    FileEntry("Android", "/storage/emulated/0/Android", true, 0L, 1598400000000L, 4),
    FileEntry("DCIM", "/storage/emulated/0/DCIM", true, 0L, 1598400000000L, 1),
    FileEntry("Download", "/storage/emulated/0/Download", true, 0L, 1598400000000L, 3),
    FileEntry("image.jpg", "/storage/emulated/0/image.jpg", false, 1_594_488L, 1598400000000L),
    FileEntry("music.mp3", "/storage/emulated/0/music.mp3", false, 1_594_488L, 1598400000000L),
    FileEntry("presentation.odp", "/storage/emulated/0/presentation.odp", false, 1_594_488L, 1598400000000L),
    FileEntry("sheets.ods", "/storage/emulated/0/sheets.ods", false, 1_594_488L, 1598400000000L),
    FileEntry("text.txt", "/storage/emulated/0/text.txt", false, 1_594_488L, 1598400000000L),
    FileEntry("backup.zip", "/storage/emulated/0/backup.zip", false, 25_594_488L, 1598400000000L),
  ),
  storage = StorageInfo(14_354_169_036L, 31_782_408_806L, 17_428_239_770L),
  loading = false,
  hasAccess = true,
)

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun BrowserScreenPreview() {
  FileManagerTheme {
    BrowserContent(
      state = previewState,
      snackbarHostState = remember { SnackbarHostState() },
      clipboard = FileClipboardState(),
      onOpenPath = {},
      onNavigateHome = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun BrowserSelectionPreview() {
  FileManagerTheme {
    BrowserContent(
      state = previewState.copy(
        selectedPaths = setOf("/storage/emulated/0/Movies", "/storage/emulated/0/music.mp3"),
      ),
      snackbarHostState = remember { SnackbarHostState() },
      clipboard = FileClipboardState(),
      onOpenPath = {},
      onNavigateHome = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 660)
@Composable
fun BrowserDarkPreview() {
  FileManagerTheme(darkTheme = true) {
    BrowserContent(
      state = previewState.copy(renameDialog = RenameDialogState("/storage/emulated/0/text.txt", "text.txt", "notes.txt")),
      snackbarHostState = remember { SnackbarHostState() },
      clipboard = FileClipboardState(),
      onOpenPath = {},
      onNavigateHome = {},
      onRefresh = {},
      onQueryChange = {},
      onSortChange = {},
    )
  }
}
