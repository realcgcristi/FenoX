package com.local.filemanager.ui.home

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Undo
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.data.TrashItem
import com.local.filemanager.data.Undo
import com.local.filemanager.data.SyncPairs
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.Receipts
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.AquaCheck
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.rememberGlass
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Change(val items: List<TrashItem>, val restore: Boolean, val folder: File? = null, val all: Boolean = false) {
  fun apply(repository: FileRepository): List<String> {
    val completed = items.mapNotNull { item ->
      if (TransferService.inUse(item.path)) return@mapNotNull null
      runCatching {
        if (restore) Trash.restore(repository.context, item, folder, allowPartial = true)?.absolutePath
        else item.path.takeIf { Trash.delete(repository.context, item) }
      }.getOrNull()
    }
    repository.notifyFilesChanged(if (restore) completed else emptyList())
    if (completed.isNotEmpty()) TransferService.changed()
    return completed
  }
}

@Composable
fun TrashScreen(onBack: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val repository = remember(context) { FileRepository(context.applicationContext) }
  val root = remember(repository) { repository.root.absolutePath + "/" }
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var result by remember { mutableStateOf<Result<List<TrashItem>>?>(null) }
  var pending by remember { mutableStateOf<Change?>(null) }
  var options by remember { mutableStateOf<TrashItem?>(null) }
  var busy by remember { mutableStateOf(false) }
  var query by rememberSaveable { mutableStateOf("") }
  var picked by remember { mutableStateOf(emptySet<String>()) }
  var destination by remember { mutableStateOf<List<TrashItem>?>(null) }
  var backups by remember { mutableStateOf(emptySet<String>()) }
  var versions by remember { mutableStateOf(emptySet<String>()) }
  val entries = result?.getOrNull()
  val visible = remember(entries, query) {
    entries.orEmpty().filter { query.isBlank() || it.path.removePrefix(root).contains(query.trim(), true) }
  }
  val blocked = remember(entries) { entries.orEmpty().filterNot { Trash.canPurge(context, it) }.toSet() }
  val selectedItems = remember(visible, picked) { visible.filter { it.id in picked } }
  val selecting = selectedItems.isNotEmpty()
  fun toggle(item: TrashItem) {
    picked = if (item.id in picked) picked - item.id else picked + item.id
  }
  fun leave() {
    when {
      selecting -> picked = emptySet()
      query.isNotEmpty() -> query = ""
      else -> onBack()
    }
  }
  BackHandler(selecting || query.isNotEmpty()) { leave() }

  fun refresh(change: Change? = null, confirmed: Boolean = false) {
    if (busy) return
    if (!confirmed && change?.restore == true && change.items.any { it.partial }) {
      pending = change
      return
    }
    busy = true
    scope.launch {
      val completed = withContext(Dispatchers.IO) { change?.apply(repository).orEmpty() }
      backups = withContext(Dispatchers.IO) {
        val undo = Undo.list(context).flatMap { it.changes.mapNotNull { change -> change.backup?.id } }
        undo.toSet() + runCatching { Receipts.get(context).backups() }.getOrDefault(emptySet())
      }
      versions = withContext(Dispatchers.IO) { runCatching { SyncPairs.get(context).pinned() }.getOrDefault(emptySet()) }
      result = withContext(Dispatchers.IO) {
        runCatching {
          check(repository.hasStorageAccess())
          Trash.list()
        }
      }
      busy = false
      picked = picked.intersect(result?.getOrNull().orEmpty().mapTo(hashSetOf()) { it.id })
      if (change != null) {
        val message = when {
          completed.size != change.items.size ->
            resources.getString(R.string.trash_failed, completed.size, change.items.size)
          !change.restore -> resources.getString(R.string.trash_deleted)
          completed.size == 1 -> resources.getString(R.string.trash_restored, completed.single().removePrefix(root))
          else -> resources.getString(R.string.trash_restored_all)
        }
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(message)
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
  val backdrop = rememberGlass().takeIf { !result?.getOrNull().isNullOrEmpty() }
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    modifier = if (xmb || aqua || LocalGlass.current || LocalAero.current) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection),
    snackbarHost = { SnackbarHost(snackbar) },
    bottomBar = {
      if (selecting) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
        .navigationBarsPadding().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
        Text(stringResource(R.string.selected_count, selectedItems.size), Modifier.weight(1f), maxLines = 2,
          style = MaterialTheme.typography.labelLarge, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = { picked = visible.mapTo(hashSetOf()) { it.id } }, enabled = selectedItems.size < visible.size) {
          Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all))
        }
        IconButton(onClick = { pending = Change(selectedItems, true) }, enabled = !busy) {
          Icon(Icons.Rounded.RestoreFromTrash, stringResource(R.string.restore))
        }
        IconButton(onClick = { destination = selectedItems }, enabled = !busy) {
          Icon(Icons.Rounded.FolderOpen, stringResource(R.string.trash_elsewhere))
        }
        IconButton(onClick = { pending = Change(selectedItems, false) }, enabled = !busy && selectedItems.none { it in blocked }) {
          Icon(Icons.Rounded.DeleteForever, stringResource(R.string.trash_permanent), tint = MaterialTheme.colorScheme.error)
        }
      }
    },
    topBar = {
      if (xmb) {
        XmbBar(stringResource(R.string.trash), R.drawable.xmb_mp_delete, ::leave) { XmbReload({ refresh() }, !busy) }
      } else if (aqua) {
        AquaHeader(stringResource(R.string.trash), ::leave) {
          AquaTool(R.string.refresh, { refresh() }, !busy) { Icon(Icons.Rounded.Refresh, null) }
        }
      } else if (LocalAero.current) {
        AeroHeading(stringResource(R.string.trash), ::leave, "Delete") { Reload({ refresh() }, !busy) }
      } else if (LocalGlass.current) {
        GlassBar(backdrop, stringResource(R.string.trash), ::leave, enabled = !busy) { refresh() }
      } else MediumFlexibleTopAppBar(
        title = { Text(stringResource(R.string.trash)) },
        navigationIcon = {
          FilledTonalIconButton(onClick = ::leave, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          IconButton(onClick = { refresh() }, enabled = !busy) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
          }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    val overlap = if (backdrop == null) 0.dp else padding.calculateTopPadding()
    val copies = remember(entries) { entries.orEmpty().groupingBy { File(it.path).name }.eachCount() }
    Box(Modifier.fillMaxSize().underlay(padding, backdrop), contentAlignment = Alignment.Center) {
      when {
        result == null -> CircularProgressIndicator()
        entries == null || entries.isEmpty() -> Column(
          Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (xmb) Symbol(R.drawable.xmb_mp_delete, Modifier.size(80.dp))
          else if (aqua) AquaIcon("trash", Modifier.size(74.dp))
          else Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(48.dp))
          Text(
            stringResource(if (entries == null) R.string.trash_unavailable else R.string.trash_empty),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
          )
          if (entries == null) HomeButton(onClick = { refresh() }, enabled = !busy, tonal = true) {
            Text(stringResource(R.string.refresh))
          }
        }
        else -> LazyColumn(
          modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
          contentPadding = if (aqua) PaddingValues(0.dp) else PaddingValues(start = 16.dp, top = overlap + 16.dp, end = 16.dp, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else ListItemDefaults.SegmentedGap),
        ) {
          item {
            EntryField(query, { query = it }, Modifier.fillMaxWidth().padding(8.dp), singleLine = true,
              enabled = !busy && !selecting, label = { Text(stringResource(R.string.search)) },
              leadingIcon = { Icon(Icons.Rounded.Search, null) },
              trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }, enabled = !selecting) {
                  Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
                }
              })
          }
          if (visible.isEmpty()) item { Detail(stringResource(R.string.no_search_results, query)) }
          item {
            Text(
              stringResource(R.string.trash_hint),
              Modifier.padding(horizontal = if (aqua) 14.dp else 4.dp, vertical = 12.dp),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (entries.size > 1 && !selecting && query.isBlank()) item {
            FlowRow(
              modifier = if (aqua) Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp) else Modifier.padding(bottom = 12.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              HomeButton(enabled = !busy, onClick = { pending = Change(entries, true, all = true) }, tonal = true) {
                Text(stringResource(R.string.trash_restore_all))
              }
              TextButton(enabled = !busy && blocked.isEmpty(), modifier = Modifier.crystal(), onClick = { pending = Change(entries, false, all = true) }) {
                Text(stringResource(R.string.trash_empty_action))
              }
            }
          }
          itemsIndexed(visible, key = { _, item -> item.id }) { index, item ->
            val file = File(item.path.removePrefix(root))
            val parent = file.parent ?: stringResource(R.string.cat_internal_storage)
            val date = DateUtils.formatDateTime(context, item.deleted, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
            val target = if (copies[file.name] == 1) file.name else "${file.path}, $date"
            CatalogRow(index, visible.size,
              modifier = Modifier.semantics { selected = item.id in picked },
              enabled = !busy,
              onClick = { if (selecting) toggle(item) else options = item },
              onLongClick = { toggle(item) },
              onLongClickLabel = stringResource(R.string.select_item),
              color = if (xmb) Color.Transparent
                else if (LocalAero.current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer.panel(),
              leadingContent = {
                if (selecting) AquaCheck(item.id in picked, onCheckedChange = null)
                else if (xmb && item.isDirectory) Symbol(R.drawable.xmb_savedata, Modifier.size(48.dp))
                else if (item.isDirectory) FolderRowIcon(Modifier.size(32.dp))
                else FileRowIcon(Modifier.size(if (xmb) 48.dp else 32.dp), fileKindFor(file.name))
              },
              supportingContent = {
                Column {
                  Text(parent, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  Text(date, style = MaterialTheme.typography.bodySmall)
                  if (item.partial) Text(stringResource(R.string.trash_partial), color = MaterialTheme.colorScheme.error)
                  val label = stringResource(R.string.trash_restore_item, target)
                  if (item.id in backups) Icon(Icons.Rounded.Undo, stringResource(R.string.editor_undo), Modifier.size(18.dp))
                  if (!selecting) HomeButton(
                    modifier = Modifier.semantics { contentDescription = label },
                    tonal = true,
                    enabled = !busy,
                    onClick = { refresh(Change(listOf(item), true)) },
                  ) { Text(stringResource(R.string.restore)) }
                }
              },
              trailingContent = {
                if (!selecting) IconButton(modifier = Modifier.crystal(), enabled = !busy && item !in blocked, onClick = { pending = Change(listOf(item), false) }) {
                  Icon(Icons.Rounded.DeleteForever, stringResource(R.string.trash_delete_item, target))
                }
              },
            ) {
              Text(file.name, style = itemStyle(), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
          }
        }
      }
      if (busy && entries != null) LoadingBar(modifier = Modifier.align(Alignment.TopCenter).padding(top = overlap))
    }
  }
  destination?.let { items ->
    Destination(repository.root.path, { destination = null }) { path ->
      destination = null
      refresh(Change(items, true, File(path)))
    }
  }
  options?.let { item ->
    BrowserSheet(File(item.path).name, { options = null }) {
      Detail(item.path)
      if (item.partial) Detail(stringResource(R.string.trash_partial))
      TrashPreview(item)
      Option(R.string.select_item, Icons.Rounded.SelectAll) { options = null; toggle(item) }
      Option(R.string.restore, Icons.Rounded.RestoreFromTrash) {
        options = null
        refresh(Change(listOf(item), true))
      }
      Option(R.string.trash_elsewhere, Icons.Rounded.FolderOpen) {
        options = null
        destination = listOf(item)
      }
      if (item !in blocked) Option(R.string.trash_permanent, Icons.Rounded.DeleteForever) {
        options = null
        pending = Change(listOf(item), false)
      }
    }
  }
  pending?.let { change ->
    val action = when {
      change.restore -> if (change.all) R.string.trash_restore_all else R.string.restore
      !change.all -> R.string.trash_permanent
      else -> R.string.trash_empty_action
    }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { pending = null },
      title = { Text(stringResource(action)) },
      text = {
        val message = when {
          change.restore -> stringResource(R.string.trash_restore_message)
          change.items.size == 1 -> stringResource(R.string.trash_delete_message, change.items.single().path.removePrefix(root))
          change.all -> stringResource(R.string.trash_empty_message)
          else -> stringResource(R.string.storage_warning)
        }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(message)
          if (change.items.any { it.partial }) Text(stringResource(R.string.trash_partial),
            color = MaterialTheme.colorScheme.error)
          val affected = change.items.count { it.id in backups }
          if (!change.restore && affected > 0) Text(stringResource(R.string.trash_undo_warning, affected),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
          val saved = change.items.count { it.id in versions }
          if (!change.restore && saved > 0) Text(stringResource(R.string.sync_undo_warning, saved),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
          if (!change.all && change.items.size > 1) {
            Text(stringResource(R.string.selected_count, change.items.size), style = MaterialTheme.typography.labelLarge)
            for (item in change.items.take(12)) Text(item.path.removePrefix(root), style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        HomeButton(
          enabled = !busy,
          onClick = {
            pending = null
            refresh(change, confirmed = true)
          },
        ) { Text(stringResource(if (change.restore) action else R.string.trash_permanent)) }
      },
      dismissButton = {
        TextButton(modifier = Modifier.crystal(), onClick = { pending = null }) { Text(stringResource(R.string.delete_cancel)) }
      },
    )
  }
}
