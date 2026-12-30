package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.*
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.theme.ActionButton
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Destination(initial: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val settings = remember { SettingsStore.get(context) }
  val root = repo.root
  var path by rememberSaveable { mutableStateOf(initial.takeIf { File(it).startsWith(root) } ?: root.path) }
  val folder = File(path)
  val scope = rememberCoroutineScope()
  val bookmarks by settings.bookmarks.collectAsState()
  val hidden by settings.hidden.collectAsState()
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
            folder.available(root) to children
          }
        }
      }
      val writable = result?.getOrNull()?.first == true
      Scaffold(
        topBar = {
          TopAppBar(
            title = { Text(stringResource(R.string.choose_destination)) },
            navigationIcon = {
              IconButton(onClick = onDismiss, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel))
              }
            },
            actions = {
              IconButton(
                enabled = writable, modifier = Modifier.crystal(),
                onClick = { create = true; name = ""; error = false },
              ) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.new_folder)) }
            },
          )
        },
        bottomBar = {
          ActionButton(
            onClick = { onSelect(path) }, enabled = writable,
            modifier = Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth().heightIn(min = 52.dp),
          ) { Text(stringResource(R.string.use_folder)) }
        },
      ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
            (listOf(root.path, downloads.path) + bookmarks).distinct().forEach { place ->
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
              items(children, key = { it.path }) { child ->
                val shape = MaterialTheme.shapes.medium
                Surface(modifier = Modifier.fillMaxWidth().crystal(shape), shape = shape,
                  color = MaterialTheme.colorScheme.surfaceContainer, onClick = { path = child.path }) {
                  Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, null)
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
