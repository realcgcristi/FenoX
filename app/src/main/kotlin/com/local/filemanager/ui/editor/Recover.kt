package com.local.filemanager.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.Spinner
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private class Change(val left: Int, val right: Int, var leftEnd: Int, var rightEnd: Int)

private suspend fun compare(before: String, after: String): List<Change> {
  fun String.next(start: Int): Int {
    val end = edge(start + 480)
    for (i in start until end) if (this[i] == '\n') return i + 1
    return end
  }
  val job = currentCoroutineContext()
  val rows = ArrayList<Change>()
  var a = 0
  var b = 0
  while (a < before.length || b < after.length) {
    job.ensureActive()
    var i = before.next(a)
    var j = after.next(b)
    if (i - a != j - b || !before.regionMatches(a, after, b, j - b)) {
      if (j > b && before.next(i) - i == j - b && before.regionMatches(i, after, b, j - b)) j = b
      else if (i > a && after.next(j) - j == i - a && after.regionMatches(j, before, a, i - a)) i = a
      val last = rows.lastOrNull()
      if (last != null && i - last.left <= 384 && j - last.right <= 384) {
        last.leftEnd = i
        last.rightEnd = j
      } else rows += Change(a, b, i, j)
    }
    a = i
    b = j
  }
  return rows
}

@Composable
private fun Comparison(record: Recovery, done: () -> Unit) {
  val left = record.disk ?: record.draft.source
  val before = left.text
  val after = record.draft.value
  val changes by produceState<List<Change>?>(null, record) {
    value = withContext(Dispatchers.Default) { compare(before, after) }
  }
  WindowPrompt(done, { PearlButton(done) { Text(stringResource(R.string.properties_close)) } },
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.compare_text)) }, text = {
      Column(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("− " + stringResource(R.string.images_original) + " · " + left.label(left.format))
        Text("+ " + stringResource(R.string.editor_draft) + " · " + record.draft.source.label(record.draft.output))
        val data = changes
        when {
          data == null -> Spinner()
          data.isEmpty() -> Text(stringResource(R.string.compare_equal))
          else -> LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(data.size) { i ->
              val change = data[i]
              SelectionContainer {
                Column {
                  if (change.leftEnd > change.left) ChangeLine(false, before.substring(change.left, change.leftEnd))
                  if (change.rightEnd > change.right) ChangeLine(true, after.substring(change.right, change.rightEnd))
                }
              }
            }
          }
        }
      }
    })
}

@Composable
internal fun Recover(session: Session, back: () -> Unit) {
  val record = session.recovery
  var comparing by remember(record) { mutableStateOf(false) }
  if (comparing && record != null) {
    Comparison(record) { comparing = false }
    return
  }
  val enabled = !session.busy
  WindowPrompt({ if (enabled) back() },
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.editor_recovery)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(session.original.name)
        if (record == null) Text(stringResource(R.string.editor_draft_bad))
        else {
          if (record.changed) Text(stringResource(R.string.editor_changed))
          PearlButton({ comparing = true }, enabled = enabled) { Text(stringResource(R.string.compare_text)) }
          PearlButton({ session.save(copy = true) }, enabled = enabled) { Text(stringResource(R.string.editor_copy)) }
        }
      }
    },
    confirmButton = {
      if (record != null) ActionButton(session::restore, enabled = enabled) { Text(stringResource(R.string.restore)) }
      else ActionButton(back, enabled = enabled) { Text(stringResource(R.string.rename_cancel)) }
    },
    dismissButton = {
      PearlButton({ session.leave(false) }, enabled = enabled) { Text(stringResource(R.string.editor_discard)) }
    })
}
