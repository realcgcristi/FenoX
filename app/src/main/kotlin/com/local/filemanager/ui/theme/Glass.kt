package com.local.filemanager.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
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

val LocalGlass = staticCompositionLocalOf { false }
val LocalOpaque = staticCompositionLocalOf { false }

@Composable
fun rememberGlass(): LayerBackdrop? {
  if (!LocalGlass.current || LocalOpaque.current || LocalInspectionMode.current || Build.VERSION.SDK_INT < 31) return null
  return rememberLayerBackdrop()
}

fun Modifier.source(backdrop: LayerBackdrop?): Modifier = if (backdrop != null) layerBackdrop(backdrop) else this

@Composable
fun Modifier.ground(): Modifier = if (LocalGlass.current) background(MaterialTheme.colorScheme.surface) else this

@Composable
private fun Modifier.reflection(dark: Boolean): Modifier {
  var point by remember { mutableStateOf<Offset?>(null) }
  return pointerInput(Unit) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      try {
        point = down.position
        while (true) {
          val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
          if (!change.pressed || change.isConsumed) break
          point = change.position
        }
      } finally {
        point = null
      }
    }
  }.drawWithContent {
    drawContent()
    point?.let {
      val flare = Brush.radialGradient(
        listOf(Color.White.copy(if (dark) 0.17f else 0.32f), Color.White.copy(0f)),
        center = it,
        radius = 72.dp.toPx(),
      )
      drawRect(flare)
    }
  }
}

// repeated items share the screen lighting and avoid a blur pass per row
@Composable
fun Modifier.crystal(
  shape: Shape = RoundedCornerShape(50),
  selected: Boolean = false,
  dark: Boolean = false,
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
  val rim = remember(night) {
    val edge = Color.White.copy(if (night) 0.35f else 0.98f)
    val shade = if (night) Color.White.copy(0.12f) else Color.Black.copy(0.12f)
    Brush.linearGradient(0f to edge, 0.36f to shade, 0.68f to shade, 1f to edge)
  }
  val glaze = remember(night, selected, dark) {
    val tint = if (night) Color(0xFF292929) else Color.White
    val alpha = when {
      selected -> 0.96f
      dark -> 0.90f
      night -> 0.73f
      else -> 0.67f
    }
    Brush.verticalGradient(
      0f to if (night) Color(0xFF424242).copy(alpha) else Color.White.copy(0.92f),
      0.13f to tint.copy(alpha),
      0.80f to tint.copy(alpha * 0.94f),
      1f to if (night) Color(0xFF353535).copy(alpha) else Color.White.copy(0.76f),
    )
  }
  return border(1.dp, rim, shape).clip(shape)
    .background(glaze).reflection(night)
}

@Composable
fun Modifier.glass(
  backdrop: LayerBackdrop?,
  shape: RoundedCornerShape = RoundedCornerShape(50),
): Modifier {
  if (!LocalGlass.current) return this
  val colors = MaterialTheme.colorScheme
  val dark = colors.surface.luminance() < 0.5f
  val tint = if (dark) Color(0xFF282828) else Color.White
  if (backdrop == null) {
    return crystal(shape)
  }
  return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      blur(9.dp.toPx())
      lens(10.dp.toPx(), 15.dp.toPx(), depthEffect = true)
    },
    highlight = { Highlight(width = 1.25.dp, alpha = if (dark) 0.66f else 1f) },
    shadow = { Shadow(radius = 13.dp, color = Color.Black.copy(alpha = if (dark) 0.3f else 0.14f)) },
    onDrawSurface = { drawRect(tint.copy(alpha = if (dark) 0.71f else 0.64f)) },
  ).clip(shape).reflection(dark)
}

@Composable
internal fun Color.panel() = if (LocalGlass.current) Color.Transparent else this

@Composable
internal fun actionColors(tonal: Boolean = false) = if (tonal) {
  ButtonDefaults.filledTonalButtonColors(containerColor = Color.Unspecified.panel())
} else {
  ButtonDefaults.buttonColors(containerColor = Color.Unspecified.panel())
}

@Composable
internal fun Modifier.popup(shape: Shape): Modifier {
  if (!LocalGlass.current) return this
  return background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f), shape).crystal(shape)
}

@Composable
fun ActionButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  content: @Composable RowScope.() -> Unit,
) {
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
  if (LocalGlass.current) {
    val shape = RoundedCornerShape(24.dp)
    DropdownMenu(
      expanded, onDismissRequest, modifier = Modifier.popup(shape),
      shape = shape, containerColor = Color.Transparent,
      content = content,
    )
  } else DropdownMenu(expanded, onDismissRequest, content = content)
}
