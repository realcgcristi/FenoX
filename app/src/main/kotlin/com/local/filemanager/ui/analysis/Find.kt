package com.local.filemanager.ui.analysis

import android.widget.Toast
import androidx.compose.foundation.focusable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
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
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.ui.browser.Fetch
import com.local.filemanager.ui.browser.RequestFile
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.home.ConnectedFiles
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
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
  var picking by remember { mutableStateOf(false) }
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
          if (clearing || !plan.local || initial.exclusions != plan.exclusions) Text(stringResource(R.string.index_remove))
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
            Text(stringResource(R.string.search_retain), style = MaterialTheme.typography.titleSmall)
            for (folder in plan.folders.sorted()) {
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(folder, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                  overflow = TextOverflow.MiddleEllipsis)
                ToolButton({ plan = plan.copy(folders = plan.folders - folder) }) {
                  Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.action_delete) + " · " + folder)
                }
              }
            }
            PearlButton({ picking = true }, enabled = FindIndex.token(context) != null) {
              Icon(Icons.Rounded.Add, null)
              Text(stringResource(R.string.choose_destination))
            }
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
  if (picking) Destination(FileRepository(context).root.path, { picking = false }, source = true) { path ->
    picking = false
    val match = plan.filter(FindIndex.local)
    if ("/." in path || !match(path) || FindIndex.token(context) == null) {
      Toast.makeText(context, R.string.skip_unreadable, Toast.LENGTH_SHORT).show()
    } else if (plan.folders.none { path.startsWith("$it/") }) {
      plan = plan.copy(folders = plan.folders.filterNot { it.startsWith("$path/") }.toSet() + path)
    }
  }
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
  var edited by remember(query, context) { mutableStateOf<Natural?>(null) }
  val controls = edited ?: parsed.takeIf { interpret }
  val defaults = remember(context, query) { literal(context, query) }
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val picked = remember(hidden, paused, omissions) { mutableStateMapOf<String, DriveHit>() }
  fun key(hit: DriveHit) = if (hit.location is Location.Local) hit.path else hit.driveKey + "\u0000" + hit.path
  fun toggle(hit: DriveHit) {
    val id = key(hit)
    if (picked.remove(id) == null) picked[id] = hit
  }
  var names by remember { mutableStateOf(true) }
  var documents by remember { mutableStateOf(universal) }
  var transcripts by remember { mutableStateOf(universal) }
  var ocr by remember { mutableStateOf(universal) }
  val deep = documents || transcripts || ocr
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
  var narrow by remember(query) { mutableStateOf<String?>(null) }
  var result by remember { mutableStateOf<DriveMatches?>(null) }
  var pages by remember { mutableStateOf<HitPages?>(null) }
  var pending by remember { mutableStateOf<Job?>(null) }
  var loading by remember { mutableStateOf(false) }
  var stopped by remember { mutableStateOf(false) }
  var catalog by remember { mutableStateOf(false) }
  var exact by remember { mutableStateOf<DriveHit?>(null) }
  var target by remember { mutableStateOf<DriveHit?>(null) }
  var requestFile by remember { mutableStateOf<Fetch?>(null) }
  requestFile?.let { RequestFile(it) { requestFile = null } }
  val reveal = LocalReveal.current
  fun locate(hit: DriveHit) {
    val owner = hit.location ?: return
    if (select != null) {
      close()
      select(owner, hit.focus)
    } else if (owner.local() != null && reveal != null) {
      close()
      reveal(hit.path)
    } else target = hit
  }
  fun reset() {
    val old = pages
    pages = null
    pending?.cancel()
    old?.close()
    result = null
  }
  DisposableEffect(Unit) { onDispose { reset() } }
  LaunchedEffect(hidden, paused, omissions) { reset() }
  fun search(filters: Natural?) {
    if (loading || query.isBlank() && filters == null) return
    val available = drives.filter { it.key in selection }
    if (available.isEmpty()) return
    val term = filters?.term ?: defaults.term
    if (!names && term.isBlank()) return
    reset()
    loading = true
    stopped = false
    result = DriveMatches()
    val store = HitPages(context.applicationContext)
    pages = store
    pending = scope.launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        val language = if (deep && ocr) pack?.code?.takeUnless { it == "eng" }?.plus("+eng") ?: "eng+ron" else null
        val content = if (deep && term.isNotBlank())
          Universal(context.applicationContext, term, language, remote, names, documents, transcripts) else null
        val request = this
        result = withContext(Dispatchers.IO) {
          DriveScanner.scan(context, available, term, hidden, content, filters, pages = store) { page ->
            request.launch { if (pages === store && result?.pages == null) result = page }
          }
        }
      } catch (cancelled: CancellationException) {
        if (pages === store) {
          stopped = true
          val partial = withContext(NonCancellable) {
            withContext(Dispatchers.IO) {
              runCatching {
                store.finish(filters?.order)
                store.page()
              }.getOrNull()
            }
          }
          if (pages === store && partial != null && partial.isNotEmpty()) {
            result = (result ?: DriveMatches()).copy(found = partial, count = store.size, pages = store)
          }
        }
        throw cancelled
      } catch (_: Exception) {
        stopped = true
        Toast.makeText(context, R.string.analysis_failed, Toast.LENGTH_SHORT).show()
      } finally {
        if (pages === store && result?.pages !== store) {
          pages = null
          store.close()
        }
        loading = false
      }
    }
  }

  fun run() = search(controls)

  if (catalog) {
    com.local.filemanager.ui.browser.Catalog(active) { catalog = false; revision++; reset() }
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
        IndexButton(!loading) { reset(); revision++ }
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
          SearchField(query, initial.isBlank(), ::run) {
            query = it
            reset()
          }
        }
        ToolButton({
          if (loading) pending?.cancel() else { focus.clearFocus(); run() }
        }, Modifier.crystal(), enabled = loading || (query.isNotBlank() || controls != null) && selection.isNotEmpty()) {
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
            reset()
          }, enabled = !loading && drive.root != null, label = {
            Text(drive.label, Modifier.widthIn(max = 170.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }, leadingIcon = if (drive.available) null else ({ Icon(Icons.Rounded.LinkOff, stringResource(R.string.find_disconnected, drive.label)) }))
        }
      }
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (picked.isNotEmpty()) Picked(picked.values.toList(), revision) { picked.clear() }
        if (parsed != null || edited != null) ScopeButton(!interpret && edited == null, {
          interpret = !interpret && edited == null
          edited = null
          if (result == null) reset() else search(if (interpret) parsed else null)
        }, enabled = !loading, label = { Text(stringResource(R.string.literal_query)) })
        Facets(controls ?: defaults, !loading) { next ->
          edited = next
          if (result != null) search(next)
        }
        if (parsed != null && interpret && edited == null) Text(parsed.label, style = type.labelSmall)
        ScopeButton(names, { names = !names; reset() }, enabled = !loading && deep,
          label = { Text(stringResource(R.string.batch_name)) })
        ScopeButton(documents, { documents = !documents; reset() }, enabled = !loading && (names || transcripts || ocr),
          label = { Text(stringResource(R.string.search_contents)) })
        ScopeButton(ocr, { ocr = !ocr; reset() }, enabled = !loading && (names || documents || transcripts),
          label = { Text(stringResource(R.string.ocr_search)) })
        ScopeButton(transcripts, { transcripts = !transcripts; reset() }, enabled = !loading && (names || documents || ocr),
          label = { Text(stringResource(R.string.search_transcripts)) })
        if (ocr && !loading) com.local.filemanager.ui.settings.OcrButton(pack, Modifier.widthIn(max = 170.dp))
        if (documents || ocr) {
          if (drives.any { it.key in selection && (it.root is Location.Device || it.root is Location.Server) }) {
            ScopeButton(remote, { remote = !remote; reset() }, enabled = !loading,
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
          if (current.found.isNotEmpty() || narrow != null) ToolButton({ narrow = if (narrow == null) "" else null }) {
            Icon(if (narrow == null) Icons.Rounded.FilterList else Icons.Rounded.Close, stringResource(R.string.narrow_hits))
          }
          SkippedButton(current.skipped)
        }
        val store = current.pages
        var offset by remember(store, narrow) { mutableIntStateOf(0) }
        var filter by remember(store, narrow) { mutableStateOf<IntArray?>(null) }
        var filtering by remember(store, narrow) { mutableStateOf(!narrow.isNullOrBlank() && store != null) }
        LaunchedEffect(store, narrow) {
          if (store != null) {
            val text = narrow.orEmpty()
            if (text.isNotBlank()) delay(160)
            filter = withContext(Dispatchers.IO) { store.matches(text) }
            filtering = false
          }
        }
        val count = filter?.size ?: current.count
        val visible by key(store, offset, filter, narrow, filtering) {
          produceState<List<DriveHit>>(emptyList(), current) {
            val words = narrow.orEmpty().split(' ').filter(String::isNotBlank)
            value = when {
              filtering -> emptyList()
              store == null && words.isEmpty() -> current.found
              store == null -> withContext(Dispatchers.Default) {
                current.found.filter { hit -> words.all { word -> hit.path.contains(word, true) ||
                  hit.drive.contains(word, true) || hit.excerpt?.contains(word, true) == true } }
              }
              offset == 0 && filter == null -> current.found
              else -> withContext(Dispatchers.IO) { store.page(offset, filter) }
            }
          }
        }
        if (store != null && count > 256 && !filtering) Row(Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          PearlButton({ offset = maxOf(0, offset - 256) }, enabled = offset > 0) { Text(stringResource(R.string.player_previous)) }
          Text((offset + 1).toString() + "–" + minOf(offset + 256, count) + " / " + count, style = type.labelMedium)
          PearlButton({ offset += 256 }, enabled = offset + 256 < count) { Text(stringResource(R.string.player_next)) }
        }
        narrow?.let { value ->
          Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
              SearchField(value, true, { focus.clearFocus() }) { narrow = it }
            }
            Text("${if (store == null) visible.size else count} / ${current.count}", Modifier.padding(start = 8.dp), style = type.labelMedium)
          }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
          val wide = maxWidth >= 640.dp && select == null && LocalFold.current?.vertical != true
          var chosen by remember(narrow, wide, offset, store) { mutableIntStateOf(-1) }
          val preview = visible.getOrNull(chosen)
          val list = key(store, narrow, offset) { androidx.compose.foundation.lazy.rememberLazyListState() }
          val keys = remember { FocusRequester() }
          fun show(hit: DriveHit) {
            if (hit.cue != null || hit.page >= 0 || hit.line > 0 || hit.member != null) exact = hit else locate(hit)
          }
          LaunchedEffect(preview) {
            if (preview != null) {
              keys.requestFocus()
              val at = chosen + current.offline.size
              if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
            }
          }
          Row(Modifier.fillMaxSize().focusRequester(keys).onPreviewKeyEvent { key ->
            if (key.type != KeyEventType.KeyDown || preview == null) return@onPreviewKeyEvent false
            when (key.key) {
              Key.DirectionDown, Key.DirectionUp -> {
                val down = key.key == Key.DirectionDown
                val at = chosen
                val range = if (down) (at + 1)..visible.lastIndex else (at - 1) downTo 0
                val next = range.firstOrNull { !visible[it].folder && visible[it].location is Location.Local }
                if (next != null) chosen = next
                true
              }
              Key.Escape -> { chosen = -1; true }
              Key.Enter -> { show(preview); true }
              else -> false
            }
          }.focusable(preview != null)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = list) {
              items(current.offline.toList()) {
                Text(stringResource(R.string.find_disconnected, it), Modifier.padding(12.dp), color = colors.error)
              }
              if (!loading && !filtering && visible.isEmpty()) item {
                Text(stringResource(R.string.search_no_match), Modifier.padding(16.dp))
              }
              items(visible.size, key = { index -> offset + index }) { index ->
                val hit = visible[index]
                val owner = hit.location
                val name = hit.path.substringAfterLast('/')
                val matched = hit.cue != null || hit.page >= 0 || hit.line > 0 || hit.member != null
                val fetch = if (owner == null && !hit.folder && select == null && settings.recording)
                  Fetch(hit.driveKey, hit.drive, hit.path, hit.bytes, hit.modified).takeIf { it.valid() } else null
                val marked = key(hit) in picked
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).crystal()
                  .then(if (marked || hit == preview) Modifier.background(colors.primary.copy(.12f)) else Modifier)
                  .combinedClickable(
                    enabled = select == null || owner != null || fetch != null,
                    onLongClick = if (select != null) null else ({ toggle(hit) }),
                    onClick = {
                      when {
                        picked.isNotEmpty() -> toggle(hit)
                        owner == null -> requestFile = fetch
                        wide && owner is Location.Local && !hit.folder && preview != hit -> chosen = index
                        else -> show(hit)
                      }
                    },
                  ).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                  when {
                    marked -> Icon(Icons.Rounded.CheckCircle, stringResource(R.string.selected_count, 1))
                    owner == null -> Icon(Icons.Rounded.LinkOff, null)
                    hit.folder -> FolderRowIcon()
                    else -> FileRowIcon(kind = fileKindFor(name))
                  }
                  Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = type.titleSmall)
                    Text(hit.drive + " · " + hit.path.substringBeforeLast('/', ""), style = type.bodySmall,
                      color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    if (deep) {
                      val reason = stringResource(hit.reason)
                      val label = when {
                        hit.line > 0 -> stringResource(R.string.editor_jump) + " " + hit.line
                        hit.pages > 0 -> reason + " · " + stringResource(R.string.viewer_page, hit.page + 1, hit.pages)
                        else -> reason
                      }
                      Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                    }
                    hit.excerpt?.let { Text(it, style = type.bodyMedium, color = colors.primary,
                      maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    if (owner == null) {
                      if (fetch != null) Text(stringResource(R.string.fetch_on_return), color = colors.primary)
                      else Text(stringResource(R.string.find_unavailable, hit.drive), style = type.bodySmall)
                      Text(stringResource(R.string.find_cached, scanned(hit.cached)), style = type.labelSmall)
                    }
                  }
                  if (matched) ToolButton({ locate(hit) }) {
                    Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location))
                  } else if (!hit.folder && hit.bytes >= 0) Text(formatSize(hit.bytes), style = type.bodySmall)
                }
              }
            }
            if (preview != null) {
              val item = FileEntry(File(preview.path).name, preview.path, false, preview.bytes, preview.modified)
              com.local.filemanager.ui.browser.SidePreview(item, Modifier.weight(.86f).fillMaxHeight(),
                { chosen = -1 }, { show(preview) })
            }
          }
        }
      }
    }
  }
  exact?.let { hit -> Exact(hit, { exact = null; locate(hit) }) { exact = null } }
  target?.let { hit -> ConnectedFiles(checkNotNull(hit.location), false, hit.focus) { target = null } }
}

@Composable
private fun Exact(hit: DriveHit, folder: (() -> Unit)?, back: () -> Unit) {
  if (hit.linked != null) {
    val sample = com.local.filemanager.ui.home.DriveSample(checkNotNull(hit.location), hit.linked,
      page = hit.page.coerceAtLeast(0), line = hit.line)
    com.local.filemanager.ui.home.DrivePreview(sample, back)
    return
  }
  val file = remember(hit) { File(hit.path) }
  val context = LocalContext.current
  val valid by produceState(false, hit) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        hit.version != null && hit.version == com.local.filemanager.transfer.version(file) &&
          file.canonicalFile == file && file.isFile && !Trash.reserved(file.path) && !FileOperations.staging(file.path)
      }.getOrDefault(false)
    }
    if (!value) {
      Toast.makeText(context, R.string.transfer_changed, Toast.LENGTH_SHORT).show()
      back()
    }
  }
  if (!valid) return
  when {
    hit.member != null -> Dialog(back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
      DialogBars()
      com.local.filemanager.ui.browser.ArchiveLayer(hit.path, checkNotNull(file.parentFile), 0, back,
        { folder?.invoke() ?: back() }, hit.member)
    }
    hit.cue != null -> com.local.filemanager.ui.viewer.Spoken(file, hit.cue, folder, back)
    hit.line > 0 -> com.local.filemanager.ui.editor.Editor(listOf(hit.path), back, hit.line)
    else -> Dialog(back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
      DialogBars()
      com.local.filemanager.ui.viewer.Viewer(hit.path, back, hit.page)
    }
  }
}
