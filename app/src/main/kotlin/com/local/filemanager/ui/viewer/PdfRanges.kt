package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.*

private fun Bitmap.separator(qr: Boolean): Boolean {
  val pixels = IntArray(width * height)
  getPixels(pixels, 0, width, 0, 0, width, height)
  if (qr) {
    val source = RGBLuminanceSource(width, height, pixels)
    val reader = QRCodeReader()
    try {
      reader.decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true))
      return true
    } catch (_: ReaderException) { return false }
    finally { reader.reset() }
  }
  val histogram = IntArray(256)
  val dx = width / 64
  val dy = height / 64
  val count = (width - 2 * dx) * (height - 2 * dy)
  for (y in dy until height - dy) for (x in dx until width - dx) {
    val rgb = pixels[y * width + x]
    histogram[(Color.red(rgb) + Color.green(rgb) * 2 + Color.blue(rgb)) / 4]++
  }
  var light = 0
  var paper = 255
  while (paper > 0) {
    light += histogram[paper]
    if (light >= count / 4) break
    paper--
  }
  if (paper < 175) return false
  var ink = 0
  for (level in 0..minOf(210, paper - 32)) {
    ink += histogram[level]
    if (ink > maxOf(3, count / if (level < 128) 9000 else 1100)) return false
  }
  return true
}

private suspend fun File.separators(qr: Boolean, count: Int, progress: (Int) -> Unit): Set<Int> {
  val found = mutableSetOf<Int>()
  ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
    PdfRenderer(fd).use { document ->
      check(document.pageCount == count)
      for (index in 0 until count) {
        currentCoroutineContext().ensureActive()
        document.openPage(index).use { page ->
          val scale = ThumbnailLoader.scale(page.width, page.height, if (qr) 1650 else 630)
          val image = Bitmap.createBitmap((page.width * scale).roundToInt().coerceAtLeast(1),
            (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
          try {
            image.eraseColor(Color.WHITE)
            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            if (image.separator(qr)) found.add(index)
          } finally { image.recycle() }
        }
        progress(index + 1)
      }
    }
  }
  return found
}

private fun List<IntRange>.describe() = joinToString(", ") {
  if (it.first == it.last) (it.first + 1).toString() else (it.first + 1).toString() + "-" + (it.last + 1)
}

private fun partitions(pages: Int, markers: Set<Int>, qr: Boolean, keep: Boolean): List<IntRange> {
  val parts = mutableListOf<IntRange>()
  var first = 0
  for (index in markers.sorted()) {
    val end = if (qr || !keep) index else index + 1
    if (end > first) parts.add(first until end)
    first = if (qr) index else index + 1
  }
  if (first < pages) parts.add(first until pages)
  return parts
}

private fun pdfGroups(value: String, count: Int): List<IntRange> {
  if (value.isBlank()) return emptyList()
  val used = mutableSetOf<Int>()
  val parts = mutableListOf<IntRange>()
  for (text in value.split(',')) {
    val elements = text.trim().replace('–', '-').split('-')
    if (elements.size > 2) return emptyList()
    val from = elements.first().trim().toIntOrNull() ?: return emptyList()
    val to = elements.last().trim().toIntOrNull() ?: return emptyList()
    if (from !in 1..count || to !in from..count) return emptyList()
    val range = from - 1 until to
    if (range.any { !used.add(it) }) return emptyList()
    parts.add(range)
  }
  return parts
}

private val splitWorker = Dispatchers.IO.limitedParallelism(1)

@Composable
private fun RangeCover(file: File, number: Int) {
  val image by produceState<ImageBitmap?>(null, number) {
    value = withContext(splitWorker) {
      runCatching {
        ThumbnailLoader.page(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), number, 148)
          .first.asImageBitmap()
      }.getOrNull()
    }
  }
  Box(Modifier.size(46.dp, 62.dp)) { image?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
internal fun PdfRanges(entry: FileEntry, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val file = remember { File(entry.path) }
  var pages by remember { mutableIntStateOf(0) }
  var original by remember { mutableStateOf<StorageItem?>(null) }
  var mode by remember { mutableIntStateOf(R.string.pdf_pages) }
  var keep by remember { mutableStateOf(true) }
  var field by remember { mutableStateOf("") }
  var markers by remember { mutableStateOf<Set<Int>?>(null) }
  var progress by remember { mutableIntStateOf(0) }
  var error by remember { mutableIntStateOf(0) }
  var task by remember { mutableStateOf<Job?>(null) }
  var output by remember { mutableStateOf<List<File>?>(null) }
  val parts = remember(field, pages) { pdfGroups(field, pages) }
  val included = remember(parts) { parts.sumOf { it.last - it.first + 1 } }
  fun ready() = original?.matches() == true && !TransferService.inUse(entry.path)
  fun execute(work: suspend () -> Unit) {
    if (task != null) return
    progress = 0
    error = 0
    task = scope.launch(start = CoroutineStart.LAZY) {
      try { withContext(splitWorker) { work() } }
      catch (e: CancellationException) { throw e }
      catch (_: UnsupportedOperationException) { error = R.string.pdf_unsupported }
      catch (_: Exception) { error = R.string.scan_failed }
      finally { task = null }
    }
    task?.start()
  }
  LaunchedEffect(Unit) {
    execute {
      original = FileRepository(context).mediaInput(entry)
      pages = pdfCount(context, file)
      check(ready())
    }
  }
  fun detect(next: Int) {
    markers = null
    mode = next
    if (next == R.string.pdf_pages) return
    field = ""
    execute {
      check(ready())
      val qr = next == R.string.pdf_qr
      val found = file.separators(qr, pages) { progress = it }
      check(ready())
      markers = found
      field = partitions(pages, found, qr, keep).describe()
    }
  }
  fun save() {
    val plan = parts
    execute {
      check(ready())
      val result = exportRanges(context, file, pages, plan) { progress++ }
      val history = Undo.Recorder(Undo.Kind.Copy)
      result.forEach { history.add(file, it) }
      history.save(context)
      output = result
    }
  }
  fun dismiss() {
    val active = task
    if (active == null || pages == 0) close() else active.cancel()
  }
  BrowserSheet(stringResource(R.string.pdf_split), ::dismiss) {
    Detail(file.name + if (pages > 0) "   ·   $pages " + stringResource(R.string.pdf_pages) else "")
    if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    val files = output
    when {
      task != null -> {
        if (pages == 0) LoadingBar(Modifier.fillMaxWidth()) else {
          LoadingBar(Modifier.fillMaxWidth(), progress = { progress.toFloat() / pages })
          Detail("$progress / $pages")
        }
      }
      files != null -> for (result in files) Detail(stringResource(R.string.editor_saved, result.path))
      pages > 0 -> {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (choice in listOf(R.string.pdf_pages, R.string.pdf_blank, R.string.pdf_qr)) {
            ScopeButton(mode == choice, { detect(choice) }, { Text(stringResource(choice)) })
          }
        }
        val found = markers
        if (found != null) {
          Detail(stringResource(R.string.find_scanned, pages, found.size))
          if (mode == R.string.pdf_blank && found.isNotEmpty()) {
            MediaSetting(R.string.pdf_keep_blanks, keep, {
              keep = it
              field = partitions(pages, found, false, it).describe()
            })
          }
        }
        EntryField(field, { if (it.length <= 16000) field = it }, Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.pdf_pages)) }, maxLines = 4,
          isError = field.isNotBlank() && parts.isEmpty())
        Detail(stringResource(R.string.pdf_range))
        if (parts.isNotEmpty()) {
          Detail("PDF × " + parts.size + "   ·   " + stringResource(R.string.pdf_pages) + "   $included / $pages")
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 244.dp)) {
            items(parts) { part ->
              Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                RangeCover(file, part.first)
                Text(stringResource(R.string.pdf_pages) + "   " + listOf(part).describe(), Modifier.weight(1f))
                if (part.last != part.first) RangeCover(file, part.last)
              }
            }
          }
        }
        Detail(stringResource(R.string.pdf_original))
        ActionButton(::save, Modifier.fillMaxWidth(), enabled = parts.isNotEmpty() && (parts.size > 1 || included < pages)) {
          Text(stringResource(if (parts.size > 1) R.string.pdf_split else R.string.pdf_extract))
        }
      }
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) {
      Text(stringResource(if (task != null) R.string.rename_cancel else R.string.review_done))
    }
  }
}
