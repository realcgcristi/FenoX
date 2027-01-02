package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.home.DeskMenu
import com.local.filemanager.ui.home.NewtonDrawer
import com.local.filemanager.ui.icons.NewtonIcon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun NewtonPath(state: BrowserUiState, home: () -> Unit, open: (String) -> Unit) {
  val root = stringResource(R.string.internal_storage)
  val places = listOf(
    DeskItem(stringResource(R.string.home), "home", run = home),
    DeskItem(root, "drive") { open(Environment.getExternalStorageDirectory().path) },
  ) + state.segments.map { DeskItem(it.name, "folder") { open(it.path) } }
  DeskMenu(places) { _, more -> NewtonTab(if (state.isRoot) root else state.folderName, more) }
}

@Composable
internal fun RowScope.NewtonTitle(count: Int, back: () -> Unit) {
  NewtonKey(R.string.navigate_up, "up", back)
  Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
    Text(pluralStringResource(R.plurals.items_count, count, count), Modifier.padding(horizontal = 4.dp),
      style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.weight(1f).height(3.dp).background(MaterialTheme.colorScheme.onSurface))
  }
}

@Composable
internal fun NewtonTools(
  state: BrowserUiState, list: LazyGridState, writable: Boolean, open: (String) -> Unit,
  home: () -> Unit, settings: () -> Unit, search: () -> Unit, commands: () -> Unit, undo: () -> Unit,
  grid: () -> Unit, create: (Boolean) -> Unit, select: () -> Unit, tools: () -> Unit, panes: () -> Unit,
  sort: () -> Unit, more: () -> Unit, preferred: List<DeskItem>,
) {
  val show = LocalPanel.current
  val tabs = LocalTabs.current
  val scope = rememberCoroutineScope()
  val entries = listOf(DeskItem(stringResource(R.string.new_folder), "folder") { create(true) },
    DeskItem(stringResource(R.string.new_file), "file") { create(false) })
  val extras = listOfNotNull(
    DeskItem(stringResource(R.string.home), "home", run = home),
    tabs?.let { DeskItem(stringResource(R.string.tabs), "tabs") { it.visible = true } },
    DeskItem(stringResource(R.string.power_files), "extras", run = tools),
    DeskItem(stringResource(R.string.dual_panes), "folders", run = panes),
    DeskItem(stringResource(R.string.settings), "settings", run = settings),
  ) + if (writable) entries else emptyList()
  val prefs = stringResource(R.string.settings)
  Column(Modifier.fillMaxWidth()) {
    NewtonStrip {
      NewtonKey(R.string.settings, "info", {
        show { close ->
          BrowserSheet(prefs, close) {
            Detail(stringResource(R.string.newton_hint))
            SheetAction({ Text(prefs) }, { NewtonIcon("settings", Modifier.size(24.dp)) }) { close(); settings() }
          }
        }
      })
      NewtonKey(R.string.select_item, "pen", select, enabled = writable && state.entries.isNotEmpty())
      NewtonKey(R.string.go_path, "keyboard", { show { close -> Address(state.path, open, close) } })
      DeskMenu(entries) { active, toggle -> NewtonKey(R.string.sync_new, "new", toggle, active, writable) }
      Spacer(Modifier.weight(1f))
      NewtonKey(R.string.home, "folder", home)
      NewtonKey(R.string.more_options, "route", more)
    }
    NewtonDock(names = sort, dates = LocalOpened.current,
      extras = { show { close -> NewtonDrawer(R.string.newton_extras, (preferred + extras).distinctBy { it.label }, close) } },
      undo = undo, find = search, assist = commands, overview = grid,
      page = { step -> scope.launch { list.scrollBy(step * list.layoutInfo.viewportSize.height * .85f) } })
  }
}

@Composable
internal fun NewtonRow(
  target: Modifier, compact: Boolean, inverse: Boolean, selected: Boolean, enabled: Boolean, label: String,
  toggle: () -> Unit, content: @Composable RowScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val ink = if (inverse) colors.surface else colors.onSurface
  CompositionLocalProvider(LocalContentColor provides ink) {
    Row(target.ruled(ink, vertical = true).padding(end = 7.dp).heightIn(min = if (compact) 48.dp else 54.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      Box(Modifier.size(36.dp, 48.dp).semantics { contentDescription = label }
        .toggleable(selected, enabled = enabled, role = Role.Checkbox) { toggle() },
        contentAlignment = Alignment.Center) { NewtonMark(selected) }
      content()
    }
  }
}

@Composable
internal fun NewtonClip(clipboard: FileClipboardState, path: String) {
  val show = LocalPanel.current
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
  val colors = MaterialTheme.colorScheme
  val label = stringResource(R.string.action_paste_here)
  var pull by remember(clipboard, path) { mutableFloatStateOf(0f) }
  fun review() = show { close -> Drop(Drag(clipboard.paths), path, close) }
  Row(Modifier.absoluteOffset { IntOffset(direction * pull.roundToInt(), 0) }.newtonKey().semantics { contentDescription = label }
    .pointerInput(clipboard, path, direction) {
      detectHorizontalDragGestures(onDragEnd = {
        if (pull > 32.dp.toPx()) review()
        pull = 0f
      }, onDragCancel = { pull = 0f }) { change, dx ->
        change.consume()
        pull = (pull + direction * dx).coerceIn(0f, 104.dp.toPx())
      }
    }.clickable(role = Role.Button, onClick = ::review).padding(horizontal = 5.dp).heightIn(min = 45.dp),
    verticalAlignment = Alignment.CenterVertically) {
    NewtonIcon("copy", Modifier.size(21.dp), colors.onSurface)
    Text(if (clipboard.count > 1) clipboard.count.toString() else File(clipboard.paths.first()).name,
      Modifier.widthIn(max = if (pull > 0) 110.dp else 33.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
      style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
  }
}

private fun List<Offset>.encloses(point: Offset): Boolean {
  var inside = false
  var a = last()
  for (b in this) {
    if ((a.y > point.y) != (b.y > point.y) && point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) {
      inside = !inside
    }
    a = b
  }
  return inside
}

@Composable
internal fun Modifier.lasso(
  list: LazyGridState, state: BrowserUiState, grid: Boolean, select: (Set<String>) -> Unit, copy: () -> Unit,
): Modifier {
  if (state.searching || state.busy) return this
  val current by rememberUpdatedState(state)
  val haptic = LocalHapticFeedback.current
  val trail = remember { mutableStateListOf<Offset>() }
  val colors = MaterialTheme.colorScheme
  return pointerInput(list, state.entries, grid) {
    val inset = if (grid) 12.dp.toPx() else 0f
    val edge = 18.dp.toPx()
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      val info = list.layoutInfo
      val cells = info.visibleItemsInfo.mapNotNull { item ->
        val entry = current.entries.getOrNull(item.index - (info.totalItemsCount - current.entries.size))
        if (entry?.path != item.key || entry == null || current.included(entry.path) != null) return@mapNotNull null
        val x = inset + item.offset.x
        val y = (item.offset.y - info.viewportStartOffset).toFloat()
        entry.path to androidx.compose.ui.geometry.Rect(x, y, x + item.size.width, y + item.size.height)
      }
      val start = cells.firstOrNull { it.second.contains(down.position) }?.first ?: return@awaitEachGesture
      val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
      val before = current.selectedPaths
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      trail.add(press.position)
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          event.changes.forEach { it.consume() }
          val change = event.changes.singleOrNull { it.id == press.id } ?: break
          if (event.changes.size > 1) break
          val point = change.position
          if ((point - trail.last()).getDistance() > 2.dp.toPx()) trail.add(point)
          if (change.pressed) continue
          val drag = point - press.position
          if ((point.x <= edge || point.x >= size.width - edge) && abs(drag.x) > 2 * edge) {
            select(before + start)
            copy()
          } else {
            val crossed = cells.filter { (_, rect) -> trail.encloses(rect.center) }.map { it.first }
            val hit = if (crossed.isNotEmpty()) crossed else cells.filter { (_, rect) -> trail.any(rect::contains) }.map { it.first }
            select(if (start in before && hit.all(before::contains)) before - hit.toSet() else before + hit)
          }
          break
        }
      } finally {
        trail.clear()
      }
    }
  }.drawWithContent {
    drawContent()
    val tip = trail.lastOrNull() ?: return@drawWithContent
    drawPoints(trail, PointMode.Polygon, colors.onSurface, 2.dp.toPx(), StrokeCap.Round)
    drawCircle(colors.onSurface, 3.dp.toPx(), tip)
    val shaft = Offset(33.dp.toPx(), -43.dp.toPx())
    drawLine(colors.onSurface, tip, tip + shaft, 6.dp.toPx(), StrokeCap.Round)
    drawLine(colors.surface, tip + shaft * .17f, tip + shaft * .91f, 2.dp.toPx(), StrokeCap.Round)
  }
}
