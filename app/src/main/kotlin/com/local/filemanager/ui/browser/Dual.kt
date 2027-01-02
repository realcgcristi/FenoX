package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.EntryField
import android.widget.Toast
import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Sync
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.CloseGlyph
import com.local.filemanager.ui.icons.FolderBadge
import com.local.filemanager.ui.icons.FolderThumbnail
import com.local.filemanager.ui.icons.StyledFolder
import com.local.filemanager.ui.icons.OpenWithGlyph
import com.local.filemanager.ui.icons.SelectionCheckGlyph
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.icons.rememberFolder
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.theme.FmCardBg
import com.local.filemanager.ui.theme.FmPrimary
import com.local.filemanager.ui.theme.FmTextSecondary
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

private class Pane(
  val model: BrowserViewModel,
  state: State<BrowserUiState>,
  val list: LazyListState,
  val pages: List<String>,
  val index: Int,
  val saved: (Int) -> BrowserUiState?,
  val switch: (Int) -> Unit,
  val visit: (String) -> Unit,
) {
  val folder by state
  var bounds by mutableStateOf(Rect.Zero)
  val options = mutableStateOf(false)

}

private fun Pane.snapshot(store: SettingsStore): JSONArray {
  val tabs = JSONArray()
  for ((at, path) in pages.withIndex()) {
    if ("/." in path || store.omitted(path)) continue
    val current = if (index == at) folder else saved(at)
    val page = JSONObject().put("path", path).put("active", index == at)
    if (current != null) page.put("query", current.query).put("type", current.filters.type.name)
      .put("age", current.filters.modified.name).put("sort", current.sort.name)
    tabs.put(page)
  }
  return tabs
}

@Composable
private fun pane(start: String, data: JSONArray?): Pane {
  val context = LocalContext.current.applicationContext
  val store = SettingsStore.get(context)
  val root = Environment.getExternalStorageDirectory().path
  val initial = remember {
    (0 until minOf(data?.length() ?: 0, 12)).mapNotNull { data?.optJSONObject(it) }.filter { item ->
      val path = item.optString("path")
      (path == root || path.startsWith("$root/")) && "/." !in path && !store.omitted(path)
    }
  }
  var pages by rememberSaveable { mutableStateOf(initial.map { it.getString("path") }.ifEmpty { listOf(start) }) }
  var ids by rememberSaveable { mutableStateOf(pages.indices.toList()) }
  var nextId by rememberSaveable { mutableStateOf(pages.size) }
  var index by rememberSaveable { mutableStateOf(initial.indexOfFirst { it.optBoolean("active") }.coerceAtLeast(0)) }
  val path = pages[index]
  val id = ids[index]
  val positions = remember { linkedMapOf<Pair<Int, String>, LazyListState>() }
  val views = remember {
    val result = linkedMapOf<Pair<Int, String>, BrowserUiState>()
    initial.forEachIndexed { at, row ->
      val type = SearchType.entries.find { it.name == row.optString("type") } ?: SearchType.Any
      val age = Modified.entries.find { it.name == row.optString("age") } ?: Modified.Anytime
      val sort = SortOption.entries.find { it.name == row.optString("sort") } ?: SortOption.NameAsc
      result[at to row.getString("path")] = BrowserUiState(query = row.optString("query"), filters = Filters(type, age), sort = sort)
    }
    result
  }
  return key(id, path) {
    val owner = remember {
      object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
      }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val model: BrowserViewModel = viewModel(viewModelStoreOwner = owner) {
      BrowserViewModel(FileRepository(context), path, SettingsStore.get(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
    LaunchedEffect(model) { TransferService.revision.drop(1).collect { model.refresh() } }
    val state = model.uiState.collectAsStateWithLifecycle()
    val slot = id to path
    val list = remember(slot) { positions.getOrPut(slot) { LazyListState() } }
    LaunchedEffect(model) {
      views[slot]?.let { old ->
        model.arrange(old.sort)
        if (old.filters.active) model.filter(old.filters)
        if (old.query.isNotEmpty()) model.setQuery(old.query)
      }
    }
    DisposableEffect(model) {
      onDispose {
        if (id in ids) views[slot] = model.uiState.value.let { BrowserUiState(sort = it.sort, filters = it.filters, query = it.query) }
        while (views.size > 64) {
          val first = views.keys.first()
          positions.remove(first)
          views.remove(first)
        }
      }
    }
    remember(model, pages) {
      Pane(model, state, list, pages, index, { i -> views[ids[i] to pages[i]] }, { choice ->
        when {
          choice == -1 && pages.size < 12 -> {
            ids = ids + nextId++
            pages = pages + path
            index = pages.lastIndex
          }
          choice == -2 && pages.size > 1 -> {
            positions.keys.removeAll { it.first == id }
            views.keys.removeAll { it.first == id }
            ids = ids.toMutableList().apply { removeAt(index) }
            pages = pages.toMutableList().apply { removeAt(index) }
            index = index.coerceAtMost(pages.lastIndex)
          }
          choice in pages.indices -> index = choice
        }
      }) { next -> pages = pages.toMutableList().apply { set(index, next) } }
    }
  }
}

private class Drop(val source: Pane, val target: Pane) {
  val paths = source.model.uiState.value.selectedPaths
  val destination = target.folder.path
  var point by mutableStateOf(Offset.Zero)
  val hovering by derivedStateOf { point in target.bounds }

  fun error(): Int? = when {
    paths.isEmpty() || paths != source.model.uiState.value.selectedPaths -> R.string.paste_error_not_found
    destination == source.folder.path -> R.string.dual_same
    paths.any { destination == it || destination.startsWith("$it/") } -> R.string.paste_error_into_itself
    target.folder.loading -> R.string.loading
    target.folder.error != null || !target.folder.hasAccess -> R.string.folder_unreadable
    else -> null
  }

  @Composable
  fun title() = paths.singleOrNull()?.let { File(it).name } ?: stringResource(R.string.selected_count, paths.size)
}

@Composable
internal fun Dual(
  path: String,
  workspace: String? = null,
  onClose: () -> Unit,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val base = Environment.getExternalStorageDirectory().absolutePath
  val saved = remember(path, workspace) {
    if ((workspace != null || settings.restoreTabs) && settings.recording) runCatching { org.json.JSONObject(workspace ?: settings.panes) }
      .getOrNull()?.takeIf { it.optString("source") == path } else null
  }
  fun side(key: String, fallback: String) = saved?.optString(key)?.takeIf {
    (it == base || it.startsWith("$base/")) && "/." !in it && !settings.omitted(it)
  } ?: fallback.takeUnless(settings::omitted) ?: base
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val left = key(omissions) { pane(side("first", path), saved?.optJSONArray("left")) }
  val right = key(omissions) { pane(side("second", base), saved?.optJSONArray("right")) }
  var fraction by rememberSaveable { mutableStateOf(saved?.optDouble("ratio", .5)?.toFloat()?.coerceIn(.3f, .7f) ?: .5f) }
  var swapped by rememberSaveable { mutableStateOf(false) }
  val first = if (swapped) right else left
  val second = if (swapped) left else right
  var primary by rememberSaveable { mutableStateOf(saved?.optBoolean("primary", true) ?: true) }
  fun layout() = JSONObject().put("source", path).put("first", first.folder.path)
    .put("second", second.folder.path).put("primary", primary).put("ratio", fraction.toDouble())
  LaunchedEffect(first.folder.path, second.folder.path, primary, fraction) {
    kotlinx.coroutines.delay(240)
    if (settings.restoreTabs && settings.recording && listOf(path, first.folder.path, second.folder.path).none { "/." in it }) {
      settings.panes = layout().toString()
    }
  }
  val active = if (primary) first else second
  val source = when {
    first.folder.selectedPaths.isNotEmpty() -> first
    second.folder.selectedPaths.isNotEmpty() -> second
    else -> null
  }
  var drag by remember(first, second) { mutableStateOf<Drop?>(null) }
  var pending by remember(first, second) { mutableStateOf<Drop?>(null) }
  var syncing by remember(first, second) { mutableStateOf(false) }

  fun warn(message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

  var links by rememberSaveable(path, workspace) { mutableStateOf(emptyList<String>()) }
  fun visit(pane: Pane, next: String) {
    if (links.size == 2) {
      val other = if (pane === left) right else left
      val from = links[if (pane === left) 0 else 1]
      val to = links[if (pane === left) 1 else 0]
      if (next == from || next.startsWith("$from/")) {
        val target = to + next.removePrefix(from)
        if (settings.omitted(target) || !hidden && "/." in target) {
          warn(R.string.folder_unreadable)
          return
        }
        other.visit(target)
      } else links = emptyList()
    }
    pane.visit(next)
  }

  fun offer(drop: Drop) {
    val error = drop.error()
    if (error == null) pending = drop else warn(error)
  }

  BackHandler(drag != null || source != null || !active.folder.isRoot) {
    when {
      drag != null -> drag = null
      source != null -> source.model.clearSelection()
      active.folder.isRoot -> onClose()
      else -> File(active.folder.path).parent?.let { visit(active, it) }
    }
  }

  if (syncing) SyncDialog(
    first.folder.path, second.folder.path, hidden,
    refresh = { first.model.refresh(); second.model.refresh() },
    dismiss = { syncing = false },
  )

  pending?.let { drop ->
    fun send(cut: Boolean) {
      if (pending !== drop) return
      pending = null
      drop.error()?.let { return warn(it) }
      val files = FileClipboardState(if (cut) ClipboardMode.Cut else ClipboardMode.Copy, drop.paths.distinct())
      if (!drop.source.model.transfer(context, files, drop.destination)) warn(R.string.clipboard_busy)
    }
    val root = Environment.getExternalStorageDirectory().path
    val storage = stringResource(R.string.internal_storage)
    AlertDialog(
      modifier = Modifier.popup(MaterialTheme.shapes.extraLarge),
      containerColor = FmCardBg.panel(),
      onDismissRequest = { pending = null },
      title = { Text(drop.title(), maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(stringResource(R.string.source_folder, storage + drop.source.folder.path.removePrefix(root)))
          Text(stringResource(R.string.dual_to, storage + drop.destination.removePrefix(root)), style = MaterialTheme.typography.titleMedium)
        }
      },
      confirmButton = {
        TextButton(onClick = { send(true) }) { Text(stringResource(R.string.move_here)) }
        ActionButton(onClick = { send(false) }) { Text(stringResource(R.string.copy_here)) }
      },
      dismissButton = {
        TextButton(onClick = { pending = null }) { Text(stringResource(R.string.rename_cancel)) }
      },
    )
  }

  val aqua = LocalAqua.current
  val display = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
  val compact = with(androidx.compose.ui.platform.LocalDensity.current) {
    display.width.toDp() < 450.dp * fontScale.coerceAtLeast(1f)
  }
  Column(Modifier.fillMaxSize().background(if (aqua) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
    .safeDrawingPadding().padding(if (aqua) 0.dp else 10.dp)) {
    if (aqua) AquaTitle(stringResource(R.string.dual_panes))
    Row(Modifier.fillMaxWidth().then(if (aqua) Modifier.alloy() else Modifier.padding(bottom = 8.dp)),
      verticalAlignment = Alignment.CenterVertically) {
      IconButton(
        onClick = { if (source != null) source.model.clearSelection() else onClose() },
        modifier = Modifier.crystal().label(if (source != null) R.string.rename_cancel else R.string.properties_close),
      ) { CloseGlyph() }
      Column(Modifier.weight(1f).padding(horizontal = if (compact) 2.dp else 10.dp)) {
        if (source != null || !aqua) Text(
          if (source == null) stringResource(R.string.dual_panes)
          else stringResource(R.string.selected_count, source.folder.selectedPaths.size),
          style = when {
            aqua -> MaterialTheme.typography.titleSmall
            compact -> MaterialTheme.typography.titleMedium
            else -> MaterialTheme.typography.titleLarge
          }, maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis,
        )
        if (source == null && !compact) {
          Text(stringResource(R.string.dual_hint), style = MaterialTheme.typography.bodySmall, color = FmTextSecondary)
        }
      }
      if (source != null) {
        ActionButton(onClick = { offer(Drop(source, if (source === first) second else first)) }) {
          Text(stringResource(R.string.dual_transfer))
        }
      } else {
        val tabs = LocalTabs.current
        if (tabs != null && settings.recording && listOf(path, first.folder.path, second.folder.path).none { "/." in it }) {
          IconButton(onClick = {
            tabs.panes = layout().put("left", first.snapshot(settings)).put("right", second.snapshot(settings))
            tabs.workspaces = true
          }) { Icon(Icons.Rounded.Dashboard, stringResource(R.string.workspaces)) }
        }
        IconButton(onClick = {
          links = if (links.isNotEmpty()) emptyList() else listOf(left.folder.path, right.folder.path)
        }, enabled = links.isNotEmpty() || listOf(left, right).all { it.folder.hasAccess && !it.folder.loading && it.folder.error == null }) {
          if (links.isEmpty()) Icon(Icons.Rounded.Link, stringResource(R.string.linked_panes))
          else Icon(Icons.Rounded.LinkOff, stringResource(R.string.unlinked_panes), tint = FmPrimary)
        }
        com.local.filemanager.ui.home.ConnectedButton(active.folder.path)
        IconButton(
          modifier = Modifier.crystal(),
          enabled = listOf(first, second).all { it.folder.hasAccess && !it.folder.loading && it.folder.error == null },
          onClick = { syncing = true },
        ) { Icon(Icons.Rounded.Sync, stringResource(R.string.sync_folders)) }
      }
    }

    if (source == null && compact) {
      Text(stringResource(R.string.dual_hint), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = FmTextSecondary)
    }
    var frame by remember { mutableStateOf(Rect.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { frame = it.boundsInRoot() }) {
      @Composable
      fun Panel(pane: Pane, other: Pane, modifier: Modifier) {
        val hovered = drag?.let { it.target === pane && it.hovering } == true
        Directory(
          pane, other, hidden, modifier, hovered, onBrowse, onOpen,
          visit = { visit(pane, it) },
          switch = { links = emptyList(); pane.switch(it) },
          focus = { primary = pane === first },
          move = { drag = it },
          release = {
            if (drag === it && it.hovering) offer(it)
            drag = null
          },
        )
      }

      val fold = LocalFold.current
      val spacing = Arrangement.spacedBy(fold?.gap ?: 0.dp)
      val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
      @Composable fun divider(vertical: Boolean) {
        val width = if (vertical) frame.width else frame.height
        val region = if (vertical) Modifier.width(24.dp).fillMaxHeight() else Modifier.height(26.dp).fillMaxWidth()
        val flip = stringResource(R.string.dual_flip)
        var sizes by remember { mutableStateOf(false) }
        fun resize(value: Float) { fraction = value.coerceIn(.3f, .7f) }
        if (sizes) BrowserSheet(stringResource(R.string.dual_panes), { sizes = false }) {
          for (n in listOf(30, 50, 70)) PearlButton({
            resize(n / 100f)
            sizes = false
          }, Modifier.fillMaxWidth()) { Text("$n%   /   ${100 - n}%") }
        }
        Box(region.semantics {
          contentDescription = flip
          progressBarRangeInfo = ProgressBarRangeInfo(fraction, .3f.. .7f)
          setProgress { resize(it); true }
        }.onKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
          val delta = when (event.key) {
            Key.DirectionRight -> if (vertical) (if (rtl) -.1f else .1f) else return@onKeyEvent false
            Key.DirectionLeft -> if (vertical) (if (rtl) .1f else -.1f) else return@onKeyEvent false
            Key.DirectionUp -> if (!vertical) -.1f else return@onKeyEvent false
            Key.DirectionDown -> if (!vertical) .1f else return@onKeyEvent false
            else -> return@onKeyEvent false
          }
          resize(fraction + delta)
          true
        }.combinedClickable(onLongClick = { sizes = true }, onLongClickLabel = stringResource(R.string.properties_size)) {
          swapped = !swapped
          primary = !primary
        }.pointerInput(vertical, width, rtl) {
          detectDragGestures { event, amount ->
            event.consume()
            val delta = if (vertical) amount.x * (if (rtl) -1 else 1) else amount.y
            if (width > 0) fraction = (fraction + delta / width).coerceIn(.3f, .7f)
          }
        }, contentAlignment = Alignment.Center) {
          Icon(if (vertical) Icons.Rounded.DragIndicator else Icons.Rounded.HorizontalRule, null)
        }
      }
      val density = androidx.compose.ui.platform.LocalDensity.current
      val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
      if (fold?.vertical ?: (maxWidth >= 600.dp || landscape)) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = spacing) {
          val firstWidth = fold?.let {
            with(density) {
              (if (it.rtl) frame.right.toDp() - it.end else it.start - frame.left.toDp()) - 8.dp
            }
          }
          Panel(first, second, if (firstWidth != null && firstWidth in 120.dp..(this@BoxWithConstraints.maxWidth - 120.dp))
            Modifier.width(firstWidth) else Modifier.weight(if (fold == null) fraction else 1f))
          if (fold == null) divider(true)
          Panel(second, first, Modifier.weight(if (fold == null) 1f - fraction else 1f))
        }
      } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = spacing) {
          val firstHeight = fold?.let { it.start - with(density) { frame.top.toDp() } - 8.dp }
          Panel(first, second, if (firstHeight != null && firstHeight in 100.dp..(this@BoxWithConstraints.maxHeight - 100.dp))
            Modifier.height(firstHeight) else Modifier.weight(if (fold == null) fraction else 1f))
          if (fold == null) divider(false)
          Panel(second, first, Modifier.weight(if (fold == null) 1f - fraction else 1f))
        }
      }
      drag?.let { drop ->
        Text(
          drop.title(),
          Modifier.absoluteOffset {
            val point = drop.point - frame.topLeft
            val end = (frame.width - 168.dp.toPx()).coerceAtLeast(0f)
            IntOffset(
              (point.x - 84.dp.toPx()).coerceIn(0f, end).roundToInt(),
              (point.y - 64.dp.toPx()).coerceAtLeast(0f).roundToInt(),
            )
          }.width(168.dp).background(FmPrimary, RoundedCornerShape(if (aqua) 5.dp else 24.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
          color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        )
      }
    }
  }
}

@Composable
private fun criteria(state: BrowserUiState) = listOfNotNull(
  state.query.takeIf { it.isNotBlank() },
  if (state.filters.type != SearchType.Any) stringResource(state.filters.type.label) else null,
  if (state.filters.modified != Modified.Anytime) stringResource(state.filters.modified.label) else null,
).joinToString(" · ")

@Composable
private fun Directory(
  pane: Pane,
  other: Pane,
  hidden: Boolean,
  modifier: Modifier,
  hovered: Boolean,
  onBrowse: (String) -> Unit,
  onOpen: (FileEntry, List<FileEntry>) -> Unit,
  visit: (String) -> Unit,
  switch: (Int) -> Unit,
  focus: () -> Unit,
  move: (Drop?) -> Unit,
  release: (Drop) -> Unit,
) {
  val state = pane.folder
  val captions = labels(state.entries)
  var options by pane.options
  if (options) BrowserSheet(stringResource(R.string.dual_panes), { options = false }) {
    Detail(state.path)
    EntryField(state.query, pane.model::setQuery, Modifier.fillMaxWidth(), singleLine = true,
      label = { Text(stringResource(R.string.search)) })
    Row(Modifier.horizontalScroll(rememberScrollState())) {
      SearchChoice(SortOption.entries.take(6), state.sort, ::sortLabelRes, R.string.sort_name_asc, onSelect = pane.model::arrange)
      SearchChoice(SearchType.entries, state.filters.type, { it.label }, R.string.search_all_types) {
        pane.model.filter(state.filters.copy(type = it))
      }
      SearchChoice(Modified.entries, state.filters.modified, { it.label }, R.string.search_any_time) {
        pane.model.filter(state.filters.copy(modified = it))
      }
    }
    Detail(stringResource(R.string.tabs))
    for ((i, page) in pane.pages.withIndex()) PearlButton({ options = false; switch(i) }, Modifier.fillMaxWidth()) {
      val view = if (i == pane.index) state else pane.saved(i)
      Column {
        Text((if (pane.index == i) "✓ " else "") + page, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        if (view?.filtering == true) Detail(criteria(view))
      }
    }
    Row {
      PearlButton({ options = false; switch(-1) }, Modifier.weight(1f), enabled = pane.pages.size < 12) {
        Text(stringResource(R.string.new_tab))
      }
      PearlButton({ options = false; switch(-2) }, Modifier.weight(1f), enabled = pane.pages.size > 1) {
        Text(stringResource(R.string.close_tab))
      }
    }
    if (!sheetClose) ActionButton({ options = false }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  val shape = RoundedCornerShape(if (aqua) 2.dp else 24.dp)
  val haptics = LocalHapticFeedback.current
  val title = if (state.isRoot) stringResource(R.string.internal_storage)
    else state.segments.joinToString("/") { it.name }
  val outline = if (hovered) Modifier.border(3.dp, FmPrimary, shape) else Modifier
  Column(
    modifier.fillMaxSize().onGloballyPositioned { pane.bounds = it.boundsInRoot() }
      .semantics { paneTitle = title }.clip(shape).background(if (aqua) colors.surface else FmCardBg.panel()).crystal(shape).then(outline),
  ) {
    Row(
      if (aqua && !hovered) Modifier.fillMaxWidth().alloy()
      else Modifier.fillMaxWidth().background(if (hovered) colors.secondaryContainer else colors.surfaceContainerHigh.panel()),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        enabled = !state.isRoot,
        onClick = {
          focus()
          File(state.path).parent?.let(visit)
        },
      ) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up)) }
      Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      IconButton(onClick = { focus(); options = true }) {
        Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options) + " · " + title)
      }
      val description = stringResource(R.string.dual_open, title)
      IconButton(onClick = { onBrowse(state.path) }, modifier = Modifier.semantics { contentDescription = description }) {
        OpenWithGlyph()
      }
    }
    if (state.filtering) Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(criteria(state), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
      TextButton(onClick = pane.model::clearSearch) { Text(stringResource(R.string.clear_search)) }
    }
    val message = when {
      !state.hasAccess -> R.string.permission_denied
      state.error == FolderError.Missing -> R.string.folder_missing
      state.error != null -> R.string.folder_unreadable
      state.loading -> R.string.loading
      state.entries.isEmpty() && state.filtering -> R.string.search_no_match
      state.entries.isEmpty() -> R.string.empty_folder
      else -> null
    }
    if (message != null) {
      Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = FmTextSecondary)
        if (!state.hasAccess || state.error != null) {
          TextButton(onClick = pane.model::refresh) { Text(stringResource(R.string.folder_retry)) }
        }
      }
    } else LazyColumn(state = pane.list) {
      itemsIndexed(state.entries, key = { _, entry -> entry.path }) { index, entry ->
        val checked = entry.path in state.selectedPaths
        var origin by remember { mutableStateOf(Offset.Zero) }
        fun toggle() {
          focus()
          other.model.clearSelection()
          pane.model.toggleEntry(entry.path)
        }
        Row(
          Modifier.fillMaxWidth().background(if (checked) colors.secondaryContainer else if (aqua) finderStripe(index) else FmCardBg.panel())
            .semantics { selected = checked }
            .clickable {
              if (state.selectedPaths.isNotEmpty()) toggle()
              else {
                focus()
                if (entry.isDirectory) visit(entry.path) else onOpen(entry, state.entries)
              }
            }
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(pane, other, entry.path) {
              var item: Drop? = null
              detectDragGesturesAfterLongPress(
                onDragStart = { start ->
                  focus()
                  other.model.clearSelection()
                  if (entry.path !in pane.model.uiState.value.selectedPaths) pane.model.toggleEntry(entry.path)
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  item = Drop(pane, other).apply { point = origin + start }
                  move(item)
                },
                onDrag = { change, _ ->
                  change.consume()
                  item?.point = origin + change.position
                },
                onDragEnd = { item?.let(release) },
                onDragCancel = { move(null) },
              )
            }.padding(start = 12.dp, top = 5.dp, bottom = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val folder = if (entry.isDirectory) rememberFolder(entry, hidden, state.revision) else null
          if (entry.isDirectory) StyledFolder(entry.path, Modifier.size(40.dp)) {
            FolderThumbnail(folder, Modifier.size(40.dp), FolderBadge.None)
          }
          else Thumbnail(entry, Modifier.size(40.dp))
          Column(Modifier.weight(1f).padding(start = 10.dp)) {
            val short = captions[entry.path]
            Text(short ?: entry.name, if (short == null) Modifier else Modifier.semantics { contentDescription = entry.name },
              style = MaterialTheme.typography.titleSmall, maxLines = if (short == null) 1 else 2, overflow = TextOverflow.MiddleEllipsis)
            val detail = if (folder == null) formatSize(entry.sizeBytes)
              else folder.count?.let { pluralStringResource(R.plurals.items_count, it, it) }
                ?: stringResource(R.string.properties_type_folder)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = FmTextSecondary, maxLines = 1)
          }
          val action = stringResource(if (checked) R.string.deselect_item else R.string.select_item)
          val label = stringResource(R.string.dual_select, action, entry.name)
          IconButton(onClick = ::toggle, modifier = Modifier.semantics { contentDescription = label }) {
            SelectionCheckGlyph(checked)
          }
        }
      }
    }
  }
}
