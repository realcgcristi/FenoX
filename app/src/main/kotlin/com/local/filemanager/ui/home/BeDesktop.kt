package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.icons.BeIcon
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.launch

@Composable
internal fun BeItems(
  items: List<DeskItem>, list: Boolean = false, desktop: Boolean = false,
  commands: ((DeskItem) -> List<DeskItem>)? = null,
) {
  val density = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val color = if (desktop) Color.White else Be.ink
  val label = if (desktop) Be.label.copy(shadow = Shadow(Color.Black, Offset(1f, 2f), 2f)) else Be.label
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val n = if (list) 1 else (maxWidth / ((if (desktop) 90.dp else 82.dp) * density)).toInt().coerceIn(1, 10)
    Column(Modifier.fillMaxWidth()) {
      for (row in items.chunked(n)) Row(Modifier.fillMaxWidth()) {
        for (item in row) {
          var menu by remember(item.label, item.note) { mutableStateOf(false) }
          val hold: (() -> Unit)? = if (commands != null) ({ menu = true }) else null
          Box(Modifier.weight(1f)) {
            DeskButton31("", item.run, Modifier.fillMaxWidth(), hold = hold) { hit ->
              val ink = if (hit) Color.White else color
              val fill = if (!hit) Color.Transparent else if (desktop) Color(0xff11295e) else Be.blue
              if (list) Row(Modifier.fillMaxWidth().background(fill).heightIn(min = 45.dp)
                .padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BeIcon(item.picture, Modifier.size(26.dp))
                Text(item.label, Modifier.weight(1f), color = ink, style = label,
                  maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                if (item.note.isNotEmpty()) Text(item.note, Modifier.weight(.64f), style = Be.small,
                  color = if (hit) Color.White else Be.muted, textAlign = TextAlign.End, maxLines = 2,
                  overflow = TextOverflow.MiddleEllipsis)
              } else Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BeIcon(item.picture, Modifier.size(if (desktop) 40.dp else 37.dp).graphicsLayer {
                  if (hit) { translationY = 1.dp.toPx(); alpha = .78f }
                })
                Text(item.label, Modifier.background(fill).padding(horizontal = 3.dp, vertical = 1.dp),
                  color = ink, style = label, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
              }
            }
            if (menu && commands != null) BeMenu(true, { menu = false }) {
              for (entry in commands(item)) DeskButton31("", { menu = false; entry.run() }, Modifier.fillMaxWidth()) { hot ->
                Row(Modifier.fillMaxWidth().background(if (hot) Be.blue else Color.Transparent)
                  .heightIn(min = 44.dp).padding(horizontal = 9.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  BeIcon(entry.picture, Modifier.size(23.dp))
                  Text(entry.label, Modifier.weight(1f), color = if (hot) Color.White else Be.ink, style = Be.label)
                }
              }
            }
          }
        }
        if (row.size < n) Spacer(Modifier.weight((n - row.size).toFloat()))
      }
    }
  }
}

@Composable
internal fun BeDeskbar(
  entries: List<DeskItem>, modifier: Modifier = Modifier, toggle: (() -> Unit)? = null, expanded: Boolean = true,
) {
  val clock = clock()
  val label = stringResource(R.string.app_name)
  val menu = stringResource(R.string.menu)
  Column(modifier.shadow(3.dp).background(Be.grey).beEdge(outline = true).padding(2.dp)) {
    BeDrop(entries, Modifier.fillMaxWidth()) { active, open ->
      DeskButton31(menu, open, Modifier.fillMaxWidth(), active = active) { on ->
        Row(Modifier.fillMaxWidth().beEdge(on).heightIn(min = 42.dp).padding(horizontal = 7.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          BeIcon("logo", Modifier.size(32.dp))
          Text(clock, Modifier.weight(1f), style = Be.small, color = Be.ink, maxLines = 1,
            textAlign = TextAlign.End, overflow = TextOverflow.Ellipsis)
          BeArrow()
        }
      }
    }
    if (toggle != null) DeskButton31("", toggle, Modifier.fillMaxWidth()) { on ->
      Row(Modifier.fillMaxWidth().background(if (on) Be.blue else Be.grey).beEdge(on)
        .heightIn(min = 41.dp).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BeIcon("tracker", Modifier.size(23.dp))
        Text(label, Modifier.weight(1f), style = Be.label, color = if (on) Color.White else Be.ink,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        BeArrow(if (expanded) 0f else -90f, if (on) Color.White else Be.ink)
      }
    }
  }
}

@Composable
private fun Scrollbar(scroll: ScrollState) {
  val face = Be.grey
  val ink = Be.ink
  val scope = rememberCoroutineScope()
  fun page(direction: Int) {
    scope.launch { scroll.scrollTo(scroll.value + direction * scroll.viewportSize * 4 / 5) }
  }
  @Composable fun arrow(up: Boolean) {
    val enabled = if (up) scroll.canScrollBackward else scroll.canScrollForward
    DeskButton31(stringResource(if (up) R.string.player_previous else R.string.player_next),
      { page(if (up) -1 else 1) }, Modifier.size(22.dp, 32.dp), enabled = enabled) { on ->
      Box(Modifier.fillMaxSize().beEdge(on), contentAlignment = Alignment.Center) {
        BeArrow(if (up) 180f else 0f, ink.copy(if (enabled) 1f else .34f))
      }
    }
  }
  Column(Modifier.width(22.dp).fillMaxHeight().background(face)) {
    arrow(true)
    Spacer(Modifier.weight(1f).fillMaxWidth().beEdge(sunken = true).padding(1.dp).pointerInput(scroll) {
      detectTapGestures { point ->
        val total = scroll.maxValue.toFloat() + scroll.viewportSize
        val center = (scroll.value + scroll.viewportSize / 2f) / total.coerceAtLeast(1f)
        page(if (point.y < center * size.height) -1 else 1)
      }
    }.pointerInput(scroll) {
      detectDragGestures { change, distance ->
        change.consume()
        val total = scroll.maxValue.toFloat() + scroll.viewportSize
        scroll.dispatchRawDelta(distance.y * total / size.height.coerceAtLeast(1))
      }
    }.drawWithCache {
      val p = 1.dp.toPx()
      onDrawBehind {
        val total = scroll.maxValue.toFloat() + scroll.viewportSize
        val thumb = (size.height * scroll.viewportSize / total.coerceAtLeast(1f))
          .coerceAtLeast(16 * p).coerceAtMost(size.height)
        val top = (size.height - thumb) * scroll.value / scroll.maxValue.coerceAtLeast(1)
        drawRect(Color.Black.copy(.18f))
        drawRect(face, Offset(0f, top), Size(size.width, thumb))
        drawLine(Color.White.copy(.65f), Offset(0f, top + p), Offset(size.width, top + p), p)
        drawLine(Color.Black.copy(.55f), Offset(0f, top + thumb - p), Offset(size.width, top + thumb - p), p)
        if (thumb > 14 * p) for (i in -1..1) {
          val y = top + thumb / 2 + i * 3 * p
          drawLine(Color.Black.copy(.46f), Offset(5 * p, y), Offset(size.width - 5 * p, y), p)
          drawLine(Color.White.copy(.7f), Offset(5 * p, y + p), Offset(size.width - 5 * p, y + p), p)
        }
      }
    })
    arrow(false)
  }
}

@Composable
private fun Status(stage: Stage31, count: Int, stats: HomeStats, refreshing: Boolean) {
  val disk = stats.storage
  Row(Modifier.fillMaxWidth().beEdge().heightIn(min = 34.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(pluralStringResource(R.plurals.items_count, count, count), Modifier.padding(start = 7.dp),
      style = Be.small, color = Be.ink, maxLines = 1)
    if (disk.totalBytes > 0) {
      val used = disk.usedPercent.coerceIn(0, 100) / 100f
      Box(Modifier.weight(1f).height(11.dp).background(Be.paper).beEdge(sunken = true).padding(2.dp)) {
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(used).background(if (used >= .94f) Color(0xffcc3322) else Be.blue))
      }
    } else Spacer(Modifier.weight(1f))
    Text(if (refreshing) stage.desk.refresh.label else stage.desk.storage.note, Modifier.weight(1.7f),
      style = Be.small, color = Be.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val color = Be.ink
    DeskButton31(stringResource(if (stage.full) R.string.restore else R.string.preview_expand),
      stage.maximize, Modifier.size(33.dp)) { on ->
      Canvas(Modifier.fillMaxSize().beEdge(on).padding(6.dp)) {
        for (i in 1..3) {
          val d = size.width * i / 4
          drawLine(color, Offset(size.width - d, size.height), Offset(size.width, size.height - d), 1.dp.toPx())
        }
      }
    }
  }
}

@Composable
private fun Tracker(
  stage: Stage31, stats: HomeStats, access: Boolean, refreshing: Boolean, tools: List<DeskItem>,
  short: Boolean, drives: @Composable () -> Unit, modifier: Modifier,
) {
  val scroll = rememberScrollState()
  val desk = stage.desk
  val entries = if (stage.top) stage.places + desk.prefs else stage.places
  val recent = if (stage.top) desk.recent else emptyList()
  val options = listOfNotNull(stage.back, stage.next) + stage.sections + stage.windows
  val menu = listOf(desk.storage, desk.search, desk.refresh, desk.customize, desk.prefs)
  LaunchedEffect(stage.group) { scroll.scrollTo(0) }
  Column(modifier) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
      BeTab(stage.close, Modifier.weight(1f, false), stage.maximize, stage.full, stage.minimize) {
        Text(stage.current.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      }
      if (stage.full || short) {
        Spacer(Modifier.weight(.1f))
        BeDeskbar(tools, Modifier.width(125.dp))
      }
    }
    Column(Modifier.fillMaxWidth().weight(1f).shadow(3.dp).background(Be.grey)
      .beEdge(outline = true).padding(4.dp)) {
      Row(Modifier.fillMaxWidth().beEdge().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BeChoice(stringResource(R.string.properties_type_file), menu)
        BeChoice(stringResource(R.string.luna_view), stage.views, stage.views[if (stage.grid) 0 else 1])
        BeChoice(stringResource(R.string.luna_folders), options, stage.current)
        if (stage.windows.isNotEmpty()) BeChoice(stringResource(R.string.tabs), stage.windows)
        BeDrop(stage.sections) { active, toggle ->
          DeskButton31(stringResource(R.string.luna_address), toggle, Modifier.size(42.dp, 40.dp), active = active) { down ->
            Box(Modifier.size(35.dp, 31.dp).beEdge(down), contentAlignment = Alignment.Center) {
              BeIcon(stage.current.picture, Modifier.size(24.dp))
            }
          }
        }
      }
      Row(Modifier.weight(1f).fillMaxWidth().background(Be.paper).beEdge(sunken = true).padding(1.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(horizontal = 3.dp, vertical = 6.dp)) {
          BeItems(entries, !stage.grid, commands = desk.commands)
          if (access && (stage.top || stage.group == R.string.glass_device)) drives()
          if (recent.isNotEmpty()) {
            Text(stringResource(R.string.recent_opened), Modifier.fillMaxWidth().background(Be.grey)
              .beEdge().padding(horizontal = 8.dp, vertical = 5.dp).semantics { heading() }, style = Be.label, color = Be.ink)
            BeItems(recent, list = true, commands = desk.commands)
          }
        }
        if (scroll.maxValue > 0) Scrollbar(scroll)
      }
      if (!short) Status(stage, entries.size + recent.size, stats, refreshing)
    }
  }
}

@Composable
internal fun BeDesktop(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val commands = LocalPalette.current
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val stage = stage31(true, space)
    val tools = listOf(stage.home, space.search, space.prefs, space.customize, space.refresh,
      DeskItem(stringResource(R.string.home_actions), "apps", run = commands)) + stage.sections.drop(1) + stage.windows
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    CompositionLocalProvider(LocalContentColor provides Be.ink) {
      BoxWithConstraints(modifier.fillMaxSize().background(Be.sky).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val short = maxHeight < 425.dp || maxHeight < 355.dp * scale
        val full = stage.full || short
        val margin = if (full) 0.dp else if (maxWidth >= 630.dp) 23.dp else 9.dp
        val width = (125.dp * scale).coerceAtMost(maxWidth * .5f)
        val limit = ((maxWidth - width) / (90.dp * scale)).toInt().coerceIn(1, 4)
        Column(Modifier.fillMaxSize()) {
          if (!stage.opened || !full) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            val icons = listOfNotNull(space.storage, space.search, space.find(HomeCategory.Trash), space.prefs)
            Box(Modifier.weight(1f).widthIn(max = 428.dp)) {
              BeItems(icons.take(limit), desktop = true, commands = space.commands)
            }
            BeDeskbar(tools, Modifier.width(width), if (stage.opened) stage.minimize else stage.current.run, stage.opened)
          }
          if (stage.opened) Tracker(stage, stats, access, refreshing, tools, short, drives,
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = margin, vertical = margin))
          else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) {
            BeItems(stage.sections + space.pins + space.customize, desktop = true, commands = space.commands)
          }
        }
        Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(10.dp))
      }
    }
  })
}
