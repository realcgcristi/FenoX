package com.local.filemanager.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private data class Stroke(val left: Int, val right: Int, val line: Int)

@Composable
internal fun Minimap(input: Draft, field: CodeField?, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val title = stringResource(R.string.editor_minimap)
  var visible by remember(input) { mutableStateOf(0..0) }
  var dragging by remember { mutableStateOf<Int?>(null) }
  DisposableEffect(field) {
    field?.observe { visible = it }
    onDispose { field?.observe(null) }
  }
  val strokes by produceState<List<Stroke>>(emptyList(), input) {
    snapshotFlow { input.revision }.collectLatest { revision ->
      if (revision != 0) delay(210)
      val n = minOf(input.count, 540)
      value = buildList {
        for (i in 0 until n) {
          val line = (i.toLong() * input.count / n).toInt()
          val text = input.sample(line)
          var at = 0
          while (at < text.length) {
            if (text[at].isWhitespace()) {
              at++
              continue
            }
            val start = at++
            while (at < text.length && !text[at].isWhitespace()) at++
            add(Stroke(start, at, line))
          }
        }
      }
    }
  }
  Canvas(modifier.width(44.dp).fillMaxHeight().background(colors.surfaceContainer)
    .semantics {
      contentDescription = title
      progressBarRangeInfo = ProgressBarRangeInfo(input.row.toFloat(), 0f..(input.count - 1).coerceAtLeast(1).toFloat())
      setProgress {
        field?.jump(input.start(it.toInt().coerceIn(0, input.count - 1)))
        true
      }
    }.pointerInput(field, input) {
      awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        fun line(y: Float) = (y / size.height.coerceAtLeast(1) * input.count).toInt().coerceIn(0, input.count - 1)
        dragging = line(down.position.y)
        do {
          val event = awaitPointerEvent()
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          dragging = line(change.position.y)
          change.consume()
          if (!change.pressed) {
            field?.jump(input.start(line(change.position.y)))
            break
          }
        } while (true)
        dragging = null
      }
    }) {
    val step = size.height / input.count
    val unit = size.width / 102f
    val height = (step * .65f).coerceIn(1f, 2.dp.toPx())
    val ink = colors.onSurfaceVariant.copy(.6f)
    for (stroke in strokes) {
      drawRect(ink, Offset((3 + stroke.left) * unit, stroke.line * step),
        Size(((stroke.right - stroke.left) * unit).coerceAtLeast(1f), height))
    }
    val start = visible.first * step
    val span = ((visible.last - visible.first + 1) * step).coerceAtLeast(4.dp.toPx())
    drawRect(colors.primary.copy(.23f), Offset(0f, start), Size(size.width, span))
    val cursor = ((dragging ?: input.row) + .5f) * step
    drawLine(colors.primary, Offset(0f, cursor), Offset(size.width, cursor), 2.dp.toPx())
  }
}
