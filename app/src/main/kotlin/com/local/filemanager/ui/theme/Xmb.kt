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
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import com.local.filemanager.R
import kotlin.math.cos
import kotlin.math.roundToInt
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
  val surface = MaterialTheme.colorScheme.surface
  val black = surface == Color.Black
  val night = surface.luminance() < .008f
  val move = moving && xmbMotion() && !black
  val index = LocalWave.current
  val target = if (index == 0) Color(0xFF1742BE) else waves[index]
  val tone = animateColorAsState(target, if (move) tween(450) else snap())
  val clock = remember { mutableFloatStateOf(0f) }
  LaunchedEffect(move) {
    if (!move) return@LaunchedEffect
    val phase = clock.floatValue
    val start = withFrameNanos { it }
    while (true) withFrameNanos { now ->
      clock.floatValue = phase + (now - start) % 72000000000L * (6.2831855f / 72000000000L)
    }
  }
  val window = androidx.activity.compose.LocalActivity.current?.window
  if (move && window != null && android.os.Build.VERSION.SDK_INT < 35) {
    DisposableEffect(window) {
      val display = window.decorView.display
      val mode = display?.mode
      val rate = display?.supportedModes?.filter {
        mode != null && it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight && it.refreshRate <= 121f
      }?.maxOfOrNull { it.refreshRate } ?: 0f
      val previous = window.attributes.preferredRefreshRate
      if (rate > 60.5f) window.attributes = window.attributes.apply { preferredRefreshRate = rate }
      onDispose {
        if (rate > 60.5f) window.attributes = window.attributes.apply { preferredRefreshRate = previous }
      }
    }
  }
  val silk = remember {
    val shades = IntArray(512) { i ->
      val x = i / 511f
      val edge = minOf(x, 1f - x)
      val light = .10f + .33f * (1f - edge * 5).coerceAtLeast(0f) + .42f * (1f - edge * 22).coerceAtLeast(0f)
      Color.White.copy(light * (edge * 95).coerceAtMost(1f)).toArgb()
    }
    Bitmap.createBitmap(shades, 1, shades.size, Bitmap.Config.ARGB_8888)
  }
  val coverage = 4.2f
  val speed = if (move) Modifier.preferredFrameRate(FrameRateCategory.High) else Modifier
  Spacer(Modifier.fillMaxSize().drawWithCache {
    val tint = tone.value
    val top = lerp(tint, Color(0xFF000218), if (night) .89f else .69f)
    val horizon = lerp(tint, Color(0xFF010829), if (night) .63f else .46f)
    val floor = lerp(tint, Color(0xFF7979AD), .30f)
    val sky = Brush.verticalGradient(0f to top, .55f to horizon, 1f to lerp(floor, Color.Black, if (night) .39f else .12f))
    val scale = if (move && tint == target) (512f / size.maxDimension).coerceAtMost(1f) else 1f
    val glow = Brush.radialGradient(listOf(lerp(tint, Color.White, .35f).copy(.28f), Color.Transparent),
      Offset(0f, size.height * .6f * scale), size.minDimension * .73f * scale)
    val background = if (scale < 1f) {
      val bitmap = ImageBitmap((size.width * scale).roundToInt().coerceAtLeast(1), (size.height * scale).roundToInt().coerceAtLeast(1))
      CanvasDrawScope().draw(this, layoutDirection, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
        drawRect(sky)
        drawRect(glow)
      }
      bitmap
    } else null
    onDrawBehind {
      if (black) drawRect(Color.Black)
      else if (background != null) drawImage(background, dstSize = size.toIntSize())
      else {
        drawRect(sky)
        drawRect(glow)
      }
    }
  }.layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    // keep the animated layer inside the full sweep of the ribbons and particles
    val height = (minOf(h * .175f, w * .31f) * coverage).roundToInt()
    val band = measurable.measure(Constraints.fixed(w, height))
    layout(w, h) { band.place(0, (h * .53f - height * .5f).roundToInt()) }
  }.graphicsLayer().then(speed).drawWithCache {
    val w = size.width
    val center = size.height * .5f
    val span = size.height / coverage
    val unit = minOf(w, span / .175f) / 400
    val columns = 36
    val vertices = FloatArray(4 * (columns + 1))
    val track = FloatArray(columns + 1)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val spark = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      color = android.graphics.Color.WHITE
      strokeCap = android.graphics.Paint.Cap.ROUND
    }
    val random = Random(31)
    val seeds = FloatArray(3 * 96) { random.nextFloat() }
    val dust = FloatArray(2 * 96)
    onDrawBehind {
      val t = clock.floatValue
      val canvas = drawContext.canvas.nativeCanvas
      for (band in 0..2) {
        val delay = band * .34f
        val left = .65f * sin(3 * t + delay) - .16f
        val crest = .95f * cos(4 * t + delay) + .33f * sin(6 * t - delay)
        val trough = -.91f * cos(3 * t - delay) + .34f * sin(5 * t + delay)
        val right = .70f * sin(3 * t + 2.8f - delay)
        val twist = cos(4 * t + 1.8f * band)
        val width = .39f - band * .115f
        for (i in 0..columns) {
          val x = i.toFloat() / columns
          val y = 1f - x
          val height = y * y * (left * y + 3 * crest * x) + x * x * (3 * trough * y + right * x)
          val mid = center + span * height
          val edge = span * width * (.82f + .55f * twist * (1 - 2 * x) + .37f * y * y)
          val bottom = 2 * (i + columns + 1)
          vertices[2 * i] = w * x
          vertices[2 * i + 1] = mid - edge
          vertices[bottom] = w * x
          vertices[bottom + 1] = mid + edge
          if (band == 0) track[i] = mid
        }
        paint.alpha = if (black) 12 else 84 + band * 6
        canvas.drawBitmapMesh(silk, columns, 1, vertices, 0, null, 0, paint)
      }
      if (!black) for (group in 0..2) {
        val drift = t * (group + 1) / 6.2831855f
        val lift = .26f * sin(5 * t + group)
        for (i in group * 32 until group * 32 + 32) {
          val f = (seeds[i] + drift) % 1f
          val x = f * f
          val j = (x * columns).toInt().coerceAtMost(columns - 1)
          val line = track[j] + (track[j + 1] - track[j]) * (x * columns - j)
          val spread = seeds[i + 192] * seeds[i + 192] * 2.6f
          dust[2 * i] = x * w
          dust[2 * i + 1] = line + span * ((seeds[i + 96] - .5f) * (.44f + spread) + lift * (1 - x))
        }
        spark.strokeWidth = unit * (1.2f + group * 1.1f)
        spark.alpha = (103 - group * 30 + 26 * sin(9 * t + group * 2)).toInt()
        canvas.drawPoints(dust, group * 64, 64, spark)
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
internal fun Options(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = SidePanel(close, true, content)

@Composable
internal fun SidePanel(close: () -> Unit, scrollable: Boolean, content: @Composable ColumnScope.() -> Unit) {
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
        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(vertical = 18.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.Center, content = content)
    }
  }
}
