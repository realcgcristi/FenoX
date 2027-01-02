package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Folder
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.FmTextSecondary
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.LocalMotion
import java.io.File
import kotlin.math.abs

internal class Trail(private val omitted: (String) -> Boolean = { false }) {
  val forward = mutableStateListOf<String>()
  val visits = mutableStateListOf<String>()

  private var hidden = false

  private fun visible(path: String) = !omitted(path) && (hidden || !path.contains("/."))

  fun remap(move: (String) -> String) {
    for (paths in listOf(forward, visits)) {
      val next = paths.map(move).filter(::visible).distinct()
      if (next != paths) {
        paths.clear()
        paths.addAll(next)
      }
    }
  }

  fun hidden(show: Boolean) {
    hidden = show
    forward.removeAll { !visible(it) }
    visits.removeAll { !visible(it) }
  }

  fun leave(path: String) {
    if (visible(path)) forward.add(path)
  }

  fun visit(path: String) {
    if (!visible(path)) return
    visits.remove(path)
    visits.add(0, path)
    if (visits.size > 24) visits.removeAt(visits.lastIndex)
  }
}

@Composable
internal fun Modifier.swipe(previous: (() -> Unit)?, next: (() -> Unit)?): Modifier {
  val animate = LocalMotion.current
  val back by rememberUpdatedState(previous)
  val forward by rememberUpdatedState(next)
  var drag by remember { mutableFloatStateOf(0f) }
  val offset by animateFloatAsState(drag, if (drag == 0f) spring(0.86f, 710f) else snap())
  return graphicsLayer { translationX = if (animate) offset else 0f }.pointerInput(Unit) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (back == null && forward == null) return@awaitEachGesture
      val edge = 24.dp.toPx()
      if (down.position.x < edge || down.position.x > size.width - edge) return@awaitEachGesture
      val threshold = minOf(size.width * 0.28f, 124.dp.toPx())
      var horizontal = false
      while (true) {
        val move = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
        val delta = move.position - down.position
        if (!horizontal) {
          if (abs(delta.y) > viewConfiguration.touchSlop || move.isConsumed) break
          if (abs(delta.x) < viewConfiguration.touchSlop * 1.5f) {
            if (!move.pressed) break
            continue
          }
          if (move.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
          if ((delta.x > 0 && back == null) || (delta.x < 0 && forward == null)) break
          horizontal = true
        }
        drag = (delta.x / threshold).coerceIn(-1f, 1f) * 28.dp.toPx()
        move.consume()
        if (!move.pressed) {
          if (abs(delta.x) >= threshold && abs(delta.x) > abs(delta.y) * 2) {
            if (delta.x > 0) back?.invoke() else forward?.invoke()
          }
          break
        }
      }
      drag = 0f
    }
  }
}

@Composable
internal fun History(
  trail: Trail,
  path: String,
  previous: (() -> Unit)?,
  next: (() -> Unit)?,
  open: (String) -> Unit,
  close: () -> Unit,
) {
  val root = Environment.getExternalStorageDirectory().path
  val storage = stringResource(R.string.internal_storage)
  BrowserSheet(stringResource(R.string.folder_history), close) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = { close(); previous?.invoke() }, enabled = previous != null, modifier = Modifier.crystal()) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.folder_previous))
      }
      IconButton(onClick = { close(); next?.invoke() }, enabled = next != null, modifier = Modifier.crystal()) {
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.folder_next))
      }
      TextButton(
        onClick = {
          trail.visits.clear()
          trail.forward.clear()
          close()
        },
        enabled = trail.forward.isNotEmpty() || trail.visits.any { it != path },
      ) {
        Text(stringResource(R.string.clear_history))
      }
    }
    Text(
      stringResource(R.string.history_hint), Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      style = MaterialTheme.typography.bodyMedium, color = FmTextSecondary,
    )
    trail.visits.filterNot { it == path }.forEach { target ->
      SheetAction(
        text = {
          Column {
            Text(if (target == root) storage else File(target).name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (target != root) {
              Text(storage + target.removePrefix(root), style = MaterialTheme.typography.bodySmall,
                color = FmTextSecondary, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            }
          }
        },
        leadingIcon = { Icon(Icons.Rounded.Folder, null) },
        onClick = { close(); open(target) },
      )
    }
  }
}
