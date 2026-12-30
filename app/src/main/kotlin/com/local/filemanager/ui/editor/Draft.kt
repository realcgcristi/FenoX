package com.local.filemanager.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class Draft(private var original: String) {
  private val content = StringBuilder(original)
  private val past = ArrayDeque<Edit>()
  private val future = ArrayDeque<Edit>()
  private var cost = 0
  private var replaying = false
  private var last = 0L
  private var starts = offsets(original)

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
  var dirty by mutableStateOf(false)
    private set
  var canUndo by mutableStateOf(false)
    private set
  var canRedo by mutableStateOf(false)
    private set

  val length get() = content.length
  fun text() = content.toString()
  fun start(line: Int) = starts[line]
  fun line(offset: Int) = starts.binarySearch(offset).let { if (it < 0) -it - 2 else it }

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

  fun change(at: Int, removed: Int, value: String): Patch {
    val first = line(at)
    val next = line(at + removed) + 1
    val shift = value.length - removed
    val end = if (next < starts.size) starts[next] - 1 else content.length
    if (!replaying) record(Edit(at, content.substring(at, at + removed), value))
    content.replace(at, at + removed, value)
    val changed = content.substring(starts[first], end + shift).split('\n')
    val distance = first + changed.size - next
    if (distance != 0) {
      val updated = IntArray(starts.size + distance)
      starts.copyInto(updated, endIndex = first + 1)
      starts.copyInto(updated, next + distance, next)
      starts = updated
    }
    for (i in 1 until changed.size) starts[first + i] = starts[first + i - 1] + changed[i - 1].length + 1
    if (shift != 0) for (i in next + distance until starts.size) starts[i] += shift
    dirty = !original.contentEquals(content)
    count = starts.size
    revision++
    return Patch(first, next, changed, revision)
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

private fun offsets(text: String): IntArray {
  var offset = 0
  return IntArray(1 + text.count { it == '\n' }) { index ->
    if (index > 0) offset = text.indexOf('\n', offset) + 1
    offset
  }
}

internal class Patch(val first: Int, val next: Int, val lines: List<String>, val revision: Int)
