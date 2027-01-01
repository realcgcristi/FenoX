package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Canvas as Sheet
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.bezel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.radius
import java.io.Serializable
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.ceil

internal sealed interface Mark : Serializable

private enum class Tool(val title: Int, val hint: Int, val icon: ImageVector) {
  Select(R.string.select_item, R.string.markup_select_hint, Icons.Rounded.NearMe),
  Pen(R.string.markup_draw, R.string.markup_draw_hint, Icons.Rounded.Edit),
  Marker(R.string.markup_highlight, R.string.markup_highlight_hint, Icons.Rounded.BorderColor),
  Text(R.string.markup_text, R.string.markup_text_hint, Icons.Rounded.TextFields),
  Sign(R.string.markup_signature, R.string.markup_sign_hint, Icons.Rounded.Gesture),
}

private val hues = listOf(
  0xff18191c.toInt() to R.string.markup_black,
  0xff1955c4.toInt() to R.string.markup_blue,
  0xffc2253a.toInt() to R.string.markup_red,
)
private val highlights = listOf(
  0xffffda00.toInt() to R.string.markup_yellow,
  0xff3ecb76.toInt() to R.string.markup_green,
  0xfffa619f.toInt() to R.string.markup_pink,
)
private val sizes = floatArrayOf(.45f, .7f, 1f, 1.4f, 2f, 2.8f)

private data class Brush(val tool: Tool, val shade: Int = 0, val level: Int = 2) : Serializable {
  val palette get() = if (tool == Tool.Marker) highlights else hues
  val size get() = sizes[level]
  fun paint() = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    color = palette[shade].first
    if (tool == Tool.Text) textSize = 25f * size else {
      style = Paint.Style.STROKE
      strokeWidth = (if (tool == Tool.Marker) 28f else 3.5f) * size
      strokeJoin = Paint.Join.ROUND
      if (tool == Tool.Marker) alpha = 105 else strokeCap = Paint.Cap.ROUND
    }
  }
}

// centers are fractions of the page, local coordinates use 1000 units on its short edge
private data class Note(
  val brush: Brush, val x: Float, val y: Float, val turns: Int = 0,
  val lines: List<FloatArray> = emptyList(), val text: String = "",
) : Mark

internal fun DataOutputStream.marks(notes: List<Mark>) {
  writeInt(notes.size)
  for (item in notes) {
    val note = item as Note
    writeUTF(note.brush.tool.name)
    writeInt(note.brush.shade)
    writeInt(note.brush.level)
    writeFloat(note.x)
    writeFloat(note.y)
    writeInt(note.turns)
    writeUTF(note.text)
    writeInt(note.lines.size)
    for (line in note.lines) {
      writeInt(line.size)
      for (value in line) writeFloat(value)
    }
  }
}

internal fun DataInputStream.marks(): List<Mark> = List(readInt().also { require(it in 0..50000) }) {
  val brush = Brush(Tool.valueOf(readUTF()), readInt(), readInt())
  require(brush.tool != Tool.Select && brush.shade in brush.palette.indices && brush.level in sizes.indices)
  val x = readFloat()
  val y = readFloat()
  val turns = readInt()
  require(x in 0f..1f && y in 0f..1f && turns in 0..3)
  val text = readUTF()
  require(text.length <= 512 && (brush.tool == Tool.Text) == text.isNotEmpty())
  val lines = List(readInt().also { require(it in 0..10000) }) {
    val size = readInt()
    require(size in 4..1000000 && size % 2 == 0)
    FloatArray(size) { readFloat().also { require(it.isFinite()) } }
  }
  require(lines.isEmpty() == text.isNotEmpty())
  Note(brush, x, y, turns, lines, text)
}

internal fun turn(marks: List<Mark>): List<Mark> = marks.map {
  val note = it as Note
  note.copy(x = 1f - note.y, y = note.x, turns = (note.turns + 1) % 4)
}

private class Paper(w: Int, h: Int) {
  val scale = minOf(w, h) / 1000f
  val width = w / scale
  val height = h / scale
  fun limit(at: Offset) = Offset(at.x.coerceIn(0f, width), at.y.coerceIn(0f, height))
}

private fun strokes(lines: List<FloatArray>) = Path().apply {
  for (points in lines) {
    moveTo(points[0], points[1])
    for (i in 2 until points.size step 2) {
      quadTo(points[i - 2], points[i - 1], (points[i] + points[i - 2]) / 2f, (points[i + 1] + points[i - 1]) / 2f)
    }
    lineTo(points[points.size - 2], points.last())
  }
}

private fun sketch(brush: Brush, lines: List<FloatArray>, paper: Paper? = null): Note {
  val bounds = RectF()
  strokes(lines).computeBounds(bounds, true)
  val x = bounds.centerX()
  val y = bounds.centerY()
  val ratio = if (paper == null) 290f / maxOf(1f, bounds.width(), bounds.height() * 1.5f) else 1f
  val strokes = lines.map { points ->
    FloatArray(points.size) { i -> (points[i] - (if (i % 2 == 0) x else y)) * ratio }
  }
  return Note(brush, if (paper == null) .5f else x / paper.width, if (paper == null) .5f else y / paper.height, lines = strokes)
}

private class Shape(val note: Note, val paper: Paper) {
  private val paint = note.brush.paint()
  private val text = note.text.takeIf { it.isNotEmpty() }?.let {
    val width = ceil(it.lineSequence().maxOf { line -> paint.measureText(line) }).toInt().coerceIn(1, 900)
    StaticLayout.Builder.obtain(it, 0, it.length, paint, width).build()
  }
  private val path = if (text == null) strokes(note.lines) else null
  private val scale = when (note.brush.tool) {
    Tool.Sign -> note.brush.size
    Tool.Text -> minOf(1f, 960f / checkNotNull(text).height)
    else -> 1f
  }
  private val half = (if (text != null) {
    Offset(text.width * scale / 2f, text.height * scale / 2f)
  } else {
    val area = RectF()
    checkNotNull(path).computeBounds(area, true)
    Offset(area.width() + paint.strokeWidth, area.height() + paint.strokeWidth) * (scale / 2f)
  }).let { if (note.turns % 2 == 0) it else Offset(it.y, it.x) }

  fun center(delta: Offset): Offset {
    val dx = minOf(half.x, paper.width / 2f)
    val dy = minOf(half.y, paper.height / 2f)
    return Offset(
      (note.x * paper.width + delta.x).coerceIn(dx, paper.width - dx),
      (note.y * paper.height + delta.y).coerceIn(dy, paper.height - dy),
    )
  }
  fun bounds(delta: Offset = Offset.Zero): RectF {
    val c = center(delta)
    return RectF(c.x - half.x, c.y - half.y, c.x + half.x, c.y + half.y)
  }
  fun draw(canvas: Sheet, delta: Offset = Offset.Zero) {
    val c = center(delta)
    canvas.save()
    canvas.translate(c.x, c.y)
    canvas.rotate(note.turns * 90f)
    canvas.scale(scale, scale)
    if (text != null) {
      canvas.translate(text.width / -2f, text.height / -2f)
      text.draw(canvas)
    } else canvas.drawPath(checkNotNull(path), paint)
    canvas.restore()
  }
}

internal fun Sheet.ink(marks: List<Mark>, width: Int, height: Int) {
  val paper = Paper(width, height)
  scale(paper.scale, paper.scale)
  for (mark in marks) Shape(mark as Note, paper).draw(this)
}

internal fun ink(marks: List<Mark>, width: Int, height: Int): Bitmap? {
  if (marks.isEmpty()) return null
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  try {
    Sheet(bitmap).ink(marks, width, height)
    return bitmap
  } catch (error: Throwable) {
    bitmap.recycle()
    throw error
  }
}

@Composable
internal fun Markup(
  image: ImageBitmap, marks: List<Mark>, cancel: () -> Unit, resumed: List<Mark>?,
  checkpoint: (List<Mark>) -> Unit, photo: Boolean = false, apply: (List<Mark>) -> Unit,
) {
  val initial = remember { marks.map { it as Note } }
  var steps by remember {
    mutableStateOf(if (resumed == null) listOf(initial) else listOf(initial, resumed.map { it as Note }))
  }
  var index by remember { mutableIntStateOf(steps.lastIndex) }
  val notes = steps[index]
  SideEffect { checkpoint(notes) }
  var selected by remember { mutableIntStateOf(-1) }
  val current = notes.getOrNull(selected)
  var tool by remember { mutableStateOf(if (initial.isEmpty()) Tool.Pen else Tool.Select) }
  val brushes = remember { mutableStateMapOf<Tool, Brush>().apply { Tool.entries.forEach { put(it, Brush(it)) } } }
  val brush = current?.brush ?: brushes.getValue(tool)
  var writing by remember { mutableStateOf<Note?>(null) }
  var signing by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  val zoom = remember { Zoom() }

  fun change(next: List<Note>, pick: Int = -1) {
    if (notes != next) {
      steps = steps.take(index + 1).takeLast(60) + listOf(next)
      index = steps.lastIndex
    }
    selected = pick
    if (pick >= 0) tool = Tool.Select
  }
  fun add(note: Note) {
    change(notes + note, if (note.text.isNotEmpty() || note.brush.tool == Tool.Sign) notes.size else -1)
  }
  fun update(i: Int, note: Note) {
    change(notes.toMutableList().apply { set(i, note) }, i)
  }
  fun back() {
    if (notes == initial) cancel() else leaving = true
  }
  fun choose(item: Tool) {
    if (item == Tool.Sign) signing = true else {
      tool = item
      selected = -1
    }
  }

  BackHandler { back() }
  Scaffold(
    topBar = {
      if (photo) PhotoHeader(
        title = stringResource(R.string.markup),
        description = stringResource(tool.title),
        navigation = { PhotoKey(Icons.Rounded.Close, R.string.rename_cancel, ::back, header = true) },
        actions = {
          PhotoKey(Icons.AutoMirrored.Rounded.Undo, R.string.editor_undo, { selected = -1; index-- },
            enabled = index > 0, header = true)
          PhotoKey(Icons.AutoMirrored.Rounded.Redo, R.string.editor_redo, { selected = -1; index++ },
            enabled = index < steps.lastIndex, header = true)
          if (zoom.scale > 1f) PhotoKey(Icons.Rounded.FitScreen, R.string.viewer_fit, { zoom.reset() }, header = true)
          else PhotoKey(Icons.Rounded.ZoomIn, R.string.viewer_zoom, { zoom.reset(2f) }, header = true)
          PhotoKey(Icons.Rounded.Check, R.string.review_done, { apply(notes) }, header = true)
        },
      ) else CompactBar(
        title = { Text(stringResource(R.string.markup), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
          IconButton(onClick = ::back) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
        },
        actions = {
          IconButton(onClick = { selected = -1; index-- }, enabled = index > 0) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
          }
          IconButton(onClick = { selected = -1; index++ }, enabled = index < steps.lastIndex) {
            Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
          }
          ZoomButton(zoom)
          if (LocalAqua.current) AquaTool(R.string.review_done, { apply(notes) }) {
            Icon(Icons.Rounded.Check, null)
          } else FilledIconButton(onClick = { apply(notes) }) {
            Icon(Icons.Rounded.Check, stringResource(R.string.review_done))
          }
        },
      )
    },
  ) { insets ->
    Box(Modifier.fillMaxSize().ground().padding(insets)) {
      MarkupLayout(
        photo = photo,
        content = {
          Board(image, notes, zoom, tool, brush, selected, { selected = it; tool = Tool.Select }, ::update) {
            if (it.brush.tool == Tool.Text) writing = it else add(it)
          }
        },
        tools = {
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(tool.hint), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (photo && current != null) {
              if (current.text.isNotEmpty()) PhotoKey(Icons.Rounded.Edit, R.string.markup_text, { writing = current })
              PhotoKey(Icons.Rounded.DeleteOutline, R.string.action_delete, {
                change(notes.toMutableList().apply { removeAt(selected) })
              })
            } else if (current != null) {
              if (current.text.isNotEmpty()) IconButton(onClick = { writing = current }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.Edit, stringResource(R.string.markup_text))
              }
              IconButton(onClick = { change(notes.toMutableList().apply { removeAt(selected) }) }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete))
              }
            }
          }
          if (tool != Tool.Select || current != null) Options(brush, photo) { next ->
            if (current == null) brushes[tool] = next else update(selected, current.copy(brush = next))
          }
          val aqua = LocalAqua.current
          if (photo) PhotoPens(tool, ::choose) else Row(
            Modifier.fillMaxWidth().selectableGroup().then(if (aqua) Modifier else
              Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(4.dp)),
            horizontalArrangement = Arrangement.SpaceEvenly,
          ) {
            for (item in Tool.entries) {
              val active = tool == item
              val colors = MaterialTheme.colorScheme
              Box(
                Modifier.size(48.dp).then(if (aqua) Modifier else Modifier.clip(CircleShape).crystal(selected = active)
                  .background(if (active) colors.primary.panel() else Color.Transparent))
                  .selectable(active, role = Role.RadioButton) { choose(item) }
                  .then(if (aqua) Modifier.padding(horizontal = 3.dp, vertical = 8.dp).bezel(pressed = active) else Modifier),
                contentAlignment = Alignment.Center,
              ) {
                Icon(item.icon, stringResource(item.title), tint = when {
                  aqua && active -> Color.White
                  active -> colors.onPrimary
                  else -> colors.onSurface
                })
              }
            }
          }
        },
      )
    }
  }

  writing?.let { note ->
    TextBox(note.text, { writing = null }) { value ->
      writing = null
      val next = note.copy(text = value)
      if (current == null) add(next) else update(selected, next)
    }
  }
  if (signing) Signature({ signing = false }) { lines ->
    signing = false
    zoom.reset()
    add(sketch(brushes.getValue(Tool.Sign), lines))
  }
  if (leaving) Discard({ leaving = false }, cancel)
}

@Composable
private fun MarkupLayout(
  photo: Boolean, content: @Composable BoxScope.() -> Unit, tools: @Composable ColumnScope.() -> Unit,
) {
  if (photo) PhotoLayout(content, tools) else DocumentLayout(content, tools)
}

@Composable
private fun BrushRow(photo: Boolean, group: Boolean = false, content: @Composable RowScope.() -> Unit) {
  if (photo) BoxWithConstraints(Modifier.fillMaxWidth()) {
    Row(
      Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)
        .then(if (group) Modifier.selectableGroup() else Modifier),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceEvenly,
      content = content,
    )
  } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceEvenly, content = content)
}

@Composable
private fun PhotoPens(tool: Tool, choose: (Tool) -> Unit) {
  BrushRow(photo = true, group = true) {
    for (item in Tool.entries) {
      val active = tool == item
      val title = stringResource(item.title)
      Box(
        Modifier.clearAndSetSemantics {
          role = Role.RadioButton
          selected = active
          contentDescription = title
          onClick { choose(item); true }
        },
        contentAlignment = Alignment.BottomCenter,
      ) {
        PhotoKey(item.icon, item.title, { choose(item) })
        if (active) Spacer(Modifier.size(24.dp, 3.dp).background(LocalContentColor.current, MaterialTheme.shapes.extraSmall))
      }
    }
  }
}

@Composable
private fun Options(brush: Brush, photo: Boolean, change: (Brush) -> Unit) {
  val label = stringResource(R.string.properties_size)
  val console = LocalConsole.current
  val shape = when {
    photo && console != null -> RoundedCornerShape(console.radius())
    photo && (LocalMetro.current || LocalAero.current) -> MaterialTheme.shapes.extraSmall
    LocalAqua.current -> RoundedCornerShape(4.dp)
    else -> CircleShape
  }
  BrushRow(photo) {
    Row(Modifier.selectableGroup()) {
      brush.palette.forEachIndexed { index, (argb, name) ->
        val checked = brush.shade == index
        val color = Color(argb)
        val title = stringResource(name)
        Box(
          Modifier.size(48.dp).clip(shape).selectable(checked, role = Role.RadioButton) { change(brush.copy(shade = index)) }
            .semantics { contentDescription = title }.padding(8.dp).background(color, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
          contentAlignment = Alignment.Center,
        ) {
          if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), if (color.luminance() > .35f) Color.Black else Color.White)
        }
      }
    }
    if (photo) PhotoKey(Icons.Rounded.Remove, R.string.properties_size, { change(brush.copy(level = brush.level - 1)) },
      enabled = brush.level > 0, description = stringResource(R.string.video_less, label))
    else IconButton(onClick = { change(brush.copy(level = brush.level - 1)) }, enabled = brush.level > 0, modifier = Modifier.crystal()) {
      Icon(Icons.Rounded.Remove, stringResource(R.string.video_less, label))
    }
    Text((brush.level + 1).toString(), style = MaterialTheme.typography.labelLarge)
    if (photo) PhotoKey(Icons.Rounded.Add, R.string.properties_size, { change(brush.copy(level = brush.level + 1)) },
      enabled = brush.level < sizes.lastIndex, description = stringResource(R.string.video_more, label))
    else IconButton(
      onClick = { change(brush.copy(level = brush.level + 1)) }, enabled = brush.level < sizes.lastIndex, modifier = Modifier.crystal(),
    ) {
      Icon(Icons.Rounded.Add, stringResource(R.string.video_more, label))
    }
  }
}

@Composable
private fun TextBox(seed: String, close: () -> Unit, save: (String) -> Unit) {
  var text by remember { mutableStateOf(seed) }
  val focus = remember { FocusRequester() }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(R.string.markup_text)) },
    text = {
      OutlinedTextField(text, { if (it.length <= 512) text = it }, Modifier.fillMaxWidth().focusRequester(focus),
        minLines = 2, maxLines = 6, supportingText = { Text("${text.length}/512") })
      LaunchedEffect(Unit) { focus.requestFocus() }
    },
    confirmButton = { ActionButton({ save(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.review_done)) } },
    dismissButton = { TextButton(close, modifier = Modifier.crystal()) { Text(stringResource(R.string.rename_cancel)) } },
  )
}

private class Trace(private val first: Offset, private val marker: Boolean = false) {
  val shape = Path().apply { moveTo(first.x, first.y) }
  private val points = arrayListOf(first.x, first.y)
  private var last = first

  fun append(at: Offset) {
    if (marker) {
      points.subList(2, points.size).clear()
      shape.rewind()
      shape.moveTo(first.x, first.y)
      val delta = at - first
      last = if (abs(delta.y) < abs(delta.x) * .15f) Offset(at.x, first.y) else at
      shape.lineTo(last.x, last.y)
    } else {
      if ((at - last).getDistanceSquared() < .01f) return
      val mid = (last + at) / 2f
      shape.quadTo(last.x, last.y, mid.x, mid.y)
      last = at
    }
    points.add(last.x)
    points.add(last.y)
  }

  fun line(): FloatArray? {
    if (marker && (first - last).getDistance() < 1f) return null
    if (points.size == 2) {
      points.add(first.x + .05f)
      points.add(first.y)
    }
    return points.toFloatArray()
  }
}

@Composable
private fun Signature(close: () -> Unit, save: (List<FloatArray>) -> Unit) {
  var lines by remember { mutableStateOf(emptyList<FloatArray>()) }
  val signature = remember(lines) { strokes(lines) }
  val pen = remember { Brush(Tool.Pen, level = 3).paint() }
  var live by remember { mutableStateOf<Path?>(null, neverEqualPolicy()) }
  val label = stringResource(R.string.markup_signature)
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(label) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.markup_sign_hint))
        Canvas(
          Modifier.fillMaxWidth().aspectRatio(2f).clip(MaterialTheme.shapes.large).background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
              awaitEachGesture {
                val down = awaitFirstDown()
                val scale = size.width / 1000f
                val trace = Trace(down.position / scale)
                try {
                  do {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.isConsumed) break
                    trace.append(Offset(change.position.x.coerceIn(0f, size.width.toFloat()),
                      change.position.y.coerceIn(0f, size.height.toFloat())) / scale)
                    live = trace.shape
                    change.consume()
                    if (!change.pressed) trace.line()?.let { lines = lines + it }
                  } while (change.pressed)
                } finally {
                  live = null
                }
              }
            },
        ) {
          drawLine(Color.LightGray, Offset(0f, size.height * .76f), Offset(size.width, size.height * .76f), 1.dp.toPx())
          withTransform({ scale(size.width / 1000f, size.width / 1000f, Offset.Zero) }) {
            drawContext.canvas.nativeCanvas.drawPath(signature, pen)
            live?.let { drawContext.canvas.nativeCanvas.drawPath(it, pen) }
          }
        }
        TextButton({ lines = emptyList() }, enabled = lines.isNotEmpty(), modifier = Modifier.crystal()) {
          Text(stringResource(R.string.archive_clear))
        }
      }
    },
    confirmButton = { ActionButton({ save(lines) }, enabled = lines.isNotEmpty()) { Text(stringResource(R.string.review_done)) } },
    dismissButton = { TextButton(close, modifier = Modifier.crystal()) { Text(stringResource(R.string.rename_cancel)) } },
  )
}

@Composable
private fun Board(
  image: ImageBitmap, notes: List<Note>, zoom: Zoom, tool: Tool, brush: Brush, selected: Int,
  select: (Int) -> Unit, move: (Int, Note) -> Unit, add: (Note) -> Unit,
) {
  val paper = remember(image) { Paper(image.width, image.height) }
  val shapes = remember(notes, paper) { notes.map { Shape(it, paper) } }
  val pen = remember(brush) { brush.paint() }
  val label = stringResource(tool.hint)
  val actions = notes.mapIndexed { i, note ->
    val name = if (note.text.isEmpty()) stringResource(note.brush.tool.title) else note.text
    CustomAccessibilityAction("${i + 1} · $name") { select(i); true }
  }
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  var live by remember { mutableStateOf<Path?>(null, neverEqualPolicy()) }
  var dragging by remember { mutableIntStateOf(-1) }
  var delta by remember { mutableStateOf(Offset.Zero) }
  fun scale() = minOf(viewport.width / paper.width, viewport.height / paper.height) * zoom.scale
  fun origin(ratio: Float) = zoom.offset + Offset(
    (viewport.width - paper.width * ratio) / 2f, (viewport.height - paper.height * ratio) / 2f,
  )

  Canvas(
    Modifier.fillMaxSize().clipToBounds().onSizeChanged {
        if (viewport.width != it.width) zoom.reset()
        else zoom.transform(it, image, Offset.Zero, Offset.Zero, 1f)
        viewport = it
      }
      .semantics {
        contentDescription = label
        customActions = actions
        if (tool == Tool.Text) onClick { add(Note(brush, .5f, .5f)); true }
      }
      .pointerInput(image, viewport, notes, tool, brush) {
        if (viewport == IntSize.Zero) return@pointerInput
        awaitEachGesture {
          val down = awaitFirstDown()
          val ratio = scale()
          val start = origin(ratio)
          val anchor = (down.position - start) / ratio
          val trace = if (anchor == paper.limit(anchor) && (tool == Tool.Pen || tool == Tool.Marker)) {
            Trace(anchor, tool == Tool.Marker)
          } else null
          val pick = if (tool != Tool.Select) -1 else shapes.indexOfLast {
            val padding = -10.dp.toPx() / ratio
            it.bounds().apply { inset(padding, padding) }.contains(anchor.x, anchor.y)
          }
          var pinching = false
          var moved = false
          try {
            do {
              val event = awaitPointerEvent()
              if (event.changes.count { it.pressed } > 1) {
                live = null
                dragging = -1
                pinching = true
                if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                  zoom.transform(viewport, image, event.calculateCentroid(false), event.calculatePan(), event.calculateZoom())
                }
              } else if (!pinching) {
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) break
                val at = (change.position - start) / ratio
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                when {
                  trace != null -> {
                    trace.append(paper.limit(at))
                    live = trace.shape
                    if (!change.pressed) trace.line()?.let { add(sketch(brush, listOf(it), paper)) }
                  }
                  tool == Tool.Text && !change.pressed && !moved && paper.limit(at) == at ->
                    add(Note(brush, at.x / paper.width, at.y / paper.height))
                  tool == Tool.Select && moved && pick >= 0 -> {
                    dragging = pick
                    delta = at - anchor
                    if (!change.pressed) {
                      val center = shapes[pick].center(delta)
                      move(pick, notes[pick].copy(x = center.x / paper.width, y = center.y / paper.height))
                    }
                  }
                  tool == Tool.Select && !change.pressed && !moved -> select(pick)
                  moved && zoom.scale > 1f -> zoom.transform(viewport, image, change.position, event.calculatePan(), 1f)
                }
              }
              event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
          } finally {
            live = null
            dragging = -1
          }
        }
      },
  ) {
    val ratio = scale()
    if (ratio <= 0f) return@Canvas
    val start = origin(ratio)
    withTransform({ translate(start.x, start.y); scale(ratio, ratio, Offset.Zero); clipRect(0f, 0f, paper.width, paper.height) }) {
      val canvas = drawContext.canvas.nativeCanvas
      canvas.save()
      canvas.scale(1f / paper.scale, 1f / paper.scale)
      drawImage(image)
      canvas.restore()
      shapes.forEachIndexed { i, shape -> shape.draw(canvas, if (dragging == i) delta else Offset.Zero) }
      live?.let { canvas.drawPath(it, pen) }
      val active = if (dragging >= 0) dragging else selected
      shapes.getOrNull(active)?.let { shape ->
        val bounds = shape.bounds(if (dragging >= 0) delta else Offset.Zero)
        val line = 1.dp.toPx() / ratio
        bounds.inset(-3 * line, -3 * line)
        val corner = Offset(bounds.left, bounds.top)
        val area = Size(bounds.width(), bounds.height())
        drawRect(Color.White, corner, area, style = Stroke(3 * line))
        drawRect(Color.Black, corner, area, style = Stroke(line))
      }
    }
  }
}
