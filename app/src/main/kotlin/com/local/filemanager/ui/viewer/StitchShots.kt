package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.*
import kotlinx.coroutines.*

private data class Shot(val entry: FileEntry, val photo: Photo, val top: Int = 0, val end: Int = photo.height) {
  val file get() = File(entry.path)
  fun height(width: Int) = maxOf(1, ((end - top) * width.toDouble() / photo.width).roundToInt())
  fun ready() = photo.original.matches() && !TransferService.inUse(entry.path)
}

private const val columns = 48

private class Stripes(val shot: Shot) {
  val rows = minOf(shot.photo.height, 4096)
  val shades = IntArray(columns * rows)
  val detail = BooleanArray(rows)

  init {
    check(shot.ready())
    val image = ThumbnailLoader.image(shot.file, rows, 5_000_000)
    try {
      val sample = Bitmap.createScaledBitmap(image, columns, rows, true)
      try { sample.getPixels(shades, 0, columns, 0, 0, columns, rows) }
      finally { if (sample !== image) sample.recycle() }
    } finally { image.recycle() }
    for (y in 0 until rows) {
      var min = 255
      var max = 0
      for (x in 0 until columns) {
        val i = y * columns + x
        val rgb = shades[i]
        val light = ((rgb shr 16 and 255) + (rgb shr 8 and 255) * 2 + (rgb and 255)) / 4
        shades[i] = light
        min = minOf(min, light)
        max = maxOf(max, light)
      }
      detail[y] = max - min >= 14
    }
  }

  suspend fun seam(next: Stripes): Pair<Int, Int>? {
    if (shot.photo.width != next.shot.photo.width || rows != next.rows || shot.photo.height != next.shot.photo.height) return null
    val job = currentCoroutineContext()
    val stride = maxOf(1, rows / 460)
    val margin = rows / 16
    var best = 0.0
    var shift = 0
    var seam = 0
    for (offset in maxOf(1, rows / 45) until rows - 2 * margin) {
      job.ensureActive()
      val height = rows - offset
      var tested = 0
      var matches = 0
      var error = 0
      var middle = 0
      for (y in margin until height - margin step stride) {
        if (!detail[y + offset] && !next.detail[y]) continue
        tested++
        var delta = 0
        val from = (y + offset) * columns
        val to = y * columns
        for (x in 1 until columns - 1) delta += abs(shades[from + x] - next.shades[to + x])
        if (delta <= 9 * (columns - 2)) {
          matches++
          error += delta
          if (middle == 0 || abs(height / 2 - y) < abs(height / 2 - middle)) middle = y
        }
      }
      if (matches < 8 || matches * 10 < tested * 7) continue
      val score = (matches.toDouble() / tested) * sqrt(matches.toDouble()) / (1.0 + error.toDouble() / matches / columns)
      if (score > best) {
        best = score
        shift = offset
        seam = middle
      }
    }
    if (shift == 0) return null
    val scale = shot.photo.height.toFloat() / rows
    return ((shift + seam) * scale).roundToInt() to (seam * scale).roundToInt()
  }
}

private suspend fun List<Shot>.detect(progress: (Int) -> Unit): List<Shot> {
  val plan = map { it.copy(top = 0, end = it.photo.height) }.toMutableList()
  var previous: Stripes? = null
  for ((index, shot) in plan.withIndex()) {
    currentCoroutineContext().ensureActive()
    val current = Stripes(shot)
    val pair = previous?.seam(current)
    if (pair != null && pair.first > plan[index - 1].top && pair.second < shot.end) {
      plan[index - 1] = plan[index - 1].copy(end = pair.first)
      plan[index] = shot.copy(top = pair.second)
    }
    previous = current
    progress(index + 1)
  }
  return plan
}

private fun List<Shot>.outputWidth(preview: Boolean): Int {
  val width = minOf(minOf { it.photo.width }, if (preview) 640 else 8192)
  val height = sumOf { it.height(width).toLong() }
  val pixels = if (preview) 3000000L else minOf(30000000L, Runtime.getRuntime().maxMemory() / 16)
  val maxHeight = if (preview) 7600 else 64000
  val ratio = minOf(1.0, sqrt(pixels.toDouble() / width / height), maxHeight.toDouble() / height)
  return maxOf(1, (width * ratio).toInt())
}

private suspend fun List<Shot>.combine(width: Int, progress: (Int) -> Unit): Bitmap {
  val height = sumOf { it.height(width) }
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  try {
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    var y = 0
    for ((index, shot) in withIndex()) {
      currentCoroutineContext().ensureActive()
      check(shot.ready())
      val h = shot.height(width)
      val source = shot.photo.decode(shot.file, width, maxOf(1, (shot.photo.height * width.toDouble() / shot.photo.width).roundToInt()))
      try {
        val scale = source.height.toDouble() / shot.photo.height
        val top = (shot.top * scale).roundToInt().coerceIn(0, source.height - 1)
        val bottom = (shot.end * scale).roundToInt().coerceIn(top + 1, source.height)
        canvas.drawBitmap(source, Rect(0, top, source.width, bottom), Rect(0, y, width, y + h), paint)
      } finally { source.recycle() }
      y += h
      progress(index + 1)
    }
    return bitmap
  } catch (error: Throwable) {
    bitmap.recycle()
    throw error
  }
}

private suspend fun FileRepository.stitch(plan: List<Shot>, progress: (Int) -> Unit): File {
  val source = plan.first().file
  val target = mediaCopy(checkNotNull(source.parentFile), source.nameWithoutExtension + "-stitched.png",
    { plan.all { it.ready() } }) { stage ->
    val image = plan.combine(plan.outputWidth(false), progress)
    try {
      stage.outputStream().use { out ->
        check(image.compress(Bitmap.CompressFormat.PNG, 100, out))
        out.fd.sync()
      }
    } finally { image.recycle() }
  }
  Undo.Recorder(Undo.Kind.Copy).apply { add(source, target) }.save(context)
  return target
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StitchShots(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val scope = rememberCoroutineScope()
  var plan by remember { mutableStateOf<List<Shot>>(emptyList()) }
  var selected by remember { mutableIntStateOf(0) }
  var task by remember { mutableStateOf<Job?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var done by remember { mutableIntStateOf(0) }
  var saved by remember { mutableStateOf<File?>(null) }
  var preview by remember { mutableStateOf<ImageBitmap?>(null) }
  fun run(message: Int, action: suspend () -> Unit) {
    if (task != null) return
    error = 0
    done = 0
    task = scope.launch(start = CoroutineStart.LAZY) {
      try { withContext(encoder) { action() } }
      catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { error = message }
      catch (_: OutOfMemoryError) { error = R.string.images_unsupported }
      finally { task = null }
    }
    task?.start()
  }
  fun detect() {
    run(R.string.images_unsupported) {
      val set = plan.ifEmpty {
        entries.map { entry ->
          val original = repo.mediaInput(entry)
          val photo = Photo(File(entry.path))
          check(original.matches() && photo.width.toLong() * photo.height <= 48000000)
          Shot(entry, photo)
        }
      }
      plan = set.detect { done = it }
    }
  }
  LaunchedEffect(Unit) { detect() }
  fun dismiss() {
    if (task != null) task?.cancel()
    else if (preview != null && saved == null) preview = null
    else close()
  }
  BrowserSheet(stringResource(R.string.scan_stitch), ::dismiss) {
    if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    val bitmap = preview
    val output = saved
    when {
      task != null -> {
        LoadingBar(Modifier.fillMaxWidth(), progress = { done.toFloat() / entries.size })
        Detail(stringResource(R.string.review_position, done, entries.size))
      }
      output != null -> Detail(stringResource(R.string.editor_saved, output.path))
      bitmap != null -> {
        val width = plan.outputWidth(false)
        Detail("$width × " + plan.sumOf { it.height(width) } + "   ·   PNG")
        Box(Modifier.fillMaxWidth().heightIn(max = 446.dp).verticalScroll(rememberScrollState())) {
          Image(bitmap, null, Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
            contentScale = ContentScale.FillWidth)
        }
        Detail(stringResource(R.string.pdf_original))
        ActionButton({ run(R.string.file_failed) { saved = repo.stitch(plan) { done = it } } }, Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.editor_copy))
        }
      }
      plan.isNotEmpty() -> {
        val shot = plan[selected]
        fun update(top: Int, end: Int) {
          plan = plan.toMutableList().apply {
            val a = top.coerceIn(0, shot.photo.height - 1)
            set(selected, shot.copy(top = a, end = end.coerceIn(a + 1, shot.photo.height)))
          }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
          itemsIndexed(plan, key = { _, row -> row.entry.path }) { i, row ->
            fun move(to: Int) {
              plan = plan.toMutableList().apply { add(to, removeAt(i)) }.map { it.copy(top = 0, end = it.photo.height) }
              selected = to
            }
            Row(Modifier.fillMaxWidth().background(if (i == selected) MaterialTheme.colorScheme.primaryContainer else
              androidx.compose.ui.graphics.Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f).clickable { selected = i }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(row.entry, Modifier.size(60.dp))
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                  Text(row.entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  Text("↑ " + row.top + " px   ↓ " + (row.photo.height - row.end) + " px", style = MaterialTheme.typography.bodySmall)
                }
              }
              ToolButton({ move(i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_up)) }
              ToolButton({ move(i + 1) }, enabled = i < plan.lastIndex) {
                Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_down))
              }
            }
          }
        }
        Detail(stringResource(R.string.scan_crop) + "   ·   " + (selected + 1))
        RangeSlider(value = shot.top.toFloat()..shot.end.toFloat(), valueRange = 0f..shot.photo.height.toFloat(),
          onValueChange = { update(it.start.roundToInt(), it.endInclusive.roundToInt()) }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
          for (top in listOf(true, false)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              fun nudge(d: Int) {
                if (top) update((shot.top + d).coerceAtMost(shot.end - 1), shot.end)
                else update(shot.top, shot.end - d)
              }
              ToolButton({ nudge(-1) }) { Icon(Icons.Rounded.Remove, "−1 px") }
              Text((if (top) "↑ " + shot.top else "↓ " + (shot.photo.height - shot.end)) + " px")
              ToolButton({ nudge(1) }) { Icon(Icons.Rounded.Add, "+1 px") }
            }
          }
        }
        BorderButton(::detect, Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_overlap)) }
        ActionButton({ run(R.string.review_failed) {
          preview = plan.combine(plan.outputWidth(true)) { done = it }.asImageBitmap()
        } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.sync_preview)) }
      }
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) {
      Text(stringResource(if (bitmap != null && output == null && task == null) R.string.player_back
        else if (task != null) R.string.rename_cancel else R.string.review_done))
    }
  }
}
