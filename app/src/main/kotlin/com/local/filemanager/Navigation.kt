package com.local.filemanager

import android.app.Activity
import android.widget.Toast
import java.io.File
import androidx.compose.runtime.rememberCoroutineScope
import com.local.filemanager.data.FileSharing
import com.local.filemanager.ui.browser.Dual
import com.local.filemanager.ui.browser.ArchiveScreen
import com.local.filemanager.ui.browser.openFile
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.runtime.snapshotFlow
import com.local.filemanager.ui.theme.LocalSounds
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.FinderFeedback
import com.local.filemanager.ui.theme.turnstile
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.activity.BackEventCompat
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.local.filemanager.ui.browser.LocalCommands
import com.local.filemanager.ui.browser.LocalReconnect
import com.local.filemanager.ui.browser.workflows
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.browser.Commands
import com.local.filemanager.ui.browser.Command
import com.local.filemanager.ui.browser.Shortcuts
import com.local.filemanager.ui.browser.palette
import androidx.compose.foundation.layout.Box
import com.local.filemanager.ui.theme.palmFrame
import com.local.filemanager.ui.theme.newtonFrame
import com.local.filemanager.ui.theme.BladeMedia
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.os.Environment
import com.local.filemanager.ui.browser.Trail
import com.local.filemanager.ui.browser.Tabs
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.browser.TabPicker
import com.local.filemanager.ui.browser.remap
import com.local.filemanager.ui.browser.Clipboard
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.LocalOpened
import com.local.filemanager.ui.browser.LocalTags
import com.local.filemanager.ui.browser.Collections
import com.local.filemanager.ui.browser.preferred
import com.local.filemanager.ui.browser.Opened
import com.local.filemanager.ui.browser.LocalHex
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.viewer.HexViewer
import com.local.filemanager.ui.browser.Panel
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.MediaKind
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.Recovery
import com.local.filemanager.ui.analysis.AnalysisScreen
import com.local.filemanager.ui.analysis.AnalysisViewModel
import com.local.filemanager.ui.analysis.StoragePage
import com.local.filemanager.ui.browser.BrowserScreen
import com.local.filemanager.ui.browser.BrowserViewModel
import com.local.filemanager.ui.browser.TransferBar
import com.local.filemanager.ui.browser.copyRecovery
import com.local.filemanager.ui.browser.AeroFeedback
import com.local.filemanager.ui.browser.transferFeedback
import com.local.filemanager.ui.home.Library
import com.local.filemanager.ui.home.TrashScreen
import com.local.filemanager.ui.home.Providers
import com.local.filemanager.ui.home.RemoteScreen
import com.local.filemanager.ui.home.LocalWiiChannel
import com.local.filemanager.ui.home.homebrewKey
import com.local.filemanager.ui.home.HomeScreen
import com.local.filemanager.ui.home.HomeViewModel
import com.local.filemanager.ui.media.MediaScreen
import com.local.filemanager.ui.media.Review
import com.local.filemanager.ui.media.MediaViewModel
import com.local.filemanager.ui.player.AudioPlayerScreen
import com.local.filemanager.ui.player.MiniPlayerBar
import com.local.filemanager.ui.player.VideoPlayerScreen
import com.local.filemanager.ui.player.VideoPlayerViewModel
import com.local.filemanager.ui.settings.LanguageSettingsScreen
import com.local.filemanager.ui.settings.SettingsScreen
import com.local.filemanager.ui.viewer.PdfEditor
import com.local.filemanager.ui.viewer.Viewer
import com.local.filemanager.ui.viewer.LocalPhotos
import com.local.filemanager.ui.viewer.photoImage
import com.local.filemanager.ui.viewer.photoViewed
import com.local.filemanager.ui.editor.Editor

@Composable
fun MainNavigation(settingsStore: SettingsStore) {
  var panel by remember { mutableStateOf<Panel?>(null) }
  val transcripts = viewModel { com.local.filemanager.ui.viewer.Transcripts() }
  com.local.filemanager.ui.home.ServerEditors {
    CompositionLocalProvider(
      LocalPanel provides { panel = it },
      com.local.filemanager.ui.viewer.LocalTranscripts provides transcripts,
    ) {
      com.local.filemanager.ui.browser.DragDestinations { Destinations(settingsStore) }
      panel?.invoke { panel = null }
    }
  }
}

@Composable
private fun Destinations(settingsStore: SettingsStore) {
  val backStack = rememberNavBackStack(Home)
  val previewing = com.local.filemanager.ui.settings.LocalTrialActive.current
  var original by remember { mutableStateOf<List<androidx.navigation3.runtime.NavKey>?>(null) }
  LaunchedEffect(previewing) {
    if (!previewing) original?.let { pages ->
      backStack.clear()
      backStack.addAll(pages)
      original = null
    }
  }
  val sounds = LocalSounds.current
  LaunchedEffect(backStack, sounds) {
    if (sounds == null) return@LaunchedEffect
    var previous = backStack.size to backStack.lastOrNull()
    snapshotFlow { backStack.size to backStack.lastOrNull() }.collect { next ->
      if (next != previous) sounds.open(back = next.first < previous.first, home = previous.second == Home)
      previous = next
    }
  }
  val context = LocalContext.current
  val appContext = context.applicationContext
  val activity = context as? Activity
  val currentKey = backStack.lastOrNull()
  val root = Environment.getExternalStorageDirectory().absolutePath
  val independent = activity is FolderWindow
  val trail = remember(settingsStore) { Trail(settingsStore::omitted) }
  val tabs = remember(backStack, settingsStore) {
    Tabs(settingsStore, independent, { stack, panes ->
      trail.forward.clear()
      while (backStack.size > 1) backStack.removeLastOrNull()
      backStack.addAll(stack)
      if (panes != null) backStack.add(DualFolders(stack.last().path ?: root, panes))
    }) { stack ->
      trail.forward.clear()
      while (backStack.lastOrNull() is Browser) backStack.removeLastOrNull()
      backStack.addAll(stack)
    }
  }
  var launched by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(tabs) {
    if (!launched && backStack.size == 1 && activity is FolderWindow) {
      val path = activity.intent.getStringExtra("folder")?.takeIf { it == root || it.startsWith("$root/") } ?: root
      tabs.new(path, secret = activity.intent.getBooleanExtra("private", false))
    } else if (!launched && backStack.size == 1 && activity?.intent?.action == android.content.Intent.ACTION_MAIN) {
      val saved = tabs.resume()
      if (saved.isNotEmpty()) {
        backStack.addAll(saved)
        val path = saved.last().path ?: root
        if (settingsStore.panes.isNotBlank() && settingsStore.panesOpen) backStack.add(DualFolders(path))
      }
    }
    launched = true
  }
  if (tabs.workspaces) com.local.filemanager.ui.browser.Workspaces(tabs, settingsStore)
  else if (!independent && !tabs.visible && currentKey == Home && settingsStore.recording) com.local.filemanager.ui.browser.FetchRequests()
  else if (tabs.visible) TabPicker(tabs)
  LaunchedEffect(tabs) {
    settingsStore.moved.collect { move ->
      trail.remap(move)
      tabs.remap(move)
      for (i in backStack.lastIndex downTo 0) {
        val page = backStack[i] as? Browser ?: continue
        val next = page.remap(move)
        if (page == next) continue
        if (!settingsStore.hidden.value && next.path?.contains("/.") == true) backStack.removeAt(i)
        else backStack[i] = next
      }
    }
  }
  val hidden by settingsStore.hidden.collectAsStateWithLifecycle()
  val omitted by settingsStore.omissions.collectAsStateWithLifecycle()
  LaunchedEffect(hidden, omitted, currentKey) {
    trail.hidden(hidden)
    if (!hidden || omitted.isNotEmpty()) {
      tabs.hide()
      for (i in backStack.lastIndex downTo 1) {
        val path = (backStack[i] as? Browser)?.path ?: continue
        if (settingsStore.omitted(path) || !hidden && "/." in path) backStack.removeAt(i)
      }
    }
  }
  androidx.compose.runtime.DisposableEffect(tabs) {
    onDispose {
      if (settingsStore.privacy(tabs, false)) com.local.filemanager.data.ThumbnailLoader.clear()
    }
  }
  LaunchedEffect(currentKey) {
    if (previewing || original != null) return@LaunchedEffect
    val tab = backStack.filterIsInstance<Browser>().lastOrNull()
    if (settingsStore.privacy(tabs, tab != null && tabs.isPrivate(tab.tab))) {
      trail.forward.clear()
      com.local.filemanager.data.ThumbnailLoader.clear()
    }
    if (currentKey is Browser) {
      if (settingsStore.omitted(currentKey.path ?: root)) return@LaunchedEffect
      if (settingsStore.recording) trail.visit(currentKey.path ?: root)
      tabs.visit(backStack.takeLastWhile { it is Browser }.filterIsInstance<Browser>())
    }
    if (currentKey == Home) trail.forward.clear()
    if (!independent && backStack.lastOrNull() == currentKey) {
      settingsStore.workspaceOpen = tab != null && settingsStore.recording
      settingsStore.panesOpen = currentKey is DualFolders && settingsStore.recording
    }
    when (currentKey) {
      is Browser -> settingsStore.visit(currentKey.path ?: root)
      is PreviewFile -> if (!photoImage(currentKey.path)) settingsStore.visit(currentKey.path)
      is TextFile -> settingsStore.visit(currentKey.path)
      is Archive -> settingsStore.visit(currentKey.path)
      is HexFile -> settingsStore.visit(currentKey.path)
      else -> Unit
    }
  }
  val playback by AudioPlayback.state.collectAsStateWithLifecycle()
  val clipboard by FileClipboard.state.collectAsStateWithLifecycle()
  val showClipboard = currentKey == Home && clipboard.isActive
  val transfers by TransferService.queue.collectAsStateWithLifecycle()
  val transitionMode by settingsStore.transitionMode.collectAsStateWithLifecycle()
  val metro = LocalMetro.current
  val aero = LocalAero.current
  val aqua = LocalAqua.current
  val console = LocalConsole.current
  val channel = androidx.compose.runtime.saveable.rememberSaveable(console) { mutableStateOf<String?>(null) }
  com.local.filemanager.ui.theme.Immersive(when (console) {
    Style.Beos, Style.S60, Style.Mobile65 -> currentKey !is VideoPlayer && currentKey !is PreviewFile && currentKey != ThemePhotos
    Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
    Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> false
    null, Style.Ipod, Style.Newton, Style.Ios6, Style.Sense, Style.Holo, Style.TouchWiz -> false
    else -> currentKey == Home
  })
  if (console != null && !independent) {
    val music by settingsStore.music.collectAsStateWithLifecycle()
    val menu = currentKey == Home || currentKey == Settings
    com.local.filemanager.ui.theme.MenuMusic(console, music && menu && !playback.hasTrack && !playback.isBuffering,
      currentKey == Home && channel.value?.startsWith(homebrewKey) == true)
  }
  val xmb = com.local.filemanager.ui.theme.LocalXmb.current
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
  val recovering = copyRecovery()
  Recovery()
  var review by remember { mutableStateOf<List<FileEntry>?>(null) }
  fun reviewMedia(files: List<FileEntry>) {
    if (files.isNotEmpty()) review = files
  }
  review?.let { Review(it) { review = null } }

  val photo = currentKey == ThemePhotos || currentKey is PreviewFile && photoImage(currentKey.path)
  val fullscreen = currentKey is VideoPlayer || photo
  val showMiniPlayer = playback.hasTrack && currentKey != AudioPlayer && !fullscreen

  fun goBack() {
    val leaving = backStack.lastOrNull()
    if (leaving is Browser && backStack.getOrNull(backStack.lastIndex - 1) is Browser) {
      trail.leave(leaving.path ?: root)
    }
    if (backStack.size > 1) backStack.removeLastOrNull() else activity?.finish()
  }

  fun browse(path: String) {
    val current = backStack.lastOrNull() as? Browser
    val target = if (current == null) tabs.target(path) else Browser(path.takeUnless { it == root }, current.tab)
    val index = backStack.indexOfLast { it == target }
    if (index < 0) {
      trail.forward.clear()
      backStack.add(target)
    } else {
      while (backStack.lastIndex > index) goBack()
    }
  }

  fun reveal(file: String) {
    val parent = File(file).parent ?: return
    val current = backStack.lastOrNull() as? Browser
    val tab = current?.tab ?: tabs.target(parent).tab
    trail.forward.clear()
    backStack.add(Browser(parent.takeUnless { it == root }, tab, file))
  }

  val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
  Launcher(settingsStore, ::browse) { action ->
    when (action) {
      "search" -> backStack.add(Analysis(StoragePage.Search.name))
      "analysis" -> backStack.add(Analysis())
      "latest" -> backStack.add(tabs.target(downloads.path).copy(arrivals = true))
      "scan" -> backStack.add(tabs.target(downloads.path).copy(scan = true))
    }
  }

  fun goHome() {
    while (backStack.size > 1) backStack.removeLastOrNull()
  }

  fun openAudioPlayer() {
    if (backStack.lastOrNull() != AudioPlayer) backStack.add(AudioPlayer)
  }

  fun playAudio(tracks: List<AudioTrack>, startIndex: Int) {
    AudioPlayback.playQueue(tracks, startIndex)
    openAudioPlayer()
  }

  val scope = rememberCoroutineScope()
  fun preview(path: String, entries: List<FileEntry>) {
    if (photoImage(path)) backStack.add(PreviewFile(path, scoped = true).apply { photos = entries })
    else backStack.add(PreviewFile(path))
  }

  fun open(file: FileEntry, entries: List<FileEntry>) {
    if (photoImage(file.path)) photoViewed(context, file.path) else settingsStore.visit(file.path)
    if (context.preferred(file.path)) return
    scope.openFile(
      file, entries,
      onEdit = { backStack.add(TextFile(it)) },
      onArchive = { backStack.add(Archive(it)) },
      onPreview = ::preview,
      onPlayVideo = { uri, title -> backStack.add(VideoPlayer(uri, title)) },
      onPlayAudio = ::playAudio,
    ) {
      val intent = FileSharing.buildOpenIntent(context, File(it.path))
      if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show()
      }
    }
  }

  val panel = LocalPanel.current
  val recent = { panel { close -> Opened(settingsStore, ::browse, ::open, close) } }
  WidgetLaunch(settingsStore, ::browse, ::open) { backStack.add(it) }
  val feedback = transferFeedback(transfers.isNotEmpty())
  if (xmb) com.local.filemanager.ui.theme.Wave(when (currentKey) {
    Home, Settings, AudioPlayer, Bin, is Connections, is Browser, is LibraryKey, is Archive, is Analysis, is Media, Server -> true
    else -> false
  })
  val footer = showMiniPlayer || (!fullscreen && transfers.isNotEmpty()) || showClipboard
  val area = when {
    console == Style.Mobile65 && !fullscreen -> Modifier.background(androidx.compose.ui.graphics.Color(0xff090d35)).displayCutoutPadding()
    console == Style.S60 && !fullscreen -> Modifier.background(androidx.compose.ui.graphics.Color(0xff082359)).displayCutoutPadding()
    console == Style.Beos && !fullscreen -> Modifier.background(com.local.filemanager.ui.theme.Be.sky).displayCutoutPadding()
    console == Style.Newton && !fullscreen -> Modifier.newtonFrame()
    console == Style.Palm && currentKey != Home && !fullscreen -> Modifier.palmFrame()
    else -> Modifier
  }
  var palette by remember { mutableStateOf(false) }
  var lowered by remember { mutableStateOf(false) }
  if (currentKey !is Browser && !photo && !palette) Shortcuts { command ->
    when (command) {
      Command.Actions -> palette = true
      else -> return@Shortcuts false
    }
    true
  }
  val reconnect: () -> Unit = { if (backStack.lastOrNull() != Server) backStack.add(Server) }
  val global: Commands.() -> Unit = {
    add(R.string.home) { goHome() }
    add(R.string.internal_storage) { browse(root) }
    add(R.string.cat_downloads) { browse(downloads.path) }
    add(R.string.settings) { if (currentKey != Settings) backStack.add(Settings) }
    add(R.string.settings_language) { if (currentKey != LanguageSettings) backStack.add(LanguageSettings) }
    add(R.string.style_studio) { panel { close -> com.local.filemanager.ui.settings.Studio(settingsStore, close) } }
    add(R.string.reach_mode) { lowered = !lowered }
    add(R.string.shortcuts) { panel { close -> com.local.filemanager.ui.browser.KeyboardHelp(close) } }
    add(R.string.tags) { panel { close -> Collections(settingsStore, ::browse, ::open, close) } }
    workflows(settingsStore.recording, panel, ::reveal, reconnect)
    add(R.string.mount_list) { panel { close -> com.local.filemanager.ui.browser.Mounted(null, { backStack.add(Archive(it)) }, close) } }
    if (settingsStore.recording) add(R.string.clips_title) { panel { close -> com.local.filemanager.ui.browser.ClipHistory(close) } }
    add(R.string.go_path) { panel { close -> com.local.filemanager.ui.browser.Address(root, ::browse, close) } }
    if (settingsStore.recording) add(R.string.offline_check) {
      panel { close -> com.local.filemanager.ui.browser.Offline(emptyMap(), true, close) }
    }
    add(R.string.offline_packs) { panel { close -> com.local.filemanager.ui.browser.Packs(close) } }
    add(R.string.menu_order) { panel { close -> com.local.filemanager.ui.browser.Orders(close) } }
    add(R.string.saved_groups) { panel { close -> com.local.filemanager.ui.browser.Groups(::browse, close) } }
    add(R.string.root_files) { panel { close -> com.local.filemanager.ui.browser.SystemFiles(false, close) } }
    add(R.string.shizuku) { panel { close -> com.local.filemanager.ui.browser.SystemFiles(true, close) } }
    add(R.string.mtp) { panel { close -> com.local.filemanager.ui.browser.Portable(close) } }
    add(R.string.archive_tools) { panel { close -> com.local.filemanager.ui.browser.ArchiveTools(emptyList(), close) } }
    add(R.string.scan_tools) { panel { close -> com.local.filemanager.ui.browser.Scan31(emptyList(), close) } }
    add(R.string.media_tools) { panel { close -> com.local.filemanager.ui.browser.Media31(emptyList(), close) } }
    add(R.string.drive_catalog) { panel { close -> com.local.filemanager.ui.browser.Catalog(emptyList(), close) } }
    add(R.string.concept_search) { panel { close -> com.local.filemanager.ui.viewer.ConceptSearch(close, ::reveal) } }
    add(R.string.video_similar) { panel { close -> com.local.filemanager.ui.viewer.SimilarVideos(close) } }
    add(R.string.vault_title) { panel { close -> com.local.filemanager.ui.browser.Safe(emptyList(), close) } }
    add(R.string.automation) { panel { close -> com.local.filemanager.ui.browser.Automations(null, close) } }
    if (settingsStore.recording) add(R.string.shelf_title) { panel { close -> com.local.filemanager.ui.browser.Shelf(emptyList(), ::reveal, close) } }
    add(R.string.file_handlers) { panel { close -> com.local.filemanager.ui.browser.Handlers(null, close) } }
    add(R.string.time_machine) { panel { close -> com.local.filemanager.ui.browser.Versions(null, ::reveal, close) } }
    add(R.string.recent_opened, recent)
    add(R.string.cat_remote_storage) { backStack.add(Server) }
    add(R.string.trash) { backStack.add(Bin) }
    for (page in StoragePage.entries) add(page.title) { backStack.add(Analysis(page.name)) }
  }
  CompositionLocalProvider(LocalReconnect provides reconnect) {
  BoxWithConstraints(area.fillMaxSize().palette(!palette && !fullscreen) { palette = true }) {
  val gap = if (lowered && !fullscreen && maxHeight > 550.dp) minOf(maxHeight * .3f, 245.dp) else 0.dp
  if (gap > 0.dp) {
    Box(Modifier.fillMaxWidth().height(gap).statusBarsPadding().clickable { lowered = false },
      contentAlignment = Alignment.BottomCenter) {
      Text(stringResource(R.string.reach_mode) + "  ↑", Modifier.padding(14.dp))
    }
  }
  Column(modifier = Modifier.fillMaxSize().padding(top = gap)) {
    Box(
      modifier = Modifier
        .weight(1f)
        .then(
          if (footer || ((aero || aqua) && feedback.currentSnackbarData != null)) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier
        ),
    ) {
      CompositionLocalProvider(
        com.local.filemanager.ui.analysis.LocalSmart provides { id -> backStack.add(Analysis(StoragePage.Search.name, id)) },
        com.local.filemanager.ui.analysis.LocalSearch provides { backStack.add(Analysis(StoragePage.Search.name, query = it)) },
        com.local.filemanager.ui.settings.LocalSample provides { page ->
          if (original == null) original = backStack.toList()
          when (page) {
            R.string.cat_downloads -> backStack.add(Browser(downloads.path))
            R.string.cat_images -> backStack.add(ThemePhotos)
            else -> goHome()
          }
        },
        LocalCommands provides global, LocalPalette provides { palette = true },
        LocalWiiChannel provides channel,
        LocalReveal provides ::reveal,
        com.local.filemanager.ui.browser.LocalShelfFile provides { open(it, listOf(it)) },
        com.local.filemanager.ui.browser.LocalPicture provides { backStack.add(PreviewFile(it)) },
        LocalOpened provides recent, LocalTabs provides tabs, LocalHex provides { backStack.add(HexFile(it)) },
        LocalTags provides { panel { close -> Collections(settingsStore, ::browse, ::open, close) } },
      ) {
      com.local.filemanager.ui.viewer.TranscriptsPanel(::reveal)
      if (palette) Commands(tabs, settingsStore, ::browse, { palette = false }) {}
      NavDisplay(
        backStack = backStack,
        entryDecorators = listOf(
          rememberSaveableStateHolderNavEntryDecorator(),
          rememberViewModelStoreNavEntryDecorator(),
          turnstile(backStack.size),
        ),
        modifier = Modifier.fillMaxSize(),
        onBack = { goBack() },
        transitionSpec = { transitionMode.screenTransition(direction, false, metro, aero, currentKey is Browser, xmb, aqua, console) },
        popTransitionSpec = { transitionMode.screenTransition(direction, true, metro, aero, currentKey is Browser, xmb, aqua, console) },
        predictivePopTransitionSpec = { edge ->
          transitionMode.screenTransition(if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1, true, metro, aero, currentKey is Browser, xmb, aqua, console)
        },
        entryProvider =
          entryProvider {
            entry<Home> {
              val vm: HomeViewModel = viewModel { HomeViewModel(FileRepository(appContext)) }
              val bookmarks by settingsStore.bookmarks.collectAsStateWithLifecycle()
              HomeScreen(
                active = currentKey == Home && !recovering,
                onOpenFile = ::open,
                onOpenFolder = { path -> browse(path ?: root) },
                onProviders = { backStack.add(Connections(it)) },
                onTrash = { backStack.add(Bin) },
                onRemote = { backStack.add(Server) },
                onLibrary = { backStack.add(if (it) LibraryKey(true) else Analysis(StoragePage.Recent.name)) },
                onSearch = { backStack.add(Analysis(StoragePage.Search.name)) },
                onDocuments = { backStack.add(Analysis(StoragePage.Documents.name)) },
                onOpenAnalysis = { backStack.add(Analysis(it.name)) },
                onOpenMedia = { kind -> backStack.add(Media(kind.name)) },
                onOpenSettings = { backStack.add(Settings) },
                viewModel = vm,
                bookmarks = bookmarks,
                onOpenBookmark = ::browse,
                onRemoveBookmark = settingsStore::removeBookmark,
              )
            }
            entry<Browser> { key ->
              val vm: BrowserViewModel =
                viewModel(key = "browser-${key.tab}-${key.path ?: "root"}") {
                  BrowserViewModel(FileRepository(appContext), key.path, settingsStore, key.arrivals)
                }
              val bookmarks by settingsStore.bookmarks.collectAsStateWithLifecycle()
              BrowserScreen(
                tab = key,
                onReview = ::reviewMedia,
                hidden = hidden,
                onEdit = { backStack.add(TextFile(it)) },
                onPreview = ::preview,
                onToggleHidden = settingsStore::toggleHidden,
                onBack = ::goBack,
                viewModel = vm,
                onNavigateHome = { goHome() },
                onOpenPath = ::browse,
                onDual = { backStack.add(DualFolders(it)) },
                onArchive = { backStack.add(Archive(it)) },
                trail = trail,
                previous = if (backStack.getOrNull(backStack.lastIndex - 1) is Browser) ::goBack else null,
                next = if (trail.forward.isEmpty()) null else ({
                  trail.forward.removeLastOrNull()?.let { backStack.add(Browser(it.takeUnless { path -> path == root }, key.tab)) }
                }),
                onPlayVideo = { uri, title -> backStack.add(VideoPlayer(uri, title)) },
                onPlayAudio = { tracks, index -> playAudio(tracks, index) },
                bookmarkedPaths = bookmarks,
                onAddBookmark = { path -> settingsStore.addBookmark(path) },
                onRemoveBookmark = { path -> settingsStore.removeBookmark(path) },
                onOpenSettings = { backStack.add(Settings) },
              )
            }
            entry<DualFolders> { key ->
              Dual(
                path = key.path,
                workspace = key.workspace,
                onClose = ::goBack,
                onBrowse = {
                  goBack()
                  browse(it)
                },
                onOpen = ::open,
              )
            }
            entry<Archive> { key ->
              ArchiveScreen(key.path, ::goBack) {
                goBack()
                browse(it)
              }
            }
            entry<ThemePhotos> { com.local.filemanager.ui.settings.SampleAlbum(::goBack) }
            entry<HexFile> { key -> HexViewer(key.path, ::goBack) }
            entry<TextFile> { key -> Editor(key.path, ::goBack, line = key.line) }
            entry<PreviewFile> { key ->
              if (com.local.filemanager.ui.viewer.readableDocument(key.path)) {
                com.local.filemanager.ui.viewer.DocumentReader(key.path, ::goBack)
              } else CompositionLocalProvider(LocalPhotos provides if (key.scoped) key.photos.orEmpty() else null) {
                Viewer(key.path, ::goBack, key.page, open = { backStack.add(PreviewFile(it)) }) { page ->
                  backStack.add(PdfEdit(key.path, page))
                }
              }
            }
            entry<PdfEdit> { key ->
              PdfEditor(key.path, key.page, ::goBack) { path, keep ->
                if (!keep) goBack()
                backStack.add(PreviewFile(path))
              }
            }
            entry<Connections> { Providers(::goBack, it.tree) }
            entry<Bin> { TrashScreen(::goBack) }
            entry<Server> {
              RemoteScreen(::goBack, { uri, title -> backStack.add(VideoPlayer(uri, title)) }, ::playAudio)
            }
            entry<LibraryKey> { key -> Library(key.apps, ::goBack) }
            entry<Analysis> { key ->
              val vm: AnalysisViewModel = viewModel { AnalysisViewModel(FileRepository(appContext), key.page == StoragePage.Search.name) }
              AnalysisScreen(
                onMatch = { path, line, scanned ->
                  backStack.add(if (scanned) PreviewFile(path, line - 1) else TextFile(path, line))
                },
                onReview = ::reviewMedia,
                viewModel = vm,
                onBrowse = ::browse,
                onOpen = ::open,
                page = StoragePage.valueOf(key.page),
                folderId = key.folder,
                request = key.query,
                onBack = { goBack() },
              )
            }
            entry<Media> { key ->
              val kind = runCatching { MediaKind.valueOf(key.kind) }.getOrDefault(MediaKind.Video)
              val vm: MediaViewModel =
                viewModel(key = "media-${kind.name}") { MediaViewModel(FileRepository(appContext), kind) }
              val gridColumns by settingsStore.mediaGridColumns.collectAsStateWithLifecycle()
              BladeMedia {
                MediaScreen(
                  onBrowse = ::browse,
                  onOpenImage = ::open,
                  onReview = ::reviewMedia,
                  viewModel = vm,
                  onBack = { goBack() },
                  onNavigateHome = { goHome() },
                  onPlayVideo = { uri, title -> backStack.add(VideoPlayer(uri, title)) },
                  onPlayAudio = { tracks, index -> playAudio(tracks, index) },
                  gridColumns = gridColumns,
                  onGridColumnsChange = settingsStore::setMediaGridColumns,
                )
              }
            }
            entry<Settings> {
              val themeMode by settingsStore.themeMode.collectAsStateWithLifecycle()
              val settingsTransition by settingsStore.transitionMode.collectAsStateWithLifecycle()
              val appLanguage by settingsStore.appLanguage.collectAsStateWithLifecycle()
              SettingsScreen(
                themeMode = themeMode,
                transitionMode = settingsTransition,
                appLanguage = appLanguage,
                onSelectTheme = settingsStore::setThemeMode,
                onSelectTransition = settingsStore::setTransitionMode,
                onOpenLanguages = { backStack.add(LanguageSettings) },
                onBack = { goBack() },
              )
            }
            entry<LanguageSettings> {
              val appLanguage by settingsStore.appLanguage.collectAsStateWithLifecycle()
              LanguageSettingsScreen(
                appLanguage = appLanguage,
                onSelectLanguage = settingsStore::setAppLanguage,
                onBack = { goBack() },
              )
            }
            entry<VideoPlayer> { key ->
              val vm: VideoPlayerViewModel =
                viewModel(key = "video-${key.uri}") {
                  VideoPlayerViewModel(appContext, key.uri, key.title)
                }
              BladeMedia { VideoPlayerScreen(viewModel = vm, onBack = { goBack() }) }
            }
            entry<AudioPlayer> {
              BladeMedia { AudioPlayerScreen(onBack = { goBack() }) }
            }
          },
      )
      }
      if (!fullscreen && !aero && !aqua) SnackbarHost(feedback, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding())
    }

    if (!fullscreen && aero) AeroFeedback(feedback, footer)
    if (!fullscreen && aqua) FinderFeedback(feedback, footer)
    if (showClipboard) CompositionLocalProvider(LocalTabs provides tabs) { Clipboard(clipboard) }
    if (!fullscreen && transfers.isNotEmpty()) {
      TransferBar(transfers, if (showMiniPlayer) Modifier else Modifier.navigationBarsPadding())
    }
    val instant = transitionMode == TransitionMode.Instant
    AnimatedVisibility(
      visible = showMiniPlayer,
      enter = if (instant) EnterTransition.None else slideInVertically { it } + fadeIn(),
      exit = if (instant) ExitTransition.None else slideOutVertically { it } + fadeOut(),
    ) {
      MiniPlayerBar(
        state = playback,
        onOpen = { openAudioPlayer() },
        onTogglePlay = { AudioPlayback.togglePlayPause() },
        onNext = { AudioPlayback.skipNext() },
      )
    }
  }
  }
  }
}

private fun TransitionMode.screenTransition(
  direction: Int, back: Boolean, metro: Boolean, aero: Boolean, folder: Boolean, xmb: Boolean, aqua: Boolean, console: Style?,
): ContentTransform {
  if (this == TransitionMode.Instant) return EnterTransition.None togetherWith ExitTransition.None
  if (xmb) {
    val sign = if (back) -direction else direction
    val enter = slideInHorizontally(tween(265)) { sign * it / 3 } + fadeIn(tween(160, 90))
    val exit = slideOutHorizontally(tween(190)) { -sign * it / 3 } + fadeOut(tween(135))
    return enter togetherWith exit
  }
  if (console?.classic == true) {
    val sign = if (back) -direction else direction
    return when (console) {
      Style.Ios6 -> {
        val enter = slideInHorizontally(tween(325)) { sign * it / if (back) 3 else 1 }
        val exit = slideOutHorizontally(tween(325)) { -sign * it / if (back) 1 else 3 }
        (enter togetherWith exit).apply { if (back) targetContentZIndex = -1f }
      }
      Style.Ipod -> slideInHorizontally(tween(190)) { sign * it } togetherWith
        slideOutHorizontally(tween(190)) { -sign * it }
      Style.Holo, Style.TouchWiz -> (slideInHorizontally(tween(225)) { sign * it } + fadeIn(tween(140))) togetherWith
        (slideOutHorizontally(tween(210)) { -sign * it / 3 } + fadeOut(tween(150)))
      Style.Win11 -> (slideInVertically(tween(205)) { if (back) -it / 12 else it / 10 } + fadeIn(tween(140))) togetherWith fadeOut(tween(90))
      Style.Xbox -> (scaleIn(tween(320), initialScale = if (back) 1.16f else .72f) + fadeIn(tween(260))) togetherWith
        (scaleOut(tween(210), targetScale = if (back) .85f else 1.18f) + fadeOut(tween(165)))
      Style.Beos, Style.S60, Style.Mobile65, Style.Newton, Style.Next, Style.Win98, Style.Platinum, Style.Winamp -> fadeIn(tween(70)) togetherWith fadeOut(tween(45))
      Style.Sense -> (slideInVertically(tween(240)) { if (back) -it / 5 else it / 5 } + fadeIn(tween(190))) togetherWith
        (slideOutVertically(tween(175)) { if (back) it / 5 else -it / 5 } + fadeOut(tween(145)))
      Style.Walkman -> (slideInHorizontally(tween(160)) { sign * it } + fadeIn(tween(110))) togetherWith
        slideOutHorizontally(tween(160)) { -sign * it }
      Style.Ps2 -> (scaleIn(tween(340), initialScale = if (back) 1.28f else .68f) + fadeIn(tween(280, 65))) togetherWith
        (scaleOut(tween(230), targetScale = if (back) .7f else 1.33f) + fadeOut(tween(220)))
      else -> (fadeIn(tween(135)) + scaleIn(tween(135), initialScale = if (folder) 1f else .97f)) togetherWith fadeOut(tween(100))
    }
  }
  if (console == Style.Palm) {
    val sign = if (back) -direction else direction
    if (folder) {
      val enter = slideInHorizontally(tween(190)) { sign * it } + fadeIn(tween(115))
      return enter togetherWith (slideOutHorizontally(tween(180)) { -sign * it / 2 } + fadeOut(tween(140)))
    }
    val card = scaleIn(spring(.87f, 495f), initialScale = .71f) + fadeIn(tween(155))
    val minimize = scaleOut(tween(195), targetScale = .71f) + fadeOut(tween(155, 40))
    return if (back) (fadeIn(tween(140)) togetherWith minimize).apply { targetContentZIndex = -1f }
      else card togetherWith fadeOut(tween(155))
  }
  if (console == Style.Blades) {
    val sign = if (back) -direction else direction
    val settle = tween<androidx.compose.ui.unit.IntOffset>(if (folder) 165 else 245,
      easing = androidx.compose.animation.core.LinearOutSlowInEasing)
    val enter = slideInHorizontally(settle) { sign * it / if (folder) 5 else 2 } + fadeIn(tween(160))
    val exit = slideOutHorizontally(tween(170)) { -sign * it / 5 } + fadeOut(tween(130))
    return enter togetherWith exit
  }
  if (console == Style.Vita) {
    val sign = if (back) -direction else direction
    val settle = spring<androidx.compose.ui.unit.IntOffset>(.91f, 495f)
    val enter = slideInHorizontally(settle) { sign * it / 2 } + fadeIn(tween(160))
    val exit = slideOutHorizontally(tween(185)) { -sign * it / 4 } + fadeOut(tween(150))
    return enter togetherWith exit
  }
  if (console == Style.Wii || console == Style.ThreeDS) {
    val depth = if (folder) .94f else if (console == Style.ThreeDS) .76f else .68f
    val length = if (folder) 150 else 240
    val enter = scaleIn(tween(length), initialScale = depth) + fadeIn(tween(length * 2 / 3))
    val exit = scaleOut(tween(length), targetScale = depth) + fadeOut(tween(length * 3 / 4))
    return if (back) (fadeIn(tween(length)) togetherWith exit).apply { targetContentZIndex = -1f }
      else enter togetherWith fadeOut(tween(length * 3 / 4))
  }
  if (aqua) {
    if (folder) return fadeIn(tween(100)) togetherWith fadeOut(tween(110))
    val enter = fadeIn(tween(145)) + scaleIn(tween(175), initialScale = .96f)
    val leave = fadeOut(tween(125)) + scaleOut(tween(150), targetScale = .96f)
    return if (back) (fadeIn(tween(105)) togetherWith leave).apply { targetContentZIndex = -1f }
    else enter togetherWith fadeOut(tween(120))
  }
  if (metro) return fadeIn(tween(105, 235)) togetherWith fadeOut(tween(110, 169))
  if (aero) {
    if (folder) return fadeIn(tween(155)) togetherWith fadeOut(tween(155))
    val ease = androidx.compose.animation.core.LinearOutSlowInEasing
    val appear = scaleIn(tween(225, easing = ease), initialScale = .91f) + fadeIn(tween(170)) +
      slideInVertically(tween(225, easing = ease)) { it / 36 }
    val vanish = scaleOut(tween(165), targetScale = .92f) + fadeOut(tween(160)) +
      slideOutVertically(tween(165)) { it / 36 }
    return if (back) (fadeIn(tween(92)) togetherWith vanish).apply { targetContentZIndex = -1f }
    else appear togetherWith fadeOut(tween(185, 35))
  }
  val shift = spring<androidx.compose.ui.unit.IntOffset>(0.95f, 510f)
  val depth = spring<Float>(1f, 480f)
  val reveal = scaleIn(depth, initialScale = 0.96f) + fadeIn(depth)
  val recede = scaleOut(depth, targetScale = 0.96f) + fadeOut(depth)
  return if (back) {
    (reveal togetherWith (slideOutHorizontally(shift) { direction * it / 3 } + fadeOut(depth))).apply {
      targetContentZIndex = -1f
    }
  } else {
    (slideInHorizontally(shift) { direction * it / 5 } + fadeIn(depth)) togetherWith recede
  }
}
