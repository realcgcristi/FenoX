package com.local.filemanager.ui.browser

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun Modifier.range(
  list: LazyGridState,
  state: BrowserUiState,
  inset: Boolean,
  select: (Int, Int, Set<String>) -> Unit,
  hold: ((Int) -> Unit)? = null,
): Modifier {
  if (state.searching || state.busy) return this
  val current by rememberUpdatedState(state)
  val options by rememberUpdatedState(hold)
  val feedback = LocalHapticFeedback.current
  return pointerInput(list, state.entries, inset) {
    val edge = 48.dp.toPx()
    val left = if (inset) 12.dp.toPx() else 0f
    fun index(at: Offset): Int? {
      val info = list.layoutInfo
      val x = at.x - left
      val y = at.y + info.viewportStartOffset
      val item = info.visibleItemsInfo.firstOrNull {
        x >= it.offset.x && x < it.offset.x + it.size.width &&
          y >= it.offset.y && y < it.offset.y + it.size.height
      } ?: return null
      val i = item.index - (info.totalItemsCount - current.entries.size)
      return i.takeIf { current.entries.getOrNull(i)?.path == item.key }
    }

    kotlinx.coroutines.coroutineScope {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = index(down.position) ?: return@awaitEachGesture
        if (current.included(current.entries[start].path) != null) return@awaitEachGesture
        val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        val before = current.selectedPaths
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        val defer = options != null && before.isEmpty()
        if (!defer) select(start, start, before)
        var last = start
        var position = press.position
        var moved = false

        fun extend() {
          val view = list.layoutInfo
          val top = view.beforeContentPadding.toFloat()
          val bottom = (view.viewportSize.height - view.afterContentPadding).toFloat().coerceAtLeast(top + 1)
          val end = index(position.copy(y = position.y.coerceIn(top, bottom - 1))) ?: return
          if (end != last) {
            select(start, end, before)
            last = end
          }
        }

        val scroll = launch {
          while (isActive) {
            delay(24)
            if (!moved) continue
            val view = list.layoutInfo
            val distance = when {
              position.y < view.beforeContentPadding + edge -> position.y - view.beforeContentPadding - edge
              position.y > view.viewportSize.height - view.afterContentPadding - edge ->
                position.y - view.viewportSize.height + view.afterContentPadding + edge
              else -> continue
            }
            if (list.scrollBy(distance.coerceIn(-edge, edge) * 0.38f) != 0f) extend()
          }
        }
        try {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
            val change = event.changes.firstOrNull { it.id == press.id } ?: break
            if (event.changes.size > 1) break
            if (!change.pressed) {
              if (defer && !moved) options?.invoke(start)
              break
            }
            position = change.position
            if (!moved && (position - press.position).getDistance() > viewConfiguration.touchSlop) {
              moved = true
              if (defer) select(start, start, before)
            }
            if (moved) extend()
          }
        } finally {
          scroll.cancel()
        }
      }
    }
  }
}
