package com.local.filemanager.ui.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.archiveDrive
import com.local.filemanager.transfer.serial
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Counts(review: OfflineReview) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val total = review.files + review.folders
    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.items_count, total, total))
    if (total > 0) {
      Spacer(Modifier.width(4.dp))
      Icon(Icons.Rounded.Description, stringResource(R.string.properties_type_file), Modifier.size(18.dp))
      Text(review.files.toString())
      Icon(Icons.Rounded.Folder, stringResource(R.string.properties_type_folder), Modifier.size(18.dp))
      Text(review.folders.toString())
    }
  }
}

@Composable
private fun Missing(review: OfflineReview) {
  Text(stringResource(R.string.offline_review), color = MaterialTheme.colorScheme.error)
  if (review.files >= 0) Counts(review)
  val more = if (review.files < 0 || review.files + review.folders > review.paths.size) "\n…" else ""
  Text(review.paths.joinToString("\n") + more, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun RememberLocation(location: Location, title: String, pin: Boolean = false, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val entries by produceState<List<ConnectedPlace>?>(null) {
    value = withContext(Dispatchers.IO) { ConnectedPlaces.all(context) }
  }
  val match = entries?.firstOrNull { it.matches(location) }
  val older = if (pin && location is Location.Server && match == null) entries.orEmpty().filter {
    it.owner.isEmpty() && it.address == location.client.address && it.path == location.path
  } else emptyList()
  var linked by remember(location) { mutableStateOf<ConnectedPlace?>(null) }
  val current = match ?: linked
  var name by remember(current) { mutableStateOf(current?.name ?: title.take(96)) }
  var budget by remember(current) { mutableStateOf((current?.limit ?: 256).toString()) }
  var hours by remember(current) { mutableIntStateOf(current?.hours ?: 0) }
  val limit = budget.toIntOrNull() ?: 0
  val duplicate = entries?.any { it != current && it.name.equals(name.trim(), true) } == true
  var busy by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf("") }
  var failed by remember { mutableStateOf(false) }
  var task by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  var pending by remember { mutableStateOf<Pair<OfflineReview, CompletableDeferred<Boolean>>?>(null) }
  fun dismiss() {
    if (busy) task?.cancel() else close()
  }
  fun save() {
    if (busy) return
    busy = true
    failed = false
    val label = name.trim()
    task = scope.launch {
      try {
        val saved = withContext(Dispatchers.IO) {
          val place = when {
            current == null -> ConnectedPlace.from(label, location)
            location is Location.Device -> current.copy(name = label, path = location.trail.map { it.toString() })
            location is Location.Server -> current.copy(name = label, owner = location.client.account.serial())
            else -> error("local")
          }
          if (pin) {
            val login = if (hours > 0 && location is Location.Server) location.client.offline(place) else ""
            ConnectedPlaces.refresh(context, place.copy(limit = limit, hours = hours, login = login), location,
              expected = current, confirm = { missing ->
                val answer = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main.immediate) { pending = missing to answer }
                answer.await()
              }) { file, bytes ->
              progress = file + " · " + formatSize(bytes)
            }
          } else {
            ConnectedPlaces.save(context, place, expected = current)
            true
          }
        }
        if (!saved) return@launch
        Toast.makeText(context, if (pin) R.string.connected_saved else R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        close()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failed = true
      } finally {
        pending = null
        busy = false
      }
    }
  }
  WindowPrompt(
    onDismissRequest = ::dismiss, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(if (pin) R.string.connected_offline else R.string.action_add_bookmark)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EntryField(name, { if (it.length <= 96) name = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
          label = { Text(stringResource(R.string.batch_name)) }, isError = duplicate)
        if (duplicate) Text(stringResource(R.string.rename_error_exists, name), color = MaterialTheme.colorScheme.error)
        if (location is Location.Server) {
          Text(location.client.address, style = MaterialTheme.typography.bodyMedium)
          Text(stringResource(R.string.connected_folder) + " · /" + location.path.joinToString("/"),
            style = MaterialTheme.typography.bodySmall)
          if (!pin || hours == 0) Text(stringResource(R.string.connected_bookmark), style = MaterialTheme.typography.bodySmall)
          if (older.isNotEmpty()) {
            Text(stringResource(R.string.offline_relink), style = MaterialTheme.typography.bodySmall)
            for (place in older) ScopeButton(linked == place, { linked = place.takeUnless { linked == it } },
              enabled = !busy, label = { Text(place.name) })
          }
        }
        if (pin) {
          if (hours == 0) Text(stringResource(R.string.connected_offline_hint), style = MaterialTheme.typography.bodyMedium)
          else {
            Text(stringResource(R.string.offline_schedule), style = MaterialTheme.typography.bodyMedium)
            if (location is Location.Server) Text(stringResource(R.string.offline_login), style = MaterialTheme.typography.bodySmall)
          }
          Text(stringResource(R.string.sync_schedule), style = MaterialTheme.typography.titleSmall)
          for ((interval, label) in listOf(0 to R.string.sync_manual, 1 to R.string.sync_hourly, 24 to R.string.sync_daily)) {
            PearlButton({ hours = interval }, Modifier.fillMaxWidth(), enabled = !busy) {
              Icon(if (interval == hours) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null)
              Text(stringResource(label), Modifier.weight(1f).padding(start = 8.dp))
            }
          }
          current?.review?.let { Missing(it) }
          EntryField(budget, { if (it.length <= 7 && it.all(Char::isDigit)) budget = it },
            Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, isError = limit !in 1..1_048_576,
            label = { Text(stringResource(R.string.connected_limit)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
          if (current?.pinned == true) Text(formatDate(current.updated) + " · " + formatSize(current.bytes))
        }
        if (busy) {
          LoadingBar(Modifier.fillMaxWidth())
          Text(progress, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
        if (failed) Text(stringResource(if (pin) R.string.connected_offline_error else R.string.remote_failed),
          color = MaterialTheme.colorScheme.error)
      }
    },
    dismissButton = { PearlButton(::dismiss) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton(::save, enabled = !busy && entries != null && !duplicate && name.isNotBlank() &&
        (!pin || limit in 1..1_048_576)) {
        Text(stringResource(if (pin && current?.pinned == true) R.string.refresh else R.string.editor_save))
      }
    },
  )
  pending?.let { (missing, answer) ->
    WindowPrompt(
      onDismissRequest = { answer.complete(false) }, modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      title = { Text(stringResource(R.string.connected_saved) + " · " + name) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Missing(missing)
        }
      },
      dismissButton = { PearlButton({ answer.complete(false) }) { Text(stringResource(R.string.delete_cancel)) } },
      confirmButton = { ActionButton({ answer.complete(true) }) { Text(stringResource(R.string.refresh)) } },
    )
  }
}

@Composable
private fun Access(uri: Uri) {
  val context = LocalContext.current
  var refresh by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
  val status by produceState(0, uri, refresh) {
    value = withContext(Dispatchers.IO) { context.contentResolver.access(uri) }
  }
  if (status != 0) {
    val stale = status == R.string.access_expired || status == R.string.provider_unavailable
    Text(stringResource(status), style = MaterialTheme.typography.bodySmall,
      color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
internal fun StorageAccess() {
  val context = LocalContext.current
  var refresh by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
  val revision by ConnectedPlaces.revision.collectAsStateWithLifecycle()
  val access = remember(refresh) { FileRepository(context).hasStorageAccess() }
  Text(stringResource(if (access) R.string.permission_granted else R.string.permission_title))
  BorderButton({
    val action = if (Build.VERSION.SDK_INT >= 30) Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
      else Settings.ACTION_APPLICATION_DETAILS_SETTINGS
    val uri = Uri.parse("package:${context.packageName}")
    runCatching { context.startActivity(Intent(action, uri)) }.onFailure {
      runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
    }
  }) { Text(stringResource(if (access) R.string.settings else R.string.permission_grant)) }
  val places by produceState<List<Pair<Uri, String>>?>(null, refresh, revision) {
    value = withContext(Dispatchers.IO) {
      val saved = ConnectedPlaces.all(context).filterNot { it.server }.map { it.device().folder to it.name }
      val roots = runCatching { context.contentResolver.granted(null, context.packageManager).items }.getOrDefault(emptyList())
      (saved + roots.map { it.uri to it.name }).distinctBy { it.first }
    }
  }
  HorizontalDivider()
  Text(stringResource(R.string.providers), style = MaterialTheme.typography.titleMedium)
  if (places == null) LoadingBar(Modifier.fillMaxWidth())
  else if (places?.isEmpty() == true) Text(stringResource(R.string.provider_hint))
  for ((uri, name) in places.orEmpty()) key(uri, refresh) {
    Column {
      Text(name, style = MaterialTheme.typography.titleSmall)
      Access(uri)
    }
  }
  PearlButton({ refresh++ }) { Text(stringResource(R.string.refresh)) }
}

@Composable
private fun PlaceLine(item: ConnectedPlace, select: (ConnectedPlace) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var confirm by remember(item) { mutableStateOf(false) }
  val action = if (item.pinned) R.string.connected_remove else R.string.action_remove_bookmark
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val browse: () -> Unit = if (item.server) ({ select(item) }) else portable(item, select)
    PearlButton(browse, Modifier.weight(1f).crystal()) {
      Column(Modifier.fillMaxWidth()) {
        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (item.server) item.address.trimEnd('/') + "/" + item.path.joinToString("/")
          else item.device().folder.authority.orEmpty(), style = MaterialTheme.typography.bodySmall,
          maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        if (!item.server) Access(item.device().folder)
      }
    }
    if (item.hours > 0) ToolButton({
      scope.launch {
        val ok = withContext(Dispatchers.IO) {
          runCatching {
            synchronized(ConnectedPlaces) {
              val saved = ConnectedPlaces.all(context).first { it.id == item.id && it.pinned }
              ConnectedPlaces.save(context, saved.copy(hours = 0, login = "", failed = false, reason = ""))
            }
          }.isSuccess
        }
        if (!ok) Toast.makeText(context, R.string.remote_failed, Toast.LENGTH_SHORT).show()
      }
    }) { Icon(Icons.Rounded.PauseCircle, stringResource(R.string.sync_manual) + " · " + item.name) }
    ToolButton({ confirm = true }) { Icon(Icons.Rounded.DeleteOutline, stringResource(action) + " · " + item.name) }
  }
  if (!confirm) return
  val total by produceState<OfflineReview?>(null, item) {
    if (item.pinned) value = withContext(Dispatchers.IO) {
      runCatching { ConnectedPlaces.removals(context, item) }.getOrDefault(OfflineReview(-1, -1, emptyList()))
    }
  }
  WindowPrompt(
    onDismissRequest = { confirm = false }, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(action)) },
    text = {
      Column {
        Text(item.name)
        if (item.pinned) {
          Text(stringResource(R.string.connected_remove_hint))
          val count = total
          when {
            count == null -> LoadingBar(Modifier.fillMaxWidth())
            count.files < 0 -> Text(stringResource(R.string.folder_unreadable))
            else -> Counts(count)
          }
        }
      }
    },
    dismissButton = { PearlButton({ confirm = false }) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({
        confirm = false
        scope.launch {
          val removed = withContext(Dispatchers.IO) {
            runCatching {
              if (item.pinned) ConnectedPlaces.save(context, item.copy(snapshot = "", bytes = 0, updated = 0,
                hours = 0, login = "", failed = false, reason = "", review = null), expected = item)
              else ConnectedPlaces.save(context, item, remove = true)
            }.isSuccess
          }
          if (!removed) Toast.makeText(context, R.string.remote_failed, Toast.LENGTH_SHORT).show()
        }
      }, enabled = !item.pinned || total != null) { Text(stringResource(action)) }
    },
  )
}

@Composable
internal fun ServerPlaces(state: Connection) {
  NasSchedules { pair -> state.choose(pair.place()) }
  OfflineFolders(state)
  val context = LocalContext.current
  val revision by ConnectedPlaces.revision.collectAsStateWithLifecycle()
  val entries by produceState(emptyList<ConnectedPlace>(), revision) {
    value = withContext(Dispatchers.IO) { ConnectedPlaces.all(context).filter { it.server } }
  }
  if (entries.isEmpty()) return
  var expanded by remember { mutableStateOf(false) }
  var cached by remember { mutableStateOf<Location.Local?>(null) }
  cached?.let { ConnectedFiles(it, choose = false) { cached = null } }
  PearlButton({ expanded = !expanded }, Modifier.fillMaxWidth().crystal()) {
    Icon(Icons.Rounded.Bookmarks, null)
    Text(stringResource(R.string.bookmarks) + " (${entries.size})", Modifier.padding(horizontal = 8.dp))
    Icon(Icons.Rounded.ArrowDropDown, null)
  }
  if (expanded) for (item in entries) key(item.id) {
    PlaceLine(item) { state.choose(it); expanded = false }
    if (item.pinned) OfflineButton(item) { cached = it }
  }
}

@Composable
private fun OfflineFolders(state: Connection) {
  val context = LocalContext.current
  val revision by ConnectedPlaces.revision.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var expanded by remember { mutableStateOf(false) }
  var active by remember { mutableStateOf<String?>(null) }
  var cached by remember { mutableStateOf<Location?>(null) }
  val places by produceState(emptyList<ConnectedPlace>(), revision) {
    value = withContext(Dispatchers.IO) { ConnectedPlaces.all(context).filter { it.pinned } }
  }
  if (places.isEmpty()) return
  val free by produceState(0L, revision, active) {
    value = withContext(Dispatchers.IO) { context.noBackupFilesDir.usableSpace }
  }
  cached?.let { ConnectedFiles(it, choose = false) { cached = null } }
  PearlButton({ expanded = !expanded }, Modifier.fillMaxWidth().crystal()) {
    Icon(Icons.Rounded.OfflinePin, null)
    Text(stringResource(R.string.offline_manage) + " · " + formatSize(places.sumOf { it.bytes }),
      Modifier.padding(horizontal = 8.dp))
    Icon(Icons.Rounded.ArrowDropDown, null)
  }
  if (!expanded) return
  Text(stringResource(R.string.analysis_free_space, formatSize(free)))
  val available = places.filter { !it.server || it.owner.isNotEmpty() && it.login.isNotEmpty() }
  if (available.isNotEmpty()) BorderButton({
    scope.launch {
      try {
        for (place in available) {
          active = place.name
          withContext(Dispatchers.IO) { Offline.refresh(context, place) }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        Toast.makeText(context, R.string.connected_offline_error, Toast.LENGTH_SHORT).show()
      } finally { active = null }
    }
  }, enabled = active == null) { Text(active ?: stringResource(R.string.offline_all)) }
  if (active != null) LoadingBar(Modifier.fillMaxWidth())
  for (item in places) key(item.id) {
    PlaceLine(item) { if (it.server) state.choose(it) else cached = it.device() }
    OfflineButton(item) { cached = it }
  }
}

@Composable
private fun OfflineButton(place: ConnectedPlace, open: (Location.Local) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val stale = System.currentTimeMillis() - place.updated > 86_400_000L
  PearlButton({
    scope.launch {
      val local = withContext(Dispatchers.IO) { runCatching { ConnectedPlaces.local(context, place) }.getOrNull() }
      if (local != null) open(local) else Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_SHORT).show()
    }
  }, Modifier.fillMaxWidth().crystal()) {
    Icon(Icons.Rounded.OfflinePin, null)
    Column(Modifier.padding(start = 8.dp)) {
      Text(stringResource(R.string.connected_saved) + " · " + formatSize(place.bytes))
      if (place.hours > 0) Text(stringResource(if (place.hours == 1) R.string.sync_hourly else R.string.sync_daily))
      val problem = when {
        place.server && place.owner.isEmpty() -> R.string.offline_account
        !place.failed -> null
        place.reason == "network" -> R.string.remote_local
        place.reason == "connection" -> R.string.remote_unreachable
        place.reason == "login" -> R.string.remote_credentials
        place.reason == "provider" -> R.string.provider_unavailable
        place.reason == "limit" -> R.string.connected_limit
        place.reason == "space" -> R.string.archive_space
        else -> R.string.connected_offline_error
      }
      if (problem != null) Text(stringResource(problem) + if (problem == R.string.connected_limit) " · " + place.limit else "",
        color = MaterialTheme.colorScheme.error)
      place.review?.let { Missing(it) }
      Text(formatDate(place.updated) + if (stale) " · " + stringResource(R.string.connected_stale) else "",
        style = MaterialTheme.typography.bodySmall)
    }
  }
  com.local.filemanager.ui.browser.PickerSwitch("offline:" + place.snapshot, place.name) {
    synchronized(ConnectedPlaces) {
      val root = ConnectedPlaces.local(context, place).directory
      check(root.name == place.snapshot)
      root.walkTopDown().onEnter { !it.isHidden && it.canonicalFile == it }.filter { it.isFile && !it.isHidden }
        .map { it.path }.toList()
    }
  }
}

@Composable
internal fun LocationPicker(
  close: () -> Unit, open: (Location, String) -> Unit, reconnect: ConnectedPlace? = null, backup: Boolean = false,
) {
  val context = LocalContext.current
  val revision by ConnectedPlaces.revision.collectAsStateWithLifecycle()
  val entries by produceState(emptyList<ConnectedPlace>(), revision) {
    value = withContext(Dispatchers.IO) { ConnectedPlaces.all(context) }
  }
  val roots by produceState(emptyList<GrantedItem>(), revision) {
    value = withContext(Dispatchers.IO) {
      runCatching { context.contentResolver.granted(null, context.packageManager).items }.getOrDefault(emptyList())
    }
  }
  var connecting by remember { mutableStateOf(reconnect != null) }
  var selected by remember { mutableStateOf(reconnect) }
  fun leave() { if (reconnect == null) connecting = false else close() }
  if (connecting) {
    val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
    val state: Connection = viewModel(viewModelStoreOwner = owner)
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    LaunchedEffect(selected) { selected?.let(state::choose) }
    LaunchedEffect(state.server) {
      val client = state.server ?: return@LaunchedEffect
      open(Location.Server(client, state.path, state.writable), state.bookmark?.name ?: state.address)
    }
    WindowPrompt(
      onDismissRequest = ::leave, modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      title = { Text(stringResource(R.string.remote_connect)) },
      text = {
        Column {
          state.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
          if (state.busy) LoadingBar(Modifier.fillMaxWidth()) else Login(state, workspace = true,
            storage = backup || reconnect?.address?.startsWith("cloud:", true) == false) {
            open(it, it.folder.lastPathSegment.orEmpty())
          }
        }
      },
      confirmButton = { PearlButton(::leave) { Text(stringResource(R.string.delete_cancel)) } },
    )
    VerifyServer(state)
    return
  }

  fun unavailable() = Toast.makeText(context, R.string.provider_unavailable, Toast.LENGTH_LONG).show()
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val intent = result.data ?: return@rememberLauncherForActivityResult
    val tree = intent.data ?: return@rememberLauncherForActivityResult
    if (result.resultCode == Activity.RESULT_OK) try {
      check(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 && DocumentsContract.isTreeUri(tree))
      val resolver = context.contentResolver
      resolver.keepTree(tree, intent.flags)
      val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
      open(Location.Device(listOf(uri)), tree.lastPathSegment.orEmpty())
    } catch (_: Exception) {
      unavailable()
    }
  }
  val storage = stringResource(R.string.internal_storage)
  WindowPrompt(
    onDismissRequest = close, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(if (backup) R.string.backup_target else R.string.connected_tab)) },
    text = {
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          if (!backup) PearlButton({ open(Location.Local(Environment.getExternalStorageDirectory()), storage) }, Modifier.fillMaxWidth().crystal()) {
            Icon(Icons.Rounded.FolderOpen, null)
            Text(storage, Modifier.padding(start = 8.dp))
          }
          PearlButton({ selected = null; connecting = true }, Modifier.fillMaxWidth().crystal()) {
            Icon(Icons.Rounded.Cloud, null)
            Text(stringResource(R.string.remote_connect), Modifier.padding(start = 8.dp))
          }
          PearlButton({
            try { picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) } catch (_: Exception) { unavailable() }
          }, Modifier.fillMaxWidth().crystal()) {
            Icon(Icons.Rounded.Add, null)
            Text(stringResource(R.string.provider_add), Modifier.padding(start = 8.dp))
          }
          Text(stringResource(R.string.provider_hint), style = MaterialTheme.typography.bodySmall)
        }
        items(roots.filter { !backup || Location.Device(listOf(it.uri)).archiveDrive() }) { entry ->
          PearlButton({ open(Location.Device(listOf(entry.uri)), entry.name) }, Modifier.fillMaxWidth().crystal()) {
            Column(Modifier.fillMaxWidth()) {
              Text(listOfNotNull(entry.provider, entry.name).joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis)
              Access(entry.uri)
            }
          }
        }
        if (entries.isNotEmpty()) item {
          HorizontalDivider()
          Text(stringResource(R.string.bookmarks), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
        }
        items(entries.filter {
          !backup || if (it.server) it.address.substringBefore(':').lowercase() in setOf("https", "smb")
            else it.device().archiveDrive()
        }, key = { it.id }) { place ->
          PlaceLine(place) { resolved ->
            if (resolved.server) { selected = resolved; connecting = true }
            else open(resolved.device(), resolved.name)
          }
          if (!backup && place.pinned) OfflineButton(place) { open(it, place.name) }
        }
      }
    },
    confirmButton = { PearlButton(close) { Text(stringResource(R.string.delete_cancel)) } },
  )
}
