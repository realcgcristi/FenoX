package com.local.filemanager.ui.home

import android.Manifest
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalAqua
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.ConnectedPlace
import com.local.filemanager.data.Location
import com.local.filemanager.data.Remote
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.data.RemoteError
import com.local.filemanager.data.VerifyKey
import com.local.filemanager.data.formatSize
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.playback.Stream
import com.local.filemanager.playback.Streams
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.CopyPath
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.AeroCommand
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Connection : ViewModel() {
  var address by mutableStateOf("")
  var username by mutableStateOf("")
  var password by mutableStateOf("")
  var server by mutableStateOf<Remote?>(null)
    private set
  var path by mutableStateOf(emptyList<String>())
    private set
  var entries by mutableStateOf(emptyList<RemoteEntry>())
    private set
  var busy by mutableStateOf(false)
    private set
  var message by mutableStateOf<Int?>(null)
  var pending: String? = null
  var verification by mutableStateOf<VerifyKey?>(null)
  var bookmark by mutableStateOf<ConnectedPlace?>(null)
  var writable by mutableStateOf(false)

  fun choose(place: ConnectedPlace) {
    disconnect()
    address = place.address
    username = ""
    bookmark = place
  }

  fun disconnect() {
    server?.let(Streams::disconnect)
    server = null
    username = ""
    password = ""
    entries = emptyList()
    path = emptyList()
    pending = null
    message = null
    verification = null
    bookmark = null
    writable = false
  }

  private fun execute(operation: suspend () -> Unit) {
    if (busy) return
    busy = true
    viewModelScope.launch {
      try {
        operation()
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (key: VerifyKey) {
        verification = key
      } catch (error: Exception) {
        message = when (error) {
          is SSLException -> R.string.remote_certificate
          is SocketException, is SocketTimeoutException, is UnknownHostException -> R.string.remote_unreachable
          is IllegalArgumentException -> if (server == null) R.string.remote_address_error else R.string.remote_failed
          is RemoteError -> when (error.status) {
            401, 530 -> R.string.remote_credentials
            412, 553 -> R.string.remote_duplicate
            403, 550 -> R.string.remote_denied
            495 -> R.string.remote_changed
            else -> R.string.remote_failed
          }
          else -> R.string.remote_failed
        }
      } finally {
        busy = false
      }
    }
  }

  private suspend fun children(client: Remote, target: List<String>) = withContext(Dispatchers.IO) {
    client.list(target).sortedWith(compareByDescending<RemoteEntry> { it.directory }.thenBy { it.name.lowercase() })
  }

  fun browse(target: List<String> = if (server == null) bookmark?.path ?: path else path, verified: VerifyKey? = null) = execute {
    verification = null
    val client = server ?: Remote(address.trim(), username, password, verified?.key)
    val result = children(client, target)
    server = client
    password = ""
    path = target
    entries = result
  }

  fun download(resolver: ContentResolver, uri: Uri) = execute {
    val client = requireNotNull(server)
    val target = path + requireNotNull(pending)
    pending = null
    withContext(Dispatchers.IO) {
      requireNotNull(resolver.openOutputStream(uri)).use { client.download(target, it) }
    }
    message = R.string.remote_done
  }

  fun create(name: String) = change { it.mkdir(path + name) }

  fun upload(resolver: ContentResolver, uri: Uri) = change { client ->
    val column = OpenableColumns.DISPLAY_NAME
    val name = resolver.query(uri, arrayOf(column), null, null, null)?.use {
      if (it.moveToFirst()) it.getString(0) else null
    }
    require(!name.isNullOrBlank() && FileOperations.isValidName(name))
    requireNotNull(resolver.openInputStream(uri)).use { client.upload(path + name, it) }
  }

  private fun change(action: (Remote) -> Unit) = execute {
    val client = requireNotNull(server)
    withContext(Dispatchers.IO) { action(client) }
    message = R.string.remote_done
    entries = children(client, path)
  }
}

@Composable
internal fun RemoteScreen(
  onBack: () -> Unit,
  playVideo: (String, String) -> Unit,
  playAudio: (List<AudioTrack>, Int) -> Unit,
) {
  val state: Connection = viewModel()
  val context = LocalContext.current
  val resolver = context.contentResolver
  val resources = LocalResources.current
  val snackbar = remember { SnackbarHostState() }
  val connected = state.server != null
  val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null && connected) state.upload(resolver, uri)
  }
  val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    if (uri != null && connected) state.download(resolver, uri) else state.pending = null
  }
  var creating by remember { mutableStateOf(false) }
  var workspace by remember { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  var catalog by remember { mutableStateOf(false) }
  var pairing by remember { mutableStateOf(false) }
  val current = state.server?.takeIf { it.streams }?.let { Location.Server(it, state.path, state.writable) }
  if (current != null) {
    if (workspace) ConnectedFiles(current, choose = false) { workspace = false; state.browse() }
    if (catalog) com.local.filemanager.ui.browser.Catalog(listOf(current)) { catalog = false }
    if (pairing) NasSync(current, null) { pairing = false; state.browse() }
    if (saving) RememberLocation(current, state.path.lastOrNull() ?: state.address) { saving = false }
  }
  var options by remember(state.entries) { mutableStateOf<RemoteEntry?>(null) }
  fun playable(item: RemoteEntry): Boolean = !item.directory && state.server?.streams == true &&
    when (fileKindFor(item.name)) {
      FileKind.Audio, FileKind.Video -> true
      else -> false
    }

  fun save(item: RemoteEntry) {
    state.pending = item.name
    download.launch(item.name)
  }

  fun open(item: RemoteEntry) {
    val server = state.server ?: return
    when {
      item.directory -> state.browse(state.path + item.name)
      !playable(item) -> save(item)
      fileKindFor(item.name) == FileKind.Audio -> {
        val audio = state.entries.filter { !it.directory && fileKindFor(it.name) == FileKind.Audio }
        playAudio(Streams.audio(audio.map { Stream(server, state.path, it) }), audio.indexOf(item))
      }
      else -> {
        val base = item.name.substringBeforeLast('.') + "."
        val subtitles = state.entries.filter {
          !it.directory && it != item && it.name.startsWith(base, ignoreCase = true) &&
            it.name.substringAfterLast('.').lowercase() in setOf("srt", "vtt", "ass", "ssa")
        }.map { Stream(server, state.path, it) }
        playVideo(Streams.video(Stream(server, state.path, item), subtitles), item.name)
      }
    }
  }
  options?.let { item ->
    val address = Uri.parse(state.server?.address ?: return@let).buildUpon()
    for (segment in state.path + item.name) address.appendPath(segment)
    BrowserSheet(item.name, { options = null }) {
      if (!item.directory && item.size >= 0) Detail(formatSize(item.size))
      if (playable(item)) Option(R.string.player_play, Icons.Rounded.PlayArrow) {
        options = null
        open(item)
      }
      Option(
        if (item.directory) R.string.quick_open else R.string.remote_download,
        if (item.directory) Icons.Rounded.FolderOpen else Icons.Rounded.Download,
      ) {
        options = null
        if (item.directory) open(item) else save(item)
      }
      CopyPath(address.toString()) { options = null }
    }
  }
  LaunchedEffect(state.message) {
    val message = state.message ?: return@LaunchedEffect
    snackbar.showSnackbar(resources.getString(message))
    state.message = null
  }

  fun back() {
    when {
      state.busy -> onBack()
      state.path.isNotEmpty() -> state.browse(state.path.dropLast(1))
      connected -> state.disconnect()
      else -> onBack()
    }
  }

  BackHandler(enabled = connected) { back() }
  val glass = LocalGlass.current
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  Scaffold(
    modifier = Modifier.ground(),
    containerColor = if (xmb) Color.Transparent else if (aqua && !connected) MaterialTheme.colorScheme.surfaceVariant
      else MaterialTheme.colorScheme.background.panel(),
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      if (xmb) {
        XmbBar(state.path.lastOrNull() ?: stringResource(R.string.cat_remote_storage),
          R.drawable.xmb_network, ::back) {
          if (connected) {
            XmbReload({ state.browse() }, !state.busy)
            IconButton(onClick = state::disconnect, enabled = !state.busy) {
              Icon(Icons.AutoMirrored.Rounded.Logout, stringResource(R.string.remote_disconnect))
            }
          }
        }
      } else if (aqua) {
        AquaHeader(state.path.lastOrNull() ?: stringResource(R.string.cat_remote_storage), ::back) {
          if (connected) {
            AquaTool(R.string.refresh, { state.browse() }, !state.busy) { Icon(Icons.Rounded.Refresh, null) }
            AquaTool(R.string.remote_disconnect, state::disconnect, !state.busy) {
              Icon(Icons.AutoMirrored.Rounded.Logout, null)
            }
          }
        }
      } else if (LocalAero.current) {
        AeroHeading(state.path.lastOrNull() ?: stringResource(R.string.cat_remote_storage), ::back, "Lan") {
          if (connected) {
            Reload({ state.browse() }, !state.busy)
            AeroCommand(R.string.remote_disconnect, state::disconnect, !state.busy) {
              Icon(Icons.AutoMirrored.Rounded.Logout, null)
            }
          }
        }
      } else CompactBar(
        title = {
          Text(state.path.lastOrNull() ?: stringResource(R.string.cat_remote_storage),
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        },
        navigationIcon = {
          IconButton(onClick = ::back) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          if (connected) {
            IconButton(onClick = { state.browse() }, enabled = !state.busy) {
              Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
            }
            IconButton(onClick = state::disconnect, enabled = !state.busy) {
              Icon(Icons.AutoMirrored.Rounded.Logout, stringResource(R.string.remote_disconnect))
            }
          }
        },
      )
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
      when {
        state.busy -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        !connected -> Login(state)
        else -> Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
          Text(
            state.address.trimEnd('/') + "/" + state.path.joinToString("/"),
            if (aqua) Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)
            else Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (current != null) {
              TextButton({ workspace = true }, Modifier.crystal()) {
                Text(stringResource(R.string.connected_files))
              }
              TextButton({ catalog = true }, Modifier.crystal()) { Text(stringResource(R.string.drive_catalog)) }
              TextButton({ pairing = true }, Modifier.crystal()) { Text(stringResource(R.string.sync_folders)) }
              IconButton({ saving = true }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.action_add_bookmark))
              }
            }
            if (current != null && !state.writable) {
              TextButton({ state.writable = true }, Modifier.crystal()) {
                Text(stringResource(R.string.connected_writes))
              }
            } else {
              HomeButton(onClick = { upload.launch(arrayOf("*/*")) }) {
                Icon(Icons.Rounded.Upload, null)
                Text(stringResource(R.string.remote_upload))
              }
              TextButton(modifier = Modifier.crystal(), onClick = { creating = true }) {
                Icon(Icons.Rounded.CreateNewFolder, null)
                Text(stringResource(R.string.new_folder))
              }
            }
          }
          if (state.entries.isEmpty()) {
            Text(stringResource(R.string.empty_folder), Modifier.padding(24.dp))
          }
          LazyColumn(
            contentPadding = PaddingValues(horizontal = if (glass || xmb) 16.dp else 0.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (glass) ListItemDefaults.SegmentedGap else 0.dp),
          ) {
            itemsIndexed(state.entries) { index, item ->
              val shapes = if (glass) ListItemDefaults.segmentedShapes(index, state.entries.size) else ListItemDefaults.shapes()
              ListItem(
                modifier = Modifier.crystal(shapes.shape),
                shapes = shapes,
                colors = if (aqua) ListItemDefaults.colors(containerColor = stripe(index))
                  else if (glass || xmb) ListItemDefaults.segmentedColors(containerColor = Color.Transparent) else ListItemDefaults.colors(),
                onClick = { open(item) },
                onLongClick = { options = item },
                onLongClickLabel = stringResource(R.string.more_options),
                leadingContent = {
                  if (xmb && item.directory) Symbol(R.drawable.xmb_savedata, Modifier.size(48.dp))
                  else if (item.directory) FolderRowIcon() else FileRowIcon(kind = fileKindFor(item.name))
                },
                trailingContent = {
                  if (playable(item)) {
                    IconButton(onClick = { save(item) }, modifier = Modifier.crystal()) {
                      Icon(Icons.Rounded.Download, stringResource(R.string.remote_download) + " · " + item.name)
                    }
                  } else if (!item.directory) Icon(Icons.Rounded.Download, stringResource(R.string.remote_download))
                },
                supportingContent = if (item.directory) null else ({
                  val size = if (item.size < 0) stringResource(R.string.unknown) else formatSize(item.size)
                  Text(if (playable(item)) stringResource(R.string.player_play) + " · " + size else size)
                }),
              ) { Text(item.name, style = itemStyle(), maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
            }
          }
        }
      }
    }
  }
  VerifyServer(state)
  if (creating) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { creating = false },
      title = { Text(stringResource(R.string.new_folder)) },
      text = {
        OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.rename_label)) })
      },
      confirmButton = {
        TextButton(
          modifier = Modifier.crystal(),
          enabled = FileOperations.isValidName(name),
          onClick = {
            creating = false
            state.create(name)
          },
        ) { Text(stringResource(R.string.create)) }
      },
      dismissButton = { TextButton(modifier = Modifier.crystal(), onClick = { creating = false }) { Text(stringResource(R.string.rename_cancel)) } },
    )
  }
}

@Composable
internal fun VerifyServer(state: Connection) {
  state.verification?.let { challenge ->
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { state.verification = null },
      title = { Text(stringResource(R.string.remote_host_key)) },
      text = {
        SelectionContainer {
          Text(challenge.key.host + "\n" + challenge.key.type + "\n\n" + challenge.fingerprint)
        }
      },
      confirmButton = {
        TextButton(modifier = Modifier.crystal(), onClick = { state.browse(verified = challenge) }) {
          Text(stringResource(R.string.remote_trust))
        }
      },
      dismissButton = {
        TextButton(modifier = Modifier.crystal(), onClick = { state.verification = null }) {
          Text(stringResource(R.string.rename_cancel))
        }
      },
    )
  }
}

@Composable
internal fun Login(state: Connection, workspace: Boolean = false) {
  val context = LocalContext.current
  val panel = if (LocalGlass.current) Modifier.crystal(RoundedCornerShape(24.dp)).padding(16.dp) else Modifier
  Column(
    Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).then(panel),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    val address = state.address.trim()
    val scheme = address.substringBefore("://", "").lowercase()
    if (LocalAqua.current) Row(verticalAlignment = Alignment.CenterVertically) {
      AquaIcon("network", Modifier.padding(end = 14.dp).size(54.dp))
      Text(stringResource(R.string.remote_connect), style = MaterialTheme.typography.titleLarge)
    }
    if (!workspace) ServerPlaces(state)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      for (protocol in if (workspace) listOf("https", "sftp", "smb") else listOf("https", "sftp", "smb", "ftps", "ftp")) {
        FilterChip(
          selected = scheme == protocol,
          onClick = { state.bookmark = null; state.address = protocol + "://" + address.substringAfter("://") },
          label = { Text(if (protocol == "https") "WebDAV" else protocol.uppercase()) },
        )
      }
    }
    if (scheme.isEmpty()) Text(stringResource(R.string.remote_address_hint), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
      state.address, { state.bookmark = null; state.address = it }, Modifier.fillMaxWidth(),
      label = { Text(stringResource(R.string.remote_address)) },
      supportingText = if (scheme == "smb") ({ Text(stringResource(R.string.remote_smb_share)) }) else null,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
    )
    state.bookmark?.let { place ->
      Text(place.name + " · /" + place.path.joinToString("/"), style = MaterialTheme.typography.bodyMedium)
    }
    OutlinedTextField(
      state.username, { state.username = it }, Modifier.fillMaxWidth(),
      label = { Text(stringResource(R.string.remote_user)) }, singleLine = true,
    )
    OutlinedTextField(
      state.password, { state.password = it }, Modifier.fillMaxWidth(),
      visualTransformation = PasswordVisualTransformation(),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
      label = { Text(stringResource(R.string.remote_pass)) }, singleLine = true,
    )
    if (scheme == "ftp") {
      Text(stringResource(R.string.remote_plain), style = MaterialTheme.typography.titleMedium)
    }
    if (scheme in setOf("https", "sftp", "smb")) FilterChip(
      state.writable, { state.writable = !state.writable }, label = { Text(stringResource(R.string.connected_writes)) },
    )
    if (Build.VERSION.SDK_INT >= 37) {
      val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
      var allowed by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
      val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
      if (!allowed) {
        TextButton(modifier = Modifier.crystal(), onClick = { request.launch(permission) }) { Text(stringResource(R.string.remote_local)) }
      }
    }
    val host = address.substringAfter("://")
    val ready = host.isNotBlank() && (!workspace || scheme in setOf("https", "sftp", "smb")) && when (scheme) {
      "sftp" -> state.username.isNotBlank()
      "smb" -> host.substringAfter('/', "").isNotBlank() && state.username.substringAfter('\\').isNotBlank()
      else -> true
    }
    if (LocalXmb.current) TextButton(onClick = { state.browse() }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
      Symbol(R.drawable.xmb_glyph_cross, Modifier.size(24.dp))
      Text(stringResource(R.string.remote_connect), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
    } else HomeButton(onClick = { state.browse() }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.remote_connect))
    }
  }
}
