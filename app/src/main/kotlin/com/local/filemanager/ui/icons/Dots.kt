package com.local.filemanager.ui.icons

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.theme.LocalDots
import kotlin.math.sqrt

private const val grid = 17
private const val sample = 4
private const val edge = grid * sample
private val symbols = LruCache<Pair<ImageVector, LayoutDirection>, Path>(192)

private fun dots(painter: Painter, density: Density, direction: LayoutDirection): Path {
  val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap.asImageBitmap())
  val pixels = IntArray(edge * edge)
  try {
    CanvasDrawScope().draw(density, direction, canvas, Size(edge.toFloat(), edge.toFloat())) {
      with(painter) { draw(size) }
    }
    bitmap.getPixels(pixels, 0, edge, 0, 0, edge, edge)
  } finally {
    bitmap.recycle()
  }
  val path = Path()
  for (y in 0 until grid) for (x in 0 until grid) {
    var alpha = 0
    for (row in 0 until sample) {
      val start = (y * sample + row) * edge + x * sample
      for (i in start until start + sample) alpha += pixels[i] ushr 24
    }
    val coverage = alpha / (sample * sample * 255f)
    if (coverage < 0.21f) continue
    val radius = 0.42f * sqrt((1.45f * coverage).coerceAtMost(1f))
    path.addOval(Rect(x + .5f - radius, y + .5f - radius, x + .5f + radius, y + .5f + radius))
  }
  return path
}

@Composable
internal fun Icon(
  imageVector: ImageVector,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  tint: Color = LocalContentColor.current,
) {
  if (!LocalDots.current) {
    MaterialIcon(imageVector, contentDescription, modifier, tint)
    return
  }
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val painter = rememberVectorPainter(imageVector)
  val icon = remember(imageVector, density, direction) {
    val key = imageVector to direction
    val path = symbols.get(key) ?: dots(painter, density, direction).also { symbols.put(key, it) }
    object : Painter() {
      override val intrinsicSize = with(density) { Size(24.dp.toPx(), 24.dp.toPx()) }
      override fun DrawScope.onDraw() {
        scale(size.width / grid, size.height / grid, androidx.compose.ui.geometry.Offset.Zero) {
          drawPath(path, Color.Black)
        }
      }
    }
  }
  MaterialIcon(icon, contentDescription, modifier, tint)
}
