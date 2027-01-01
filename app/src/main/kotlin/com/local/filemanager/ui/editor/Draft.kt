package com.local.filemanager.ui.editor

import android.text.SpannableStringBuilder
import android.text.TextUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class Buffer(text: String) {
  val content = SpannableStringBuilder(text)
  val starts = LineIndex(text)
}

internal class Draft(private var original: String, line: Int = 0, buffer: Buffer = Buffer(original)) {
  private val content = buffer.content
  private val past = ArrayDeque<Edit>()
  private val future = ArrayDeque<Edit>()
  private var cost = 0
  private var replaying = false
  private var last = 0L
  private val starts = buffer.starts
  private val breaks = ArrayList<Int>()

  var revision by mutableIntStateOf(0)
    private set
  var caret by mutableIntStateOf(0)
    private set
  var row by mutableIntStateOf(0)
    private set
  var column by mutableIntStateOf(0)
    private set
  var count by mutableIntStateOf(starts.size)
    private set
  var page by mutableIntStateOf(0)
    private set
  var pages by mutableIntStateOf(1)
    private set
  var dirty by mutableStateOf(false)
    private set
  var canUndo by mutableStateOf(false)
    private set
  var canRedo by mutableStateOf(false)
    private set

  val length get() = content.length
  val head get() = breaks[page]
  val tail get() = breaks.getOrNull(page + 1) ?: length
  val first get() = line(head)
  fun text() = content.toString()
  fun visible() = TextUtils.substring(content, head, tail)
  fun sample(row: Int): String {
    val begin = start(row)
    val end = if (row + 1 == count) length else start(row + 1) - 1
    return TextUtils.substring(content, begin, minOf(begin + 96, end))
  }
  fun start(line: Int) = starts[line]
  fun line(offset: Int) = starts.line(offset)

  init {
    paginate()
    locate(start((line - 1).coerceIn(0, count - 1)))
  }

  // keep native text layout and syntax spans bounded, even for one long line
  private fun paginate() {
    breaks.clear()
    breaks.add(0)
    var at = 0
    while (length - at > pageSize) {
      val edge = at + pageSize
      val boundary = start(line(edge))
      at = when {
        boundary > at + pageSize / 2 -> boundary
        content[edge].isLowSurrogate() -> edge - 1
        else -> edge
      }
      breaks.add(at)
    }
    pages = breaks.size
  }

  fun locate(offset: Int) {
    select(offset)
    page = breaks.binarySearch(caret).let { if (it < 0) -it - 2 else it }
  }

  fun turn(delta: Int) {
    page = (page + delta).coerceIn(0, pages - 1)
    select(head)
  }

  fun select(offset: Int) {
    caret = offset.coerceIn(0, content.length)
    row = line(caret)
    column = caret - starts[row]
  }

  fun saved(text: String) {
    original = text
    dirty = !original.contentEquals(content)
    last = 0L
  }

  fun change(at: Int, removed: Int, value: String): Patch? {
    val base = first
    val row = line(at)
    val next = line(at + removed) + 1
    val shift = value.length - removed
    val end = if (next < starts.size) minOf(starts[next] - 1, tail) else tail
    val size = tail - head + shift
    val reload = at < head || at + removed > tail || size > pageSize * 2 || (size == 0 && pages > 1)
    if (!replaying) record(Edit(at, TextUtils.substring(content, at, at + removed), value))
    starts.replace(row, next, at, shift, value)
    content.replace(at, at + removed, value)
    dirty = original.length != length || !original.regionMatches(at, value, 0, value.length) || !original.contentEquals(content)
    count = starts.size
    revision++
    if (reload) {
      paginate()
      locate(at + value.length)
      return null
    }
    if (shift != 0) for (i in page + 1 until pages) breaks[i] += shift
    val changed = TextUtils.substring(content, maxOf(head, starts[row]), end + shift).split('\n')
    return Patch(row - base, next - base, changed, revision)
  }

  private fun record(edit: Edit) {
    if (edit.before == edit.after) return
    future.clear()
    val now = System.nanoTime()
    val previous = past.lastOrNull()
    val merged = if (now - last in 1..900_000_000L && last != 0L) previous?.merge(edit) else null
    if (merged != null) cost -= past.removeLast().size
    past.addLast(merged ?: edit)
    cost += past.last().size
    while (past.size > 1 && (cost > 1024 * 1024 || past.size > 200)) cost -= past.removeFirst().size
    last = now
    canUndo = true
    canRedo = false
  }

  fun replay(redo: Boolean, replace: (Int, Int, String) -> Unit) {
    val from = if (redo) future else past
    val to = if (redo) past else future
    val edit = from.lastOrNull() ?: return
    replaying = true
    try {
      if (redo) replace(edit.at, edit.before.length, edit.after)
      else replace(edit.at, edit.after.length, edit.before)
      to.addLast(from.removeLast())
      cost += if (redo) edit.size else -edit.size
      last = 0L
      canUndo = past.isNotEmpty()
      canRedo = future.isNotEmpty()
    } finally {
      replaying = false
    }
  }

  private data class Edit(val at: Int, val before: String, val after: String) {
    val size get() = before.length + after.length

    fun merge(next: Edit): Edit? {
      if (size + next.size > 256 || '\n' in next.after || '\n' in after) return null
      return when {
        next.at == at && after.isNotEmpty() && next.before == after && next.after.isNotEmpty() ->
          copy(after = next.after)
        before.isEmpty() && next.before.isEmpty() && next.at == at + after.length ->
          copy(after = after + next.after)
        after.isEmpty() && next.after.isEmpty() && next.at + next.before.length == at ->
          next.copy(before = next.before + before)
        else -> null
      }
    }
  }
}

private const val pageSize = 128 * 1024

// line starts after the cursor are relative to the end of the document
internal class LineIndex(text: String) {
  private var length = text.length
  private var data = IntArray(65 + text.count { it == '\n' })
  private var left = 1
  private var right = 65
  val size get() = left + data.size - right

  init {
    var i = right
    text.forEachIndexed { at, c -> if (c == '\n') data[i++] = at + 1 - length }
  }

  operator fun get(i: Int) = if (i < left) data[i] else data[right + i - left] + length

  fun line(offset: Int): Int {
    var low = 0
    var high = size
    while (low + 1 < high) {
      val middle = (low + high) / 2
      if (get(middle) <= offset) low = middle else high = middle
    }
    return low
  }

  fun replace(row: Int, next: Int, at: Int, shift: Int, value: String) {
    while (left > row + 1) data[--right] = data[--left] - length
    while (left < row + 1) data[left++] = data[right++] + length
    right += next - row - 1
    length += shift
    val growth = value.count { it == '\n' } - (right - left)
    if (growth > 0) {
      val extra = growth + maxOf(64, data.size / 8)
      val updated = IntArray(data.size + extra)
      data.copyInto(updated, endIndex = left)
      data.copyInto(updated, right + extra, right)
      right += extra
      data = updated
    }
    value.forEachIndexed { index, c -> if (c == '\n') data[left++] = at + index + 1 }
  }
}

internal class Patch(val first: Int, val next: Int, val lines: List<String>, val revision: Int)
