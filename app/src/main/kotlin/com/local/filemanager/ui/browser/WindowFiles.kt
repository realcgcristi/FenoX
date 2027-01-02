package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.transfer.Progress
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.IosIcon
import com.local.filemanager.ui.theme.*

private val Style?.desktop31 get() = this == Style.Win98 || this == Style.Unity
internal val Style?.windowed get() = this?.custom == true || desktop31 || this == Style.Beos || this == Style.S60 || this == Style.Mobile65 || this == Style.Next || this == Style.Luna || this == Style.Ios6 || this == Style.Win11 || this == Style.Platinum

@Composable
private fun WindowTitle(folder: String, folded: Boolean, toggle: () -> Unit) {
  val tabs = LocalTabs.current
  val close = if (tabs != null && tabs.entries.any { it.tab == tabs.active }) ({ tabs.close() }) else null
  when (LocalConsole.current) {
    Style.Platinum -> PlatinumTitle(folder, Modifier.platinumEdge(outline = false), close = close,
      maximize = if (tabs == null) null else ({ tabs.visible = true }), shade = toggle, shaded = folded)
    Style.Win11 -> Row(Modifier.fillMaxWidth().background(WinPaint.mica).padding(start = 7.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.weight(1f).padding(top = 5.dp).background(WinPaint.chrome, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
        .clickable(role = Role.Tab, onClick = if (tabs != null) ({ tabs.visible = true }) else toggle)
        .heightIn(min = 36.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Win11Icon("folder", Modifier.size(20.dp))
        Text(folder, Modifier.padding(start = 8.dp).weight(1f).semantics { heading() }, style = WinPaint.label, color = WinPaint.ink,
          maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      }
      if (tabs != null) {
        WinKey(DeskItem(stringResource(R.string.new_tab), "newtab") { tabs.new() })
        WinKey(DeskItem(stringResource(R.string.tabs), "tabs") { tabs.visible = true })
      }
      WinKey(DeskItem(stringResource(if (folded) R.string.preview_expand else R.string.preview_collapse),
        if (folded) "restore" else "maximize", run = toggle), size = 14.dp)
      if (close != null) WinKey(DeskItem(stringResource(R.string.properties_close), "close", run = close), size = 14.dp)
    }
    Style.Luna -> Row(Modifier.fillMaxWidth().background(LunaPaint.title).padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically) {
      LunaIcon("folder", 23.dp)
      LunaLabel(folder, Modifier.weight(1f).clickable(onClick = toggle).padding(6.dp).semantics { heading() },
        LunaPaint.caption, Color.White)
      if (tabs != null) LunaKey(R.string.tabs, { tabs.visible = true }, Modifier.width(38.dp)) { LunaIcon("tabs", 22.dp) }
      LunaFrameButton(if (folded) 2 else 1, toggle)
      if (close != null) LunaFrameButton(3, close)
    }
    else -> Row(Modifier.fillMaxWidth().background(iosBlue).heightIn(min = 44.dp).padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically) {
      if (tabs != null) IosKey(R.string.tabs, { tabs.visible = true }, false, true, "tabs", 41.dp)
      Text(folder, Modifier.weight(1f).clickable(onClick = toggle).padding(vertical = 8.dp, horizontal = 5.dp).semantics { heading() },
        style = classicTitle(Style.Ios6), fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      IosKey(if (folded) R.string.preview_expand else R.string.preview_collapse, toggle,
        false, true, if (folded) "down" else "up", 41.dp)
    }
  }
}

@Composable
private fun Modifier.windowBar(style: Style?) = when (style) {
  Style.Luna -> background(LunaPaint.chrome).lunaRule()
  Style.Platinum -> background(PlatinumPaint.metal).platinumEdge(outline = false)
  Style.Win11 -> background(WinPaint.chrome)
  else -> classicBar(Style.Ios6, false, AquaNight)
}

@Composable
internal fun WindowBar(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val style = LocalConsole.current
  if (style != null && style.custom) return StudioBar(style, selecting, searching, path, title, navigationIcon, actions)
  if (style == Style.Mobile65) return Mobile65Bar(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (style == Style.S60) return S60Bar(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (style == Style.Next) return StepBar(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (style == Style.Beos) return BeBar(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  if (style.desktop31) return DeskBar31(selecting, searching, path, folder, finder, title, navigationIcon, actions)
  val active = selecting || searching
  var folded by rememberSaveable(style) { mutableStateOf(false) }
  val top = when (style) {
    Style.Luna -> Color(0xff1958cb)
    Style.Ios6 -> Color(0xff344969)
    Style.Platinum -> PlatinumPaint.metal
    else -> WinPaint.chrome
  }
  Column(Modifier.fillMaxWidth().background(top).statusBarsPadding()) {
    if (!active) {
      WindowTitle(folder, folded) { folded = !folded }
      if (!folded) path()
    }
    if (active || !folded) Row(Modifier.fillMaxWidth().windowBar(style).padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically) {
      if (active) {
        navigationIcon()
        val shape = when (style) {
          Style.Ios6 -> CircleShape
          Style.Win11 -> RoundedCornerShape(5.dp)
          else -> RectangleShape
        }
        val colors = MaterialTheme.colorScheme
        val field = if (!searching) Modifier else Modifier.background(colors.surface, shape)
          .border(1.dp, colors.primary.copy(.64f), shape).heightIn(min = 36.dp).padding(horizontal = 10.dp, vertical = 4.dp)
        Box(Modifier.weight(1f).then(field), contentAlignment = Alignment.CenterStart) { title() }
      } else finder()
      actions()
    }
  }
}

@Composable
internal fun WindowDock(content: @Composable RowScope.() -> Unit) {
  val style = LocalConsole.current
  if (style != null && style.custom) return StudioDock(style, content)
  if (style == Style.Beos) return BeDock(content)
  if (style.desktop31) return DeskDock31(content)
  val fill = when (style) {
    Style.Mobile65 -> Modifier.mobile65Rule(false)
    Style.S60 -> Modifier.s60Rule(false)
    Style.Next -> Modifier.alloy()
    Style.Luna -> Modifier.background(LunaPaint.bar)
    Style.Ios6 -> Modifier.background(iosBlack)
    Style.Platinum -> Modifier.background(PlatinumPaint.metal).platinumEdge()
    else -> Modifier.background(WinPaint.mica)
  }
  val ink = if (style == Style.Luna || style == Style.Ios6 || style == Style.S60) Color.White else MaterialTheme.colorScheme.onSurface
  CompositionLocalProvider(LocalContentColor provides ink) {
    Row(fill.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content)
  }
}

private val pointer = GenericShape { size, direction ->
  val point = size.width * .19f
  val w = size.width
  val h = size.height
  val rtl = direction == LayoutDirection.Rtl
  fun x(value: Float) = if (rtl) w - value else value
  moveTo(x(0f), h * .5f)
  lineTo(x(point), 0f)
  lineTo(x(w), 0f)
  lineTo(x(w), h)
  lineTo(x(point), h)
  close()
}

@Composable
private fun IosKey(label: Int, click: () -> Unit, selected: Boolean, enabled: Boolean, name: String, width: Dp = 44.dp) {
  val description = stringResource(label)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val button = if (name == "back") pointer else RoundedCornerShape(5.dp)
  val glyph = when (name) {
    "back", "forward", "up", "down" -> Icons.Filled.ArrowDropDown
    "search" -> Icons.Filled.Search
    "list" -> Icons.AutoMirrored.Filled.List
    "grid" -> Icons.Filled.GridView
    "tabs" -> Icons.Filled.FilterNone
    else -> Icons.Filled.ViewCarousel
  }
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
  val angle = when (name) {
    "back" -> direction * 90f
    "forward" -> -direction * 90f
    "up" -> 180f
    else -> 0f
  }
  Box(Modifier.width(width).heightIn(min = 44.dp).clickable(source, null, enabled = enabled, role = Role.Button, onClick = click)
    .semantics { contentDescription = description; if (selected) this.selected = true }.alpha(if (enabled) 1f else .42f),
    contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 1.dp).height(32.dp).shadow(1.dp, button)
      .background(face(Style.Ios6, false, down || selected, false)).border(1.dp, Color(0xff39516e), button),
      contentAlignment = Alignment.Center) {
      Icon(glyph, null, Modifier.size(if (glyph == Icons.Filled.ArrowDropDown) 30.dp else 21.dp).rotate(angle), tint = Color.White)
    }
  }
}

@Composable
internal fun WindowToolbar(
  back: () -> Unit, next: (() -> Unit)?, grid: Boolean, covers: Boolean, search: () -> Unit, view: (Boolean, Boolean) -> Unit,
) {
  val style = LocalConsole.current
  if (style == Style.Next) return StepToolbar(back, next, grid, covers, search, view)
  if (style == Style.Beos) return BeToolbar(back, next, grid, covers, search, view)
  if (style.desktop31) return DeskToolbar31(back, next, grid, covers, search, view)
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 180f
  BoxWithConstraints(Modifier.fillMaxWidth().windowBar(style)) {
    val wide = maxWidth > 455.dp
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 5.dp, vertical = 1.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
      @Composable
      fun key(label: Int, art: String, enabled: Boolean = true, active: Boolean = false, click: () -> Unit) {
        val item = DeskItem(stringResource(label), art, run = click)
        when (style) {
          Style.Win11 -> WinKey(item, enabled = enabled, active = active, text = wide && art == "search")
          Style.Platinum -> {
            if (art == "back" || art == "forward") {
              val source = remember { MutableInteractionSource() }
              val pressed by source.collectIsPressedAsState()
              Box(Modifier.width(42.dp).height(38.dp).background(PlatinumPaint.tray).platinumEdge(!pressed, false)
                .clickable(source, null, enabled = enabled, role = Role.Button, onClick = click),
                contentAlignment = Alignment.Center) {
                val angle = direction + if (art == "back") 90f else -90f
                Icon(Icons.Filled.ArrowDropDown, item.label, Modifier.size(35.dp).rotate(angle),
                  tint = PlatinumPaint.ink.copy(if (enabled) 1f else .32f))
              }
            } else PlatinumKey(item, Modifier.width(42.dp).height(38.dp), active)
          }
          Style.Luna -> LunaKey(label, click, if (wide) Modifier.widthIn(min = 44.dp) else Modifier.width(42.dp), enabled, active) {
            when (art) {
              "back" -> LunaArrow(direction)
              "forward" -> LunaArrow(180f + direction, enabled = enabled)
              "preview" -> LunaIcon("pictures", 23.dp)
              else -> LunaIcon(art, 23.dp)
            }
            if (wide && (art == "back" || art == "search")) LunaLabel(item.label,
              Modifier.widthIn(max = 115.dp).padding(start = 5.dp))
          }
          else -> IosKey(label, click, active, enabled, art)
        }
      }
      key(R.string.folder_previous, "back", click = back)
      key(R.string.folder_next, "forward", enabled = next != null) { next?.invoke() }
      if (style == Style.Win11) WinLine(true)
      key(R.string.grid_view, "grid", active = grid) { view(true, false) }
      key(R.string.list_view, "list", active = !grid && !covers) { view(false, false) }
      key(R.string.sync_preview, "preview", active = !grid && covers) { view(false, true) }
      if (style == Style.Win11) WinLine(true)
      key(R.string.search, "search", click = search)
    }
  }
}
@Composable
internal fun WindowIcon(name: String, edge: Dp) {
  when (LocalConsole.current) {
    Style.Luna -> LunaIcon(name, edge)
    Style.Ios6 -> IosIcon(name, Modifier.size(edge))
    Style.Win98 -> com.local.filemanager.ui.home.Win98Icon(name, Modifier.size(edge))
    Style.Unity -> com.local.filemanager.ui.home.UnityIcon(name, Modifier.size(edge))
    Style.Platinum -> PlatinumIcon(name, Modifier.size(edge))
    Style.Win11 -> Win11Icon(name, Modifier.size(edge))
    else -> AquaIcon(name, Modifier.size(edge))
  }
}

@Composable
internal fun WindowPath(state: BrowserUiState, modifier: Modifier, home: () -> Unit, open: (String) -> Unit) {
  val style = LocalConsole.current
  if (style == Style.Next) return StepPath(state, modifier, home, open)
  if (style == Style.Beos) return BePath(state, modifier, home, open)
  if (style.desktop31) return DeskPath31(state, modifier, home, open)
  val scroll = rememberScrollState()
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
  val colors = MaterialTheme.colorScheme
  val screen = when (style) {
    Style.Luna -> Modifier.background(LunaPaint.paper).border(1.dp, Color(0xff7f9db9))
    Style.Platinum -> Modifier.background(PlatinumPaint.surface).platinumEdge(false)
    Style.Win11 -> Modifier.background(WinPaint.surface, RoundedCornerShape(6.dp))
      .border(1.dp, WinPaint.edge, RoundedCornerShape(6.dp))
    else -> Modifier.background(colors.surface, CircleShape).border(1.dp, colors.outline.copy(.7f), CircleShape).clip(CircleShape)
  }
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(modifier.padding(horizontal = 3.dp).then(screen).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
    val label = stringResource(R.string.home)
    Box(Modifier.size(42.dp, 38.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = home),
      contentAlignment = Alignment.Center) {
      WindowIcon(if (style == Style.Ios6) "drive" else "home", 21.dp)
    }
    @Composable
    fun part(name: String, path: String, folder: Boolean) {
      when (style) {
        Style.Luna -> if (folder) Text("\\", color = LunaPaint.quiet, style = LunaPaint.body)
        Style.Win11 -> Win11Icon("next", Modifier.size(14.dp).graphicsLayer { scaleX = direction })
        else -> Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp).rotate(-90f * direction), tint = colors.onSurfaceVariant)
      }
      val link = if (state.path == path) Modifier.semantics { selected = true } else Modifier.clickable(role = Role.Button) { open(path) }
      Row(link.siblings(path, open).heightIn(min = 38.dp).padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (style == Style.Platinum && folder) PlatinumIcon("folder", Modifier.size(18.dp))
        val font = when (style) {
          Style.Luna -> LunaPaint.body
          Style.Win11 -> WinPaint.label
          Style.Platinum -> PlatinumPaint.label
          else -> MaterialTheme.typography.labelLarge
        }
        Text(name, style = font, color = colors.onSurface, maxLines = 1)
      }
    }
    part(stringResource(R.string.internal_storage), Environment.getExternalStorageDirectory().path, false)
    for (segment in state.segments) part(segment.name, segment.path, true)
    Spacer(Modifier.width(6.dp))
  }
}

@Composable
internal fun WindowHead(state: BrowserUiState, columns: AeroColumns, enabled: Boolean, change: (SortOption) -> Unit) {
  val style = LocalConsole.current
  if (style == Style.Beos) return BeHead(state, columns, enabled, change)
  if (style.desktop31) return DeskHead31(state, columns, enabled, change)
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    @Composable
    fun field(label: Int, first: SortOption, other: SortOption, modifier: Modifier) {
      val active = !state.added && (state.sort == first || state.sort == other)
      val description = stringResource(sortLabelRes(state.sort))
      val head = when (style) {
        Style.Platinum -> Modifier.background(if (active) PlatinumPaint.tray else PlatinumPaint.metal).platinumEdge(!active, false)
        Style.Win11 -> Modifier.background(if (active) WinPaint.blue.copy(.07f) else WinPaint.surface)
        Style.Luna -> Modifier.background(if (active) LunaPaint.chrome else LunaPaint.paper).lunaRule()
        else -> Modifier.background(if (active) iosBlue else iosBlack)
      }
      val font = when (style) {
        Style.Luna -> LunaPaint.small
        Style.Platinum -> PlatinumPaint.label
        Style.Win11 -> WinPaint.small
        else -> MaterialTheme.typography.labelMedium
      }
      val color = when {
        style == Style.Ios6 -> Color.White
        style == Style.Win11 && active -> WinPaint.blue
        else -> colors.onSurface
      }
      Row(modifier.then(head).heightIn(min = 36.dp).semantics {
        heading()
        if (active) stateDescription = description
      }.clickable(enabled, role = Role.Button) { change(if (active && state.sort == first) other else first) }
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = font, color = color,
          textAlign = if (label == R.string.properties_size) TextAlign.End else TextAlign.Start,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) {
          val ascending = state.sort == SortOption.NameAsc || state.sort == SortOption.SizeSmallest || state.sort == SortOption.DateOldest
          Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(17.dp).rotate(if (ascending) 180f else 0f), tint = color)
        }
      }
    }
    field(R.string.batch_name, SortOption.NameAsc, SortOption.NameDesc, Modifier.weight(1f))
    if (columns.date > 0.dp) {
      VerticalDivider(Modifier.height(24.dp), color = colors.onSurface.copy(.17f))
      field(R.string.properties_modified, SortOption.DateNewest, SortOption.DateOldest, Modifier.width(columns.date))
    }
    if (columns.size > 0.dp) {
      VerticalDivider(Modifier.height(24.dp), color = colors.onSurface.copy(.17f))
      field(R.string.properties_size, SortOption.SizeLargest, SortOption.SizeSmallest, Modifier.width(columns.size))
    }
  }
  HorizontalDivider(color = colors.onSurface.copy(.18f))
}

@Composable
internal fun Modifier.windowSurface(grid: Boolean, striped: Boolean, selected: Boolean): Modifier {
  val style = LocalConsole.current
  if (style == Style.Beos) return beSurface(grid, striped, selected)
  if (style.desktop31) return deskSurface31(grid, striped, selected)
  val panel = if (grid) padding(4.dp) else this
  return when (style) {
    Style.Platinum -> {
      val fill = when {
        selected -> PlatinumPaint.selection
        striped && !grid -> if (PlatinumPaint.dark) Color(0xff2e2e33) else Color(0xffefeff5)
        else -> PlatinumPaint.surface
      }
      panel.background(fill)
    }
    Style.Win11 -> {
      val shape = RoundedCornerShape(4.dp)
      val tile = if (grid) panel else panel.padding(horizontal = 4.dp, vertical = 1.dp)
      if (selected) tile.clip(shape).background(Color(0xff005a9e)).border(1.dp, WinPaint.blue, shape)
      else tile.clip(shape).background(WinPaint.surface)
    }
    Style.Mobile65 -> if (selected) panel.background(mobile65Selection()) else panel.background(MaterialTheme.colorScheme.surface)
    Style.S60 -> if (selected) panel.background(s60Selection()) else panel.background(MaterialTheme.colorScheme.surface)
    Style.Next -> panel.background(if (selected) Color.Black else MaterialTheme.colorScheme.surface)
    Style.Luna -> panel.background(if (selected) LunaPaint.blue else LunaPaint.paper)
    else -> {
      val colors = MaterialTheme.colorScheme
      val row = if (grid) panel.clip(RoundedCornerShape(9.dp)) else panel.drawWithCache {
        val width = .6.dp.toPx().coerceAtLeast(1f)
        onDrawWithContent {
          drawContent()
          drawRect(colors.outline.copy(.5f), Offset(0f, size.height - width), Size(size.width, width))
        }
      }
      if (selected) row.background(classicSelection(Style.Ios6)) else row.background(colors.surface)
    }
  }
}

@Composable
internal fun WindowMeter(progress: Progress, modifier: Modifier) {
  val style = LocalConsole.current
  if (style != Style.Next && style != Style.Luna && style != Style.Win11 && style != Style.Platinum) return FinderMeter(progress, modifier)
  val known = progress.total > 0
  val range = if (known) Modifier.progressSemantics(progress.fraction) else Modifier.progressSemantics()
  val frame = when (style) {
    Style.Next -> Modifier.background(MaterialTheme.colorScheme.surface).stepEdge(true)
    Style.Platinum -> Modifier.background(PlatinumPaint.tray).platinumEdge(false)
    Style.Win11 -> Modifier.background(WinPaint.hover)
    else -> Modifier.background(LunaPaint.paper).border(1.dp, Color(0xff888d98), RoundedCornerShape(3.dp))
  }
  val fill = when (style) {
    Style.Next -> SolidColor(MaterialTheme.colorScheme.onSurface)
    Style.Platinum -> SolidColor(PlatinumPaint.selection)
    Style.Win11 -> SolidColor(if (WinPaint.dark) Color(0xff60dba2) else Color(0xff06a64e))
    else -> Brush.verticalGradient(listOf(Color(0xff9aef73), Color(0xff34c424), Color(0xff1aab09), Color(0xff77e449)))
  }
  val pad = when (style) {
    Style.Win11 -> 0.dp
    else -> 2.dp
  }
  Canvas(modifier.fillMaxWidth().then(range).then(frame).padding(pad)) {
    val width = if (known) size.width * progress.fraction else size.width
    val height = size.height
    val segment = if (style == Style.Luna) 9.dp.toPx() else 0f
    scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
      clipRect(right = width) {
        if (segment == 0f) drawRect(fill) else {
          var x = 0f
          while (x < width) {
            drawRect(fill, Offset(x, 0f), Size(segment - 2.dp.toPx(), height))
            x += segment
          }
        }
        if (!known || style == Style.Platinum) {
          var x = 0f
          while (x < width + height) {
            drawLine(Color.White.copy(if (known) .18f else .45f), Offset(x, 0f), Offset(x - height, height), 3.dp.toPx())
            x += 8.dp.toPx()
          }
        }
      }
    }
  }
}
