package com.local.filemanager.ui.analysis

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.home.ConnectedFiles
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun scanned(time: Long): String =
  DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

@Composable
internal fun SkippedButton(reasons: Map<String, Int>) {
  if (reasons.isEmpty()) return
  var open by remember { mutableStateOf(false) }
  val label = stringResource(R.string.query_skipped)
  ToolButton({ open = true }) { Icon(Icons.Rounded.Info, label) }
  if (open) WindowPrompt(
    onDismissRequest = { open = false }, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(label) },
    text = {
      LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(reasons.entries.toList()) { (path, reason) ->
          Column {
            Text(path, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    },
    confirmButton = { PearlButton({ open = false }) { Text(stringResource(R.string.properties_close)) } },
  )
}

@Composable
internal fun IndexButton(enabled: Boolean, cleared: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var open by remember { mutableStateOf(false) }
  val title = stringResource(R.string.find_index)
  ToolButton({ open = true }, enabled = enabled) { Icon(Icons.Rounded.ManageSearch, title) }
  if (!open) return
  val initial = remember { IndexPlan.read(context) }
  var plan by remember { mutableStateOf(initial) }
  var busy by remember { mutableStateOf(false) }
  var clearing by remember { mutableStateOf(false) }
  var changing by remember { mutableStateOf(false) }
  fun save() {
    val update = plan
    busy = true
    scope.launch {
      val ok = withContext(Dispatchers.IO) {
        runCatching { if (clearing) FindIndex.clear(context) else update.save(context) }.isSuccess
      }
      busy = false
      if (ok) {
        open = false
        cleared()
      } else Toast.makeText(context, R.string.analysis_failed, Toast.LENGTH_SHORT).show()
    }
  }
  WindowPrompt(
    onDismissRequest = { if (!busy) open = false }, modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(), title = { Text(title) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) LoadingBar(Modifier.fillMaxWidth())
        else if (clearing || changing) {
          Text(stringResource(R.string.find_reset))
          if (clearing) Text(stringResource(R.string.index_remove))
        } else {
          Text(stringResource(R.string.find_privacy))
          if (FindIndex.token(context) == null) Text(stringResource(R.string.find_paused))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScopeButton(plan.local, { plan = plan.copy(local = !plan.local) },
              label = { Text(stringResource(R.string.internal_storage)) })
            ScopeButton(plan.providers, { plan = plan.copy(providers = !plan.providers) },
              label = { Text(stringResource(R.string.providers)) })
            ScopeButton(plan.servers, { plan = plan.copy(servers = !plan.servers) },
              label = { Text(stringResource(R.string.cat_remote_storage)) })
          }
          EntryField(plan.exclusions, { if (it.length <= 4096) plan = plan.copy(exclusions = it) },
            Modifier.fillMaxWidth(), maxLines = 5, label = { Text(stringResource(R.string.sync_exclusions)) },
            supportingText = { Text(stringResource(R.string.sync_patterns)) })
          if (plan.local) {
            Text(stringResource(R.string.sync_schedule) + " · " + stringResource(R.string.internal_storage),
              style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              for ((hour, label) in listOf(0 to R.string.sync_manual, 1 to R.string.sync_hourly, 24 to R.string.sync_daily)) {
                ScopeButton(hour == plan.hours, { plan = plan.copy(hours = hour) }, label = { Text(stringResource(label)) })
              }
              if (plan.hours > 0) ScopeButton(plan.charging, { plan = plan.copy(charging = !plan.charging) },
                label = { Text(stringResource(R.string.sync_charging)) })
            }
          }
          PearlButton({ clearing = true }, enabled = !busy) {
            Text(stringResource(R.string.find_reset), color = MaterialTheme.colorScheme.error)
          }
        }
      }
    },
    confirmButton = {
      ActionButton({
        if (!changing && !clearing && plan.reset(initial)) changing = true else save()
      }, enabled = !busy && (clearing || plan != initial)) {
        Text(stringResource(if (clearing) R.string.action_delete else R.string.editor_save))
      }
    },
    dismissButton = {
      PearlButton({
        if (clearing || changing) { clearing = false; changing = false } else open = false
      }, enabled = !busy) { Text(stringResource(R.string.delete_cancel)) }
    },
  )
}

@Composable
internal fun Find(
  initial: String,
  close: () -> Unit,
  active: List<Location> = emptyList(),
  universal: Boolean = false,
  select: ((Location, String) -> Unit)? = null,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val settings = SettingsStore.get(context)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val paused by settings.paused.collectAsStateWithLifecycle()
  var revision by remember { mutableIntStateOf(0) }
  var query by remember { mutableStateOf(initial) }
  val parsed = remember(query, context) { natural(context, query) }
  var interpret by remember(query) { mutableStateOf(true) }
  var deep by remember { mutableStateOf(universal) }
  var ocr by remember { mutableStateOf(universal) }
  var remote by remember { mutableStateOf(false) }
  val pack = if (deep && ocr) com.local.filemanager.ui.settings.currentOcr() else null
  val drives by produceState(emptyList<SearchDrive>(), revision, paused, active, hidden) {
    value = withContext(Dispatchers.IO) { DriveScanner.locations(context, active, hidden) }
  }
  var selection by remember(drives) {
    mutableStateOf(drives.filter { drive ->
      drive.key == FindIndex.local || drive.root is Location.Server || drive.root is Location.Local ||
        drive.root is Location.Device && (drive.root.folder.authority == "com.android.externalstorage.documents" ||
          active.any { it is Location.Device && it.tree == drive.root.tree && it.folder.authority == drive.root.folder.authority })
    }.mapTo(mutableSetOf()) { it.key }.toSet())
  }
  var result by remember { mutableStateOf<DriveMatches?>(null) }
  var pending by remember { mutableStateOf<Job?>(null) }
  var loading by remember { mutableStateOf(false) }
  var stopped by remember { mutableStateOf(false) }
  var catalog by remember { mutableStateOf(false) }
  var spoken by remember { mutableStateOf<DriveHit?>(null) }
  var target by remember { mutableStateOf<DriveHit?>(null) }
  val reveal = LocalReveal.current
  LaunchedEffect(hidden, paused) {
    pending?.cancel()
    result = null
  }
  fun run() {
    if (loading || query.isBlank()) return
    val available = drives.filter { it.key in selection }
    if (available.isEmpty()) return
    val filters = parsed.takeIf { interpret }
    val term = filters?.term ?: query.trim()
    loading = true
    stopped = false
    result = DriveMatches()
    pending = scope.launch {
      try {
        val language = if (deep && ocr) pack?.code?.takeUnless { it == "eng" }?.plus("+eng") ?: "eng+ron" else null
        val content = if (deep && term.isNotBlank()) Universal(context.applicationContext, term, language, remote) else null
        val request = this
        result = withContext(Dispatchers.IO) {
          DriveScanner.scan(context, available, term, hidden, content, filters) { page ->
            request.launch { result = page }
          }
        }
      } catch (cancelled: CancellationException) {
        stopped = true
        throw cancelled
      } catch (_: Exception) {
        stopped = true
        Toast.makeText(context, R.string.analysis_failed, Toast.LENGTH_SHORT).show()
      } finally {
        loading = false
      }
    }
  }

  if (catalog) {
    com.local.filemanager.ui.browser.Catalog(active) { catalog = false; revision++; result = null }
    return
  }
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding().imePadding()) {
      Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
        Text(stringResource(if (deep) R.string.universal else R.string.find_drives), Modifier.weight(1f), style = type.titleMedium,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        ToolButton({ catalog = true }, enabled = !loading) {
          Icon(Icons.Rounded.Storage, stringResource(R.string.drive_catalog))
        }
        IndexButton(!loading) { result = null; revision++ }
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
          SearchField(query, initial.isBlank(), ::run) {
            pending?.cancel()
            query = it
            result = null
          }
        }
        ToolButton({
          if (loading) pending?.cancel() else { focus.clearFocus(); run() }
        }, Modifier.crystal(), enabled = loading || query.isNotBlank() && selection.isNotEmpty()) {
          Icon(if (loading) Icons.Rounded.Stop else Icons.Rounded.Search,
            stringResource(if (loading) R.string.delete_cancel else R.string.search))
        }
      }
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (drive in drives) {
          val chosen = drive.key in selection
          ScopeButton(chosen, {
            selection = if (chosen) selection - drive.key else selection + drive.key
            result = null
          }, enabled = !loading && drive.root != null, label = {
            Text(drive.label, Modifier.widthIn(max = 170.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }, leadingIcon = if (drive.available) null else ({ Icon(Icons.Rounded.LinkOff, stringResource(R.string.find_disconnected, drive.label)) }))
        }
      }
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (parsed != null) ScopeButton(interpret, { interpret = !interpret; result = null }, enabled = !loading,
          label = { Text(parsed.label) })
        ScopeButton(deep, { deep = !deep; result = null }, enabled = !loading,
          label = { Text(stringResource(R.string.search_contents)) })
        if (deep) {
          ScopeButton(ocr, { ocr = !ocr; result = null }, enabled = !loading,
            label = { Text(stringResource(R.string.ocr_search)) })
          if (ocr && !loading) com.local.filemanager.ui.settings.OcrButton(pack, Modifier.widthIn(max = 170.dp))
          if (drives.any { it.key in selection && (it.root is Location.Device || it.root is Location.Server) }) {
            ScopeButton(remote, { remote = !remote; result = null }, enabled = !loading,
              label = { Text(stringResource(R.string.universal_remote)) })
          }
        }
      }
      if (loading) LoadingBar(Modifier.fillMaxWidth())
      val current = result
      if (current == null) {
        Text(stringResource(if (deep) R.string.universal_hint else R.string.find_scope),
          Modifier.padding(16.dp), style = type.bodyMedium)
        if (query.isBlank()) {
          val examples = listOf(stringResource(R.string.cat_video) + " > 200 MB",
            stringResource(R.string.cat_images) + " " + stringResource(R.string.search_week))
          FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (example in examples) ScopeButton(false, { query = example }, label = { Text(example) })
          }
        }
        if (deep && remote) Text(stringResource(R.string.universal_limit), Modifier.padding(horizontal = 16.dp), style = type.bodySmall)
        if (FindIndex.token(context) == null) Text(stringResource(R.string.find_paused), Modifier.padding(horizontal = 16.dp))
      } else {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.find_scanned, current.checked, current.count), Modifier.weight(1f), style = type.bodySmall)
          if (stopped) PearlButton(::run, enabled = !loading) { Text(stringResource(R.string.rescan)) }
          SkippedButton(current.skipped)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
          items(current.offline.toList()) {
            Text(stringResource(R.string.find_disconnected, it), Modifier.padding(12.dp), color = colors.error)
          }
          if (!loading && current.found.isEmpty()) item {
            Text(stringResource(R.string.search_no_match), Modifier.padding(16.dp))
          }
          items(current.found) { hit ->
            val owner = hit.location
            val name = hit.path.substringAfterLast('/')
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).crystal().clickable(enabled = owner != null) {
              if (owner == null) return@clickable
              if (hit.cue != null && select == null) spoken = hit
              else if (select != null) {
                close()
                select(owner, hit.focus)
              } else if (owner.local() != null && reveal != null) {
                close()
                reveal(hit.path)
              } else target = hit
            }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              when {
                owner == null -> Icon(Icons.Rounded.LinkOff, null)
                hit.folder -> FolderRowIcon()
                else -> FileRowIcon(kind = fileKindFor(name))
              }
              Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = type.titleSmall)
                Text(hit.drive + " · " + hit.path.substringBeforeLast('/', ""), style = type.bodySmall,
                  color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                hit.excerpt?.let { Text(it, style = type.bodyMedium, color = colors.primary,
                  maxLines = 3, overflow = TextOverflow.Ellipsis) }
                if (owner == null) {
                  Text(stringResource(R.string.find_unavailable, hit.drive), style = type.bodySmall)
                  Text(stringResource(R.string.find_cached, scanned(hit.cached)), style = type.labelSmall)
                }
              }
              if (!hit.folder && hit.bytes >= 0) Text(formatSize(hit.bytes), style = type.bodySmall)
            }
          }
        }
      }
    }
  }
  spoken?.let { hit ->
    com.local.filemanager.ui.viewer.Spoken(java.io.File(hit.path), checkNotNull(hit.cue),
      reveal?.let { jump -> { spoken = null; close(); jump(hit.path) } }) { spoken = null }
  }
  target?.let { hit -> ConnectedFiles(checkNotNull(hit.location), false, hit.focus) { target = null } }
}
