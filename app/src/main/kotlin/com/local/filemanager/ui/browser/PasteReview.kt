package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.local.filemanager.ui.theme.AquaWindow
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.AquaRadio as RadioButton
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.localEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.Choice
import com.local.filemanager.transfer.Companions
import com.local.filemanager.transfer.Conflict
import com.local.filemanager.transfer.Decision
import com.local.filemanager.transfer.Paste
import com.local.filemanager.transfer.Review as RelatedReview
import com.local.filemanager.ui.icons.FolderBadge
import com.local.filemanager.ui.icons.FolderThumbnail
import com.local.filemanager.ui.icons.rememberFolder
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AeroButton
import com.local.filemanager.ui.theme.AeroDialog
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.aeroItem
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
internal fun PasteReview() {
  val simulation by Paste.simulation.collectAsStateWithLifecycle()
  simulation?.let { sheet ->
    val plan = sheet.plan
    val action = if (sheet.moving) R.string.move_here else R.string.copy_here
    var skip by remember(sheet) { mutableStateOf(false) }
    val folder = plan.entries.singleOrNull()?.takeIf {
      sheet.moving && it.replace == null && plan.skipped.isEmpty() && plan.merged.isEmpty() && it.source.isDirectory
    }
    var affected by remember(sheet) { mutableStateOf(false) }
    if (affected && folder != null) {
      Affected(folder.source, folder.target, { affected = false }) {
        com.local.filemanager.data.FileClipboard.discard(folder.target.path)
        sheet.answer.complete(null)
      }
      return@let
    }
    BrowserSheet(stringResource(R.string.dry_run), { sheet.answer.complete(null) }) {
      Detail(sheet.space.message(LocalContext.current))
      if (sheet.space.blocked) Detail(stringResource(sheet.space.title))
      val skipped = plan.skipped.size + if (skip) sheet.copies.size else 0
      Detail("${plan.entries.size + plan.skipped.size} · " + stringResource(R.string.paste_skipped, skipped))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 316.dp)) {
        itemsIndexed(plan.entries) { _, step ->
          val other = sheet.copies[step]
          val verb = when {
            skip && other != null -> R.string.paste_skip
            step.replace != null -> R.string.editor_replace
            step.target.name != step.source.name -> R.string.action_rename
            sheet.moving -> R.string.move_here
            else -> R.string.action_copy
          }
          Column(Modifier.fillMaxWidth().padding(10.dp)) {
            Text(stringResource(verb) + " · " + step.source.name, style = MaterialTheme.typography.titleSmall)
            Text(step.target.path, style = MaterialTheme.typography.bodySmall)
            if (other != null) Text(stringResource(R.string.existing_copy) + " · " + other.name,
              color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
          }
        }
        itemsIndexed(plan.skipped) { _, path -> Detail(stringResource(R.string.paste_skip) + " · " + path) }
        itemsIndexed(plan.merged.toList()) { _, path -> Detail(stringResource(R.string.paste_merge) + " · " + path) }
      }
      if (folder != null) TextButton({ affected = true }) { Text(stringResource(R.string.affected_links)) }
      if (sheet.copies.isNotEmpty()) Option(R.string.skip_exact, skip) { skip = it }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton({ sheet.answer.complete(null) }) { Text(stringResource(R.string.rename_cancel)) }
        ActionButton({ sheet.answer.complete(skip) }, enabled = !sheet.space.blocked || skip) {
          Text(stringResource(action))
        }
      }
    }
  }
  val space by Paste.space.collectAsStateWithLifecycle()
  space?.let { check ->
    val title = stringResource(check.title)
    BrowserSheet(title, { check.answer.complete(false) }) {
      Text(check.message(LocalContext.current), Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium)
      if (check.short) Detail(stringResource(R.string.archive_space))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { check.answer.complete(false) }) {
          Text(stringResource(if (check.blocked) R.string.properties_close else R.string.rename_cancel))
        }
        if (!check.blocked) ActionButton(onClick = { check.answer.complete(true) }) {
          Text(stringResource(R.string.review_continue))
        }
      }
    }
  }
  val checking by Paste.checking.collectAsStateWithLifecycle()
  checking?.let { file ->
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(350); visible = true }
    if (visible) BrowserSheet(stringResource(R.string.verify_checking), Paste::cancel) {
      Detail(file.name)
      LinearProgressIndicator(Modifier.fillMaxWidth())
      TextButton(onClick = Paste::cancel) { Text(stringResource(R.string.rename_cancel)) }
    }
  }
  val related by Companions.pending.collectAsStateWithLifecycle()
  related?.let { key(it) { RelatedFiles(it) } }
  val pending by Paste.conflict.collectAsStateWithLifecycle()
  pending?.let { conflict ->
    key(conflict) { Review(conflict) }
  }
}

@Composable
private fun RelatedFiles(review: RelatedReview) {
  val rows = review.rows
  val available = remember { rows.filter { it.problem == null }.mapTo(hashSetOf()) { it.source } }
  var selected by remember { mutableStateOf<Set<File>>(emptySet()) }
  val aero = LocalAero.current
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val folders = remember { rows.any { it.source.parent != rows.first().source.parent } }
  fun cancel() { review.answer.complete(null) }
  fun confirm() { review.answer.complete(rows.filter { it.problem == null && it.source in selected }) }
  val total = review.count + selected.size
  val label = when (review.mode) {
    ClipboardMode.Copy -> stringResource(R.string.copy_here) + " ($total)"
    ClipboardMode.Cut -> stringResource(R.string.move_here) + " ($total)"
    null -> stringResource(R.string.batch_apply, total)
  }
  val body: @Composable ColumnScope.() -> Unit = {
    val photos = remember(rows) { rows.any { Companions.photo(it.media.name) } }
    Text(stringResource(if (photos) R.string.companions_photo else R.string.linked_art),
      Modifier.padding(horizontal = 10.dp), style = type.bodyMedium)
    if (available.size > 1) {
      val all = selected.size == available.size
      Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(all, role = Role.Checkbox) { selected = if (it) available else emptySet() },
        verticalAlignment = Alignment.CenterVertically) {
        if (aero) AeroCheck(all, Modifier.padding(horizontal = 14.dp).size(18.dp))
        else Checkbox(all, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
        Text(stringResource(R.string.select_all), style = type.labelLarge)
      }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
      itemsIndexed(rows, key = { _, row -> row.source.path }) { index, row ->
        if (rows.getOrNull(index - 1)?.media != row.media) {
          Text(if (folders) folderLabel(row.media) else row.media.name,
            Modifier.padding(start = 10.dp, end = 10.dp, top = 12.dp), style = type.labelMedium, color = colors.onSurfaceVariant)
        }
        val checked = row.source in selected
        val enabled = row.problem == null
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
          .toggleable(checked, enabled = enabled, role = Role.Checkbox) {
            selected = if (it) selected + row.source else selected - row.source
          }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
          if (aero) AeroCheck(checked, Modifier.padding(horizontal = 14.dp).size(18.dp))
          else Checkbox(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(horizontal = 12.dp))
          Column(Modifier.weight(1f)) {
            Text(row.source.name, style = type.bodyMedium)
            if (row.source != row.target) Text(
              if (row.source.parent == row.target.parent) row.target.name else folderLabel(row.target),
              style = type.bodySmall, color = colors.primary,
            )
            row.problem?.let { Text(stringResource(it), style = type.bodySmall, color = colors.error) }
          }
        }
      }
    }
  }
  val title = stringResource(R.string.companions_title)
  if (LocalAqua.current) AquaWindow(::cancel, { Text(title) }, {
    TextButton(onClick = ::cancel) { Text(stringResource(R.string.rename_cancel)) }
    ActionButton(onClick = ::confirm) { Text(label) }
  }) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp), content = body)
  } else if (aero) AeroDialog(title, ::cancel, "VideoLibrary", buttons = {
    AeroButton(::confirm, Modifier.widthIn(min = 84.dp), true) { Text(label) }
    AeroButton(::cancel, Modifier.widthIn(min = 84.dp), true) { Text(stringResource(R.string.rename_cancel)) }
  }, content = body)
  else BrowserSheet(title, ::cancel) {
    body()
    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
      TextButton(onClick = ::cancel) { Text(stringResource(R.string.rename_cancel)) }
      ActionButton(onClick = ::confirm) { Text(label) }
    }
  }
}

@Composable
private fun Review(conflict: Conflict) {
  var selected by rememberSaveable { mutableStateOf(Choice.Both) }
  var name by rememberSaveable { mutableStateOf(conflict.next.name) }
  var apply by rememberSaveable { mutableStateOf(false) }
  var matching by rememberSaveable { mutableStateOf(conflict.matching) }
  val choices = remember {
    buildMap {
      put(Choice.Both, R.string.paste_keep)
      put(Choice.Skip, R.string.paste_skip)
      if (conflict.comparable && !conflict.matching) put(Choice.Identical, R.string.skip_identical)
      put(Choice.Rename, R.string.action_rename)
      if (conflict.replace) put(Choice.Replace, R.string.editor_replace)
      if (conflict.replace && !conflict.merge) {
        put(Choice.Newer, R.string.transfer_newer)
        put(Choice.Larger, R.string.transfer_larger)
      }
      if (conflict.merge) put(Choice.Merge, R.string.paste_merge)
    }
  }
  var available by remember { mutableStateOf<String?>(null) }
  val error by produceState<Int?>(null, name, selected) {
    value = when {
      selected != Choice.Rename -> null
      !FileOperations.isValidName(name) -> R.string.rename_error_invalid
      withContext(Dispatchers.IO) { conflict.available(name) } -> {
        available = name
        null
      }
      else -> R.string.rename_error_exists
    }
  }
  fun cancel() { conflict.answer.complete(null) }
  fun accept() { conflict.answer.complete(Decision(selected, name, apply, matching)) }
  val ready = selected != Choice.Rename || (error == null && available == name)
  val aero = LocalAero.current
  val body: @Composable ColumnScope.() -> Unit = {
    if (conflict.changed) Detail(stringResource(R.string.transfer_changed))
    var expanded by remember(conflict) { mutableStateOf(false) }
    Item(R.string.paste_incoming, conflict.incoming, expanded) { expanded = !expanded }
    Item(R.string.paste_existing, conflict.existing, expanded) { expanded = !expanded }
    if (conflict.comparable && conflict.matching) Detail(stringResource(R.string.paste_unmatched))
    if (conflict.replace && !conflict.merge) CompareOption(conflict.existing, conflict.incoming, conflict = true)
    if (aero) Column(Modifier.fillMaxWidth().selectableGroup()) {
      choices.forEach { (choice, label) ->
        val checked = choice == selected
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).aeroItem(checked)
          .selectable(checked, role = Role.RadioButton) { selected = choice; apply = false }
          .padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically) {
          RadioButton(checked, onClick = null)
          Text(stringResource(label), color = MaterialTheme.colorScheme.primary)
        }
      }
    } else FlowRow(
      Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      choices.forEach { (choice, label) ->
        FilterChip(
          selected = selected == choice, onClick = { selected = choice; apply = false },
          label = { Text(stringResource(label)) },
        )
      }
    }
    when (selected) {
      Choice.Identical -> Detail(stringResource(R.string.skip_identical_hint))
      Choice.Both -> Detail(stringResource(R.string.rename_label) + " · " + conflict.next.name)
      Choice.Replace -> Detail(stringResource(R.string.paste_replace_hint))
      Choice.Newer, Choice.Larger -> Detail(stringResource(R.string.transfer_rule))
      Choice.Merge -> Detail(stringResource(R.string.paste_merge_hint))
      Choice.Skip -> Unit
      Choice.Rename -> OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text(stringResource(R.string.rename_label)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        isError = error != null,
        supportingText = { error?.let { Text(stringResource(it, name)) } },
      )
    }
    if (conflict.copying && selected == Choice.Merge) {
      Option(R.string.skip_identical, matching) { matching = it }
    }
    if (conflict.copying && selected != Choice.Identical) VerifyCopies()
    if (conflict.more && selected != Choice.Rename && selected != Choice.Identical) {
      Option(R.string.paste_apply, apply) { apply = it }
    }
  }
  val title = stringResource(R.string.paste_conflict)
  if (LocalAqua.current) AquaWindow(::cancel, { Text(title) }, {
    TextButton(onClick = ::cancel) { Text(stringResource(R.string.rename_cancel)) }
    ActionButton(onClick = ::accept, enabled = ready) { Text(stringResource(choices.getValue(selected))) }
  }) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp), content = body)
  } else if (aero) AeroDialog(title, ::cancel, if (conflict.copying) "ContentCopy" else "DriveFileMove", buttons = {
    AeroButton(::accept, Modifier.widthIn(min = 84.dp), ready) { Text(stringResource(choices.getValue(selected))) }
    AeroButton(::cancel, Modifier.widthIn(min = 84.dp), true) { Text(stringResource(R.string.rename_cancel)) }
  }, content = body)
  else BrowserSheet(title, ::cancel) {
    body()
    FlowRow(
      Modifier.fillMaxWidth().imePadding().padding(top = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
      TextButton(onClick = ::cancel) { Text(stringResource(R.string.rename_cancel)) }
      ActionButton(onClick = ::accept, enabled = ready) { Text(stringResource(choices.getValue(selected))) }
    }
  }
}

@Composable
private fun Option(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp)
      .toggleable(value = checked, role = Role.Checkbox, onValueChange = change),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (LocalAero.current) AeroCheck(checked, Modifier.padding(horizontal = 14.dp).size(18.dp))
    else Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 14.dp))
    Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun Item(label: Int, file: File, expanded: Boolean, toggle: () -> Unit) {
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
  val entry by produceState<FileEntry?>(null, file) {
    value = withContext(Dispatchers.IO) {
      val job = currentCoroutineContext()
      file.localEntry()?.let { entry ->
        if (entry.isDirectory) entry.copy(sizeBytes = FileOperations.bytes(listOf(file.path)) { !job.isActive }) else entry
      }
    }
  }
  Row(
    Modifier.fillMaxWidth().clickable(onClick = toggle).then(if (LocalAqua.current)
      Modifier.background(finderStripe(if (label == R.string.paste_incoming) 0 else 1)) else Modifier)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val icon = Modifier.size(44.dp)
    val item = entry
    if (item == null) Spacer(icon)
    else if (item.isDirectory) FolderThumbnail(rememberFolder(item, false, 0), icon, FolderBadge.None)
    else Thumbnail(item, icon)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.MiddleEllipsis)
      if (item != null) Text(
        formatSize(item.sizeBytes) + " · " + dates.format(Date(item.lastModified)),
        style = MaterialTheme.typography.bodySmall,
      )
      Text(
        file.parent.orEmpty(), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.MiddleEllipsis,
      )
    }
  }
}
