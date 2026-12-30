package com.local.filemanager.ui.browser

import android.view.KeyEvent
import android.view.KeyEvent.*
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.local.filemanager.FenoXActivity
import com.local.filemanager.R

internal enum class Command(val key: Int, val title: Int, val label: String, val modifiers: Int = META_CTRL_ON) {
  Search(KEYCODE_F, R.string.search, "Ctrl + F"),
  Select(KEYCODE_A, R.string.select_all, "Ctrl + A"),
  Copy(KEYCODE_C, R.string.action_copy, "Ctrl + C"),
  Cut(KEYCODE_X, R.string.action_cut, "Ctrl + X"),
  Paste(KEYCODE_V, R.string.action_paste_here, "Ctrl + V"),
  Folder(KEYCODE_N, R.string.new_folder, "Ctrl + Shift + N", META_CTRL_ON or META_SHIFT_ON),
  Rename(KEYCODE_F2, R.string.action_rename, "F2", 0),
  Trash(KEYCODE_FORWARD_DEL, R.string.bin_move, "Delete", 0),
  Refresh(KEYCODE_F5, R.string.refresh, "F5", 0),
  Up(KEYCODE_DPAD_UP, R.string.navigate_up, "Alt + ↑", META_ALT_ON),
  Back(KEYCODE_DPAD_LEFT, R.string.folder_previous, "Alt + ←", META_ALT_ON),
  Forward(KEYCODE_DPAD_RIGHT, R.string.folder_next, "Alt + →", META_ALT_ON),
  Tab(KEYCODE_T, R.string.new_tab, "Ctrl + T"),
  Close(KEYCODE_W, R.string.close_tab, "Ctrl + W"),
  Next(KEYCODE_TAB, R.string.next_tab, "Ctrl + Tab"),
  Previous(KEYCODE_TAB, R.string.previous_tab, "Ctrl + Shift + Tab", META_CTRL_ON or META_SHIFT_ON),
  Settings(KEYCODE_COMMA, R.string.settings, "Ctrl + ,"),
  Escape(KEYCODE_ESCAPE, R.string.rename_cancel, "Esc", 0),
}

@Composable
internal fun Shortcuts(handle: (Command) -> Boolean) {
  val activity = LocalActivity.current as? FenoXActivity ?: return
  val latest by rememberUpdatedState(handle)
  LifecycleResumeEffect(key1 = activity) {
    val handler: (KeyEvent) -> Boolean = { event ->
      val command = Command.entries.firstOrNull { it.key == event.keyCode && event.hasModifiers(it.modifiers) }
      command != null && latest(command)
    }
    activity.keys = handler
    onPauseOrDispose { if (activity.keys === handler) activity.keys = null }
  }
}

@Composable
internal fun KeyboardHelp(dismiss: () -> Unit) {
  BrowserSheet(stringResource(R.string.shortcuts), dismiss) {
    @Composable
    fun shortcut(title: Int, keys: String) {
      Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(keys, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
      }
    }
    Command.entries.forEach { shortcut(it.title, it.label) }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    shortcut(R.string.editor_save, "Ctrl + S")
    shortcut(R.string.editor_jump, "Ctrl + G")
    shortcut(R.string.editor_undo, "Ctrl + Z")
    shortcut(R.string.editor_redo, "Ctrl + Y")
    shortcut(R.string.markdown_preview, "Ctrl + Shift + P")
    shortcut(R.string.hex_offset, "Ctrl + G")
  }
}
