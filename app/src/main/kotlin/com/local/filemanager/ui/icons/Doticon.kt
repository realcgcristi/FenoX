package com.local.filemanager.ui.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode

// doticons 16, one bit per dot
internal enum class Doticon(val rows: IntArray) {
  Download(intArrayOf(2016, 8184, 16380, 32766, 32766, 65151, 65151, 65151, 63519, 64575, 65151, 32766, 32766, 16380, 8184, 2016)),
  Images(intArrayOf(0, 2016, 4080, 32766, 65535, 64575, 64479, 63471, 63471, 63471, 63471, 64479, 64575, 65535, 32766, 0)),
  Video(intArrayOf(2016, 8184, 16380, 32766, 32766, 65535, 64767, 64575, 64575, 64767, 65535, 32766, 32766, 16380, 8184, 2016)),
  Audio(intArrayOf(768, 768, 780, 6924, 7020, 7020, 39789, 39789, 39789, 39789, 7020, 7020, 6924, 780, 768, 768)),
  Document(intArrayOf(8096, 16304, 16312, 16316, 16256, 16380, 16380, 16380, 16380, 16380, 16380, 16380, 16380, 16380, 16380, 8184)),
  Apps(intArrayOf(0, 0, 0, 4104, 4104, 4080, 8184, 16380, 29646, 29646, 65535, 65535, 0, 0, 0, 0)),
  Folder(intArrayOf(0, 0, 32640, 65472, 65532, 65534, 65535, 65535, 65535, 65535, 65535, 65535, 65535, 32766, 0, 0)),
}

@Composable
internal fun Glyph(symbol: Doticon, modifier: Modifier, ink: Color = LocalContentColor.current) {
  Box(modifier.drawWithCache {
    val step = size.minDimension / 16
    val origin = Offset((size.width - step * 15) / 2, (size.height - step * 15) / 2)
    val points = buildList {
      symbol.rows.forEachIndexed { y, row ->
        for (x in 0..15) if (row and (32768 shr x) != 0) add(origin + Offset(x * step, y * step))
      }
    }
    onDrawBehind {
      drawPoints(points, PointMode.Points, ink, step * .78f, androidx.compose.ui.graphics.StrokeCap.Round)
    }
  })
}
