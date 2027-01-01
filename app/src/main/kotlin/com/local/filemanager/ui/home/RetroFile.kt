package com.local.filemanager.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.active

@Composable
internal fun retroFile(style: Style, grid: Boolean, selected: Boolean): Modifier {
  val panel = if (grid) Modifier.padding(4.dp) else Modifier
  val item = when (style) {
    Style.Winamp -> panel.background(if (selected) Color(0xff0000bc) else Color.Black)
    Style.Xbox -> {
      val texture = ImageBitmap.imageResource(if (grid) R.drawable.xbox30_dvd_button else R.drawable.xbox30_button)
      val shape = RoundedCornerShape(if (grid) 11.dp else 4.dp)
      panel.padding(horizontal = 4.dp, vertical = 1.dp).clip(shape).background(Color(0xff011402))
        .drawWithCache {
          val bounds = IntSize(size.width.toInt(), size.height.toInt())
          onDrawBehind {
            drawImage(texture, dstSize = bounds, alpha = if (selected) .22f else .51f)
          }
        }.border(1.dp, if (selected) Color(0xffbfee4a) else Color(0x653a7825), shape)
    }
    Style.Ps2 -> panel.background(Brush.horizontalGradient(listOf(
      Color(0xff020526), Color(0xff132452), Color(0xff05092b))))
    else -> panel.background(Brush.horizontalGradient(listOf(
      Color(0xff722100), Color(0xffa4420b), Color(0xff742504))))
  }
  if (selected) return item.background(style.active())
  if (grid || style == Style.Xbox || style == Style.Winamp) return item
  return item.drawWithCache {
    val light = if (style == Style.Walkman) Color(0x42ffb477) else Color(0x382d7fff)
    onDrawBehind {
      drawLine(light, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
      drawLine(Color(0x6a000000), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
  }
}
