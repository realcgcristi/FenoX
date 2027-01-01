package com.local.filemanager.ui.home

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import com.local.filemanager.data.GrantedPage as Page
import com.local.filemanager.data.Location
import com.local.filemanager.data.GrantedItem
import com.local.filemanager.data.ConnectedPlaces
import com.local.filemanager.data.export
import com.local.filemanager.data.sizeOf
import com.local.filemanager.data.granted as page
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalAqua
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.CopyPath
import com.local.filemanager.ui.browser.External
import com.local.filemanager.ui.browser.DeviceFolder
import com.local.filemanager.ui.browser.DeviceRetries
import com.local.filemanager.transfer.TransferService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.browser.SheetAction
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.rememberGlass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun ContentResolver.copy(source: Uri, target: Uri?, parent: Uri?, packages: android.content.pm.PackageManager) {
  val job = kotlinx.coroutines.currentCoroutineContext()
  val expected = sizeOf(source)
  checkNotNull(openInputStream(source)).use { input ->
    val before = if (target == null) page(checkNotNull(parent), packages).also { check(!it.loading && it.writable) } else null
    val destination = target ?: run {
      val name = checkNotNull(query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)).use {
        check(it.moveToFirst())
        it.getString(0)
      }
      require(name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name)
      val type = getType(source) ?: "application/octet-stream"
      checkNotNull(DocumentsContract.createDocument(this, checkNotNull(parent), type, name))
    }
    check(destination != source)
    if (source.authority == destination.authority) {
      check(DocumentsContract.getDocumentId(source) != DocumentsContract.getDocumentId(destination))
    }
    val created = if (before == null) null else {
      check(destination.authority == parent?.authority && destination != parent && before.items.none { it.uri == destination })
      page(parent, packages).items.single { it.uri == destination && !it.folder }
    }
    try {
      export(destination, input, expected, job)
    } catch (error: Exception) {
      if (created != null) runCatching {
        val item = page(parent, packages).items.single { it.uri == destination }
        check(item.name == created.name && !item.folder && item.flags and Document.FLAG_SUPPORTS_DELETE != 0)
        check(DocumentsContract.deleteDocument(this, destination))
      }
      throw error
    }
  }
}

@Composable
internal fun Disconnect(item: GrantedItem, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableIntStateOf(0) }
  val grant = item.grant ?: return
  fun matches(uri: Uri) = uri.authority == grant.authority && DocumentsContract.isTreeUri(uri) &&
    DocumentsContract.getTreeDocumentId(grant) == DocumentsContract.getTreeDocumentId(uri)
  WindowPrompt({ if (!busy) dismiss() }, title = { Text(stringResource(R.string.provider_remove, item.name)) },
    text = {
      Column {
        Text(stringResource(R.string.provider_disconnect))
        if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
      }
    },
    dismissButton = { PearlButton(dismiss, enabled = !busy) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({
        busy = true
        scope.launch {
          error = withContext(Dispatchers.IO) {
            runCatching {
              if (TransferService.queue.value.any {
                  it.device?.provider?.let(::matches) == true ||
                    (it.server?.origin as? Location.Device)?.folder?.let(::matches) == true ||
                    (it.server?.target as? Location.Device)?.folder?.let(::matches) == true
                }) return@runCatching R.string.clipboard_busy
              synchronized(ConnectedPlaces) {
                for (place in ConnectedPlaces.all(context)) {
                  if (place.server || place.hours == 0 || !matches(place.device().folder)) continue
                  ConnectedPlaces.save(context, place.copy(hours = 0, failed = true, reason = "provider"), expected = place)
                }
              }
              val resolver = context.contentResolver
              val saved = resolver.persistedUriPermissions.single { it.uri == grant }
              val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                (if (saved.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
              resolver.releasePersistableUriPermission(grant, flags)
              com.local.filemanager.data.FindIndex.clear(context, grant.toString())
              0
            }.getOrDefault(R.string.provider_unavailable)
          }
          busy = false
          if (error == 0) dismiss()
        }
      }, enabled = !busy) { Text(stringResource(R.string.provider_remove, item.name)) }
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Providers(onBack: () -> Unit, initial: String? = null) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val resolver = context.contentResolver
  val scope = rememberCoroutineScope()
  val snackbar = remember { SnackbarHostState() }
  var path by rememberSaveable(initial) {
    val start = arrayListOf<Uri>()
    if (initial != null) {
      val tree = Uri.parse(initial)
      start += DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }
    mutableStateOf(start)
  }
  val folder = path.lastOrNull()
  var workspace by remember { mutableStateOf(false) }
  var version by remember { mutableIntStateOf(0) }
  var cloud by remember { mutableStateOf(false) }
  var analysis by remember { mutableStateOf(false) }
  var server by remember { mutableStateOf<Location?>(null) }
  if (cloud) CloudLogin({ cloud = false }) { cloud = false; server = it }
  if (analysis && folder != null) DriveUsage(Location.Device(path)) { analysis = false; version++ }
  server?.let { ConnectedFiles(it, choose = false) { server = null } }
  var saving by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf<GrantedItem?>(null) }
  removing?.let { item -> Disconnect(item) { removing = null; version++ } }
  var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
  var page by remember(folder) { mutableStateOf<Page?>(null) }
  var failed by remember(folder) { mutableStateOf(false) }
  if (workspace) ConnectedFiles(
    if (folder == null) Location.Local(android.os.Environment.getExternalStorageDirectory()) else Location.Device(path),
    choose = folder == null,
  ) { workspace = false; version++ }
  if (saving && folder != null) RememberLocation(Location.Device(path), page?.title.orEmpty()) { saving = false }
  var copying by remember { mutableStateOf(false) }
  val revision by TransferService.revision.collectAsStateWithLifecycle()
  var selected by rememberSaveable { mutableStateOf<Uri?>(null) }
  var name by rememberSaveable { mutableStateOf("") }
  var sending by rememberSaveable { mutableStateOf(false) }
  fun choose(uri: Uri, title: String, send: Boolean) {
    selected = uri
    name = title
    sending = send
  }
  selected?.let { DeviceFolder(it, name, sending) { selected = null } }
  val permissions = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
  fun notify(message: Int) {
    scope.launch { snackbar.showSnackbar(resources.getString(message)) }
  }
  fun back() {
    if (path.isEmpty() || initial != null && path.size == 1) onBack() else path = ArrayList(path.dropLast(1))
  }
  BackHandler(enabled = folder != null) { back() }
  LaunchedEffect(folder, version, revision) {
    failed = false
    try {
      do {
        val result = withContext(Dispatchers.IO) { resolver.page(folder, context.packageManager) }
        page = result
        if (result.loading) delay(1500)
      } while (result.loading)
    } catch (error: CancellationException) {
      throw error
    } catch (_: Exception) {
      failed = true
    }
  }
  fun copy(source: Uri, destination: Uri?) {
    copying = true
    scope.launch {
      try {
        withContext(Dispatchers.IO) { resolver.copy(source, destination, folder, context.packageManager) }
        notify(R.string.provider_copied)
      } catch (error: CancellationException) {
        throw error
      } catch (_: Exception) {
        notify(R.string.export_incomplete)
      } finally {
        copying = false
        version++
      }
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val data = result.data ?: return@rememberLauncherForActivityResult
    val uri = data.data
    if (result.resultCode == Activity.RESULT_OK && uri != null) {
      try {
        check(data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        if (data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
          resolver.takePersistableUriPermission(uri, permissions)
        } else {
          resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val root = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        path = arrayListOf(root)
        version++
      } catch (_: Exception) {
        notify(R.string.provider_unavailable)
      }
    }
  }
  val sourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
    if (source != null) copy(source, null)
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val source = pending
    pending = null
    if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let {
      if (source == null) notify(R.string.export_incomplete) else copy(source, it)
    }
  }
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val backdrop = rememberGlass()
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    modifier = if (xmb || aqua || LocalGlass.current || LocalAero.current) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection),
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      if (xmb) {
        XmbBar(page?.title ?: stringResource(R.string.providers), R.drawable.xmb_accessory, ::back) {
          XmbReload({ version++ })
        }
      } else if (aqua) {
        AquaHeader(page?.title ?: stringResource(R.string.providers), ::back) {
          AquaTool(R.string.refresh, { version++ }) { Icon(Icons.Rounded.Refresh, null) }
        }
      } else if (LocalAero.current) {
        AeroHeading(page?.title ?: stringResource(R.string.providers), ::back, "Cloud") { Reload({ version++ }) }
      } else if (LocalGlass.current) {
        GlassBar(backdrop, page?.title ?: stringResource(R.string.providers), ::back) { version++ }
      } else MediumFlexibleTopAppBar(
        title = { Text(page?.title ?: stringResource(R.string.providers), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
          IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back)) }
        },
        actions = {
          IconButton(onClick = { version++ }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    val overlap = if (backdrop == null) 0.dp else padding.calculateTopPadding()
    val current = page
    key(folder) {
      LazyColumn(
        Modifier.underlay(padding, backdrop).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = overlap + 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 2.dp),
      ) {
        if (folder == null) item {
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (aqua) AquaIcon("network", Modifier.padding(end = 14.dp).size(54.dp))
            Text(stringResource(R.string.provider_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        item { DeviceRetries(folder) }
        if (folder == null) item { Option(R.string.cat_cloud, Icons.Rounded.Cloud) { cloud = true } }
        item {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
              Option(R.string.connected_files, Icons.Rounded.FolderOpen) { workspace = true }
            }
            if (folder != null && current != null) IconButton({ analysis = true }) {
              Icon(Icons.Rounded.PieChart, stringResource(R.string.cat_storage_analysis))
            }
            if (folder != null && current != null) IconButton({ saving = true }) {
              Icon(Icons.Rounded.Add, stringResource(R.string.action_add_bookmark))
            }
          }
        }
        if (folder != null && !failed && current?.title != null) item {
          Column {
            Option(R.string.device_export, Icons.Rounded.Download) { choose(folder, current.title, false) }
            if (current.writable) Option(R.string.device_import, Icons.Rounded.DriveFileMove) {
              choose(folder, current.title, true)
            }
          }
        }
        if (folder == null || current?.writable == true) item {
          HomeButton(
            enabled = !copying,
            modifier = Modifier.padding(vertical = 12.dp).heightIn(min = 48.dp),
            onClick = {
              try {
                if (folder == null) picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
                else sourcePicker.launch(arrayOf("*/*"))
              } catch (_: Exception) {
                notify(R.string.provider_unavailable)
              }
            },
          ) {
            Icon(if (folder == null) Icons.Rounded.Add else Icons.Rounded.FileUpload, null)
            Text(stringResource(if (folder == null) R.string.provider_add else R.string.provider_import), Modifier.padding(start = 8.dp))
          }
        }
        if (failed) item { Text(stringResource(R.string.provider_unavailable)) }
        if (copying || !failed && (current == null || current.loading)) item {
          LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (folder != null && !failed && current != null && current.items.isEmpty() && !current.loading) item {
          Text(stringResource(R.string.empty_folder))
        }
        val items = current?.items.orEmpty()
        itemsIndexed(items) { index, item ->
          val top = if (index == 0) 24.dp else 4.dp
          val bottom = if (index == items.lastIndex) 24.dp else 4.dp
          val shape = if (aqua) RoundedCornerShape(0.dp) else RoundedCornerShape(top, top, bottom, bottom)
          var options by remember(item.uri) { mutableStateOf(false) }
          fun open() {
            options = false
            if (item.folder) {
              path = ArrayList(path + item.uri)
            } else {
              try {
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                  setDataAndType(item.uri, item.type)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
              } catch (_: Exception) {
                notify(R.string.open_with_failed)
              }
            }
          }
          fun action() {
            options = false
            try {
              if (item.grant != null) {
                removing = item
              } else {
                pending = item.uri
                export.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                  addCategory(Intent.CATEGORY_OPENABLE)
                  type = item.type
                  putExtra(Intent.EXTRA_TITLE, item.name)
                })
              }
            } catch (_: Exception) {
              pending = null
              notify(R.string.provider_unavailable)
            }
          }
          val label = when {
            item.grant != null -> stringResource(R.string.provider_remove, item.name)
            !item.folder -> stringResource(R.string.provider_export, item.name)
            else -> null
          }
          val glyph = if (item.grant != null) Icons.Rounded.LinkOff else Icons.Rounded.Download
          if (options) BrowserSheet(item.name, { options = false }) {
            if (item.folder) {
              Option(R.string.quick_open, Icons.Rounded.FolderOpen, ::open)
              Option(R.string.transfer_copy_to, Icons.Rounded.Download) {
                options = false
                choose(item.uri, item.name, false)
              }
            } else External(item.name, item.uri, item.type) { options = false }
            CopyPath(item.uri.toString()) { options = false }
            if (label != null && !copying) SheetAction({ Text(label) }, { Icon(glyph, null) }, ::action)
          }
          Surface(
            modifier = Modifier.crystal(shape),
            shape = shape,
            color = if (xmb) Color.Transparent else if (aqua) stripe(index)
              else if (LocalAero.current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer.panel(),
          ) {
            Row(
              Modifier.fillMaxWidth().heightIn(min = if (aqua) 54.dp else 68.dp).combinedClickable(
                onClick = ::open, onLongClick = { options = true },
                onLongClickLabel = stringResource(R.string.more_options),
              ).padding(start = 14.dp, end = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              when {
                aqua && item.grant != null -> AquaIcon("drive", Modifier.size(36.dp))
                xmb && item.grant != null -> Symbol(R.drawable.xmb_accessory, Modifier.size(48.dp))
                xmb && item.folder -> Symbol(R.drawable.xmb_savedata, Modifier.size(48.dp))
                item.folder -> FolderRowIcon()
                item.thumbnail -> Thumbnail(item.uri, item.name, item.type, item.modified, item.size, providerOnly = true)
                else -> FileRowIcon(kind = fileKindFor(item.name))
              }
              Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(item.name, style = itemStyle(MaterialTheme.typography.titleMedium), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val details = item.provider ?: item.size?.let(::formatSize)
                if (details != null) {
                  Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
              if (label != null) IconButton(modifier = Modifier.crystal(), enabled = !copying, onClick = ::action) {
                Icon(glyph, label)
              }
            }
          }
        }
      }
    }
  }
}
