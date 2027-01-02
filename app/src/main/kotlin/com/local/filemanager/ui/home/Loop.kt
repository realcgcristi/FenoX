package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun deliveries(s: Places): List<DeskItem> {
  val reveal = LocalReveal.current
  val launch = LocalShelfFile.current
  val entries = inbox(s.access).orEmpty().filterNot { it.later }.flatMap { it.items.take(12) }
    .sortedByDescending { it.received ?: it.lastModified }.take(18)
  val rows = entries.map { file ->
    DeskItem(file.name, "new", file.source ?: formatSize(file.sizeBytes), file = file) {
      if (launch != null && !file.isDirectory) launch(file) else reveal?.invoke(file.path)
    }
  }
  return (s.desk.recent + rows).distinctBy { it.file?.path }
}

@Composable
internal fun Spot(style: Style, chosen: List<FileEntry> = emptyList(), modifier: Modifier = Modifier) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val tabs = LocalTabs.current
  val paused by store.paused.collectAsState()
  if (paused || !store.recording || tabs?.isPrivate(tabs.active) == true) return
  val entries = shelfEntries()
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  val scope = rememberCoroutineScope()
  val kin = style == Style.Kin
  var fan by remember { mutableStateOf(false) }
  val label = stringResource(if (chosen.isEmpty()) R.string.shelf_title else R.string.shelf_add)
  fun add(paths: List<String>) {
    if (paths.any { store.omitted(it) || "/." in it }) {
      android.widget.Toast.makeText(app, R.string.not_available, android.widget.Toast.LENGTH_SHORT).show()
      return
    }
    fan = false
    show { close -> Shelf(paths, reveal, close) }
  }
  fun activate() {
    if (chosen.isNotEmpty() || entries.isEmpty()) add(chosen.map { it.path }) else fan = !fan
  }
  val area = modifier.shelfDrop(::add).semantics(mergeDescendants = true) {
    contentDescription = label
    stateDescription = (chosen.size.takeIf { it > 0 } ?: entries.size).toString()
  }
  if (kin) {
    val ring = style.surface().accent
    Box(area.size(55.dp).clip(CircleShape).background(Color.White)
      .clickable(role = Role.Button, onClickLabel = label, onClick = ::activate)
      .padding(3.dp).background(ring, CircleShape), contentAlignment = Alignment.Center) {
      if (entries.isEmpty() && chosen.isEmpty()) Box(Modifier.size(12.dp).background(Color.White, CircleShape))
      else Text(if (chosen.isEmpty()) entries.size.toString() else "+" + chosen.size, color = Color.Black,
        fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 17.sp)
    }
  } else {
    Row(area.background(Color(0xff352a23)).clickable(role = Role.Button, onClick = ::activate)
      .heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center) {
      Icon(Icons.Rounded.Bookmark, null, Modifier.size(21.dp), tint = Color(0xfff1c74a))
      Text(label + " · " + entries.size, Modifier.padding(horizontal = 6.dp), color = Color.White,
        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
  if (!fan) return
  BrowserSheet(if (kin) "Spot" else label, { fan = false }) {
    val pile = entries.take(5)
    Box(Modifier.fillMaxWidth().height(107.dp), contentAlignment = Alignment.Center) {
      pile.forEachIndexed { index, (file, _) ->
        val offset = index - (pile.size - 1) / 2f
        Box(Modifier.offset((offset * 32).dp, (kotlin.math.abs(offset) * 5).dp)
          .rotate(offset * 11f).size(73.dp, 82.dp).shadow(3.dp).background(Color.White)
          .padding(4.dp)) { Thumbnail(file, Modifier.fillMaxSize()) }
      }
    }
    val prefs = remember { app.getSharedPreferences("shelf", 0) }
    var removing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 225.dp)) {
      items(entries, key = { it.first.path }) { (file, stamp) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(file.name, Modifier.weight(1f).clickable(enabled = reveal != null) {
            fan = false
            reveal?.invoke(file.path)
          }.padding(vertical = 14.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          IconButton({
            val key = Shelves.key(Shelves.current(app).takeIf { prefs.getBoolean("linked", false) }.orEmpty())
            removing = true
            scope.launch {
              val removed = withContext(Dispatchers.IO) {
                runCatching {
                  val rows = Shelves.read(app, key)
                  check(rows[file.path] == stamp)
                  Shelves.save(app, key, rows - file.path)
                }.isSuccess
              }
              removing = false
              if (!removed) android.widget.Toast.makeText(app, R.string.action_problem, android.widget.Toast.LENGTH_SHORT).show()
            }
          }, enabled = !removing) {
            Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " " + file.name)
          }
        }
      }
    }
    ActionButton({
      fan = false
      show { close -> Shelf(emptyList(), reveal, close, choose = true) }
    }, Modifier.fillMaxWidth(), enabled = !removing && entries.isNotEmpty()) { Text(stringResource(R.string.selection_review)) }
  }
}

@Composable
internal fun Kin(s: Places) {
  val desk = s.desk
  val screen = rememberPagerState(initialPage = 1) { 3 }
  val colors = s.p
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  val latest = deliveries(s)
  val panels = listOf(stringResource(R.string.home_actions), "Loop", stringResource(R.string.home_pinned))
  fun go(page: Int) {
    scope.launch { if (motion) screen.animateScrollToPage(page) else screen.scrollToPage(page) }
  }
  BackHandler(screen.currentPage != 1) { go(1) }
  Column(Modifier.fillMaxSize().background(colors.page).padding(horizontal = 9.dp)) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(panels[screen.currentPage].uppercase(), Modifier.weight(1f).clickable(onClick = s.menu)
        .padding(4.dp, 10.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = colors.accent,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      IconButton(desk.search.run) { Icon(Icons.Rounded.Search, desk.search.label) }
      IconButton(s.menu) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.menu)) }
    }
    HorizontalPager(screen, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 10.dp,
      verticalAlignment = Alignment.Top) { page ->
      if (page == 1) {
        val fixed = (listOf(desk.storage) + desk.quick.take(3)).distinct()
        val cards = (fixed.take(2) + latest.take(4) + fixed.drop(2) + s.list + latest.drop(4) + s.all).unique()
        BoxWithConstraints(Modifier.fillMaxSize()) {
          val count = if (maxWidth > 680.dp) 4 else if (maxWidth > 495.dp) 3 else 2
          LazyColumn(Modifier.fillMaxSize()) {
            item {
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(count) { lane ->
                  Column(Modifier.weight(1f)) {
                    cards.forEachIndexed { index, item ->
                      if (index % count == lane) Tile(item, s, index % 4 == 0)
                    }
                  }
                }
              }
            }
            item { s.drives() }
          }
        }
      } else {
        val items = if (page == 0) (listOf(desk.storage, desk.prefs, desk.customize) + desk.tabs + s.all).distinct()
          else (desk.pins + desk.windows + desk.groups[R.string.bookmarks].orEmpty()).distinct()
        LazyVerticalGrid(GridCells.Adaptive(97.dp), Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          items(items.ifEmpty { listOf(desk.customize) }) { item ->
            Column(Modifier.background(colors.panel).combinedClickable(onClick = item.run, onLongClick = { s.options(item) })
              .padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
              StudioIcon(s.style, item.picture, Modifier.size(54.dp))
              Text(item.label, color = colors.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      for (side in listOf(0, 2)) {
        if (side == 2) Spot(s.style)
        val active = screen.currentPage == side
        val title = if (active) panels[1] else panels[side]
        Text(title.uppercase(), Modifier.weight(1f).background(Color.White).clickable { go(if (active) 1 else side) }
          .padding(horizontal = 8.dp, vertical = 13.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun Tile(item: DeskItem, s: Places, tall: Boolean) {
  val file = item.file
  val event = if (file != null && !file.isDirectory) Modifier.outbound(listOf(file), item.run)
    else Modifier.combinedClickable(onClick = item.run, onLongClick = { s.options(item) })
  Column(Modifier.fillMaxWidth().padding(bottom = 5.dp).background(s.p.panel).then(event)) {
    Text(item.label.uppercase(), Modifier.padding(7.dp, 5.dp), color = s.p.accent, fontWeight = FontWeight.Bold,
      maxLines = 2, overflow = TextOverflow.MiddleEllipsis, fontSize = 14.sp, lineHeight = 16.sp)
    Box(Modifier.fillMaxWidth().height(if (tall) 104.dp else 72.dp)
      .background(Brush.linearGradient(listOf(Color(0xff343632), Color(0xff111210)))), contentAlignment = Alignment.Center) {
      if (file != null && file.isDirectory) {
        val preview = com.local.filemanager.ui.icons.rememberFolder(file, false, 0)
        if (preview.files.isEmpty()) StudioIcon(s.style, item.picture, Modifier.size(49.dp))
        else Thumbnail(preview.files.first(), Modifier.fillMaxSize())
      } else if (file != null) Thumbnail(file, Modifier.fillMaxSize())
      else StudioIcon(s.style, item.picture, Modifier.size(if (tall) 64.dp else 48.dp))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(item.note.ifBlank { item.label }, Modifier.weight(1f).padding(7.dp, 6.dp), maxLines = 2,
        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
      if (file != null && !file.isDirectory) {
        val show = LocalPanel.current
        val reveal = LocalReveal.current
        IconButton({ show { close -> Shelf(listOf(file.path), reveal, close) } }) {
          Icon(Icons.Rounded.AddCircleOutline, stringResource(R.string.shelf_add), tint = s.p.accent)
        }
      }
    }
  }
}
