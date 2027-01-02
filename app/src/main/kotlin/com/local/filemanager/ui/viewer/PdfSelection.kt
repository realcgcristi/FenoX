package com.local.filemanager.ui.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.BreakIterator
import kotlin.math.roundToInt

internal class PdfSelection(val page: Int, private val text: String, private val boxes: List<Rect?>) {
  private var start by mutableIntStateOf(0)
  private var end by mutableIntStateOf(text.length)
  val selected get() = text.substring(start, end)

  fun regions(): List<Rect> {
    val lines = mutableListOf<Rect>()
    for (i in start until end) {
      val box = boxes[i] ?: continue
      val last = lines.lastOrNull()
      if (last == null || kotlin.math.abs(last.center.y - box.center.y) > minOf(last.height, box.height) * .35f ||
        box.left > last.right + box.height || box.right < last.left - box.height) {
        if (lines.size == 2048) return emptyList()
        lines.add(box)
      } else lines[lines.lastIndex] = Rect(minOf(last.left, box.left), minOf(last.top, box.top),
        maxOf(last.right, box.right), maxOf(last.bottom, box.bottom))
    }
    return lines
  }

  private fun nearest(point: Offset): Int {
    var best = Float.POSITIVE_INFINITY
    var index = 0
    boxes.forEachIndexed { i, box ->
      if (box == null) return@forEachIndexed
      val dx = point.x - box.center.x
      val dy = point.y - box.center.y
      val distance = dx * dx + dy * dy
      if (distance < best) {
        best = distance
        index = i
      }
    }
    return index
  }

  fun word(point: Offset) {
    val index = nearest(point)
    val words = BreakIterator.getWordInstance().apply { setText(text) }
    start = words.preceding(index + 1).coerceAtLeast(0)
    end = words.following(index).takeIf { it > start } ?: text.length
  }

  fun all() {
    start = 0
    end = text.length
  }

  private fun head(index: Int) = if (index > 0 && text.getOrNull(index)?.isLowSurrogate() == true) index - 1 else index

  fun drag(first: Boolean, point: Offset) {
    val i = head(nearest(point))
    if (first) start = minOf(i, head(end - 1))
    else end = (i.coerceAtLeast(start) + Character.charCount(text.codePointAt(i.coerceAtLeast(start)))).coerceAtMost(text.length)
  }

  fun handle(first: Boolean): Offset? {
    if (first) {
      for (i in start until end) boxes[i]?.let { return it.bottomLeft }
    } else {
      for (i in end - 1 downTo start) boxes[i]?.let { return it.bottomRight }
    }
    return null
  }

  fun draw(scope: DrawScope, left: Float, width: Float) = with(scope) {
    for (i in start until end) {
      val box = boxes[i] ?: continue
      drawRect(Color(0x663887E9), Offset(left + box.left * width, box.top * size.height),
        androidx.compose.ui.geometry.Size(box.width * width, box.height * size.height))
    }
  }
}

internal fun Modifier.pdfGestures(reader: Reader, index: Int, label: String) = semantics {
  onLongClick(label) {
    reader.request = PdfRequest(index, PdfTool.Select)
    true
  }
}.pointerInput(reader, index) {
  fun point(offset: Offset): Offset {
    val width = size.width * reader.scale
    val left = (size.width - width) / 2f + reader.x
    return Offset((offset.x - left) / width, offset.y / size.height)
  }
  detectTapGestures(
    onTap = { at ->
      if (reader.selection != null) reader.selection = null
      else reader.request = PdfRequest(index, PdfTool.Open, point(at))
    },
    onLongPress = { reader.request = PdfRequest(index, PdfTool.Select, point(it)) },
    onDoubleTap = { at ->
      val item = reader.list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
      val shift = if (reader.count == 1) ((item?.size ?: 0) - size.height) / 2 else 0
      reader.toggleZoom(at + Offset(0f, ((item?.offset ?: 0) + shift).toFloat()))
    },
  )
}

@Composable
internal fun Handles(selection: PdfSelection, reader: Reader, height: Float) {
  val width = reader.viewport.width * reader.scale
  val left = (reader.viewport.width - width) / 2f + reader.x
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopStart) {
      for (first in listOf(true, false)) {
        val anchor = selection.handle(first) ?: continue
        Canvas(Modifier.offset {
          IntOffset((left + anchor.x * width).roundToInt() - 24.dp.roundToPx(),
            (anchor.y * height).roundToInt() - 16.dp.roundToPx())
        }.size(48.dp).pointerInput(selection, first, width, height) {
          var position = Offset.Zero
          detectDragGestures(onDragStart = { position = selection.handle(first) ?: Offset.Zero }) { change, delta ->
            change.consume()
            position += Offset(delta.x / width, delta.y / height)
            selection.drag(first, position)
          }
        }) {
          val start = center - Offset(0f, 10.dp.toPx())
          drawLine(Color(0xFF155CB4), start, center, strokeWidth = 2.dp.toPx())
          drawCircle(Color(0xFF155CB4), 7.dp.toPx(), center)
        }
      }
    }
  }
}
