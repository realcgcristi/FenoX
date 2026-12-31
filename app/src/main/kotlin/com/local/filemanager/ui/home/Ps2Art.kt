package com.local.filemanager.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.theme.LocalMotion
import kotlin.math.cos
import kotlin.math.sin

private const val tau = 6.2831855f

@Composable
internal fun ps2Phase(): State<Float> {
  if (!LocalMotion.current) return remember { mutableFloatStateOf(.075f) }
  val start = remember { (System.currentTimeMillis() % 60000) / 60000f }
  return rememberInfiniteTransition(label = "clock").animateFloat(start, start + 1f,
    infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "seconds")
}

@Composable
internal fun Ps2Orbs(modifier: Modifier = Modifier) {
  val phase = ps2Phase()
  var roll by remember { mutableFloatStateOf(0f) }
  var tilt by remember { mutableFloatStateOf(0f) }
  Box(modifier.pointerInput(Unit) {
    detectDragGestures { event, delta ->
      event.consume()
      roll += delta.x * tau / size.width.coerceAtLeast(1)
      tilt = (tilt + delta.y / size.height.coerceAtLeast(1)).coerceIn(-.72f, .72f)
    }
  }.drawWithCache {
    val r = size.minDimension * .344f
    val origin = size.center
    val tint = Brush.radialGradient(0f to Color(0x3013326A), .63f to Color(0x17091C47),
      1f to Color.Transparent, center = origin, radius = (r * 1.48f).coerceAtLeast(1f))
    val glow = Brush.radialGradient(
      0f to Color.White, .055f to Color(0xFFF9FCFF), .117f to Color(0xFFD4F7FF),
      .19f to Color(0xF57BC2FF), .40f to Color(0x80538BE3), .66f to Color(0x35234995),
      1f to Color(0x00112966), center = Offset.Zero, radius = (r * .34f).coerceAtLeast(1f))
    val vapor = Brush.radialGradient(
      0f to Color(0xA48CD3FF), .28f to Color(0x6C4677FF), .72f to Color(0x19083B9F), 1f to Color.Transparent,
      center = Offset.Zero, radius = (r * .16f).coerceAtLeast(1f))
    onDrawBehind {
      val beat = phase.value * tau
      val yaw = beat * 3f + roll
      val pitch = .28f * sin(beat * 4f) + tilt
      val axis = sin(yaw) * .49f + .61f
      val xAxis = cos(axis)
      val yAxis = sin(axis)
      drawCircle(tint, r * 1.48f)
      translate(origin.x, origin.y) {
        for (i in 0..6) {
          val start = tau * i / 7f
          val arc = beat * 13f + start + roll + .40f * sin(start + beat * 5f)
          for (j in 8 downTo 0) {
            val a = arc - j * .075f
            val h = .60f * sin(beat * 4f + 2f * a) + pitch
            val x = cos(a) * cos(h)
            val y = sin(a) * cos(h)
            val z = sin(h)
            val offset = y * xAxis - z * yAxis
            val depth = 1f + (y * yAxis + z * xAxis) * .18f
            val u = (x * cos(yaw) - offset * sin(yaw)) * r * depth
            val v = (offset * cos(yaw) + x * sin(yaw)) * r * depth
            translate(u, v) {
              if (j == 0) {
                val k = depth * (1f + .09f * sin(start + beat * 21f))
                scale(k, k * 1.13f, pivot = Offset.Zero) { drawCircle(glow, r * .34f, Offset.Zero) }
              } else drawCircle(vapor, r * .16f, Offset.Zero, alpha = .055f * (9 - j))
            }
          }
        }
      }
    }
  })
}

@Composable
internal fun Ps2Card(modifier: Modifier = Modifier) {
  Box(modifier.drawWithCache {
    val unit = size.minDimension / 100f
    val home = size.center - Offset(50f, 50f) * unit
    val frame = Brush.linearGradient(listOf(Color(0xFFADB8CA), Color(0xFF080B13), Color(0xFF485363), Color(0xFF010407)),
      Offset(8f, 9f), Offset(85f, 85f))
    val front = Brush.linearGradient(listOf(Color(0xFF586273), Color(0xFF121624), Color(0xFF090B14), Color(0xFF343E50)),
      Offset(14f, 1f), Offset(93f, 91f))
    val label = Brush.verticalGradient(listOf(Color(0xFF101628), Color(0xFF262D40), Color(0xFF141B2D)), 42f, 80f)
    val shine = Brush.linearGradient(listOf(Color(0x62265ACC), Color(0x14ADFFFF), Color(0x2165BBF6)),
      Offset(10f, 34f), Offset(82f, 68f))
    val bevel = CornerRadius(2f)
    val slot = Path().apply {
      moveTo(38f, 15f)
      lineTo(50f, 10f)
      lineTo(62f, 15f)
      close()
    }
    val glint = Path().apply {
      moveTo(15f, 7f)
      lineTo(83f, 7f)
      lineTo(83f, 30f)
      lineTo(15f, 58f)
      close()
    }
    onDrawBehind {
      translate(home.x, home.y) {
        scale(unit, unit, Offset.Zero) {
          drawRoundRect(Color(0xFF0A0C12), Offset(12f, 8f), Size(76f, 89f), bevel)
          drawRoundRect(frame, Offset(12f, 5f), Size(76f, 88f), bevel)
          drawRoundRect(front, Offset(13.5f, 5.5f), Size(73f, 84f), bevel)
          drawPath(slot, Color(0xFF091120))
          drawPath(slot, Color(0xFF8894AA), style = Stroke(.7f))
          drawLine(Color(0xFF000408), Offset(13f, 39f), Offset(87f, 39f), 1.4f)
          drawRoundRect(Color(0xFF020306), Offset(16f, 39f), Size(68f, 44f), bevel)
          drawRoundRect(label, Offset(18f, 42f), Size(64f, 39f), bevel)
          drawLine(Color(0xFF677084), Offset(18f, 83f), Offset(82f, 83f), .85f)
          for (i in 0..3) {
            val x = 26f + 12f * i
            drawLine(Color(0xB84375C1), Offset(x, 58f), Offset(x + 9f, 58f), .95f)
            drawLine(Color(0xC27098D7), Offset(x, 62f), Offset(x + 5.5f, 62f), .95f)
          }
          drawPath(glint, shine)
          drawLine(Color(0xB4B1D7FF), Offset(13f, 6f), Offset(13f, 87f), 1f)
          drawLine(Color(0x628699BD), Offset(15f, 90f), Offset(85f, 90f), .9f)
        }
      }
    }
  })
}

@Composable
internal fun Ps2Disc(modifier: Modifier = Modifier) {
  val phase = ps2Phase()
  Box(modifier.drawWithCache {
    val center = size.center
    val r = size.minDimension * .486f
    val streak = Brush.sweepGradient(0f to Color(0xFF687591), .095f to Color(0xFFBDA6BB),
      .13f to Color(0xFFFFF1A2), .16f to Color.White, .20f to Color(0xFF8FDFEE), .245f to Color(0xFFCFC5EC),
      .36f to Color(0xFF798295), .41f to Color(0xFFCCD7DD), .49f to Color(0xFF8495B1),
      .57f to Color(0xFFB49DCE), .65f to Color(0xFFF6D6BB), .68f to Color.White, .70f to Color(0xFFA8EFFF),
      .73f to Color(0xFF899BE0), .78f to Color(0xFFC2B3DA), .87f to Color(0xFF89979B),
      .91f to Color(0xFFECF4FF), 1f to Color(0xFF687591))
    val surface = Brush.radialGradient(0f to Color(0x55555294), .25f to Color(0x5D6A9CFE),
      .37f to Color(0x13EEEEFF), .87f to Color(0x57FFFFFF), 1f to Color(0x884A6592))
    onDrawBehind {
      rotate(phase.value * 360f * 24f, center) {
        drawCircle(Color(0xBAF1FBFF), r * .63f, style = Stroke(r * .74f))
        drawCircle(streak, r * .62f, style = Stroke(r * .72f))
        drawCircle(surface, r * .64f, style = Stroke(r * .70f))
        drawCircle(Color(0x80F2FFFF), r * .185f, style = Stroke(r * .125f))
        drawCircle(Color(0xB9314865), r * .12f, style = Stroke(r * .026f))
        drawCircle(Color(0xFFF2FFFF), r * .236f, style = Stroke(r * .014f))
        drawCircle(Color(0xC9E6EAFF), r * .29f, style = Stroke(r * .012f))
        for (i in 0 until 10) drawCircle(Color(0x45FFFFFF), r * (.37f + i * .06f), style = Stroke(r * .005f))
        drawArc(Color(0xBFFFFFFF), 18f, 94f, false, center - Offset(r, r), Size(r * 2, r * 2), style = Stroke(r * .02f))
      }
    }
  })
}

internal fun Modifier.ps2Light(active: Boolean, phase: State<Float>) = drawWithCache {
  if (!active) return@drawWithCache onDrawBehind { }
  val r = size.minDimension * .71f
  val center = size.center
  val flare = Brush.radialGradient(0f to Color.White, .16f to Color(0xF5FFFFFF), .34f to Color(0xAAE2F8FF),
    .55f to Color(0x6382BBF1), 1f to Color.Transparent, radius = r.coerceAtLeast(1f))
  onDrawWithContent {
    val power = .82f + .16f * cos(phase.value * tau * 29f)
    drawCircle(flare, r, center, alpha = power)
    drawContent()
    scale(.82f, .82f, center) { drawCircle(flare, r, alpha = power * .81f) }
  }
}

@Composable
internal fun Ps2Clock(modifier: Modifier = Modifier) {
  val phase = ps2Phase()
  Box(modifier.drawWithCache {
    val r = size.minDimension * .455f
    val center = size.center
    val rod = Brush.horizontalGradient(0f to Color(0xB4EFFCFF), .14f to Color(0xBB94BDFF),
      .4f to Color(0xBA163576), .8f to Color(0x6C619CEA), 1f to Color(0xD4EEFFFF),
      startX = -r * .095f, endX = r * .095f)
    val facet = Path().apply {
      moveTo(0f, -.34f * r)
      lineTo(.19f * r, -.05f * r)
      lineTo(0f, .29f * r)
      lineTo(-.18f * r, -.06f * r)
      close()
    }
    val blue = Brush.linearGradient(listOf(Color(0xFFD9FFFF), Color(0xA7377CF4), Color(0x9E193FAB)),
      Offset(-.1f * r, -.15f * r), Offset(.07f * r, .14f * r))
    onDrawBehind {
      val seconds = phase.value * 360f
      translate(center.x, center.y) {
        for (i in 0..11) {
          rotate(i * 30f, Offset.Zero) {
            val top = Offset(-.095f * r, -r)
            val s = Size(.19f * r, .67f * r)
            drawRoundRect(rod, top, s, CornerRadius(r * .038f))
            drawRoundRect(Color(0x95DCF6FF), top, s, CornerRadius(r * .038f), style = Stroke(.85.dp.toPx()))
            if (i == (((seconds % 360f) + 15f) / 30).toInt() % 12) {
              drawRoundRect(Color(0x9ECBF7FF), top, s, CornerRadius(r * .038f))
            }
          }
        }
        for (i in 0..2) {
          rotate(seconds * 5f + i * 120f, Offset.Zero) {
            translate(0f, -.42f * r) {
              rotate(seconds * 11f, Offset.Zero) {
                drawPath(facet, blue)
                drawPath(facet, Color(0xCDDEF4FF), style = Stroke(1.dp.toPx()))
                drawLine(Color(0xA7FFFFFF), Offset.Zero, Offset(0f, -.34f * r), .8.dp.toPx())
                drawLine(Color(0xA7FFFFFF), Offset(-.18f * r, -.06f * r), Offset(.19f * r, -.05f * r), .8.dp.toPx())
              }
            }
          }
        }
      }
    }
  })
}
