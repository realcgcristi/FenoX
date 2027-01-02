package com.local.filemanager.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.editor.excerpt
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.rememberFolder
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.mediaCopy
import java.io.File
import kotlinx.coroutines.*

private fun Modifier.journal(right: Boolean) = shadow(3.dp).background(Color(0xfffffef9)).drawBehind {
  val width = size.width
  val pitch = 23.dp.toPx()
  for (i in 1..(size.height / pitch).toInt()) {
    drawLine(Color(0xffe6eced), Offset(0f, i * pitch), Offset(width, i * pitch), 1f)
  }
  val tint = Color.Black.copy(.19f)
  val shade = Brush.horizontalGradient(if (right) listOf(tint, Color.Transparent) else listOf(Color.Transparent, tint))
  val edge = 13.dp.toPx()
  drawRect(shade, Offset(if (right) 0f else width - edge, 0f), Size(edge, size.height))
}

@Composable
internal fun Courier(s: Places) {
  val app = LocalContext.current.applicationContext
  val repo = remember(app) { FileRepository(app) }
  val prefs = SettingsStore.get(app)
  val omitted by prefs.omissions.collectAsState()
  val hidden by prefs.hidden.collectAsState()
  val paused by prefs.paused.collectAsState()
  val drafts = rememberSaveable(omitted, hidden, paused, saver = listSaver<SnapshotStateMap<String, String>, String>(
    save = { state ->
      if (paused || !prefs.recording) emptyList() else state.keys.toList().takeLast(6)
        .filterNot { prefs.omitted(it) || "/." in it }.flatMap { path -> listOf(path, state[path].orEmpty()) }
    },
    restore = { it.chunked(2).map { chunk -> chunk[0] to chunk[1] }.toMutableStateMap() },
  )) { mutableStateMapOf<String, String>() }
  val tabs = LocalTabs.current
  val launch = LocalShelfFile.current
  val reveal = LocalReveal.current
  val fold = LocalFold.current
  val motion = LocalMotion.current
  val clippings = deliveries(s).filter { it.file?.isDirectory == false }.take(8)
  val root = repo.root.path
  var folder by rememberSaveable { mutableStateOf(root) }
  var path by rememberSaveable { mutableStateOf<String?>(null) }
  var right by rememberSaveable { mutableStateOf(false) }
  var edit by rememberSaveable { mutableStateOf<String?>(null) }
  var refresh by remember { mutableIntStateOf(0) }
  val desk = s.desk
  val rows by key(folder, hidden, omitted, s.access) {
    produceState<Result<List<FileEntry>>?>(null, repo.version, refresh) {
      if (s.access) value = withContext(Dispatchers.IO) {
        runCatching {
          require(!prefs.omitted(folder) && (hidden || "/." !in folder))
          repo.listDirectory(folder, hidden).sortedWith(compareByDescending<FileEntry> { it.isDirectory }
            .thenByDescending { it.lastModified })
        }
      }
    }
  }
  val entries = rows?.getOrNull().orEmpty()
  val selected = remember(path, entries) { entries.firstOrNull { it.path == path } }
  fun turn(target: String) {
    path = null
    folder = target
    right = false
  }
  fun up() { turn(File(folder).parent ?: root) }
  fun open() { if (folder == root) desk.storage.run() else tabs?.new(folder) ?: reveal?.invoke(folder) }
  fun visit(file: FileEntry) {
    if (File(file.path).parent != folder) folder = File(file.path).parent ?: root
    if (file.isDirectory) turn(file.path) else {
      path = file.path
      right = true
    }
  }
  LaunchedEffect(omitted, hidden, s.access) {
    if (!s.access || prefs.omitted(folder) || !hidden && "/." in folder) turn(root)
    if (!s.access || path?.let { prefs.omitted(it) || !hidden && "/." in it } == true) path = null
  }
  BackHandler(right || folder != root) { if (right) right = false else up() }
  val section = if (folder == root) desk.storage.label else File(folder).name
  val leaf: @Composable (Boolean, Boolean) -> Unit = { verso, single ->
    Column(Modifier.fillMaxSize().journal(verso).padding(horizontal = 8.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (single && verso || !verso && folder != root) IconButton({ if (verso) right = false else up() }) {
          Icon(if (verso) Icons.Rounded.ChevronLeft else Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up))
        }
        Canvas(Modifier.size(19.dp, 36.dp)) {
          drawPath(Path().apply {
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(center.x, size.height * .76f)
            lineTo(0f, size.height)
            close()
          }, Color(0xffbf4f20))
        }
        Text(if (verso) stringResource(R.string.media_notes) else section, Modifier.weight(1f)
          .clickable(enabled = !verso, onClick = ::open).padding(horizontal = 7.dp, vertical = 10.dp), fontStyle = FontStyle.Italic,
          maxLines = 2, overflow = TextOverflow.MiddleEllipsis, fontSize = 20.sp, lineHeight = 24.sp)
        if (!verso) {
          IconButton(desk.search.run) { Icon(Icons.Rounded.Search, desk.search.label) }
          if (tabs != null) IconButton({ tabs.workspaces = true }) { Icon(Icons.Rounded.FolderSpecial, stringResource(R.string.workspaces)) }
        }
        IconButton(s.menu) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.menu)) }
      }
      if (!verso) {
        Row(Modifier.fillMaxWidth().background(s.p.bar).horizontalScroll(rememberScrollState())) {
          for (item in (s.list + desk.windows + desk.places + desk.prefs).unique()) {
            Text(item.label, Modifier.combinedClickable(onClick = item.run, onLongClick = { s.options(item) })
              .padding(horizontal = 11.dp, vertical = 12.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
          }
        }
        key(folder) {
          LazyVerticalGrid(GridCells.Adaptive(97.dp), Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
            if (folder == root) item(key = "clippings", span = { GridItemSpan(maxLineSpan) }) {
              if (clippings.isEmpty()) Spacer(Modifier.height(1.dp))
              else Column(Modifier.fillMaxWidth().padding(4.dp)) {
                Text(stringResource(R.string.recent_opened), color = s.p.accent, fontStyle = FontStyle.Italic,
                  fontSize = 17.sp, modifier = Modifier.padding(vertical = 5.dp))
                Row(Modifier.fillMaxWidth().background(Color(0xff49382d)).horizontalScroll(rememberScrollState()).padding(5.dp)) {
                  clippings.forEachIndexed { index, tile ->
                    val file = tile.file ?: return@forEachIndexed
                    Column(Modifier.padding(4.dp).width(103.dp).rotate(if (index % 2 == 0) -2f else 2f)
                      .outbound(listOf(file)) { visit(file) }.shadow(2.dp).background(Color.White).padding(5.dp)) {
                      Thumbnail(file, Modifier.fillMaxWidth().height(62.dp))
                      Text(file.name, Modifier.padding(top = 5.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                        fontSize = 12.sp, fontStyle = FontStyle.Italic)
                    }
                  }
                }
              }
            }
            if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
              val text = when {
                !s.access -> desk.storage.label
                rows == null -> stringResource(R.string.loading)
                rows?.isFailure == true -> stringResource(R.string.error_listing, folder)
                else -> stringResource(R.string.empty_folder)
              }
              Text(text, Modifier.fillMaxWidth().clickable(onClick = ::open).padding(10.dp))
            }
            items(entries, key = { it.path }) { item ->
              val touch = if (item.isDirectory) Modifier.clickable { visit(item) }
                else Modifier.outbound(listOf(item)) { visit(item) }
              Column(Modifier.padding(4.dp).then(touch)
                .background(if (item == selected) Color(0xffffe39b) else Color.Transparent).padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (item.isDirectory) FolderSlip(item, hidden, refresh)
                else Box(Modifier.fillMaxWidth().height(64.dp).rotate(if (item.name.length % 2 == 0) 2f else -2f)
                  .shadow(2.dp).background(Color.White).padding(4.dp)) { Thumbnail(item, Modifier.fillMaxSize()) }
                Text(item.name, Modifier.padding(top = 5.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                  style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
              }
            }
          }
        }
      } else {
        val pinned = shelfEntries()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(10.dp)) {
          if (selected != null) item(key = selected.path) {
            Clipping(selected, { launch?.invoke(selected) ?: reveal?.invoke(selected.path) }, { edit = selected.path })
          }
          val target = selected?.path ?: folder
          if (s.access && rows?.isSuccess == true) item(key = "note:" + target) {
            Journal(repo, folder, selected, drafts[target].orEmpty(), {
              if (it.isEmpty()) drafts.remove(target) else drafts[target] = it
            }) { saved ->
              refresh++
              edit = saved
            }
          }
          if (pinned.isNotEmpty()) item { Text(stringResource(R.string.shelf_title), color = s.p.accent, fontWeight = FontWeight.Bold) }
          items(pinned, key = { "pin:" + it.first.path }) { (file, _) ->
            Row(Modifier.fillMaxWidth().clickable {
              if (file.isDirectory) turn(file.path) else launch?.invoke(file) ?: reveal?.invoke(file.path)
            }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
              Thumbnail(file, Modifier.size(48.dp))
              Text(file.name, Modifier.padding(start = 9.dp), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            }
          }
          items(desk.recent) { item -> Place(s, item) }
        }
      }
      Row(Modifier.fillMaxWidth().background(s.p.bar).heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(if (verso) desk.prefs.run else ::open) {
          Icon(if (verso) Icons.Rounded.Settings else Icons.Rounded.FolderOpen, if (verso) desk.prefs.label else stringResource(R.string.quick_open), tint = Color.White)
        }
        if (verso && selected != null) Spot(s.style, listOf(selected), Modifier.weight(1f))
        else Spot(s.style, modifier = Modifier.weight(1f))
        IconButton(if (single) ({ right = !verso }) else s.palette) {
          Icon(if (!single) Icons.Rounded.Bolt else if (verso) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
            stringResource(if (!single) R.string.home_actions else if (verso) R.string.luna_folders else R.string.media_notes), tint = Color.White)
        }
      }
    }
  }
  BoxWithConstraints(Modifier.fillMaxSize().background(s.p.bar).padding(6.dp)) {
    val density = LocalDensity.current
    if (fold != null && !fold.vertical) {
      val top = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
      val h = (fold.start - top - 12.dp).coerceIn(0.dp, maxHeight)
      Column {
        Box(Modifier.height(h)) { leaf(false, false) }
        Spacer(Modifier.height(fold.gap))
        Box(Modifier.weight(1f)) { leaf(true, false) }
      }
    } else if (maxWidth >= 630.dp || fold != null) {
      val w = if (fold == null) maxWidth / 2f - 6.dp else {
        val lateral = with(density) { WindowInsets.safeDrawing.getLeft(this, LayoutDirection.Ltr).toDp() }
        val left = (fold.start - lateral - 12.dp).coerceIn(0.dp, maxWidth)
        if (fold.rtl) (maxWidth - left - fold.gap).coerceAtLeast(0.dp) else left
      }
      Row {
        Box(Modifier.width(w)) { leaf(false, false) }
        Spacer(Modifier.width(fold?.gap ?: 12.dp))
        Box(Modifier.weight(1f)) { leaf(true, false) }
      }
    } else {
      AnimatedContent(right, transitionSpec = {
        val sign = if (targetState) 1 else -1
        if (!motion) EnterTransition.None togetherWith ExitTransition.None else
          (slideInHorizontally(tween(265)) { it * sign } + fadeIn()) togetherWith
          (slideOutHorizontally(tween(265)) { -it * sign / 3 } + fadeOut())
      }, label = "page") { leaf(it, true) }
    }
  }
  edit?.let { Editor(listOf(it), onBack = { edit = null; refresh++ }) }
}

@Composable
private fun Clipping(item: FileEntry, open: () -> Unit, edit: () -> Unit) {
  val kind = fileKindFor(item.name)
  val app = LocalContext.current.applicationContext
  val text by produceState<String?>(null, item) {
    if ((kind == FileKind.Text || kind == FileKind.Code) && SettingsStore.get(app).mask(item.path) == 0) {
      value = withContext(Dispatchers.IO) { runCatching { excerpt(File(item.path)).first.take(1500) }.getOrNull() }
    }
  }
  Column(Modifier.fillMaxWidth().padding(4.dp).rotate(-1f).shadow(3.dp).background(Color.White)
    .clickable(onClick = open).padding(10.dp)) {
    if (text == null) Thumbnail(item, Modifier.fillMaxWidth().height(170.dp))
    else Text(text.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(item.name, Modifier.weight(1f).padding(vertical = 7.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
        style = MaterialTheme.typography.titleSmall)
      if (text != null) IconButton(edit) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit_text_file)) }
    }
  }
}

@Composable
private fun Journal(
  repo: FileRepository, folder: String, source: FileEntry?, body: String, change: (String) -> Unit, saved: (String) -> Unit,
) {
  val app = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var writing by remember { mutableStateOf(false) }
  val title = stringResource(R.string.media_notes)
  val label = (source?.name?.take(58) ?: title) + ".md"
  Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).shadow(1.dp).background(Color(0xffffefae)).padding(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontStyle = FontStyle.Italic, fontSize = 14.sp)
      IconButton({
        writing = true
        scope.launch {
          try {
            val file = withContext(Dispatchers.IO) {
              val prefs = SettingsStore.get(app)
              repo.mediaCopy(File(folder), label, { !prefs.omitted(folder) && (source == null || !prefs.omitted(source.path)) }) {
                it.writeText(body)
              }
            }
            change("")
            saved(file.path)
          } catch (cancel: CancellationException) {
            throw cancel
          } catch (_: Exception) {
            Toast.makeText(app, R.string.editor_write, Toast.LENGTH_SHORT).show()
          } finally {
            writing = false
          }
        }
      }, enabled = !writing && body.isNotBlank()) { Icon(Icons.Rounded.Save, stringResource(R.string.editor_save)) }
    }
    BasicTextField(body, { if (it.length <= 16000) change(it) }, Modifier.fillMaxWidth().heightIn(min = 77.dp),
      enabled = !writing, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(0xff192962), lineHeight = 23.sp),
      decorationBox = { field ->
        if (body.isEmpty()) Text(title, color = Color(0xff7d691d), fontStyle = FontStyle.Italic)
        field()
      })
    Text(folder, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, color = Color(0xff68570e))
  }
}

@Composable
private fun FolderSlip(item: FileEntry, hidden: Boolean, revision: Int) {
  val folder = rememberFolder(item, hidden, revision)
  val tint = when (item.name) {
    "DCIM", "Pictures" -> Color(0xff96c2ce)
    "Download", "Documents" -> Color(0xfff1cf75)
    "Music", "Movies" -> Color(0xffe39976)
    else -> Color(0xffdfd0a8)
  }
  Box(Modifier.size(73.dp, 55.dp).rotate((item.name.length % 5 - 2).toFloat())) {
    Box(Modifier.align(Alignment.TopStart).size(32.dp, 12.dp).background(tint))
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp).shadow(1.dp).background(tint))
    val sample = folder.files.firstOrNull()
    if (sample != null) {
      Box(Modifier.align(Alignment.Center).rotate(4f).size(58.dp, 43.dp).shadow(1.dp).background(Color.White).padding(2.dp)) {
        Thumbnail(sample, Modifier.fillMaxSize())
      }
    }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (sample == null) 38.dp else 21.dp)
      .background(Brush.verticalGradient(listOf(lerp(tint, Color.White, .42f), tint)))
      .border(.6.dp, Color(0x67826c45)), contentAlignment = Alignment.Center) {
      folder.count?.let { Text(it.toString(), color = Color(0xff523813), fontSize = 12.sp) }
    }
  }
}
