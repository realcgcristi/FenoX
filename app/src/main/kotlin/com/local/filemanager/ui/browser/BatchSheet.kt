package com.local.filemanager.ui.browser

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.local.filemanager.transfer.version
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.WindowSheet
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Batch
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.LetterCase
import com.local.filemanager.data.NameProblem
import com.local.filemanager.data.Pattern
import com.local.filemanager.data.Rename
import com.local.filemanager.data.RenameDates
import com.local.filemanager.data.RenamePlan
import com.local.filemanager.data.RenameResultSet
import com.local.filemanager.data.Undo
import com.local.filemanager.transfer.Companions
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaWindow
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.viewer.Presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun BatchActions(
  entries: List<FileEntry>?,
  busy: Boolean,
  host: SnackbarHostState,
  dismiss: () -> Unit,
  rename: suspend (List<Rename>) -> RenameResultSet,
) {
  val scope = rememberCoroutineScope()
  val resources = LocalResources.current
  var report by remember { mutableStateOf<RenameResultSet?>(null) }
  var reviewing by remember { mutableStateOf(false) }
  val context = LocalContext.current
  fun reverse(result: RenameResultSet) {
    val action = result.action ?: return
    scope.launch {
      val count = Undo.restore(context, action)
      host.showSnackbar(
        if (count == result.undo.size) resources.getString(R.string.batch_undone, count)
        else resources.getString(R.string.undo_changed),
      )
    }
  }
  fun run(changes: List<Rename>) {
    if (reviewing) return
    reviewing = true
    scope.launch {
      val reviewed = try {
        withContext(Dispatchers.IO) { Companions.rename(changes, entries.orEmpty().map { it.path }) }
      } finally {
        reviewing = false
      } ?: return@launch
      val result = rename(reviewed)
      dismiss()
      host.currentSnackbarData?.dismiss()
      if (result.failed.isNotEmpty()) {
        report = result
      } else {
        val answer = host.showSnackbar(
          message = resources.getString(R.string.batch_done, result.undo.size),
          actionLabel = result.action?.let { resources.getString(R.string.editor_undo) },
          duration = SnackbarDuration.Long,
        )
        if (answer == SnackbarResult.ActionPerformed) reverse(result)
      }
    }
  }
  if (entries != null) BatchSheet(entries, busy || reviewing, dismiss) { run(it) }
  report?.let { result ->
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { report = null },
      title = { Text(stringResource(R.string.batch_failed, result.undo.size, result.failed.size)) },
      text = {
        LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          items(result.failed) { row ->
            Column {
              Text(row.source.name, style = MaterialTheme.typography.titleSmall)
              row.problem?.let { Problem(it) }
            }
          }
        }
      },
      dismissButton = {
        if (result.action != null) TextButton(onClick = {
          report = null
          reverse(result)
        }) { Text(stringResource(R.string.editor_undo)) }
      },
      confirmButton = { ActionButton(onClick = { report = null }) { Text(stringResource(R.string.properties_close)) } },
    )
  }
}

@Composable
private fun Problem(problem: NameProblem) {
  val label = when (problem) {
    NameProblem.Conflict -> R.string.batch_conflict
    NameProblem.Invalid -> R.string.rename_error_invalid
    NameProblem.Changed -> R.string.transfer_changed
    NameProblem.Busy -> R.string.clipboard_busy
    NameProblem.Failed -> R.string.rename_error_failed
  }
  Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

private fun revision(file: File) = "v" + checkNotNull(version(file))

private fun spreadsheet(context: Context, uri: android.net.Uri, entries: List<FileEntry>, write: Boolean): Map<String, Rename>? {
  require(entries.size in 1..10000)
  val root = File(entries.first().path).parentFile
  val paths = entries.associateBy { "./" + File(it.path).relativeTo(checkNotNull(root)).path }
  val columns = listOf("path", "new_name", "revision")
  if (write) {
    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { out ->
      out.appendLine(columns.joinToString(","))
      for ((path, entry) in paths) {
        val name = if (entry.name.startsWith("'")) "'" + entry.name else entry.name
        out.appendLine(listOf(csv(path), csv(name), csv(revision(File(entry.path)))).joinToString(","))
      }
    }
    return null
  }
  val text = checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
    val buffer = ByteArray(16384)
    val data = java.io.ByteArrayOutputStream()
    while (true) {
      val n = input.read(buffer)
      if (n < 0) break
      require(n > 0 && data.size() + n <= 8 * 1024 * 1024)
      data.write(buffer, 0, n)
    }
    data.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
  }
  val rows = com.local.filemanager.ui.viewer.table(text, ',', false, entries.size + 1)
  require(rows.size == entries.size + 1 && rows.first() == columns)
  val changes = mutableMapOf<String, Rename>()
  for (row in rows.drop(1)) {
    require(row.size == 3)
    val entry = paths.getValue(row[0])
    val source = File(entry.path)
    val value = row[1].let { name ->
      if (name.startsWith("'") && (name.startsWith("''") || csv(name.drop(1)).startsWith("\"'"))) name.drop(1) else name
    }
    val change = Rename(source, value)
    require(row[2] == revision(source) && changes.put(entry.path, change) == null)
  }
  return changes
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchSheet(
  entries: List<FileEntry>,
  busy: Boolean,
  dismiss: () -> Unit,
  confirm: (List<Rename>) -> Unit,
) {
  var pattern by remember { mutableStateOf(Pattern()) }
  val context = LocalContext.current
  val prefs = remember(context) { context.getSharedPreferences("rename_presets", Context.MODE_PRIVATE) }
  var presets by remember { mutableStateOf(false) }
  val saved = remember(presets) { prefs.all.isNotEmpty() }
  val dates = remember(entries) { RenameDates() }
  var rows by remember(entries) { mutableStateOf<Map<String, Rename>?>(null) }
  var reading by remember { mutableStateOf(false) }
  var failure by remember { mutableStateOf(0) }
  val scope = rememberCoroutineScope()
  fun document(uri: android.net.Uri?, write: Boolean) {
    if (uri == null) return
    scope.launch {
      failure = 0
      reading = true
      try {
        val changes = withContext(Dispatchers.IO) { spreadsheet(context, uri, entries, write) }
        if (!write) rows = changes
      } catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (_: Exception) { failure = if (write) R.string.export_incomplete else R.string.setup_invalid }
      finally { reading = false }
    }
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { document(it, true) }
  val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { document(it, false) }
  val input = pattern
  val imported = rows
  val result by produceState<RenamePlan?>(null, input, entries, imported) {
    value = null
    if (input.ready || imported != null) {
      delay(150)
      value = withContext(Dispatchers.IO) {
        Batch.preview(entries, input, TransferService::inUse, dates, imported) { ensureActive() }
      }
    }
  }
  val plan = result?.takeIf { it.pattern == input && !reading && it.imported === imported }
  val ready = remember(plan) { plan != null && plan.changes.none { it.problem == NameProblem.Invalid } }
  val original = stringResource(R.string.batch_original)
  val date = stringResource(R.string.batch_date)
  val cases = LetterCase.entries.associateWith { stringResource(it.label) }
  val restart = stringResource(R.string.batch_folder)
  val regex = stringResource(R.string.search_pattern)
  if (presets) Presets(
    prefs, input, dismiss = { presets = false }, apply = { pattern = it; presets = false },
    read = Pattern.Companion::read, write = input::json, ready = ready,
    summary = { preset ->
      listOfNotNull(
        if (preset.number) preset.parts(date, original).joinToString(" · ")
        else if (preset.find.isNotEmpty()) "“${preset.find}” → “${preset.replacement}”" else null,
        if (preset.number && preset.perFolder) restart else if (!preset.number && preset.regex) regex else null,
        preset.casing?.let { cases[it] },
      ).joinToString(" · ")
    },
  )
  val keyboard = LocalSoftwareKeyboardController.current
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val aqua = LocalAqua.current
  val shape = RoundedCornerShape(if (aqua) 3.dp else 16.dp)
  val several = remember(entries) {
    val parent = entries.firstOrNull()?.path?.substringBeforeLast('/')
    entries.any { it.path.substringBeforeLast('/') != parent }
  }
  val content = @Composable {
    Column(Modifier.fillMaxWidth().imePadding()) {
      LazyColumn(
        Modifier.weight(1f, fill = false).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (aqua) 1.dp else 6.dp),
      ) {
        if (entries.size <= 10000) item {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { export.launch("FenoX.csv") }, enabled = !busy && !reading) {
              Text(stringResource(R.string.list_export) + " · CSV")
            }
            TextButton(onClick = {
              failure = 0
              if (imported == null) load.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
              else rows = null
            }, enabled = !busy && !reading) {
              Text(stringResource(if (imported == null) R.string.file_import else R.string.rename_cancel) + " · CSV")
            }
          }
          if (reading || imported != null && plan == null) LinearProgressIndicator(Modifier.fillMaxWidth())
          if (failure != 0) Text(stringResource(failure), color = colors.error)
        }
        if (imported == null) item {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!aqua) Text(stringResource(R.string.batch_title), Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
            TextButton(
              onClick = { keyboard?.hide(); presets = true },
              enabled = !busy && (ready || saved), modifier = Modifier.widthIn(max = 148.dp).crystal(),
            ) { Text(stringResource(if (saved) R.string.images_presets else R.string.images_save_preset)) }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (number in listOf(true, false)) {
              FilterChip(
                selected = input.number == number,
                onClick = { pattern = input.copy(number = number) },
                enabled = !busy,
                modifier = Modifier.crystal(RoundedCornerShape(12.dp)),
                label = { Text(stringResource(if (number) R.string.batch_number else R.string.batch_replace)) },
              )
            }
          }
        }
        item {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
              value = if (input.number) input.base else input.find,
              onValueChange = { value ->
                if (value.length <= 255) pattern = if (input.number) pattern.copy(base = value) else pattern.copy(find = value)
              },
              label = { Text(stringResource(if (input.number) R.string.batch_name else R.string.batch_find)) },
              enabled = !busy,
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
              modifier = Modifier.weight(if (input.number) 1.65f else 1f),
              shape = shape,
            )
            OutlinedTextField(
              value = if (input.number) input.start else input.replacement,
              onValueChange = { value ->
                if (input.number) {
                  if (value.length <= 9 && value.all { it in '0'..'9' }) pattern = pattern.copy(start = value)
                } else if (value.length <= 255) pattern = pattern.copy(replacement = value)
              },
              label = { Text(stringResource(if (input.number) R.string.batch_start else R.string.editor_replacement)) },
              enabled = !busy,
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Done,
                keyboardType = if (input.number) KeyboardType.Number else KeyboardType.Text,
              ),
              modifier = Modifier.weight(1f),
              shape = shape,
            )
          }
        }
        item {
          if (input.number) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(input.date, { pattern = input.copy(date = !input.date) }, enabled = !busy,
              modifier = Modifier.crystal(RoundedCornerShape(12.dp)), label = { Text(date) })
            FilterChip(input.original, { pattern = input.copy(original = !input.original) }, enabled = !busy,
              modifier = Modifier.crystal(RoundedCornerShape(12.dp)), label = { Text(original) })
            FilterChip(input.perFolder, { pattern = input.copy(perFolder = !input.perFolder) }, enabled = !busy,
              modifier = Modifier.crystal(RoundedCornerShape(12.dp)), label = { Text(restart) })
          } else FilterChip(input.regex, { pattern = input.copy(regex = !input.regex) }, enabled = !busy,
            modifier = Modifier.crystal(RoundedCornerShape(12.dp)), label = { Text(regex) })
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((option, label) in cases) {
              val selected = input.casing == option
              FilterChip(selected, { pattern = input.copy(casing = if (selected) null else option) }, enabled = !busy,
                modifier = Modifier.crystal(RoundedCornerShape(12.dp)), label = { Text(label) })
            }
          }
          Text(
            stringResource(when {
              input.number -> R.string.batch_order
              input.invalid -> R.string.batch_bad_group
              input.regex -> R.string.batch_capture
              else -> R.string.batch_literal
            }),
            Modifier.padding(vertical = 8.dp), color = if (input.invalid) colors.error else colors.onSurfaceVariant,
            style = type.bodySmall,
          )
          if (input.ready && plan == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        itemsIndexed(entries, key = { _, entry -> entry.path }) { index, entry ->
          val row = plan?.rows?.getOrNull(index)?.takeIf { it.source.path == entry.path }
          Column(
            Modifier.fillMaxWidth().background(if (aqua) finderStripe(index) else colors.surfaceContainerLowest.panel(), shape).crystal(shape)
              .padding(horizontal = 14.dp, vertical = 10.dp),
          ) {
            val label = if (several) folderLabel(File(entry.path)) else entry.name
            Text(
              label, style = if (row == null) type.titleSmall else type.bodySmall, color = colors.onSurfaceVariant,
              maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
            )
            if (row != null) {
              if (row.changed && row.name.isNotEmpty()) Text(
                row.name, style = type.titleMedium, color = if (plan == null) colors.onSurfaceVariant else colors.onSurface,
              )
              if (!row.changed) Text(stringResource(R.string.batch_unchanged), style = type.bodyMedium)
              if (plan != null) row.problem?.let { Problem(it) }
            }
          }
        }
      }
      if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
      if (plan != null && plan.blocked > 0) Text(
        stringResource(R.string.batch_blocked, plan.blocked),
        color = colors.error, style = type.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
      )
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = dismiss, enabled = !busy, modifier = Modifier.crystal()) {
          Text(stringResource(R.string.rename_cancel))
        }
        ActionButton(
          onClick = {
            keyboard?.hide()
            if (plan != null) confirm(plan.changes)
          },
          enabled = !busy && plan != null && plan.blocked == 0 && plan.changes.isNotEmpty(),
          modifier = Modifier.weight(1f).heightIn(min = 52.dp),
        ) {
          if (plan == null || plan.changes.isEmpty()) Text(stringResource(R.string.action_rename))
          else Text(stringResource(R.string.batch_apply, plan.changes.size))
        }
      }
    }
  }
  if (aqua) {
    AquaWindow({ if (!busy) dismiss() }, { Text(stringResource(R.string.batch_title)) }) { content() }
  } else WindowSheet({ if (!busy) dismiss() }) { content() }
}
