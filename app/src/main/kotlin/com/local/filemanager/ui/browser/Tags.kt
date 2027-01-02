package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.PreferenceSwitch as Switch
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tag
import com.local.filemanager.data.Tags
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.icons.*
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalTags = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun TagLabels(tags: List<Tag>, path: String, grid: Boolean) {
  if (tags.isEmpty()) return
  val labels = remember(tags, path) { tags.filter { path in it.paths } }
  if (labels.isEmpty()) return
  val visible = if (grid) 1 else 2
  val description = stringResource(R.string.tags) + ", " + labels.joinToString { it.name }
  Row(
    Modifier.clearAndSetSemantics { contentDescription = description },
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    labels.take(visible).forEach { tag ->
      Icon(Icons.Rounded.Sell, null, Modifier.size(14.dp), swatch(tag.color, LocalContentColor.current))
      Text(tag.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelSmall,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (labels.size > visible) Text("+" + (labels.size - visible), style = MaterialTheme.typography.labelSmall)
  }
}

@Composable
internal fun TagOption(paths: List<String>, dismiss: () -> Unit) {
  Option(R.string.tags, Icons.Rounded.Sell, tagAction(paths, dismiss))
}

@Composable
internal fun tagAction(paths: List<String>, dismiss: () -> Unit): () -> Unit {
  val panel = LocalPanel.current
  return {
    val selected = paths.toSet()
    dismiss()
    panel { close ->
      BrowserSheet(stringResource(R.string.tags), close) {
        Detail(selected.singleOrNull()?.let { File(it).name } ?: stringResource(R.string.selected_count, selected.size))
        TagPicker(selected)
        if (!sheetClose) ActionButton(close, Modifier.align(Alignment.End).padding(top = 8.dp)) {
          Text(stringResource(R.string.review_done))
        }
      }
    }
  }
}

@Composable
internal fun Collections(
  settings: SettingsStore,
  browse: (String) -> Unit,
  open: (FileEntry, List<FileEntry>) -> Unit,
  dismiss: () -> Unit,
  initial: String? = null,
) {
  val store = Tags.get(LocalContext.current)
  val tags by store.all.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var picked by rememberSaveable(initial) { mutableStateOf(initial) }
  val tag = tags.find { it.id == picked }
  BrowserSheet(stringResource(R.string.tags), dismiss) {
    if (tag == null) {
      if (tags.isEmpty()) Detail(stringResource(R.string.tag_hint))
      TagPicker(emptySet()) { picked = it.id }
    } else {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ picked = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back)) }
        TagName(tag, Modifier.weight(1f))
      }
      val hidden by settings.hidden.collectAsStateWithLifecycle()
      val omissions by settings.omissions.collectAsStateWithLifecycle()
      key(tag.id, hidden, omissions) {
        val entries by produceState<List<FileEntry>?>(null, tag.paths) {
          value = withContext(Dispatchers.IO) {
            val root = Environment.getExternalStorageDirectory().path + "/"
            tag.paths.mapNotNull { path ->
              ensureActive()
              if (!path.startsWith(root) || settings.omitted(path) || (!hidden && path.contains("/.")) ||
                Trash.reserved(path) || FileOperations.staging(path)) return@mapNotNull null
              val file = File(path)
              runCatching {
                if (!file.canRead() || file.canonicalPath != path || !(file.isDirectory || file.isFile)) null
                else FileEntry(file.name, path, file.isDirectory, file.length(), file.lastModified())
              }.getOrNull()
            }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }, { it.path }))
          }
        }
        val files = entries
        when {
          files == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
          files.isEmpty() -> {
            Detail(stringResource(R.string.tag_empty))
            Detail(stringResource(R.string.tag_hint))
          }
          else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
            items(files, key = { it.path }) { item ->
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                  SheetAction(
                    text = {
                      Column {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Text(File(item.path).parent.orEmpty(), style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                      }
                    },
                    leadingIcon = {
                      val icon = Modifier.size(36.dp)
                      if (item.isDirectory) StyledFolder(item.path, icon) { FolderRowIcon(icon) }
                      else Thumbnail(item, icon)
                    },
                    onClick = {
                      dismiss()
                      if (item.isDirectory) browse(item.path) else open(item, files)
                    },
                  )
                }
                IconButton({ scope.launch(Dispatchers.IO) { store.assign(tag.id, setOf(item.path), false) } }) {
                  Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.tag_remove) + " · " + item.name)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TagName(tag: Tag, modifier: Modifier = Modifier) {
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.Sell, null, tint = swatch(tag.color, LocalContentColor.current))
    Title(tag)
  }
}

@Composable
private fun Title(tag: Tag) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(tag.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (tag.picker != null) {
      Icon(Icons.Rounded.Visibility, stringResource(R.string.tag_picker), Modifier.size(18.dp))
    }
  }
}

@Composable
internal fun TagPicker(paths: Set<String>, pick: ((Tag) -> Unit)? = null) {
  val store = Tags.get(LocalContext.current)
  val tags by store.all.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var editor by rememberSaveable { mutableStateOf<String?>(null) }
  Option(R.string.tag_new, Icons.Rounded.Add) { editor = "" }
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
    items(tags, key = { it.id }) { tag ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (pick != null) {
          Box(Modifier.weight(1f)) {
            SheetAction(
              text = { Title(tag) },
              leadingIcon = { Icon(Icons.Rounded.Sell, null, tint = swatch(tag.color, LocalContentColor.current)) },
              onClick = { pick(tag) },
            )
          }
        } else {
          val count = remember(tag.paths, paths) { paths.count { it in tag.paths } }
          val state = when (count) {
            0 -> ToggleableState.Off
            paths.size -> ToggleableState.On
            else -> ToggleableState.Indeterminate
          }
          val shape = RoundedCornerShape(18.dp)
          Row(
            Modifier.weight(1f).heightIn(min = 52.dp).clip(shape).crystal(shape)
              .triStateToggleable(state, role = Role.Checkbox) {
                scope.launch(Dispatchers.IO) { store.assign(tag.id, paths, count < paths.size) }
              }
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TagName(tag, Modifier.weight(1f))
            TriStateCheckbox(state, onClick = null)
          }
        }
        IconButton({ editor = tag.id }) {
          Icon(Icons.Rounded.Edit, stringResource(R.string.tag_edit) + " · " + tag.name)
        }
      }
    }
  }
  editor?.let { id ->
    val tag = tags.find { it.id == id }
    TagDialog(tag, tags, save = { name, color, show ->
      scope.launch(Dispatchers.IO) { store.save(tag?.id, name, color, paths, show) }
      editor = null
    }, delete = {
      scope.launch(Dispatchers.IO) { store.delete(id) }
      editor = null
    }, dismiss = { editor = null })
  }
}

@Composable
private fun TagDialog(
  tag: Tag?,
  tags: List<Tag>,
  save: (String, Int, Boolean) -> Unit,
  delete: () -> Unit,
  dismiss: () -> Unit,
) {
  var name by rememberSaveable { mutableStateOf(tag?.name.orEmpty()) }
  var color by rememberSaveable { mutableIntStateOf(tag?.color ?: 0) }
  var show by rememberSaveable { mutableStateOf(tag?.picker != null) }
  var deleting by rememberSaveable { mutableStateOf(false) }
  if (deleting && tag != null) {
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { deleting = false },
      title = { Text(tag.name) },
      text = { Text(stringResource(R.string.tag_delete)) },
      confirmButton = {
        TextButton(delete) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.rename_cancel)) } },
    )
    return
  }
  val duplicate = tags.any { it.id != tag?.id && it.name.equals(name.trim(), true) }
  val glass = com.local.filemanager.ui.theme.LocalGlass.current
  val title = stringResource(if (tag == null) R.string.tag_new else R.string.tag_edit)
  val form: @Composable () -> Unit = {
    Column(if (glass) Modifier.fillMaxWidth() else Modifier.verticalScroll(rememberScrollState())) {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        label = { Text(stringResource(R.string.batch_name)) },
        isError = duplicate,
        modifier = Modifier.fillMaxWidth(),
      )
      if (duplicate) Text(stringResource(R.string.rename_error_exists, name.trim()), color = MaterialTheme.colorScheme.error)
      Swatches(color) { color = it }
      val shape = RoundedCornerShape(18.dp)
      Column(
        Modifier.fillMaxWidth().clip(shape).crystal(shape)
          .toggleable(show, role = Role.Switch) { show = it }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.tag_picker), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
          Switch(checked = show, onCheckedChange = null)
        }
        Text(stringResource(R.string.tag_picker_hint), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      if (tag != null) TextButton({ deleting = true }) {
        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
      }
    }
  }
  val apply: @Composable () -> Unit = {
    ActionButton({ save(name.trim(), color, show) }, if (glass) Modifier.fillMaxWidth() else Modifier,
      enabled = name.isNotBlank() && !duplicate) {
      Text(stringResource(if (tag == null) R.string.create else R.string.editor_save))
    }
  }
  if (glass) {
    GlassSheet(title, dismiss, action = apply) { form() }
    return
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(title) },
    text = form,
    confirmButton = apply,
    dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.rename_cancel)) } },
  )
}
