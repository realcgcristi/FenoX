package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

@Composable
private fun Elevator(state: ScrollState) {
  val tone = MaterialTheme.colorScheme.surfaceContainer
  val scope = rememberCoroutineScope()
  fun page(direction: Int) {
    scope.launch { state.scrollTo(state.value + direction * state.viewportSize * 4 / 5) }
  }
  Column(Modifier.width(24.dp).fillMaxHeight().background(tone)) {
    Spacer(Modifier.fillMaxWidth().weight(1f).stepEdge(true).padding(2.dp)
      .pointerInput(state) {
        detectTapGestures { page(if (it.y < state.value.toFloat() / (state.maxValue + state.viewportSize).coerceAtLeast(1) * size.height) -1 else 1) }
      }.pointerInput(state) {
        detectDragGestures { change, distance ->
          change.consume()
          state.dispatchRawDelta(distance.y * (state.maxValue + state.viewportSize) / size.height.coerceAtLeast(1))
        }
      }.drawWithCache {
        val track = Color.Black.copy(.35f)
        val p = 1.dp.toPx()
        onDrawBehind {
          val full = state.maxValue.toFloat() + state.viewportSize
          val extent = (size.height * state.viewportSize / full.coerceAtLeast(1f)).coerceAtLeast(10.dp.toPx()).coerceAtMost(size.height)
          val top = (size.height - extent) * state.value / state.maxValue.coerceAtLeast(1)
          drawRect(track)
          drawRect(tone, Offset(0f, top), Size(size.width, extent))
          drawLine(Color.White, Offset(0f, top + p), Offset(size.width, top + p), p)
          drawLine(Color.Black, Offset(0f, top + extent - p), Offset(size.width, top + extent - p), p)
          drawCircle(Color.Black, 1.6f * p, Offset(size.width / 2f, top + extent / 2f))
        }
      })
    listOf(-1, 1).forEach { direction ->
      val up = direction < 0
      val enabled = if (up) state.canScrollBackward else state.canScrollForward
      Icon(if (up) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown,
        stringResource(if (up) R.string.player_previous else R.string.player_next),
        Modifier.size(24.dp, 38.dp).stepEdge().clickable(enabled, role = Role.Button) { page(direction) },
        tint = MaterialTheme.colorScheme.onSurface.copy(if (enabled) 1f else .42f))
    }
  }
}

@Composable
internal fun WorkspaceMenu(items: List<DeskItem>, modifier: Modifier, dismiss: () -> Unit = {}) {
  Column(modifier.shadow(4.dp).border(1.dp, Color.Black).background(MaterialTheme.colorScheme.surfaceContainer)
    .verticalScroll(rememberScrollState())) {
    Text(stringResource(R.string.app_name), Modifier.fillMaxWidth().background(Color.Black).stepEdge().padding(8.dp),
      style = MaterialTheme.typography.titleSmall, color = Color.White)
    items.forEach { entry ->
      Row(Modifier.fillMaxWidth().stepEdge().clickable(role = Role.Button) { dismiss(); entry.run() }
        .heightIn(min = 45.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(entry.label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Filled.ArrowRight, null, Modifier.size(18.dp))
      }
    }
  }
}

@Composable
internal fun Workspace(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  val show = LocalPanel.current
  val tools = LocalPalette.current
  var folded by rememberSaveable { mutableStateOf(false) }
  BackHandler(folded) { folded = false }
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    fun options(entry: DeskItem) = show { close ->
      BrowserSheet(entry.label, close) {
        if (entry.note.isNotEmpty()) Detail(entry.note)
        for (action in space.commands(entry)) SheetAction({ Text(action.label) },
          { AquaIcon(action.picture, Modifier.size(29.dp)) }) { close(); action.run() }
      }
    }
    val downloads = space.find(HomeCategory.Downloads)?.takeIf { access }
    val picks = space.places.filter { it != space.storage && it != downloads && it !in space.pins }
    val commands = DeskItem(stringResource(R.string.home_actions), "apps", run = tools)
    val menu = listOf(commands, space.search, space.refresh, space.customize, space.prefs) + space.tabs + space.windows
    val dock = listOfNotNull(space.storage, space.search, space.prefs, space.find(HomeCategory.Images), space.find(HomeCategory.Audio),
      space.find(HomeCategory.Remote))
    val background = if (colors.background == Color.Black) Color.Black else if (AquaNight) Color(0xff242424) else Color(0xff5d5d5d)
    BoxWithConstraints(modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing).padding(5.dp)) {
      val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
      val wide = maxWidth > 680.dp * scale
      val low = maxHeight < 405.dp
      val edge = if (wide) 65.dp else 52.dp
      Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (wide || folded) WorkspaceMenu(menu, Modifier.width(if (wide) 166.dp else 192.dp))
        if (folded) Spacer(Modifier.weight(1f))
        else Column(Modifier.weight(1f).fillMaxHeight().shadow(5.dp).background(colors.surfaceContainer)
          .border(1.dp, Color.Black).padding(1.dp)) {
          StepTitle(stringResource(R.string.next_viewer), R.string.preview_collapse, { folded = true }) {
            DeskMenu(menu) { _, more ->
              IconButton(more) { Icon(Icons.Filled.Menu, stringResource(R.string.more_options)) }
            }
          }
          if (refreshing) Meter(Modifier.height(3.dp))
          Row(Modifier.fillMaxWidth().weight(1f).stepEdge(true).padding(2.dp)) {
            Elevator(scroll)
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll)) {
              if (!access) {
                Column(Modifier.padding(12.dp)) {
                  Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.titleMedium)
                  Text(stringResource(R.string.permission_body), style = MaterialTheme.typography.bodyMedium)
                  ActionButton(grant) { Text(stringResource(R.string.permission_grant)) }
                }
              } else {
                StepShelf(emptyList(), space.storage.run, downloads?.let { { options(it) } }, downloads?.run)
                Row(Modifier.fillMaxWidth().stepEdge(true).horizontalScroll(rememberScrollState()),
                  verticalAlignment = Alignment.CenterVertically) {
                  StepItem(stringResource(R.string.app_name), "computer", Modifier.width(87.dp), click = tools)
                  Icon(Icons.Filled.ArrowRight, null)
                  StepItem(space.storage.label, "drive", Modifier.width(114.dp), active = true, click = space.storage.run)
                  for (item in space.pins) StepItem(item.label, item.picture, Modifier.width(90.dp),
                    hold = { options(item) }, click = item.run)
                }
                drives()
              }
              BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surface).stepEdge(true).padding(4.dp)) {
                val n = (maxWidth.value / (82f * scale)).toInt().coerceIn(2, 7)
                Column {
                  for (row in picks.chunked(n)) Row(Modifier.fillMaxWidth()) {
                    for (entry in row) {
                      val title = if (entry.shortcut?.category == HomeCategory.Providers) stringResource(R.string.providers) else entry.label
                      StepItem(title, entry.picture, Modifier.weight(1f).heightIn(min = 92.dp),
                        hold = { options(entry) }, click = entry.run)
                    }
                    if (row.size < n) Spacer(Modifier.weight((n - row.size).toFloat()))
                  }
                }
              }
              if (space.recent.isNotEmpty()) {
                Text(stringResource(R.string.recent_opened), Modifier.fillMaxWidth().stepEdge().padding(7.dp),
                  style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                  space.recent.forEach { StepItem(it.label, it.picture, Modifier.width(96.dp), click = it.run) }
                }
              }
            }
          }
          if (!low && space.storage.note.isNotEmpty()) Text(space.storage.note,
            Modifier.fillMaxWidth().stepEdge().clickable(onClick = space.storage.run).padding(horizontal = 8.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.fillMaxHeight().width(edge)) {
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            StepKey(stringResource(R.string.next_viewer), { folded = !folded }, Modifier.size(edge)) {
              AquaIcon("apps", Modifier.size(edge - 7.dp))
            }
            for (item in dock) StepKey(item.label, item.run, Modifier.size(edge)) {
              AquaIcon(item.picture, Modifier.size(edge - 10.dp))
            }
          }
          val bin = space.find(HomeCategory.Trash)
          if (bin != null) StepKey(bin.label, bin.run, Modifier.size(edge)) {
            AquaIcon(bin.picture, Modifier.size(edge - 8.dp))
          }
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
