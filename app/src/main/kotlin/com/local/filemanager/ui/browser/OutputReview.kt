package com.local.filemanager.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.transfer.*
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*

@Composable
internal fun OutputReview(
  report: OutputNames,
  action: Int,
  close: () -> Unit,
  change: (() -> Unit)? = null,
  eligible: (Proposal) -> Boolean = { true },
  accept: (List<Proposal>) -> Unit,
) {
  val app = LocalContext.current
  var skip by remember(report) { mutableStateOf(report.obstacles.mapTo(hashSetOf()) { it.item.path }.toSet()) }
  val state by produceState<Pair<List<Proposal>, Space>?>(null, report, skip) {
    value = null
    value = withContext(Dispatchers.IO) {
      val retained = report.keep(skip)
      val volume = Volume(com.local.filemanager.transfer.Destination(report.destination))
      for (row in retained) {
        ensureActive()
        if (row.chunks == 0) volume.add(row.item.size, row.item.folder)
        else repeat(row.chunks) { volume.add(minOf(row.item.size - it * chunkSize, chunkSize)) }
      }
      retained to volume.check(volume.budget(), TransferService.queue.value)
    }
  }
  BrowserSheet(stringResource(R.string.dry_run), close) {
    val result = state
    if (result == null) LoadingBar(Modifier.fillMaxWidth()) else {
      val (kept, space) = result
      Detail(space.message(app))
      if (space.short) Text(stringResource(R.string.transfer_full), color = MaterialTheme.colorScheme.error)
      if (report.uncertain) Detail(stringResource(R.string.drive_uncertain))
      val problems = report.problems
      val changed = remember(kept) { kept.filter { it.path != it.item.path || it.chunks > 0 } }
      if (problems.isNotEmpty()) {
        val incompatible = remember(report) { problems.mapTo(hashSetOf()) { it.item.path } }
        Choice(R.string.skip_conflicts, skip.containsAll(incompatible)) { all ->
          skip = if (all) incompatible else report.obstacles.mapTo(hashSetOf()) { it.item.path }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 222.dp)) {
          items(problems, key = { it.item.path }) { problem ->
            val item = problem.item
            val blocked = problem.risk == R.string.copy_fat && problem.chunks == 0
            Row(Modifier.fillMaxWidth().clickable(enabled = !blocked) {
              skip = if (item.path in skip) skip - item.path else skip + item.path
            }.padding(vertical = 8.dp)) {
              androidx.compose.material3.Checkbox(item.path !in skip, null)
              Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(item.path, style = MaterialTheme.typography.titleSmall)
                Detail(stringResource(checkNotNull(problem.risk)))
                val label = when {
                  item.path in skip -> stringResource(R.string.paste_skip)
                  problem.chunks > 0 -> problem.path + ".001 · " + stringResource(R.string.archive_split) + " × " + problem.chunks
                  else -> problem.path
                }
                Text("→ " + label, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
      }
      if (changed.isNotEmpty()) PearlButton({
        val text = org.json.JSONArray()
        for (row in changed) text.put(org.json.JSONArray(listOf(row.item.path, row.path, row.chunks)))
        app.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(
          android.content.ClipData.newPlainText("FenoX", text.toString()))
      }) { Text(stringResource(R.string.list_export)) }
      Detail("${kept.size} / ${report.items.size} · " + stringResource(R.string.paste_skipped, report.items.size - kept.size))
      if (change != null) PearlButton(change) { Text(stringResource(R.string.archive_destination)) }
      Run(action, kept.any(eligible) && !space.blocked) { accept(kept) }
    }
    SheetDone(close, cancel = true)
  }
}

@Composable
internal fun DeviceReview(job: DeviceCopy, close: () -> Unit, change: (() -> Unit)? = null, queued: () -> Unit) {
  val context = LocalContext.current
  val result by produceState<Result<OutputNames>?>(null, job) {
    value = withContext(Dispatchers.IO) { runCatching { job.review(context) }.also { ensureActive() } }
  }
  val report = result?.getOrNull()
  if (report != null) {
    OutputReview(report, R.string.copy_here, close, change) { names ->
      if (job.copy(reviewed = names).enqueue(context)) queued()
    }
  } else BrowserSheet(job.label, close) {
    if (result == null) LoadingBar(Modifier.fillMaxWidth()) else Detail(stringResource(R.string.action_problem))
    SheetDone(close, true)
  }
}
