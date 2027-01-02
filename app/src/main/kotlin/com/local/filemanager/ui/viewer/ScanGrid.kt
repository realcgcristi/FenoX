package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Operation
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*

private class ScanTable(val bitmap: Bitmap, val words: List<Word>) {
  private val h = bitmap.height.toFloat()
  private val w = bitmap.width.toFloat()
  private val typical = words.map { it.box.height() }.sorted()[words.size / 2].coerceAtLeast(1)
  private val bands = mutableListOf<MutableList<Word>>()
  init {
    for (word in words.sortedBy { it.box.centerY() }) {
      val previous = bands.lastOrNull()
      if (previous == null || word.box.centerY() - previous.first().box.centerY() > typical * .55f)
        bands += mutableListOf(word)
      else previous += word
    }
    bands.forEach { it.sortBy { part -> part.box.left } }
  }
  val rows = bands.zipWithNext { a, b ->
    (a.maxOf { it.box.centerY() } + b.minOf { it.box.centerY() }) / (2 * h)
  }
  val columns: List<Float> = buildList {
    val seams = IntArray(bitmap.width + 1)
    for (line in bands) for ((a, b) in line.zipWithNext()) {
      if (b.box.left - a.box.right >= typical * .72f) {
        seams[a.box.right]++
        seams[b.box.left]--
      }
    }
    var score = 0
    var start = -1
    // a single blank cell must not join two otherwise distinct gutters
    val minimum = maxOf(if (bands.size > 1) 2 else 1, kotlin.math.ceil(bands.size * .42).toInt())
    for (x in seams.indices) {
      score += seams[x]
      if (score >= minimum) {
        if (start < 0) start = x
      } else if (start >= 0) {
        if (x - start >= typical * .42f && size < 31) add((x + start) / (2 * w))
        start = -1
      }
    }
  }

  fun cells(columns: List<Float>, rows: List<Float>): List<List<GridCell>> {
    val mutable = List(rows.size + 1) { List(columns.size + 1) { mutableListOf<Word>() } }
    for (word in words) {
      val i = rows.count { word.box.centerY() / h > it }
      val j = columns.count { word.box.centerX() / w > it }
      mutable[i][j].add(word)
    }
    return mutable.mapIndexed { i, line ->
      line.mapIndexed { j, items ->
        val text = items.sortedBy { it.box.left }.joinToString(" ") { it.text }
        val bounds = Rect(columns.getOrNull(j - 1) ?: 0f, rows.getOrNull(i - 1) ?: 0f,
          columns.getOrNull(j) ?: 1f, rows.getOrNull(i) ?: 1f)
        GridCell(text, bounds, items.isEmpty() || items.any { it.confidence < 72f } ||
          items.any { it.box.left / w < bounds.left || it.box.right / w > bounds.right })
      }
    }
  }
}

private class GridCell(val initial: String, val bounds: Rect, val uncertain: Boolean) {
  var text by mutableStateOf(initial)
  var reviewed by mutableStateOf(false)
  fun value(): String {
    val raw = text.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ")
    val probe = java.text.Normalizer.normalize(raw.trimStart(), java.text.Normalizer.Form.NFKC)
    val protect = probe.firstOrNull() in listOf('=', '+', '-', '@') ||
      probe.startsWith('0') && probe.length > 1 && probe[1].isDigit()
    return "\"" + (if (protect) "\t" else "") + raw.replace("\"", "\"\"") + "\""
  }
}

private val whole = Rect(0f, 0f, 1f, 1f)

private fun Bitmap.section(rect: Rect): Bitmap {
  val x = (rect.left * width).roundToInt().coerceIn(0, width - 1)
  val y = (rect.top * height).roundToInt().coerceIn(0, height - 1)
  return Bitmap.createBitmap(this, x, y,
    (rect.right * width).roundToInt().coerceIn(x + 1, width) - x,
    (rect.bottom * height).roundToInt().coerceIn(y + 1, height) - y)
}

@Composable
private fun GridImage(
  source: Bitmap, crop: Rect?, columns: List<Float>, rows: List<Float>, vertical: Boolean, focus: Rect?,
  region: (Rect) -> Unit, update: (List<Float>) -> Unit,
) {
  val shade = Color.Black.copy(.5f)
  val line = Color(0xff087cff)
  val guides by rememberUpdatedState(if (vertical) columns else rows)
  val latest by rememberUpdatedState(update)
  val mode = crop != null
  Box(Modifier.aspectRatio(source.width.toFloat() / source.height).pointerInput(mode, source, vertical) {
    fun point(raw: Offset) = Offset((raw.x / size.width).coerceIn(0f, 1f), (raw.y / size.height).coerceIn(0f, 1f))
    fun axis(raw: Offset): Float = if (vertical) point(raw).x else point(raw).y
    fun near(raw: Offset): Int {
      val extent = if (vertical) size.width else size.height
      return guides.indices.minByOrNull { abs(guides[it] - axis(raw)) }
        ?.takeIf { abs(guides[it] - axis(raw)) * extent <= 13.dp.toPx() } ?: -1
    }
    var orig = Offset.Zero
    var active = -1
    detectDragGestures(orientationLock = null, shouldAwaitTouchSlop = { true }, onDragStart = { down, _, _ ->
      orig = point(down.position)
      active = near(down.position)
    }, onDragEnd = { _ -> active = -1 }, onDragCancel = { active = -1 }) { change, _ ->
      change.consume()
      if (mode) {
        val end = point(change.position)
        val rect = Rect(minOf(orig.x, end.x), minOf(orig.y, end.y), maxOf(orig.x, end.x), maxOf(orig.y, end.y))
        if (rect.width >= .02f && rect.height >= .02f) region(rect)
      } else if (active in guides.indices) {
        val min = guides.getOrNull(active - 1) ?: 0f
        val max = guides.getOrNull(active + 1) ?: 1f
        if (max - min >= .01f) latest(guides.toMutableList().apply { set(active, axis(change.position).coerceIn(min + .005f, max - .005f)) })
      }
    }
  }.pointerInput(mode, source, vertical) {
    if (mode) return@pointerInput
    detectTapGestures { point ->
      val extent = if (vertical) size.width else size.height
      val at = (if (vertical) point.x else point.y) / extent
      val index = guides.indices.minByOrNull { abs(guides[it] - at) }
      if (index != null && abs(guides[index] - at) * extent <= 9.dp.toPx()) {
        latest(guides.toMutableList().apply { removeAt(index) })
      } else if (at in 0.01f..0.99f && guides.size < if (vertical) 31 else 199) latest((guides + at).sorted())
    }
  }) {
    Image(source.asImageBitmap(), null, Modifier.fillMaxSize())
    Canvas(Modifier.matchParentSize()) {
      val w = size.width
      val h = size.height
      val frame = crop ?: focus
      if (frame != null) {
        val left = frame.left * w
        val top = frame.top * h
        val right = frame.right * w
        val bottom = frame.bottom * h
        drawRect(shade, Offset.Zero, Size(w, top))
        drawRect(shade, Offset(0f, bottom), Size(w, h - bottom))
        drawRect(shade, Offset(0f, top), Size(left, bottom - top))
        drawRect(shade, Offset(right, top), Size(w - right, bottom - top))
        drawRect(line, Offset(left, top), Size(right - left, bottom - top),
          style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
      }
      for (x in columns) drawLine(line, Offset(w * x, 0f), Offset(w * x, h), (if (vertical) 2 else 1).dp.toPx())
      for (y in rows) drawLine(line, Offset(0f, h * y), Offset(w, h * y), (if (!vertical) 2 else 1).dp.toPx())
    }
  }
}
@Composable
internal fun ScanGrid(entry: FileEntry, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val repo = remember(app) { FileRepository(app) }
  val file = remember(entry.path) { File(entry.path) }
  val pack = currentOcr()
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  var page by remember { mutableIntStateOf(0) }
  var count by remember { mutableIntStateOf(0) }
  var rotation by remember(page) { mutableIntStateOf(0) }
  var crop by remember(page, rotation) { mutableStateOf(whole) }
  var version by remember { mutableStateOf<StorageItem?>(null) }
  var bitmap by remember(page, rotation) { mutableStateOf<Bitmap?>(null) }
  var readError by remember(page, rotation) { mutableStateOf(false) }
  var table by remember { mutableStateOf<ScanTable?>(null) }
  var cells by remember { mutableStateOf<List<List<GridCell>>?>(null) }
  var discard by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  var separators by remember { mutableStateOf(",") }
  var vertical by remember { mutableStateOf(true) }
  var lines by remember(table) { mutableStateOf(table?.rows.orEmpty()) }
  var columns by remember(table) { mutableStateOf(table?.columns.orEmpty()) }
  val grid = table
  val data = cells
  val output = saved
  val image = bitmap
  val language = pack?.code
  val valid = lines.size < 200 && columns.size < 32 && (lines.size + 1) * (columns.size + 1) <= 3000
  fun back() {
    when {
      work.busy -> work.cancel()
      saved != null -> close()
      cells != null && data?.any { row -> row.any { it.text != it.initial } } == true -> discard = true
      cells != null -> cells = null
      table != null -> table = null
      else -> close()
    }
  }
  LaunchedEffect(file, page, rotation) {
    try {
      val source = withContext(Dispatchers.IO) { repo.mediaInput(entry) }
      version = source
      val frame = requireNotNull(render(file, page, 2200))
      count = frame.second.coerceAtLeast(1)
      bitmap = withContext(Dispatchers.Default) { frame.first.asAndroidBitmap().turned(rotation) }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { readError = true }
  }
  DocumentDialog(::back) {
    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.table_read), ::back) {
        if (!work.busy && data == null) {
          if (grid == null) ToolButton({ rotation = (rotation + 90) % 360 }) {
            Icon(Icons.Rounded.RotateRight, stringResource(R.string.scan_rotate))
          }
          ToolButton({
            if (grid == null) crop = whole else { lines = grid.rows; columns = grid.columns }
          }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
        }
      }
      if (work.failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
      when {
        work.busy -> {
          LoadingBar(Modifier.fillMaxWidth())
          PearlButton(work::cancel) { Text(stringResource(R.string.rename_cancel)) }
        }
        output != null -> {
          Text(stringResource(R.string.editor_saved, output.path), Modifier.padding(16.dp))
          ActionButton(close, Modifier.padding(16.dp)) { Text(stringResource(R.string.review_done)) }
        }
        readError -> Detail(stringResource(R.string.viewer_failed))
        image == null -> LoadingBar(Modifier.fillMaxWidth())
        grid != null && data != null -> {
          Text(stringResource(R.string.table_verify), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
          EditCells(grid.bitmap, data, Modifier.weight(1f))
          Text(stringResource(R.string.table_literals), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
          Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            for (separator in listOf(",", ";")) ScopeButton(separators == separator,
              { separators = separator }, { Text(separator, style = MaterialTheme.typography.titleLarge) })
            ActionButton({
              val csv = data.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(separators) { it.value() } }
              work.run({
                repo.mediaCopy(checkNotNull(file.parentFile), file.nameWithoutExtension + ".csv", {
                  version?.matches() == true
                }) { it.writeText(csv) }
              }) { saved = it }
            }, Modifier.weight(1f)) { Text(stringResource(R.string.editor_save) + " CSV") }
          }
        }
        else -> {
          Text(stringResource(if (grid == null) R.string.table_crop else R.string.table_guides),
            Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
          Box(Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(8.dp), contentAlignment = Alignment.Center) {
            GridImage(grid?.bitmap ?: image, if (grid == null) crop else null, columns, lines, vertical, null,
              { crop = it }, { if (vertical) columns = it else lines = it })
          }
          if (grid == null) {
            if (count > 1) Pages(page, count, Modifier, compact = true) { page = it }
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
              OcrButton(pack, Modifier.weight(1f))
              ActionButton({
                val box = crop
                work.run({
                  val pageImage = image.section(box)
                  val words = Recognition(app, requireNotNull(language)).words(pageImage)
                  require(words.isNotEmpty())
                  ScanTable(pageImage, words)
                }) { table = it }
              }, enabled = language != null) { Text(stringResource(R.string.ocr_read)) }
            }
          } else {
            if (!valid) Detail(stringResource(R.string.table_size))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              for (axis in listOf(true, false)) ScopeButton(vertical == axis, { vertical = axis }, {
                Text(stringResource(if (axis) R.string.table_cols else R.string.table_rows) +
                  " " + (if (axis) columns.size + 1 else lines.size + 1))
              })
              val cuts = if (vertical) columns else lines
              val label = stringResource(if (vertical) R.string.table_cols else R.string.table_rows)
              ToolButton({
                val gap = (listOf(0f) + cuts + 1f).zipWithNext().maxBy { it.second - it.first }
                val next = (cuts + (gap.first + gap.second) / 2f).sorted()
                if (vertical) columns = next else lines = next
              }, enabled = cuts.size < if (vertical) 31 else 199) {
                Icon(Icons.Rounded.Add, stringResource(R.string.video_more, label))
              }
              ToolButton({ if (vertical) columns = cuts.dropLast(1) else lines = cuts.dropLast(1) }, enabled = cuts.isNotEmpty()) {
                Icon(Icons.Rounded.Remove, stringResource(R.string.video_less, label))
              }
            }
            ActionButton({ cells = grid.cells(columns, lines) }, Modifier.fillMaxWidth().padding(10.dp), enabled = valid) {
              Text(stringResource(R.string.sync_preview) + " CSV")
            }
          }
        }
      }
    }
    if (discard) WindowPrompt({ discard = false }, title = { Text(stringResource(R.string.table_source)) },
      dismissButton = { PearlButton({ discard = false }) { Text(stringResource(R.string.rename_cancel)) } },
      confirmButton = { ActionButton({ discard = false; cells = null }) { Text(stringResource(R.string.editor_discard)) } })
  }
}

@Composable
private fun EditCells(bitmap: Bitmap, cells: List<List<GridCell>>, modifier: Modifier) {
  var selected by remember { mutableStateOf<GridCell?>(null) }
  val colors = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
    itemsIndexed(cells) { i, row ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text((i + 1).toString(), Modifier.width(34.dp), style = MaterialTheme.typography.labelMedium)
        Row(Modifier.weight(1f).horizontalScroll(scroll)) {
          for (cell in row) {
            val check = !cell.reviewed && cell.uncertain
            Box(Modifier.width(136.dp).padding(2.dp).background(
              if (check) colors.tertiaryContainer else colors.surfaceContainer, MaterialTheme.shapes.small)
              .clickable { selected = cell }.heightIn(min = 50.dp).padding(8.dp), contentAlignment = Alignment.CenterStart) {
              Text(cell.text.ifBlank { "·" }, color = if (check) colors.onTertiaryContainer else colors.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
  val cell = selected ?: return
  var input by remember(cell) { mutableStateOf(cell.text) }
  val section = remember(cell) { bitmap.section(cell.bounds) }
  WindowPrompt({ selected = null }, title = { Text(stringResource(R.string.luna_edit)) }, text = {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Image(section.asImageBitmap(), null, Modifier.fillMaxWidth().height(100.dp))
      EntryField(input, { input = it.take(2048) }, Modifier.fillMaxWidth(), singleLine = true)
    }
  }, dismissButton = { PearlButton({ selected = null }) { Text(stringResource(R.string.rename_cancel)) } },
    confirmButton = {
      ActionButton({ cell.text = input; cell.reviewed = true; selected = null }) { Text(stringResource(R.string.review_done)) }
    })
}
