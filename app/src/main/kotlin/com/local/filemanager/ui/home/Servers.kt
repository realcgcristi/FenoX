package com.local.filemanager.ui.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.data.Location
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.CloudAuth
import com.local.filemanager.data.ConnectedPlace
import com.local.filemanager.data.Profiles
import com.local.filemanager.data.Remote
import com.local.filemanager.data.Offline
import com.local.filemanager.data.GrantedItem
import com.local.filemanager.data.granted
import com.local.filemanager.ui.browser.DeviceFolder
import com.local.filemanager.ui.browser.DeviceRetries
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CloudLogin(close: () -> Unit, open: (Location) -> Unit) {
  val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
  val state: Connection = viewModel(viewModelStoreOwner = owner)
  DisposableEffect(owner) {
    state.endpoint("cloud://google")
    onDispose { owner.viewModelStore.clear() }
  }
  LaunchedEffect(state.server) {
    val client = state.server ?: return@LaunchedEffect
    open(Location.Server(client, state.path, state.writable))
  }
  WindowPrompt(onDismissRequest = close, title = { Text(stringResource(R.string.cat_cloud)) },
    text = {
      Column {
        state.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        if (state.busy) LoadingBar(Modifier.fillMaxWidth()) else Login(state, workspace = true, provider = open)
      }
    },
    confirmButton = { PearlButton(close) { Text(stringResource(R.string.delete_cancel)) } },
  )
  VerifyServer(state)
}

@Composable
internal fun Authorize(state: Connection, service: String, label: String) {
  if (service != "onedrive" && service != "dropbox") return
  var dialog by remember(service) { mutableStateOf(false) }
  PearlButton({ dialog = true }) { Text(stringResource(R.string.remote_connect) + " · " + label) }
  if (!dialog) return
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var app by remember { mutableStateOf("") }
  var code by remember { mutableStateOf("") }
  var changes by remember { mutableStateOf(state.writable) }
  var pending by remember { mutableStateOf<CloudAuth?>(null) }
  var page by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  fun browser(url: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
  }
  fun submit() {
    if (busy) return
    failed = false
    busy = true
    scope.launch {
      try {
        val auth = pending ?: CloudAuth(service, app.trim(), changes)
        if (pending == null) {
          val url = withContext(Dispatchers.IO) { auth.start() }
          pending = auth
          page = url
          if (service == "dropbox") {
            browser(url)
            return@launch
          }
        }
        val value = withContext(Dispatchers.IO) { auth.finish(code.trim()) }
        if (state.address == "cloud://$service" && !state.busy) {
          dialog = false
          state.writable = changes
          state.password = ""
          state.browse(login = Remote(state.address, "", value, region = state.region, cloudScope = auth.account))
        }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        code = ""
        failed = true
        pending = null
        page = null
      } finally {
        busy = false
      }
    }
  }
  val challenge = pending
  val ready = if (challenge == null) CloudAuth.valid(service, app.trim()) else code.isNotBlank()
  WindowPrompt(onDismissRequest = { dialog = false }, title = { Text("$label · OAuth 2.0") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (challenge == null) {
          EntryField(app, { app = it.take(128) }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
            label = { Text(if (service == "dropbox") "Dropbox App key" else "Microsoft client_id") })
          ScopeButton(changes, { changes = !changes }, enabled = !busy,
            label = { Text(stringResource(R.string.connected_writes)) })
        } else {
          val url = page
          if (service == "dropbox") {
            EntryField(code, { code = it.take(2048) }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
              label = { Text("Dropbox · authorization_code") }, visualTransformation = PasswordVisualTransformation(),
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
          } else SelectionContainer { Text(challenge.user.orEmpty(), style = MaterialTheme.typography.headlineMedium) }
          if (url != null) BorderButton({ runCatching { browser(url) }.onFailure { failed = true } }) {
            Text(Uri.parse(url).host.orEmpty())
          }
        }
        if (busy) LoadingBar(Modifier.fillMaxWidth())
        if (failed) Text(stringResource(R.string.remote_credentials), color = MaterialTheme.colorScheme.error)
      }
    },
    confirmButton = {
      if (service == "dropbox" || challenge == null) ActionButton(::submit, enabled = !busy && ready) {
        Text(stringResource(R.string.remote_connect))
      }
    },
    dismissButton = { PearlButton({ dialog = false }) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

private const val mega = "mega.privacy.android.app"

@Composable
internal fun CloudFolders(open: (Location.Device) -> Unit) {
  val context = LocalContext.current
  var missing by remember { mutableStateOf(false) }
  var refresh by remember { mutableIntStateOf(0) }
  var selected by remember { mutableStateOf<GrantedItem?>(null) }
  var removing by remember { mutableStateOf<GrantedItem?>(null) }
  androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { refresh++ }
  val roots by produceState(emptyList<GrantedItem>(), refresh) {
    value = withContext(Dispatchers.IO) {
      runCatching { context.contentResolver.granted(null, context.packageManager).items.filter {
        it.uri.authority != "com.android.externalstorage.documents"
      } }.getOrDefault(emptyList())
    }
  }
  fun unavailable() = Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_LONG).show()
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    if (result.resultCode == Activity.RESULT_OK) try {
      val intent = checkNotNull(result.data)
      val tree = checkNotNull(intent.data)
      context.contentResolver.keepTree(tree, intent.flags)
      val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
      open(Location.Device(listOf(uri)))
    } catch (_: Exception) {
      unavailable()
    }
  }
  fun choose(authority: String? = null) {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    if (authority != null && Build.VERSION.SDK_INT >= 26) {
      val root = DocumentsContract.buildDocumentUri(authority, "mega_cloud_drive_root")
      intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, root)
    }
    runCatching { picker.launch(intent) }.onFailure { unavailable() }
  }
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    PearlButton({
      val authority = runCatching {
        val query = Intent(DocumentsContract.PROVIDER_INTERFACE).setPackage(mega)
        context.packageManager.queryIntentContentProviders(query, 0).firstNotNullOfOrNull { info ->
          info.providerInfo?.takeIf { it.packageName == mega && it.exported && it.enabled }?.authority
        }
      }.getOrNull()
      if (authority == null) missing = true else choose(authority)
    }) { Text("MEGA · Android") }
    PearlButton({ choose() }) { Text(stringResource(R.string.provider_add)) }
  }
  for (root in roots) key(root.uri) {
    val expanded = selected == root
    PearlButton({ selected = root.takeUnless { expanded } }, Modifier.fillMaxWidth()) {
      Icon(Icons.Rounded.Cloud, null)
      Text(listOfNotNull(root.provider ?: root.uri.authority, root.name).joinToString(" · "),
        Modifier.weight(1f).padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      Icon(Icons.Rounded.ArrowDropDown, null)
    }
    if (expanded) {
      val location = Location.Device(listOf(root.uri))
      var pin by remember { mutableStateOf(false) }
      var sending by remember { mutableStateOf<Boolean?>(null) }
      val status by produceState(0, refresh) {
        value = withContext(Dispatchers.IO) { context.contentResolver.access(root.uri) }
      }
      if (status != 0) Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
      DeviceRetries(root.uri)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PearlButton({ open(location) }) { Text(stringResource(R.string.quick_open)) }
        PearlButton({ pin = true }) { Text(stringResource(R.string.connected_offline)) }
        PearlButton({ sending = false }) { Text(stringResource(R.string.device_export)) }
        if (status == R.string.access_write) PearlButton({ sending = true }) { Text(stringResource(R.string.device_import)) }
        PearlButton({ removing = root }) { Text(stringResource(R.string.provider_remove, root.name)) }
      }
      if (pin) RememberLocation(location, root.name, pin = true) { pin = false }
      sending?.let { DeviceFolder(root.uri, root.name, it) { sending = null } }
    }
  }
  removing?.let { item ->
    Disconnect(item) { removing = null; selected = null; refresh++ }
  }
  if (missing) WindowPrompt(
    onDismissRequest = { missing = false }, title = { Text("MEGA") },
    text = { Text(stringResource(R.string.provider_unavailable) + "\n" + stringResource(R.string.provider_hint)) },
    confirmButton = {
      ActionButton({
        missing = false
        val link = Uri.parse("https://play.google.com/store/apps/details?id=$mega")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, link)) }.onFailure { unavailable() }
      }) { Text("Google Play") }
    },
    dismissButton = { PearlButton({ missing = false; choose() }) { Text(stringResource(R.string.provider_add)) } },
  )
}

@Composable
internal fun SaveServer(location: Location.Server, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var name by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  WindowPrompt(onDismissRequest = { if (!busy) close() }, title = { Text(stringResource(R.string.remote_login)) },
    text = {
      Column {
        EntryField(name, { if (it.length <= 96) name = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.batch_name)) }, supportingText = { Text(location.client.address) })
        if (busy) LoadingBar(Modifier.fillMaxWidth())
        if (failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
      }
    },
    confirmButton = {
      ActionButton({
        busy = true
        scope.launch {
          val result = withContext(Dispatchers.IO) {
            runCatching { Profiles.save(context.applicationContext, name.trim(), location.client, location.path) }
          }
          busy = false
          failed = result.isFailure
          if (!failed) {
            Toast.makeText(context, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
            close()
          }
        }
      }, enabled = name.isNotBlank() && !busy) { Text(stringResource(R.string.editor_save)) }
    },
    dismissButton = { PearlButton(close, enabled = !busy) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

@Composable
internal fun SavedServers(state: Connection) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var entries by remember { mutableStateOf(emptyList<ConnectedPlace>()) }
  LaunchedEffect(Unit) {
    entries = withContext(Dispatchers.IO) { runCatching { Profiles.list(context) }.getOrDefault(emptyList()) }
  }
  var confirm by remember { mutableStateOf<ConnectedPlace?>(null) }
  var upload by remember { mutableStateOf<Pair<Location.Server, String>?>(null) }
  for (profile in entries) Row(verticalAlignment = Alignment.CenterVertically) {
    val cloud = profile.address.startsWith("cloud:", true)
    PearlButton({ state.restore(context.applicationContext, profile) }, Modifier.weight(1f)) {
      Icon(Icons.Rounded.Lock, null)
      Column(Modifier.weight(1f).padding(start = 8.dp)) {
        Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(profile.address, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (cloud) ToolButton({
      scope.launch {
        val saved = withContext(Dispatchers.IO) { runCatching { Profiles.open(context, profile) } }
        saved.onSuccess { upload = it.copy(writable = true) to profile.name }
          .onFailure {
            state.message = if (it is com.local.filemanager.data.RemoteError && it.status == 409)
              R.string.remote_relink else R.string.remote_credentials
          }
      }
    }) {
      Icon(Icons.Rounded.Upload, stringResource(R.string.remote_upload) + " · " + profile.name)
    }
    ToolButton({ confirm = profile }) {
      Icon(if (cloud) Icons.Rounded.LinkOff else Icons.Rounded.DeleteOutline,
        stringResource(if (cloud) R.string.remote_disconnect else R.string.action_delete) + " · " + profile.name)
    }
  }
  upload?.let { target ->
    ConnectedFiles(Location.Local(Environment.getExternalStorageDirectory()), choose = false, upload = target) { upload = null }
  }
  confirm?.let { profile ->
    val cloud = profile.address.startsWith("cloud:", true)
    WindowPrompt(onDismissRequest = { confirm = null }, title = { Text(stringResource(R.string.remote_forget)) },
      text = { Text(profile.name + "\n" + profile.address + if (cloud) "\n" + stringResource(R.string.provider_disconnect) else "") },
      confirmButton = {
        ActionButton({
          confirm = null
          scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Profiles.update(context, profile, remove = true) } }
            if (result.isSuccess) entries = entries - profile
            else state.message = if (result.exceptionOrNull() is Profiles.Busy) R.string.clipboard_busy else R.string.action_problem
          }
        }) { Text(stringResource(if (cloud) R.string.remote_disconnect else R.string.action_delete)) }
      },
      dismissButton = { PearlButton({ confirm = null }) { Text(stringResource(R.string.delete_cancel)) } })
  }
}

private val services = mapOf("smb" to "_smb._tcp.", "sftp" to "_sftp-ssh._tcp.", "https" to "_webdavs._tcp.",
  "ftp" to "_ftp._tcp.")

@Suppress("DEPRECATION")
@Composable
internal fun Servers(scheme: String, select: (String) -> Unit) {
  val type = services[scheme] ?: return
  val context = LocalContext.current
  val manager = remember(context) { context.getSystemService(NsdManager::class.java) } ?: return
  var searching by remember(type) { mutableStateOf(false) }
  var starting by remember(type) { mutableIntStateOf(0) }
  val found = remember(type) { mutableStateMapOf<String, NsdServiceInfo>() }
  var failed by remember(type) { mutableStateOf(false) }
  var denied by remember(type) { mutableStateOf(false) }
  androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
    if (!Offline.denied(context)) denied = false
  }
  var picking by remember(type) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  var alive by remember(type) { mutableStateOf(false) }
  DisposableEffect(type) {
    alive = true
    onDispose { alive = false }
  }
  if (searching) {
    DisposableEffect(manager, type, starting) {
      var active = true
      val events = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(kind: String) = Unit
        override fun onDiscoveryStopped(kind: String) = Unit
        override fun onStopDiscoveryFailed(kind: String, error: Int) = Unit
        override fun onStartDiscoveryFailed(kind: String, error: Int) {
          scope.launch { if (active) { failed = true; searching = false } }
        }
        override fun onServiceFound(info: NsdServiceInfo) {
          scope.launch { if (active && found.size < 64) found[info.serviceName] = info }
        }
        override fun onServiceLost(info: NsdServiceInfo) {
          scope.launch { if (active) found.remove(info.serviceName) }
        }
      }
      runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, events) }
        .onFailure { failed = true; searching = false }
      onDispose {
        active = false
        runCatching { manager.stopServiceDiscovery(events) }
      }
    }
    LaunchedEffect(type, starting) { delay(12_000); searching = false }
  }
  PearlButton({
    denied = Offline.denied(context)
    if (denied) {
      searching = false
    } else {
      failed = false
      if (!searching) { found.clear(); starting++ }
      searching = !searching
    }
  }, enabled = !picking) {
    Icon(Icons.Rounded.Router, null)
    Text(stringResource(if (searching) R.string.delete_cancel else R.string.remote_nearby), Modifier.padding(start = 8.dp))
  }
  if (searching || picking) LoadingBar(Modifier.fillMaxWidth())
  if (denied) Text(stringResource(R.string.remote_local), color = MaterialTheme.colorScheme.error)
  else if (failed) Text(stringResource(R.string.remote_unreachable), color = MaterialTheme.colorScheme.error)
  else if (!searching && starting > 0 && found.isEmpty()) Text(stringResource(R.string.search_no_match))
  for ((name, service) in found.toSortedMap()) PearlButton({
    searching = false
    picking = true
    val listener = object : NsdManager.ResolveListener {
      override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
        scope.launch { if (alive) { picking = false; failed = true } }
      }
      override fun onServiceResolved(info: NsdServiceInfo) {
        scope.launch {
          if (!alive) return@launch
          picking = false
          val address = info.host?.hostAddress
          if (info.port !in 1..65535 || address == null || '%' in address) failed = true
          else select(URI(scheme, null, address, info.port, "/", null, null).toString())
        }
      }
    }
    runCatching { manager.resolveService(service, listener) }.onFailure { failed = true; picking = false }
  }, enabled = !picking) { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
