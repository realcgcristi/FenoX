package com.local.filemanager.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import com.local.filemanager.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

val LocalGlass = staticCompositionLocalOf { false }
val LocalOpaque = staticCompositionLocalOf { false }
internal val LocalGlassMotion = staticCompositionLocalOf { true }

@Composable
fun rememberGlass(): LayerBackdrop? {
  if (!LocalGlass.current || LocalOpaque.current || LocalInspectionMode.current || Build.VERSION.SDK_INT < 31) return null
  return rememberLayerBackdrop()
}

fun Modifier.source(backdrop: LayerBackdrop?): Modifier = if (backdrop != null) layerBackdrop(backdrop) else this

@Composable
fun Modifier.ground(): Modifier = if (LocalGlass.current) background(MaterialTheme.colorScheme.surface) else this

internal fun Modifier.collapse(scroll: ScrollState): Modifier = clearAndSetSemantics {}.graphicsLayer {
  alpha = ((scroll.value - 25.sp.toPx()) / 20.sp.toPx()).coerceIn(0f, 1f)
}

@Composable
internal fun Modifier.veil(backdrop: LayerBackdrop?): Modifier {
  val surface = MaterialTheme.colorScheme.surface
  val bar = pointerInput(Unit) {}
  if (backdrop == null) return bar.background(surface)
  return bar.background(remember(surface) {
    Brush.verticalGradient(
      0f to surface,
      0.55f to surface.copy(0.94f),
      0.78f to surface.copy(0.8f),
      1f to surface.copy(0f),
    )
  })
}

private class Reflection {
  var point by mutableStateOf<Offset?>(null)
  val intensity = Animatable(0f)
}

@Composable
private fun reflection(enabled: Boolean = true) =
  if (enabled && LocalGlassMotion.current && LocalMotion.current) remember { Reflection() } else null

private fun GraphicsLayerScope.press(light: Reflection?) {
  val point = light?.point ?: return
  if (!size.isSpecified || size.minDimension <= 0f || size.minDimension >= 100.dp.toPx()) return
  transformOrigin = TransformOrigin(
    (point.x / size.width).coerceIn(0.25f, 0.75f),
    (point.y / size.height).coerceIn(0.25f, 0.75f),
  )
  scaleX = 1f + light.intensity.value * minOf(0.055f, 4.dp.toPx() / size.maxDimension)
  scaleY = scaleX
}

private fun Modifier.reflection(shape: Shape, dark: Boolean, light: Reflection?): Modifier {
  if (light == null) return this
  return pointerInput(light) {
    coroutineScope {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        light.point = down.position
        launch { light.intensity.animateTo(1f, spring(1f, 2200f)) }
        try {
          while (true) {
            val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || (change.previousPressed && change.isConsumed) || change.position.x !in 0f..size.width.toFloat() ||
              change.position.y !in 0f..size.height.toFloat()) break
            light.point = change.position
          }
        } finally {
          launch {
            light.intensity.animateTo(0f, spring(0.72f, 490f))
            light.point = null
          }
        }
      }
    }
  }.drawWithCache {
    val point = light.point
    if (point == null) return@drawWithCache onDrawWithContent { drawContent() }
    val outline = shape.createOutline(size, layoutDirection, this)
    val rim = Stroke(1.5.dp.toPx())
    val radius = (size.minDimension * 1.15f).coerceIn(48.dp.toPx(), 112.dp.toPx())
    val glow = Brush.radialGradient(
      0f to Color.White.copy(if (dark) 0.16f else 0.42f),
      0.55f to Color.White.copy(0f),
      0.8f to Color.Black.copy(if (dark) 0.06f else 0.09f),
      1f to Color.Black.copy(0f),
      center = point, radius = radius,
    )
    val glint = Brush.radialGradient(
      listOf(Color.White, Color.White.copy(0f)), center = point, radius = radius * 1.3f,
    )
    val opposite = Brush.radialGradient(
      listOf(Color.White.copy(0.58f), Color.Transparent),
      center = Offset(size.width - point.x, size.height - point.y), radius = radius,
    )
    onDrawWithContent {
      val strength = light.intensity.value.coerceIn(0f, 1f)
      drawRect(glow, alpha = strength)
      drawOutline(outline, opposite, alpha = strength, style = rim)
      drawOutline(outline, glint, alpha = strength * 0.85f, style = rim)
      drawContent()
    }
  }
}

// repeated items never sample the backdrop
@Composable
fun Modifier.crystal(
  shape: Shape = RoundedCornerShape(50),
  selected: Boolean = false,
  dark: Boolean = false,
  interactive: Boolean = true,
): Modifier {
  if (!LocalGlass.current) return this
  val colors = MaterialTheme.colorScheme
  val fill = when {
    dark -> Color(0xFF1C1C1E).copy(if (LocalOpaque.current) 1f else .84f)
    selected -> colors.primary
    else -> colors.surfaceContainer
  }
  val light = reflection(interactive && !LocalOpaque.current)
  if (light == null) return clip(shape).background(fill)
  return graphicsLayer {
    this.shape = shape
    clip = true
    press(light)
  }.background(fill).reflection(shape, fill.luminance() < .5f, light)
}

@Composable
fun Modifier.glass(
  backdrop: LayerBackdrop?,
  shape: RoundedCornerShape = RoundedCornerShape(50),
): Modifier {
  if (!LocalGlass.current) return this
  if (LocalOpaque.current || backdrop == null) return shadow(3.dp, shape, clip = false).crystal(shape)
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val tint = if (dark) Color(0xFF141418) else Color.White
  val light = reflection()
  return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    layerBlock = if (light == null) null else ({ press(light) }),
    effects = {
      if (size.isSpecified && size.minDimension > 0f) {
        val edge = minOf(size.minDimension * .3f, 18.dp.toPx())
        vibrancy()
        blur(minOf(edge * .52f, 9.dp.toPx()))
        lens(edge, edge * (1.05f + .38f * (light?.intensity?.value ?: 0f)), depthEffect = true)
      }
    },
    highlight = {
      val pressure = light?.intensity?.value ?: 0f
      Highlight(
        width = .7.dp + .35.dp * pressure, alpha = if (dark) .76f else .94f,
        style = HighlightStyle.Default(angle = 48f + 36f * pressure, falloff = 1.8f),
      )
    },
    shadow = { Shadow(radius = 10.dp, color = Color.Black.copy(if (dark) .32f else .13f)) },
  ).drawWithCache {
    if (size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
    val body = tint.copy(if (dark) .68f else .52f)
    val edge = minOf(.2f, 10.dp.toPx() / size.height)
    val frost = Brush.verticalGradient(
      0f to tint.copy(.14f), edge to body, 1f - edge to body, 1f to tint.copy(.17f),
    )
    onDrawWithContent {
      drawRect(frost, alpha = 1f - .06f * (light?.intensity?.value ?: 0f))
      drawContent()
    }
  }.reflection(shape, dark, light)
}

@Composable
internal fun Color.panel(): Color {
  if (LocalGlass.current) return Color.Transparent
  if (!LocalAero.current) return this
  val colors = MaterialTheme.colorScheme
  return when (this) {
    colors.surface, colors.surfaceContainer, colors.surfaceContainerHigh, colors.surfaceContainerHighest ->
      copy(LocalWindowAlpha.current)
    else -> this
  }
}

@Composable
internal fun actionColors(tonal: Boolean = false) = if (tonal) {
  ButtonDefaults.filledTonalButtonColors(containerColor = Color.Unspecified.panel())
} else {
  ButtonDefaults.buttonColors(containerColor = Color.Unspecified.panel())
}

@Composable
internal fun Modifier.popup(shape: Shape): Modifier {
  if (!LocalGlass.current) return this
  val fill = MaterialTheme.colorScheme.surfaceContainer
  if (LocalOpaque.current) return clip(shape).background(fill)
  val dark = fill.luminance() < .5f
  val rim = Brush.linearGradient(listOf(Color.White.copy(if (dark) .32f else .92f),
    Color.White.copy(.06f), Color.Black.copy(.09f), Color.White.copy(if (dark) .2f else .75f)))
  return composed {
    val root = LocalView.current.rootView
    var blurred by remember(root) { mutableStateOf(false) }
    if (Build.VERSION.SDK_INT >= 31) DisposableEffect(root) {
      val wm = root.context.getSystemService(WindowManager::class.java)
      val params = root.layoutParams as? WindowManager.LayoutParams
      val popup = params != null && params.type in WindowManager.LayoutParams.FIRST_SUB_WINDOW..WindowManager.LayoutParams.LAST_SUB_WINDOW
      val callback = java.util.function.Consumer<Boolean> { active ->
        if (params != null && popup && root.isAttachedToWindow) {
          blurred = active && runCatching {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.setBlurBehindRadius((18 * root.resources.displayMetrics.density).toInt())
            wm.updateViewLayout(root, params)
          }.isSuccess
        }
      }
      if (popup) wm.addCrossWindowBlurEnabledListener(callback)
      onDispose { if (popup) wm.removeCrossWindowBlurEnabledListener(callback) }
    }
    clip(shape).background(if (blurred) fill.copy(.82f) else fill).border(1.dp, rim, shape)
  }
}

@Composable
fun ActionButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  content: @Composable RowScope.() -> Unit,
) {
  if (LocalAqua.current) {
    AquaButton(onClick, modifier, enabled, content = content)
    return
  }
  if (LocalXmb.current) {
    androidx.compose.material3.TextButton(onClick, modifier, enabled) {
      Symbol(R.drawable.xmb_glyph_cross, Modifier.padding(end = 5.dp).size(20.dp))
      content()
    }
    return
  }
  if (LocalAero.current) {
    AeroButton(onClick, modifier, enabled, content)
    return
  }
  if (LocalMetro.current) {
    val ink = MaterialTheme.colorScheme.onSurface
    Button(
      onClick, modifier, enabled, shape = androidx.compose.ui.graphics.RectangleShape,
      colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = ink),
      border = androidx.compose.foundation.BorderStroke(2.5.dp, ink.copy(alpha = if (enabled) 1f else .38f)),
      content = content,
    )
    return
  }
  Button(
    onClick, modifier.crystal(selected = enabled), enabled,
    colors = actionColors(),
    content = content,
  )
}

@Composable
fun ActionMenu(
  expanded: Boolean,
  onDismissRequest: () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
) {
  if (LocalAqua.current) {
    AquaMenu(expanded, onDismissRequest, content)
  } else if (LocalGlass.current) {
    val shape = RoundedCornerShape(24.dp)
    DropdownMenu(
      expanded, onDismissRequest, modifier = Modifier.popup(shape),
      shape = shape, containerColor = Color.Transparent,
      content = content,
    )
  } else if (LocalXmb.current) {
    if (expanded) Options(onDismissRequest, content)
  } else if (LocalAero.current) {
    AeroMenu(expanded, onDismissRequest, content)
  } else if (LocalMetro.current) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
      expanded, onDismissRequest, modifier = Modifier.heightIn(max = 480.dp),
      shape = MaterialTheme.shapes.large, containerColor = colors.surfaceContainerHigh,
      border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
      content = content,
    )
  } else DropdownMenu(expanded, onDismissRequest, content = content)
}
