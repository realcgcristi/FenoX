package com.local.filemanager.ui.home

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.local.filemanager.ui.theme.LocalMotion
import java.util.Calendar
import kotlinx.coroutines.delay

@Composable
internal fun senseTime(): Long {
  val owner = LocalLifecycleOwner.current
  val clock by produceState(System.currentTimeMillis(), owner) {
    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        value = System.currentTimeMillis()
        delay(60010L - value % 60000L)
      }
    }
  }
  return clock
}

@Composable
internal fun SenseClock(time: Long, modifier: Modifier) {
  val full = DateFormat.is24HourFormat(LocalContext.current)
  val calendar = Calendar.getInstance().apply { timeInMillis = time }
  val hours = calendar[Calendar.HOUR_OF_DAY]
  val hour = if (full) hours.toString().padStart(2, '0') else ((hours + 11) % 12 + 1).toString()
  val minute = calendar[Calendar.MINUTE].toString().padStart(2, '0')
  val period = if (full) "" else DateFormat.format("a", time).toString()
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(modifier.aspectRatio(1.95f).semantics { contentDescription = "$hour:$minute $period" }) {
      Dial(hour, period, Modifier.weight(1f).fillMaxHeight())
      Spacer(Modifier.weight(.205f))
      Dial(minute, "", Modifier.weight(1f).fillMaxHeight())
    }
  }
}

private fun Modifier.dial(number: String, period: String, half: Int) = drawWithCache {
  val width = size.width
  val height = size.height
  val mid = height * .48f
  val corner = CornerRadius(width * .091f)
  val top = height * .048f
  val pad = (width * .008f).coerceAtLeast(.5f)
  val paper = Brush.verticalGradient(
    0f to Color(0xffcdcdcd), .07f to Color.White, .155f to Color.White,
    .4f to Color(0xffeeeeef), .478f to Color(0xffe6e5e6),
    .482f to Color.White, .58f to Color.White, .8f to Color(0xffefeff1),
    .93f to Color(0xffd5d4d7), 1f to Color(0xff99999b),
  )
  val layers = Brush.verticalGradient(0f to Color(0xffb8b8b8), .015f to Color.White,
    .034f to Color(0xffc7c7c8), .038f to Color.White, .94f to Color.White,
    .974f to Color(0xffbebec0), .983f to Color(0xffe0e0e0), 1f to Color(0xff979797))
  val digits = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    textSize = height * .87f
    textScaleX = .85f
    letterSpacing = -.035f
    shader = android.graphics.LinearGradient(0f, 0f, 0f, height,
      intArrayOf(0xffbbbbbb.toInt(), 0xff818181.toInt(), 0xff151515.toInt(), 0xff000000.toInt(),
        0xff777777.toInt(), 0xff2e2e2e.toInt(), 0xff000000.toInt()),
      floatArrayOf(0f, .18f, .36f, .476f, .483f, .585f, .745f), android.graphics.Shader.TileMode.CLAMP)
  }
  val bounds = Rect()
  digits.getTextBounds(number, 0, number.length, bounds)
  val x = width * .50f - bounds.exactCenterX()
  val y = height * .495f - bounds.exactCenterY()
  val suffix = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    textSize = height * .107f
    color = android.graphics.Color.BLACK
    textScaleX = minOf(1f, width * .17f / measureText(period).coerceAtLeast(1f))
  }
  onDrawBehind {
    clipRect(top = if (half > 0) mid else 0f, bottom = if (half < 0) mid else height) {
      drawRoundRect(layers, Offset(pad, 0f), Size(width - 2 * pad, height), corner)
      drawRoundRect(Color(0xffc4c4c5), Offset(0f, top - pad), Size(width, height - top * 2 + pad * 2), corner)
      drawRoundRect(paper, Offset(pad, top), Size(width - 2 * pad, height - top * 2), corner)
      drawIntoCanvas {
        it.nativeCanvas.drawText(number, x, y, digits)
        if (period.isNotEmpty()) it.nativeCanvas.drawText(period, width * .055f,
          height * (if (number.length == 1) .8f else .925f), suffix)
      }
      drawRect(Color.Black.copy(.21f), Offset(0f, mid - pad), Size(width, pad))
      drawRect(Color.White.copy(.65f), Offset(0f, mid), Size(width, pad))
    }
  }
}

@Composable
private fun Dial(number: String, period: String, modifier: Modifier) {
  val motion = LocalMotion.current
  val angle = remember { Animatable(0f) }
  var previous by remember { mutableStateOf(number) }
  var suffix by remember { mutableStateOf(period) }
  LaunchedEffect(number, period, motion) {
    if (motion && previous != number) {
      angle.snapTo(0f)
      angle.animateTo(90f, tween(225, easing = FastOutLinearInEasing))
      angle.animateTo(180f, tween(285, easing = LinearOutSlowInEasing))
    }
    previous = number
    suffix = period
    angle.snapTo(0f)
  }
  Box(modifier) {
    val face = Modifier.matchParentSize()
    if (previous == number || !motion) {
      Spacer(face.dial(number, period, 0))
    } else {
      Spacer(face.dial(number, period, -1))
      Spacer(face.dial(previous, suffix, 1))
      Spacer(face.graphicsLayer {
        cameraDistance = 11 * density
        transformOrigin = TransformOrigin(.5f, .48f)
        rotationX = angle.value.coerceAtMost(90f)
        alpha = (1f - angle.value / 140f).coerceIn(0f, 1f)
      }.dial(previous, suffix, -1))
      Spacer(face.graphicsLayer {
        cameraDistance = 11 * density
        transformOrigin = TransformOrigin(.5f, .48f)
        rotationX = (angle.value - 180f).coerceAtLeast(-90f)
        alpha = (angle.value / 150f).coerceIn(0f, 1f)
      }.dial(number, period, 1))
    }
  }
}
