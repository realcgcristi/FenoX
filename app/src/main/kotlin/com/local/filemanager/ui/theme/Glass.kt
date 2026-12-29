package com.local.filemanager.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
fun Modifier.glass(
  backdrop: LayerBackdrop?,
  shape: RoundedCornerShape = RoundedCornerShape(50),
): Modifier {
  if (!LocalGlass.current) return this
  val colors = MaterialTheme.colorScheme
  val dark = colors.surface.luminance() < 0.5f
  val tint = if (dark) Color(0xFF28282A) else Color.White
  if (backdrop == null) {
    return shadow(5.dp, shape).background(tint, shape).border(1.dp, colors.outlineVariant, shape).clip(shape)
  }
  return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      blur(9.dp.toPx())
      lens(10.dp.toPx(), 15.dp.toPx(), depthEffect = true)
    },
    highlight = { Highlight(width = 1.dp, alpha = if (dark) 0.48f else 0.9f) },
    shadow = { Shadow(radius = 13.dp, color = Color.Black.copy(alpha = if (dark) 0.3f else 0.14f)) },
    onDrawSurface = { drawRect(tint.copy(alpha = if (dark) 0.76f else 0.74f)) },
  ).clip(shape)
}
