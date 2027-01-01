package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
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

  fun decode(tile: Tile): Bitmap {
    val raw = RectF(tile.x.toFloat(), tile.y.toFloat(), tile.right.toFloat(), tile.bottom.toFloat())
    inverse.mapRect(raw)
    val bounds = Rect().also { raw.round(it) }
    check(bounds.intersect(0, 0, decoder.width, decoder.height))
    val options = BitmapFactory.Options().apply { inSampleSize = tile.step }
    val bitmap = requireNotNull(decoder.decodeRegion(bounds, options))
    val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotation, false)
    if (upright !== bitmap) bitmap.recycle()
    return upright
  }
}

@Suppress("DEPRECATION")
internal fun region(file: File, area: IntRect, step: Int): Bitmap {
  val decoder = requireNotNull(BitmapRegionDecoder.newInstance(file.path, false))
  try {
    val source = GridSource(decoder, file)
    require(area.left >= 0 && area.top >= 0 && area.right <= source.width && area.bottom <= source.height)
    return source.decode(Tile(area.left, area.top, area.right, area.bottom, step))
  } finally {
    decoder.recycle()
  }
}

@Suppress("DEPRECATION")
@Composable
private fun Tiles(file: File, image: ImageBitmap, viewport: IntSize, zoom: Zoom) {
  var dimensions by remember(file, image) { mutableStateOf(IntSize.Zero) }
  var visible by remember(file, image) { mutableStateOf(emptyList<Piece>()) }
  LaunchedEffect(file, image, viewport, zoom) {
    visible = emptyList()
    delay(60L)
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
            val piece = Piece(tile, source.decode(tile).asImageBitmap())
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
private fun BoxScope.Animation(
  file: File, name: String, modifier: Modifier, immersive: Boolean, controls: Boolean,
): Boolean {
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
  val motion = LocalMotion.current && (!immersive || rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f)
  var playing by remember(drawable, motion) { mutableStateOf(motion) }
  AndroidView(
    factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
    update = { it.contentDescription = name.takeUnless { immersive }; it.setImageDrawable(drawable) },
    onRelease = { it.setImageDrawable(null) },
    modifier = modifier,
  )
  LifecycleStartEffect(drawable, playing, immersive) {
    val callback = if (immersive && playing) object : Animatable2.AnimationCallback() {
      override fun onAnimationEnd(drawable: Drawable) { playing = false }
    } else null
    if (callback != null) drawable.registerAnimationCallback(callback)
    if (playing) drawable.start()
    onStopOrDispose {
      if (callback != null) drawable.unregisterAnimationCallback(callback)
      drawable.stop()
    }
  }
  if (!controls) return true
  val icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
  val label = if (playing) R.string.player_pause else R.string.player_play
  val colors = MaterialTheme.colorScheme
  if (immersive) {
    Box(
      Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.safeContent)
        .padding(end = 8.dp).background(colors.surface, RoundedCornerShape(50)),
    ) {
      CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        PhotoKey(icon, label, { playing = !playing })
      }
    }
  } else ToolButton({ playing = !playing }, Modifier.align(Alignment.BottomEnd).padding(10.dp)
    .background(colors.surfaceContainer, CircleShape)) {
    Icon(icon, stringResource(label))
  }
  return true
}

@Composable
internal fun BoxScope.Detail(
  image: ImageBitmap, name: String, zoom: Zoom, source: File?, viewport: IntSize,
  immersive: Boolean = false, controls: Boolean = true,
) {
  val layer = Modifier.fillMaxSize().graphicsLayer {
    scaleX = zoom.scale
    scaleY = zoom.scale
    translationX = zoom.offset.x
    translationY = zoom.offset.y
  }
  val ext = source?.extension?.lowercase()
  if (Build.VERSION.SDK_INT >= 28 && source != null && (ext == "gif" || ext == "webp")) {
    if (key(source, image) { Animation(source, name, layer, immersive, controls) }) return
  }
  val enlarged by remember(zoom, viewport, image) {
    val fit = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    derivedStateOf { zoom.scale > 1f && fit * zoom.scale > 1f }
  }
  val tiled = enlarged && source != null && ext != "gif"
  val composite = if (image.hasAlpha && tiled) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier
  Box(Modifier.fillMaxSize().then(composite)) {
    Image(image, name.takeUnless { immersive }, layer)
    if (source != null && tiled) Tiles(source, image, viewport, zoom)
  }
}

private class Touch {
  var drag by mutableFloatStateOf(0f)
  var animation: Job? = null
  var moved = false

  fun stop() {
    animation?.cancel()
    animation = null
    drag = 0f
  }
}

@Composable
internal fun PhotoSurface(
  image: ImageBitmap,
  file: File,
  zoom: Zoom,
  onTap: () -> Unit,
  onDismiss: () -> Unit,
  onInfo: () -> Unit,
  modifier: Modifier = Modifier,
  active: Boolean = true,
  controls: Boolean = true,
) {
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current && scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
  val feedback = LocalHapticFeedback.current
  val tap by rememberUpdatedState(onTap)
  val dismiss by rememberUpdatedState(onDismiss)
  val info by rememberUpdatedState(onInfo)
  val touch = remember(file, image, zoom) { Touch() }
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  DisposableEffect(touch, active, motion, viewport) { onDispose { touch.stop() } }

  fun magnify(at: Offset) {
    touch.stop()
    val start = zoom.scale
    val target = if (start > 1f) 1f else 2.5f
    val anchor = if (start > 1f) {
      Offset(viewport.width / 2f, viewport.height / 2f) - zoom.offset / (start - 1f)
    } else at
    if (!motion) {
      if (target == 1f) zoom.reset() else zoom.transform(viewport, image, at, Offset.Zero, target)
      return
    }
    val origin = zoom.offset
    touch.animation = scope.launch {
      var expectedScale = start
      var expectedOffset = origin
      animate(start, target, animationSpec = tween(235)) { scale, _ ->
        if (zoom.scale != expectedScale || zoom.offset != expectedOffset) throw CancellationException()
        zoom.transform(viewport, image, anchor, Offset.Zero, scale / zoom.scale)
        expectedScale = zoom.scale
        expectedOffset = zoom.offset
      }
      if (target == 1f) zoom.reset()
    }
  }

  val enlarged by remember(zoom) { derivedStateOf { zoom.scale > 1f } }
  val scaleLabel = stringResource(if (enlarged) R.string.viewer_fit else R.string.viewer_zoom)
  val details = stringResource(R.string.image_metadata)
  val gestures = if (!active || viewport == IntSize.Zero) Modifier else Modifier
    .semantics {
      contentDescription = file.name
      onClick { tap(); true }
      customActions = listOf(
        CustomAccessibilityAction(scaleLabel) { magnify(Offset(viewport.width / 2f, viewport.height / 2f)); true },
        CustomAccessibilityAction(details) { info(); true },
      )
    }
    .pointerInput(touch, viewport, motion) {
      detectTapGestures(
        onTap = { if (!touch.moved) tap() },
        onDoubleTap = { if (!touch.moved) magnify(it) },
      )
    }
    .pointerInput(touch, viewport, motion) {
      val threshold = (size.height * .16f).coerceIn(48.dp.toPx(), 104.dp.toPx())
      awaitEachGesture {
        val down = awaitFirstDown()
        touch.stop()
        touch.moved = false
        val enlargedAtStart = zoom.scale > 1f
        var pinch = false
        var tick = false
        var released = false
        var distance = 0f
        while (true) {
          val event = awaitPointerEvent()
          if (event.changes.any { it.isConsumed }) break
          val fingers = event.changes.count { it.pressed }
          if (fingers >= 2) {
            pinch = true
            touch.moved = true
            distance = 0f
            touch.drag = 0f
          }
          if (pinch) {
            if (event.changes.any { it.pressed && it.previousPressed }) {
              zoom.transform(viewport, image, event.calculateCentroid(false), event.calculatePan(), event.calculateZoom())
            }
            event.changes.forEach { it.consume() }
            if (fingers == 0) break
            continue
          }
          val finger = event.changes.firstOrNull { it.id == down.id } ?: break
          if (!finger.pressed) {
            released = true
            if (touch.moved) finger.consume()
            break
          }
          val delta = finger.position - down.position
          if (!touch.moved) {
            if (delta.getDistance() <= viewConfiguration.touchSlop) continue
            touch.moved = true
            if (!enlargedAtStart && abs(delta.y) <= abs(delta.x) * 1.2f) break
          }
          finger.consume()
          if (enlargedAtStart) {
            zoom.transform(viewport, image, finger.previousPosition, finger.position - finger.previousPosition, 1f)
          } else {
            distance = delta.y
            touch.drag = distance * if (distance > 0) .9f else .38f
            if (motion && !tick && abs(distance) >= threshold) {
              feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
              tick = true
            }
          }
        }
        val close = released && distance >= threshold
        if (!motion) touch.drag = 0f
        else if (touch.drag != 0f) touch.animation = scope.launch {
          val target = if (close) viewport.height.toFloat() else 0f
          animate(touch.drag, target, animationSpec = if (close) tween(150) else spring(.84f, 530f)) { value, _ ->
            touch.drag = value
          }
        }
        if (close) dismiss() else if (released && distance <= -threshold) info()
      }
    }

  Box(
    modifier.fillMaxSize().clipToBounds()
      .onSizeChanged {
        if (viewport != it) {
          viewport = it
          zoom.reset()
        }
      }.then(gestures),
  ) {
    Box(Modifier.fillMaxSize().graphicsLayer {
      translationY = touch.drag
      val travel = if (motion) (abs(touch.drag) / size.height.coerceAtLeast(1f)).coerceAtMost(1f) else 0f
      scaleX = 1f - .14f * travel
      scaleY = scaleX
      alpha = 1f - .5f * travel
    }) {
      Detail(image, file.name, zoom, file.takeIf { active }, viewport, immersive = true, controls = controls)
    }
  }
}
