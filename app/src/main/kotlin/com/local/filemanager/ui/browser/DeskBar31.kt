package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.theme.LocalConsole

@Composable
private fun Modifier.strip(ubuntu: Boolean) = if (ubuntu) background(Ambiance.chrome)
  else background(Shell98.face).bevel98(thin = true, dark = Shell98.dark)

@Composable
internal fun DeskBar31(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val ubuntu = LocalConsole.current == Style.Unity
  val active = selecting || searching
  var folded by rememberSaveable(ubuntu) { mutableStateOf(false) }
  val tabs = LocalTabs.current
  val close = if (tabs != null && tabs.entries.any { it.tab == tabs.active }) ({ tabs.close() }) else null
  val switch = if (tabs == null) null else ({ tabs.visible = true })
  val top = if (ubuntu) Color(0xff33322f) else Shell98.face
  val ink = if (ubuntu) Ambiance.ink else Shell98.ink
  val frame = if (ubuntu) Modifier else Modifier.bevel98(dark = Shell98.dark).padding(3.dp)
  CompositionLocalProvider(LocalContentColor provides ink) {
    Column(Modifier.fillMaxWidth().background(top).statusBarsPadding().then(frame)) {
      if (!active) {
        DeskCaption31(ubuntu, folder, "folder", close, minimize = switch, zoom = { folded = !folded },
          full = folded, titleClick = { folded = !folded })
        if (!folded) path()
      }
      if (!folded || active) Row(Modifier.fillMaxWidth().strip(ubuntu).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (active) {
          navigationIcon()
          val shape = RoundedCornerShape(6.dp)
          val entry = when {
            !searching -> Modifier
            ubuntu -> Modifier.background(Ambiance.surface, shape).border(1.dp, Ambiance.accent, shape)
            else -> Modifier.background(Shell98.paper).bevel98(true, dark = Shell98.dark)
          }
          Box(Modifier.weight(1f).then(entry).heightIn(min = 36.dp).padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.CenterStart) { title() }
        } else finder()
        actions()
      }
    }
  }
}

@Composable
internal fun DeskToolbar31(
  back: () -> Unit, next: (() -> Unit)?, grid: Boolean, covers: Boolean, search: () -> Unit, view: (Boolean, Boolean) -> Unit,
) {
  val ubuntu = LocalConsole.current == Style.Unity
  BoxWithConstraints(Modifier.fillMaxWidth().strip(ubuntu)) {
    val labels = !ubuntu && maxWidth >= 500.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
      @Composable fun button(id: Int, icon: String, enabled: Boolean = true, active: Boolean = false, click: () -> Unit) {
        DeskKey31(ubuntu, stringResource(id), icon, click, enabled = enabled, active = active, caption = labels,
          size = if (ubuntu) 18.dp else 21.dp)
      }
      button(R.string.folder_previous, "back", click = back)
      button(R.string.folder_next, "forward", enabled = next != null) { next?.invoke() }
      Spacer(Modifier.size(1.dp, 23.dp).background(if (ubuntu) Ambiance.edge else Color.Gray))
      button(R.string.grid_view, "grid", active = grid) { view(true, false) }
      button(R.string.list_view, "list", active = !grid && !covers) { view(false, false) }
      button(R.string.sync_preview, "preview", active = !grid && covers) { view(false, true) }
      Spacer(Modifier.size(1.dp, 23.dp).background(if (ubuntu) Ambiance.edge else Color.Gray))
      button(R.string.search, if (ubuntu) "search" else "find", click = search)
    }
  }
}

@Composable
internal fun DeskPath31(state: BrowserUiState, modifier: Modifier, home: () -> Unit, open: (String) -> Unit) {
  val ubuntu = LocalConsole.current == Style.Unity
  val scroll = rememberScrollState()
  val root = Environment.getExternalStorageDirectory().path
  val links = listOf(
    DeskItem(stringResource(R.string.home), "home", run = home),
    DeskItem(stringResource(R.string.internal_storage), "drive", root) { open(root) },
  ) + state.segments.map { segment -> DeskItem(segment.name, "folder", segment.path) { open(segment.path) } }
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val shape = RoundedCornerShape(5.dp)
  val frame = if (ubuntu) Modifier.clip(shape).background(Ambiance.paper).border(1.dp, Ambiance.edge, shape)
    else Modifier.background(Shell98.paper).bevel98(true, dark = Shell98.dark)
  Row(modifier.padding(horizontal = 2.dp, vertical = 3.dp).then(frame).padding(2.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      for ((index, item) in links.withIndex()) {
        val active = state.path == item.note
        if (!ubuntu && index >= 2) Text("\\", color = Shell98.ink, style = Shell98.label)
        if (ubuntu && index > 0) Spacer(Modifier.size(.7.dp, 34.dp).background(Ambiance.edge))
        val selected = when {
          !active || !ubuntu -> Color.Transparent
          Ambiance.dark -> Color(0xff151513)
          else -> Color(0xffd0ccc7)
        }
        val destination = if (item.note.isEmpty()) Modifier else Modifier.siblings(item.note, open)
        val command = if (active) Modifier.semantics { this.selected = true }
          else Modifier.clickable(role = Role.Button, onClick = item.run)
        Row(Modifier.background(selected).then(command).then(destination).heightIn(min = 36.dp)
          .padding(horizontal = if (ubuntu || index == 0) 8.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
          if (index == 0) {
            val icon = Modifier.size(21.dp).semantics { contentDescription = item.label }
            if (ubuntu) UnityIcon("home", icon) else Win98Icon("computer", icon)
          } else Text(item.label, color = if (ubuntu) Ambiance.ink else Shell98.ink,
            style = if (ubuntu) Ambiance.label else Shell98.label, maxLines = 1)
        }
      }
    }
    if (!ubuntu) DeskMenu31(false, links) { on, toggle ->
      DeskButton31(stringResource(R.string.luna_address), toggle, Modifier.size(34.dp), active = on) { Drop98(it) }
    }
  }
}

@Composable
internal fun DeskHead31(state: BrowserUiState, columns: AeroColumns, enabled: Boolean, change: (SortOption) -> Unit) {
  val ubuntu = LocalConsole.current == Style.Unity
  val color = if (ubuntu) Ambiance.ink else Shell98.ink
  Row(Modifier.fillMaxWidth().strip(ubuntu)) {
    @Composable fun field(label: Int, first: SortOption, other: SortOption, modifier: Modifier) {
      val active = !state.added && (state.sort == first || state.sort == other)
      val description = stringResource(sortLabelRes(state.sort))
      val bevel = if (ubuntu) Modifier.border(.5.dp, Ambiance.edge)
        else Modifier.bevel98(active, dark = Shell98.dark)
      Row(modifier.then(bevel).heightIn(min = 37.dp).semantics { heading(); if (active) stateDescription = description }
        .clickable(enabled, role = Role.Button) { change(if (active && state.sort == first) other else first) }
        .padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = if (ubuntu) Ambiance.small else Shell98.small,
          color = color, textAlign = if (label == R.string.properties_size) TextAlign.End else TextAlign.Start,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) {
          val ascending = state.sort == SortOption.NameAsc || state.sort == SortOption.DateOldest || state.sort == SortOption.SizeSmallest
          Canvas(Modifier.padding(start = 4.dp).size(9.dp, 6.dp).rotate(if (ascending) 180f else 0f)) {
            drawPath(Path().apply {
              moveTo(0f, 0f)
              lineTo(size.width, 0f)
              lineTo(size.width / 2f, size.height)
              close()
            }, if (ubuntu) Ambiance.accent else color)
          }
        }
      }
    }
    field(R.string.batch_name, SortOption.NameAsc, SortOption.NameDesc, Modifier.weight(1f))
    if (columns.date > 0.dp) field(R.string.properties_modified, SortOption.DateNewest, SortOption.DateOldest,
      Modifier.width(columns.date))
    if (columns.size > 0.dp) field(R.string.properties_size, SortOption.SizeLargest, SortOption.SizeSmallest,
      Modifier.width(columns.size))
  }
}

@Composable
internal fun Modifier.deskSurface31(grid: Boolean, striped: Boolean, selected: Boolean): Modifier {
  val area = if (grid) padding(3.dp) else this
  return if (LocalConsole.current == Style.Unity) {
    val row = if (grid) area.clip(RoundedCornerShape(4.dp)) else area
    when {
      selected -> row.background(Ambiance.selection)
      striped && !grid -> row.background(if (Ambiance.dark) Color(0xff2b2926) else Color(0xfff6f5f4))
      else -> row.background(Ambiance.surface)
    }
  } else if (selected) area.background(Shell98.active) else area.background(Shell98.paper)
}

@Composable
internal fun DeskDock31(content: @Composable RowScope.() -> Unit) {
  val ubuntu = LocalConsole.current == Style.Unity
  val surface = if (ubuntu) Modifier.background(Ambiance.panel)
    else Modifier.background(Shell98.face).bevel98(thin = true, dark = Shell98.dark)
  CompositionLocalProvider(LocalContentColor provides if (ubuntu) Ambiance.light else Shell98.ink) {
    Row(surface.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 5.dp),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content)
  }
}
