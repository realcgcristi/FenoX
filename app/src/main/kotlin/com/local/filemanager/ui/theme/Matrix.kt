package com.local.filemanager.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.StorageInfo
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

internal val Signal = Color(0xFFEC232B)

private val rows = mapOf(
  'F' to intArrayOf(31, 16, 30, 16, 16),
  'e' to intArrayOf(31, 16, 30, 16, 31),
  'n' to intArrayOf(17, 25, 21, 19, 17),
  'o' to intArrayOf(14, 17, 17, 17, 14),
  'X' to intArrayOf(17, 10, 4, 10, 17),
  '0' to intArrayOf(14, 17, 17, 17, 17, 17, 14),
  '1' to intArrayOf(4, 12, 4, 4, 4, 4, 14),
  '2' to intArrayOf(14, 17, 1, 2, 4, 8, 31),
  '3' to intArrayOf(30, 1, 1, 14, 1, 1, 30),
  '4' to intArrayOf(2, 6, 10, 18, 31, 2, 2),
  '5' to intArrayOf(31, 16, 16, 30, 1, 1, 30),
  '6' to intArrayOf(14, 16, 16, 30, 17, 17, 14),
  '7' to intArrayOf(31, 1, 2, 4, 8, 8, 8),
  '8' to intArrayOf(14, 17, 17, 14, 17, 17, 14),
  '9' to intArrayOf(14, 17, 17, 15, 1, 1, 14),
  ':' to intArrayOf(0, 4, 4, 0, 4, 4, 0),
  '-' to intArrayOf(0, 0, 0, 31, 0, 0, 0),
  '%' to intArrayOf(17, 2, 4, 8, 17),
)

@Composable
internal fun DotTitle(title: String) {
  val expanded = LocalTextStyle.current.fontSize.value > 24f
  Text(
    title, Modifier.semantics { heading() },
    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal,
    fontSize = if (expanded) 36.sp else 22.sp,
    lineHeight = if (expanded) 44.sp else 28.sp,
    maxLines = 1, overflow = TextOverflow.Ellipsis,
  )
}

@Composable
internal fun Matrix(value: String, height: TextUnit, description: String, modifier: Modifier = Modifier) {
  val ink = LocalContentColor.current
  val h = with(LocalDensity.current) { height.toDp() }
  val columns = value.length * 6 - 1
  val lines = if (value == "FenoX") 5 else 7
  Canvas(modifier.width(h * columns / lines).height(h).semantics { contentDescription = description }) {
    val step = min(size.width / columns, size.height / lines)
    val top = (size.height - step * lines) / 2
    for ((i, letter) in value.withIndex()) {
      val glyph = rows[letter] ?: continue
      glyph.forEachIndexed { y, bits ->
        for (x in 0..4) if ((bits and (16 shr x)) != 0) {
          drawCircle(ink, step * .444f, Offset((6 * i + x + .5f) * step, top + (y + lines - glyph.size + .5f) * step))
        }
      }
    }
  }
}

@Composable
internal fun LoadingBar(modifier: Modifier = Modifier, progress: (() -> Float)? = null) {
  when {
    LocalDots.current -> DotMeter(progress?.invoke(), modifier.width(240.dp).height(8.dp))
    LocalMetro.current && progress == null -> Traveling(modifier)
    LocalMetro.current && progress != null -> androidx.compose.material3.LinearProgressIndicator(
      progress, modifier, strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {},
    )
    progress == null -> LinearWavyProgressIndicator(modifier)
    else -> LinearWavyProgressIndicator(progress = progress, modifier = modifier)
  }
}

@Composable
internal fun DotMeter(fraction: Float?, modifier: Modifier, active: Boolean = true) {
  val ink = LocalContentColor.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val value = fraction?.coerceIn(0f, 1f)
  val sweep = if (value == null && LocalMotion.current) {
    rememberInfiniteTransition(label = "loading").animateFloat(
      0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "position",
    )
  } else null
  Canvas(if (value == null) modifier.progressSemantics() else modifier.progressSemantics(value)) {
    val count = (size.width / size.height.coerceAtLeast(1f)).roundToInt().coerceIn(2, 80)
    val step = size.width / count
    val marker = if (value == null) ((sweep?.value ?: .5f) * (count - 1)).roundToInt() else (value * count).roundToInt() - 1
    for (i in 0 until count) {
      val x = (i + .5f) * step
      val color = when {
        active && i == marker && value != 1f -> Signal
        value == null && abs(i - marker) == 1 -> ink
        value != null && i <= marker -> ink
        else -> ink.copy(alpha = .24f)
      }
      drawCircle(color, min(size.height, step) * .355f, Offset(if (rtl) size.width - x else x, size.height / 2))
    }
  }
}

@Composable
internal fun Modifier.gauge(storage: StorageInfo?, dial: Boolean): Modifier {
  val colors = MaterialTheme.colorScheme
  val fraction = storage?.takeIf { it.totalBytes > 0 }?.let { (it.usedBytes.toFloat() / it.totalBytes).coerceIn(0f, 1f) }
  val target = fraction ?: 0f
  val reading = if (LocalMotion.current) animateFloatAsState(target, tween(340)) else rememberUpdatedState(target)
  return drawWithCache {
    val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
    val inset = if (dial) 10.dp.toPx() else stroke.width / 2
    val side = (if (dial) size.minDimension else min(size.minDimension, 124.dp.toPx())) - inset
    val right = size.width - inset
    val bottom = size.height - inset
    val track = Path().apply {
      moveTo(size.width / 2, inset)
      arcTo(Rect(size.width - side, inset, right, side), -90f, 90f, false)
      arcTo(Rect(size.width - side, size.height - side, right, bottom), 0f, 90f, false)
      arcTo(Rect(inset, size.height - side, side, bottom), 90f, 90f, false)
      arcTo(Rect(inset, inset, side, side), 180f, 90f, false)
      close()
    }
    val measure = PathMeasure().apply { setPath(track, true) }
    val used = Path()
    val gap = if (dial) 0f else stroke.width
    val length = if (dial) (side - inset) * .068f else 9.dp.toPx()
    fun normal(at: Float): Offset {
      val tangent = measure.getTangent(at)
      return Offset(-tangent.y, tangent.x)
    }
    val divisions = 100
    val ticks = List(divisions) { i ->
      val at = measure.length * i / divisions
      val direction = normal(at)
      val start = measure.getPosition(at) + direction * gap
      val tick = if (i % 10 == 0) length else length * .5f
      start to (start + direction * tick)
    }
    val ink = colors.onSurface
    val major = ink.copy(alpha = .48f)
    val minor = ink.copy(alpha = .24f)
    onDrawBehind {
      val value = reading.value
      val distance = measure.length * value
      if (!dial) {
        drawPath(track, colors.outlineVariant, style = stroke)
        used.reset()
        if (measure.getSegment(0f, distance, used, true)) drawPath(used, Signal, style = stroke)
      }
      ticks.forEachIndexed { i, (start, end) ->
        val color = if (i < value * divisions) ink else if (i % 10 == 0) major else minor
        drawLine(color, start, end, (if (i % 10 == 0) 1.7.dp else 1.dp).toPx(), StrokeCap.Round)
      }
      if (fraction != null) {
        val point = measure.getPosition(distance)
        val end = point + normal(distance) * (gap + length * 1.12f)
        drawLine(Signal, point, end, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(Signal, 3.5.dp.toPx(), end)
      }
    }
  }
}
