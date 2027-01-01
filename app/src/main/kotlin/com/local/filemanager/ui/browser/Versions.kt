package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton as Button
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PreferenceSwitch as Switch
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.WindowPrompt
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

@Composable
internal fun Versions(initial: String?, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { Snapshots(context.applicationContext) }
  val root = Environment.getExternalStorageDirectory().path
  val scope = rememberCoroutineScope()
  val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM) }
  var folder by remember { mutableStateOf(initial?.takeIf { it != root }) }
  var picker by remember { mutableStateOf(false) }
  var version by remember { mutableLongStateOf(0L) }
  var history by remember { mutableStateOf(emptyList<FolderVersion>()) }
  var daily by remember { mutableStateOf(false) }
  var active by remember { mutableStateOf<FolderVersion?>(null) }
  var delta by remember { mutableStateOf(false) }
  var rows by remember { mutableStateOf(emptyList<RevisionChange>()) }
  var query by remember(active, delta) { mutableStateOf("") }
  var limit by remember(query, active, delta) { mutableIntStateOf(60) }
  var deleting by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf("") }
  var error by remember { mutableStateOf(false) }
  var restored by remember { mutableStateOf<File?>(null) }
  val previous = history.firstOrNull { it.path == active?.path && it.id < (active?.id ?: 0) }

  fun run(block: suspend () -> Unit) {
    if (job != null) return
    error = false
    progress = ""
    job = scope.launch {
      try { withContext(Dispatchers.IO) { block() } }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { error = true }
      finally { job = null; version++ }
    }
  }

  fun capture(path: String, copies: Boolean) = run {
    repo.capture(File(path), copies) { count, name -> progress = "$count · $name" }
  }

  LaunchedEffect(folder, version) {
    try {
      val path = folder
      val result = withContext(Dispatchers.IO) { repo.history(path) to (path?.let(repo::daily) == true) }
      history = result.first
      daily = result.second
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = true }
  }
  LaunchedEffect(active, previous, delta, query) {
    rows = emptyList()
    val current = active ?: return@LaunchedEffect
    val before = previous
    val filter = query
    try {
      rows = withContext(Dispatchers.IO) {
        val changes = if (delta && before != null) repo.compare(before.id, current.id)
          else repo.files(current.id).map { RevisionChange(null, it) }
        changes.filter { it.before?.name?.contains(filter, true) == true || it.after?.name?.contains(filter, true) == true }
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = true }
  }
  fun back() {
    if (job != null) job?.cancel()
    else if (active != null) { active = null; restored = null; delta = false }
    else if (folder != null && initial == null) folder = null
    else close()
  }
  if (picker) {
    Destination(folder ?: root, { picker = false }, source = true) {
      folder = it.takeIf { name -> name != root }
      error = folder == null
      picker = false
    }
    return
  }
  val item = active
  if (deleting && item != null) {
    WindowPrompt({ deleting = false }, {
      TextButton(onClick = {
        deleting = false
        run {
          repo.remove(item.id)
          active = null
          delta = false
        }
      }) { Text(stringResource(R.string.action_delete)) }
    }, title = { Text(stringResource(R.string.action_delete)) },
      text = { Text(item.path + "\n" + format.format(Date(item.date)) + " · " + formatSize(item.bytes)) },
      dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.delete_cancel)) } })
    return
  }
  BrowserSheet(stringResource(if (item == null) R.string.time_machine else R.string.snapshot_title), {
    job?.cancel()
    close()
  }) {
    androidx.activity.compose.BackHandler(item != null || job != null, ::back)
    if (error) Text(stringResource(R.string.version_failed), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
    if (job != null) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
      Detail(progress)
      Option(R.string.rename_cancel, Icons.Rounded.Close) { job?.cancel() }
      return@BrowserSheet
    }
    if (item == null) {
      Option(R.string.choose_destination, Icons.Rounded.FolderOpen) { picker = true }
      val path = folder
      if (path != null) {
        Detail(path)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton({ capture(path, false) }, Modifier.weight(1f)) { Text(stringResource(R.string.snapshot_save)) }
          Button({ capture(path, true) }, Modifier.weight(1f)) { Text(stringResource(R.string.version_save)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.version_daily), Modifier.weight(1f))
          Switch(daily, { enable -> run { repo.schedule(path, enable) } })
        }
      }
      Detail(stringResource(R.string.version_help))
      for (revision in history.take(limit)) {
        Column(Modifier.fillMaxWidth().clickable { active = revision }.padding(12.dp)) {
          Text(format.format(Date(revision.date)), style = MaterialTheme.typography.titleMedium)
          val type = stringResource(if (revision.copies) R.string.time_machine else R.string.snapshot_save)
          Text("$type · ${revision.count} · " + formatSize(revision.bytes), style = MaterialTheme.typography.bodyMedium)
          if (path == null) Text(revision.path, style = MaterialTheme.typography.bodySmall)
        }
      }
    } else {
      Detail(item.path + "\n" + format.format(Date(item.date)))
      if (previous != null) FilterChip(delta, { delta = !delta }, { Text(stringResource(R.string.version_delta)) })
      restored?.let { output ->
        Detail(output.path)
        if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(output.path) }
      }
      OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.search)) })
      if (rows.isEmpty()) Detail(stringResource(R.string.search_no_match))
      for ((old, fresh) in rows.take(limit)) {
        val entry = fresh ?: old ?: continue
        val sign = when {
          !delta -> ""
          old == null -> "+ "
          fresh == null -> "− "
          old.name != fresh.name -> old.name + " → "
          else -> "Δ "
        }
        val source = if (fresh == null) previous else item
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(sign + entry.name)
            if (entry.bytes >= 0) Text(formatSize(entry.bytes) + " · " + format.format(Date(entry.stamp)),
              style = MaterialTheme.typography.bodySmall)
          }
          if (source?.copies == true && entry.bytes >= 0) IconButton({
            run { restored = repo.restore(source, entry) }
          }) { Icon(Icons.Rounded.Restore, stringResource(R.string.version_restore)) }
        }
      }
      Option(R.string.action_delete, Icons.Rounded.DeleteOutline) { deleting = true }
    }
    if (limit < (if (item == null) history.size else rows.size)) Option(R.string.action_more, Icons.Rounded.ExpandMore) { limit += 60 }
    Option(R.string.properties_close, Icons.Rounded.Close, ::back)
  }
}
