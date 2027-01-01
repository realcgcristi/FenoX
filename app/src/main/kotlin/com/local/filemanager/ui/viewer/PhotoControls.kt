package com.local.filemanager.ui.viewer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.Ps4Backdrop
import com.local.filemanager.ui.home.WalkmanBackdrop
import com.local.filemanager.ui.home.XboxBackdrop
import com.local.filemanager.ui.icons.ConsoleIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*

internal val LocalLens = compositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun photoAccent(): Color {
  val console = LocalConsole.current
  return when {
    console == Style.Next || console == Style.Newton || console == Style.S60 || console == Style.Mobile65 || console == Style.Beos -> MaterialTheme.colorScheme.primary
    console != null -> console.trim()
    LocalDots.current -> Signal
    LocalAqua.current -> Color(0xFF1673ED)
    LocalAero.current -> Color(0xFF187DC7)
    else -> MaterialTheme.colorScheme.primary
  }
}

@Composable
internal fun photoShape() = when {
  LocalConsole.current == Style.Wii -> RoundedCornerShape(8.dp)
  LocalConsole.current != null -> RoundedCornerShape(checkNotNull(LocalConsole.current).radius())
  LocalMetro.current -> RectangleShape
  LocalAero.current || LocalAqua.current || LocalXmb.current -> RoundedCornerShape(3.dp)
  LocalDots.current -> CircleShape
  else -> RoundedCornerShape(12.dp)
}

@Composable
internal fun PhotoStage() {
  val color = MaterialTheme.colorScheme
  val style = LocalConsole.current
  val area = Modifier.fillMaxSize()
  if (color.surface == Color.Black) return
  CompositionLocalProvider(LocalMotion provides false) {
    when {
      LocalXmb.current -> Wave(false)
      style == Style.Walkman -> WalkmanBackdrop(area)
      style == Style.Xbox -> XboxBackdrop(area)
      style == Style.Ps4 -> Ps4Backdrop(area)
      style == Style.Ps2 -> Spacer(area.background(Brush.verticalGradient(listOf(color.surfaceContainer, Color.Black, color.surface))))
      style == Style.Ios6 -> Spacer(area.background(color.surface).pinstripe(AquaNight))
      LocalAero.current || LocalAqua.current -> Spacer(area.background(color.surfaceContainerLow))
      LocalGlass.current -> Spacer(area.ground())
      else -> Spacer(area.background(color.surface))
    }
  }
}

@Composable
private fun Glyph(symbol: ImageVector, label: Int, title: String?) {
  val style = LocalConsole.current
  val art = when (style) {
    Style.Beos, Style.S60, Style.Mobile65, Style.Next, Style.Newton -> when (label) {
      R.string.image_metadata -> "details"
      R.string.luna_edit, R.string.markup -> "edit"
      R.string.viewer_zoom -> "search"
      else -> null
    }
    Style.TouchWiz -> when (label) {
      R.string.image_metadata -> "details"
      R.string.luna_edit -> "edit"
      R.string.action_share -> "share"
      else -> null
    }
    Style.Win11 -> when (label) {
      R.string.player_back -> "back"
      R.string.luna_edit -> "edit"
      R.string.markup -> "appearance"
      R.string.more_options -> "more"
      else -> null
    }
    Style.Win98, Style.Unity -> when (label) {
      R.string.player_back -> "back"
      R.string.image_metadata -> "details"
      R.string.luna_edit -> if (style == Style.Unity) "edit" else null
      R.string.viewer_zoom -> if (style == Style.Unity) "magnify" else null
      else -> null
    }
    Style.Walkman -> when (label) {
      R.string.image_metadata -> "details"
      R.string.luna_edit -> "edit"
      else -> null
    }
    Style.Holo -> if (label == R.string.action_share) "share" else null
    else -> null
  }
  if (art != null && style != null) {
    val semantics = if (title == null) Modifier else Modifier.semantics { contentDescription = title }
    ConsoleIcon(style, art, semantics.size(23.dp))
  } else Icon(symbol, title)
}

@Composable
internal fun PhotoKey(
  symbol: ImageVector, label: Int, click: () -> Unit, enabled: Boolean = true,
  header: Boolean = false, description: String? = null,
) {
  val back = label == R.string.player_back
  val title = description ?: stringResource(label)
  when {
    LocalGlass.current -> IconButton(click, Modifier.size(48.dp), enabled) {
      if (back) com.local.filemanager.ui.icons.BackArrowGlyph(Modifier.semantics { contentDescription = title })
      else Icon(symbol, title)
    }
    LocalAero.current && back -> AeroOrb(true, label, click)
    LocalAero.current && description == null -> AeroCommand(label, click, enabled) { Icon(symbol, null) }
    LocalMetro.current && description == null && !header -> MetroButton(label, click, enabled) { Icon(symbol, null) }
    LocalAqua.current && description == null && (LocalConsole.current == Style.Next || LocalConsole.current == Style.Newton || LocalConsole.current == Style.Beos || LocalConsole.current == Style.S60 || LocalConsole.current == Style.Mobile65 || header || LocalConsole.current == null || LocalConsole.current == Style.Ios6) ->
      AquaTool(label, click, enabled) { Glyph(symbol, label, null) }
    LocalAqua.current -> ToolButton(click, enabled = enabled) { Glyph(symbol, label, title) }
    else -> {
      val colors = MaterialTheme.colorScheme
      val prominent = label == R.string.luna_edit || label == R.string.review_done
      val ink = LocalContentColor.current
      val box = if (LocalDots.current && prominent) Signal else if (LocalDots.current) colors.surface
        else if (prominent && !LocalXmb.current) ink else Color.Transparent
      val foreground = if (box == Signal) Color.White else if (box == ink) colors.surface else ink
      IconButton(click, Modifier.size(48.dp), enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = foreground, disabledContentColor = ink.copy(.36f))) {
        Box(Modifier.size(40.dp).background(box, CircleShape), contentAlignment = Alignment.Center) {
          Icon(symbol, title)
        }
      }
    }
  }
}

@Composable
internal fun PhotoHeader(
  title: String, description: String?, navigation: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val console = LocalConsole.current
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current && console == null
  val ink = when {
    console?.classic == true -> console.headerInk()
    console == Style.Blades || console == Style.Palm -> Color.White
    else -> colors.onSurface
  }
  val text: @Composable () -> Unit = {
    Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
      if (LocalDots.current) DotTitle(title)
      else Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        style = when {
          console?.classic == true -> classicTitle(console)
          LocalMetro.current -> MaterialTheme.typography.headlineSmall
          else -> MaterialTheme.typography.titleMedium
        })
      if (description != null) Text(description, color = ink.copy(.88f),
        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
  CompositionLocalProvider(LocalContentColor provides ink) {
    if (LocalAero.current) AeroFrame {
      navigation()
      AeroAddress(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 6.dp)) { text() }
      actions()
    } else {
      val frame = when {
        LocalAqua.current -> Modifier.alloy(title = true)
        LocalGlass.current -> Modifier.padding(horizontal = 16.dp, vertical = 8.dp).glass(LocalLens.current)
        LocalMetro.current -> Modifier.background(colors.surface)
        LocalXmb.current -> Modifier.background(Brush.verticalGradient(listOf(colors.surfaceVariant, colors.surface.copy(.78f))))
        else -> Modifier.background(colors.surfaceContainer)
      }
      Row(Modifier.fillMaxWidth().statusBarsPadding().then(frame).heightIn(min = 56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        navigation()
        if (console != null && console != Style.Ps2) ConsoleIcon(console, "pictures", Modifier.size(24.dp))
        Box(Modifier.weight(1f)) {
          if (aqua && description == null) AquaTitle(title)
          else text()
        }
        actions()
      }
    }
  }
}

private fun Modifier.ridge(color: Color) = drawWithCache {
  val width = 2.dp.toPx()
  onDrawBehind { drawLine(color, Offset.Zero, Offset(size.width, 0f), width) }
}

@Composable
internal fun PhotoTray(
  modifier: Modifier = Modifier, editor: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
  val style = LocalConsole.current
  val colors = MaterialTheme.colorScheme
  val curved = RoundedCornerShape(26.dp)
  val panel = when {
    LocalGlass.current -> Modifier.padding(horizontal = 16.dp, vertical = 10.dp).glass(LocalLens.current, curved)
    LocalAero.current -> Modifier.aeroPane()
    LocalAqua.current && style == null -> Modifier.alloy()
    style == Style.Walkman || style == Style.Unity -> Modifier.background(colors.surfaceContainer).ridge(style.trim())
    style != null -> Modifier.consoleBar(style, false)
    LocalXmb.current -> Modifier.background(Brush.verticalGradient(listOf(colors.surface.copy(.78f), colors.surfaceVariant)))
      .ridge(colors.outlineVariant)
    LocalMetro.current -> Modifier.background(colors.surfaceContainer).ridge(colors.primary)
    LocalDots.current -> Modifier.padding(10.dp).background(colors.surfaceContainer, curved)
    else -> Modifier.padding(10.dp).background(colors.surfaceContainerHigh, curved)
  }
  CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
    Column(modifier.then(panel).padding(horizontal = 6.dp, vertical = if (editor) 10.dp else 5.dp),
      horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
  }
}

@Composable
internal fun PhotoCount(current: Int, total: Int) {
  val text = "$current / $total"
  if (LocalDots.current && total <= 999) {
    CompositionLocalProvider(LocalContentColor provides Signal) {
      Matrix("$current-$total", 11.sp, text, Modifier.padding(horizontal = 4.dp))
    }
  } else Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1,
    modifier = Modifier.padding(horizontal = 4.dp), overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun PhotoLayout(content: @Composable BoxScope.() -> Unit, tools: @Composable ColumnScope.() -> Unit) {
  val scroll = rememberScrollState()
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight && maxWidth >= 520.dp
    val limit = maxHeight * .55f
    if (LocalXmb.current) Wave(false)
    val toolset: @Composable () -> Unit = {
      PhotoTray(Modifier.fillMaxWidth(), editor = true) {
        Column(Modifier.verticalScroll(scroll).padding(horizontal = 6.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp), content = tools)
      }
    }
    if (wide) {
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center, content = content)
        Box(Modifier.width(302.dp)) { toolset() }
      }
    } else {
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center, content = content)
        Box(Modifier.widthIn(max = 510.dp).heightIn(max = limit)) { toolset() }
      }
    }
  }
}
