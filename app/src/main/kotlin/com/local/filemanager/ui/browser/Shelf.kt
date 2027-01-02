package com.local.filemanager.ui.browser

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.version
import com.local.filemanager.transfer.Receipts
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal object Shelves {
  private fun prefs(app: Context) = app.getSharedPreferences("shelf", Context.MODE_PRIVATE)
  fun current(app: Context) = prefs(app).getString("workspace", "").orEmpty()
  fun key(name: String) = if (name.isBlank()) "items" else "workspace:$name"
  fun activate(app: Context, name: String, separate: Boolean) {
    prefs(app).edit().putString("workspace", name).putBoolean("linked", separate).apply()
  }
  fun forget(app: Context, name: String) {
    val key = key(name)
    if (name == current(app)) activate(app, "", false)
    prefs(app).edit().remove(key).apply()
    Picker.publish(app, "shelf:$key", "", null)
  }

  fun inspect(path: String): FileEntry? = runCatching {
    val file = File(path)
    require(file.ordinary(android.os.Environment.getExternalStorageDirectory()) && file.canRead())
    require(file.isFile || file.isDirectory)
    file.localEntry()
  }.getOrNull()

  fun read(app: Context, key: String): Map<String, String> {
    val saved = JSONArray(prefs(app).getString(key, "[]"))
    return buildMap {
      for (i in 0 until saved.length()) {
        val row = saved.optJSONArray(i)
        if (row == null) {
          val path = saved.getString(i)
          put(path, version(File(path)).orEmpty())
        } else put(row.getString(0), row.getString(1))
      }
    }
  }

  fun save(app: Context, key: String, values: Map<String, String>) {
    Picker.publish(app, "shelf:$key", "", null)
    val rows = JSONArray(values.map { JSONArray(listOf(it.key, it.value)) })
    prefs(app).edit().putString(key, rows.toString()).apply()
  }
}

@Composable
private fun shelfKey(): Pair<String, String> {
  val app = LocalContext.current.applicationContext
  val store = remember { app.getSharedPreferences("shelf", Context.MODE_PRIVATE) }
  var revision by remember { mutableIntStateOf(0) }
  DisposableEffect(store) {
    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
    store.registerOnSharedPreferenceChangeListener(listener)
    onDispose { store.unregisterOnSharedPreferenceChangeListener(listener) }
  }
  return remember(revision) {
    val key = Shelves.key(Shelves.current(app).takeIf { store.getBoolean("linked", false) }.orEmpty())
    key to store.getString(key, "[]").orEmpty()
  }
}

@Composable
internal fun shelfEntries(): List<Pair<FileEntry, String>> {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val tabs = LocalTabs.current
  val paused by store.paused.collectAsState()
  if (paused || !store.recording || tabs?.isPrivate(tabs.active) == true) return emptyList()
  val shelf = shelfKey()
  val omissions by store.omissions.collectAsState()
  return key(shelf, omissions) {
    val items by produceState(emptyList<Pair<FileEntry, String>>()) {
      value = withContext(Dispatchers.IO) {
        val pins = try { Shelves.read(app, shelf.first) } catch (_: org.json.JSONException) { emptyMap() }
        pins.mapNotNull { (path, stamp) ->
          ensureActive()
          val file = if ("/." in path || store.omitted(path)) null else Shelves.inspect(path)
          if (file != null && stamp == version(File(path))) file to stamp else null
        }
      }
    }
    items
  }
}

@Composable
internal fun PickerSwitch(key: String, name: String, paths: () -> List<String>) {
  val app = LocalContext.current.applicationContext
  val settings = SettingsStore.get(app)
  val paused by settings.paused.collectAsState()
  val publish = !paused && settings.recording
  var enabled by remember(key) { mutableStateOf<Boolean?>(null) }
  var failed by remember(key) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(key) { enabled = withContext(Dispatchers.IO) { Picker.active(app, key) } }
  val current = enabled
  if (!publish && current != true) return
  if (current == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else {
    Choice(R.string.tag_picker, current) { change ->
      if (change && !publish) return@Choice
      enabled = null
      scope.launch {
        failed = withContext(Dispatchers.IO) {
          runCatching { Picker.publish(app, key, name, if (change) paths() else null) }.isFailure
        }
        enabled = if (failed) current else change
      }
    }
    Detail(stringResource(if (failed) R.string.storage_failed else R.string.picker_snapshot))
  }
}

@Composable
internal fun Shelf(add: List<String>, reveal: ((String) -> Unit)?, close: () -> Unit, temporary: Temporary? = null, choose: Boolean = false) {
  val context = LocalContext.current
  val app = context.applicationContext
  val scope = rememberCoroutineScope()
  val store = remember { app.getSharedPreferences("shelf", Context.MODE_PRIVATE) }
  val workspace = Shelves.current(app)
  var linked by remember { mutableStateOf(store.getBoolean("linked", false)) }
  val key = temporary?.name ?: Shelves.key(workspace.takeIf { linked }.orEmpty())
  val title = temporary?.name ?: (stringResource(R.string.shelf_title) + if (linked) " · $workspace" else "")
  val settings = SettingsStore.get(app)
  val omissions by settings.omissions.collectAsState()
  var raw by remember(key) { mutableStateOf(emptyMap<String, String>()) }
  var loaded by remember(key) { mutableStateOf(emptyMap<String, FileEntry>()) }
  val saved = remember(raw, omissions) { raw.filterKeys { !settings.omitted(it) } }
  val valid = remember(loaded, omissions) { loaded.filterKeys { !settings.omitted(it) } }
  var selected by remember(key) { mutableStateOf(emptySet<String>()) }
  var busy by remember { mutableStateOf(true) }
  var failed by remember { mutableStateOf(false) }
  var locate by remember { mutableStateOf<String?>(null) }
  var sharing by remember { mutableStateOf<List<FileEntry>?>(null) }
  var audit by remember { mutableStateOf<List<FileEntry>?>(null) }
  var offline by remember { mutableStateOf(false) }
  fun update(remove: String? = null, additions: List<String> = emptyList(), first: Boolean = false) {
    busy = true
    failed = false
    scope.launch {
      try {
        val (all, available) = withContext(Dispatchers.IO) {
          val values = (temporary?.files ?: Shelves.read(app, key)).toMutableMap()
          if (remove != null) values.remove(remove)
          for (path in additions) {
            require(Shelves.inspect(path) != null)
            values[path] = checkNotNull(version(File(path)))
          }
          val files = values.keys.mapNotNull { path ->
            ensureActive()
            if (version(File(path)) == values[path]) Shelves.inspect(path) else null
          }.associateBy { it.path }
          if (temporary == null && (remove != null || additions.isNotEmpty() || store.getString(key, "")?.startsWith("[\"") == true)) {
            Shelves.save(app, key, values)
          }
          values to files
        }
        temporary?.files = all
        raw = all
        loaded = available
        selected = if (first && choose || temporary != null && additions.isNotEmpty()) available.keys else (selected + additions).intersect(available.keys)
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { busy = false }
    }
  }
  LaunchedEffect(key) { update(additions = add, first = true) }
  val picks = remember(saved, selected) { saved.keys.filter { it in selected } }
  val zip = picks.any { valid[it]?.isDirectory == true }
  fun use(cut: Boolean, share: Boolean = false) {
    if (busy || picks.isEmpty()) return
    busy = true
    scope.launch {
      val ok = withContext(Dispatchers.IO) {
        picks.all { !settings.omitted(it) && Shelves.inspect(it) != null && version(File(it)) == saved[it] }
      }
      busy = false
      if (!ok) { update(); return@launch }
      if (share) {
        if (zip || picks.size > 1) {
          sharing = picks.mapNotNull(valid::get)
          return@launch
        }
        busy = true
        val intent = withContext(Dispatchers.IO) { FileSharing.buildShareIntent(context, picks.map(::File)) }
        busy = false
        if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
          android.widget.Toast.makeText(app, R.string.share_failed, android.widget.Toast.LENGTH_SHORT).show()
          return@launch
        }
      } else {
        if (temporary == null) rememberCopy(app, picks)
        if (cut) FileClipboard.cut(picks) else FileClipboard.copy(picks)
      }
      close()
    }
  }
  if (offline) {
    Offline(if (picks.isEmpty()) saved else saved.filterKeys { it in selected }) { offline = false }
    return
  }
  audit?.let { entries ->
    CompanionAudit({ audit = null }, reveal?.let { open -> { path -> close(); open(path) } }, entries)
    return
  }
  sharing?.let {
    ZipShare(it, { sharing = null }, close)
    return
  }
  locate?.let { old ->
    Destination(android.os.Environment.getExternalStorageDirectory().path, { locate = null }, source = true) { dir ->
      locate = null
      update(old, listOf(File(dir, File(old).name).path))
    }
    return
  }
  BrowserSheet(title, close) {
    if (temporary == null && add.isEmpty()) {
      val show = LocalPanel.current
      Option(R.string.collections_title, Icons.Rounded.LibraryAdd) {
        close()
        show { dismiss -> Baskets(emptyList(), reveal, dismiss) }
      }
    }
    if (temporary == null && workspace.isNotEmpty() && add.isEmpty()) {
      Choice(R.string.workspace_shelf, linked) {
        if (!busy) {
          val settings = SettingsStore.get(app)
          val spaces = runCatching { JSONObject(settings.workspaces) }.getOrNull()
          if (spaces?.optJSONObject(workspace)?.put("shelf", it) != null) {
            settings.workspaces = spaces.toString()
            Shelves.activate(app, workspace, it)
            linked = it
          } else failed = true
        }
      }
    }
    if (failed) Detail(stringResource(R.string.storage_failed))
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (saved.isEmpty()) Detail(stringResource(if (temporary == null) R.string.shelf_hint else R.string.collections_hint))
    else {
      Detail(formatSize(valid.values.filterNot { it.isDirectory }.sumOf { it.sizeBytes }) +
        if (valid.size == saved.size) "" else " · " + stringResource(R.string.not_available) + " (" + (saved.size - valid.size) + ")")
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(picks.size.toString(), Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium)
        TextButton({ use(false) }, enabled = picks.isNotEmpty()) { Text(stringResource(R.string.action_copy)) }
        if (temporary == null) TextButton({ use(true) }, enabled = picks.isNotEmpty()) { Text(stringResource(R.string.action_cut)) }
        else TextButton({ use(false, share = true) }, enabled = picks.isNotEmpty()) {
          Text(stringResource(if (zip) R.string.share_zip else R.string.action_share))
        }
        Spacer(Modifier.weight(1f))
        IconButton({ selected = if (selected.isNotEmpty()) emptySet() else valid.keys }) {
          Icon(Icons.Rounded.SelectAll, stringResource(if (selected.isNotEmpty()) R.string.archive_none else R.string.select_all))
        }
      }
      LazyColumn(Modifier.heightIn(max = 370.dp)) {
        items(saved.keys.toList(), key = { it }) { path ->
          val file = File(path)
          val entry = valid[path]
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (entry != null) {
              Checkbox(path in selected, { selected = if (it) selected + path else selected - path },
                Modifier.semantics { contentDescription = path })
              com.local.filemanager.ui.icons.Thumbnail(entry, Modifier.size(36.dp))
            } else IconButton({ locate = path }) { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.setup_relink)) }
            Column(Modifier.weight(1f).clickable(enabled = entry == null || reveal != null) {
              if (entry == null) locate = path else { close(); reveal?.invoke(path) }
            }.padding(8.dp)) {
              Text(file.name)
              if (entry == null) Text(stringResource(R.string.not_available), color = MaterialTheme.colorScheme.error)
              Text(file.parent.orEmpty().removePrefix(android.os.Environment.getExternalStorageDirectory().path),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis)
            }
            IconButton({ update(path) }) { Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " " + file.name) }
          }
        }
      }
      if (saved.isNotEmpty()) Option(R.string.offline_check, Icons.Rounded.OfflinePin) { offline = true }
      if (valid.isNotEmpty()) Option(R.string.workflow_companions, Icons.Rounded.Search) {
        audit = if (picks.isEmpty()) valid.values.toList() else picks.mapNotNull(valid::get)
      }
      if (temporary == null) PickerSwitch("shelf:$key", title) {
        valid.filter { (path, entry) -> !entry.isDirectory && version(File(path)) == saved[path] }.keys.toList()
      }
    }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}

@Composable
internal fun ExportHistory(jobs: List<Receipt>, hidden: Boolean) {
  val app = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var failed by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) scope.launch {
      busy = true
      failed = false
      try {
        withContext(Dispatchers.IO) {
          val history = Receipts.get(app)
          val settings = SettingsStore.get(app)
          checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
            out.write("[")
            var first = true
            for (job in jobs) for (row in history.rows(job.id)) {
              ensureActive()
              if (settings.omitted(row.source) || settings.omitted(row.target)) continue
              if (!hidden && ("/." in row.source || "/." in row.target)) continue
              if (!first) out.write(",\n")
              val record = JSONObject().put("time", job.time).put("action", if (job.moving) "move" else "copy")
                .put("source", row.source).put("target", row.target).put("state", row.state).put("reason", row.reason)
                .put("replacement", row.replacement).put("verificationRequested", job.verify)
              out.write(record.toString())
              first = false
            }
            out.write("]\n")
          }
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { busy = false }
    }
  }
  if (failed) Detail(stringResource(R.string.file_failed))
  if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
  else Option(R.string.receipts_export, Icons.Rounded.FileDownload) { output.launch("FenoX-transfers.json") }
}
