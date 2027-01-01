package com.local.filemanager.ui.browser

import android.view.DragEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Paste
import com.local.filemanager.ui.theme.EntryField
import java.io.File
import kotlinx.coroutines.*

internal class Drag(val files: List<String>) {
  private val key = java.util.UUID.randomUUID().toString()
  private val expires = android.os.SystemClock.elapsedRealtime() + 120000L

  fun start(clip: android.content.ClipData) {
    clip.description.extras = android.os.PersistableBundle().apply { putString("fenox.drag", key) }
    pending = this
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (pending === this) pending = null }, 120000L)
  }

  companion object {
    private var pending: Drag? = null

    fun read(event: DragEvent): Drag? {
      (event.localState as? Drag)?.let { return it }
      val active = pending ?: return null
      if (android.os.SystemClock.elapsedRealtime() >= active.expires) return null
      val token = event.clipDescription?.extras?.getString("fenox.drag")
      return active.takeIf { it.key == token }
    }

    fun finish() { pending = null }
  }
}

private class Landing(val path: String?, val spring: (() -> Unit)?, val receive: ((List<String>) -> Unit)?) {
  var bounds: LayoutCoordinates? = null
  var hover by mutableStateOf(false)
  fun area(): Rect? = bounds?.takeIf { it.isAttached }?.boundsInWindow()
}

private class Targets {
  val places = mutableSetOf<Landing>()
  fun hit(x: Float, y: Float, drag: Drag) = places.asSequence()
    .mapNotNull { item -> item.area()?.takeIf { it.contains(Offset(x,y)) }?.let { item to it.width * it.height } }
    .minByOrNull { it.second }?.first?.takeIf { item ->
      item.path == null || drag.files.none { item.path == it || item.path.startsWith("$it/") }
    }
}

private val LocalTargets = staticCompositionLocalOf<Targets?> { null }

@Composable
internal fun Modifier.landing(path: String, spring: (() -> Unit)? = null): Modifier =
  landing(path, spring, null)

@Composable
internal fun Modifier.shelfDrop(receive: (List<String>) -> Unit) = landing(null, null, receive)

@Composable
private fun Modifier.landing(path: String?, spring: (() -> Unit)?, receive: ((List<String>) -> Unit)?): Modifier {
  val registry = LocalTargets.current ?: return this
  val visit by rememberUpdatedState(spring)
  val accept by rememberUpdatedState(receive)
  val place = remember(path, spring == null) {
    Landing(path, if (spring != null) ({ visit?.invoke() }) else null,
      if (receive != null) ({ files -> accept?.invoke(files) }) else null)
  }
  DisposableEffect(place, registry) {
    registry.places.add(place)
    onDispose { registry.places.remove(place) }
  }
  val area = onGloballyPositioned { place.bounds = it }
  return if (place.hover) area.border(2.dp, MaterialTheme.colorScheme.primary) else area
}

@Composable
internal fun DragDestinations(content: @Composable () -> Unit) {
  val activity = LocalActivity.current ?: return content()
  val registry = remember { Targets() }
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val show = LocalPanel.current
  DisposableEffect(activity, registry) {
    val root = activity.findViewById<ViewGroup>(android.R.id.content)
    val layer = View(activity).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    var active: Landing? = null
    var timer: Job? = null
    val position = IntArray(2)
    fun reset() {
      timer?.cancel()
      active?.hover = false
      active = null
    }
    layer.setOnDragListener { view, event ->
      if (event.action == DragEvent.ACTION_DRAG_ENDED) {
        Drag.finish()
        reset()
        return@setOnDragListener true
      }
      val payload = Drag.read(event) ?: return@setOnDragListener false
      when (event.action) {
        DragEvent.ACTION_DRAG_STARTED -> {
          view.getLocationInWindow(position)
          reset()
        }
        DragEvent.ACTION_DRAG_LOCATION -> {
          val hit = registry.hit(position[0] + event.x, position[1] + event.y, payload)
          if (hit !== active) {
            reset()
            active = hit
            hit?.hover = true
            if (hit?.spring != null) timer = scope.launch {
              delay(780)
              if (active == hit && hit in registry.places) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                hit.spring.invoke()
              }
            }
          }
        }
        DragEvent.ACTION_DROP -> {
          val target = registry.hit(position[0] + event.x, position[1] + event.y, payload)
          reset()
          if (target == null) return@setOnDragListener false
          if (target.path == null) target.receive?.invoke(payload.files)
          else show { close -> Drop(payload, target.path, close) }
        }
        DragEvent.ACTION_DRAG_EXITED -> reset()
      }
      true
    }
    root.addView(layer, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    onDispose { reset(); root.removeView(layer) }
  }
  CompositionLocalProvider(LocalTargets provides registry, content = content)
}

@Composable
internal fun Drop(drag: Drag, path: String, close: () -> Unit) {
  val app = LocalContext.current
  fun send(mode: ClipboardMode) {
    val source = FileClipboardState(mode, drag.files)
    val blocked = source.blocked(path)
    if (blocked != null || Paste.request(app, source, File(path)) == null) {
      Toast.makeText(app, blocked ?: R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
    } else close()
  }
  BrowserSheet(stringResource(R.string.selected_count, drag.files.size), close) {
    Detail(drag.files.take(3).joinToString(", ") { File(it).name })
    Detail("→ $path")
    Option(R.string.transfer_copy_to, Icons.Rounded.ContentCopy) { send(ClipboardMode.Copy) }
    Option(R.string.transfer_move_to, Icons.Rounded.DriveFileMove) { send(ClipboardMode.Cut) }
    Option(R.string.delete_cancel, Icons.Rounded.Close, close)
  }
}

@Composable
internal fun Modifier.siblings(path: String, open: (String) -> Unit): Modifier {
  val panel = LocalPanel.current
  val root = android.os.Environment.getExternalStorageDirectory()
  val haptic = LocalHapticFeedback.current
  val visit by rememberUpdatedState(open)
  val area = landing(path)
  if (path == root.path) return area
  return area.pointerInput(path) {
    awaitPointerEventScope {
      while (true) {
        val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
          .changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
        val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
          do {
            val moved = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val change = moved.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
          } while (true)
          true
        }
        if (released == true) continue
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        panel { close -> Siblings(File(path), { visit(it) }, close) }
        do {
          val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
          event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
      }
    }
  }
}

@Composable
private fun Siblings(current: File, open: (String) -> Unit, close: () -> Unit) {
  val parent = current.parentFile ?: return
  val app = LocalContext.current
  var filter by remember { mutableStateOf("") }
  val folders by produceState<List<File>?>(null, parent) {
    value = withContext(Dispatchers.IO) {
      val hidden = SettingsStore.get(app).hidden.value
      parent.listFiles()?.filter {
        it.isDirectory && (hidden || !it.name.startsWith('.')) && !Trash.reserved(it.path) &&
          !FileOperations.staging(it.path) && runCatching { it.canonicalFile == it }.getOrDefault(false)
      }?.sortedBy { it.name.lowercase() }.orEmpty()
    }
  }
  BrowserSheet(folderLabel(parent), close) {
    val choices = folders
    if (choices == null) Detail(stringResource(R.string.loading)) else {
      if (choices.size > 8) EntryField(filter, { filter = it }, Modifier.fillMaxWidth(),
        singleLine = true, label = { Text(stringResource(R.string.search)) })
      LazyColumn(Modifier.heightIn(max = 360.dp)) {
        items(choices.filter { it.name.contains(filter, true) }, key = { it.path }) { file ->
          SheetAction({ Text(file.name) }, {
            androidx.compose.material3.Icon(if (file == current) Icons.Rounded.Check else Icons.Rounded.Folder, null)
          }) { close(); if (file != current) open(file.path) }
        }
      }
    }
  }
}
