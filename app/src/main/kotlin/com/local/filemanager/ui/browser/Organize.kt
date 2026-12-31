package com.local.filemanager.ui.browser

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tags
import com.local.filemanager.data.Trash
import com.local.filemanager.data.Undo
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun suggest(file: File) = when (fileKindFor(file.name)) {
  FileKind.Image -> Environment.DIRECTORY_PICTURES
  FileKind.Video -> Environment.DIRECTORY_MOVIES
  FileKind.Audio -> Environment.DIRECTORY_MUSIC
  FileKind.Document, FileKind.Text, FileKind.Spreadsheet, FileKind.Presentation -> Environment.DIRECTORY_DOCUMENTS
  FileKind.Code -> Environment.DIRECTORY_DOCUMENTS + "/Code"
  FileKind.Archive -> Environment.DIRECTORY_DOWNLOADS + "/Archives"
  FileKind.Apk -> Environment.DIRECTORY_DOWNLOADS + "/APKs"
  FileKind.Other -> null
}

private class Download(val file: File, val matches: List<Rule>, val signature: String, val size: Long)
private class Report(val items: List<Download>, val missing: Set<String>)

private fun downloads(root: File, paths: List<String>, rules: List<Rule>, check: () -> Unit): Report {
  val now = System.currentTimeMillis()
  val missing = mutableSetOf<String>()
  val items = mutableListOf<Download>()
  for (path in paths.distinct()) {
    check()
    val folder = File(path)
    val files = runCatching { if (folder.available(root)) folder.listFiles() else null }.getOrNull()
    if (files == null) {
      missing += path
      continue
    }
    for (file in files) {
      check()
      if (file.isHidden || !file.isFile || FileOperations.staging(file.path) || TransferService.inUse(file.path)) continue
      val matches = rules.filter { it.accepts(file, now) }
      if (matches.isEmpty() && (rules.isNotEmpty() || suggest(file) == null)) continue
      runCatching { Download(file, matches, Trash.signature(file), file.length()) }.getOrNull()?.let(items::add)
    }
  }
  return Report(items, missing)
}

private data class Plan(
  val item: Download, val target: File, val group: String, val rule: Rule?, val parent: String?, val issue: Int?,
) {
  val blocked get() = issue != null
}

private suspend fun move(context: Context, selected: List<Plan>): Pair<Int, Undo.Action?> {
  val repo = FileRepository(context)
  val root = repo.root
  if (!repo.hasStorageAccess()) return 0 to null
  val done = mutableListOf<Pair<String, String>>()
  for ((folder, group) in selected.groupBy { it.target.parentFile!! }) {
    val parent = group.first().parent
    if (!runCatching {
      check(folder.startsWith(root) && folder.canonicalFile == folder && !Trash.reserved(folder.path))
      check(!FileOperations.staging(folder.path) && !TransferService.inUse(folder.path))
      if (parent == null) check(folder.isDirectory || folder.mkdirs())
      else check(stamp(folder.path, true) == parent)
      folder.available(root)
    }.getOrDefault(false)) continue
    val current = stamp(folder.path, true) ?: continue
    for (plan in group) {
      val source = plan.item.file
      val target = plan.target
      runCatching {
        check(!plan.blocked && !target.exists() && !TransferService.inUse(source.path))
        Trash.transfer(source, target, false) {
          plan.item.signature == Trash.signature(source) && stamp(folder.path, true) == current &&
            !FileOperations.staging(source.path) && !TransferService.inUse(source.path) && !TransferService.inUse(folder.path)
        }
        done += source.path to target.path
      }
    }
  }
  if (done.isEmpty()) return 0 to null
  val action = Undo.moves(context, done)
  val moves = done.toMap()
  Tags.get(context).moved(moves)
  SettingsStore.get(context).renamed(moves)
  for ((before, after) in done) FileClipboard.renamed(before, after)
  done.flatMap { it.toList() }.chunked(256).forEach(repo::notifyFilesChanged)
  TransferService.changed()
  return done.size to action
}

@Composable
internal fun Organize(path: String, dismiss: () -> Unit, finish: (String, Undo.Action?) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val root = Environment.getExternalStorageDirectory()
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  val store = SettingsStore.get(context)
  var active by remember { mutableStateOf(emptyList<Rule>()) }
  var paths by rememberSaveable(path) { mutableStateOf(listOf(path)) }
  var adding by remember { mutableStateOf(false) }
  val sources = paths
  val rules = active
  val report = key(rules, sources) {
    val result by produceState<Report?>(null) {
      value = withContext(Dispatchers.IO) { downloads(root, sources, rules) { ensureActive() } }
    }
    result
  }
  var destinations by remember(rules) { mutableStateOf(emptyMap<String, File>()) }
  var overrides by remember(rules) { mutableStateOf(emptyMap<String, Rule>()) }
  val excluded = remember(rules) { mutableStateMapOf<String, Boolean>() }
  var picking by remember { mutableStateOf<String?>(null) }
  val plan = key(report, destinations, overrides) {
    val input = report?.items
    val custom = destinations
    val choices = overrides
    val result by produceState<List<Plan>?>(null) {
      if (input != null) value = withContext(Dispatchers.IO) {
        val rows = input.map { item ->
          ensureActive()
          val rule = choices[item.file.path]?.takeIf { it in item.matches } ?: item.matches.firstOrNull()
          val group = rule?.name ?: checkNotNull(suggest(item.file))
          val folder = custom[group] ?: rule?.folder ?: File(root, group)
          val target = File(folder, item.file.name)
          val issue = when {
            target.exists() -> R.string.batch_conflict
            (folder.exists() || rule != null || group in custom) &&
              !runCatching { folder.available(root) }.getOrDefault(false) -> R.string.organize_unavailable
            else -> null
          }
          Plan(item, target, group, rule, stamp(folder.path, true), issue)
        }
        val counts = rows.groupingBy { it.target.path.lowercase() }.eachCount()
        rows.map {
          if (counts.getValue(it.target.path.lowercase()) > 1) it.copy(issue = R.string.batch_conflict) else it
        }.sortedWith(compareBy<Plan> { it.rule?.let(rules::indexOf) ?: -1 }.thenBy { it.group }.thenBy { it.item.file.name.lowercase() })
      }
    }
    result
  }
  val groups = remember(plan) { plan.orEmpty().groupBy { it.group } }
  val selected = plan.orEmpty().filter { !it.blocked && it.item.file.path !in excluded }
  val downloads = sources.singleOrNull() == File(root, Environment.DIRECTORY_DOWNLOADS).path
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val shape = RoundedCornerShape(18.dp)
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { if (!busy) dismiss() },
    title = { Text(stringResource(if (downloads) R.string.smart_downloads else R.string.organize_folder)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (source in sources) {
              val missing = source in report?.missing.orEmpty()
              Text(folderLabel(File(source)), style = type.bodySmall,
                color = if (missing) colors.error else colors.onSurfaceVariant)
              if (sources.size > 1) IconButton({ paths = sources - source }, enabled = !busy) {
                Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " · " + source)
              }
            }
          }
          IconButton({ adding = true }, enabled = !busy) {
            Icon(Icons.Rounded.Add, stringResource(R.string.organize_add))
          }
        }
        if (!report?.missing.isNullOrEmpty()) Text(stringResource(R.string.organize_unavailable),
          color = colors.error, style = type.bodySmall)
        Rules(store, rules, busy) { active = it }
        if (busy || plan == null) LoadingBar(Modifier.fillMaxWidth())
        if (plan?.isEmpty() == true) Text(stringResource(if (rules.isEmpty() && downloads) R.string.smart_empty else R.string.search_no_match))
        if (!plan.isNullOrEmpty()) {
          LazyColumn(Modifier.heightIn(max = 400.dp).weight(1f, fill = false)) {
            item {
              Text(stringResource(R.string.smart_hint))
              if (rules.size > 1) Text(stringResource(R.string.organize_first), style = type.bodySmall)
              Text(stringResource(R.string.smart_conflict), Modifier.padding(top = 4.dp),
                style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            for ((group, rows) in groups) {
              item(key = "group:$group") {
                val choices = rows.filterNot { it.blocked }
                val included = choices.count { it.item.file.path !in excluded }
                val state = when (included) {
                  0 -> ToggleableState.Off
                  choices.size -> ToggleableState.On
                  else -> ToggleableState.Indeterminate
                }
                val dest = rows.first().target.parentFile!!
                val label = dest.relativeToOrNull(root)?.path?.takeIf { it.isNotBlank() } ?: stringResource(R.string.internal_storage)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).background(colors.surfaceContainerHighest.panel(), shape),
                  verticalAlignment = Alignment.CenterVertically) {
                  val action = stringResource(if (state == ToggleableState.On) R.string.archive_none else R.string.select_all)
                  Box(Modifier.size(48.dp).clip(shape).semantics { contentDescription = "$action · $label" }
                    .triStateToggleable(state, !busy && choices.isNotEmpty(), Role.Checkbox) {
                      for (row in choices) {
                        if (state == ToggleableState.On) excluded[row.item.file.path] = true else excluded.remove(row.item.file.path)
                      }
                    }, contentAlignment = Alignment.Center) {
                    TriStateCheckbox(state, onClick = null, enabled = !busy && choices.isNotEmpty())
                  }
                  Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(shape).crystal(shape)
                    .clickable(!busy) { picking = group }.padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FolderOpen, stringResource(R.string.choose_destination))
                    Text(label, Modifier.weight(1f), style = type.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    ChevronRightGlyph()
                  }
                }
              }
              items(rows, key = { it.item.file.path }) { row ->
                val enabled = !row.blocked && !busy
                val checked = !row.blocked && row.item.file.path !in excluded
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                  .toggleable(checked, enabled, Role.Checkbox) {
                    if (it) excluded.remove(row.item.file.path) else excluded[row.item.file.path] = true
                  }, verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked, null, Modifier.size(48.dp), enabled = enabled)
                  Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(row.item.file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (sources.size > 1) Text(folderLabel(checkNotNull(row.item.file.parentFile)), style = type.bodySmall,
                      maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    row.rule?.let { Text(it.name + " · " + it.reason(), style = type.bodySmall, color = colors.onSurfaceVariant) }
                    row.issue?.let { Text(stringResource(it), style = type.bodySmall, color = colors.error) }
                  }
                  if (row.item.matches.size > 1) Box {
                    var expanded by remember { mutableStateOf(false) }
                    IconButton({ expanded = true }, enabled = !busy) {
                      Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.organize_match))
                    }
                    ActionMenu(expanded, { expanded = false }) {
                      for (choice in row.item.matches) DropdownMenuItem(
                        text = {
                          Column {
                            Text(choice.name + " · " + choice.reason())
                            Text(folderLabel(destinations[choice.name] ?: choice.folder), style = type.bodySmall)
                          }
                        },
                        trailingIcon = { if (row.rule == choice) Icon(Icons.Rounded.Check, null) },
                        onClick = {
                          overrides = overrides + (row.item.file.path to choice)
                          expanded = false
                        },
                      )
                    }
                  }
                }
              }
            }
          }
          HorizontalDivider()
          Text(pluralStringResource(R.plurals.items_count, selected.size, selected.size) + " · " +
            formatSize(selected.sumOf { it.item.size }), style = type.labelLarge)
        }
      }
    },
    dismissButton = {
      TextButton(dismiss, enabled = !busy, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) }
    },
    confirmButton = {
      if (!plan.isNullOrEmpty()) ActionButton(enabled = selected.isNotEmpty() && !busy, onClick = {
        busy = true
        scope.launch {
          val (count, action) = withContext(NonCancellable + Dispatchers.IO) { move(context, selected) }
          val moved = resources.getQuantityString(R.plurals.paste_moved_done, count, count)
          val message = if (selected.size == count) moved else
            moved + " · " + resources.getString(R.string.storage_skipped, selected.size - count)
          finish(message, action)
        }
      }) { Text(stringResource(R.string.smart_move)) }
    },
  )
  if (adding) Destination(sources.last(), { adding = false }, source = true) {
    if (it !in sources) paths = sources + it
    adding = false
  }
  picking?.let { group ->
    Destination(groups[group]?.firstOrNull()?.target?.parent ?: root.path, { picking = null }) {
      destinations = destinations + (group to File(it))
      picking = null
    }
  }
}
