package com.local.filemanager.ui.viewer

import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import com.bumptech.glide.gifencoder.AnimatedGifEncoder
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal data class AnimatedCell(val image: Bitmap, val ms: Int)
private fun ByteArray.num(i: Int, bytes: Int = 3): Int {
  var result = 0
  for (n in 0 until bytes) result = result or ((this[i + n].toInt() and 255) shl (n * 8))
  return result
}
private fun ByteArray.put(i: Int, value: Int, bytes: Int = 3) {
  for (n in 0 until bytes) this[i + n] = (value ushr (n * 8)).toByte()
}

private object FrameBuffers : GifDecoder.BitmapProvider {
  override fun obtain(width: Int, height: Int, config: Bitmap.Config) = Bitmap.createBitmap(width, height, config)
  override fun release(bitmap: Bitmap) = bitmap.recycle()
  override fun obtainIntArray(size: Int) = IntArray(size)
  override fun release(array: IntArray) = Unit
  override fun obtainByteArray(size: Int) = ByteArray(size)
  override fun release(bytes: ByteArray) = Unit
}

// glide replaces delays under 20 ms, so retain the original hundredths before decoding.
private fun ByteArray.delays(memory: Long): List<Int> {
  require(size >= 13 && String(this, 0, 6) in setOf("GIF87a", "GIF89a"))
  val width = num(6, 2)
  val height = num(8, 2)
  val pixels = width.toLong() * height
  require(pixels in 1..4_000_000L)
  fun palette(flags: Int) = if (flags and 128 == 0) 0 else 6 shl (flags and 7)
  var at = 13 + palette(num(10, 1))
  val result = mutableListOf<Int>()
  var delay = 0
  while (at < size) {
    when (num(at++, 1)) {
      0x3b -> return result
      0x21 -> if (num(at++, 1) == 0xf9) {
        require(num(at, 1) == 4 && num(at + 5, 1) == 0)
        delay = num(at + 2, 2) * 10
      }
      0x2c -> {
        val w = num(at + 4, 2)
        val h = num(at + 6, 2)
        require(w > 0 && h > 0 && num(at, 2) + w <= width && num(at + 2, 2) + h <= height)
        at += 9 + palette(num(at + 8, 1))
        require(num(at++, 1) in 2..8)
        result.add(delay)
        require(result.size <= 360 && result.size * pixels * 4 <= memory)
        delay = 0
      }
      else -> error("GIF")
    }
    while (true) {
      val length = num(at++, 1)
      if (length == 0) break
      at += length
      require(at < size)
    }
  }
  error("GIF")
}

internal suspend fun File.frames(): List<AnimatedCell> {
  require(length() in 1..16L * 1024 * 1024)
  val bytes = ByteArray(length().toInt())
  DataInputStream(inputStream()).use { it.readFully(bytes) }
  val frames = mutableListOf<AnimatedCell>()
  val memory = minOf(Runtime.getRuntime().maxMemory() / 8, 36L * 1024 * 1024)
  val job = currentCoroutineContext()
  fun add(frame: Bitmap, ms: Int) {
    job.ensureActive()
    require(frames.size < 360 && (frames.size + 1L) * frame.byteCount <= memory)
    frames.add(AnimatedCell(frame.copy(Bitmap.Config.ARGB_8888, false), ms))
  }
  if (extension.equals("gif", true)) {
    val times = bytes.delays(memory)
    require(times.size > 1)
    val decoder = StandardGifDecoder(FrameBuffers)
    try {
      require(decoder.read(bytes) == GifDecoder.STATUS_OK && decoder.frameCount == times.size)
      for (ms in times) {
        job.ensureActive()
        decoder.advance()
        val image = checkNotNull(decoder.nextFrame)
        require(decoder.status == GifDecoder.STATUS_OK)
        frames.add(AnimatedCell(image, ms))
      }
    } finally { decoder.clear() }
  } else {
    require(String(bytes, 8, 8) == "WEBPVP8X")
    val width = bytes.num(24) + 1
    val height = bytes.num(27) + 1
    require(width.toLong() * height in 1..4_000_000L)
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    var pos = 12
    while (pos + 8 <= bytes.size) {
      val chunk = String(bytes, pos, 4)
      val n = bytes.num(pos + 4, 4)
      pos += 8
      require(n in 0..(bytes.size - pos))
      if (chunk == "ANMF") {
        require(n > 24)
        val x = bytes.num(pos) * 2
        val y = bytes.num(pos + 3) * 2
        val w = bytes.num(pos + 6) + 1
        val h = bytes.num(pos + 9) + 1
        val flags = bytes.num(pos + 15, 1)
        require(x + w <= width && y + h <= height)
        val raw = ByteArray(n + 14)
        "RIFF    WEBPVP8X".toByteArray().copyInto(raw)
        raw.put(4, raw.size - 8, 4)
        raw.put(16, 10, 4)
        raw[20] = 16
        raw.put(24, w - 1)
        raw.put(27, h - 1)
        bytes.copyInto(raw, 30, pos + 16, pos + n)
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, info)
        require(info.outWidth == w && info.outHeight == h)
        val part = checkNotNull(BitmapFactory.decodeByteArray(raw, 0, raw.size))
        fun clear() {
          canvas.save()
          canvas.clipRect(x, y, x + w, y + h)
          canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
          canvas.restore()
        }
        if (flags and 2 != 0) clear()
        canvas.drawBitmap(part, x.toFloat(), y.toFloat(), null)
        part.recycle()
        add(image, bytes.num(pos + 12))
        if (flags and 1 != 0) clear()
      }
      pos += n + n % 2
    }
    image.recycle()
  }
  require(frames.size > 1)
  return frames
}

internal suspend fun File.webp(frames: List<AnimatedCell>, loop: Boolean) {
  val width = frames.first().image.width
  val height = frames.first().image.height
  RandomAccessFile(this, "rw").use { stream ->
    val header = ByteArray(44)
    "RIFF    WEBPVP8X".toByteArray().copyInto(header)
    header.put(16, 10, 4)
    header[20] = 18
    header.put(24, width - 1)
    header.put(27, height - 1)
    "ANIM".toByteArray().copyInto(header, 30)
    header.put(34, 6, 4)
    header.put(42, if (loop) 0 else 1, 2)
    stream.write(header)
    for (cell in frames) {
      currentCoroutineContext().ensureActive()
      val data = ByteArrayOutputStream()
      check(cell.image.compress(Bitmap.CompressFormat.WEBP, 96, data))
      val bytes = data.toByteArray()
      require(String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP")
      val payload = ByteArrayOutputStream()
      var at = 12
      var image = false
      while (at + 8 <= bytes.size) {
        val tag = String(bytes, at, 4)
        val n = bytes.num(at + 4, 4)
        require(n in 0..(bytes.size - at - 8))
        if (tag == "VP8 " || tag == "VP8L" || tag == "ALPH") {
          payload.write(bytes, at, 8 + n)
          if (n % 2 != 0) payload.write(0)
          if (tag != "ALPH") image = true
        }
        at += 8 + n + n % 2
      }
      check(image)
      val chunk = ByteArray(24)
      "ANMF".toByteArray().copyInto(chunk)
      chunk.put(4, 16 + payload.size(), 4)
      chunk.put(14, width - 1)
      chunk.put(17, height - 1)
      chunk.put(20, cell.ms)
      chunk[23] = 2
      stream.write(chunk)
      stream.write(payload.toByteArray())
      check(stream.length() <= 256 * 1024 * 1024)
    }
    header.put(4, stream.length().toInt() - 8, 4)
    stream.seek(0)
    stream.write(header, 0, 8)
    stream.fd.sync()
  }
}

internal suspend fun File.gif(frames: List<AnimatedCell>, loop: Boolean) {
  outputStream().buffered().use { out ->
    val encoder = AnimatedGifEncoder()
    if (loop) encoder.setRepeat(0)
    check(encoder.start(out))
    for (item in frames) {
      currentCoroutineContext().ensureActive()
      encoder.setDelay(item.ms)
      check(encoder.addFrame(item.image))
    }
    check(encoder.finish())
  }
}

@Composable
internal fun AnimatedEditor(item: FileEntry, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val file = remember(item) { File(item.path) }
  var cells by remember { mutableStateOf<List<AnimatedCell>?>(null) }
  var failed by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  var reversed by remember { mutableStateOf(false) }
  var loop by remember { mutableStateOf(true) }
  var rate by remember { mutableFloatStateOf(1f) }
  var format by remember { mutableStateOf("gif") }
  var first by remember { mutableIntStateOf(0) }
  var last by remember { mutableIntStateOf(0) }
  LaunchedEffect(file) {
    try {
      val result = withContext(Dispatchers.IO) { repo.mediaInput(item); file.frames() }
      last = result.lastIndex
      cells = result
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  Workshop(R.string.video_gif, close) { work ->
    Detail(file.name)
    val source = cells
    val result = saved
    when {
      result != null -> Detail(stringResource(R.string.editor_saved, result.name))
      failed -> Detail(stringResource(R.string.viewer_failed) + " · GIF / WebP")
      source == null -> LoadingBar(Modifier.fillMaxWidth())
      else -> {
        val scaled = remember(source, reversed, rate, first, last) {
          source.subList(first, last + 1).map { it.copy(ms = (it.ms / rate).roundToInt()) }
            .let { if (reversed) it.asReversed() else it }
        }
        val frames = remember(scaled, format) {
          scaled.map {
            val ms = if (format == "webp") it.ms.coerceAtMost(0xffffff)
              else if (it.ms == 0) 0 else ((it.ms + 5) / 10).coerceIn(1, 65535) * 10
            it.copy(ms = ms)
          }
        }
        var active by remember(frames, loop) { mutableIntStateOf(0) }
        LaunchedEffect(frames, loop) {
          while (true) {
            delay(frames[active].ms.toLong().coerceAtLeast(10L))
            if (active == frames.lastIndex && !loop) break
            active = (active + 1) % frames.size
          }
        }
        Image(frames[active].image.asImageBitmap(), file.name, Modifier.fillMaxWidth().height(166.dp))
        Detail(stringResource(R.string.video_frames) + " · " + (first + 1) + "…" + (last + 1) + " · " +
          timestamp(frames.sumOf { it.ms.toLong() }))
        RangeSlider(value = first.toFloat()..last.toFloat(), valueRange = 0f..source.lastIndex.toFloat(),
          onValueChange = { value ->
            first = value.start.roundToInt().coerceIn(0, source.lastIndex - 1)
            last = value.endInclusive.roundToInt().coerceIn(first + 1, source.lastIndex)
          })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (n in listOf(.5f, .75f, 1f, 1.5f, 2f, 3f)) ScopeButton(rate == n, { rate = n }, { Text("$n×") })
        }
        Choice(R.string.studio_reversed, reversed) { reversed = it }
        Choice(R.string.player_repeat, loop) { loop = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (ext in listOf("gif", "webp")) ScopeButton(format == ext, { format = ext }, { Text(ext.uppercase()) })
        }
        if (scaled != frames) {
          val changed = scaled.indices.first { scaled[it].ms != frames[it].ms }
          Detail(format.uppercase() + " · " + stringResource(R.string.video_ms, scaled[changed].ms) +
            " → " + stringResource(R.string.video_ms, frames[changed].ms))
        }
        Run(R.string.editor_copy) {
          work.run({
            val before = repo.mediaInput(item)
            repo.mediaCopy(checkNotNull(file.parentFile), file.nameWithoutExtension + "." + format, before::matches) { target ->
              if (format == "webp") target.webp(frames, loop) else target.gif(frames, loop)
            }
          }) { saved = it }
        }
      }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
