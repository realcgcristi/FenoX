package com.local.filemanager.ui.browser

import android.content.ClipData
import android.net.Uri
import android.view.DragAndDropPermissions
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.local.filemanager.FenoXActivity
import com.local.filemanager.R
import com.local.filemanager.attachment
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.Attachment
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.viewer.Preview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun Modifier.outbound(files: List<FileEntry>, review: () -> Unit): Modifier {
  val activity = LocalActivity.current ?: return this
  val view = androidx.compose.ui.platform.LocalView.current
  val colors = MaterialTheme.colorScheme
  val count = stringResource(R.string.selected_count, files.size)
  return combinedClickable(
    enabled = files.isNotEmpty(), role = androidx.compose.ui.semantics.Role.Button,
    onClickLabel = stringResource(R.string.selection_review), onClick = review,
    onLongClickLabel = stringResource(R.string.transfer_copy_to),
    onLongClick = {
      val data = if (files.size > 64 || files.any { it.isDirectory }) null else runCatching {
        val authority = activity.packageName + ".fileprovider"
        val uris = files.map { FileProvider.getUriForFile(activity, authority, File(it.path)) }
        ClipData.newUri(activity.contentResolver, files.first().name, uris.first()).apply {
          for (i in 1 until uris.size) addItem(ClipData.Item(uris[i]))
        }
      }.getOrNull()
      val shadow = object : View.DragShadowBuilder(view) {
        val scale = view.resources.displayMetrics.density
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = scale * 15 }
        val width = (paint.measureText(count) + scale * 40).toInt()
        override fun onProvideShadowMetrics(size: android.graphics.Point, touch: android.graphics.Point) {
          size.set(width, (scale * 68).toInt())
          touch.set(width / 2, size.y)
        }
        override fun onDrawShadow(canvas: android.graphics.Canvas) {
          paint.color = colors.primary.toArgb()
          canvas.drawRoundRect(0f, 0f, width.toFloat(), scale * 42, 16 * scale, 16 * scale, paint)
          paint.color = colors.onPrimary.toArgb()
          canvas.drawText(count, 20 * scale, 26 * scale, paint)
        }
      }
      val flags = if (data == null) 0 else View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
      val payload = Drag(files.map { it.path })
      val clip = data ?: ClipData.newPlainText("", "")
      payload.start(clip)
      if (!view.startDragAndDrop(clip, shadow, payload, flags)) {
        Drag.finish()
        review()
      }
    },
  )
}

private class Offer(val uris: List<Uri>, val permission: DragAndDropPermissions? = null)

@Composable
internal fun imports(path: String, enabled: Boolean, launch: Boolean, finish: () -> Unit): Modifier {
  val activity = LocalActivity.current as? FenoXActivity ?: return Modifier
  var offer by remember(path) { mutableStateOf<Offer?>(null) }
  var hovering by remember(path) { mutableStateOf(false) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
    if (uris.isNotEmpty()) offer = Offer(uris.distinct())
  }
  LaunchedEffect(launch) {
    if (launch) {
      finish()
      picker.launch("*/*")
    }
  }
  val pending = offer
  if (pending != null) {
    DisposableEffect(pending) { onDispose { pending.permission?.release() } }
    val batch by produceState<List<Attachment>?>(null, pending) {
      value = withContext(Dispatchers.IO) {
        runCatching { pending.uris.mapIndexed { i, uri -> activity.attachment(uri, i + 1) } }.getOrDefault(emptyList())
      }
    }
    var failed by remember(pending) { mutableStateOf(false) }
    BrowserSheet(stringResource(R.string.save_to_fenox), { offer = null }) {
      val files = batch
      Detail(path)
      when {
        files == null -> Detail(stringResource(R.string.loading))
        files.isEmpty() -> Detail(stringResource(R.string.share_error))
        else -> {
          Detail(stringResource(R.string.share_note))
          if (failed) Detail(stringResource(R.string.share_error))
          ActionButton({
            val selection = FileClipboardState(ClipboardMode.Copy, files.map { it.name })
            if (TransferService.enqueue(activity, selection, File(path), incoming = files)) offer = null
            else failed = true
          }, modifier = Modifier.fillMaxWidth().padding(10.dp), enabled = enabled) {
            Text(stringResource(R.string.action_paste_here))
          }
          for (file in files.take(40)) {
            Detail(file.name + (file.bytes?.let { " · " + formatSize(it) } ?: ""))
          }
          if (files.size > 40) Detail(stringResource(R.string.selected_count, files.size))
        }
      }
    }
  }
  if (!enabled || pending != null) return Modifier
  val target = remember(activity, path) {
    object : DragAndDropTarget {
      override fun onEntered(event: DragAndDropEvent) { hovering = true }
      override fun onExited(event: DragAndDropEvent) { hovering = false }
      override fun onEnded(event: DragAndDropEvent) { hovering = false }
      override fun onDrop(event: DragAndDropEvent): Boolean {
        hovering = false
        val android = event.toAndroidDragEvent()
        val clip = android.clipData ?: return false
        val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        if (uris.isEmpty() || uris.size != clip.itemCount || uris.any { it.scheme != "content" }) return false
        val permission = runCatching { activity.requestDragAndDropPermissions(android) }.getOrNull()
        offer = Offer(uris.distinct(), permission)
        return true
      }
    }
  }
  val drop = Modifier.dragAndDropTarget({ Drag.read(it.toAndroidDragEvent()) == null && it.toAndroidDragEvent().clipDescription != null }, target)
  if (!hovering) return drop
  return drop.border(3.dp, MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Modifier.mouse(
  focus: () -> Unit, range: () -> Unit, toggle: () -> Unit, menu: () -> Unit,
): Modifier {
  val shift by rememberUpdatedState(range)
  val ctrl by rememberUpdatedState(toggle)
  val right by rememberUpdatedState(menu)
  return onFocusChanged { if (it.isFocused) focus() }.pointerInput(Unit) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.type != PointerEventType.Press || event.changes.firstOrNull()?.type != PointerType.Mouse) continue
        val action = when {
          event.buttons.isSecondaryPressed -> right
          event.keyboardModifiers.isShiftPressed -> shift
          event.keyboardModifiers.isCtrlPressed -> ctrl
          else -> continue
        }
        event.changes.forEach { it.consume() }
        action()
      }
    }
  }
}

@Composable
internal fun SidePreview(entry: FileEntry?, modifier: Modifier, close: () -> Unit, open: (FileEntry) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(modifier.background(colors.surfaceContainerLow).padding(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(entry?.name ?: stringResource(R.string.pane_preview), Modifier.weight(1f),
        maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall)
      ToolButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
    }
    if (entry == null) return@Column
    Box(Modifier.weight(1f)) {
      key(entry.path) { Preview(entry, null, active = false) }
    }
    ActionButton({ open(entry) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.quick_open)) }
  }
}
