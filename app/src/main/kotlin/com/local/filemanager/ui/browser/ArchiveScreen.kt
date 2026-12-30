package com.local.filemanager.ui.browser

import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.ArchiveChanged
import com.local.filemanager.data.ArchiveConflict
import com.local.filemanager.data.ArchiveIndex
import com.local.filemanager.data.ArchiveItem
import com.local.filemanager.data.ArchiveLocked
import com.local.filemanager.data.ArchiveSpace
import com.local.filemanager.data.Archives
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.util.BitSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Progress(val name: String, val done: Long = 0, val total: Long = 0)

@Composable
internal fun ArchiveScreen(path: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
  val context = LocalContext.current.applicationContext
  val repository = remember(context) { FileRepository(context) }
  val file = remember(path) { File(path) }
  val scope = rememberCoroutineScope()
  var book by remember(path) { mutableStateOf<ArchiveIndex?>(null) }
  var folder by remember(path) { mutableStateOf("") }
  var selected by remember(path) { mutableStateOf(BitSet()) }
  var parent by remember(path) { mutableStateOf(requireNotNull(file.parentFile)) }
  var picking by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf(Progress(file.name)) }
  var error by remember { mutableStateOf<Int?>(null) }
  var revision by remember { mutableStateOf(0) }
  var password by remember(path) { mutableStateOf<CharArray?>(null) }
  var challenge by remember(path) { mutableStateOf<Boolean?>(null) }
  var retry by remember(path) { mutableStateOf<Pair<File, BitSet>?>(null) }

  val secret = password
  DisposableEffect(secret) {
    onDispose { secret?.fill('\u0000') }
  }
  LaunchedEffect(file, secret) {
    if (book != null) return@LaunchedEffect
    try {
      book = withContext(Dispatchers.IO) {
        check(repository.hasStorageAccess() && file.canonicalFile.startsWith(repository.root.canonicalFile))
        check(!Trash.reserved(path) && !FileOperations.staging(path))
        Archives.read(file, secret) { ensureActive() }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (locked: ArchiveLocked) {
      secret?.fill('\u0000')
      challenge = locked.wrong
    } catch (_: Exception) {
      error = R.string.archive_unreadable
    }
  }

  val index = book
  val current = index?.items?.get(folder)
  val target by produceState<File?>(null, index, parent, revision) {
    value = null
    if (index != null) value = withContext(Dispatchers.IO) { index.destination(parent) }
  }
  fun extract(archive: ArchiveIndex, output: File, selection: BitSet, key: CharArray? = secret) {
    if (job != null) return
    progress = Progress(file.name)
    job = scope.launch {
      try {
        withContext(Dispatchers.IO) {
          check(repository.hasStorageAccess() && output.parentFile?.available(repository.root) == true)
          check(!TransferService.inUse(path) && !FileOperations.staging(output.path))
          var next = 0L
          Archives.extract(archive, selection, output, { ensureActive() }, key) { name, done, total ->
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= next || done == total) {
              progress = Progress(name, done, total)
              next = now + 100
            }
          }
          repository.notifyFilesChanged(listOf(output.path))
        }
        onOpen(output.path)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (locked: ArchiveLocked) {
        retry = output to selection
        challenge = locked.wrong
      } catch (failure: Exception) {
        error = when (failure) {
          is ArchiveSpace -> R.string.archive_space
          is ArchiveChanged -> R.string.transfer_changed
          is ArchiveConflict -> R.string.archive_conflict
          else -> R.string.archive_failed
        }
      } finally {
        job = null
      }
    }
  }

  fun back() {
    when {
      folder.isNotEmpty() -> folder = folder.substringBeforeLast('/', "")
      !selected.isEmpty -> selected = BitSet()
      else -> onBack()
    }
  }
  BackHandler(folder.isNotEmpty() || !selected.isEmpty) { back() }
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  Scaffold(
    topBar = {
      CompactBar(
        title = {
          Column {
            Text(current?.name?.ifEmpty { file.name } ?: file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (folder.isNotEmpty()) Text(
              file.name + "/" + folder, style = typography.bodySmall, color = colors.onSurfaceVariant,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          if (!selected.isEmpty) TextButton(onClick = { selected = BitSet() }) {
            Text(stringResource(R.string.archive_clear))
          }
        },
      )
    },
    bottomBar = {
      if (index != null && current != null && index.leaves.isNotEmpty()) {
        val output = target?.takeIf { it.parentFile == parent }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
          Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            val change = stringResource(R.string.archive_destination)
            Row(
              Modifier.fillMaxWidth().heightIn(min = 52.dp).crystal().clickable(onClickLabel = change) { picking = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Rounded.FolderOpen, null)
              Column(Modifier.weight(1f)) {
                Text(change, style = typography.labelMedium, color = colors.onSurfaceVariant)
                if (output != null) Text(
                  folderLabel(output), style = typography.titleSmall,
                  maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                )
              }
              Icon(Icons.Rounded.Edit, null)
            }
            ActionButton(
              enabled = output != null && job == null,
              modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp),
              onClick = {
                if (output != null) {
                  val chosen = if (selected.isEmpty && folder.isNotEmpty()) BitSet().apply {
                    set(current.start, current.end)
                  } else selected
                  extract(index, output, chosen)
                }
              },
            ) {
              Text(stringResource(when {
                !selected.isEmpty -> R.string.archive_selected
                folder.isNotEmpty() -> R.string.archive_folder
                else -> R.string.archive_all
              }))
            }
          }
        }
      }
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
      when {
        current == null && error == null && challenge == null -> CircularProgressIndicator()
        current == null -> Unit
        current.children.isEmpty() -> Text(stringResource(R.string.empty_folder))
        else -> key(current) {
          ArchiveList(current, selected, { folder = it }) {
            selected = (selected.clone() as BitSet).apply { set(it.start, it.end, !it.checked(selected)) }
          }
        }
      }
    }
  }
  if (picking) Destination(parent.path, { picking = false }) {
    parent = File(it)
    picking = false
  }
  challenge?.let { wrong ->
    ZipDialog(
      name = file.name,
      wrong = wrong,
      dismiss = {
        challenge = null
        retry = null
        if (index == null) onBack()
      },
    ) { key ->
      challenge = null
      password = key
      if (index != null) retry?.let { extract(index, it.first, it.second, key) }
      retry = null
    }
  }
  val active = job
  if (active != null) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { active.cancel() },
    title = { Text(stringResource(R.string.archive_working)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(progress.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        if (progress.total > 0) {
          LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
          Text(stringResource(R.string.storage_usage, formatSize(progress.done), formatSize(progress.total)))
        } else {
          LinearProgressIndicator(Modifier.fillMaxWidth())
          if (progress.done > 0) Text(formatSize(progress.done))
        }
      }
    },
    confirmButton = { TextButton(onClick = { active.cancel() }) { Text(stringResource(R.string.rename_cancel)) } },
  )
  error?.let { message ->
    fun dismiss() {
      error = null
      if (book == null || message == R.string.transfer_changed) onBack()
      else if (message == R.string.archive_conflict) revision++
    }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = ::dismiss,
      title = { Text(file.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
      text = { Text(stringResource(message)) },
      confirmButton = { ActionButton(onClick = ::dismiss) { Text(stringResource(R.string.properties_close)) } },
    )
  }
}

@Composable
private fun ArchiveList(folder: ArchiveItem, selected: BitSet, enter: (String) -> Unit, toggle: (ArchiveItem) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val count = selected.cardinality()
  val detail = when {
    count != 0 -> stringResource(R.string.selected_count, count)
    folder.size < 0 -> stringResource(R.string.cat_archives)
    else -> formatSize(folder.size)
  }
  LazyColumn(
    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
  ) {
    item {
      Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(detail, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        TextButton(onClick = { toggle(folder) }) {
          Text(stringResource(if (folder.checked(selected)) R.string.archive_none else R.string.select_all))
        }
      }
    }
    itemsIndexed(folder.children, key = { _, item -> item.path }) { index, item ->
      val shapes = ListItemDefaults.segmentedShapes(index, folder.children.size)
      val checked = item.checked(selected)
      val state = when {
        checked -> ToggleableState.On
        selected.nextSetBit(item.start) in item.start until item.end -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
      }
      val action = stringResource(if (checked) R.string.deselect_item else R.string.select_item)
      val label = stringResource(R.string.dual_select, action, item.name)
      SegmentedListItem(
        modifier = Modifier.crystal(shapes.shape),
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
          containerColor = (if (checked) colors.secondaryContainer else colors.surfaceContainer).panel(),
        ),
        leadingContent = {
          if (item.folder) FolderRowIcon() else FileRowIcon(kind = fileKindFor(item.name))
        },
        supportingContent = {
          if (item.folder) Text(pluralStringResource(R.plurals.items_count, item.children.size, item.children.size))
          else if (item.size >= 0) Text(formatSize(item.size))
        },
        trailingContent = {
          TriStateCheckbox(state, onClick = { toggle(item) }, modifier = Modifier.semantics { contentDescription = label })
        },
        onClick = { if (item.folder) enter(item.path) else toggle(item) },
      ) {
        Text(item.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  }
}
