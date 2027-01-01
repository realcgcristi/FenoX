package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

internal val LocalShelfFile = staticCompositionLocalOf<((FileEntry) -> Unit)?> { null }

@Composable
internal fun StepShelf(selected: List<String>, home: () -> Unit, hold: (() -> Unit)? = null, downloads: (() -> Unit)?) {
  val tabs = LocalTabs.current
  val store = SettingsStore.get(LocalContext.current)
  val paused by store.paused.collectAsStateWithLifecycle()
  val enabled = tabs?.isPrivate(tabs.active) != true && !paused && store.recording
  if (!enabled && selected.isNotEmpty()) return
  val entries = if (enabled) shelfEntries() else emptyList()
  val launch = LocalShelfFile.current
  val scope = rememberCoroutineScope()
  val panel = LocalPanel.current
  val reveal = LocalReveal.current
  fun show(add: List<String>) = panel { close -> Shelf(add, reveal, close) }
  val label = stringResource(if (selected.isEmpty()) R.string.shelf_title else R.string.shelf_add)
  val width = Modifier.width(88.dp)
  val area = if (enabled) Modifier.shelfDrop(::show) else Modifier
  LazyRow(Modifier.fillMaxWidth().then(area).padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
    if (selected.isEmpty()) item {
      StepItem(stringResource(R.string.home), "home", width, click = home)
    }
    if (enabled) item { StepItem(label, "shelf", width, click = { show(selected) }) }
    if (downloads != null && selected.isEmpty()) item {
      StepItem(stringResource(R.string.cat_downloads), "downloads", width, hold = hold, click = downloads)
    }
    items(entries, key = { it.first.path }) { (file, stamp) ->
      val icon = if (file.isDirectory) "folder" else when (fileKindFor(file.name)) {
        FileKind.Image -> "pictures"
        FileKind.Audio -> "music"
        FileKind.Video -> "movies"
        FileKind.Archive -> "archive"
        FileKind.Apk -> "applications"
        else -> "text"
      }
      StepItem(file.name, icon, if (file.isDirectory) width.landing(file.path) else width, hold = { show(emptyList()) }) {
        scope.launch {
          val valid = withContext(Dispatchers.IO) {
            Shelves.inspect(file.path) != null && version(File(file.path)) == stamp
          }
          if (!valid) show(emptyList())
          else if (file.isDirectory && tabs != null) tabs.new(file.path)
          else if (!file.isDirectory && launch != null) launch(file)
          else reveal?.invoke(file.path)
        }
      }
    }
  }
}

@Composable
internal fun StepBar(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val tabs = LocalTabs.current
  val fallback = rememberSaveable { mutableStateOf(false) }
  val folded = tabs?.folded ?: fallback
  Column(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding().background(colors.surfaceContainer)) {
    if (selecting || searching) {
      Row(Modifier.fillMaxWidth().stepEdge(), verticalAlignment = Alignment.CenterVertically) {
        navigationIcon()
        Box(Modifier.weight(1f).then(if (searching) Modifier.background(colors.surface).stepEdge(true).padding(7.dp) else Modifier)) { title() }
        actions()
      }
      if (selecting && !folded.value) Row(Modifier.fillMaxWidth()) { finder() }
    } else {
      StepTitle(folder, if (folded.value) R.string.preview_expand else R.string.preview_collapse, { folded.value = !folded.value },
        leading = if (folded.value) navigationIcon else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (tabs != null) IconButton({ tabs.visible = true }) { Icon(Icons.Filled.FilterNone, stringResource(R.string.tabs)) }
          if (folded.value) actions()
        }
      }
      if (!folded.value) {
        Row(Modifier.fillMaxWidth()) { finder() }
        Row(Modifier.fillMaxWidth().stepEdge(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) { path() }
          actions()
        }
      }
    }
  }
}

@Composable
internal fun StepToolbar(back: () -> Unit, next: (() -> Unit)?, grid: Boolean, covers: Boolean, search: () -> Unit,
  view: (Boolean, Boolean) -> Unit,
) {
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
    AquaTool(R.string.folder_previous, back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
    AquaTool(R.string.folder_next, { next?.invoke() }, enabled = next != null) { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) }
    AquaTool(if (grid) R.string.list_view else R.string.grid_view, { view(!grid, false) }) {
      Icon(if (grid) Icons.AutoMirrored.Filled.List else Icons.Filled.GridView, null)
    }
    AquaTool(R.string.search, search) { AquaIcon("search", Modifier.size(26.dp)) }
    AquaTool(R.string.quick_look, { view(false, !covers) }, selected = covers) { Icon(Icons.Filled.ViewCarousel, null) }
  }
}

@Composable
internal fun StepPath(state: BrowserUiState, modifier: Modifier, home: () -> Unit, open: (String) -> Unit) {
  val root = Environment.getExternalStorageDirectory()
  val screen = LocalConfiguration.current
  val compact = screen.screenHeightDp < 510 || LocalDensity.current.fontScale > 1.4f
  val wide = screen.screenWidthDp >= 720 && !compact
  val selecting = state.selectedPaths.isNotEmpty()
  val track = rememberScrollState()
  LaunchedEffect(state.path, track.maxValue) { track.scrollTo(track.maxValue) }
  val strip = @Composable {
    if (state.hasAccess && (!compact || selecting)) {
      Box(if (wide) Modifier.widthIn(max = 298.dp) else Modifier) {
        StepShelf(remember(state.selectedPaths) { state.selectedPaths.toList() }, home) {
          open(File(root, Environment.DIRECTORY_DOWNLOADS).path)
        }
      }
    }
    if (!selecting || !compact) Row(Modifier.fillMaxWidth().stepEdge(true).padding(2.dp).horizontalScroll(track),
      verticalAlignment = Alignment.CenterVertically) {
      @Composable fun part(name: String, art: String, path: String?, click: () -> Unit) {
        val link = path?.let { Modifier.siblings(it, open) } ?: Modifier
        val active = state.path == path
        if (compact) {
          StepKey(name, click, link, active) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              AquaIcon(art, Modifier.size(25.dp))
              Text(name, Modifier.widthIn(max = 130.dp).padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                style = MaterialTheme.typography.labelMedium)
            }
          }
        } else StepItem(name, art, link.width(99.dp), active, click = click)
      }
      if (compact || selecting || !state.hasAccess) {
        part(stringResource(R.string.home), "home", null, home)
        Icon(Icons.Filled.ArrowRight, null, Modifier.size(18.dp))
      }
      part(stringResource(R.string.internal_storage), "drive", root.path) { open(root.path) }
      for (entry in state.segments) {
        Icon(Icons.Filled.ArrowRight, null, Modifier.size(18.dp))
        part(entry.name, "folder", entry.path) { open(entry.path) }
      }
    }
  }
  if (wide) Row(modifier, verticalAlignment = Alignment.CenterVertically) { strip() }
  else Column(modifier) { strip() }
}

@Composable
private fun ColumnItem(path: String, label: String, selected: Boolean, open: (String) -> Unit, art: String = "folder") {
  Row(Modifier.fillMaxWidth().landing(path) { open(path) }
    .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
    .clickable(role = Role.Button) { open(path) }.heightIn(min = 48.dp)
    .padding(start = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    AquaIcon(art, Modifier.size(26.dp))
    Text(label, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { this.selected = selected },
      style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    Icon(Icons.Filled.ArrowRight, null, Modifier.size(18.dp))
  }
}

@Composable
private fun Ancestor(folder: File, child: File, showHidden: Boolean, revision: Int, modifier: Modifier, open: (String) -> Unit) {
  val app = LocalContext.current.applicationContext
  val files by produceState<List<FileEntry>?>(null, folder, showHidden, revision) {
    value = null
    value = withContext(Dispatchers.IO) {
      try {
        val repo = FileRepository(app)
        require(folder.canonicalFile == folder && folder.startsWith(repo.root))
        repo.listDirectory(folder.path, showHidden).filter {
          it.isDirectory && !Trash.reserved(it.path) && File(it.path).canonicalPath == it.path
        }.sortedBy { it.name.lowercase() }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { emptyList() }
    }
  }
  val scroll = rememberLazyListState()
  LaunchedEffect(child, files) {
    val index = files?.indexOfFirst { it.path == child.path } ?: -1
    if (index >= 0) scroll.scrollToItem(index)
  }
  Column(modifier.background(MaterialTheme.colorScheme.surfaceContainer).stepEdge(true).padding(3.dp)) {
    val label = if (folder == Environment.getExternalStorageDirectory()) stringResource(R.string.internal_storage) else folder.name
    StepKey(label, { open(folder.path) }, Modifier.fillMaxWidth().landing(folder.path)) {
      Text(label, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
    val entries = files
    if (entries == null) Meter() else LazyColumn(state = scroll) {
      items(entries, key = { it.path }) { item ->
        ColumnItem(item.path, item.name, child.path == item.path, open)
      }
    }
  }
}

@Composable
internal fun StepColumns(state: BrowserUiState, hidden: Boolean, home: () -> Unit, open: (String) -> Unit,
  content: @Composable () -> Unit,
) {
  if (LocalConsole.current != Style.Next || !state.hasAccess || state.filtering) return content()
  val root = Environment.getExternalStorageDirectory()
  val here = File(state.path)
  val current = LocalContext.current
  val fold = LocalFold.current?.takeIf { it.vertical }
  val pins by SettingsStore.get(current).bookmarks.collectAsStateWithLifecycle()
  BoxWithConstraints(Modifier.fillMaxSize().stepEdge(true).padding(2.dp)) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    if (maxWidth < 630.dp * scale) return@BoxWithConstraints content()
    Row(Modifier.fillMaxSize()) {
      val parents = remember(state.path, fold) {
        generateSequence(here) { if (it == root) null else it.parentFile }
          .takeWhile { it.startsWith(root) }.take(if (fold == null) 3 else 2).toList().asReversed()
      }
      val fill = Modifier.weight(1f).fillMaxHeight()
      if (parents.size < 3 && (fold == null || state.isRoot)) {
        Column(fill.background(MaterialTheme.colorScheme.surfaceContainer).stepEdge(true).padding(3.dp)
          .verticalScroll(rememberScrollState())) {
          StepKey(stringResource(R.string.home), home, Modifier.fillMaxWidth()) { Text(stringResource(R.string.home)) }
          val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
          val documents = File(root, Environment.DIRECTORY_DOCUMENTS)
          ColumnItem(root.path, stringResource(R.string.internal_storage), state.isRoot, open, "drive")
          ColumnItem(downloads.path, stringResource(R.string.cat_downloads), here == downloads, open, "downloads")
          ColumnItem(documents.path, stringResource(R.string.cat_documents), here == documents, open, "documents")
          pins.filter { it.startsWith(root.path + "/") && (hidden || "/." !in it) &&
            it != downloads.path && it != documents.path }.distinct().forEach { path ->
            ColumnItem(path, File(path).name, here.path == path, open)
          }
        }
      }
      for ((folder, child) in parents.zipWithNext()) {
        key(folder) { Ancestor(folder, child, hidden, state.revision, fill, open) }
      }
      if (fold != null) Spacer(Modifier.width(fold.gap))
      Box(Modifier.weight(if (fold != null) 1f else if (state.isRoot) 2f else 1.5f).fillMaxHeight()) { content() }
    }
  }
}
