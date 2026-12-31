package com.local.filemanager.ui.home

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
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

private data class Item(
  val uri: Uri,
  val name: String,
  val type: String,
  val size: Long? = null,
  val grant: Uri? = null,
  val provider: String? = null,
  val modified: Long = 0L,
  val thumbnail: Boolean = false,
) {
  val folder get() = type == Document.MIME_TYPE_DIR
}

private data class Page(val title: String?, val items: List<Item>, val writable: Boolean, val loading: Boolean = false)

private fun ContentResolver.page(folder: Uri?, packages: PackageManager): Page {
  val grants = persistedUriPermissions.filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
  val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS)
  if (folder == null) {
    val roots = grants.map { grant ->
      val tree = grant.uri
      val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
      val name = runCatching {
        query(uri, columns, null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
      }.getOrNull()
      val provider = tree.authority?.let { packages.resolveContentProvider(it, 0)?.loadLabel(packages)?.toString() }
      Item(uri, name ?: tree.lastPathSegment.orEmpty(), Document.MIME_TYPE_DIR, grant = tree, provider = provider)
    }
    return Page(null, roots.sortedBy { it.name.lowercase() }, false)
  }
  val (title, flags) = checkNotNull(query(folder, columns, null, null, null)).use {
    check(it.moveToFirst())
    it.getString(0) to it.getInt(1)
  }
  val writable = flags and Document.FLAG_DIR_SUPPORTS_CREATE != 0 && grants.any {
    it.isWritePermission && it.uri.authority == folder.authority &&
      DocumentsContract.getTreeDocumentId(it.uri) == DocumentsContract.getTreeDocumentId(folder)
  }
  val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
  val projection = arrayOf(
    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
  )
  return checkNotNull(query(children, projection, null, null, null)).use { cursor ->
    check(!cursor.extras.containsKey(DocumentsContract.EXTRA_ERROR))
    val items = buildList {
      while (cursor.moveToNext()) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0))
        add(Item(
          uri, cursor.getString(1), cursor.getString(2),
          size = if (cursor.isNull(3)) null else cursor.getLong(3),
          modified = cursor.getLong(4),
          thumbnail = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            cursor.getInt(5) and Document.FLAG_SUPPORTS_THUMBNAIL != 0,
        ))
      }
    }
    val sorted = items.sortedWith(compareByDescending<Item> { it.folder }.thenBy { it.name.lowercase() })
    Page(title, sorted, writable, cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
  }
}

private fun ContentResolver.copy(source: Uri, target: Uri?, parent: Uri?) {
  checkNotNull(openInputStream(source)).use { input ->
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
    try {
      checkNotNull(openOutputStream(destination)).use { output -> input.copyTo(output) }
    } catch (error: Exception) {
      if (target == null) runCatching { DocumentsContract.deleteDocument(this, destination) }
      throw error
    }
  }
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
  var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
  var page by remember(folder) { mutableStateOf<Page?>(null) }
  var failed by remember(folder) { mutableStateOf(false) }
  var version by remember { mutableIntStateOf(0) }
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
        withContext(Dispatchers.IO) { resolver.copy(source, destination, folder) }
        notify(R.string.provider_copied)
      } catch (error: CancellationException) {
        throw error
      } catch (_: Exception) {
        notify(R.string.provider_copy_failed)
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
    if (result.resultCode == Activity.RESULT_OK && source != null) result.data?.data?.let { copy(source, it) }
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
                resolver.releasePersistableUriPermission(item.grant, permissions)
                version++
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
