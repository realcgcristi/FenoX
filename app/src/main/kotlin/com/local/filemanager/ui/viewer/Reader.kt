package com.local.filemanager.ui.viewer

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

// serialize page rendering and closing on the same dispatcher
private val raster = Dispatchers.IO.limitedParallelism(1)

internal suspend fun readPdf(context: Context, file: File, requested: Int, attachment: String?, password: String?, ready: (Reader) -> Unit) {
  withContext(raster) {
    val identity = "${file.path}:${file.length()}:${file.lastModified()}"
    val key = attachment ?: UUID.nameUUIDFromBytes(identity.toByteArray()).toString()
    val prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE)
    val store = SettingsStore.get(context)
    fun allowed() = store.recording && "/." !in file.path && !store.omitted(file.path)
    val persist = allowed()
    context.forReading(file, password).use { descriptor ->
      val renderer = if (password != null && android.os.Build.VERSION.SDK_INT >= 35) {
        PdfRenderer(descriptor, android.graphics.pdf.LoadParams.Builder().setPassword(password).build())
      } else PdfRenderer(descriptor)
      renderer.use { pdf ->
        require(pdf.pageCount > 0)
        val start = (if (requested >= 0) requested else if (persist) prefs.getInt(key, 0) else 0).coerceIn(0, pdf.pageCount - 1)
        val ratio = pdf.openPage(start).use { it.width.toFloat() / it.height }
        val offset = if (requested >= 0 || !persist) 0f else prefs.getFloat("offset:$key", 0f)
        val info = PdfInfo(context.applicationContext, file, password)
        try {
          val reader = Reader(pdf, prefs, key, start, ratio, offset, info) { persist && allowed() }
          withContext(Dispatchers.Main.immediate) { ready(reader) }
          awaitCancellation()
        } finally {
          info.close()
        }
      }
    }
  }
}

internal class Reader(
  private val pdf: PdfRenderer,
  private val prefs: SharedPreferences,
  private val key: String,
  val start: Int,
  val ratio: Float,
  val offset: Float,
  val info: PdfInfo,
  private val keep: () -> Boolean,
) {
  val count = pdf.pageCount
  val list = LazyListState(start)
  val page by derivedStateOf {
    val info = list.layoutInfo
    val first = info.visibleItemsInfo.firstOrNull()
    val near = first != null && first.offset + first.size <= minOf(first.size / 2, info.viewportSize.height / 3)
    if (near) info.visibleItemsInfo.getOrNull(1)?.index ?: list.firstVisibleItemIndex else list.firstVisibleItemIndex
  }
  var marks by mutableStateOf(
    prefs.takeIf { keep() }?.getStringSet("marks:$key", null).orEmpty().mapNotNull { it.toIntOrNull() }.filter { it in 0 until count }.sorted(),
  )
    private set
  var scale by mutableFloatStateOf(1f)
    private set
  var x by mutableFloatStateOf(0f)
    private set
  var viewport by mutableStateOf(IntSize.Zero)
  var match by mutableStateOf<PdfMatch?>(null)
  var selection by mutableStateOf<PdfSelection?>(null)
  var notes by mutableStateOf(false)
  var request by mutableStateOf<PdfRequest?>(null)
  enum class Picker { Pages, Bookmarks, Contents }
  var picker by mutableStateOf<Picker?>(null)
  private val previews = LruCache<Int, ImageBitmap>(16)

  fun toggle(index: Int) {
    marks = if (index in marks) marks - index else (marks + index).sorted()
    if (keep()) prefs.edit().putStringSet("marks:$key", marks.mapTo(mutableSetOf()) { it.toString() }).apply()
  }

  fun position(): Pair<Int, Float>? {
    val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return null
    if (first.size <= 0 || viewport.width <= 0) return null
    return first.index to (-first.offset.toFloat() / first.size).coerceIn(0f, 1f)
  }

  fun save(point: Pair<Int, Float>?) {
    if (point == null || !keep()) return
    prefs.edit().putInt(key, point.first).putFloat("offset:$key", point.second).apply()
  }

  fun jump(index: Int, hit: PdfMatch? = null) {
    selection = null
    scale = 1f
    x = 0f
    val top = if (hit == null) 0 else (hit.y * viewport.width - viewport.height * .35f).roundToInt()
    list.requestScrollToItem(index, top.coerceAtLeast(0))
  }

  fun pan(delta: Float) {
    val limit = viewport.width * (scale - 1f) / 2
    x = (x + delta).coerceIn(-limit, limit)
  }

  fun zoom(center: Offset, factor: Float, motion: Offset = Offset.Zero) {
    val next = (scale * factor).coerceIn(1f, 5f)
    val ratio = next / scale
    val anchor = list.layoutInfo.visibleItemsInfo.lastOrNull { it.offset <= center.y } ?: return
    val focus = center.x - viewport.width / 2f
    scale = next
    pan((x - focus) * (ratio - 1) + motion.x)
    val offset = (center.y - anchor.offset) * ratio - center.y - motion.y
    list.requestScrollToItem(anchor.index, offset.roundToInt())
  }

  fun toggleZoom(center: Offset = Offset(viewport.width / 2f, viewport.height / 2f)) {
    zoom(center, if (scale > 1f) 1f / scale else 2.5f)
  }

  suspend fun render(index: Int, width: Int): ImageBitmap = withContext(raster) {
    draw(index, width, 6000)
  }

  suspend fun preview(index: Int): ImageBitmap = withContext(raster) {
    previews.get(index) ?: draw(index, 240, 240).also { previews.put(index, it) }
  }

  private fun draw(index: Int, width: Int, height: Int): ImageBitmap =
    pdf.openPage(index).use { page ->
      val pixels = minOf(3_200_000L, Runtime.getRuntime().maxMemory() / 64)
      val factor = minOf(
        width.toFloat() / page.width, height.toFloat() / page.height,
        sqrt(pixels.toFloat() / page.width / page.height),
      )
      val w = (page.width * factor).roundToInt().coerceAtLeast(1)
      val h = (page.height * factor).roundToInt().coerceAtLeast(1)
      val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(android.graphics.Color.WHITE)
      page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
      bitmap.asImageBitmap()
    }
}

@Composable
internal fun Continuous(reader: Reader) {
  val list = reader.list
  LaunchedEffect(reader) {
    val width = snapshotFlow { reader.viewport.width }.first { it > 0 }
    list.scrollToItem(reader.start, (reader.offset * width / reader.ratio).roundToInt())
    snapshotFlow { if (!list.isScrollInProgress) reader.position() else null }.collectLatest {
      delay(250)
      reader.save(it)
    }
  }
  DisposableEffect(reader) { onDispose { reader.save(reader.position()) } }

  Box(
    Modifier.fillMaxSize().padding(10.dp).clipToBounds()
      .onSizeChanged { size ->
        val old = reader.viewport
        reader.viewport = size
        if (old.width > 0 && size.width != old.width) {
          list.requestScrollToItem(list.firstVisibleItemIndex, (size.width.toFloat() / old.width * list.firstVisibleItemScrollOffset).roundToInt())
          reader.pan(0f)
        }
      }
      .pointerInput(reader) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          var pinch = false
          do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
              pinch = true
              reader.zoom(event.calculateCentroid(useCurrent = false), event.calculateZoom(), event.calculatePan())
            }
            if (pinch) event.changes.forEach { it.consume() }
          } while (event.changes.any { it.pressed })
        }
      }
      .draggable(rememberDraggableState(reader::pan), Orientation.Horizontal, enabled = reader.scale > 1f),
  ) {
    if (reader.viewport.width > 0) LazyColumn(
      state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(reader.count) { index -> Leaf(reader, index) }
    }
    PageTools(reader)
  }
}

@Composable
private fun Leaf(reader: Reader, index: Int) {
  val viewport = reader.viewport
  val width = viewport.width
  val zoom = reader.scale
  val target = (width * if (zoom < 1.4f) 1.35f else if (zoom < 2.4f) 2f else 3.5f).roundToInt().coerceIn(640, 3584)
  var image by remember(reader, index) { mutableStateOf<ImageBitmap?>(null) }
  var failed by remember(reader, index) { mutableStateOf(false) }
  LaunchedEffect(reader, index, target, width > 0) {
    if (width <= 0) return@LaunchedEffect
    if (image != null) delay(150)
    try {
      image = reader.render(index, target)
      failed = false
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    }
  }
  val frame = image
  val ratio = if (frame == null) reader.ratio else frame.width.toFloat() / frame.height
  val height = (width * zoom / ratio).coerceIn(40f, 32000f)
  val last = index == reader.count - 1
  val label = stringResource(R.string.viewer_page, index + 1, reader.count)
  val density = LocalDensity.current
  val minHeight = with(density) { (if (last) viewport.height else 0).toDp() }
  Box(Modifier.fillMaxWidth().heightIn(min = minHeight), contentAlignment = if (reader.count == 1) Alignment.Center else Alignment.TopCenter) {
    Box(
      Modifier.fillMaxWidth().height(with(density) { height.toDp() })
        .then(if (LocalAqua.current) Modifier.shadow(4.dp) else Modifier).background(Color.White)
        .semantics { contentDescription = label },
      contentAlignment = Alignment.Center,
    ) {
      when {
        frame != null -> Canvas(Modifier.fillMaxSize()
          .pdfGestures(reader, index, stringResource(R.string.pdf_select))) {
          val w = size.width * zoom
          val h = size.height
          val left = (size.width - w) / 2f + reader.x
          drawImage(frame, dstOffset = IntOffset(left.roundToInt(), 0), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
          val hit = reader.match
          if (hit?.page == index) for (box in hit.boxes) {
            drawRect(Color(0x66FFB900), Offset(left + box.left * w, box.top * h), Size(box.width * w, box.height * h))
          }
          reader.selection?.takeIf { it.page == index }?.draw(this, left, w)
        }
        failed -> Text(stringResource(R.string.viewer_failed), color = Color.DarkGray)
        else -> CircularProgressIndicator(Modifier.size(24.dp), color = Color.DarkGray)
      }
      reader.selection?.takeIf { it.page == index }?.let { Handles(it, reader, height) }
    }
  }
}

@Composable
internal fun Bookmark(reader: Reader, index: Int) {
  val marked = index in reader.marks
  IconButton(onClick = { reader.toggle(index) }, modifier = Modifier.crystal()) {
    Icon(
      if (marked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
      stringResource(if (marked) R.string.action_remove_bookmark else R.string.action_add_bookmark),
    )
  }
}

@Composable
internal fun PagePreview(reader: Reader, index: Int, modifier: Modifier) {
  var image by remember(reader, index) { mutableStateOf<ImageBitmap?>(null) }
  var failed by remember(reader, index) { mutableStateOf(false) }
  LaunchedEffect(reader, index) {
    try {
      image = reader.preview(index)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    }
  }
  Box(modifier, contentAlignment = Alignment.Center) {
    val frame = image
    when {
      frame != null -> Image(frame, null, Modifier.fillMaxSize())
      failed -> Text(stringResource(R.string.viewer_failed), style = MaterialTheme.typography.bodySmall)
      else -> CircularProgressIndicator(Modifier.size(20.dp))
    }
  }
}

@Composable
internal fun Destinations(reader: Reader) {
  var number by rememberSaveable { mutableStateOf((reader.page + 1).toString()) }
  val page = number.toIntOrNull()?.takeIf { it in 1..reader.count }
  fun close() { reader.picker = null }
  fun select(index: Int) {
    reader.jump(index)
    close()
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = ::close,
    title = { Text(stringResource(R.string.reader_jump)) },
    text = {
      Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
          number, { number = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.pdf_pages)) },
          suffix = { Text("/ ${reader.count}") }, isError = number.isNotEmpty() && page == null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
          keyboardActions = KeyboardActions(onGo = { if (page != null) select(page - 1) }),
        )
        val marks = reader.picker == Reader.Picker.Bookmarks
        val contents = reader.picker == Reader.Picker.Contents
        Row(
          Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(!marks && !contents, { reader.picker = Reader.Picker.Pages }, label = { Text(stringResource(R.string.pdf_pages)) })
          FilterChip(marks, { reader.picker = Reader.Picker.Bookmarks }, label = { Text(stringResource(R.string.bookmarks)) })
          FilterChip(contents, { reader.picker = Reader.Picker.Contents }, label = { Text(stringResource(R.string.pdf_contents)) })
          if (marks && reader.page !in reader.marks) Bookmark(reader, reader.page)
        }
        val frame = Modifier.fillMaxWidth().heightIn(max = 300.dp)
        if (contents) Chapters(reader, ::select, frame)
        else if (marks) LazyColumn(frame) {
          items(reader.marks, key = { it }) { index ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              TextButton(onClick = { select(index) }, modifier = Modifier.weight(1f).crystal()) {
                Text(stringResource(R.string.viewer_page, index + 1, reader.count), Modifier.weight(1f))
              }
              Bookmark(reader, index)
            }
          }
        } else LazyVerticalGrid(
          columns = GridCells.Adaptive(76.dp), state = rememberLazyGridState(reader.page), modifier = frame,
          horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(reader.count) { index ->
            val current = index == reader.page
            val label = stringResource(R.string.viewer_page, index + 1, reader.count)
            Surface(
              onClick = { select(index) },
              modifier = Modifier.semantics { selected = current; contentDescription = label },
              color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
              shape = MaterialTheme.shapes.small,
            ) {
              Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PagePreview(reader, index, Modifier.fillMaxWidth().aspectRatio(.8f))
                Text((index + 1).toString(), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      ActionButton({ if (page != null) select(page - 1) }, enabled = page != null) { Text(stringResource(R.string.quick_open)) }
    },
    dismissButton = { TextButton(::close) { Text(stringResource(R.string.rename_cancel)) } },
  )
}
