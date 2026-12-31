package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.FolderSync
import com.local.filemanager.data.SyncChange
import com.local.filemanager.data.SyncPlan
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.FmCardBg
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Review(plan: SyncPlan, direction: Boolean?) {
  val conflicts = ArrayList<SyncChange>()
  val copies = ArrayList<SyncChange>()
  var updates = 0

  init {
    for (change in plan.changes) {
      val reverse = direction != null && direction != change.forward
      when {
        change.conflict || reverse && change.previous != null -> conflicts.add(change)
        !reverse -> {
          copies.add(change)
          if (change.previous != null) updates++
        }
      }
    }
  }
}

@Composable
internal fun SyncDialog(first: String, second: String, hidden: Boolean, refresh: () -> Unit, dismiss: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var sync by remember { mutableStateOf<FolderSync?>(null) }
  var plan by remember { mutableStateOf<SyncPlan?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var visited by remember { mutableIntStateOf(0) }
  var direction by remember { mutableStateOf<Boolean?>(true) }
  var replace by remember(direction) { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf(0 to "") }
  var finished by remember { mutableStateOf<Pair<Int, Int>?>(null) }
  val review = remember(plan, direction) { plan?.let { Review(it, direction) } }
  val count = if (review == null) 0 else review.copies.size - if (replace) 0 else review.updates
  val root = Environment.getExternalStorageDirectory().path
  val aqua = LocalAqua.current
  val shape = if (aqua) RoundedCornerShape(7.dp) else MaterialTheme.shapes.extraLarge
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val dates = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
  val running = job != null
  val complete = finished

  LaunchedEffect(first, second, hidden) {
    when {
      first.equals(second, true) || first.startsWith("$second/", true) || second.startsWith("$first/", true) ->
        error = R.string.dual_same
      TransferService.inUse(first) || TransferService.inUse(second) -> error = R.string.clipboard_busy
      else -> try {
        val (engine, result) = withContext(Dispatchers.IO) {
          val engine = FolderSync(File(first), File(second), hidden, TransferService::inUse)
          engine to engine.compare { visited = it }
        }
        sync = engine
        plan = result
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        error = R.string.folder_unreadable
      }
    }
  }

  fun start() {
    val engine = sync ?: return
    val rows = review?.copies ?: return
    if (job != null) return
    job = scope.launch {
      try {
        val skipped = withContext(Dispatchers.IO) {
          val selected = if (replace) rows else rows.filter { it.previous == null }
          engine.apply(selected, FileRepository(context)) { index, name -> progress = index to name }
        }
        finished = (count - skipped) to skipped
      } catch (cancel: CancellationException) {
        error = R.string.transfer_cancelled
        throw cancel
      } catch (_: Exception) {
        error = R.string.storage_failed
      } finally {
        job = null
        refresh()
      }
    }
  }

  fun close() {
    if (running) job?.cancel() else dismiss()
  }

  Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      modifier = Modifier.padding(16.dp).widthIn(max = 600.dp).fillMaxWidth().popup(shape),
      shape = shape, color = FmCardBg.panel(),
    ) {
      Column(if (aqua) Modifier else Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (aqua) AquaTitle(stringResource(R.string.sync_folders))
        else Text(stringResource(R.string.sync_folders), style = type.headlineSmall)
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = if (aqua) 14.dp else 0.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)) {
          item {
            Text("A   " + first.removePrefix(root).ifEmpty { "/" }, style = type.bodyMedium)
            Text("B   " + second.removePrefix(root).ifEmpty { "/" }, style = type.bodyMedium)
          }
          when {
            error != 0 -> item { Text(stringResource(error)) }
            complete != null -> item {
              Text(pluralStringResource(R.plurals.paste_copied_done, complete.first, complete.first))
              if (complete.second > 0) Text(stringResource(R.string.storage_skipped, complete.second))
            }
            running -> item {
              LinearProgressIndicator(Modifier.fillMaxWidth())
              Text(stringResource(R.string.transfer_progress, progress.first.coerceAtLeast(1), count))
              Text(progress.second, style = type.bodySmall)
            }
            review == null -> item {
              LinearProgressIndicator(Modifier.fillMaxWidth())
              Text(stringResource(R.string.storage_checking))
              if (visited > 0) Text(pluralStringResource(R.plurals.items_count, visited, visited), style = type.bodySmall)
            }
            else -> {
              item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  for (value in listOf(true, false, null)) {
                    FilterChip(
                      selected = direction == value,
                      onClick = { direction = value },
                      modifier = Modifier.crystal(RoundedCornerShape(12.dp)),
                      label = { Text(when (value) {
                        true -> "A → B"
                        false -> "B → A"
                        null -> stringResource(R.string.sync_both)
                      }) },
                    )
                  }
                }
                if (plan?.changes?.isEmpty() == true && plan?.skipped == 0) {
                  Text(stringResource(R.string.sync_equal))
                } else {
                  Text(stringResource(R.string.sync_review), style = type.bodySmall, color = colors.onSurfaceVariant)
                  Text(
                    stringResource(R.string.sync_new) + " " + (review.copies.size - review.updates) +
                      " · " + stringResource(R.string.sync_conflicts) + " " + review.conflicts.size,
                    style = type.titleSmall, modifier = Modifier.padding(top = 8.dp),
                  )
                  if (review.updates > 0) Row(
                    Modifier.fillMaxWidth().toggleable(replace, role = Role.Checkbox, onValueChange = { replace = it }),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Checkbox(replace, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text(stringResource(R.string.sync_update) + " · " + review.updates, style = type.bodyMedium)
                  }
                  val skipped = plan?.skipped ?: 0
                  if (skipped > 0) Text(stringResource(R.string.storage_skipped, skipped), style = type.bodySmall)
                }
              }
              items(review.copies) { row ->
                val old = row.previous
                val selected = old == null || replace
                val directionLabel = if (row.forward) "A → B" else "B → A"
                val name = if (row.source.folder) row.path + "/" else row.path
                Text(
                  "$directionLabel   $name", style = type.bodyMedium,
                  color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                )
                if (!row.source.folder) Text(
                  if (old == null) formatSize(row.source.bytes)
                  else dates.format(Date(old.modified)) + " → " + dates.format(Date(row.source.modified)),
                  style = type.bodySmall, color = colors.onSurfaceVariant,
                )
              }
              if (review.conflicts.isNotEmpty()) item {
                Text(stringResource(R.string.sync_conflicts), style = type.titleSmall)
              }
              items(review.conflicts) { Text(it.path, style = type.bodyMedium, color = colors.error) }
            }
          }
        }
        Row(Modifier.fillMaxWidth().padding(if (aqua) 10.dp else 0.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
          TextButton(modifier = Modifier.crystal(), onClick = ::close) {
            Text(stringResource(if (error != 0 || complete != null || review != null && !running && count == 0 && review.updates == 0)
              R.string.properties_close else R.string.rename_cancel))
          }
          if (!running && complete == null && error == 0 && review != null && (count > 0 || review.updates > 0)) {
            ActionButton(onClick = ::start, enabled = count > 0) {
              Text(stringResource(R.string.sync_folders) + " · " + count, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}
