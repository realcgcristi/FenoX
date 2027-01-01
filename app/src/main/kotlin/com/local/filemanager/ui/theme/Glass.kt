package com.local.filemanager.ui.theme

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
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
fun Modifier.ground(): Modifier {
  if (!LocalGlass.current) return this
  val surface = MaterialTheme.colorScheme.surface
  if (LocalOpaque.current || surface == Color.Black) return background(surface)
  val light = remember(surface) {
    val night = surface.luminance() < 0.5f
    Brush.linearGradient(
      0f to if (night) Color(0xFF25282D) else Color(0xFFF3F5F7),
      0.56f to surface,
      1f to if (night) Color(0xFF171A1D) else Color(0xFFD3D8DE),
    )
  }
  return background(light)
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

private fun Modifier.press(light: Reflection?, mask: Shape? = null): Modifier {
  if (light == null) return if (mask == null) this else clip(mask)
  return graphicsLayer {
    if (mask != null) {
      shape = mask
      clip = true
    }
    val point = light.point
    if (point != null && size.minDimension > 0f && size.minDimension < 100.dp.toPx()) {
      transformOrigin = TransformOrigin(
        (point.x / size.width).coerceIn(0.25f, 0.75f),
        (point.y / size.height).coerceIn(0.25f, 0.75f),
      )
      scaleX = 1f - light.intensity.value * minOf(0.035f, 3.dp.toPx() / size.maxDimension)
      scaleY = scaleX
    } else {
      scaleX = 1f
      scaleY = 1f
    }
  }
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
    val rim = Stroke(3.dp.toPx())
    val radius = (size.minDimension * 1.15f).coerceIn(48.dp.toPx(), 112.dp.toPx())
    val glow = Brush.radialGradient(
      0f to Color.White.copy(if (dark) 0.13f else 0.6f),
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

// repeated items share the screen lighting and avoid a blur pass per row
@Composable
fun Modifier.crystal(
  shape: Shape = RoundedCornerShape(50),
  selected: Boolean = false,
  dark: Boolean = false,
  interactive: Boolean = true,
): Modifier {
  if (!LocalGlass.current) return this
  val colors = MaterialTheme.colorScheme
  val night = dark || ((colors.surface.luminance() < 0.5f) != selected)
  if (LocalOpaque.current) {
    val fill = when {
      dark -> Color(0xFF202020)
      selected -> colors.primary
      else -> colors.surfaceContainer
    }
    return background(fill, shape).border(1.dp, colors.outlineVariant, shape).clip(shape)
  }
  val light = reflection(interactive)
  val tint = when {
    selected && !dark -> colors.primary
    dark -> Color(0xFF17181B).copy(0.92f)
    night -> Color(0xFF383B40).copy(0.56f)
    else -> Color.White.copy(0.42f)
  }
  return press(light, shape).drawWithCache {
    if (size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
    val outline = shape.createOutline(size, layoutDirection, this)
    val width = Stroke(1.5.dp.toPx())
    val edge = minOf(0.22f, 7.dp.toPx() / size.height)
    val surface = Brush.verticalGradient(
      0f to if (night) Color(0xFF777B81).copy(0.64f) else Color.White,
      edge to tint,
      1f - edge to tint,
      1f to if (night) Color(0xFF52555B).copy(0.56f) else Color.White.copy(0.9f),
    )
    val shine = Color.White.copy(if (night) 0.58f else 1f)
    val shade = Color.Black.copy(if (night) 0.18f else 0.12f)
    val rim = Brush.linearGradient(
      0f to shine, 0.18f to shine.copy(shine.alpha * 0.38f), 0.42f to shade,
      0.64f to shade, 0.91f to shine.copy(shine.alpha * 0.8f), 1f to shade,
      end = Offset(size.width * 0.87f, size.height * 1.15f),
    )
    onDrawWithContent {
      drawRect(surface)
      drawContent()
      drawOutline(outline, rim, style = width)
    }
  }.reflection(shape, night, light)
}

@Composable
fun Modifier.glass(
  backdrop: LayerBackdrop?,
  shape: RoundedCornerShape = RoundedCornerShape(50),
): Modifier {
  if (!LocalGlass.current) return this
  val surface = MaterialTheme.colorScheme.surface
  if (LocalOpaque.current) return crystal(shape)
  if (backdrop == null) return background(surface, shape).crystal(shape)
  val dark = surface.luminance() < 0.5f
  val tint = if (dark) Color(0xFF111317) else Color.White
  val light = reflection()
  return press(light).drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      if (size.isSpecified && size.minDimension > 0f) {
        val edge = minOf(size.minDimension * 0.35f, 20.dp.toPx())
        blur(if (size.width > size.height * 3f) minOf(edge * 0.4f, 7.dp.toPx()) else minOf(edge * 0.33f, 5.dp.toPx()))
        lens(edge, edge * (1.1f + 0.4f * (light?.intensity?.value ?: 0f)), depthEffect = true)
      }
    },
    highlight = {
      Highlight(width = 1.dp + 0.5.dp * (light?.intensity?.value ?: 0f), alpha = if (dark) 0.86f else 1f)
    },
    shadow = { Shadow(radius = 12.dp, color = Color.Black.copy(alpha = if (dark) 0.45f else 0.16f)) },
  ).clip(shape).drawWithCache {
    if (size.minDimension <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
    val body = tint.copy(if (dark) 0.74f else 0.66f)
    val edge = minOf(0.22f, 12.dp.toPx() / size.height)
    val frost = Brush.verticalGradient(
      0f to tint.copy(0.16f), edge to body, 1f - edge to body, 1f to tint.copy(0.18f),
    )
    val shine = Brush.linearGradient(
      0f to Color.White.copy(if (dark) 0.22f else 0.5f),
      0.38f to Color.White.copy(0f),
      0.69f to Color.White.copy(0f),
      1f to Color.White.copy(if (dark) 0.14f else 0.36f),
    )
    onDrawWithContent {
      drawRect(frost, alpha = 1f - 0.08f * (light?.intensity?.value ?: 0f))
      drawRect(shine)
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
  return background(MaterialTheme.colorScheme.surface, shape).crystal(shape, interactive = false)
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
