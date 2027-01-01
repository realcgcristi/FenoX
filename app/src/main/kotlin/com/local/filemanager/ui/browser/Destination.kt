package com.local.filemanager.ui.browser

import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.popup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun File.available(root: File): Boolean =
  startsWith(root) && canonicalFile == this && isDirectory && canWrite() &&
    !Trash.reserved(path) && !FileOperations.staging(path)

@Composable
internal fun folderLabel(folder: File): String {
  val root = Environment.getExternalStorageDirectory()
  return stringResource(R.string.internal_storage) + folder.path.removePrefix(root.path)
}

@Composable
internal fun TransferTo(
  initial: String,
  selection: FileClipboardState,
  dismiss: () -> Unit,
  submit: ((FileClipboardState, String) -> Boolean)? = null,
) {
  val context = LocalContext.current
  Destination(initial, dismiss, selection) { path ->
    val accepted = submit?.invoke(selection, path) ?: TransferService.enqueue(context, selection, File(path))
    if (accepted) dismiss() else Toast.makeText(context, R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
  }
}

@Composable
private fun Places(label: Int, places: List<File>, choose: (String) -> Unit) {
  if (places.isEmpty()) return
  var expanded by remember { mutableStateOf(false) }
  Box {
    AssistChip(onClick = { expanded = true }, label = { Text(stringResource(label)) },
      trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) })
    ActionMenu(expanded, onDismissRequest = { expanded = false }) {
      places.forEach { place ->
        DropdownMenuItem(
          text = { Text(folderLabel(place), maxLines = 3, overflow = TextOverflow.MiddleEllipsis) },
          onClick = { expanded = false; choose(place.path) },
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Destination(
  initial: String,
  onDismiss: () -> Unit,
  transfer: FileClipboardState? = null,
  source: Boolean = false,
  incoming: Boolean = false,
  onSelect: (String) -> Unit,
) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val settings = remember { SettingsStore.get(context) }
  val root = repo.root
  var path by rememberSaveable { mutableStateOf(initial.takeIf { File(it).startsWith(root) } ?: root.path) }
  val folder = File(path)
  val scope = rememberCoroutineScope()
  val bookmarks by settings.bookmarks.collectAsState()
  val layout by settings.home.collectAsState()
  val destinations by settings.destinations.collectAsState()
  val hidden by settings.hidden.collectAsState()
  val blocked = remember(transfer, path) { transfer?.blocked(path) }
  val tabs = LocalTabs.current?.let { manager ->
    manager.entries.filter(manager::suggested).map { it.path ?: root.path }
  }.orEmpty()
  val paused by settings.paused.collectAsState()
  val omissions by settings.omissions.collectAsState()
  val shortcuts by produceState<Map<Int, List<File>>>(emptyMap(), transfer, tabs, bookmarks, destinations, hidden, paused, source, incoming, layout, omissions) {
    val frequent = destinations.groupingBy { it }.eachCount().filterValues { it > 1 }
    val groups = mapOf(
      R.string.tabs to if (transfer == null) emptyList() else tabs,
      R.string.bookmarks to when {
        incoming -> bookmarks.filter { it !in layout.hidden && "/." !in it }
        transfer == null -> emptyList()
        else -> bookmarks
      },
      R.string.destination_frequent to if (settings.recording && !source)
        frequent.keys.sortedByDescending { frequent[it] }.take(5) else emptyList(),
      R.string.destination_recent to if (settings.recording && !source)
        destinations.distinct().take(12) + settings.opened else emptyList(),
    )
    value = withContext(Dispatchers.IO) {
      groups.mapValues { (_, paths) ->
        paths.distinct().map(::File).filter { file ->
          !settings.omitted(file.path) && ((hidden && !incoming) || !file.path.contains("/.")) && (!incoming || file.path !in layout.hidden) &&
            transfer?.blocked(file.path) == null &&
            runCatching { file.available(root) }.getOrDefault(false)
        }
      }
    }
  }
  var create by rememberSaveable { mutableStateOf(false) }
  var name by rememberSaveable { mutableStateOf("") }
  var error by remember { mutableStateOf(false) }
  fun up() {
    if (folder == root) onDismiss() else path = folder.parent ?: root.path
  }

  Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    BackHandler { up() }
    key(path, hidden) {
      val result by produceState<Result<Pair<Boolean, List<File>>>?>(null) {
        value = withContext(Dispatchers.IO) {
          runCatching {
            check(folder.canonicalFile == folder && !Trash.reserved(path) && !FileOperations.staging(path))
            val children = checkNotNull(folder.listFiles()).filter {
              (hidden || !it.name.startsWith('.')) && it.isDirectory &&
                !Trash.reserved(it.path) && !FileOperations.staging(it.path) && it.canonicalFile == it
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            (if (source) folder != root && folder.canRead() else folder.available(root)) to children
          }
        }
      }
      val writable = result?.getOrNull()?.first == true
      val aqua = LocalAqua.current
      Scaffold(
        topBar = {
          if (aqua) AquaHeader(stringResource(R.string.choose_destination), onDismiss) {
            if (transfer != null) Text(
              transfer.paths.singleOrNull()?.let { File(it).name } ?: stringResource(R.string.selected_count, transfer.count),
              Modifier.widthIn(max = 170.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
              overflow = TextOverflow.MiddleEllipsis,
            )
            if (!source) AquaTool(R.string.new_folder, { create = true; name = ""; error = false }, writable) {
              Icon(Icons.Rounded.CreateNewFolder, null)
            }
          } else TopAppBar(
            title = {
              Column {
                Text(stringResource(R.string.choose_destination), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (transfer != null) Text(
                  transfer.paths.singleOrNull()?.let { File(it).name } ?: stringResource(R.string.selected_count, transfer.count),
                  style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                )
              }
            },
            navigationIcon = {
              IconButton(onClick = onDismiss, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel))
              }
            },
            actions = {
              if (!source) IconButton(
                enabled = writable, modifier = Modifier.crystal(),
                onClick = { create = true; name = ""; error = false },
              ) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.new_folder)) }
            },
          )
        },
        bottomBar = {
          val action = when (transfer?.mode) {
            ClipboardMode.Cut -> R.string.move_here
            ClipboardMode.Copy -> R.string.copy_here
            null -> R.string.use_folder
          }
          Column(if (aqua) Modifier.fillMaxWidth().alloy().navigationBarsPadding().padding(8.dp)
            else Modifier.navigationBarsPadding().padding(16.dp)) {
            if (transfer != null && blocked != null) Detail(stringResource(blocked, transfer.count))
            ActionButton(
              onClick = { onSelect(path) }, enabled = writable && blocked == null,
              modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(action)) }
          }
        },
      ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts.forEach { (label, places) -> Places(label, places) { path = it } }
            val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
            val favorites = if (transfer == null) bookmarks else emptyList()
            (listOf(root.path, downloads.path) + favorites).distinct().forEach { place ->
              val label = when (place) {
                root.path -> stringResource(R.string.internal_storage)
                downloads.path -> stringResource(R.string.cat_downloads)
                else -> File(place).name
              }
              FilterChip(selected = place == path, onClick = { path = place }, label = { Text(label) })
            }
          }
          Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (folder != root) IconButton(onClick = ::up, modifier = Modifier.crystal()) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
            }
            Text(folderLabel(folder), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
              maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
          }
          val children = result?.getOrNull()?.second
          when {
            result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            children == null -> Text(stringResource(R.string.folder_unreadable))
            children.isEmpty() -> Text(stringResource(R.string.no_subfolders), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              itemsIndexed(children, key = { _, child -> child.path }) { index, child ->
                val shape = if (aqua) androidx.compose.ui.graphics.RectangleShape else MaterialTheme.shapes.medium
                Surface(modifier = Modifier.fillMaxWidth().crystal(shape), shape = shape,
                  color = if (aqua) finderStripe(index) else MaterialTheme.colorScheme.surfaceContainer, onClick = { path = child.path }) {
                  Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (aqua) AquaIcon("folder", Modifier.size(30.dp)) else Icon(Icons.Rounded.Folder, null)
                    Text(child.name, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 2,
                      overflow = TextOverflow.MiddleEllipsis)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                  }
                }
              }
            }
          }
        }
      }
      if (create) {
        AlertDialog(
          modifier = Modifier.popup(MaterialTheme.shapes.extraLarge),
          onDismissRequest = { create = false },
          title = { Text(stringResource(R.string.new_folder)) },
          text = {
            OutlinedTextField(name, { name = it; error = false }, singleLine = true,
              isError = error, label = { Text(stringResource(R.string.rename_label)) },
              supportingText = { if (error) Text(stringResource(R.string.create_failed)) })
          },
          confirmButton = {
            ActionButton(enabled = writable && FileOperations.isValidName(name), onClick = {
              val child = File(folder, name)
              scope.launch {
                val made = withContext(Dispatchers.IO) {
                  runCatching { folder.available(root) && !Trash.reserved(child.path) && child.mkdir() }.getOrDefault(false)
                }
                if (made) {
                  create = false
                  path = child.path
                } else error = true
              }
            }) { Text(stringResource(R.string.create)) }
          },
          dismissButton = { TextButton(onClick = { create = false }) { Text(stringResource(R.string.rename_cancel)) } },
        )
      }
    }
  }
}
