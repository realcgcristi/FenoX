package com.local.filemanager.ui.home

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract.Document
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.DeviceCopy
import com.local.filemanager.transfer.archiveDrive
import com.local.filemanager.transfer.ServerCopy
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.analysis.Find
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.Preview
import com.local.filemanager.ui.viewer.NetworkGallery
import com.local.filemanager.ui.viewer.photoImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Location.description() = when (this) {
  is Location.Local -> if (cache != null) stringResource(R.string.connected_saved) else directory.path
  is Location.Device -> folder.authority.orEmpty() + " · " + android.provider.DocumentsContract.getDocumentId(folder)
  is Location.Server -> client.address.trimEnd('/') + "/" + path.joinToString("/")
}

private class DriveTab(initial: Location, val title: String, focus: String? = null) {
  var location by mutableStateOf(initial)
  var highlighted by mutableStateOf(focus)
  var page by mutableStateOf<Listing?>(null)
  var loading by mutableStateOf(true)
  var revision by mutableIntStateOf(0)
  val list = LazyListState()
  val label get() = when (val current = location) {
    is Location.Local -> if (current.directory == (current.cache ?: Environment.getExternalStorageDirectory())) title
      else current.directory.name
    is Location.Device -> page?.title?.takeIf { it.isNotBlank() } ?: title
    is Location.Server -> current.path.lastOrNull() ?: title
  }
  fun open(next: Location) {
    location = next
    highlighted = null
    page = null
    loading = true
    list.requestScrollToItem(0)
  }
}

private data class DriveSelection(val drive: DriveTab, val source: Location, val files: List<LinkedItem>)
private data class DriveTransfer(val selection: DriveSelection, val target: Location, val title: String, val move: Boolean,
  val deferred: Boolean = false)
private data class DriveUpdate(val origin: Location, val items: List<LinkedItem>, val action: Int,
  val target: Location? = null, val excluded: Int = 0)
private data class Reading(val name: String, val size: Long, val bytes: Long = 0)
internal data class DriveSample(
  val origin: Location, val item: LinkedItem, val album: List<LinkedItem> = emptyList(),
  val page: Int = 0, val line: Int = 0,
)

@Composable
internal fun ConnectedButton(path: String, labeled: Boolean = false) {
  var opened by remember { mutableStateOf(false) }
  if (labeled) com.local.filemanager.ui.browser.Option(R.string.connected_files, Icons.Rounded.Storage) { opened = true }
  else ToolButton({ opened = true }, Modifier.crystal()) {
    Icon(Icons.Rounded.Storage, stringResource(R.string.connected_files))
  }
  if (opened) ConnectedFiles(Location.Local(File(path)), choose = true) { opened = false }
}

@Composable
internal fun ConnectedFiles(initial: Location, choose: Boolean, focus: String? = null,
  upload: Pair<Location.Server, String>? = null, close: () -> Unit) {
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    dismissOnBackPress = false, dismissOnClickOutside = false)) {
    DialogBars()
    val context = LocalContext.current
    val resources = LocalResources.current
    val storage = stringResource(R.string.internal_storage)
    val root = Environment.getExternalStorageDirectory()
    val initialLabel = if (initial is Location.Local && initial.cache == null) storage else initial.description()
    val tabs = remember {
      val first = DriveTab(initial, initialLabel, focus)
      mutableStateListOf(first).apply {
        if (initial.local() == null) add(DriveTab(Location.Local(root), storage))
      }
    }
    var active by remember { mutableStateOf(tabs.first()) }
    var secondary by remember { mutableStateOf(tabs.getOrNull(1)) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    var split by remember { mutableStateOf(choose || wide) }
    var add by remember { mutableStateOf(choose) }
    var expanded by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf<DriveSelection?>(null) }
    var checking by remember { mutableStateOf<DeviceCopy?>(null) }
    checking?.let { job ->
      com.local.filemanager.ui.browser.DeviceReview(job, { checking = null }) { checking = null; mark = null }
    }
    var preview by remember { mutableStateOf<DriveSample?>(null) }
    var rememberFolder by remember { mutableStateOf<Boolean?>(null) }
    var backup by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf(false) }
    var analysis by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Location.Server, RemoteEntry>?>(null) }
    var change by remember { mutableStateOf<DriveUpdate?>(null) }
    var trash by remember { mutableStateOf<Location.Server?>(null) }
    var send by remember { mutableStateOf<DriveTransfer?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val revision by TransferService.revision.collectAsStateWithLifecycle()
    val settings = SettingsStore.get(context)
    val hidden by settings.hidden.collectAsStateWithLifecycle()
    val omissions by settings.omissions.collectAsStateWithLifecycle()
    var reading by remember { mutableStateOf<Reading?>(null) }
    var running by remember { mutableStateOf<Job?>(null) }
    val selected = mark
    val page = active.page
    val here = active.location
    val second = secondary?.takeIf { split && it != active }
    val target = when {
      selected == null -> null
      selected.drive != active -> active
      else -> second
    }
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme

    fun back() {
      if (busy) return
      val parent = active.location.parent()
      when {
        mark != null -> mark = null
        parent != null -> active.open(parent)
        else -> close()
      }
    }
    fun activate(drive: DriveTab) {
      if (active == drive) return
      if (secondary == drive || secondary == null) secondary = active
      active = drive
    }
    fun append(location: Location, label: String) {
      val next = DriveTab(location, label)
      tabs.add(next)
      secondary = active
      active = next
      add = false
    }
    fun toggle(drive: DriveTab, item: LinkedItem) {
      val previous = mark
      if (previous != null && previous.drive != drive) return
      val old = previous?.files.orEmpty()
      val next = if (item in old) old - item else old + item
      mark = if (next.isEmpty()) null else DriveSelection(drive, drive.location, next)
    }
    fun choose(drive: DriveTab, item: LinkedItem) {
      activate(drive)
      when {
        mark?.drive == drive -> toggle(drive, item)
        item.folder -> runCatching { drive.location.child(item) }.onSuccess(drive::open).onFailure {
          Toast.makeText(context, R.string.folder_unreadable, Toast.LENGTH_SHORT).show()
        }
        else -> preview = DriveSample(drive.location, item, drive.page?.items.orEmpty())
      }
    }
    fun action(action: DriveUpdate, name: String) {
      if (busy) return
      busy = true
      change = null
      running = scope.launch {
        try {
          val count = withContext(Dispatchers.IO) {
            if (action.items.isEmpty()) {
              if (runCatching { action.origin.create(context, name) }.isSuccess) 1 else 0
            } else action.items.count { item ->
              ensureActive()
              try {
                if (action.action == R.string.remote_trash) {
                  reading = Reading(item.name, item.bytes)
                  RemoteTrash(context, action.origin as Location.Server).move(item) {
                    reading = Reading(item.name, item.bytes, it)
                  }
                } else withContext(NonCancellable) {
                  action.origin.change(context, item, action.target, name.ifEmpty { item.name })
                }
                true
              } catch (cancel: CancellationException) {
                throw cancel
              } catch (_: Exception) { false }
            }
          }
          val expected = action.items.size.coerceAtLeast(1)
          Toast.makeText(context, resources.getString(R.string.connected_partial, count, expected - count), Toast.LENGTH_LONG).show()
        } catch (cancel: CancellationException) {
          Toast.makeText(context, R.string.transfer_cancelled, Toast.LENGTH_SHORT).show()
          throw cancel
        } finally {
          reading = null
          running = null
          mark = null
          tabs.forEach { it.revision++ }
          busy = false
        }
      }
    }
    fun queue(request: DriveTransfer) {
      send = null
      val source = request.selection.source
      val destination = request.target
      val files = request.selection.files
      if (request.deferred) {
        busy = true
        scope.launch {
          try {
            val transfer = ServerCopy(source, destination, files, request.title)
            withContext(Dispatchers.IO) { transfer.hold(context) { !isActive } }
            mark = null
            Toast.makeText(context, R.string.connected_progress, Toast.LENGTH_SHORT).show()
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: ServerCopy.HiddenSelection) {
            Toast.makeText(context, R.string.hidden_copy, Toast.LENGTH_LONG).show()
          } catch (_: Exception) {
            Toast.makeText(context, R.string.transfer_changed, Toast.LENGTH_LONG).show()
          } finally {
            busy = false
          }
        }
        return
      }
      if (source.local() != null && destination.local() != null) {
        val mode = if (request.move) ClipboardMode.Cut else ClipboardMode.Copy
        val paths = files.map { File(source.local(), it.name).path }
        if (TransferService.enqueue(context, FileClipboardState(mode, paths), checkNotNull(destination.local()))) close()
        else Toast.makeText(context, R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
        return
      }
      if (request.move) {
        action(DriveUpdate(source, files, R.string.move_here, destination), "")
        return
      }
      if (files.size == 1 && source.local() != null && destination is Location.Device) {
        val item = files.single()
        checking = DeviceCopy(Uri.fromFile(File(source.local(), item.name)), destination.folder, item.name, request.title)
        return
      }
      val transfers = files.filter { item ->
        item.folder && (source is Location.Device && destination.local() != null ||
          source.local() != null && destination is Location.Device)
      }
      val remaining = files - transfers.toSet()
      var queued = 0
      for (item in transfers) {
        val from = item.grant?.uri ?: Uri.fromFile(File(source.local(), item.name))
        val to = if (destination is Location.Device) destination.folder else Uri.fromFile(checkNotNull(destination.local()))
        if (DeviceCopy(from, to, item.name, request.title).enqueue(context)) queued++
      }
      if (remaining.isNotEmpty() && ServerCopy(source, destination, remaining, request.title).enqueue(context)) queued += remaining.size
      if (queued > 0) mark = null
      Toast.makeText(context, if (queued == files.size) R.string.connected_progress else R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
    }

    BackHandler { back() }
    for (drive in tabs) key(drive) {
      val location = drive.location
      val visible = drive == active || drive == second
      LaunchedEffect(location, drive.revision, revision, hidden, omissions, visible) {
        if (location.onPhone()?.let { settings.omitted(it.path) } == true) {
          if (mark?.drive == drive) mark = null
          drive.open(Location.Local(root))
          return@LaunchedEffect
        }
        if (!visible) return@LaunchedEffect
        drive.loading = true
        try {
          val result = withContext(Dispatchers.IO) { location.browser(context, hidden) }
          drive.page = result
          val current = mark
          if (current != null && current.drive == drive && !busy) {
            val fresh = result.items.toHashSet()
            if (current.files.any { it !in fresh }) {
              mark = null
              Toast.makeText(context, R.string.transfer_changed, Toast.LENGTH_SHORT).show()
            }
          }
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          drive.page = null
        } finally {
          drive.loading = false
        }
      }
    }
    val strip = rememberLazyListState()
    LaunchedEffect(active) { strip.scrollToItem(tabs.indexOf(active).coerceAtLeast(0)) }
    Column(Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding()) {
      Row(Modifier.fillMaxWidth().then(if (LocalAqua.current) Modifier.alloy() else Modifier.crystal()),
        verticalAlignment = Alignment.CenterVertically) {
        ToolButton(close, enabled = !busy) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
        val compact = LocalConfiguration.current.screenWidthDp < 270 + 190 * LocalConfiguration.current.fontScale
        Text(upload?.second ?: stringResource(if (compact) R.string.tabs else R.string.connected_files), Modifier.weight(1f), style = type.titleMedium,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        ToolButton({ finding = true }, enabled = !busy) { Icon(Icons.Rounded.Search, stringResource(R.string.find_drives)) }
        ToolButton({ add = true }, enabled = !busy) { Icon(Icons.Rounded.Add, stringResource(R.string.new_tab)) }
        ToolButton({
          if (tabs.size == 1) { split = true; add = true }
          else split = !split
        }, Modifier.semantics { this.selected = split && second != null }, enabled = !busy) {
          Icon(Icons.Rounded.ViewWeek, stringResource(R.string.dual_panes), tint = if (second != null) colors.primary else colors.onSurface)
        }
        Box {
          ToolButton({ expanded = true }, enabled = !busy) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options)) }
          ActionMenu(expanded, { expanded = false }) {
            MenuEntry({ Text(stringResource(R.string.refresh)) }, { expanded = false; active.revision++ })
            MenuEntry({ Text(stringResource(R.string.new_tab)) }, { expanded = false; append(here, active.title) })
            if (tabs.size > 1) MenuEntry({ Text(stringResource(R.string.close_tab)) }, {
              expanded = false
              if (mark?.drive == active) mark = null
              tabs.remove(active)
              active = secondary ?: tabs.first()
              secondary = tabs.firstOrNull { it != active }
            })
            if (here !is Location.Local) {
              MenuEntry({ Text(stringResource(R.string.action_add_bookmark)) }, { expanded = false; rememberFolder = false })
              MenuEntry({ Text(stringResource(R.string.connected_offline)) }, { expanded = false; rememberFolder = true })
            }
            MenuEntry({ Text(stringResource(R.string.cat_storage_analysis)) }, { expanded = false; analysis = true })
            if (here is Location.Server) MenuEntry({ Text(stringResource(R.string.remote_login)) }, {
              expanded = false
              profile = true
            })
            if (here.archiveDrive()) MenuEntry(
              { Text(stringResource(R.string.safe_backup)) }, { expanded = false; backup = true },
            )
            if (here is Location.Server && here.client.canMove) MenuEntry(
              { Text(stringResource(R.string.sync_folders)) }, { expanded = false; pairing = true },
            )
            if (here is Location.Server && here.client.canMove) MenuEntry(
              { Text(stringResource(R.string.remote_trash)) }, { expanded = false; trash = here },
            )
            if (here is Location.Server) MenuEntry(
              { Text(stringResource(R.string.connected_writes)) },
              {
                expanded = false
                if (mark?.drive == active) mark = null
                active.open(here.copy(writable = !here.writable))
              },
              trailingIcon = { if (here.writable) Icon(Icons.Rounded.Check, null) },
            )
            if (page?.writable == true) MenuEntry({ Text(stringResource(R.string.new_folder)) }, {
              expanded = false
              change = DriveUpdate(here, emptyList(), R.string.new_folder)
            })
            if (page != null && page.items.isNotEmpty() && (selected == null || selected.drive == active))
              MenuEntry({ Text(stringResource(R.string.select_all)) }, {
                expanded = false
                mark = DriveSelection(active, here, page.items)
              })
          }
        }
      }
      LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(tabs) { tab ->
          ScopeButton(tab == active, { activate(tab) }, enabled = !busy, label = {
            Text(tab.label, Modifier.widthIn(max = 164.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }, leadingIcon = {
            Icon(when (tab.location) {
              is Location.Local -> Icons.Rounded.Folder
              is Location.Device -> Icons.Rounded.Storage
              is Location.Server -> Icons.Rounded.Cloud
            }, null)
          })
        }
      }
      if (here is Location.Server) InterruptedCopies(here)
      else if (upload != null) InterruptedCopies(upload.first.copy(writable = false))
      if (busy && reading == null) LoadingBar(Modifier.fillMaxWidth())
      reading?.let { Verification(it) { running?.cancel() } }
      BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        @Composable
        fun pane(drive: DriveTab, modifier: Modifier) {
          key(drive) {
            DrivePane(drive, modifier, drive == active, selected?.takeIf { it.drive == drive }, !busy,
              activate = { activate(drive) },
              up = {
                if (mark?.drive == drive) mark = null
                drive.location.parent()?.let { drive.open(it) }
              },
              open = { choose(drive, it) },
              toggle = { toggle(drive, it) })
          }
        }
        if (second == null) pane(active, Modifier.fillMaxSize())
        else {
          val left = if (tabs.indexOf(active) < tabs.indexOf(second)) active else second
          val right = if (left == active) second else active
          if (maxWidth >= 600.dp || maxWidth > maxHeight * 1.6f) Row(Modifier.fillMaxSize()) {
            pane(left, Modifier.weight(1f).fillMaxHeight())
            VerticalDivider()
            pane(right, Modifier.weight(1f).fillMaxHeight())
          } else Column(Modifier.fillMaxSize()) {
            pane(left, Modifier.weight(1f).fillMaxWidth())
            HorizontalDivider()
            pane(right, Modifier.weight(1f).fillMaxWidth())
          }
        }
      }
      if (selected == null) Text(stringResource(R.string.connected_hint), Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        style = type.bodySmall, color = colors.onSurfaceVariant)
      else {
        HorizontalDivider()
        val files = selected.files
        val source = selected.source
        val canChange = selected.drive.page?.writable == true && files.none { it.folder } && !busy
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically) {
          ToolButton({ mark = null }, enabled = !busy) { Icon(Icons.Rounded.Close, stringResource(R.string.archive_none)) }
          Text(stringResource(R.string.selected_count, files.size), style = type.labelLarge)
          if (upload != null && source.local() != null) PearlButton({
            send = DriveTransfer(selected, upload.first, upload.second, move = false, deferred = true)
          }, enabled = !busy) {
            Text(stringResource(R.string.remote_upload) + " · " + upload.second)
          }
          if (target != null && target.page?.writable == true && !source.same(target.location)) {
            PearlButton({ send = DriveTransfer(selected, target.location, target.label, false) }, enabled = !busy && !target.loading) {
              Text(stringResource(R.string.copy_here) + " · " + target.label.take(18))
            }
            if (canChange && source.moveTo(target.location) && files.all { it.supports(Document.FLAG_SUPPORTS_MOVE) })
              PearlButton({ send = DriveTransfer(selected, target.location, target.label, true) }, enabled = !target.loading) {
                Text(stringResource(R.string.move_here))
              }
          } else PearlButton({ add = true }, enabled = !busy) { Text(stringResource(R.string.transfer_copy_to)) }
          val text = files.singleOrNull()?.remote
          if (canChange && source is Location.Server && text != null && text.editableOn(source))
            ToolButton({ editing = source to text }) { Icon(Icons.Rounded.TextSnippet, stringResource(R.string.edit_text_file)) }
          if (canChange && files.size == 1 && files.first().supports(Document.FLAG_SUPPORTS_RENAME))
            ToolButton({ change = DriveUpdate(source, files, R.string.action_rename, source) }) {
              Icon(Icons.Rounded.Edit, stringResource(R.string.action_rename))
            }
          if (canChange && files.all { it.supports(Document.FLAG_SUPPORTS_DELETE) })
            ToolButton({
              val safe = files.filter { RemoteTrash.supports(source, listOf(it)) }
              change = if (safe.isEmpty()) DriveUpdate(source, files, R.string.action_delete)
                else DriveUpdate(source, safe, R.string.remote_trash, excluded = files.size - safe.size)
            }) {
              Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete))
            }
        }
      }
    }
    if (profile && here is Location.Server) SaveServer(here) { profile = false }
    trash?.let { server -> RemoteBin(server) { trash = null; tabs.forEach { it.revision++ } } }
    if (analysis) DriveUsage(here) { analysis = false; tabs.forEach { it.revision++ } }
    editing?.let { (server, entry) ->
      ServerEditor(server, entry) { editing = null; mark = null; tabs.forEach { it.revision++ } }
    }
    if (add) LocationPicker({ add = false }, ::append)
    if (finding) Find("", { finding = false }, tabs.map { it.location }) { location, id ->
      val tab = tabs.find { it.location == location }
      if (tab == null) append(location, if (location.local() != null) storage else id) else activate(tab)
      active.highlighted = id
    }
    rememberFolder?.let { pin -> RememberLocation(here, active.label, pin) { rememberFolder = null } }
    if (backup) Backups(here) { backup = false }
    if (pairing && here is Location.Server) NasSync(here, secondary?.location?.local()) { pairing = false }
    preview?.let { sample -> DrivePreview(sample) { preview = null } }
    change?.let { request -> DriveChange(request, { change = null }) { action(request, it) } }
    send?.let { request ->
      val moving = request.move
      val local = request.selection.source.local() != null && request.target.local() != null
      val conflicts = remember(request, target?.page) {
        if (!request.deferred && request.selection.source.local() != null &&
          request.target is Location.Server && request.target.client.cloud) {
          val names = target?.takeIf { it.location == request.target }?.page?.items.orEmpty()
            .mapTo(hashSetOf()) { it.name.lowercase() }
          request.selection.files.filter { it.name.lowercase() in names }
        } else emptyList()
      }
      WindowPrompt(
        onDismissRequest = { send = null }, modifier = Modifier.popup(AlertDialogDefaults.shape),
        containerColor = AlertDialogDefaults.containerColor.panel(),
        title = { Text(stringResource(if (moving) R.string.move_here else R.string.copy_here)) },
        text = {
          Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.source_folder, request.selection.source.description()))
            Text(stringResource(R.string.dual_to, request.target.description()), style = type.titleMedium)
            Text(stringResource(R.string.selected_count, request.selection.files.size))
            if (request.deferred) {
              Text(request.title, style = type.titleMedium)
              Text(stringResource(R.string.transfer_interrupted) + " → " + stringResource(R.string.transfer_resume))
              Text(stringResource(R.string.transfer_review))
            } else if (!moving && !local) {
              Text(stringResource(R.string.connected_copy))
              if (conflicts.isNotEmpty()) {
                Text(stringResource(R.string.paste_conflict), color = colors.error)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                  items(conflicts) { Text(it.name, style = type.bodySmall) }
                }
              }
              if (request.target.local() == null) Text(stringResource(R.string.connected_capacity))
            }
          }
        },
        dismissButton = { PearlButton({ send = null }) { Text(stringResource(R.string.delete_cancel)) } },
        confirmButton = {
          if (conflicts.isEmpty()) ActionButton({ queue(request) }) {
            Text(stringResource(if (moving) R.string.move_here else R.string.copy_here))
          } else ActionButton({
            val files = request.selection.files - conflicts.toSet()
            queue(request.copy(selection = request.selection.copy(files = files)))
          }, enabled = conflicts.size < request.selection.files.size) { Text(stringResource(R.string.paste_skip)) }
        },
      )
    }
  }
}

@Composable
private fun DrivePane(
  drive: DriveTab, modifier: Modifier, active: Boolean, picked: DriveSelection?, enabled: Boolean,
  activate: () -> Unit, up: () -> Unit, open: (LinkedItem) -> Unit, toggle: (LinkedItem) -> Unit,
) {
  val page = drive.page
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val chosen = remember(picked) { picked?.files.orEmpty().toHashSet() }
  val context = LocalContext.current
  val focus = drive.highlighted
  LaunchedEffect(page, focus) {
    if (page == null || focus == null) return@LaunchedEffect
    val index = page.items.indexOfFirst { it.id == focus }
    if (index >= 0) {
      drive.list.scrollToItem(index)
      delay(2300)
    } else Toast.makeText(context, R.string.paste_error_not_found, Toast.LENGTH_SHORT).show()
    drive.highlighted = null
  }
  Column(modifier) {
    Row(Modifier.fillMaxWidth().background(if (active) colors.secondaryContainer else colors.surfaceContainerHigh)
      .clickable(enabled, onClick = activate), verticalAlignment = Alignment.CenterVertically) {
      ToolButton(up, enabled = enabled && drive.location.parent() != null) {
        Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up))
      }
      val detail = drive.location.description()
      Column(Modifier.weight(1f)) {
        Text(drive.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = type.titleSmall)
        Text(detail, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = type.bodySmall)
      }
      if (page?.writable == false) Icon(Icons.Rounded.Lock, stringResource(R.string.connected_readonly), Modifier.size(18.dp))
      ToolButton({ drive.revision++ }, enabled = enabled && !drive.loading) {
        Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
      }
    }
    if (drive.loading) LoadingBar(Modifier.fillMaxWidth())
    when {
      page == null && !drive.loading -> PearlButton({ drive.revision++ }, Modifier.fillMaxWidth().padding(10.dp)) {
        Text(stringResource(if (drive.location is Location.Server) R.string.remote_failed else R.string.provider_unavailable))
      }
      page == null -> Unit
      page.items.isEmpty() -> Text(stringResource(R.string.empty_folder), Modifier.padding(16.dp))
      else -> LazyColumn(Modifier.fillMaxSize(), state = drive.list) {
        items(page.items, key = { it.id }) { item ->
          val selected = item in chosen
          Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(if (selected || focus == item.id) colors.primaryContainer else colors.surface)
            .semantics { this.selected = selected }
            .combinedClickable(enabled = enabled && !drive.loading, role = Role.Button, onClick = { open(item) },
              onLongClick = { toggle(item) }, onLongClickLabel = stringResource(R.string.select_item))
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val grant = item.grant
            when {
              item.folder -> FolderRowIcon()
              grant?.thumbnail == true -> Thumbnail(grant.uri, grant.name, grant.type, grant.modified, grant.size, providerOnly = true)
              else -> FileRowIcon(kind = fileKindFor(item.name))
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
              Text(item.name, style = type.bodyLarge, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
              if (!item.folder && item.bytes >= 0) Text(formatSize(item.bytes), style = type.bodySmall,
                color = colors.onSurfaceVariant)
            }
            if (picked != null) AquaCheck(selected, null)
            else if (item.folder) Icon(Icons.Rounded.ChevronRight, null)
          }
        }
      }
    }
  }
}

@Composable
private fun DriveChange(request: DriveUpdate, close: () -> Unit, run: (String) -> Unit) {
  val recycle = request.action == R.string.remote_trash
  val deleting = request.action == R.string.action_delete || recycle
  val local = request.origin.local() != null
  var name by remember { mutableStateOf(request.items.singleOrNull()?.name.orEmpty()) }
  val label = when {
    !deleting -> request.action
    recycle -> R.string.remote_trash
    local -> R.string.delete_title
    else -> R.string.connected_delete
  }
  WindowPrompt(
    onDismissRequest = close, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(label)) },
    text = {
      if (deleting) Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(request.origin.description(), style = MaterialTheme.typography.titleSmall)
        Text(when {
          recycle -> stringResource(R.string.remote_recycle)
          local -> stringResource(R.string.delete_message_multiple, request.items.size)
          else -> stringResource(R.string.connected_permanent)
        })
        if (recycle) {
          val size = if (request.items.any { it.bytes < 0 }) -1L else request.items.sumOf { it.bytes }
          Text(readCost(size))
          if (request.excluded > 0) Text(stringResource(R.string.remote_separate))
        }
        for (item in request.items.take(12)) Text(item.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        if (request.items.size > 12) Text(stringResource(R.string.selected_count, request.items.size))
      } else EntryField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.rename_label)) })
    },
    dismissButton = { PearlButton(close) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({ run(if (deleting) "" else name) },
        enabled = deleting || FileOperations.isValidName(name) && name != request.items.singleOrNull()?.name &&
          (request.origin !is Location.Server || !reserved(name))) {
        Text(stringResource(if (deleting) request.action else R.string.rename_confirm))
      }
    },
  )
}

@Composable
private fun readable(bytes: Long) = if (bytes < 0) stringResource(R.string.unknown) else formatSize(bytes)

@Composable
private fun readCost(bytes: Long) = if (bytes < 0) stringResource(R.string.remote_read_unknown)
  else stringResource(R.string.remote_read_size, formatSize(bytes))

@Composable
private fun Verification(progress: Reading, cancel: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(progress.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(stringResource(R.string.verify_checking) + " " + formatSize(progress.bytes) + " / " + readable(progress.size))
    }
    PearlButton(cancel) { Text(stringResource(R.string.rename_cancel)) }
  }
}

@Composable
internal fun RemoteBin(server: Location.Server, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val resources = LocalResources.current
  val store = remember(server) { RemoteTrash(context.applicationContext, server) }
  var refresh by remember { mutableIntStateOf(0) }
  var unavailable by remember { mutableStateOf(false) }
  val entries by produceState<List<RemoteRemoval>?>(null, store, refresh) {
    value = null
    unavailable = false
    value = withContext(Dispatchers.IO) { store.review { unavailable = true } }
  }
  var running by remember { mutableStateOf<Job?>(null) }
  val busy = running != null
  var reading by remember { mutableStateOf<Reading?>(null) }
  var failed by remember { mutableStateOf(false) }
  var pending by remember { mutableStateOf<Pair<RemoteRemoval, Boolean>?>(null) }
  fun finish(row: RemoteRemoval, remove: Boolean, name: String) {
    if (busy) return
    failed = false
    running = scope.launch {
      try {
        val result = withContext(Dispatchers.IO) {
          store.finish(row, remove, name) { reading = Reading(name, row.bytes, it) }
        }
        if (!remove && result.isNotEmpty())
          Toast.makeText(context, resources.getString(R.string.trash_restored, result), Toast.LENGTH_LONG).show()
      } catch (cancel: CancellationException) {
        Toast.makeText(context, R.string.transfer_cancelled, Toast.LENGTH_SHORT).show()
        throw cancel
      } catch (_: Exception) { failed = true }
      finally { reading = null; running = null; refresh++ }
    }
  }
  com.local.filemanager.ui.viewer.Inspect(stringResource(R.string.remote_trash), server.client.address,
    { if (!busy) close() }, { if (!busy) refresh++ }) {
    if (busy || entries == null) LoadingBar(Modifier.fillMaxWidth())
    reading?.let { Verification(it) { running?.cancel() } }
    if (!server.writable) Text(stringResource(R.string.connected_readonly))
    if (failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
    if (unavailable) Text(stringResource(R.string.skip_unreadable), color = MaterialTheme.colorScheme.error)
    else if (entries?.isEmpty() == true) Text(stringResource(R.string.empty_folder))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
      items(entries.orEmpty(), key = { (it.path + it.marker).joinToString("/") }) { row ->
        Text((row.path + row.name).joinToString("/"))
        Text(listOfNotNull(if (row.time > 0) formatDate(row.time) else null, row.marker).joinToString(" · "),
          style = MaterialTheme.typography.bodySmall)
        if (!trashMarker.matches(row.marker)) Text(stringResource(
          if (row.marker.endsWith(".bak")) R.string.remote_old_text else R.string.remote_new_text))
        FlowRow {
          PearlButton({ pending = row to false }, enabled = !busy && (server.writable || row.missing)) {
            Text(stringResource(if (row.missing) R.string.recent_remove else R.string.restore))
          }
          if (!row.unknown && !row.missing) PearlButton({ pending = row to true }, enabled = !busy && server.writable) {
            Text(stringResource(R.string.trash_permanent))
          }
        }
      }
    }
    pending?.let { (row, remove) ->
      var name by remember(row) { mutableStateOf(row.name) }
      val action = when {
        row.missing -> R.string.recent_remove
        remove -> R.string.trash_permanent
        else -> R.string.restore
      }
      WindowPrompt({ pending = null }, title = { Text(stringResource(action)) },
        text = {
          Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text((row.path + row.name).joinToString("/"))
            if (row.missing) Text(stringResource(R.string.remote_missing_record))
            else {
              if (remove) Text(stringResource(R.string.connected_permanent))
              if (row.unknown) {
                Text(stringResource(R.string.remote_unidentified))
                EntryField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                  label = { Text(stringResource(R.string.rename_label)) })
              }
              Text(readCost(row.bytes))
            }
          }
        },
        confirmButton = {
          ActionButton({ pending = null; finish(row, remove, name) },
            enabled = !row.unknown || FileOperations.isValidName(name) && !reserved(name)) { Text(stringResource(action)) }
        },
        dismissButton = { PearlButton({ pending = null }) { Text(stringResource(R.string.delete_cancel)) } })
    }
  }
}

@Composable
internal fun DrivePreview(sample: DriveSample, close: () -> Unit) {
  val context = LocalContext.current
  val item = sample.item
  val remote = item.remote
  if (sample.origin is Location.Server && remote != null && photoImage(item.name)) {
    val entries = remember(sample) { sample.album.mapNotNull { it.remote } }
    NetworkGallery(sample.origin, entries, remote, close)
    return
  }
  var file by remember { mutableStateOf<File?>(null) }
  var error by remember { mutableStateOf<Int?>(null) }
  LaunchedEffect(sample) {
    var temporary: File? = null
    try {
      file = withContext(Dispatchers.IO) {
        sample.origin.current(context, item)
        if (sample.origin is Location.Local) File(sample.origin.directory, item.name)
        else {
          val limit = 32L * 1024 * 1024
          require(item.bytes <= limit)
          val directory = File(context.cacheDir, "drive-previews")
          check(directory.isDirectory || directory.mkdirs())
          val suffix = item.name.substringAfterLast('.', "").takeIf {
            it.length in 1..10 && it.all(Char::isLetterOrDigit)
          } ?: "tmp"
          val file = File.createTempFile("view", ".$suffix", directory)
          temporary = file
          sample.origin.read(context, item) { input ->
            file.outputStream().use { out ->
              val buffer = ByteArray(64 * 1024)
              var bytes = 0L
              while (true) {
                ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                bytes += count
                require(bytes <= limit)
                out.write(buffer, 0, count)
              }
              check(item.bytes < 0 || bytes == item.bytes)
            }
          }
          file
        }
      }
      kotlinx.coroutines.awaitCancellation()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: IllegalArgumentException) {
      error = R.string.connected_preview
    } catch (_: Exception) {
      error = R.string.viewer_failed
    } finally {
      withContext(NonCancellable + Dispatchers.IO) { temporary?.delete() }
    }
  }
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
      Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(item.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        ToolButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
      }
      val opened = file
      if (opened != null) Preview(FileEntry(item.name, opened.path, false, opened.length(), item.modified), null,
        initialPage = sample.page, line = sample.line)
      else error?.let { Text(stringResource(it), Modifier.padding(16.dp)) } ?: LoadingBar(Modifier.fillMaxWidth())
    }
  }
}
