package com.local.filemanager.ui.theme

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.ui.home.DeskButton31
import com.local.filemanager.ui.home.DeskItem
import com.local.filemanager.ui.icons.BeIcon

internal object Be {
  val blue = Color(0xff245dad)
  val yellow = Color(0xffffcc00)
  val sky @Composable get() = when {
    MaterialTheme.colorScheme.surface == Color.Black -> Color.Black
    AquaNight -> Color(0xff122954)
    else -> Color(0xff26569c)
  }
  val paper @Composable get() = MaterialTheme.colorScheme.surface
  val grey @Composable get() = MaterialTheme.colorScheme.surfaceContainer
  val ink @Composable get() = MaterialTheme.colorScheme.onSurface
  val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
  val label @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp)
  val small @Composable get() = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp)
  val title @Composable get() = MaterialTheme.typography.labelLarge.copy(
    fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
internal fun beColors(dark: Boolean, black: Boolean): ColorScheme {
  val base = aquaColors(dark, black)
  return remember(base, dark, black) {
    val ink = if (dark) Color(0xfff6f6f6) else Color(0xff101010)
    val quiet = if (dark) Color(0xffcbced2) else Color(0xff42454b)
    val paper = if (black) Color.Black else if (dark) Color(0xff202227) else Color.White
    val accent = if (dark) Color(0xff9fcbff) else Color(0xff134995)
    val panel = if (dark) Color(0xff404349) else Color(0xffd8d8d8)
    val selected = if (dark) Color(0xff214f88) else Color(0xffbbd9ff)
    val edge = if (dark) Color(0xffaaadb2) else Color(0xff686868)
    base.copy(primary = accent, onPrimary = paper, primaryContainer = selected, onPrimaryContainer = ink,
      secondary = accent, onSecondary = paper, secondaryContainer = selected, onSecondaryContainer = ink,
      tertiary = accent, onTertiary = paper, tertiaryContainer = selected, onTertiaryContainer = ink,
      background = paper, surface = paper, onSurface = ink, onBackground = ink, surfaceVariant = panel,
      onSurfaceVariant = quiet, surfaceContainer = panel, surfaceContainerLowest = paper,
      surfaceContainerLow = lerp(paper, panel, .42f), surfaceContainerHigh = panel, surfaceContainerHighest = selected,
      surfaceBright = paper, surfaceDim = panel, outline = edge, outlineVariant = lerp(panel, edge, .56f),
      inverseSurface = ink, inverseOnSurface = paper, inversePrimary = paper)
  }
}

internal fun Modifier.beEdge(sunken: Boolean = false, outline: Boolean = false) = drawWithCache {
  val pixel = 1.dp.roundToPx().toFloat().coerceAtLeast(1f)
  val offset = if (outline) pixel else 0f
  val light = Color.White.copy(.65f)
  val dark = Color.Black.copy(.42f)
  val top = if (sunken) dark else light
  val bottom = if (sunken) light else dark
  onDrawWithContent {
    drawContent()
    val width = size.width - 2 * offset
    val height = size.height - 2 * offset
    if (width > pixel && height > pixel) {
      if (outline) drawRect(Color(0xff191919), Offset(pixel / 2, pixel / 2),
        Size(width + pixel, height + pixel), style = Stroke(pixel))
      drawRect(top, Offset(offset, offset), Size(width, pixel))
      drawRect(top, Offset(offset, offset + pixel), Size(pixel, height - pixel))
      drawRect(bottom, Offset(offset + width - pixel, offset + pixel), Size(pixel, height - pixel))
      drawRect(bottom, Offset(offset, offset + height - pixel), Size(width, pixel))
    }
  }
}

@Composable
internal fun Modifier.beKey(active: Boolean = false): Modifier {
  val face = if (active) Be.blue else Be.grey
  return background(Brush.verticalGradient(listOf(lerp(face, Color.White, .12f), lerp(face, Color.Black, .07f))))
    .beEdge(active, true)
}

@Composable
internal fun Modifier.beBar(title: Boolean) = background(if (title && !AquaNight) Be.yellow else Be.grey).beEdge()

@Composable
internal fun BeMark(checked: Boolean, partial: Boolean = false) {
  val stroke = if (AquaNight) Color(0xff8fc7ff) else Color(0xff1453ae)
  Canvas(Modifier.size(18.dp).background(Be.paper).beEdge(sunken = true, outline = true)) {
    val px = size.width / 18
    fun line(x: Int, y: Int, endX: Int, endY: Int) =
      drawLine(stroke, Offset(x * px, y * px), Offset(endX * px, endY * px), 2.4f * px)
    if (partial) line(4, 9, 14, 9)
    else if (checked) {
      line(4, 4, 14, 14)
      line(4, 14, 14, 4)
    }
  }
}

@Composable
internal fun BeTool(label: Int, active: Boolean, content: @Composable () -> Unit) {
  val icon = when (label) {
    R.string.folder_previous, R.string.navigate_up, R.string.player_back -> "back"
    R.string.folder_next -> "forward"
    R.string.search -> "search"
    R.string.new_folder -> "folder"
    R.string.new_file -> "new"
    R.string.settings -> "settings"
    R.string.refresh -> "refresh"
    R.string.tabs -> "tabs"
    R.string.dual_panes -> "panes"
    R.string.folder_history, R.string.recent_opened -> "recent"
    R.string.file_activity -> "activity"
    R.string.action_properties -> "details"
    R.string.grid_view -> "grid"
    R.string.list_view -> "list"
    R.string.action_delete -> "trash"
    R.string.action_compress -> "archive"
    R.string.action_rename -> "edit"
    R.string.action_copy -> "copy"
    R.string.tags -> "tags"
    R.string.action_more, R.string.more_options -> "more"
    R.string.sort -> "sort"
    else -> null
  }
  Box(Modifier.fillMaxSize().beKey(active), contentAlignment = Alignment.Center) {
    if (icon == null) CompositionLocalProvider(LocalContentColor provides if (active) Color.White else Be.ink,
      content = content)
    else BeIcon(icon, Modifier.size(24.dp))
  }
}

@Composable
internal fun BeArrow(turn: Float = 0f, color: Color = Be.ink) {
  Canvas(Modifier.size(10.dp).graphicsLayer { rotationZ = turn }) {
    drawPath(Path().apply {
      moveTo(0f, size.height * .24f)
      lineTo(size.width, size.height * .24f)
      lineTo(size.width / 2, size.height * .84f)
      close()
    }, color)
  }
}

@Composable
private fun FrameButton(name: Int, click: () -> Unit, zoom: Boolean = false) {
  DeskButton31(stringResource(name), click, Modifier.size(39.dp, 38.dp)) { down ->
    val shine = if (down) Color(0xff9a6700) else Color(0xffffed83)
    val shade = if (down) Color(0xffffeb7b) else Color(0xffd19800)
    Box(Modifier.size(17.dp).background(Brush.linearGradient(listOf(shine, shade))).beEdge(down, true)) {
      if (zoom) Box(Modifier.size(11.dp).background(Be.yellow).beEdge(down, true))
    }
  }
}

@Composable
internal fun BeTab(
  close: (() -> Unit)?, modifier: Modifier = Modifier, zoom: (() -> Unit)? = null, full: Boolean = false,
  minimize: (() -> Unit)? = null, content: @Composable () -> Unit,
) {
  val shade = Brush.verticalGradient(listOf(Color(0xffffdc42), Be.yellow, Color(0xffffc200)))
  val title = Be.title
  CompositionLocalProvider(LocalContentColor provides Color.Black) {
    Row(modifier.background(shade).beEdge(outline = true).heightIn(min = 38.dp).padding(horizontal = 1.dp),
      verticalAlignment = Alignment.CenterVertically) {
      if (close != null) FrameButton(R.string.properties_close, close)
      val action = if (minimize == null) Modifier else Modifier.clickable(role = Role.Button,
        onClickLabel = stringResource(R.string.preview_collapse), onClick = minimize)
      Box(Modifier.weight(1f, fill = false).then(action).heightIn(min = 36.dp)
        .padding(start = if (close == null) 12.dp else 1.dp, end = if (zoom == null) 14.dp else 3.dp, top = 4.dp, bottom = 4.dp)
        .semantics { heading() }, contentAlignment = Alignment.Center) {
        ProvideTextStyle(title.copy(color = Color.Black), content)
      }
      if (zoom != null) FrameButton(if (full) R.string.restore else R.string.preview_expand, zoom, true)
    }
  }
}

@Composable
internal fun BeTitle(content: @Composable () -> Unit) {
  Box(Modifier.fillMaxWidth().background(Be.sky).padding(start = 4.dp, top = 4.dp)) {
    BeTab(null, content = content)
  }
}

@Composable
internal fun BeMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  DropdownMenu(expanded, dismiss, modifier = Modifier.widthIn(min = 185.dp, max = 330.dp).beEdge(outline = true),
    shape = RectangleShape, containerColor = Be.grey, tonalElevation = 0.dp, shadowElevation = 5.dp) {
    CompositionLocalProvider(LocalContentColor provides Be.ink) {
      Column(Modifier.padding(horizontal = 2.dp), content = content)
    }
  }
}

@Composable
internal fun BeDrop(
  items: List<DeskItem>, modifier: Modifier = Modifier, current: DeskItem? = null,
  trigger: @Composable (Boolean, () -> Unit) -> Unit,
) {
  var opened by remember { mutableStateOf(false) }
  Box(modifier) {
    trigger(opened) { opened = !opened }
    BeMenu(opened, { opened = false }) {
      for (item in items) {
        DeskButton31("", { opened = false; item.run() }, Modifier.fillMaxWidth()) { hot ->
          val color = if (hot) Color.White else Be.ink
          Row(Modifier.fillMaxWidth().background(if (hot) Be.blue else Color.Transparent)
            .heightIn(min = 44.dp).padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BeIcon(item.picture, Modifier.size(23.dp))
            Text(item.label, Modifier.weight(1f), color = color, style = Be.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (item === current) BeMark(true)
          }
        }
      }
    }
  }
}

@Composable
internal fun BeChoice(label: String, items: List<DeskItem>, current: DeskItem? = null) {
  BeDrop(items, current = current) { active, toggle ->
    DeskButton31("", toggle, active = active) { on ->
      Row(Modifier.background(if (on) Be.blue else Color.Transparent).heightIn(min = 40.dp)
        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (on) Color.White else Be.ink, style = Be.label, maxLines = 1)
      }
    }
  }
}

@Composable
internal fun BeWindow(
  dismiss: () -> Unit, title: @Composable () -> Unit, actions: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier, properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
  content: @Composable ColumnScope.() -> Unit,
) {
  Dialog(onDismissRequest = dismiss, properties = properties) {
    DialogBars()
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val close = dismiss.takeIf { properties.dismissOnBackPress || properties.dismissOnClickOutside }
    CompositionLocalProvider(LocalContentColor provides Be.ink) {
      Column(Modifier.widthIn(max = 530.dp * scale.coerceAtMost(1.25f)).fillMaxWidth()
        .padding(vertical = 8.dp, horizontal = 11.dp).then(modifier)) {
        BeTab(close, content = title)
        Column(Modifier.fillMaxWidth().background(Be.grey).beEdge(outline = true).padding(4.dp)) {
          Column(Modifier.weight(1f, fill = false).fillMaxWidth().background(Be.paper)
            .beEdge(sunken = true).padding(2.dp), content = content)
          if (actions != null) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(2.dp)) { actions() }
        }
      }
    }
  }
}
