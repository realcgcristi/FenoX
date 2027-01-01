package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bumptech.glide.gifencoder.AnimatedGifEncoder
import com.local.filemanager.R
import com.local.filemanager.data.formatDuration
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.theme.ScopeButton
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class VideoOutput(val label: Int, val ext: String) {
  Movie(R.string.player_video_title, "mp4"), Frame(R.string.video_frame, "png"),
  Gif(R.string.video_gif, "gif"), Sheet(R.string.video_sheet, "jpg"),
}

internal data class Frames(
  val type: VideoOutput = VideoOutput.Movie,
  val fps: Int = 8,
  val edge: Int = 360,
  val grid: Int = 3,
  val rows: Int = 3,
  val labels: Boolean = true,
) {
  val maximum get() = 80_000L / fps
  fun count(duration: Long) = ((duration * fps + 999) / 1000).coerceIn(1, 80).toInt()
  fun valid(duration: Long) = when (type) {
    VideoOutput.Gif -> duration in 1..maximum && count(duration) > 1
    VideoOutput.Sheet -> duration >= grid * rows
    else -> true
  }
}

internal fun timestamp(ms: Long) = formatDuration(ms) + String.format(Locale.ROOT, ".%03d", ms % 1000)

@Composable
internal fun OutputMode(choose: (VideoOutput) -> Unit, selected: VideoOutput) {
  Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (mode in VideoOutput.entries) {
      ScopeButton(selected == mode, { choose(mode) }, { Text(stringResource(mode.label)) })
    }
  }
}

@Composable
internal fun FrameSettings(set: Frames, duration: Long, change: (Frames) -> Unit) {
  @Composable
  fun choices(items: List<Int>, value: Int, label: (Int) -> String, choose: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (item in items) ScopeButton(value == item, { choose(item) }, { Text(label(item)) })
    }
  }
  if (set.type == VideoOutput.Gif) {
    Detail(stringResource(R.string.video_rate) + "   ·   " + stringResource(R.string.video_frames) + " " + set.count(duration))
    choices(listOf(5, 8, 10, 12, 15), set.fps, Int::toString) { change(set.copy(fps = it)) }
    choices(listOf(240, 360, 480), set.edge, { "$it px" }) { change(set.copy(edge = it)) }
  } else if (set.type == VideoOutput.Sheet) {
    Detail(stringResource(R.string.video_frames) + " " + (set.grid * set.rows))
    choices((2..6).toList(), set.grid, { "$it ×" }) { change(set.copy(grid = it)) }
    choices((1..6).toList(), set.rows, { "× $it" }) { change(set.copy(rows = it)) }
    com.local.filemanager.ui.player.MediaSetting(R.string.studio_labels, set.labels, { change(set.copy(labels = it)) })
  }
}

internal fun MediaMetadataRetriever.frame(ms: Long, edge: Int): Bitmap {
  val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
  val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
  val pixels = width.toLong() * height
  require(width > 0 && height > 0 && pixels <= 100_000_000L)
  val mode = MediaMetadataRetriever.OPTION_CLOSEST
  return checkNotNull(if (Build.VERSION.SDK_INT >= 27) {
    val cap = minOf(edge, maxOf(width, height))
    getScaledFrameAtTime(ms * 1000, mode, cap, cap)
  } else {
    require(pixels <= 8_500_000L)
    getFrameAtTime(ms * 1000, mode)
  })
}

private fun draw(canvas: Canvas, frame: Bitmap, target: RectF, turns: Int, paint: Paint) {
  val sideways = turns % 2 == 1
  val width = if (sideways) frame.height else frame.width
  val height = if (sideways) frame.width else frame.height
  val zoom = maxOf(target.width() / width, target.height() / height)
  canvas.save()
  canvas.clipRect(target)
  canvas.translate(target.centerX(), target.centerY())
  canvas.rotate(turns * 90f)
  canvas.scale(zoom, zoom)
  canvas.drawBitmap(frame, -frame.width / 2f, -frame.height / 2f, paint)
  canvas.restore()
}

internal suspend fun Frames.export(
  source: File, target: File, start: Long, end: Long, turns: Int, aspect: Aspect, update: (Int) -> Unit,
) {
  val runtime = currentCoroutineContext()
  val duration = end - start
  require(start >= 0 && duration > 0 && valid(duration))
  val gif = type == VideoOutput.Gif
  val sheet = type == VideoOutput.Sheet
  val cells = if (sheet) grid else 1
  val frames = if (sheet) grid * rows else if (gif) count(duration) else 1
  val limit = when (type) {
    VideoOutput.Frame -> 4096
    VideoOutput.Gif -> edge
    VideoOutput.Sheet -> 2160 / maxOf(cells, rows)
    else -> error("output")
  }
  source.inspect {
    val pixels = Paint(Paint.FILTER_BITMAP_FLAG)
    val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = android.graphics.Typeface.MONOSPACE
      color = android.graphics.Color.WHITE
      setShadowLayer(2f, 1f, 1f, android.graphics.Color.BLACK)
    }
    val dark = Paint().apply { color = 0xb0000000.toInt() }
    val encoder = if (gif) AnimatedGifEncoder() else null
    var buffer: Bitmap? = null
    try {
      FileOutputStream(target).use { file ->
        val output = file.buffered(64 * 1024)
        if (encoder != null) {
          encoder.setRepeat(0)
          encoder.setQuality(12)
          check(encoder.start(output))
        }
        for (i in 0 until frames) {
          runtime.ensureActive()
          val ms = if (sheet) start + (duration - 1) * i / (frames - 1) else start + i * 1000L / fps
          val bitmap = frame(ms, limit)
          try {
            runtime.ensureActive()
            val w = if (turns % 2 == 0) bitmap.width else bitmap.height
            val h = if (turns % 2 == 0) bitmap.height else bitmap.width
            val ratio = if (aspect == Aspect.Original) w.toDouble() / h else aspect.w.toDouble() / aspect.h
            val longest = if (sheet) limit else minOf(maxOf(w, h), limit)
            val width = minOf(longest, (longest * ratio).roundToInt()).coerceAtLeast(1)
            val height = minOf(longest, (longest / ratio).roundToInt()).coerceAtLeast(1)
            val direct = !sheet && !gif && turns == 0 && w == width && h == height
            val image = if (direct) bitmap else buffer ?: Bitmap.createBitmap(width * cells, height * if (sheet) rows else 1,
              Bitmap.Config.ARGB_8888).also { buffer = it }
            if (!direct) {
              val canvas = Canvas(image)
              val cw = image.width.toFloat() / cells
              val ch = image.height.toFloat() / if (sheet) rows else 1
              val cell = RectF(0f, 0f, cw, ch).apply { offset(cw * (i % cells), ch * (i / cells)) }
              draw(canvas, bitmap, cell, turns, pixels)
              if (sheet && labels) {
                val label = timestamp(ms)
                caption.textSize = minOf(27f, cw / (label.length * .72f), ch * .16f)
                val space = caption.textSize * .3f
                canvas.drawRect(cell.left, cell.bottom - caption.textSize - 2 * space,
                  cell.left + caption.measureText(label) + 2 * space, cell.bottom, dark)
                canvas.drawText(label, cell.left + space, cell.bottom - space, caption)
              }
            }
            if (encoder != null) {
              val next = if (i + 1 == frames) duration else (i + 1) * 1000L / fps
              encoder.setDelay((next - (ms - start)).toInt().coerceAtLeast(20))
              check(encoder.addFrame(image))
            } else if (i + 1 == frames) {
              check(image.compress(if (sheet) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 94, output))
            }
          } finally {
            bitmap.recycle()
          }
          update((i + 1) * 98 / frames)
        }
        if (encoder != null) check(encoder.finish())
        output.flush()
        file.fd.sync()
      }
    } finally { buffer?.recycle() }
  }
  runtime.ensureActive()
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(target.path, bounds)
  check(bounds.outWidth > 0 && bounds.outHeight > 0)
  update(100)
}
