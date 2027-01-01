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
import androidx.compose.runtime.key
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
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.OverBudget
import com.local.filemanager.data.SyncPair
import com.local.filemanager.data.SyncPairs
import com.local.filemanager.data.ancestor
import com.local.filemanager.data.FolderSync
import com.local.filemanager.data.SyncChange
import com.local.filemanager.data.SyncPlan
import com.local.filemanager.data.SyncTotals
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.FmCardBg
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Review(plan: SyncPlan, direction: Boolean?) {
  val conflicts = ArrayList<SyncChange>()
  val moves = ArrayList<SyncChange>()
  val copies = ArrayList<SyncChange>()
  var updates = 0

  init {
    for (change in plan.changes) {
      val reverse = direction != null && direction != change.forward
      when {
        change.moved != null -> moves.add(change)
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
  var current by remember(first, second, hidden) { mutableStateOf<SyncPair?>(null) }
  var editing by remember { mutableStateOf<SyncPair?>(null) }
  var failed by remember { mutableStateOf(false) }
  LaunchedEffect(first, second, hidden) {
    val result = withContext(Dispatchers.IO) {
      runCatching { SyncPairs.get(context).list(hidden).find { it.first == first && it.second == second } }
    }
    failed = result.isFailure
    current = result.getOrNull() ?: SyncPair(first, second, hidden)
  }
  val pair = current ?: return
  val draft = editing
  when {
    failed -> BrowserSheet(stringResource(R.string.sync_folders), dismiss) { Detail(stringResource(R.string.storage_failed)) }
    draft != null -> PairSettings(draft, hidden, { editing = null }, refresh) {
      current = it
      editing = null
    }
    else -> key(pair) { Comparison(pair, { editing = pair.copy(forward = it) }, refresh, dismiss) }
  }
}

@Composable
private fun Comparison(pair: SyncPair, settings: (Boolean?) -> Unit, refresh: () -> Unit, dismiss: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val book = remember(context) { SyncPairs.get(context) }
  val first = pair.first
  val second = pair.second
  val scope = rememberCoroutineScope()
  var sync by remember { mutableStateOf<FolderSync?>(null) }
  var plan by remember { mutableStateOf<SyncPlan?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var visited by remember { mutableIntStateOf(0) }
  var direction by remember { mutableStateOf(pair.forward) }
  var replace by remember(direction) { mutableStateOf(false) }
  var filtered by remember { mutableStateOf(false) }
  var excluded by remember(direction) { mutableStateOf(emptySet<String>()) }
  var job by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf(0 to "") }
  var finished by remember { mutableStateOf<SyncTotals?>(null) }
  val review = remember(plan, direction) { plan?.let { Review(it, direction) } }
  var choices by remember(review) { mutableStateOf(emptyMap<String, SyncChange>()) }
  fun pick(row: SyncChange, choice: SyncChange?) {
    choices = if (choice == null) choices - row.path else choices + (row.path to choice)
  }
  val chosen = remember(review, replace, excluded, choices) {
    review?.copies.orEmpty().filter {
      (replace || it.previous == null) && it.path !in excluded && it.path.ancestor(excluded) == null
    } + choices.values.filter { it.path.ancestor(excluded) == null }
  }
  val enabled = remember(chosen) { chosen.toHashSet() }
  val count = chosen.size
  val projected = remember(chosen, plan) { plan?.projected(chosen) ?: 0L }
  val full = pair.budget > 0 && projected > pair.budget
  val root = Environment.getExternalStorageDirectory().path
  val aqua = LocalAqua.current
  val shape = if (aqua) RoundedCornerShape(7.dp) else MaterialTheme.shapes.extraLarge
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val dates = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
  val running = job != null
  val complete = finished

  LaunchedEffect(pair) {
    when {
      first.equals(second, true) || first.startsWith("$second/", true) || second.startsWith("$first/", true) ->
        error = R.string.dual_same
      TransferService.inUse(first) || TransferService.inUse(second) -> error = R.string.clipboard_busy
      else -> try {
        val (engine, result) = withContext(Dispatchers.IO) {
          book.preview(pair) { visited = it }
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
    val snapshot = plan ?: return
    if (job != null) return
    job = scope.launch {
      try {
        finished = withContext(Dispatchers.IO) {
          book.apply(pair, engine, snapshot, chosen) { index, name -> progress = index to name }
        }
      } catch (cancel: CancellationException) {
        error = R.string.transfer_cancelled
        throw cancel
      } catch (_: OverBudget) {
        error = R.string.sync_over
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
          if (!aqua) Text(stringResource(R.string.sync_folders), Modifier.weight(1f), style = type.titleLarge)
          TextButton(enabled = !running, onClick = { settings(direction) }) { Text(stringResource(R.string.sync_pairs)) }
        }
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = if (aqua) 14.dp else 0.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)) {
          item {
            Text("A   " + first.removePrefix(root).ifEmpty { "/" }, style = type.bodyMedium)
            Text("B   " + second.removePrefix(root).ifEmpty { "/" }, style = type.bodyMedium)
          }
          when {
            error != 0 -> item { Text(stringResource(error)) }
            complete != null -> item {
              Text(syncCounts(complete.copied, complete.moved))
              if (complete.skipped > 0) Text(stringResource(R.string.storage_skipped, complete.skipped))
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
                  for (value in if (pair.budget > 0) listOf(true) else listOf(true, false, null)) {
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
                if (pair.budget > 0) {
                  Text(formatSize(projected) + " / " + formatSize(pair.budget), style = type.titleSmall)
                  if (full) Text(stringResource(R.string.sync_over), style = type.bodySmall, color = colors.error)
                }
                val omitted = plan?.filtered.orEmpty()
                if (omitted.isNotEmpty()) TextButton({ filtered = !filtered }) {
                  Text(stringResource(R.string.sync_filtered, omitted.size))
                }
                if (plan?.changes?.isEmpty() == true && plan?.skipped == 0 && omitted.isEmpty()) {
                  Text(stringResource(R.string.sync_equal))
                } else {
                  val manual = review.conflicts.isNotEmpty() || review.moves.isNotEmpty()
                  Text(stringResource(if (manual) R.string.pair_review else R.string.sync_review),
                    style = type.bodySmall, color = colors.onSurfaceVariant)
                  Text(
                    stringResource(R.string.sync_new) + " " + (review.copies.size - review.updates) +
                      (if (review.moves.isEmpty()) "" else " · " + stringResource(R.string.timeline_moved) + " " + review.moves.size) +
                      " · " + stringResource(R.string.sync_conflicts) + " " + review.conflicts.size,
                    style = type.titleSmall, modifier = Modifier.padding(top = 8.dp),
                  )
                  if (review.updates > 0) Row(
                    Modifier.fillMaxWidth().toggleable(replace, role = Role.Checkbox, onValueChange = { replace = it }),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Checkbox(replace, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Text(stringResource(R.string.sync_changed) + " · " + review.updates, style = type.bodyMedium)
                  }
                  val skipped = plan?.skipped ?: 0
                  if (skipped > 0) Text(stringResource(R.string.storage_skipped, skipped), style = type.bodySmall)
                }
              }
              if (filtered) items(plan?.filtered.orEmpty()) { path ->
                Text(path, style = type.bodySmall, color = colors.onSurfaceVariant)
              }
              if (review.moves.isNotEmpty()) item {
                Text(stringResource(R.string.timeline_moved), style = type.titleSmall)
              }
              items(review.moves) { row ->
                val old = checkNotNull(row.moved)
                val selected = row in enabled
                val allowed = (direction == null || direction == row.forward) && row.path.ancestor(excluded) == null
                Column(Modifier.fillMaxWidth()) {
                  Text(row.path, style = type.bodyMedium)
                  Text(stringResource(R.string.growth_moved, old.path) + " · " + formatSize(row.source.bytes),
                    style = type.bodySmall, color = colors.onSurfaceVariant)
                  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!selected, { pick(row, null) }, { Text(stringResource(R.string.paste_skip)) })
                    FilterChip(selected, { pick(row, row) }, {
                      Text(stringResource(R.string.move_here) + if (row.forward) " · A → B" else " · B → A")
                    }, enabled = allowed)
                  }
                }
              }
              items(review.copies) { row ->
                val old = row.previous
                val selected = row in enabled
                val directionLabel = if (row.forward) "A → B" else "B → A"
                val name = if (row.source.folder) row.path + "/" else row.path
                Row(Modifier.fillMaxWidth().toggleable(selected, enabled = (old == null || replace) &&
                  row.path.ancestor(excluded) == null, role = Role.Checkbox) {
                  excluded = if (it) excluded - row.path else excluded + row.path
                }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(selected, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                  Column {
                    Text("$directionLabel   $name", style = type.bodyMedium,
                      color = if (selected) colors.onSurface else colors.onSurfaceVariant)
                    if (!row.source.folder) Text(
                      if (old == null) formatSize(row.source.bytes)
                      else dates.format(Date(old.modified)) + " → " + dates.format(Date(row.source.modified)),
                      style = type.bodySmall, color = colors.onSurfaceVariant)
                  }
                }
              }
              if (review.conflicts.isNotEmpty()) item {
                Text(stringResource(R.string.sync_conflicts), style = type.titleSmall)
              }
              items(review.conflicts) { change ->
                Text(change.path, style = type.bodyMedium, color = colors.error)
                if (change.independent) Text(stringResource(R.string.sync_independent), style = type.labelLarge)
                val sides = if (change.forward) listOf(change.source, change.previous) else listOf(change.previous, change.source)
                for ((i, file) in sides.withIndex()) {
                  val label = when {
                    file == null -> stringResource(R.string.folder_lost)
                    file.folder -> stringResource(R.string.properties_type_folder)
                    else -> formatSize(file.bytes) + " · " + dates.format(Date(file.modified))
                  }
                  Text((if (i == 0) "A   " else "B   ") + label, style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                val allowed = change.path.ancestor(excluded) == null
                val choice = choices[change.path]?.takeIf { allowed }
                val primary = direction ?: true
                if (change.can(true) || change.can(false)) {
                  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(choice == null, { pick(change, null) }, { Text(stringResource(R.string.paste_skip)) })
                    for (side in listOf(true, false)) {
                      if (change.can(side) && (direction == null || direction == side)) FilterChip(
                        choice != null && choice.forward == side && !choice.keep, { pick(change, change.choose(side)) },
                        { Text(if (side) "A → B" else "B → A") }, enabled = allowed,
                      )
                    }
                    if (change.spare != null) FilterChip(choice?.keep == true, {
                      pick(change, change.choose(primary, keep = true, mirror = direction == null))
                    }, { Text(stringResource(R.string.paste_keep)) }, enabled = allowed)
                  }
                  if (choice?.keep == true) {
                    Text((if (primary) "A → " else "B → ") + change.path, style = type.bodySmall)
                    Text((if (primary) "B → " else "A → ") + choice.spare, style = type.bodySmall)
                  }
                }
              }
            }
          }
        }
        Row(Modifier.fillMaxWidth().padding(if (aqua) 10.dp else 0.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
          TextButton(modifier = Modifier.crystal(), onClick = ::close) {
            Text(stringResource(if (error != 0 || complete != null || review != null && !running && count == 0 && review.updates == 0)
              R.string.properties_close else R.string.rename_cancel))
          }
          if (!running && complete == null && error == 0 && review != null && (count > 0 || review.updates > 0)) {
            ActionButton(onClick = ::start, enabled = count > 0 && !full) {
              Text(stringResource(R.string.sync_folders) + " · " + count, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}
