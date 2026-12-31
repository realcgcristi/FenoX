package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.WindowPrompt
import org.json.JSONObject
import java.io.File

@Composable
internal fun Workspaces(tabs: Tabs, settings: SettingsStore) {
  var saved by remember { mutableStateOf(settings.workspaces) }
  val spaces = remember(saved) { runCatching { JSONObject(saved) }.getOrElse { JSONObject() } }
  val names = remember(saved) { spaces.keys().asSequence().sortedWith(String.CASE_INSENSITIVE_ORDER).toList() }
  var name by rememberSaveable { mutableStateOf("") }
  var remove by remember { mutableStateOf<String?>(null) }
  var replace by remember { mutableStateOf<String?>(null) }
  fun persist() {
    saved = spaces.toString()
    settings.workspaces = saved
    name = ""
    remove = null
    replace = null
  }
  fun store(key: String) {
    val state = tabs.capture() ?: return
    spaces.put(key, state)
    persist()
  }
  BrowserSheet(stringResource(R.string.workspaces), { tabs.workspaces = false }) {
    Detail(stringResource(R.string.workspace_detail))
    if (tabs.cards().isNotEmpty()) {
      Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EntryField(name, { name = it.take(64) }, Modifier.weight(1f), singleLine = true,
          label = { Text(stringResource(R.string.batch_name)) })
        ActionButton({
          val key = name.trim()
          val existing = names.firstOrNull { it.equals(key, true) }
          if (existing == null) store(key) else replace = existing
        }, enabled = name.isNotBlank()) { Text(stringResource(R.string.editor_save)) }
      }
    }
    names.forEach { key ->
      val item = spaces.optJSONObject(key) ?: return@forEach
      val rows = item.optJSONArray("tabs") ?: return@forEach
      val panes = item.optJSONObject("panes")
      val paths = if (panes == null) (0 until rows.length()).map { rows.getJSONObject(it).getString("path") }
        else listOf(panes.getString("first"), panes.getString("second"))
      val internal = stringResource(R.string.internal_storage)
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
          SheetAction({
            Column {
              Text(key, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Detail(paths.joinToString(" · ") { if (it == tabs.root) internal else File(it).name })
            }
          }, {
            Icon(if (panes == null) Icons.Rounded.Tab else Icons.Rounded.VerticalSplit, null)
          }) { tabs.apply(item) }
        }
        ToolButton({ remove = key }) {
          Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete) + " " + key)
        }
      }
    }
  }
  val key = remove ?: replace ?: return
  val action = if (remove != null) R.string.action_delete else R.string.editor_replace
  fun dismiss() {
    remove = null
    replace = null
  }
  WindowPrompt(::dismiss, title = { Text(stringResource(action) + " “" + key + "”?") },
    confirmButton = {
      ActionButton({
        if (remove == null) store(key) else {
          spaces.remove(key)
          persist()
        }
      }) { Text(stringResource(action)) }
    },
    dismissButton = { PearlButton(::dismiss) { Text(stringResource(R.string.rename_cancel)) } },
  )
}
