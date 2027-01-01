package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import org.json.JSONArray

internal data class Rule(
  val name: String, val prefix: String, val extension: String, val days: Int, val folder: File,
) {
  fun accepts(file: File, now: Long) =
    file.name.startsWith(prefix, true) && (extension.isBlank() || file.extension.equals(extension, true)) &&
      (days == 0 || file.lastModified() in 1..(now - days * 86_400_000L))
}

internal fun sortingRules(store: SettingsStore): List<Rule> = runCatching {
  val data = JSONArray(store.rules)
  List(data.length()) {
    val row = data.getJSONArray(it)
    Rule(row.getString(0), row.getString(1), row.getString(2), row.getInt(3), File(row.getString(4)))
  }
}.getOrDefault(emptyList())

@Composable
internal fun Rule.reason() = listOfNotNull(
  prefix.takeIf { it.isNotBlank() }?.let { "$it*" },
  extension.takeIf { it.isNotBlank() }?.let { "*.$it" },
  if (days > 0) stringResource(R.string.organize_older, days) else null,
).joinToString(" · ")

@Composable
internal fun Rules(store: SettingsStore, selected: List<Rule>, busy: Boolean, select: (List<Rule>) -> Unit) {
  var rules by remember(store) { mutableStateOf(sortingRules(store)) }
  val active = selected.singleOrNull()
  var open by remember { mutableStateOf(false) }
  var ordering by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<Rule?>(null) }
  var deleting by remember { mutableStateOf(false) }
  fun change(next: List<Rule>, current: List<Rule>) {
    store.rules = JSONArray(next.map { JSONArray(listOf(it.name, it.prefix, it.extension, it.days, it.folder.path)) }).toString()
    rules = next
    select(current)
  }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(Modifier.weight(1f)) {
      TextButton({ open = true }, Modifier.fillMaxWidth().crystal(), enabled = !busy) {
        Text(active?.name ?: stringResource(if (selected.isEmpty()) R.string.sort_rules else R.string.organize_order),
          Modifier.weight(1f, fill = false),
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ArrowDropDown, null)
      }
      ActionMenu(open, { open = false }) {
        DropdownMenuItem(
          text = { Text(stringResource(R.string.organize_auto)) },
          onClick = { open = false; select(emptyList()) },
        )
        if (rules.size > 1) DropdownMenuItem(
          text = { Text(stringResource(R.string.organize_order)) },
          leadingIcon = { Icon(Icons.Rounded.Reorder, null) },
          onClick = { open = false; ordering = true },
        )
        for (rule in rules) DropdownMenuItem(
          text = { Text(rule.name) },
          trailingIcon = { if (rule == active) Icon(Icons.Rounded.Check, null) },
          onClick = { open = false; select(listOf(rule)) },
        )
        DropdownMenuItem(
          text = { Text(stringResource(R.string.rule_new)) },
          leadingIcon = { Icon(Icons.Rounded.Add, null) },
          onClick = {
            open = false
            editing = Rule("", "", "", 0, Environment.getExternalStorageDirectory())
          },
        )
      }
    }
    if (active != null) {
      IconButton({ editing = active }, Modifier.crystal(), enabled = !busy) {
        Icon(Icons.Rounded.Edit, stringResource(R.string.rule_edit))
      }
      IconButton({ deleting = true }, Modifier.crystal(), enabled = !busy) {
        Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete))
      }
    }
  }
  if (ordering) {
    var pending by remember { mutableStateOf(rules) }
    fun shift(index: Int, delta: Int) {
      pending = pending.toMutableList().apply { add(index + delta, removeAt(index)) }
    }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { ordering = false },
      title = { Text(stringResource(R.string.organize_order)) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.organize_first))
          for ((index, rule) in pending.withIndex()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text("${index + 1}. ${rule.name}", style = MaterialTheme.typography.titleSmall)
                Text(rule.reason(), style = MaterialTheme.typography.bodySmall)
                Text(folderLabel(rule.folder), style = MaterialTheme.typography.bodySmall)
              }
              IconButton({ shift(index, -1) }, enabled = index > 0) {
                Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.home_up, rule.name))
              }
              IconButton({ shift(index, 1) }, enabled = index < pending.lastIndex) {
                Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.home_down, rule.name))
              }
            }
          }
        }
      },
      dismissButton = { TextButton({ ordering = false }) { Text(stringResource(R.string.delete_cancel)) } },
      confirmButton = {
        ActionButton({ ordering = false; change(pending, pending) }) { Text(stringResource(R.string.review_done)) }
      },
    )
  }
  editing?.let { old ->
    EditRule(old, rules, { editing = null }) { rule ->
      editing = null
      change(if (old in rules) rules.map { if (it == old) rule else it } else rules + rule, listOf(rule))
    }
  }
  if (deleting && active != null) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { deleting = false },
    title = { Text(stringResource(R.string.rule_delete)) },
    text = { Text(active.name) },
    dismissButton = { TextButton({ deleting = false }, Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      TextButton({ deleting = false; change(rules - active, emptyList()) }, Modifier.crystal()) {
        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
      }
    },
  )
}

@Composable
private fun EditRule(old: Rule, rules: List<Rule>, close: () -> Unit, save: (Rule) -> Unit) {
  var name by remember { mutableStateOf(old.name) }
  var prefix by remember { mutableStateOf(old.prefix) }
  var extension by remember { mutableStateOf(old.extension) }
  var days by remember { mutableStateOf(old.days.takeIf { it > 0 }?.toString().orEmpty()) }
  var folder by remember { mutableStateOf(old.folder.takeIf { old in rules }) }
  var picking by remember { mutableStateOf(false) }
  val target = folder
  val age = days.toIntOrNull() ?: 0
  val suffix = extension.trim().trimStart('.')
  val valid = name.isNotBlank() && rules.none { it != old && it.name.equals(name.trim(), true) } &&
    (prefix.isNotBlank() || suffix.isNotEmpty() || age > 0) && target != null &&
    !suffix.any { it == '.' || it == '/' } && '/' !in prefix
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(if (old in rules) R.string.rule_edit else R.string.rule_new)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.rule_hint))
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.batch_name)) })
        OutlinedTextField(prefix, { prefix = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.rule_prefix)) })
        OutlinedTextField(extension, { extension = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.rule_extension)) })
        OutlinedTextField(days, { if (it.length <= 5 && it.all(Char::isDigit)) days = it },
          Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rule_days)) },
          keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        TextButton({ picking = true }, Modifier.fillMaxWidth().crystal()) {
          Icon(Icons.Rounded.FolderOpen, null)
          Text(target?.let { folderLabel(it) } ?: stringResource(R.string.choose_destination), Modifier.padding(start = 8.dp))
        }
      }
    },
    dismissButton = { TextButton(close, Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({ save(Rule(name.trim(), prefix.trim(), suffix, age, checkNotNull(folder))) }, enabled = valid) {
        Text(stringResource(R.string.editor_save))
      }
    },
  )
  if (picking) Destination((folder ?: old.folder).path, { picking = false }) {
    folder = File(it)
    picking = false
  }
}
