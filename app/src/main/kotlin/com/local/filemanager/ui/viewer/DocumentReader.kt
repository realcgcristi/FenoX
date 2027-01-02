package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.ArchiveRar
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun DocumentDialog(dismiss: () -> Unit, content: @Composable () -> Unit) {
  Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Surface(Modifier.fillMaxSize()) { content() }
  }
}

@Composable
internal fun DocumentHeader(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
  if (LocalAqua.current) return AquaHeader(title, back, actions)
  Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).statusBarsPadding()
    .heightIn(min = 54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    ToolButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up)) }
    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
      maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    actions()
  }
}

internal fun documentFailure(error: Throwable): Int {
  if (error is CancellationException) throw error
  return when (error) {
    is DocumentLimit -> R.string.document_limit
    is ArchiveRar -> R.string.archive_rar
    else -> R.string.viewer_failed
  }
}

@Composable
internal fun DocumentTool(file: File, reveal: ((String) -> Unit)?, close: () -> Unit) {
  DocumentDialog(close) { DocumentReader(file.path, close) }
}

@Composable
internal fun DocumentReader(path: String, back: () -> Unit) {
  BackHandler(onBack = back)
  val file = remember(path) { File(path) }
  when (file.extension.lowercase()) {
    in specimens -> return Specimen(file, back)
    in markupPages -> return Website(file, back)
  }
  var book by remember(path) { mutableStateOf<Publication?>(null) }
  var error by remember(path) { mutableIntStateOf(0) }
  LaunchedEffect(path) {
    try {
      book = publication(File(path))
    } catch (e: Exception) {
      error = documentFailure(e)
    }
  }
  val source = book
  if (source == null) Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
    DocumentHeader(File(path).name, back)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      if (error == 0) Spinner() else Text(stringResource(error), Modifier.padding(24.dp))
    }
  } else key(source.file.path, source.version) { ReadingRoom(source, back) }
}

@Composable
private fun ReadingRoom(book: Publication, back: () -> Unit) {
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val paused by store.paused.collectAsStateWithLifecycle()
  val prefs = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
  val key = remember { UUID.nameUUIDFromBytes((book.file.path + ":" + book.version).toByteArray()).toString() }
  val persist = !paused && store.recording && "/." !in book.file.path && !store.omitted(book.file.path)
  val count = book.pages.size
  val start = remember { if (persist) prefs.getInt(key, 0).coerceIn(0, count - 1) else 0 }
  val pager = rememberPagerState(initialPage = start) { count }
  val page = pager.currentPage
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  val zoom = remember(page) { Zoom() }
  var marks by remember { mutableStateOf(if (persist) prefs.getStringSet("marks:$key", null).orEmpty()
    .mapNotNull { it.toIntOrNull()?.takeIf(book.pages.indices::contains) }.toSet() else emptySet()) }
  val marked = page in marks
  var text by rememberSaveable { mutableIntStateOf(18) }
  var index by rememberSaveable { mutableStateOf(false) }
  var editing by rememberSaveable(page) { mutableStateOf(false) }
  var options by rememberSaveable { mutableStateOf(Delimited()) }
  var preview by rememberSaveable { mutableStateOf(false) }
  var large by rememberSaveable { mutableStateOf(false) }
  val canRead = !book.comic && !book.table
  val selected = book.pages[page].title
  fun move(target: Int) {
    scope.launch {
      if (motion && kotlin.math.abs(target - page) == 1) pager.animateScrollToPage(target) else pager.scrollToPage(target)
    }
  }
  LaunchedEffect(pager.settledPage, persist) {
    if (persist && store.recording) prefs.edit().putInt(key, pager.settledPage).apply()
  }
  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).imePadding()) {
    DocumentHeader(selected.ifBlank { book.file.name }, back) {
      if (book.type == "csv" || book.type == "tsv") ToolButton({ preview = true }) {
        Icon(Icons.Rounded.Tune, stringResource(R.string.documents_csv))
      }
      if (book.type in officeTypes) ToolButton({ editing = true }) {
        Icon(Icons.Rounded.Edit, stringResource(R.string.luna_edit))
      }
      if (canRead) ToolButton({ large = !large }) { Icon(Icons.Rounded.FormatSize, stringResource(R.string.photo_size)) }
      if (book.comic) ZoomButton(zoom)
      if (count > 1 || canRead) ToolButton({
        marks = if (marked) marks - page else marks + page
        if (persist && store.recording) prefs.edit().putStringSet("marks:$key", marks.map(Int::toString).toSet()).apply()
      }) { Icon(if (marked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
        stringResource(if (marked) R.string.action_remove_bookmark else R.string.action_add_bookmark)) }
      if (count > 1 || marks.isNotEmpty()) ToolButton({ index = true }) {
        Icon(Icons.Rounded.MenuBook, stringResource(R.string.pdf_contents))
      }
    }
    if (canRead && large) Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      Text(stringResource(R.string.photo_size), style = MaterialTheme.typography.labelLarge)
      Slider(text.toFloat(), { text = it.toInt() }, Modifier.weight(1f), valueRange = 13f..36f)
      Text(text.toString(), style = MaterialTheme.typography.titleMedium)
    }
    val bottom = if (count <= 1) Modifier.navigationBarsPadding() else Modifier
    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).then(bottom), userScrollEnabled = !book.table && zoom.scale <= 1f) { i ->
      val location = if (persist) "chapter:$key:$i" else null
      key(options) { DocumentLeaf(book, i, location, text, if (i == page) zoom else remember { Zoom() }, options) }
    }
    if (count > 1) Pages(page, count, Modifier.fillMaxWidth(), onPage = ::move)
  }
  if (preview) CsvPreview(book, options, { preview = false }) {
    options = it
    preview = false
  }
  if (editing) OfficeEdit(book, book.pages[page]) { editing = false }
  if (index) {
    var only by remember { mutableStateOf(false) }
    val targets = remember(only, marks) { if (only) marks.sorted() else book.pages.indices.toList() }
    val list = key(only) { rememberLazyListState(if (only) 0 else page) }
    WindowPrompt(onDismissRequest = { index = false },
      title = { Text(stringResource(if (only) R.string.bookmarks else R.string.pdf_contents)) },
      text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), state = list) {
          items(targets, key = { it }) { i ->
            Row(Modifier.fillMaxWidth().clickable { index = false; move(i) }.heightIn(min = 48.dp).padding(5.dp)
              .semantics { this.selected = i == page }, verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (i in marks) Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp))
              Text(book.pages[i].title.ifBlank { stringResource(R.string.viewer_page, i + 1, count) }, Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
              if (book.pages[i].title.isNotBlank()) Text((i + 1).toString())
            }
          }
        }
      }, confirmButton = {
        PearlButton({ index = false }) { Text(stringResource(R.string.properties_close)) }
      }, dismissButton = if (marks.isEmpty()) null else ({
        PearlButton({ only = !only }) { Text(stringResource(if (only) R.string.pdf_contents else R.string.bookmarks)) }
      }))
  }
}

@Composable
private fun DocumentLeaf(book: Publication, index: Int, location: String?, text: Int, zoom: Zoom, options: Delimited) {
  var content by remember(book, index) { mutableStateOf<DocumentPage?>(null) }
  var error by remember(book, index) { mutableIntStateOf(0) }
  LaunchedEffect(book, index) {
    try {
      content = book.read(index, options)
    } catch (e: Exception) {
      error = documentFailure(e)
    }
  }
  val page = content
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    when {
      error != 0 -> Text(stringResource(error), Modifier.padding(24.dp))
      page == null -> Spinner()
      page.rows != null -> GridTable(page.rows, page.pending, options.header)
      page.text.isEmpty() -> Text(stringResource(R.string.quick_empty))
      book.comic -> Illustration(book, checkNotNull(page.text.first().image), zoom)
      else -> {
        val context = LocalContext.current
        val prefs = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
        val store = SettingsStore.get(context)
        val start = if (location != null) prefs.getInt(location, 0).coerceIn(page.text.indices) else 0
        val offset = if (location != null) prefs.getInt("offset:$location", 0).coerceAtLeast(0) else 0
        val state = rememberLazyListState(start, offset)
        if (location != null) {
          fun save(position: Int, delta: Int) {
            if (store.recording && !store.omitted(book.file.path)) prefs.edit().putInt(location, position).putInt("offset:$location", delta).apply()
          }
          LaunchedEffect(location, state) {
            snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }.collectLatest { (i, y) ->
              delay(350)
              save(i, y)
            }
          }
          DisposableEffect(location, state) {
            onDispose { save(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
          }
        }
        SelectionContainer {
          LazyColumn(Modifier.widthIn(max = 750.dp).fillMaxHeight().fillMaxWidth(), state = state,
            contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(page.text) { line ->
              if (line.image != null) Illustration(book, line.image, null)
              else {
                val size = if (line.heading) text + 6 else text
                Text(line.text, style = MaterialTheme.typography.bodyLarge, fontSize = size.sp,
                  lineHeight = (size * 1.48f).sp, fontWeight = if (line.heading) FontWeight.Bold else FontWeight.Normal)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Illustration(book: Publication, path: String, zoom: Zoom?) {
  var image by remember(book, path) { mutableStateOf<ImageBitmap?>(null) }
  var error by remember(book, path) { mutableIntStateOf(0) }
  LaunchedEffect(book, path) {
    try {
      image = book.image(path)
    } catch (e: Exception) {
      error = documentFailure(e)
    }
  }
  val bitmap = image
  when {
    error != 0 -> Text(stringResource(error), style = MaterialTheme.typography.labelMedium)
    bitmap == null -> Box(Modifier.fillMaxWidth().height(126.dp), contentAlignment = Alignment.Center) { Spinner() }
    zoom != null -> Picture(bitmap, path.substringAfterLast('/'), zoom, paging = true)
    else -> Image(bitmap, path.substringAfterLast('/'), Modifier.fillMaxWidth().heightIn(max = 600.dp)
      .aspectRatio(bitmap.width.toFloat() / bitmap.height))
  }
}
private fun letters(column: Int): String {
  var rest = column + 1
  var label = ""
  while (rest > 0) {
    label = ('A' + (rest - 1) % 26) + label
    rest = (rest - 1) / 26
  }
  return label
}

private class RowOrder(val index: Int, val value: String) {
  val number = if (value.length < 128) value.toBigDecimalOrNull() else null
}

private suspend fun order(rows: List<List<String>>, query: String, header: Boolean, column: Int, descending: Boolean): List<Int> =
  withContext(Dispatchers.Default) {
    val result = mutableListOf<RowOrder>()
    for ((i, row) in rows.withIndex()) {
      if (i % 512 == 0) ensureActive()
      if (i == 0 && header) continue
      if (query.isBlank() || row.any { it.contains(query, ignoreCase = true) }) result += RowOrder(i, row.getOrNull(column).orEmpty())
    }
    if (column >= 0) result.sortWith { a, b ->
      when {
        a.value.isBlank() -> if (b.value.isBlank()) 0 else 1
        b.value.isBlank() -> -1
        else -> {
          val comparison = when {
            a.number != null && b.number != null -> a.number.compareTo(b.number)
            a.number != null -> -1
            b.number != null -> 1
            else -> a.value.compareTo(b.value, ignoreCase = true)
          }
          if (descending) -comparison else comparison
        }
      }
    }
    result.map { it.index }
  }

@Composable
private fun GridTable(rows: List<List<String>>, pending: Boolean, first: Boolean) {
  if (rows.isEmpty()) {
    Text(stringResource(R.string.quick_empty))
    return
  }
  var query by rememberSaveable { mutableStateOf("") }
  var column by rememberSaveable { mutableIntStateOf(-1) }
  var descending by rememberSaveable { mutableStateOf(false) }
  var header by rememberSaveable { mutableStateOf(first) }
  val count = remember(rows) { rows.maxOf { it.size } }
  var result by remember(rows) { mutableStateOf<List<Int>?>(null) }
  val table = rememberLazyListState()
  val scroll = rememberScrollState()
  val colors = MaterialTheme.colorScheme
  var detail by remember { mutableStateOf<Pair<Int, Int>?>(null) }
  LaunchedEffect(query, column, descending, header, rows) {
    if (query.isNotBlank()) delay(120)
    result = order(rows, query.trim(), header, column, descending)
    table.scrollToItem(0)
  }
  Column(Modifier.fillMaxSize()) {
    if (pending) Text(stringResource(R.string.media_recalculate), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      style = MaterialTheme.typography.bodyMedium)
    EntryField(query, { query = it.take(512) }, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
      label = { Text(stringResource(R.string.search)) }, singleLine = true,
      trailingIcon = {
        if (query.isNotBlank()) ToolButton({ query = "" }) {
          Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
        }
      })
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { header = !header }
      .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      AquaCheck(header, null)
      Text(stringResource(R.string.document_header), Modifier.weight(1f).padding(horizontal = 6.dp),
        style = MaterialTheme.typography.labelLarge)
      Text((result?.size ?: rows.size).toString(), style = MaterialTheme.typography.labelMedium)
    }
    val data = result
    if (data == null) LoadingBar(Modifier.fillMaxWidth())
    else BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
      val width = 151.dp
      val pixels = with(LocalDensity.current) { width.toPx() }
      val window = (maxWidth / width).toInt() + 2
      val first by remember(count, pixels) { derivedStateOf { (scroll.value / pixels).toInt().coerceIn(0, count - 1) } }
      val last = (first + window).coerceAtMost(count)
      @Composable
      fun stripe(row: Int, tint: Boolean) {
        val labels = row < 0
        Row(Modifier.fillMaxWidth().height(if (labels && header) 65.dp else 44.dp)
          .background(if (labels) colors.surfaceContainerHigh else if (tint) colors.surfaceContainerLow else colors.surface),
          verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.width(58.dp).fillMaxHeight().background(colors.surfaceContainer)
            .border(.5.dp, colors.outlineVariant), contentAlignment = Alignment.Center) {
            if (labels) ToolButton({ column = -1; descending = false }, enabled = column >= 0) {
              Icon(Icons.Rounded.Sort, stringResource(R.string.sort), Modifier.size(21.dp))
            } else Text((row + 1).toString(), style = MaterialTheme.typography.labelMedium)
          }
          Spacer(Modifier.width(width * first))
          for (c in first until last) {
            val value = if (!labels) rows[row].getOrNull(c).orEmpty() else letters(c)
            Row(Modifier.width(width).fillMaxHeight().border(.5.dp, colors.outlineVariant)
              .clickable {
                if (!labels) detail = row to c else when {
                  column != c -> { column = c; descending = false }
                  !descending -> descending = true
                  else -> { column = -1; descending = false }
                }
              }.padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(value, maxLines = if (labels) 1 else 2, overflow = TextOverflow.Ellipsis,
                  style = if (labels) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                  color = if (c == column && labels) colors.primary else colors.onSurface)
                if (labels && header) Text(rows.first().getOrNull(c).orEmpty(),
                  style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (labels && c == column) Icon(if (descending) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                stringResource(R.string.sort), Modifier.size(17.dp))
            }
          }
        }
      }
      Column(Modifier.fillMaxSize().horizontalScroll(scroll).width(width * count + 58.dp)) {
        stripe(-1, false)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = table) {
          itemsIndexed(data, key = { _, row -> row }) { i, row -> stripe(row, i % 2 == 1) }
        }
      }
      if (data.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.align(Alignment.Center))
    }
  }
  detail?.let { (row, column) ->
    WindowPrompt(onDismissRequest = { detail = null }, title = { Text(letters(column) + (row + 1)) },
      text = { SelectionContainer { Text(rows[row].getOrNull(column).orEmpty(), Modifier.verticalScroll(rememberScrollState())) } },
      confirmButton = { PearlButton({ detail = null }) { Text(stringResource(R.string.properties_close)) } })
  }
}
