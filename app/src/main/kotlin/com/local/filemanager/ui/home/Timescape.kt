package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*

@Composable
private fun Infinity(entry: FileEntry, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val hidden by store.omissions.collectAsState()
  val visible by store.paused.collectAsState()
  val launch = LocalShelfFile.current
  val reveal = LocalReveal.current
  val show = LocalPanel.current
  if (visible || !store.recording || store.omitted(entry.path)) {
    LaunchedEffect(Unit) { close() }
    return
  }
  val matches by produceState<List<FileEntry>?>(null, entry.path, hidden) {
    value = null
    value = withContext(Dispatchers.IO) {
      val file = File(entry.path)
      val prefix = file.nameWithoutExtension
      val group = fileKindFor(file.name) == FileKind.Audio
      val list = runCatching { FileRepository(app).listDirectory(file.parent ?: return@withContext emptyList(), false) }
        .getOrElse { return@withContext emptyList() }
      list.filter { item ->
        val name = item.name.substringBeforeLast('.')
        val ending = name.drop(prefix.length).firstOrNull()
        item.path != entry.path && !item.isDirectory && !store.omitted(item.path) &&
          (name.startsWith(prefix, true) && (ending == null || ending in "._- (") ||
            group && name.lowercase() in setOf("album", "cover", "front", "folder") && fileKindFor(item.name) == FileKind.Image)
      }.sortedBy { it.name.lowercase() }
    }
  }
  BrowserSheet(entry.name, close) {
    if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(entry.path) }
    Option(R.string.file_activity, Icons.Rounded.History) { close(); show { done -> Timeline(entry, reveal, done) } }
    Option(R.string.shelf_add, Icons.Rounded.BookmarkAdd) { close(); show { done -> Shelf(listOf(entry.path), reveal, done) } }
    val rows = matches?.filterNot { store.omitted(it.path) }
    if (rows == null) Meter(Modifier.fillMaxWidth()) else if (rows.isNotEmpty()) {
      Detail(stringResource(R.string.companions_title))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
        items(rows, key = { it.path }) { item ->
          Row(Modifier.fillMaxWidth().clickable { close(); if (launch != null) launch(item) else reveal?.invoke(item.path) }
            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(item, Modifier.size(42.dp))
            Text(item.name, Modifier.weight(1f).padding(start = 10.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          }
        }
      }
    }
  }
}

private fun Modifier.horizon() = drawWithCache {
  val w = size.width
  val h = size.height
  val sky = Brush.verticalGradient(listOf(Color(0xff001842), Color(0xff0055a4), Color(0xff1995d2),
    Color(0xff47b7eb), Color(0xff0360a8)))
  val light = Brush.radialGradient(listOf(Color(0xffecffff).copy(.82f), Color(0xff6cd7ed).copy(.32f),
    Color.Transparent), Offset(w * .92f, h * .54f), w * .63f)
  val lines = List(25) { n ->
    val level = n / 24f
    Path().apply {
      moveTo(-w * .13f, h * (.12f + level * .26f))
      cubicTo(w * .38f, h * (.2f + level * .02f), w * .57f, h * (.82f - level * .31f), w * 1.16f, h * (.41f + level * .1f))
    }
  }
  onDrawBehind {
    drawRect(sky)
    drawRect(light)
    lines.forEachIndexed { index, line ->
      drawPath(line, Color.White.copy(if (index == 24) .7f else .09f), style = Stroke(if (index == 24) 1.2.dp.toPx() else 1f))
    }
  }
}

@Composable
internal fun Timescape(s: Places) {
  val story = deliveries(s)
  val choices = listOf(null, HomeCategory.Images, HomeCategory.Video, HomeCategory.Audio, HomeCategory.Documents)
  val targets = choices.map { it?.let(s.desk::find) }
  val symbols = listOf("recent", "pictures", "movies", "music", "documents")
  var filter by rememberSaveable { mutableIntStateOf(0) }
  val recent = story.filter { tile ->
    val file = tile.file ?: return@filter false
    val kind = fileKindFor(file.name)
    when (filter) {
      1 -> kind == FileKind.Image
      2 -> kind == FileKind.Video
      3 -> kind == FileKind.Audio
      4 -> kind !in listOf(FileKind.Image, FileKind.Video, FileKind.Audio) && !file.isDirectory
      else -> true
    }
  }
  val show = LocalPanel.current
  val motion = LocalMotion.current
  val scope = rememberCoroutineScope()
  val tiles = recent.ifEmpty {
    if (filter != 0) listOfNotNull(targets[filter]).ifEmpty { listOf(s.desk.storage) }
    else (s.list + s.all).distinct().filter { it.file == null }
  }
  val pages = key(filter) { rememberPagerState { tiles.size } }
  val current = tiles.getOrNull(pages.currentPage)
  var folders by rememberSaveable { mutableStateOf(false) }
  BackHandler(filter != 0) { filter = 0 }
  if (folders) BrowserSheet(stringResource(R.string.luna_folders), { folders = false }) {
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
      items(s.all) { item -> Place(s, item, click = { folders = false; item.run() }) }
      item { s.drives() }
    }
  }
  Column(Modifier.fillMaxSize().horizon()) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff153a62), Color(0xff031833))))
      .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton({ folders = true }) { Icon(Icons.Rounded.Folder, stringResource(R.string.luna_folders)) }
      Text("Timescape", Modifier.weight(1f), fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label) }
      IconButton(s.menu) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.menu)) }
    }
    Row(Modifier.fillMaxWidth().background(Color(0xff073c72)).padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically) {
      StudioIcon(s.style, "drive", Modifier.size(25.dp))
      Text(s.desk.storage.label, Modifier.weight(1f).clickable(onClick = s.desk.storage.run).padding(10.dp, 13.dp),
        maxLines = 1, fontSize = 15.sp, overflow = TextOverflow.Ellipsis)
      IconButton(s.desk.refresh.run) { Icon(Icons.Rounded.Refresh, s.desk.refresh.label, Modifier.size(20.dp)) }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
      val high = minOf(184.dp, maxHeight * .48f)
      val pitch = high * .53f
      val border = (maxHeight - pitch) / 2
      val wide = minOf(398.dp, maxWidth * .78f)
      VerticalPager(pages, Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = border),
        pageSize = PageSize.Fixed(maxOf(1.dp, pitch)), beyondViewportPageCount = 2,
        key = { index ->
          val tile = tiles.getOrNull(index)
          tile?.file?.path ?: index
        },
        horizontalAlignment = Alignment.CenterHorizontally) { index ->
        val item = tiles.getOrNull(index) ?: return@VerticalPager
        val entry = item.file
        val span = abs(pages.currentPage - index)
        val active = span == 0
        Box(Modifier.zIndex(-span.toFloat()).requiredHeight(high).width(wide).graphicsLayer {
          val distance = index - pages.currentPage - pages.currentPageOffsetFraction
          val amount = abs(distance).coerceIn(0f, 4f)
          translationY = -distance * pitch.toPx() * (if (amount > 1f) .32f else .08f)
          scaleX = 1f - .17f * amount
          scaleY = 1f - .185f * amount
          rotationX = if (motion) -distance.coerceIn(-1f, 1f) * 13f else 0f
          cameraDistance = 11 * density
          alpha = (1f - amount * .22f).coerceAtLeast(.12f)
        }) {
          val borderShape = RoundedCornerShape(6.dp)
          Box(Modifier.fillMaxSize().shadow(if (active) 9.dp else 1.dp, borderShape).clip(borderShape)
            .background(Brush.verticalGradient(listOf(Color(0xff459bd5), Color(0xff104a88))))
            .border(1.dp, Color(0xffccf2ff), borderShape)
            .combinedClickable(onClick = {
              if (active) item.run() else scope.launch {
                if (index >= pages.pageCount) return@launch
                if (motion) pages.animateScrollToPage(index) else pages.scrollToPage(index)
              }
            }, onLongClick = { if (entry != null) show { done -> Infinity(entry, done) } else s.options(item) })) {
            if (entry == null || entry.isDirectory) StudioIcon(s.style, item.picture, Modifier.align(Alignment.Center)
              .padding(bottom = if (high > 108.dp) 21.dp else 0.dp).size(minOf(78.dp, high * .49f)))
            else Thumbnail(entry, Modifier.fillMaxSize().padding(3.dp))
            if (span < 3) Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color(0xde03264b))
              .padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(item.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontSize = 17.sp)
                if (active && item.note.isNotBlank() && high > 128.dp) Text(item.note, fontSize = 12.sp, maxLines = 1,
                  overflow = TextOverflow.Ellipsis, color = s.p.accent)
              }
            }
          }
        }
      }
      if (current?.file != null) {
        val file = current.file
        Box(Modifier.align(Alignment.CenterEnd).padding(end = maxOf(4.dp, (maxWidth - wide) / 2 - 25.dp))
          .size(54.dp).clip(CircleShape).background(Color(0xff013366)).border(1.dp, s.p.accent, CircleShape)
          .clickable(role = Role.Button) { show { done -> Infinity(file, done) } }, contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.AllInclusive, stringResource(R.string.companions_title), Modifier.size(34.dp))
        }
      }
    }
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff0a427b), Color(0xff001126))))
      .padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
      for (index in choices.indices) {
        val picked = index == filter
        val text = targets[index]?.label ?: stringResource(R.string.recent_opened)
        val area = if (picked) Modifier.background(Color(0xff3e8cc5), RoundedCornerShape(6.dp))
          .border(1.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier
        Box(Modifier.size(49.dp).then(area).semantics { contentDescription = text; selected = picked }
          .clickable(role = Role.Tab) { filter = index }, contentAlignment = Alignment.Center) {
          StudioIcon(s.style, symbols[index], Modifier.size(if (picked) 35.dp else 28.dp))
        }
      }
    }
  }
}
