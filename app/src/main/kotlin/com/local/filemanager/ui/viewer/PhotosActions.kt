package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as Sheet
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.tagged
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.browser.Panel
import com.local.filemanager.ui.theme.*
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt
import kotlinx.coroutines.*

private val formats = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "bmp")

internal fun photoEditable(file: File): Boolean = file.extension.lowercase() in formats

internal fun editablePhoto(file: File, type: String) = photoEditable(file) && type.lowercase() in formats && when (type) {
  "PNG" -> file.stillPng()
  "WEBP" -> !file.animatedWebp()
  else -> true
}

private fun File.stillPng() = RandomAccessFile(this, "r").use { input ->
  input.seek(8)
  while (input.filePointer + 12 <= input.length()) {
    val size = input.readInt()
    if (size < 0) return@use false
    when (input.readInt()) {
      0x6163544C -> return@use false
      0x49444154 -> return@use true
    }
    input.seek(input.filePointer + size + 4)
  }
  false
}

private data class Tone(val light: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f) {
  fun filter(): ColorMatrixColorFilter? {
    if (this == Tone()) return null
    val gain = 1f + contrast / 100f
    val bias = (light - contrast) * 1.275f
    val matrix = ColorMatrix().apply {
      setSaturation(1f + saturation / 100f)
      postConcat(ColorMatrix(floatArrayOf(
        gain, 0f, 0f, 0f, bias,
        0f, gain, 0f, 0f, bias,
        0f, 0f, gain, 0f, bias,
        0f, 0f, 0f, 1f, 0f,
      )))
    }
    return ColorMatrixColorFilter(matrix)
  }
}

private data class Frame(val area: IntRect, val turns: Int = 0, val flipped: Boolean = false) {
  val width = if (turns % 2 == 0) area.width else area.height
  val height = if (turns % 2 == 0) area.height else area.width
  val scale = minOf(1f, 1440f / maxOf(width, height))
  val step = run {
    val divisor = if (Build.VERSION.SDK_INT >= 28) 16 else 30
    val budget = minOf(20_000_000L, Runtime.getRuntime().maxMemory() / divisor)
    var sample = 1
    while (((width - 1L) / sample + 1) * ((height - 1L) / sample + 1) > budget) sample *= 2
    sample
  }
  val outputWidth = (width / step.toFloat()).roundToInt().coerceAtLeast(1)
  val outputHeight = (height / step.toFloat()).roundToInt().coerceAtLeast(1)
  val matrix = Matrix().apply {
    setTranslate(-area.left - area.width / 2f, -area.top - area.height / 2f)
    postRotate(90f * turns)
    if (flipped) postScale(-1f, 1f)
    postTranslate(width / 2f, height / 2f)
  }
  val inverse = Matrix().also { check(matrix.invert(it)) }

  fun crop(rect: Rect): Frame {
    val box = RectF(rect.left * width, rect.top * height, rect.right * width, rect.bottom * height)
    inverse.mapRect(box)
    val left = box.left.roundToInt().coerceIn(area.left, area.right - 1)
    val top = box.top.roundToInt().coerceIn(area.top, area.bottom - 1)
    return copy(area = IntRect(left, top, box.right.roundToInt().coerceIn(left + 1, area.right),
      box.bottom.roundToInt().coerceIn(top + 1, area.bottom)))
  }
}

private data class AnnotationLayer(val frame: Frame, val notes: List<Mark>)
private data class Changes(val frame: Frame, val tone: Tone = Tone(), val layers: List<AnnotationLayer> = emptyList()) {
  fun draw(sheet: Sheet, source: Bitmap, photo: Photo, width: Float, height: Float, cropped: Boolean = false) {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = tone.filter() }
    sheet.save()
    sheet.clipRect(0f, 0f, width, height)
    sheet.scale(width / frame.width, height / frame.height)
    sheet.concat(frame.matrix)
    val bounds = if (cropped) frame.area.run { RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()) }
      else RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat())
    sheet.drawBitmap(source, null, bounds, paint)
    sheet.restore()
  }

  fun bitmap(source: Bitmap?, photo: Photo, preview: Boolean): Bitmap {
    val w = if (preview) (frame.width * frame.scale).roundToInt().coerceAtLeast(1) else frame.outputWidth
    val h = if (preview) (frame.height * frame.scale).roundToInt().coerceAtLeast(1) else frame.outputHeight
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    try {
      val canvas = Sheet(out)
      if (source != null) draw(canvas, source, photo, w.toFloat(), h.toFloat(), !preview && photo.type == "JPEG")
      canvas.scale(w.toFloat() / frame.width, h.toFloat() / frame.height)
      canvas.concat(frame.matrix)
      for (layer in layers) {
        val page = layer.frame
        canvas.save()
        canvas.concat(page.inverse)
        canvas.ink(layer.notes, page.width, page.height)
        canvas.restore()
      }
      return out
    } catch (failure: Throwable) {
      out.recycle()
      throw failure
    }
  }
}

private fun File.approved(repo: FileRepository, remote: Boolean): Boolean {
  if (!remote) return tagged(path) != null
  val cache = File(repo.context.cacheDir, "nas-albums").canonicalFile
  return canonicalFile == this && startsWith(cache) && isFile
}

private suspend fun Changes.export(repo: FileRepository, photo: Photo, file: File, destination: File?): File {
  val name = file.nameWithoutExtension + ".png"
  fun valid() = photo.original.matches() && !TransferService.inUse(file.path) && file.approved(repo, destination != null)
  return repo.mediaCopy(destination ?: checkNotNull(file.parentFile), name, ::valid) { stage ->
    val source = if (photo.type == "JPEG") region(file, frame.area, frame.step)
      else photo.decode(file, photo.width, photo.height)
    val result = try {
      currentCoroutineContext().ensureActive()
      bitmap(source, photo, false)
    } finally {
      source.recycle()
    }
    try {
      currentCoroutineContext().ensureActive()
      stage.outputStream().use {
        check(result.compress(Bitmap.CompressFormat.PNG, 100, it))
        it.fd.sync()
      }
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(stage.path, bounds)
      check(bounds.outWidth == frame.outputWidth && bounds.outHeight == frame.outputHeight)
    } finally {
      result.recycle()
    }
  }
}

private val whole = Rect(0f, 0f, 1f, 1f)

@Composable
private fun Trim(crop: Rect, set: (Rect) -> Unit) {
  val rect by rememberUpdatedState(crop)
  val label = stringResource(R.string.photo_crop)
  val accent = photoAccent()
  Canvas(Modifier.fillMaxSize().semantics { contentDescription = label }.pointerInput(Unit) {
    var edgeX = 0
    var edgeY = 0
    fun edge(point: Float, low: Float, high: Float, length: Int): Int {
      val radius = minOf((high - low) / 3, 26.dp.toPx() / length)
      return when {
        point < low + radius -> -1
        point > high - radius -> 1
        else -> 0
      }
    }
    detectDragGestures(onDragStart = {
      edgeX = edge(it.x / size.width, rect.left, rect.right, size.width)
      edgeY = edge(it.y / size.height, rect.top, rect.bottom, size.height)
    }) { change, amount ->
      change.consume()
      val r = rect
      val x = amount.x / size.width
      val y = amount.y / size.height
      if (edgeX == 0 && edgeY == 0) {
        set(r.translate(Offset(x.coerceIn(-r.left, 1f - r.right), y.coerceIn(-r.top, 1f - r.bottom))))
      } else {
        set(Rect(
          if (edgeX < 0) (r.left + x).coerceIn(0f, (r.right - .06f).coerceAtLeast(0f)) else r.left,
          if (edgeY < 0) (r.top + y).coerceIn(0f, (r.bottom - .06f).coerceAtLeast(0f)) else r.top,
          if (edgeX > 0) (r.right + x).coerceIn((r.left + .06f).coerceAtMost(1f), 1f) else r.right,
          if (edgeY > 0) (r.bottom + y).coerceIn((r.top + .06f).coerceAtMost(1f), 1f) else r.bottom,
        ))
      }
    }
  }) {
    val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
    drawPath(Path().apply {
      fillType = PathFillType.EvenOdd
      addRect(Rect(Offset.Zero, size))
      addRect(r)
    }, Color.Black.copy(alpha = .58f))
    for (i in 1..2) {
      val x = r.left + r.width * i / 3
      val y = r.top + r.height * i / 3
      drawLine(Color.White.copy(alpha = .6f), Offset(x, r.top), Offset(x, r.bottom), 1.dp.toPx())
      drawLine(Color.White.copy(alpha = .6f), Offset(r.left, y), Offset(r.right, y), 1.dp.toPx())
    }
    drawRect(Color.Black.copy(alpha = .5f), r.topLeft, r.size, style = Stroke(3.dp.toPx()))
    drawRect(Color.White, r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
    for (point in listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)) {
      drawCircle(Color.Black.copy(alpha = .5f), 6.dp.toPx(), point)
      drawCircle(Color.White, 5.dp.toPx(), point)
      drawCircle(accent, 3.5.dp.toPx(), point)
    }
  }
}

@Composable
private fun Ratios(frame: Frame, crop: Rect, set: (Rect) -> Unit) {
  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (ratio in Aspect.entries) {
      val original = ratio == Aspect.Original
      val factor = if (original) 1f else ratio.w.toFloat() / ratio.h * frame.height / frame.width
      val x = (1f - minOf(factor, 1f)) * .5f
      val y = (1f - minOf(1f / factor, 1f)) * .5f
      val region = Rect(x, y, 1f - x, 1f - y)
      ScopeButton(crop == region, { set(region) }, {
        Text(if (original) stringResource(R.string.images_original) else ratio.label)
      })
    }
  }
}

@Composable
private fun Adjust(tone: Tone, set: (Tone) -> Unit) {
  val labels = listOf(R.string.player_brightness, R.string.photo_contrast, R.string.photo_saturation)
  var tab by remember { mutableIntStateOf(0) }
  val label = stringResource(labels[tab])
  val value = when (tab) {
    0 -> tone.light
    1 -> tone.contrast
    else -> tone.saturation
  }
  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    labels.forEachIndexed { index, text ->
      ScopeButton(tab == index, { tab = index }, { Text(stringResource(text)) })
    }
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    AquaSlider(value, { level ->
      set(when (tab) {
        0 -> tone.copy(light = level)
        1 -> tone.copy(contrast = level)
        else -> tone.copy(saturation = level)
      })
    }, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = -100f..100f)
    Text(value.roundToInt().toString(), Modifier.padding(horizontal = 8.dp))
    PhotoKey(Icons.Rounded.Restore, R.string.images_original, { set(Tone()) }, tone != Tone())
  }
}

@Composable
private fun Preview(photo: Photo, source: Bitmap, edit: Changes, crop: Rect?, compare: Boolean, set: (Rect) -> Unit) {
  var before by remember(compare) { mutableStateOf(false) }
  val label = stringResource(if (before) R.string.sync_preview else R.string.images_original)
  val reveal = if (!compare) Modifier else Modifier.semantics {
    onClick(label) { before = !before; true }
  }.pointerInput(Unit) {
    detectTapGestures(onPress = {
      before = true
      try { tryAwaitRelease() } finally { before = false }
    })
  }
  val frame = edit.frame
  val layers = edit.layers
  var overlay by remember(frame, layers) { mutableStateOf<Bitmap?>(null) }
  var error by remember(frame, layers) { mutableIntStateOf(0) }
  LaunchedEffect(frame, layers) {
    if (layers.isNotEmpty()) {
      try {
        overlay = withContext(encoder) { edit.bitmap(null, photo, true) }
      } catch (failure: Throwable) {
        error = failure.problem()
      }
    }
  }
  when {
    error != 0 -> Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    layers.isNotEmpty() && overlay == null -> Spinner()
    else -> Box(Modifier.fillMaxSize().then(reveal).padding(8.dp), contentAlignment = Alignment.Center) {
      if (before) {
        Image(remember(source) { source.asImageBitmap() }, stringResource(R.string.images_original), Modifier.fillMaxSize())
      } else Box(Modifier.aspectRatio(frame.width.toFloat() / frame.height)) {
        Canvas(Modifier.matchParentSize().semantics { contentDescription = photo.original.name }) {
          drawIntoCanvas {
            val sheet = it.nativeCanvas
            edit.draw(sheet, source, photo, size.width, size.height)
            overlay?.let { ink ->
              sheet.drawBitmap(ink, null, RectF(0f, 0f, size.width, size.height), Paint(Paint.FILTER_BITMAP_FLAG))
            }
          }
        }
        if (crop != null) Trim(crop, set)
      }
    }
  }
}

@Composable
private fun ImageOptions(photo: Photo, resize: Boolean, open: (Panel) -> Unit) {
  CompositionLocalProvider(LocalPanel provides open, LocalReveal provides null) {
    val action = imageAction(listOf(photo.original.entry())) {} ?: return@CompositionLocalProvider
    if (resize) ActionButton(action) { Text(stringResource(R.string.images_resize)) }
    else PhotoKey(Icons.Rounded.PhotoSizeSelectLarge, R.string.images_tools, action, header = true)
  }
}

@Composable
internal fun PhotoEdit(file: File, close: () -> Unit, remote: Boolean = false, saved: (FileEntry) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val repo = remember { FileRepository(context.applicationContext) }
  val scope = rememberCoroutineScope()
  var photo by remember { mutableStateOf<Photo?>(null) }
  var source by remember { mutableStateOf<Bitmap?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var job by remember { mutableStateOf<Job?>(null) }
  var resizing by remember { mutableStateOf<Panel?>(null) }
  val history = remember { mutableStateListOf<Changes>() }
  var index by remember { mutableIntStateOf(0) }
  var crop by remember { mutableStateOf<Rect?>(null) }
  var tone by remember { mutableStateOf<Tone?>(null) }
  var writing by remember { mutableStateOf<ImageBitmap?>(null) }
  var leaving by remember { mutableStateOf(false) }
  var choosing by remember { mutableStateOf(false) }
  val current = history.getOrNull(index)
  val changed = current != history.firstOrNull()
  val adjusting = crop != null || tone != null
  val input = source
  val original = photo

  LaunchedEffect(file) {
    try {
      val (image, preview) = withContext(encoder) {
        require(photoEditable(file) && file.approved(repo, remote) && !TransferService.inUse(file.path))
        val image = Photo(file)
        require(editablePhoto(file, image.type))
        val scale = minOf(1f, 1440f / maxOf(image.width, image.height))
        val preview = image.decode(file, (image.width * scale).roundToInt().coerceAtLeast(1),
          (image.height * scale).roundToInt().coerceAtLeast(1))
        check(image.original.matches())
        image to preview
      }
      photo = image
      val frame = Frame(IntRect(0, 0, image.width, image.height))
      if (frame.step > 1 && image.type != "JPEG") {
        preview.recycle()
        error = R.string.images_smaller
      } else {
        source = preview
        history += Changes(frame)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      error = R.string.images_unsupported
    } catch (_: OutOfMemoryError) {
      error = R.string.images_smaller
    }
  }

  fun change(next: Changes) {
    if (current == next) return
    while (history.lastIndex > index) history.removeAt(history.lastIndex)
    if (history.size >= 60) history.removeAt(1)
    history += next
    index = history.lastIndex
    error = 0
  }
  fun back() {
    when {
      job != null -> job?.cancel()
      writing != null -> writing = null
      adjusting -> { crop = null; tone = null }
      changed -> leaving = true
      else -> close()
    }
  }
  fun work(task: suspend () -> Unit) {
    if (job != null) return
    error = 0
    val next = scope.launch(start = CoroutineStart.LAZY) {
      try {
        task()
      } catch (failure: Throwable) {
        error = failure.problem()
      } finally {
        job = null
      }
    }
    job = next
    next.start()
  }

  val active = current?.let { edit -> edit.layers.lastOrNull()?.takeIf { it.frame == edit.frame } }
  val base = if (active == null) current else current.copy(layers = current.layers.dropLast(1))
  val board = writing
  fun save(destination: File?) {
    if (original == null || current == null) return
    work {
      val copy = withContext(encoder) { current.export(repo, original, file, destination).snapshot().entry() }
      Toast.makeText(context, resources.getString(R.string.editor_saved, copy.name), Toast.LENGTH_LONG).show()
      saved(copy)
    }
  }
  val panel = resizing
  if (panel != null) {
    panel { resizing = null }
    return
  }

  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    if (board != null && base != null) {
      Markup(board, active?.notes.orEmpty(), { writing = null }, null, {}, photo = true) { marks ->
        change(if (marks.isEmpty()) base else base.copy(layers = base.layers + AnnotationLayer(base.frame, marks)))
        writing = null
      }
      return@Dialog
    }
    Scaffold(
      topBar = {
        PhotoHeader(
          file.name, null,
          navigation = { PhotoKey(Icons.Rounded.Close, R.string.properties_close, ::back, header = true) },
          actions = {
            if (current != null && !adjusting && job == null) {
              PhotoKey(Icons.AutoMirrored.Rounded.Undo, R.string.editor_undo,
                { index--; error = 0 }, index > 0, header = true)
              PhotoKey(Icons.AutoMirrored.Rounded.Redo, R.string.editor_redo,
                { index++; error = 0 }, index < history.lastIndex, header = true)
              if (!remote && original != null && !changed) ImageOptions(original, false) { resizing = it }
            }
          },
        )
      },
    ) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
        when {
          job != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spinner()
            PearlButton(::back) { Text(stringResource(R.string.delete_cancel)) }
          }
          current == null || input == null || original == null || base == null -> {
            if (error == 0) Spinner() else Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(stringResource(error), Modifier.padding(16.dp))
              if (!remote && original != null) ImageOptions(original, true) { resizing = it }
            }
          }
          else -> {
            val frame = current.frame
            val result = crop?.let(frame::crop) ?: frame
            val preview = current.copy(tone = tone ?: current.tone)
            PhotoLayout(
              content = { Preview(original, input, preview, crop, crop == null && preview != history.first()) { crop = it } },
              tools = {
                Text("PNG · ${result.width} × ${result.height}", style = MaterialTheme.typography.labelLarge)
                if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                crop?.let { Ratios(frame, it) { next -> crop = next } }
                tone?.let { Adjust(it) { next -> tone = next } }
                if (adjusting) {
                  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PearlButton(::back, Modifier.weight(1f)) { Text(stringResource(R.string.delete_cancel)) }
                    ActionButton({
                      change(preview.copy(frame = result))
                      crop = null
                      tone = null
                    }, Modifier.weight(1f)) { Text(stringResource(R.string.review_done)) }
                  }
                } else {
                  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    PhotoKey(Icons.Rounded.Crop, R.string.photo_crop, { crop = whole })
                    PhotoKey(Icons.Rounded.RotateRight, R.string.images_rotate, {
                      change(current.copy(frame = frame.copy(turns = (frame.turns + if (frame.flipped) 3 else 1) % 4)))
                    })
                    PhotoKey(Icons.Rounded.Flip, R.string.photo_flip, {
                      change(current.copy(frame = frame.copy(flipped = !frame.flipped)))
                    })
                    PhotoKey(Icons.Rounded.Tune, R.string.folder_color, { tone = current.tone })
                    PhotoKey(Icons.Rounded.Draw, R.string.markup, {
                      work { writing = withContext(encoder) { base.bitmap(input, original, true).asImageBitmap() } }
                    })
                  }
                  ActionButton({
                    if (remote) choosing = true else save(null)
                  }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = changed || frame.step > 1) {
                    if (frame.step == 1) Text(stringResource(R.string.editor_copy))
                    else Text(stringResource(R.string.images_resize) + " · ${frame.outputWidth} × ${frame.outputHeight}")
                  }
                  Text(stringResource(R.string.images_private), style = MaterialTheme.typography.bodySmall)
                }
              },
            )
          }
        }
      }
    }
    if (leaving) Discard({ leaving = false }, close)
    if (choosing) Destination(repo.root.path, { choosing = false }) {
      choosing = false
      save(File(it))
    }
  }
}
