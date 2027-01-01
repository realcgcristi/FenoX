package com.local.filemanager.ui.browser

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal val LocalCommands = staticCompositionLocalOf<Commands.() -> Unit> { {} }
internal val LocalPalette = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun Modifier.palette(enabled: Boolean, show: () -> Unit): Modifier {
  val latest by rememberUpdatedState(show)
  if (!enabled) return this
  return pointerInput(Unit) {
    val distance = 77.dp.toPx()
    awaitEachGesture {
      val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (first.position.y > size.height * .45f) return@awaitEachGesture
      var starts: List<androidx.compose.ui.geometry.Offset>? = null
      while (true) {
        val points = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
        if (points.size == 1 && starts == null && points.first().uptimeMillis - first.uptimeMillis < 210) continue
        if (points.size != 2) break
        val origin = starts
        if (origin == null) {
          starts = points.map { it.position }
          continue
        }
        val a = points[0].position - origin[0]
        val b = points[1].position - origin[1]
        if (abs(a.x) > distance / 2 || abs(b.x) > distance / 2 || abs(a.y - b.y) > distance / 2) break
        if (minOf(a.y, b.y) >= distance) {
          points.forEach { it.consume() }
          latest()
          break
        }
      }
    }
  }
}
