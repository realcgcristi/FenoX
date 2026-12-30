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

private const val grid = 15
private const val sample = 4
private const val edge = grid * sample
private val symbols = LruCache<Pair<ImageVector, LayoutDirection>, Path>(192)

private val glyphs = mapOf(
  "Download" to intArrayOf(16, 16, 16, 146, 84, 56, 16, 257, 511),
  "PhotoLibrary" to intArrayOf(511, 257, 321, 261, 267, 341, 417, 257, 511),
  "VideoLibrary" to intArrayOf(511, 257, 289, 305, 313, 305, 289, 257, 511),
  "MusicNote" to intArrayOf(31, 31, 16, 16, 16, 240, 496, 496, 224),
  "Description" to intArrayOf(248, 140, 138, 143, 130, 186, 130, 186, 254),
  "Apps" to intArrayOf(438, 438, 0, 438, 438, 0, 438, 438, 0),
  "Search" to intArrayOf(120, 132, 258, 258, 258, 132, 124, 6, 3),
  "MoreVert" to intArrayOf(56, 56, 0, 56, 56, 0, 56, 56, 0),
  "PhoneAndroid" to intArrayOf(124, 68, 68, 68, 68, 68, 68, 84, 124),
  "Tab" to intArrayOf(504, 264, 270, 266, 266, 266, 506, 2, 254),
  "VerticalSplit" to intArrayOf(511, 273, 273, 273, 273, 273, 273, 273, 511),
  "History" to intArrayOf(60, 66, 145, 401, 473, 5, 129, 66, 60),
  "CreateNewFolder" to intArrayOf(448, 288, 287, 273, 273, 381, 273, 273, 511),
  "FolderSpecial" to intArrayOf(448, 288, 287, 273, 381, 313, 297, 257, 511),
)

private fun glyph(rows: IntArray): Path {
  val step = grid / 11f
  val radius = step * .435f
  return Path().apply {
    for ((y, bits) in rows.withIndex()) for (x in 0..8) if ((bits and (256 shr x)) != 0) {
      val cx = (x + 1.5f) * step
      val cy = (y + 1.5f) * step
      addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
    }
  }
}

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
    if (coverage < 0.17f) continue
    val radius = 0.462f * sqrt((1.88f * coverage).coerceAtMost(1f))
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
    val path = symbols.get(key) ?: run {
      val matrix = glyphs[imageVector.name.substringAfterLast('.')]
      val shape = if (matrix != null) glyph(matrix) else dots(painter, density, direction)
      shape.also { symbols.put(key, it) }
    }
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
