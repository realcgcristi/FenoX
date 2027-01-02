package com.local.filemanager.ui.editor

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.available
import com.local.filemanager.ui.home.RiscTitle
import com.local.filemanager.ui.icons.StudioIcon
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun RiscSave(session: Session, file: File, pane: Pane?, close: () -> Unit) {
  val settings = SettingsStore.get(LocalContext.current)
  val root = Environment.getExternalStorageDirectory()
  val opposite = pane?.run { if (book.left == sheet) book.right else book.left }?.file?.parentFile
  val recent by settings.destinations.collectAsState()
  val marks by settings.bookmarks.collectAsState()
  val exclusions by settings.omissions.collectAsState()
  val paused by settings.paused.collectAsState()
  val folders by produceState<List<File>>(emptyList(), file, opposite, recent, marks, exclusions, paused) {
    value = withContext(Dispatchers.IO) {
      val list = linkedSetOf<File>()
      if (opposite != null) list += opposite
      if (settings.recording && !paused) {
        val panes = runCatching { JSONObject(settings.panes) }.getOrNull()
        if (panes != null) for (key in listOf("first", "second")) {
          val path = panes.optString(key)
          if (path.isNotBlank()) list += File(path)
        }
      }
      file.parentFile?.let { list += it }
      if (settings.recording && !paused) for (path in recent + marks) list += File(path)
      list += root
      list.filter { !settings.omitted(it.path) && runCatching { it.available(root) }.getOrDefault(false) }.take(12)
    }
  }
  var choose by remember { mutableStateOf(false) }
  fun save(folder: File) {
    session.save(copy = true, destination = folder)
    close()
  }
  if (choose) {
    Destination(folders.firstOrNull()?.path ?: root.path, { choose = false }) { save(File(it)) }
    return
  }
  Dialog(close) {
    val areas = remember(folders) { mutableMapOf<File, Rect>() }
    val start = remember { mutableStateOf(Offset.Zero) }
    var cursor by remember { mutableStateOf<Offset?>(null) }
    val over = cursor?.let { point -> areas.entries.firstOrNull { it.value.contains(point) }?.key }
    Column(Modifier.widthIn(max = 470.dp).fillMaxWidth().background(Color(0xffdddddd)).border(1.dp, Color.Black).padding(1.dp)) {
      RiscTitle(stringResource(R.string.editor_copy), close)
      Row(Modifier.fillMaxWidth().zIndex(1f).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val label = stringResource(R.string.choose_destination)
        Box(Modifier.size(64.dp).onGloballyPositioned { start.value = it.boundsInWindow().center }
          .pointerInput(folders) {
            detectDragGestures(
              onDragStart = { cursor = start.value },
              onDragCancel = { cursor = null },
              onDragEnd = {
                val point = cursor
                cursor = null
                areas.entries.firstOrNull { point != null && it.value.contains(point) }?.key?.let(::save)
              },
            ) { change, _ ->
              change.consume()
              cursor = start.value + change.position - Offset(size.width / 2f, size.height / 2f)
            }
          }.clickable(onClickLabel = label, role = Role.Button) { choose = true }) {
          StudioIcon(Style.Risc, "edit", Modifier.fillMaxSize().graphicsLayer {
            val delta = cursor?.minus(start.value) ?: Offset.Zero
            translationX = delta.x
            translationY = delta.y
            alpha = if (cursor == null) 1f else .78f
          })
        }
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
          Text(file.name, Modifier.fillMaxWidth().border(1.dp, Color.Black).background(Color.White).padding(5.dp),
            color = Color.Black, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          Text(if (over == null) stringResource(R.string.dual_hint) else stringResource(R.string.file_drop, over.name),
            Modifier.padding(top = 5.dp), color = Color.Black, maxLines = 2, fontSize = 13.sp, lineHeight = 16.sp)
        }
      }
      Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        for (dir in folders) {
          val active = over == dir
          Row(Modifier.fillMaxWidth().padding(bottom = 5.dp).onGloballyPositioned { areas[dir] = it.boundsInWindow() }
            .background(if (active) Color.Black else Color.White).border(1.dp, Color.Black)
            .clickable(onClickLabel = stringResource(R.string.editor_copy), role = Role.Button) { save(dir) }
            .heightIn(min = 54.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioIcon(Style.Risc, if (dir == root) "drive" else "folder", Modifier.size(39.dp))
            val path = if (dir == root) stringResource(R.string.internal_storage) else dir.path.removePrefix(root.path)
            Text(path, Modifier.weight(1f).padding(start = 8.dp), color = if (active) Color.White else Color.Black,
              maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          }
        }
      }
      Text(stringResource(R.string.choose_destination), Modifier.fillMaxWidth().padding(8.dp)
        .background(Color(0xfffaf7c2)).border(1.dp, Color.Black).clickable(role = Role.Button) { choose = true }.padding(9.dp),
        textAlign = TextAlign.Center, color = Color.Black)
    }
  }
}
