package com.local.filemanager.ui.browser

import android.content.Context
import android.view.KeyEvent
import android.view.KeyEvent.*
import android.view.KeyboardShortcutInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R

internal class Bindings(context: Context) {
  private val prefs = context.getSharedPreferences("keys", Context.MODE_PRIVATE)
  private fun code(key: Int, modifiers: Int) = key or (modifiers shl 16)
  private fun code(command: Command) = prefs.getInt(command.name, code(command.key, command.modifiers))
  fun shortcut(context: Context, command: Command): KeyboardShortcutInfo {
    val value = code(command)
    return KeyboardShortcutInfo(context.getString(command.title), value and 65535, value ushr 16)
  }
  fun label(command: Command): String {
    if (!prefs.contains(command.name)) return command.label
    val binding = code(command)
    return listOfNotNull(
      "Ctrl".takeIf { binding and (META_CTRL_ON shl 16) != 0 },
      "Alt".takeIf { binding and (META_ALT_ON shl 16) != 0 },
      "Shift".takeIf { binding and (META_SHIFT_ON shl 16) != 0 },
      keyCodeToString(binding and 65535).removePrefix("KEYCODE_").replace('_', ' ')
    ).joinToString(" + ")
  }

  fun match(event: KeyEvent) = Command.entries.firstOrNull {
    val saved = code(it)
    event.keyCode == (saved and 65535) && event.hasModifiers(saved ushr 16)
  }

  fun record(command: Command, event: KeyEvent): Boolean {
    if (event.keyCode !in KEYCODE_A..KEYCODE_Z && event.keyCode !in KEYCODE_0..KEYCODE_9 &&
      event.keyCode !in KEYCODE_F1..KEYCODE_F12 && event.keyCode != KEYCODE_COMMA) return false
    val mods = event.metaState and (META_CTRL_ON or META_ALT_ON or META_SHIFT_ON)
    if (!event.isCtrlPressed && !event.isAltPressed && event.keyCode !in KEYCODE_F1..KEYCODE_F12) return false
    val existing = match(event)
    if (existing != null && existing != command) return false
    prefs.edit().putInt(command.name, code(event.keyCode, mods)).apply()
    return true
  }
  fun reset() = prefs.edit().clear().apply()
}

@Composable
internal fun BindingsList() {
  val context = LocalContext.current
  val keys = remember { Bindings(context) }
  var revision by remember { mutableIntStateOf(0) }
  var target by remember { mutableStateOf<Command?>(null) }
  var error by remember { mutableStateOf(false) }
  val dialog = androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider
  val window = dialog?.window ?: androidx.activity.compose.LocalActivity.current?.window
  DisposableEffect(target, window) {
    val prior = window?.callback
    val command = target
    val listener = if (prior != null && command != null) object : android.view.Window.Callback by prior {
      override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KEYCODE_BACK) return prior.dispatchKeyEvent(event)
        if (event.action != ACTION_DOWN || event.repeatCount != 0 || isModifierKey(event.keyCode)) return true
        if (event.keyCode == KEYCODE_ESCAPE) target = null
        else if (keys.record(command, event)) { target = null; revision++ }
        else error = true
        return true
      }
    } else null
    if (listener != null && window != null) window.callback = listener
    onDispose { if (window != null && listener != null && window.callback === listener) window.callback = prior }
  }
  Detail(stringResource(R.string.key_hint))
  Detail(stringResource(R.string.drag_tip))
  key(revision) {
    Command.entries.forEach { command ->
      val canChange = command !in listOf(Command.Escape, Command.Peek, Command.ExtendUp, Command.ExtendDown)
      Column(Modifier.fillMaxWidth().clickable(enabled = canChange) {
        target = if (target == command) null else command
        error = false
      }.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(stringResource(command.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
          Text(if (command == target) "…" else keys.label(command), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge)
        }
        if (command == target && error) Text(stringResource(R.string.key_conflict), color = MaterialTheme.colorScheme.error)
      }
    }
  }
  Text(stringResource(R.string.key_reset), Modifier.fillMaxWidth().clickable {
    target = null
    keys.reset()
    revision++
  }.padding(12.dp), color = MaterialTheme.colorScheme.primary)
}
