package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.Undo
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.CopyGlyph
import com.local.filemanager.ui.icons.CutGlyph
import com.local.filemanager.ui.icons.RenameGlyph
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

internal suspend fun SnackbarHostState.restore(context: Context, action: Undo.Action) {
  val done = Undo.restore(context, action) == action.changes.size
  showSnackbar(context.getString(if (done) R.string.undo_done else R.string.undo_changed))
}

@Composable
private fun Undo.Action.label(): String {
  val count = changes.size
  val label = when (kind) {
    Undo.Kind.Copy -> pluralStringResource(R.plurals.paste_copied_done, count, count)
    Undo.Kind.Move -> pluralStringResource(R.plurals.paste_moved_done, count, count)
    Undo.Kind.Rename -> stringResource(R.string.batch_done, count)
  }
  val replaced = changes.count { it.backup != null }
  return if (replaced == 0) label else label + " · " + stringResource(R.string.editor_replace) + " × " + replaced
}

@Composable
internal fun UndoHistory(hidden: Boolean, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  val settings = com.local.filemanager.data.SettingsStore.get(context)
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val history by produceState<List<Undo.Action>?>(null, revision, hidden, omissions) {
    value = null
    value = withContext(Dispatchers.IO) {
      Undo.list(context).filter { action ->
        action.changes.none { settings.omitted(it.before) || settings.omitted(it.after) ||
          !hidden && ("/." in it.before || "/." in it.after) }
      }
    }
  }
  var selected by remember(omissions, hidden) { mutableStateOf<Undo.Action?>(null) }
  var busy by remember { mutableStateOf(false) }
  var complete by remember { mutableStateOf<Boolean?>(null) }
  BrowserSheet(stringResource(R.string.undo_history), dismiss) {
    val actions = history
    if (busy || actions == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    complete?.let { success ->
      Text(
        stringResource(if (success) R.string.undo_done else R.string.undo_changed),
        Modifier.padding(horizontal = 14.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
      )
    }
    if (actions != null && actions.isEmpty() && complete == null) Detail(stringResource(R.string.undo_empty))
    if (!actions.isNullOrEmpty()) {
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(actions) { index, action ->
          val tint = if (LocalAqua.current) Modifier.background(finderStripe(index)) else Modifier
          Box(tint) {
            SheetAction(
              text = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text(action.label() + " · " + dates.format(Date(action.time)), style = MaterialTheme.typography.titleSmall)
                  Text(
                    action.changes.first().after, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                  )
                }
              },
              leadingIcon = {
                when (action.kind) {
                  Undo.Kind.Copy -> CopyGlyph()
                  Undo.Kind.Move -> CutGlyph()
                  Undo.Kind.Rename -> RenameGlyph()
                }
              },
              onClick = { if (!busy) selected = action },
            )
          }
        }
      }
      TextButton(
        enabled = !busy,
        onClick = {
          busy = true
          scope.launch {
            withContext(Dispatchers.IO) { Undo.clear(context) }
            dismiss()
          }
        },
      ) { Text(stringResource(R.string.clear_history)) }
    }
  }
  selected?.let { action ->
    val queue by TransferService.queue.collectAsStateWithLifecycle()
    val checks by produceState<Map<Undo.Change, Undo.Eligibility>?>(null, action, revision, queue) {
      value = null
      value = withContext(Dispatchers.IO) { Undo.review(action) }
    }
    val eligible = remember(checks) { checks.orEmpty().filterValues { it == Undo.Eligibility.Ready }.keys }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { selected = null },
      title = { Text(action.label()) },
      text = {
        val copy = action.kind == Undo.Kind.Copy
        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          item { Text(stringResource(if (copy) R.string.undo_copy else R.string.undo_return)) }
          if (checks == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
          if (action.changes.any { it.backup != null }) item { Text(stringResource(R.string.undo_replaced)) }
          items(action.changes) { change ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(if (change.backup == null) change.after else stringResource(R.string.trash_restore_item, change.after),
                style = MaterialTheme.typography.titleSmall)
              if (!copy) Text(change.before, style = MaterialTheme.typography.bodySmall)
              checks?.get(change)?.let { status ->
                val message = when (status) {
                  Undo.Eligibility.Ready -> R.string.undo_ready
                  Undo.Eligibility.Occupied -> R.string.batch_conflict
                  Undo.Eligibility.Busy -> R.string.clipboard_busy
                  Undo.Eligibility.MissingBackup -> R.string.undo_missing
                  Undo.Eligibility.Changed -> R.string.transfer_changed
                }
                Text(stringResource(message), style = MaterialTheme.typography.labelMedium,
                  color = if (status == Undo.Eligibility.Ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
              }
            }
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { selected = null }) { Text(stringResource(R.string.delete_cancel)) }
      },
      confirmButton = {
        ActionButton(enabled = eligible.isNotEmpty(), onClick = {
          selected = null
          busy = true
          complete = null
          scope.launch {
            complete = Undo.restore(context, action, eligible) == action.changes.size
            busy = false
          }
        }) {
          val count = if (eligible.size == action.changes.size || checks == null) "" else " (" + eligible.size + ")"
          Text(stringResource(R.string.editor_undo) + count)
        }
      },
    )
  }
}
