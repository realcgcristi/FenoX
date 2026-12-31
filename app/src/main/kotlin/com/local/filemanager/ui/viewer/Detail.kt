package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.LifecycleStartEffect
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.ToolButton
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private val pixels = Dispatchers.IO.limitedParallelism(1)
private data class Tile(val x: Int, val y: Int, val right: Int, val bottom: Int, val step: Int)
private class Piece(val tile: Tile, val bitmap: ImageBitmap)

private class GridSource(private val decoder: BitmapRegionDecoder, file: File) {
  private val rotation = Matrix()
  private val inverse = Matrix()
  val width: Int
  val height: Int

  init {
    val exif = runCatching { ExifInterface(file) }.getOrNull()
    if (exif?.isFlipped == true) rotation.postScale(-1f, 1f)
    rotation.postRotate((exif?.rotationDegrees ?: 0).toFloat())
    val bounds = RectF(0f, 0f, decoder.width.toFloat(), decoder.height.toFloat())
    rotation.mapRect(bounds)
    width = bounds.width().roundToInt()
    height = bounds.height().roundToInt()
    Matrix(rotation).apply { postTranslate(-bounds.left, -bounds.top) }.invert(inverse)
  }

  fun visible(view: IntSize, image: ImageBitmap, zoom: Zoom): List<Tile> {
    val fit = minOf(view.width.toFloat() / image.width, view.height.toFloat() / image.height)
    val ratio = fit * zoom.scale
    if (ratio <= 1f || width <= image.width || height <= image.height) return emptyList()
    val sx = image.width * ratio / width
    val sy = image.height * ratio / height
    val x = width / 2f - zoom.offset.x / sx
    val y = height / 2f - zoom.offset.y / sy
    val w = view.width / (2f * sx)
    val h = view.height / (2f * sy)
    var step = 1
    while (step * 2 * minOf(sx, sy) <= 1f && step < 16384) step *= 2
    while (step <= 16384 && width / step > image.width) {
      val span = step * 512
      val left = (x - w).toInt().coerceAtLeast(0) / span
      val top = (y - h).toInt().coerceAtLeast(0) / span
      val right = (x + w).toInt().coerceAtMost(width - 1) / span
      val bottom = (y + h).toInt().coerceAtMost(height - 1) / span
      if ((right - left + 1L) * (bottom - top + 1L) <= 16L) {
        return buildList {
          for (j in top..bottom) for (i in left..right) {
            add(Tile(i * span, j * span, minOf(width, (i + 1) * span), minOf(height, (j + 1) * span), step))
          }
        }
      }
      step *= 2
    }
    return emptyList()
  }

  fun decode(tile: Tile): Piece {
    val raw = RectF(tile.x.toFloat(), tile.y.toFloat(), tile.right.toFloat(), tile.bottom.toFloat())
    inverse.mapRect(raw)
    val bounds = Rect().also { raw.round(it) }
    check(bounds.intersect(0, 0, decoder.width, decoder.height))
    val options = BitmapFactory.Options().apply { inSampleSize = tile.step }
    val bitmap = requireNotNull(decoder.decodeRegion(bounds, options))
    val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotation, false)
    if (upright !== bitmap) bitmap.recycle()
    return Piece(tile, upright.asImageBitmap())
  }
}

@Suppress("DEPRECATION")
@Composable
private fun Tiles(file: File, image: ImageBitmap, viewport: IntSize, zoom: Zoom) {
  var dimensions by remember(file) { mutableStateOf(IntSize.Zero) }
  var visible by remember(file) { mutableStateOf(emptyList<Piece>()) }
  LaunchedEffect(file, image, viewport) {
    visible = emptyList()
    withContext(pixels) {
      var decoder: BitmapRegionDecoder? = null
      try {
        val raw = requireNotNull(BitmapRegionDecoder.newInstance(file.path, false))
        decoder = raw
        val source = GridSource(raw, file)
        dimensions = IntSize(source.width, source.height)
        snapshotFlow { source.visible(viewport, image, zoom) }.collectLatest { tiles ->
          visible = visible.filter { it.tile in tiles }
          delay(45L)
          for (tile in tiles) {
            if (visible.any { it.tile == tile }) continue
            val piece = source.decode(tile)
            withContext(Dispatchers.Main.immediate) { visible = visible + piece }
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        visible = emptyList()
      } catch (_: OutOfMemoryError) {
        visible = emptyList()
      } finally {
        decoder?.recycle()
      }
    }
  }
  Canvas(Modifier.fillMaxSize()) {
    if (visible.isEmpty() || dimensions == IntSize.Zero) return@Canvas
    val fit = minOf(size.width / image.width, size.height / image.height) * zoom.scale
    val w = image.width * fit
    val h = image.height * fit
    val left = (size.width - w) / 2f + zoom.offset.x
    val top = (size.height - h) / 2f + zoom.offset.y
    fun x(i: Int) = (left + i * w / dimensions.width).roundToInt()
    fun y(i: Int) = (top + i * h / dimensions.height).roundToInt()
    for (piece in visible) {
      val tile = piece.tile
      val a = x(tile.x)
      val b = y(tile.y)
      val dx = x(tile.right) - a
      val dy = y(tile.bottom) - b
      if (dx > 0 && dy > 0) drawImage(piece.bitmap, dstOffset = IntOffset(a, b), dstSize = IntSize(dx, dy),
        filterQuality = FilterQuality.Low, blendMode = if (image.hasAlpha) BlendMode.Src else BlendMode.SrcOver)
    }
  }
}

@RequiresApi(28)
@Composable
private fun BoxScope.Animation(file: File, name: String, modifier: Modifier): Boolean {
  val animated by produceState<AnimatedImageDrawable?>(null, file) {
    value = withContext(pixels) {
      runCatching {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
          require(info.isAnimated)
          val size = info.size
          val scale = sqrt(2_000_000.0 / (size.width.toDouble() * size.height))
          if (scale < 1) decoder.setTargetSize((size.width * scale).toInt().coerceAtLeast(1),
            (size.height * scale).toInt().coerceAtLeast(1))
        } as? AnimatedImageDrawable
      }.getOrNull()
    }
  }
  val drawable = animated ?: return false
  val motion = LocalMotion.current
  var playing by remember(drawable, motion) { mutableStateOf(motion) }
  AndroidView(factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
    update = { it.contentDescription = name; it.setImageDrawable(drawable) }, modifier = modifier)
  LifecycleStartEffect(drawable, playing) {
    if (playing) drawable.start()
    onStopOrDispose { drawable.stop() }
  }
  ToolButton({ playing = !playing }, Modifier.align(Alignment.BottomEnd).padding(10.dp)
    .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)) {
    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
      stringResource(if (playing) R.string.player_pause else R.string.player_play))
  }
  return true
}

@Composable
internal fun BoxScope.Detail(image: ImageBitmap, name: String, zoom: Zoom, source: File?, viewport: IntSize) {
  val layer = Modifier.fillMaxSize().graphicsLayer {
    scaleX = zoom.scale
    scaleY = zoom.scale
    translationX = zoom.offset.x
    translationY = zoom.offset.y
  }
  val enlarged by remember(zoom) { derivedStateOf { zoom.scale > 1f } }
  val ext = source?.extension?.lowercase()
  if (Build.VERSION.SDK_INT >= 28 && source != null && (ext == "gif" || ext == "webp") && Animation(source, name, layer)) return
  val tiled = enlarged && viewport != IntSize.Zero && source != null && ext != "gif"
  val composite = if (image.hasAlpha && tiled) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier
  Box(Modifier.fillMaxSize().then(composite)) {
    Image(image, name, layer)
    if (source != null && tiled) Tiles(source, image, viewport, zoom)
  }
}
