package com.local.filemanager.ui.theme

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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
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
    background = Color.Transparent, onBackground = Color.White, surface = surface, onSurface = Color.White,
    onSurfaceVariant = Color(0xFFE0E7F4), surfaceVariant = panel, surfaceTint = Color.Transparent,
    surfaceContainerLowest = panel, surfaceContainerLow = panel, surfaceContainer = panel.copy(.76f),
    surfaceContainerHigh = panel.copy(.93f), surfaceContainerHighest = lerp(panel, Color.White, .16f),
    primaryContainer = lerp(panel, tone, .6f), onPrimaryContainer = Color.White, secondaryContainer = tone.copy(.58f),
    onSecondaryContainer = Color.White, outline = Color(0xFFB7CFDF), outlineVariant = Color(0x36FFFFFF),
  )
}

@Composable
internal fun xmbMotion() =
  LocalMotion.current && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

@Composable
internal fun Wave() {
  val move = xmbMotion()
  val tone = animateColorAsState(waves[LocalWave.current], if (move) tween(450) else snap())
  val surface = MaterialTheme.colorScheme.surface
  val black = surface == Color.Black
  val night = surface.luminance() < .008f
  val clock = if (move && !black) rememberInfiniteTransition().animateFloat(
    0f, 6.2831855f, infiniteRepeatable(tween(42000, easing = LinearEasing)),
  ) else null
  val stars = remember {
    val random = Random(31)
    List(64) { Offset(random.nextFloat(), random.nextFloat()) }
  }
  Spacer(Modifier.fillMaxSize().drawWithCache {
    val w = size.width
    val h = size.height
    val tint = tone.value
    val base = if (black) Color.Black else lerp(tint, Color(0xFF020818), if (night) .90f else .71f)
    val color = if (black) base else lerp(tint, Color(0xFF030814), if (night) .66f else .1f)
    val sky = Brush.verticalGradient(0f to base, .35f to lerp(base, color, .65f), .59f to color, 1f to lerp(base, Color.Black, .45f))
    val glow = Brush.radialGradient(listOf(lerp(tint, Color.White, .4f).copy(.2f), Color.Transparent),
      Offset(w * .77f, h * .43f), w * .85f)
    val path = Path()
    val light = lerp(tint, Color.White, .86f)
    val span = minOf(h * .21f, w * .42f)
    val unit = minOf(w, h) / 400
    onDrawBehind {
      val t = clock?.value ?: .55f
      drawRect(sky)
      if (!black) drawRect(glow)
      val center = h * .445f
      val drift = .41f * sin(t) + .1f * sin(3 * t)
      val fold = .36f * cos(t * 2)
      fun band(edge: Float, begin: Boolean) {
        val l = center + span * (-.68f + drift + .62f * edge)
        val r = center + span * (.24f + fold + edge * .86f)
        val a = center + span * (1.24f + fold - .47f * edge)
        val b = center + span * (-.56f + drift + .92f * edge)
        if (begin) {
          path.moveTo(-2f, l)
          path.cubicTo(.32f * w, a, .65f * w, b, w + 2, r)
        } else {
          path.lineTo(w + 2, r)
          path.cubicTo(.65f * w, b, .32f * w, a, -2f, l)
          path.close()
        }
      }
      for (i in 0 until 29) {
        val e = i / 29f
        path.rewind()
        band(e, true)
        band((i + 1) / 29f, false)
        val strength = .022f + .18f * (1 - e) * (1 - e) + .064f * sin(e * 11f + t) * sin(e * 11f + t)
        drawPath(path, light, if (black) strength * .33f else strength)
      }
      for (i in 0..4) {
        path.rewind()
        band(i * .123f - .17f + sin(t + i) * .14f, true)
        band(i * .123f - .166f + sin(t + i) * .14f, false)
        drawPath(path, light, if (black) .04f else .15f - .017f * i)
      }
      if (!black) for ((i, point) in stars.withIndex()) {
        val x = w * ((point.x + t / 6.2831855f) % 1f)
        val y = center + span * (point.y * 2.5f - 1.15f + .33f * cos(i + t))
        val alpha = (.27f + .22f * sin(i + t * 5)) * (1 - kotlin.math.abs(point.y - .5f) * 1.8f)
        val radius = unit * (.5f + point.x)
        drawCircle(light, radius * 2.2f, Offset(x, y), alpha * .16f)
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

private object Edge : PopupPositionProvider {
  override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
    popupContentSize: IntSize) = IntOffset(if (layoutDirection == LayoutDirection.Ltr) windowSize.width - popupContentSize.width else 0, 0)
}

@Composable
internal fun Options(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  Popup(Edge, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
    val open = remember { Animatable(0f) }
    val move = xmbMotion()
    LaunchedEffect(move) { if (move) open.animateTo(1f, tween(210)) else open.snapTo(1f) }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val glass = Brush.horizontalGradient(listOf(Color(0xF035424E), Color(0xEE121D29), Color(0xF007101F)))
    Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(.83f).fillMaxHeight().graphicsLayer {
      translationX = (if (rtl) -1 else 1) * (1f - open.value) * size.width
      alpha = open.value
    }.background(glass).border(1.dp, Color.White.copy(.24f)).safeDrawingPadding()
      .verticalScroll(rememberScrollState()).padding(vertical = 18.dp, horizontal = 8.dp),
      verticalArrangement = Arrangement.Center, content = content)
  }
}
