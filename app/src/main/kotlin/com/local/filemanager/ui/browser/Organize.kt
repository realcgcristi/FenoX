package com.local.filemanager.ui.browser

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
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

private class Download(val file: File, val group: String, val signature: String, val size: Long)

private fun downloads(root: File, rule: Rule?, check: () -> Unit): List<Download> {
  val folder = File(root, Environment.DIRECTORY_DOWNLOADS)
  if (!folder.available(root)) return emptyList()
  val now = System.currentTimeMillis()
  return folder.listFiles().orEmpty().mapNotNull { file ->
    check()
    if (rule != null && !rule.accepts(file, now)) return@mapNotNull null
    val group = rule?.folder?.path ?: suggest(file) ?: return@mapNotNull null
    if (file.isHidden || !file.isFile || FileOperations.staging(file.path) || TransferService.inUse(file.path)) return@mapNotNull null
    runCatching { Download(file, group, Trash.signature(file), file.length()) }.getOrNull()
  }.sortedWith(compareBy({ it.group }, { it.file.name.lowercase() }))
}

private class Plan(val item: Download, val target: File, val blocked: Boolean, val parent: String?)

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
internal fun Organize(dismiss: () -> Unit, finish: (String, Undo.Action?) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val root = Environment.getExternalStorageDirectory()
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  val store = SettingsStore.get(context)
  var active by remember { mutableStateOf<Rule?>(null) }
  val rule = active
  val files = key(rule) {
    val result by produceState<List<Download>?>(null) {
      value = withContext(Dispatchers.IO) { downloads(root, rule) { ensureActive() } }
    }
    result
  }
  var destinations by remember(rule) { mutableStateOf(emptyMap<String, File>()) }
  val excluded = remember(rule) { mutableStateMapOf<Download, Boolean>() }
  var picking by remember { mutableStateOf<String?>(null) }
  val plan = key(files, destinations) {
    val input = files
    val custom = destinations
    val result by produceState<List<Plan>?>(null) {
      if (input != null) value = withContext(Dispatchers.IO) {
        input.map { item ->
          ensureActive()
          val folder = custom[item.group] ?: rule?.folder ?: File(root, item.group)
          val target = File(folder, item.file.name)
          val blocked = target.exists() || rule != null && !runCatching { folder.available(root) }.getOrDefault(false)
          Plan(item, target, blocked, stamp(folder.path, true))
        }
      }
    }
    result
  }
  val groups = remember(plan) { plan.orEmpty().groupBy { it.item.group } }
  val selected = plan.orEmpty().filter { !it.blocked && it.item !in excluded }
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val shape = RoundedCornerShape(18.dp)
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { if (!busy) dismiss() },
    title = { Text(stringResource(R.string.smart_downloads)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Rules(store, rule, busy) { active = it }
        if (busy || plan == null) LoadingBar(Modifier.fillMaxWidth())
        if (plan?.isEmpty() == true) Text(stringResource(if (rule == null) R.string.smart_empty else R.string.search_no_match))
        if (!plan.isNullOrEmpty()) {
          LazyColumn(Modifier.heightIn(max = 400.dp).weight(1f, fill = false)) {
            item {
              Text(stringResource(R.string.smart_hint))
              Text(stringResource(R.string.smart_conflict), Modifier.padding(top = 4.dp),
                style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            for ((group, rows) in groups) {
              item(key = group) {
                val choices = rows.filterNot { it.blocked }
                val included = choices.count { it.item !in excluded }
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
                        if (state == ToggleableState.On) excluded[row.item] = true else excluded.remove(row.item)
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
                val checked = !row.blocked && row.item !in excluded
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                  .toggleable(checked, enabled, Role.Checkbox) {
                    if (it) excluded.remove(row.item) else excluded[row.item] = true
                  }, verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked, null, Modifier.size(48.dp), enabled = enabled)
                  Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(row.item.file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (row.blocked) Text(stringResource(R.string.batch_conflict), style = type.bodySmall, color = colors.error)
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
  picking?.let { group ->
    Destination(destinations[group]?.path ?: rule?.folder?.path ?: root.path, { picking = null }) {
      destinations = destinations + (group to File(it))
      picking = null
    }
  }
}
