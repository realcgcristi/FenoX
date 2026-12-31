package com.local.filemanager.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.AquaCheck
import com.local.filemanager.ui.theme.MenuEntry
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup

internal data class Match(val exact: Boolean = false, val whole: Boolean = false) {
  private fun word(code: Int) = Character.isLetterOrDigit(code) || when (Character.getType(code)) {
    Character.CONNECTOR_PUNCTUATION.toInt(), Character.NON_SPACING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt() -> true
    else -> false
  }

  fun next(value: String, query: String, from: Int, reverse: Boolean = false): Int {
    if (query.isEmpty()) return -1
    var index = from
    while (true) {
      val at = if (reverse) value.lastIndexOf(query, index, ignoreCase = !exact)
      else value.indexOf(query, index, ignoreCase = !exact)
      if (!whole || at < 0) return at
      val end = at + query.length
      if ((at == 0 || !word(value.codePointBefore(at))) &&
        (end == value.length || !word(value.codePointAt(end)))) return at
      index = at + if (reverse) -1 else 1
    }
  }
}

@Composable
internal fun Precision(flags: Match, set: (Match) -> Unit) {
  var options by remember { mutableStateOf(false) }
  val active = flags.exact || flags.whole
  Box {
    ToolButton({ options = true }, Modifier.crystal(selected = active)) {
      Icon(Icons.Rounded.Tune, stringResource(R.string.more_options),
        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ActionMenu(options, { options = false }) {
      MenuEntry(text = { Text(stringResource(R.string.editor_case)) },
        trailingIcon = { AquaCheck(flags.exact, null) }, onClick = { set(flags.copy(exact = !flags.exact)) })
      MenuEntry(text = { Text(stringResource(R.string.editor_word)) },
        trailingIcon = { AquaCheck(flags.whole, null) }, onClick = { set(flags.copy(whole = !flags.whole)) })
    }
  }
}

@Composable
private fun Choice(label: String, selected: Boolean, click: () -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = click),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    AquaCheck(selected, null)
    Text(label)
  }
}

@Composable
internal fun Reopen(cancel: () -> Unit, select: (Encoding) -> Unit) {
  WindowPrompt(cancel, { PearlButton(cancel) { Text(stringResource(R.string.rename_cancel)) } },
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.editor_reopen)) }, text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Encoding.entries.filter { it.prefix.isEmpty() }.forEach { codec ->
          MenuEntry(text = { Text(codec.label) }, onClick = { select(codec) })
        }
      }
    })
}

@Composable
internal fun FormatPicker(source: Document, output: Format, cancel: () -> Unit, save: (Format) -> Unit) {
  var next by remember(output) { mutableStateOf(output) }
  WindowPrompt(cancel, { ActionButton({ save(next) }) { Text(stringResource(android.R.string.ok)) } },
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    dismissButton = { PearlButton(cancel) { Text(stringResource(R.string.rename_cancel)) } },
    title = { Text(stringResource(R.string.editor_format)) }, text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.editor_charset), style = MaterialTheme.typography.titleSmall)
        Encoding.entries.forEach { codec ->
          Choice(codec.label, next.encoding == codec) { next = next.copy(encoding = codec) }
        }
        Text(stringResource(R.string.editor_endings), style = MaterialTheme.typography.titleSmall)
        Choice(stringResource(R.string.images_original) + " · " + source.lines, next.ending == null) {
          next = next.copy(ending = null)
        }
        Ending.entries.filter { it.name != source.lines }.forEach { ending ->
          Choice(ending.name, next.ending == ending) { next = next.copy(ending = ending) }
        }
      }
    })
}

@Composable
internal fun ChangeLine(added: Boolean, text: String, prefix: String = "", suffix: String = "") {
  val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
  val color = when {
    added -> if (dark) Color(0xFF98DCAF) else Color(0xFF146530)
    else -> if (dark) Color(0xFFFFB4B1) else Color(0xFF992522)
  }
  Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(if (added) "+" else "−", color = color)
    Text(buildAnnotatedString {
      append(prefix)
      withStyle(SpanStyle(color = color, background = color.copy(alpha = .13f))) { append(text) }
      append(suffix)
    }, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
      textDirection = TextDirection.ContentOrLtr))
  }
}

internal fun String.edge(at: Int): Int {
  val index = at.coerceIn(0, length)
  return if (index > 0 && getOrNull(index)?.isLowSurrogate() == true) index - 1 else index
}

@Composable
internal fun PreviewChanges(
  source: String, hits: IntArray, query: String, replacement: String, cancel: () -> Unit, apply: () -> Unit,
) {
  WindowPrompt(cancel, { ActionButton(apply) { Text(stringResource(R.string.editor_all)) } },
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    dismissButton = { PearlButton(cancel) { Text(stringResource(R.string.rename_cancel)) } },
    title = { Text(stringResource(R.string.editor_all) + " · " + hits.size) }, text = {
      LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(hits.size) { i ->
          val start = hits[i]
          val end = start + query.length
          val before = source.substring(source.edge(start - 30), start).substringAfterLast('\n')
          val after = source.substring(end, source.edge(end + 30)).substringBefore('\n')
          SelectionContainer {
            Column {
              ChangeLine(false, source.substring(start, end), before, after)
              ChangeLine(true, replacement, before, after)
            }
          }
        }
      }
    })
}
