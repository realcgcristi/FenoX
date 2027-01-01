package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.ui.home.BeDeskbar
import com.local.filemanager.ui.home.DeskButton31
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.icons.BeIcon
import com.local.filemanager.ui.theme.*

@Composable
private fun windows(): List<DeskItem> {
  val tabs = LocalTabs.current
  val actions = DeskItem(stringResource(R.string.home_actions), "apps", run = LocalPalette.current)
  if (tabs == null) return listOf(actions)
  return listOf(actions,
    DeskItem(stringResource(R.string.tabs), "tabs") { tabs.visible = true },
    DeskItem(stringResource(R.string.new_tab), "newtab") { tabs.new() },
    DeskItem(stringResource(R.string.workspaces), "folders") { tabs.workspaces = true },
    DeskItem(stringResource(R.string.tab_private), "newtab") { tabs.new(secret = true) },
  )
}

@Composable
internal fun BeBar(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val tabs = LocalTabs.current
  val active = selecting || searching
  var full by rememberSaveable { mutableStateOf(false) }
  val close = if (tabs != null && tabs.entries.any { it.tab == tabs.active }) ({ tabs.close() }) else null
  CompositionLocalProvider(LocalContentColor provides Be.ink) {
    Column(Modifier.fillMaxWidth().background(if (active) Be.grey else Be.sky).statusBarsPadding()) {
      if (!active) Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) {
          BeTab(close, zoom = { full = !full }, full = full) {
            Text(folder, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }
        }
        BeDeskbar(windows(), Modifier.width(124.dp))
      }
      if (!full && !active) path()
      if (!full || active) Row(Modifier.fillMaxWidth().background(Be.grey).beEdge().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (active) {
          navigationIcon()
          val field = if (searching) Modifier.background(Be.paper).beEdge(sunken = true, outline = true) else Modifier
          Box(Modifier.weight(1f).then(field).heightIn(min = 40.dp).padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.CenterStart) { title() }
        } else finder()
        actions()
      }
    }
  }
}

@Composable
internal fun BeToolbar(
  back: () -> Unit, next: (() -> Unit)?, grid: Boolean, covers: Boolean, search: () -> Unit,
  view: (Boolean, Boolean) -> Unit,
) {
  val previous = DeskItem(stringResource(R.string.folder_previous), "back", run = back)
  val forward = DeskItem(stringResource(R.string.folder_next), "forward") { next?.invoke() }
  val find = DeskItem(stringResource(R.string.search), "search", run = search)
  val commands = windows()
  val views = listOf(
    DeskItem(stringResource(R.string.grid_view), "grid") { view(true, false) },
    DeskItem(stringResource(R.string.list_view), "list") { view(false, false) },
    DeskItem(stringResource(R.string.sync_preview), "preview") { view(false, true) },
  )
  val current = views[if (grid) 0 else if (covers) 2 else 1]
  BoxWithConstraints(Modifier.fillMaxWidth().background(Be.grey).beEdge(outline = true)) {
    val wide = maxWidth >= 440.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 1.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        BeChoice(stringResource(R.string.properties_type_file), listOf(find, commands.first(), previous) +
          listOfNotNull(forward.takeIf { next != null }))
        BeChoice(stringResource(R.string.luna_view), views, current)
        if (commands.size > 1) BeChoice(stringResource(R.string.tabs), commands.drop(1))
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        @Composable fun button(command: DeskItem, enabled: Boolean = true, selected: Boolean = false) {
          DeskButton31(command.label, command.run, Modifier.size(43.dp, 40.dp), enabled, selected) { down ->
            val fill = if (down) Modifier.background(Be.blue).beEdge(sunken = true) else Modifier.beEdge()
            Box(Modifier.size(39.dp, 32.dp).then(fill), contentAlignment = Alignment.Center) {
              BeIcon(command.picture, Modifier.size(24.dp).alpha(if (enabled) 1f else .38f))
            }
          }
        }
        button(previous)
        button(forward, next != null)
        if (wide) for (choice in views) button(choice, selected = choice === current)
        button(find)
      }
    }
  }
}

@Composable
internal fun BePath(state: BrowserUiState, modifier: Modifier, home: () -> Unit, open: (String) -> Unit) {
  val root = Environment.getExternalStorageDirectory().path
  val places = listOf(
    DeskItem(stringResource(R.string.home), "home", run = home),
    DeskItem(stringResource(R.string.internal_storage), "drive", root) { open(root) },
  ) + state.segments.map { piece -> DeskItem(piece.name, "folder", piece.path) { open(piece.path) } }
  val edge = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(modifier.padding(vertical = 3.dp).background(Be.paper).beEdge(sunken = true, outline = true)
    .padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
    DeskButton31(places.first().label, home, Modifier.size(38.dp, 36.dp)) { down ->
      Box(Modifier.fillMaxSize().background(Be.grey).beEdge(down), contentAlignment = Alignment.Center) {
        BeIcon("home", Modifier.size(25.dp))
      }
    }
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      for (place in places.drop(1)) {
        if (place.note != root) BeArrow(edge, Be.muted)
        val current = place.note == state.path
        val link = if (current) Modifier.semantics { selected = true } else Modifier.clickable(role = Role.Button, onClick = place.run)
        Row(Modifier.then(link).siblings(place.note, open).heightIn(min = 36.dp).padding(horizontal = 6.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (place.note == root && places.size > 2)
            BeIcon(place.picture, Modifier.size(23.dp).semantics { contentDescription = place.label })
          else {
            BeIcon(place.picture, Modifier.size(20.dp))
            Text(place.label, style = Be.label, color = Be.ink, maxLines = 1)
          }
        }
      }
    }
    BeDrop(places, current = places.last()) { active, toggle ->
      DeskButton31(stringResource(R.string.luna_address), toggle, Modifier.size(36.dp), active = active) { down ->
        Box(Modifier.fillMaxSize().background(Be.grey).beEdge(down), contentAlignment = Alignment.Center) { BeArrow() }
      }
    }
  }
}

@Composable
internal fun BeHead(state: BrowserUiState, columns: AeroColumns, enabled: Boolean, change: (SortOption) -> Unit) {
  Row(Modifier.fillMaxWidth().background(Be.grey), verticalAlignment = Alignment.CenterVertically) {
    @Composable fun field(label: Int, first: SortOption, other: SortOption, modifier: Modifier) {
      val active = !state.added && (state.sort == first || state.sort == other)
      val description = stringResource(sortLabelRes(state.sort))
      val face = if (active) lerp(Be.grey, Be.ink, .085f) else Be.grey
      Row(modifier.background(face).beEdge().heightIn(min = 37.dp)
        .semantics { heading(); if (active) stateDescription = description }
        .clickable(enabled, role = Role.Button) { change(if (active && state.sort == first) other else first) }
        .padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label == R.string.batch_name) BeIcon("folder", Modifier.size(20.dp))
        Text(stringResource(label), Modifier.weight(1f), color = Be.ink, style = Be.small,
          textAlign = if (label == R.string.properties_size) TextAlign.End else TextAlign.Start,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) {
          val ascending = state.sort == SortOption.NameAsc || state.sort == SortOption.DateOldest || state.sort == SortOption.SizeSmallest
          BeArrow(if (ascending) 180f else 0f)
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
internal fun Modifier.beSurface(grid: Boolean, striped: Boolean, selected: Boolean): Modifier {
  val row = if (grid) padding(3.dp) else this
  return when {
    selected -> row.background(Be.blue)
    striped && !grid -> row.background(lerp(Be.paper, Be.grey, .16f))
    else -> row.background(Be.paper)
  }
}

@Composable
internal fun BeDock(content: @Composable RowScope.() -> Unit) {
  CompositionLocalProvider(LocalContentColor provides Be.ink) {
    Row(Modifier.fillMaxWidth().background(Be.grey).navigationBarsPadding().beEdge(outline = true)
      .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 1.dp),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content)
  }
}
