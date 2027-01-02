package com.local.filemanager.ui.browser

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.ui.semantics.Role
import com.local.filemanager.ui.theme.AquaMark
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Verified
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.PreferenceLine as SegmentedListItem
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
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
import androidx.compose.ui.graphics.Color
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
import com.local.filemanager.data.ArchiveParts
import com.local.filemanager.data.ArchiveRar
import com.local.filemanager.data.ArchiveSpace
import com.local.filemanager.data.Archives
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.home.XmbBar
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.viewer.Preview
import com.local.filemanager.ui.viewer.QuickLook
import com.local.filemanager.ui.viewer.viewable
import java.io.File
import java.util.BitSet
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private data class Progress(val name: String, val done: Long = 0, val total: Long = 0)

@Composable
internal fun ArchiveScreen(path: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
  key(path) { ArchiveLayer(path, requireNotNull(File(path).parentFile), 0, onBack, onOpen) }
}

@Composable
internal fun ArchiveLayer(path: String, destination: File, depth: Int, onBack: () -> Unit, onOpen: (String) -> Unit,
  member: String? = null) {
  val context = LocalContext.current.applicationContext
  val repository = remember(context) { FileRepository(context) }
  val file = remember(path) { File(path) }
  val scope = rememberCoroutineScope()
  var book by remember(path) { mutableStateOf<ArchiveIndex?>(null) }
  var folder by remember(path, member) { mutableStateOf(member?.substringBeforeLast('/', "").orEmpty()) }
  var selected by remember(path) { mutableStateOf(BitSet()) }
  var preview by remember(path, folder) { mutableStateOf<ArchiveItem?>(null) }
  var parent by remember(path) { mutableStateOf(destination) }
  var nested by remember { mutableStateOf<ArchiveItem?>(null) }
  var picking by remember { mutableStateOf(false) }
  var editing by remember(path) { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var testing by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf(Progress(file.name)) }
  var error by remember { mutableStateOf<Int?>(null) }
  var revision by remember { mutableStateOf(0) }
  var password by remember(path) { mutableStateOf<CharArray?>(null) }
  var challenge by remember(path) { mutableStateOf<Boolean?>(null) }
  var comparison by remember(path) { mutableStateOf(false) }
  var mapping by remember(path) { mutableStateOf(emptyMap<String, String>()) }
  var checking by remember(path, parent, revision) { mutableStateOf<BitSet?>(null) }
  var retry by remember(path) { mutableStateOf<Pair<File, BitSet>?>(null) }

  if (file.name.endsWith(".fxv", true)) {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
      val secure = WindowManager.LayoutParams.FLAG_SECURE
      val changed = window != null && window.attributes.flags and secure == 0
      if (changed) window?.addFlags(secure)
      onDispose { if (changed) window?.clearFlags(secure) }
    }
  }
  val secret = password
  DisposableEffect(secret) {
    onDispose { secret?.fill('\u0000') }
  }
  LaunchedEffect(file, secret, revision) {
    if (book != null) return@LaunchedEffect
    try {
      book = withContext(Dispatchers.IO) {
        val base = if (depth == 0) repository.root else context.cacheDir
        check(repository.hasStorageAccess() && file.canonicalFile.startsWith(base.canonicalFile))
        check(!Trash.reserved(path) && !FileOperations.staging(path))
        Archives.read(file, secret) { ensureActive() }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (locked: ArchiveLocked) {
      secret?.fill('\u0000')
      challenge = locked.wrong
    } catch (failure: Exception) {
      error = when (failure) {
        is ArchiveParts -> R.string.archive_parts
        is ArchiveRar -> R.string.archive_rar
        else -> R.string.archive_unreadable
      }
    }
  }

  val index = book
  val current = index?.items?.get(folder)
  LaunchedEffect(index, member) {
    val entry = index?.items?.get(member) ?: return@LaunchedEffect
    if (entry.folder) folder = entry.path else if (entry.previewable()) preview = entry
  }
  val target by produceState<File?>(null, index, parent, revision) {
    value = null
    if (index != null) value = withContext(Dispatchers.IO) { index.destination(parent) }
  }
  fun extract(archive: ArchiveIndex, output: File?, selection: BitSet, key: CharArray? = secret) {
    if (job != null) return
    progress = Progress(file.name)
    testing = output == null
    job = scope.launch {
      try {
        withContext(Dispatchers.IO) {
          check(repository.hasStorageAccess() && !TransferService.inUse(path))
          var next = 0L
          fun report(name: String, done: Long, total: Long) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= next || done == total) {
              progress = Progress(name, done, total)
              next = now + 100
            }
          }
          if (output == null) Archives.test(archive, key, { ensureActive() }, ::report)
          else {
            check(output.parentFile?.available(repository.root) == true && !FileOperations.staging(output.path))
            Archives.extract(archive, selection, output, { ensureActive() }, key, ::report, names = mapping)
            repository.notifyFilesChanged(listOf(output.path))
          }
        }
        if (output == null) error = R.string.archive_valid
        else onOpen(if (archive.single?.folder == false) parent.path else output.path)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (locked: ArchiveLocked) {
        retry = output?.let { it to selection }
        challenge = locked.wrong
      } catch (failure: Exception) {
        error = when (failure) {
          is ArchiveSpace -> R.string.archive_space
          is ArchiveChanged -> R.string.transfer_changed
          is ArchiveConflict -> R.string.archive_conflict
          is ArchiveParts -> R.string.archive_parts
          is ArchiveRar -> R.string.archive_rar
          else -> if (output == null) R.string.archive_invalid else R.string.archive_failed
        }
      } finally {
        job = null
      }
    }
  }

  if (index != null && comparison) {
    ZipCheck(file, { comparison = false }, index, secret) {
      selected = it
      comparison = false
    }
  }
  val checkingItems = checking
  val destinationFile = target
  if (index != null && destinationFile != null && checkingItems != null) {
    val plan by produceState<Result<com.local.filemanager.transfer.OutputNames>?>(null, index, checkingItems) {
      value = withContext(Dispatchers.IO) { runCatching { index.plan(checkingItems, destinationFile) } }
    }
    val report = plan?.getOrNull()
    if (report != null && report.problems.isNotEmpty()) {
      report.extract(index, destinationFile, { checking = null }, { checking = null; picking = true }) {
        checking = null
        mapping = it.names
        extract(index, it.output, it.selected)
      }
    } else LaunchedEffect(plan) {
      if (plan != null) {
        checking = null
        if (report == null) error = R.string.archive_invalid
        else {
          mapping = emptyMap()
          extract(index, destinationFile, checkingItems)
        }
      }
    }
  }
  fun toggle(item: ArchiveItem) {
    selected = (selected.clone() as BitSet).apply { set(item.start, item.end, !item.checked(selected)) }
  }

  fun back() {
    when {
      folder.isNotEmpty() -> folder = folder.substringBeforeLast('/', "")
      !selected.isEmpty -> selected = BitSet()
      else -> onBack()
    }
  }
  val child = nested
  if (child != null && index != null) {
    var source by remember(child) { mutableStateOf<File?>(null) }
    BackHandler { nested = null }
    LaunchedEffect(child) {
      try {
        withContext(Dispatchers.IO) {
          val directory = File(Archives.scratch(context.cacheDir), "inner-${UUID.randomUUID()}")
          check(directory.mkdir())
          val item = File(directory, child.name)
          try {
            check(item.createNewFile())
            Archives.member(index, child.path, item, secret) { ensureActive() }
            withContext(Dispatchers.Main.immediate) { source = item }
            awaitCancellation()
          } finally {
            item.delete()
            directory.delete()
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (failure: Exception) {
        nested = null
        error = if (failure is ArchiveSpace) R.string.archive_space else R.string.archive_unreadable
      }
    }
    val member = source
    if (member == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    else ArchiveLayer(member.path, parent, depth + 1, { nested = null }, onOpen)
    return
  }
  BackHandler(depth > 0 || folder.isNotEmpty() || !selected.isEmpty) { back() }
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    topBar = {
      val title = current?.name?.ifEmpty { file.name } ?: file.name
      val path = if (folder.isNotEmpty()) file.name + "/" + folder else null
      val clear: @Composable RowScope.() -> Unit = {
        if (depth == 0 && index != null && index.volumes.type == ".zip" && index.volumes.parts.size == 1) {
          IconButton(onClick = { comparison = true }, enabled = job == null) {
            Icon(Icons.Rounded.CompareArrows, stringResource(R.string.compare_zip))
          }
          IconButton(onClick = { editing = true }, enabled = job == null) {
            Icon(Icons.Rounded.Edit, stringResource(R.string.zip_edit))
          }
        }
        if (index != null && selected.isEmpty) IconButton(onClick = { extract(index, null, BitSet()) }, enabled = job == null) {
          Icon(Icons.Rounded.Verified, stringResource(R.string.archive_test))
        }
        if (!selected.isEmpty) TextButton(onClick = { selected = BitSet() }) {
          Text(stringResource(R.string.archive_clear))
        }
      }
      if (xmb) {
        XmbBar(title, R.drawable.xmb_savedata, ::back, path ?: stringResource(R.string.cat_archives), clear)
      } else CompactBar(
        title = {
          Column {
            Text(title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (path != null) Text(
              path, style = typography.bodySmall, color = colors.onSurfaceVariant,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = clear,
      )
    },
    bottomBar = {
      if (index != null && current != null && index.leaves.isNotEmpty()) {
        val output = target?.takeIf { it.parentFile == parent }
        val bar = if (xmb) Modifier.background(Color.Black.copy(.35f)) else if (aqua) Modifier.alloy() else Modifier
        Box(bar.fillMaxWidth(), contentAlignment = Alignment.Center) {
          Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().navigationBarsPadding().padding(if (xmb || aqua) 8.dp else 16.dp)) {
            val change = stringResource(R.string.archive_destination)
            Row(
              Modifier.fillMaxWidth().heightIn(min = 52.dp).crystal().clickable(onClickLabel = change) { picking = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              if (xmb) Symbol(R.drawable.xmb_item_tex_ps3game_folder, Modifier.size(40.dp))
              else if (aqua) AquaIcon("folder", Modifier.size(32.dp))
              else Icon(Icons.Rounded.FolderOpen, null)
              Column(Modifier.weight(1f)) {
                Text(change, style = typography.labelMedium, color = colors.onSurfaceVariant)
                if (output != null) Text(
                  folderLabel(output), style = typography.titleSmall,
                  maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                )
              }
              Icon(Icons.Rounded.Edit, null)
            }
            val label = stringResource(when {
              !selected.isEmpty -> R.string.archive_selected
              folder.isNotEmpty() -> R.string.archive_folder
              else -> R.string.archive_all
            })
            val enabled = output != null && job == null && checking == null
            fun start() {
              if (output == null) return
              val chosen = if (selected.isEmpty && folder.isNotEmpty()) BitSet().apply {
                set(current.start, current.end)
              } else selected
              checking = chosen.clone() as BitSet
            }
            if (xmb) {
              TextButton(onClick = ::start, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Symbol(R.drawable.xmb_glyph_cross, Modifier.size(24.dp), glow = enabled)
                Text(label, Modifier.padding(start = 6.dp))
              }
            } else ActionButton(
              enabled = enabled,
              modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp),
              onClick = ::start,
            ) {
              Text(label)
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
          ArchiveList(current, selected, { folder = it }, { preview = it }, ::toggle) {
            if (depth >= 4 || it.size !in 0..256L * 1024 * 1024) error = R.string.archive_preview_limit
            else nested = it
          }
        }
      }
    }
  }
  if (index != null && current != null) preview?.let { start ->
    val files = remember(current) {
      current.children.filter { it.previewable() }.map { FileEntry(it.name, it.path, false, it.size, 0) }
    }
    val chosen = remember(selected) {
      buildSet {
        var i = selected.nextSetBit(0)
        while (i >= 0) {
          add(index.leaves[i].path)
          i = selected.nextSetBit(i + 1)
        }
      }
    }
    QuickLook(
      files, start.path, onDismiss = { preview = null },
      onOpen = { toggle(index.items.getValue(it.path)) }, selected = chosen,
      archive = { entry ->
        ArchivePage(repository, index, entry, secret, depth > 0) { challenge = it }
      },
    )
  }
  if (editing && index != null && current != null) {
    ZipEditor(index, current, selected, secret, { editing = false }) { saved ->
      editing = false
      selected = BitSet()
      android.widget.Toast.makeText(context, context.getString(R.string.editor_saved, saved.name), android.widget.Toast.LENGTH_LONG).show()
      if (saved == file) {
        book = null
        folder = ""
        revision++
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
        testing = false
        if (index == null) onBack()
      },
    ) { key ->
      challenge = null
      password = key
      if (index != null && testing && preview == null) extract(index, null, BitSet(), key)
      else if (index != null) retry?.let { extract(index, it.first, it.second, key) }
      retry = null
    }
  }
  val active = job
  if (active != null) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { active.cancel() },
    title = { Text(stringResource(if (testing) R.string.archive_testing else R.string.archive_working)) },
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

private fun ArchiveItem.previewable() = !folder && (viewable(name) || editable(name))

private val previews = Dispatchers.IO.limitedParallelism(1)
private const val previewSlots = 3
private val slots = Semaphore(previewSlots)

@Composable
private fun ArchivePage(
  repository: FileRepository,
  index: ArchiveIndex,
  entry: FileEntry,
  password: CharArray?,
  nested: Boolean,
  retry: (Boolean) -> Unit,
) {
  if (entry.sizeBytes !in 0..Archives.previewLimit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Text(stringResource(R.string.archive_preview_limit))
    }
    return
  }
  var source by remember(entry, password) { mutableStateOf<File?>(null) }
  var error by remember(entry, password) { mutableStateOf<Exception?>(null) }
  LaunchedEffect(entry, password) {
    try {
      withContext(previews) {
        val base = if (nested) repository.context.cacheDir else repository.root
        check(repository.hasStorageAccess() && index.file.canonicalFile.startsWith(base.canonicalFile))
        check(!Trash.reserved(index.file.path) && !FileOperations.staging(index.file.path))
        val directory = File(repository.context.cacheDir.canonicalFile, "archive-previews")
        check(directory.canonicalFile == directory && (directory.isDirectory || directory.mkdir()))
        // clear previews left by a process death without disturbing neighboring pages
        if (slots.availablePermits == previewSlots) directory.listFiles()?.forEach {
          if (it.name.startsWith("entry")) check(it.delete() || !it.exists())
        }
        slots.withPermit {
          val suffix = if (entry.name.endsWith(".pdf", true)) ".pdf" else ".tmp"
          val file = File.createTempFile("entry", suffix, directory)
          try {
            Archives.preview(index, entry.path, file, password) { ensureActive() }
            withContext(Dispatchers.Main.immediate) { source = file }
            awaitCancellation()
          } finally {
            file.delete()
          }
        }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (failure: Exception) {
      error = failure
    }
  }
  val file = source
  val failure = error
  if (file != null) Preview(entry, null, file)
  else Column(
    Modifier.fillMaxSize().padding(24.dp),
    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    when (failure) {
      null -> CircularProgressIndicator()
      is ArchiveLocked -> {
        Text(stringResource(R.string.archive_wrong))
        TextButton(onClick = { retry(failure.wrong) }) { Text(stringResource(R.string.folder_retry)) }
      }
      is ArchiveChanged -> Text(stringResource(R.string.transfer_changed))
      is ArchiveSpace -> Text(stringResource(R.string.archive_space))
      else -> Text(stringResource(R.string.viewer_failed))
    }
  }
}

@Composable
private fun ArchiveList(
  folder: ArchiveItem,
  selected: BitSet,
  enter: (String) -> Unit,
  preview: (ArchiveItem) -> Unit,
  toggle: (ArchiveItem) -> Unit,
  nested: (ArchiveItem) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  val count = selected.cardinality()
  val detail = when {
    count != 0 -> stringResource(R.string.selected_count, count)
    folder.size < 0 -> stringResource(R.string.cat_archives)
    else -> formatSize(folder.size)
  }
  LazyColumn(
    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
    contentPadding = if (aqua) PaddingValues(0.dp) else PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else ListItemDefaults.SegmentedGap),
  ) {
    item {
      Row(Modifier.fillMaxWidth().then(if (aqua) Modifier.alloy() else Modifier).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(detail, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        TextButton(onClick = { toggle(folder) }) {
          Text(stringResource(if (folder.checked(selected)) R.string.archive_none else R.string.select_all))
        }
      }
    }
    itemsIndexed(folder.children, key = { _, item -> item.path }) { index, item ->
      val shapes = ListItemDefaults.segmentedShapes(index, folder.children.size)
      val checked = item.checked(selected)
      val archive = !item.folder && Archives.suffix(item.name).isNotEmpty()
      val canPreview = item.previewable()
      val state = when {
        checked -> ToggleableState.On
        selected.nextSetBit(item.start) in item.start until item.end -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
      }
      val action = stringResource(if (checked) R.string.deselect_item else R.string.select_item)
      val label = stringResource(R.string.dual_select, action, item.name)
      fun activate() {
        when {
          item.folder -> enter(item.path)
          archive -> nested(item)
          canPreview -> preview(item)
          else -> toggle(item)
        }
      }
      @Composable
      fun info() {
        if (item.folder) Text(pluralStringResource(R.plurals.items_count, item.children.size, item.children.size))
        else if (archive) Text(stringResource(R.string.archive_browse))
        else if (canPreview) Text(formatSize(item.size) + " · " + stringResource(R.string.quick_look))
        else if (item.size >= 0) Text(formatSize(item.size))
      }
      if (aqua) Row(
        Modifier.fillMaxWidth().background(if (checked) colors.secondaryContainer else finderStripe(index))
          .clickable(onClick = ::activate).padding(start = 12.dp, end = 4.dp).heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
      ) {
        if (item.folder) AquaIcon("folder", Modifier.size(30.dp))
        else FileRowIcon(kind = fileKindFor(item.name), modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
          Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodySmall) { info() }
        }
        Box(Modifier.size(48.dp).semantics { contentDescription = label }
          .triStateToggleable(state, role = Role.Checkbox) { toggle(item) }, contentAlignment = Alignment.Center) {
          AquaMark(checked, state == ToggleableState.Indeterminate)
        }
      } else SegmentedListItem(
        modifier = Modifier.crystal(shapes.shape),
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
          containerColor = when {
            checked -> colors.secondaryContainer.panel()
            xmb -> Color.Transparent
            else -> colors.surfaceContainer.panel()
          },
        ),
        leadingContent = {
          if (item.folder) FolderRowIcon() else FileRowIcon(kind = fileKindFor(item.name))
        },
        supportingContent = { info() },
        trailingContent = {
          TriStateCheckbox(state, onClick = { toggle(item) }, modifier = Modifier.semantics { contentDescription = label })
        },
        onClick = ::activate,
      ) {
        Text(item.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  }
}
