package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import androidx.compose.material3.HorizontalDivider
import com.local.filemanager.data.Project
import com.local.filemanager.data.apply

@Composable
internal fun ProjectReview(folder: String, links: Boolean, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val base = remember(folder) { File(folder) }
  val root = remember { FileRepository(context).root }
  var query by remember { mutableStateOf("") }
  var replacement by remember { mutableStateOf("") }
  var extensions by remember { mutableStateOf("") }
  var regex by remember { mutableStateOf(false) }
  var exact by remember { mutableStateOf(true) }
  val rule = remember(links, query, replacement, regex, exact, extensions) {
    ProjectRule(links, query, replacement, regex, exact, extensions)
  }
  var preview by remember(rule) { mutableStateOf<Project?>(null) }
  var selection by remember { mutableStateOf(emptySet<File>()) }
  var finished by remember { mutableStateOf<Pair<Int, Undo.Action?>?>(null) }
  var reverted by remember { mutableStateOf<Int?>(null) }
  Workshop(if (links) R.string.project_links else R.string.project_title, close) { work ->
    val result = finished
    val plan = preview
    Detail(base.path)
    if (result != null) {
      val action = result.second
      val reversed = reverted
      Text(stringResource(R.string.review_done) + " · " + result.first)
      if (result.first < selection.size) Detail(stringResource(R.string.storage_skipped, selection.size - result.first))
      if (reversed != null) Text(stringResource(R.string.editor_undo) + " · " + reversed + "/" + result.first)
      else if (action != null) BorderButton({
        work.run({ Undo.restore(context, action) }) { reverted = it }
      }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.editor_undo)) }
      Run(R.string.review_done, action = close)
    } else if (plan != null) {
      val files = remember(plan) { plan.rows.filter { it.count > 0 }.map { it.file }.toSet() }
      if (plan.rows.isEmpty()) Detail(stringResource(R.string.search_no_match))
      else {
        Text(stringResource(if (links) R.string.project_unique else R.string.project_preview),
          style = MaterialTheme.typography.bodyMedium)
        if (files.isNotEmpty()) Choice(R.string.select_all, files.size == selection.size) { selection = if (it) files else emptySet() }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 295.dp)) {
          items(plan.rows, key = { it.file.path }) { row ->
            val selected = row.file in selection
            val colors = MaterialTheme.colorScheme
            Column(Modifier.fillMaxWidth().background(if (selected) colors.secondaryContainer else colors.surface)
              .clickable(enabled = row.count > 0) {
                selection = if (selected) selection - row.file else selection + row.file
              }.padding(horizontal = 10.dp, vertical = 9.dp)) {
              val info = if (row.missing == 0) "" else "    ? " + row.missing
              Text((if (selected) "✓  " else "") + row.file.relativeTo(base).path + "  ×" + row.count + info,
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
              for (sample in row.samples) Text(sample, style = MaterialTheme.typography.bodySmall,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider()
          }
        }
        Text(stringResource(R.string.selected_count, selection.size), style = MaterialTheme.typography.labelLarge)
      }
      if (plan.skipped != 0) Detail(stringResource(R.string.paste_skipped, plan.skipped))
      if (files.isNotEmpty()) Run(R.string.project_save, selection.isNotEmpty()) {
        val selected = selection
        work.run({ plan.apply(context, selected) { work.status = it } }) { finished = it }
      }
      BorderButton({ preview = null }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.player_back)) }
    } else {
      Text(stringResource(R.string.project_help), style = MaterialTheme.typography.bodyMedium)
      if (!links) {
        ShortField(R.string.batch_find, query) { query = it.take(512) }
        ShortField(R.string.editor_replacement, replacement) { replacement = it.take(2048) }
        Choice(R.string.project_regex, regex) { regex = it }
        Choice(R.string.project_case, exact) { exact = it }
      }
      ShortField(R.string.project_extension, extensions) { extensions = it.take(240) }
      if (!rule.valid && query.isNotEmpty()) Detail(stringResource(R.string.action_problem))
      Run(R.string.sync_preview, rule.valid) {
        work.run({ inspectProject(root, base, rule) { work.status = it } }) { project ->
          preview = project
          selection = project.rows.filter { it.count > 0 }.map { it.file }.toSet()
        }
      }
    }
  }
}
