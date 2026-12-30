package com.local.filemanager.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
internal fun DotMeter(fraction: Float, modifier: Modifier, active: Boolean = true) {
  val ink = LocalContentColor.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val value = fraction.coerceIn(0f, 1f)
  Canvas(modifier.progressSemantics(value)) {
    val count = (size.width / size.height.coerceAtLeast(1f)).roundToInt().coerceIn(2, 80)
    val step = size.width / count
    val lit = (value * count).roundToInt()
    for (i in 0 until count) {
      val x = (i + .5f) * step
      val color = when {
        active && i == lit - 1 && value < 1f -> Signal
        i < lit -> ink
        else -> ink.copy(alpha = .24f)
      }
      drawCircle(color, min(size.height, step) * .355f, Offset(if (rtl) size.width - x else x, size.height / 2))
    }
  }
}
