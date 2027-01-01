package com.local.filemanager.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.theme.s60Rule
import com.local.filemanager.ui.theme.s60Selection

private val chrome = Brush.verticalGradient(0f to Color.White, .12f to Color(0xff93adca),
  .52f to Color(0xffdceaf9), .57f to Color(0xff607490), 1f to Color(0xffb0e1fc))
private val glass = Brush.verticalGradient(0f to Color(0xff497bc6), .46f to Color(0xff143e80),
  .5f to Color(0xff09235a), 1f to Color(0xff184b95))

internal fun Modifier.s60Player(title: Boolean = false) = s60Rule(title)

internal fun Modifier.s60Control(main: Boolean, lit: Boolean): Modifier {
  val shape = RoundedCornerShape(if (main) 9.dp else 4.dp)
  return padding(if (main) 2.dp else 4.dp).background(chrome, shape).padding(if (main) 2.dp else 1.dp)
    .background(if (lit || main) s60Selection() else glass, shape).border(1.dp, Color(0xff052052), shape)
}

internal fun s60Knob() = Modifier.size(16.dp, 21.dp).background(chrome, RoundedCornerShape(3.dp))
  .border(1.dp, Color(0xff052052), RoundedCornerShape(3.dp)).drawWithCache {
    val unit = 1.dp.toPx()
    onDrawBehind {
      repeat(3) { i ->
        val x = center.x + (i - 1) * 3 * unit
        drawLine(Color(0xff244174), Offset(x, center.y - 4 * unit), Offset(x, center.y + 4 * unit), unit)
      }
    }
  }
