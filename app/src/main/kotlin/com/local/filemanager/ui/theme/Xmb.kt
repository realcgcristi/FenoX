package com.local.filemanager.ui.theme

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import com.local.filemanager.R
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal val LocalXmb = staticCompositionLocalOf { false }
internal val LocalWave = compositionLocalOf { 0 }
internal val waves = listOf(0xFF167BC7, 0xFF008C98, 0xFF45884A, 0xFFBE6A21, 0xFFBB343F, 0xFFB34383, 0xFF705BC0).map { Color(it) }
internal val XmbShapes = Shapes(RoundedCornerShape(1.dp), RoundedCornerShape(2.dp), RoundedCornerShape(3.dp),
  RoundedCornerShape(4.dp), RoundedCornerShape(5.dp))

@Composable
internal fun xmbColors(dark: Boolean, black: Boolean, accent: Int) = remember(dark, black, accent) {
  val tone = waves[accent]
  val surface = if (black) Color.Black else lerp(tone, Color(0xFF030714), if (dark) .88f else .61f)
  val panel = lerp(surface, Color(0xFF071125), .66f)
  val link = lerp(tone, Color.White, .78f)
  darkColorScheme(
    primary = link, onPrimary = panel, secondary = Color.White, onSecondary = panel, tertiary = link,
    background = surface, onBackground = Color.White, surface = surface, onSurface = Color.White,
    onSurfaceVariant = Color(0xFFE0E7F4), surfaceVariant = panel, surfaceTint = Color.Transparent,
    surfaceContainerLowest = panel, surfaceContainerLow = panel, surfaceContainer = panel.copy(.76f),
    surfaceContainerHigh = panel.copy(.98f), surfaceContainerHighest = lerp(panel, Color.White, .16f),
    primaryContainer = lerp(panel, tone, .6f), onPrimaryContainer = Color.White, secondaryContainer = tone.copy(.58f),
    onSecondaryContainer = Color.White, outline = Color(0xFFB7CFDF), outlineVariant = Color(0x36FFFFFF),
  )
}

@Composable
internal fun xmbMotion() =
  LocalMotion.current && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

@Composable
internal fun Wave(moving: Boolean) {
  val move = moving && xmbMotion()
  val tone = animateColorAsState(waves[LocalWave.current], if (move) tween(450) else snap())
  val surface = MaterialTheme.colorScheme.surface
  val black = surface == Color.Black
  val night = surface.luminance() < .008f
  val clock = remember { mutableFloatStateOf(.55f) }
  LaunchedEffect(move, black) {
    if (!move || black) return@LaunchedEffect
    val phase = clock.floatValue
    val start = withFrameMillis { it }
    while (true) {
      kotlinx.coroutines.delay(25)
      withFrameMillis { now -> clock.floatValue = phase + (now - start) % 42000L * (6.2831855f / 42000) }
    }
  }
  val stars = remember {
    val random = Random(31)
    List(48) { Offset(random.nextFloat(), random.nextFloat()) }
  }
  val ribbon = remember(black) {
    val steps = 512
    val shades = IntArray(steps) { i ->
      val x = i.toFloat() / steps
      val glint = sin(x * 13f)
      val opacity = .018f + .2f * (1f - x) * (1f - x) + .065f * glint * glint
      Color.White.copy(if (black) opacity * .24f else opacity).toArgb()
    }
    Bitmap.createBitmap(shades, 1, steps, Bitmap.Config.ARGB_8888)
  }
  Spacer(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
    val w = size.width
    val h = size.height
    val tint = tone.value
    val base = if (black) Color.Black else lerp(tint, Color(0xFF020818), if (night) .90f else .71f)
    val color = if (black) base else lerp(tint, Color(0xFF030814), if (night) .66f else .1f)
    val sky = Brush.verticalGradient(0f to base, .35f to lerp(base, color, .65f), .59f to color, 1f to lerp(base, Color.Black, .45f))
    val glow = Brush.radialGradient(listOf(lerp(tint, Color.White, .4f).copy(.2f), Color.Transparent),
      Offset(w * .77f, h * .43f), w * .85f)
    val path = Path()
    val columns = 48
    val vertices = FloatArray(4 * (columns + 1))
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val light = lerp(tint, Color.White, .86f)
    val span = minOf(h * .21f, w * .42f)
    val unit = minOf(w, h) / 400
    onDrawBehind {
      val t = clock.floatValue
      drawRect(sky)
      if (!black) drawRect(glow)
      val center = h * .445f
      val drift = .41f * sin(t) + .1f * sin(3 * t)
      val fold = .36f * cos(t * 2)
      fun curve(x: Float, edge: Float): Float {
        val y = 1f - x
        val l = -.68f + drift + .62f * edge
        val r = .24f + fold + edge * .86f
        val a = 1.24f + fold - .47f * edge
        val b = -.56f + drift + .92f * edge
        return center + span * (y * y * y * l + 3 * y * y * x * a + 3 * y * x * x * b + x * x * x * r)
      }
      for (i in 0..columns) {
        val x = i.toFloat() / columns
        val end = 2 * (i + columns + 1)
        vertices[i * 2] = w * x
        vertices[i * 2 + 1] = curve(x, 0f)
        vertices[end] = w * x
        vertices[end + 1] = curve(x, 1f)
      }
      drawContext.canvas.nativeCanvas.drawBitmapMesh(ribbon, columns, 1, vertices, 0, null, 0, paint)
      for (i in 0..3) {
        val edge = i * .123f - .17f + sin(t + i) * .14f
        path.rewind()
        path.moveTo(0f, curve(0f, edge))
        for (j in 1..columns) {
          val x = j.toFloat() / columns
          path.lineTo(x * w, curve(x, edge))
        }
        drawPath(path, light, alpha = if (black) .04f else .15f - .017f * i,
          style = androidx.compose.ui.graphics.drawscope.Stroke(unit * .55f))
      }
      if (!black) for ((i, point) in stars.withIndex()) {
        val x = w * ((point.x + t / 6.2831855f) % 1f)
        val y = center + span * (point.y * 2.5f - 1.15f + .33f * cos(i + t))
        val alpha = (.27f + .22f * sin(i + t * 5)) * (1 - kotlin.math.abs(point.y - .5f) * 1.8f)
        val radius = unit * (.5f + point.x)
        drawCircle(Color.White, radius, Offset(x, y), alpha)
      }
    }
  })
}

@Composable
internal fun Emblem(icon: ImageVector, modifier: Modifier, glow: Boolean = false) {
  Box(modifier, contentAlignment = Alignment.Center) {
    if (glow) Spacer(Modifier.fillMaxSize().graphicsLayer { scaleX = 1.55f; scaleY = 1.55f }
      .background(Brush.radialGradient(listOf(Color.White.copy(.31f), Color.Transparent))))
    Icon(icon, null, Modifier.fillMaxSize().offset(y = 2.dp), Color.Black.copy(.35f))
    Icon(icon, null, Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
      .drawWithCache {
        val chrome = Brush.verticalGradient(0f to Color.White, .5f to Color.White, .77f to Color(0xFFC9DAE6), 1f to Color.White)
        onDrawWithContent { drawContent(); drawRect(chrome, blendMode = BlendMode.SrcIn) }
      }, Color.White)
  }
}

@Composable
internal fun Options(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    val sounds = LocalSounds.current
    LaunchedEffect(Unit) { sounds?.open() }
    val open = remember { Animatable(0f) }
    val move = xmbMotion()
    LaunchedEffect(move) { if (move) open.animateTo(1f, tween(210)) else open.snapTo(1f) }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val glass = Brush.horizontalGradient(listOf(Color(0xF7364250), Color(0xFA1A2330), Color(0xFA0B101F)))
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.End) {
      val label = stringResource(R.string.properties_close)
      Spacer(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = close))
      Column(Modifier.widthIn(max = 368.dp).fillMaxWidth(.83f).fillMaxHeight().graphicsLayer {
        translationX = (if (rtl) -1 else 1) * (1f - open.value) * size.width
        alpha = open.value
      }.background(glass).border(1.dp, Color.White.copy(.24f)).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(vertical = 18.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.Center, content = content)
    }
  }
}
