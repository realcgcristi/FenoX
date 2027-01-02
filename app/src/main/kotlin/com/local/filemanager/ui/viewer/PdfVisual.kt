package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal const val visualEdge = 1280
private const val tile = 24

private class VisualFrame(a: ImageBitmap, b: ImageBitmap, val x: Int, val y: Int) {
  val left = IntOffset(maxOf(0, -x), maxOf(0, -y))
  val right = IntOffset(maxOf(0, x), maxOf(0, y))
  val width = maxOf(a.width + left.x, b.width + right.x)
  val height = maxOf(a.height + left.y, b.height + right.y)
  val center = Offset(width / 2f, height / 2f)
  val first = a.asAndroidBitmap()
  val second = b.asAndroidBitmap()
}

private fun Bitmap.strip(pixels: IntArray, offset: IntOffset, width: Int, y: Int) {
  pixels.fill(android.graphics.Color.TRANSPARENT)
  val row = maxOf(y, offset.y)
  val count = minOf(y + tile, offset.y + height) - row
  if (count > 0) getPixels(pixels, (row - y) * width + offset.x, width, 0, row - offset.y, this.width, count)
}

private fun differs(a: Int, b: Int, exact: Boolean): Boolean {
  if (a == b) return false
  return exact || abs((a and 255) - (b and 255)) > 28 ||
    abs(((a shr 8) and 255) - ((b shr 8) and 255)) > 28 ||
    abs(((a shr 16) and 255) - ((b shr 16) and 255)) > 28
}

private suspend fun VisualFrame.changes(exact: Boolean): List<Rect> = withContext(Dispatchers.Default) {
  val columns = (width + tile - 1) / tile
  val rows = (height + tile - 1) / tile
  val cells = BooleanArray(rows * columns)
  val a = IntArray(width * tile)
  val b = IntArray(width * tile)
  for (row in 0 until rows) {
    ensureActive()
    val y = row * tile
    first.strip(a, left, width, y)
    second.strip(b, right, width, y)
    for (column in 0 until columns) {
      val x = column * tile
      var count = 0
      scan@ for (dy in 0 until minOf(tile, height - y)) {
        for (dx in x until minOf(x + tile, width)) {
          val i = dy * width + dx
          if (differs(a[i], b[i], exact) && (exact || ++count >= 3)) {
            cells[row * columns + column] = true
            break@scan
          }
        }
      }
    }
  }
  val result = mutableListOf<Rect>()
  val pending = ArrayDeque<Int>()
  for (index in cells.indices) {
    if (!cells[index]) continue
    var x0 = width
    var y0 = height
    var x1 = 0
    var y1 = 0
    cells[index] = false
    pending.addLast(index)
    while (pending.isNotEmpty()) {
      val current = pending.removeFirst()
      val x = current % columns
      val y = current / columns
      x0 = minOf(x0, x * tile)
      y0 = minOf(y0, y * tile)
      x1 = maxOf(x1, (x + 1) * tile)
      y1 = maxOf(y1, (y + 1) * tile)
      for (j in maxOf(0, y - 1)..minOf(rows - 1, y + 1)) {
        for (i in maxOf(0, x - 1)..minOf(columns - 1, x + 1)) {
          val next = j * columns + i
          if (cells[next]) {
            cells[next] = false
            pending.addLast(next)
          }
        }
      }
    }
    result.add(Rect(x0.toFloat(), y0.toFloat(), minOf(width, x1).toFloat(), minOf(height, y1).toFloat()))
  }
  result
}

private class LinkedPages(frame: VisualFrame) {
  var focus by mutableStateOf(frame.center)
  var zoom by mutableFloatStateOf(1f)
  var current by mutableIntStateOf(-1)
  var visible by mutableStateOf(true)
  var aligning by mutableStateOf(false)
  var horizontal by mutableFloatStateOf(0f)
  var vertical by mutableFloatStateOf(0f)

  fun fit(frame: VisualFrame) {
    zoom = 1f
    focus = frame.center
    current = -1
  }

  fun move(x: Float, y: Float) {
    horizontal = (horizontal + x).coerceIn(-160f, 160f)
    vertical = (vertical + y).coerceIn(-160f, 160f)
    current = -1
  }

  fun show(frame: VisualFrame, regions: List<Rect>, index: Int) {
    val rect = regions.getOrNull(index) ?: return
    current = index
    focus = rect.center
    zoom = (.65f * minOf(frame.width / rect.width, frame.height / rect.height)).coerceIn(1f, 10f)
    visible = true
  }
}

private fun VisualFrame.scale(size: Size, state: LinkedPages) = minOf(size.width / width, size.height / height) * state.zoom

@Composable
private fun Pane(
  frame: VisualFrame, state: LinkedPages, image: ImageBitmap, side: Boolean, regions: List<Rect>, modifier: Modifier,
) {
  val label = if (side) "A" else "B"
  val offset = if (side) frame.left else frame.right
  val latest by rememberUpdatedState(frame)
  val targets by rememberUpdatedState(regions)
  Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest).clipToBounds()) {
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = label }
      .pointerInput(state) {
        detectTransformGestures { point, pan, change, _ ->
          val scale = latest.scale(size.toSize(), state).coerceAtLeast(.001f)
          if (state.aligning && !side && change == 1f) {
            state.move(pan.x / scale, pan.y / scale)
          } else {
            val zoom = (state.zoom * change).coerceIn(1f, 16f)
            val delta = point - Offset(size.width / 2f, size.height / 2f)
            val next = state.focus + delta / scale - (delta + pan) / (scale * zoom / state.zoom)
            state.zoom = zoom
            state.focus = if (zoom == 1f) latest.center else Offset(
              next.x.coerceIn(0f, latest.width.toFloat()), next.y.coerceIn(0f, latest.height.toFloat()))
          }
        }
      }
      .pointerInput(state) {
        fun locate(point: Offset): Offset {
          val scale = latest.scale(size.toSize(), state).coerceAtLeast(.001f)
          return state.focus + (point - Offset(size.width / 2f, size.height / 2f)) / scale
        }
        detectTapGestures(
          onTap = { point ->
            val at = locate(point)
            val index = targets.indexOfFirst { it.contains(at) }
            if (index >= 0) state.show(latest, targets, index)
          },
          onDoubleTap = { point ->
            if (state.zoom > 1f) state.fit(latest)
            else {
              state.focus = locate(point)
              state.zoom = 3f
            }
          },
        )
      }) {
      val factor = frame.scale(size, state)
      val origin = center - state.focus * factor
      withTransform({
        translate(origin.x, origin.y)
        scale(factor, factor, Offset.Zero)
      }) {
        drawImage(image, Offset(offset.x.toFloat(), offset.y.toFloat()))
        if (state.visible) for ((index, area) in regions.withIndex()) {
          val active = state.current == index
          val color = if (active) Color(0xff007efb) else Color(0xffd93830)
          drawRect(color.copy(alpha = if (active) .08f else .14f), area.topLeft, area.size)
          drawRect(color, area.topLeft, area.size, style = Stroke((if (active) 3.dp else 1.5.dp).toPx() / factor))
        }
      }
    }
    Text(label, Modifier.background(Color.Black.copy(alpha = .7f)).padding(horizontal = 6.dp),
      color = Color.White, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun ColumnScope.Images(a: ImageBitmap, b: ImageBitmap) {
  val state = remember(a, b) { LinkedPages(VisualFrame(a, b, 0, 0)) }
  var exact by remember { mutableStateOf(true) }
  val x = state.horizontal.roundToInt()
  val y = state.vertical.roundToInt()
  val frame = remember(a, b, x, y) { VisualFrame(a, b, x, y) }
  var found by remember(frame, exact) { mutableStateOf<List<Rect>?>(null) }
  LaunchedEffect(frame, exact) {
    state.current = -1
    if (x != 0 || y != 0) delay(150)
    found = frame.changes(exact)
  }
  val regions = found.orEmpty()
  BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
    if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      Pane(frame, state, a, true, regions, Modifier.fillMaxHeight().weight(1f))
      Pane(frame, state, b, false, regions, Modifier.fillMaxHeight().weight(1f))
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Pane(frame, state, a, true, regions, Modifier.fillMaxWidth().weight(1f))
      Pane(frame, state, b, false, regions, Modifier.fillMaxWidth().weight(1f))
    }
  }
  if (found == null) LoadingBar(Modifier.fillMaxWidth())
  else if (regions.isEmpty()) Text(stringResource(if (exact) R.string.documents_no_regions else R.string.documents_filtered),
    Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.bodySmall)
  if (state.aligning) Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
    Text("B · X $x · Y $y", Modifier.padding(horizontal = 8.dp))
    for ((label, shift) in listOf("X −" to Offset(-1f, 0f), "X +" to Offset(1f, 0f),
      "Y −" to Offset(0f, -1f), "Y +" to Offset(0f, 1f))) {
      PearlButton({ state.move(shift.x, shift.y) }) { Text(label) }
    }
    PearlButton({ state.move(-state.horizontal, -state.vertical); state.fit(VisualFrame(a, b, 0, 0)) }) { Text("0") }
  }
  Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    ToolButton({ state.show(frame, regions, if (state.current <= 0) regions.lastIndex else state.current - 1) },
      enabled = regions.isNotEmpty()) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.editor_previous)) }
    Text("${state.current + 1} / ${regions.size}")
    ToolButton({ state.show(frame, regions, (state.current + 1) % regions.size) }, enabled = regions.isNotEmpty()) {
      Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.editor_next))
    }
    ToolButton({ state.fit(frame) }) { Icon(Icons.Rounded.CropFree, stringResource(R.string.viewer_fit)) }
    ToolButton({ state.visible = !state.visible }) {
      Icon(if (state.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, stringResource(R.string.documents_marks))
    }
    ScopeButton(state.aligning, { state.aligning = !state.aligning }, { Text(stringResource(R.string.documents_align)) })
    ScopeButton(exact, { exact = !exact }, { Text(stringResource(R.string.documents_exact)) })
  }
}

@Composable
internal fun VisualComparison(left: Sheet, aIndex: Int, right: List<Sheet>, bIndex: Int, close: () -> Unit) {
  var selected by remember { mutableIntStateOf(bIndex) }
  DocumentDialog(close) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      DocumentHeader("A${aIndex + 1} / B${selected + 1}", close) {
        if (right.size > 1) {
          ToolButton({ selected-- }, enabled = selected > 0) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.player_previous))
          }
          ToolButton({ selected++ }, enabled = selected < right.lastIndex) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_next))
          }
        }
      }
      val a = preview(left, visualEdge)
      val b = preview(right[selected], visualEdge)
      when {
        a == null || b == null -> LoadingBar(Modifier.fillMaxWidth())
        a.isFailure || b.isFailure -> Text(stringResource(R.string.viewer_failed), Modifier.padding(16.dp))
        else -> Images(a.getOrThrow(), b.getOrThrow())
      }
    }
  }
}
