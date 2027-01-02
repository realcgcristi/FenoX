package com.local.filemanager.ui.browser

import android.view.KeyEvent
import android.view.KeyEvent.*
import android.view.KeyboardShortcutGroup
import android.view.Menu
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
import android.view.Window
import com.local.filemanager.R

internal enum class Command(val key: Int, val title: Int, val label: String, val modifiers: Int = META_CTRL_ON) {
  ExtendUp(KEYCODE_DPAD_UP, R.string.keyboard_extend, "Shift + ↑", META_SHIFT_ON),
  ExtendDown(KEYCODE_DPAD_DOWN, R.string.keyboard_extend, "Shift + ↓", META_SHIFT_ON),
  Pane(KEYCODE_P, R.string.pane_preview, "Alt + P", META_ALT_ON),
  Actions(KEYCODE_K, R.string.home_actions, "Ctrl + K"),
  Peek(KEYCODE_SPACE, R.string.quick_look, "Space", 0),
  Window(KEYCODE_N, R.string.folder_window, "Ctrl + N"),
  Search(KEYCODE_F, R.string.search, "Ctrl + F"),
  Select(KEYCODE_A, R.string.select_all, "Ctrl + A"),
  Copy(KEYCODE_C, R.string.action_copy, "Ctrl + C"),
  Cut(KEYCODE_X, R.string.action_cut, "Ctrl + X"),
  Paste(KEYCODE_V, R.string.action_paste_here, "Ctrl + V"),
  Undo(KEYCODE_Z, R.string.undo_history, "Ctrl + Z"),
  Folder(KEYCODE_N, R.string.new_folder, "Ctrl + Shift + N", META_CTRL_ON or META_SHIFT_ON),
  Rename(KEYCODE_F2, R.string.action_rename, "F2", 0),
  Trash(KEYCODE_FORWARD_DEL, R.string.bin_move, "Delete", 0),
  Refresh(KEYCODE_F5, R.string.refresh, "F5", 0),
  Up(KEYCODE_DPAD_UP, R.string.navigate_up, "Alt + ↑", META_ALT_ON),
  Back(KEYCODE_DPAD_LEFT, R.string.folder_previous, "Alt + ←", META_ALT_ON),
  Forward(KEYCODE_DPAD_RIGHT, R.string.folder_next, "Alt + →", META_ALT_ON),
  Tab(KEYCODE_T, R.string.new_tab, "Ctrl + T"),
  Reopen(KEYCODE_T, R.string.tab_reopen, "Ctrl + Shift + T", META_CTRL_ON or META_SHIFT_ON),
  Private(KEYCODE_P, R.string.tab_private, "Ctrl + Shift + P", META_CTRL_ON or META_SHIFT_ON),
  Close(KEYCODE_W, R.string.close_tab, "Ctrl + W"),
  Next(KEYCODE_TAB, R.string.next_tab, "Ctrl + Tab"),
  Previous(KEYCODE_TAB, R.string.previous_tab, "Ctrl + Shift + Tab", META_CTRL_ON or META_SHIFT_ON),
  Settings(KEYCODE_COMMA, R.string.settings, "Ctrl + ,"),
  Escape(KEYCODE_ESCAPE, R.string.rename_cancel, "Esc", 0),
}

@Composable
internal fun Shortcuts(available: (Command) -> Boolean = { it == Command.Actions },
  modal: ((KeyEvent) -> Boolean)? = null, handle: (Command) -> Boolean) {
  val window = LocalActivity.current?.window ?: return
  val keys = remember(window) { Bindings(window.context) }
  val latest by rememberUpdatedState(handle)
  val mode by rememberUpdatedState(modal)
  val enabled by rememberUpdatedState(available)
  LifecycleResumeEffect(window) {
    val previous = window.callback
    val callback = object : Window.Callback by previous {
      private var previewed = -1L
      private var forwarded = -1L
      override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        previous.onProvideKeyboardShortcuts(data, menu, deviceId)
        val commands = Command.entries.filter(enabled).map { keys.shortcut(window.context, it) }
        if (commands.isNotEmpty()) data.add(KeyboardShortcutGroup(window.context.getString(R.string.app_name), commands))
      }

      override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == ACTION_DOWN && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
          mode?.invoke(event) == true) return true
        if (event.keyCode == KEYCODE_SPACE && event.hasNoModifiers()) {
          if (forwarded == event.downTime) return previous.dispatchKeyEvent(event)
          if (event.action == ACTION_DOWN && event.repeatCount == 0 && previous.dispatchKeyEvent(event)) {
            forwarded = event.downTime
            return true
          }
        }
        if (event.keyCode == KEYCODE_SPACE && event.hasNoModifiers() && event.action == ACTION_UP) {
          if (previewed == event.downTime) return true
          if (!event.isCanceled && latest(Command.Peek)) return true
        }
        if (event.action == ACTION_DOWN && event.repeatCount == 0) {
          val command = keys.match(event)
          if (command != null && latest(command)) {
            if (command == Command.Peek) previewed = event.downTime
            return true
          }
        }
        if (event.keyCode == KEYCODE_SPACE && event.hasNoModifiers() &&
          event.action == ACTION_DOWN && event.repeatCount == 0) return false
        return previous.dispatchKeyEvent(event)
      }
    }
    window.callback = callback
    onPauseOrDispose { if (window.callback === callback) window.callback = previous }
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
    BindingsList()
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    shortcut(R.string.editor_save, "Ctrl + S")
    shortcut(R.string.editor_jump, "Ctrl + G")
    shortcut(R.string.editor_undo, "Ctrl + Z")
    shortcut(R.string.editor_redo, "Ctrl + Y")
    shortcut(R.string.markdown_preview, "Ctrl + Shift + P")
    shortcut(R.string.hex_offset, "Ctrl + G")
    Detail(stringResource(R.string.file_drag))
  }
}
