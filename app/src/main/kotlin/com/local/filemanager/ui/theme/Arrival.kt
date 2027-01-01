package com.local.filemanager.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import kotlin.math.*

@Composable
internal fun Arrival(content: @Composable () -> Unit) {
  val style = LocalConsole.current
  val enabled = LocalMotion.current && style?.classic == true
  var previous by rememberSaveable { mutableStateOf("") }
  val progress = remember(style) { Animatable(if (enabled && previous != style?.name) 0f else 1f) }
  LaunchedEffect(style, enabled) {
    previous = style?.name.orEmpty()
    if (enabled) {
      val duration = when (style) {
        Style.Beos, Style.S60, Style.Mobile65, Style.Newton, Style.Next, Style.Win98, Style.Platinum, Style.Winamp -> 160
        Style.Ps2, Style.Xbox -> 465
        Style.Ios6, Style.Sense -> 340
        else -> 270
      }
      progress.animateTo(1f, tween(duration, easing = FastOutSlowInEasing))
    } else progress.snapTo(1f)
  }
  Box(Modifier.fillMaxSize().graphicsLayer {
    val step = if (enabled) 1f - progress.value else 0f
    alpha = 1f - step
    translationY = when (style) {
      Style.Win11 -> size.height * .11f * step
      Style.Luna -> size.height * .065f * step
      Style.Holo -> size.height * .04f * step
      Style.Sense -> -size.height * .06f * step
      else -> 0f
    }
    translationX = when (style) {
      Style.Walkman -> size.width * .14f * step
      Style.Xbox -> size.width * .08f * step
      else -> 0f
    }
    transformOrigin = when (style) {
      Style.Platinum -> TransformOrigin(0f,0f)
      Style.Luna -> TransformOrigin(.2f,1f)
      else -> TransformOrigin.Center
    }
    scaleX = 1f + step * when (style) {
      Style.Ios6 -> .52f
      Style.TouchWiz -> .18f
      Style.Ps2 -> .32f
      Style.Xbox -> -.15f
      Style.Platinum -> -.31f
      Style.Holo, Style.Walkman, Style.Winamp -> 0f
      else -> -.05f
    }
    scaleY = if (style == Style.Winamp) 1f - .35f * step else scaleX
    rotationX = if (style == Style.Sense) -14f * step else 0f
    cameraDistance = 18 * density
  }) { content() }
}

@Composable
internal fun ClassicSpinner(style: Style, modifier: Modifier, phase: () -> Float) {
  val color = if (style.dim) style.trim() else MaterialTheme.colorScheme.primary
  Canvas(modifier.size(26.dp).progressSemantics()) {
    val p = phase()
    val r = size.minDimension / 2
    when (style) {
      Style.Holo, Style.TouchWiz, Style.Win11 -> {
        val width = r * if (style == Style.Win11) .15f else .23f
        val radius = r - width / 2
        val ring = Stroke(width, cap = if (style == Style.Win11) StrokeCap.Round else StrokeCap.Butt)
        val top = center - Offset(radius,radius)
        val extent = Size(radius * 2, radius * 2)
        drawCircle(color.copy(.16f), radius, style = ring)
        drawArc(color, 360f * p, 130f + 84f * sin(p * 2 * PI.toFloat()), false, top, extent, style = ring)
        if (style != Style.Win11) drawArc(color.copy(.62f), -360f * p, 130f, false,
          center - Offset(r * .52f, r * .52f), Size(1.04f*r, 1.04f*r), style = Stroke(width * .36f))
      }
      Style.Luna, Style.Winamp -> {
        val width = r * .18f
        for (i in 0..6) {
          val level = if (style == Style.Luna) {
            val position = p * 10f - i
            if (position in 0f..3f) .88f else .13f
          } else .18f + .72f * abs(sin(6.28f * p + i * 1.9f))
          val fill = when {
            style == Style.Luna -> Color(0xff47b348)
            level > .84f -> Color(0xffffd331)
            else -> Color(0xff00f340)
          }
          drawRect(fill, Offset(center.x - r + i * r * .3f, center.y + r * .45f - r * level), Size(width, r * level))
        }
      }
      Style.Platinum -> {
        drawCircle(color, r * .84f, style = Stroke(r * .1f))
        rotate(360f * p) { drawLine(color, center, center - Offset(0f, r * .64f), r * .12f) }
        rotate(60f + 30f * p) { drawLine(color, center, center - Offset(0f,r * .4f), r * .15f) }
      }
      Style.Ps2, Style.Xbox -> {
        for (i in 0..6) rotate(i * 51.4f + 360f * p) {
          val middle = center - Offset(0f, .72f * r)
          val accent = if (style == Style.Ps2) Color(0xff71beff) else Color(0xffaeff00)
          drawCircle(accent.copy(.26f), r * .28f, middle)
          drawCircle(accent, r * .13f, middle)
        }
      }
      else -> for (i in 0..11) rotate(i * 30f) {
        val light = ((12 + i - (p * 12).toInt()) % 12 + 1) / 12f
        drawLine(color.copy(alpha = light), center - Offset(0f, r * .43f),
          center - Offset(0f, r * .9f), r * .16f, StrokeCap.Round)
      }
    }
  }
}
