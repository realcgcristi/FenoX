package com.local.filemanager.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.*

@Composable
internal fun playerStyle(): Style? = when {
  LocalDots.current -> Style.Dots
  LocalMetro.current -> Style.Metro
  LocalAero.current -> Style.Aero
  LocalAqua.current -> Style.Aqua
  LocalXmb.current -> Style.Xmb
  else -> LocalConsole.current
}

private val silver = Brush.verticalGradient(listOf(Color.White, Color(0xFF8293AB), Color(0xFFE7F8FF)))
private val blue = Brush.verticalGradient(0f to Color(0xFF8DDEFF), .46f to Color(0xFF2367BA),
  .49f to Color(0xFF003978), .82f to Color(0xFF007EE4), 1f to Color(0xFF85F6FF))
private val steel = Brush.verticalGradient(0f to Color(0xED6C839F), .48f to Color(0xEB344B67),
  .51f to Color(0xF011213A), 1f to Color(0xED283E58))
private val console = Brush.verticalGradient(listOf(Color(0xAD46505F), Color(0xDC090E17)))
private val quicktime = Brush.verticalGradient(0f to Color(0xDE555659), .035f to Color(0xE437383B),
  .52f to Color(0xD91D1D1F), 1f to Color(0xD9060607))
private val nickel = Brush.verticalGradient(0f to Color.White, .52f to Color(0xFFC1C3C6), 1f to Color(0xFFEBECEE))
private val graphite = Brush.verticalGradient(0f to Color(0xFF646569), .54f to Color(0xFF353639), 1f to Color(0xFF505154))
private val ice = Brush.verticalGradient(0f to Color(0xFF83979E), .06f to Color(0xFFBFDBE4),
  .53f to Color(0xFFE7F7FA), 1f to Color(0xFFC7DEE4))
private val midnight = Brush.verticalGradient(listOf(Color(0xFF0A171D), Color(0xFF243F4B), Color(0xFF10232B)))

@Composable
internal fun Modifier.lcd(): Modifier {
  val dark = AquaNight
  val edge = RoundedCornerShape(6.dp)
  return border(1.dp, Color.White.copy(if (dark) .20f else .68f), edge).padding(1.dp)
    .background(if (dark) midnight else ice, edge).border(1.dp, Color.Black.copy(.55f), edge)
}

@Composable
internal fun Modifier.controls(style: Style?, video: Boolean = false): Modifier {
  if (style?.console == true) {
    val edge = RoundedCornerShape(style.radius())
    val frame = clip(edge).border(1.dp, style.trim().copy(.7f), edge)
    if (!video || style == Style.Vita) return frame.consoleBar(style, false)
    val base = if (style == Style.Wii) Color(0xE7234556) else Color(0xEE202927)
    return frame.background(Brush.verticalGradient(listOf(base, Color(0xD9080F17))))
  }
  if (style == Style.Aqua) {
    val edge = RoundedCornerShape(if (video) 10.dp else 7.dp)
    val frame = shadow(4.dp, edge)
    return if (video) frame.background(quicktime).border(1.dp, Color.White.copy(.28f), edge)
      else frame.alloy().border(1.dp, Color.Black.copy(.44f), edge)
  }
  val shape = if (style == Style.Aero) RoundedCornerShape(8.dp) else RoundedCornerShape(2.dp)
  return when (style) {
    Style.Aero, Style.Xmb -> clip(shape).background(if (style == Style.Aero) steel else console)
      .border(1.dp, Color.White.copy(if (style == Style.Aero) .57f else .23f), shape)
    Style.Dots -> if (video) background(Color(0xDB1B1B1D), CircleShape) else this
    Style.Metro -> if (video) background(Color.Black.copy(.76f)) else this
    else -> this
  }
}

@Composable
internal fun Transport(
  style: Style,
  @StringRes label: Int,
  click: () -> Unit,
  enabled: Boolean = true,
  main: Boolean = false,
  compact: Boolean = false,
  video: Boolean = false,
  content: @Composable (Color) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val motion = LocalMotion.current
  val dark = AquaNight
  val ink = when {
    style.console && (main || down) -> Color.White
    style == Style.Aqua && down -> Color.White
    video || style == Style.Aero || style == Style.Xmb || style == Style.Dots && main -> Color.White
    else -> colors.onSurface
  }
  val diameter = if (compact) 48.dp else if (main) 68.dp else 52.dp
  val target = Modifier.size(diameter).label(label)
    .clickable(source, null, enabled, role = Role.Button, onClick = click)
    .graphicsLayer {
      scaleX = if (down && motion) .91f else 1f
      scaleY = scaleX
      alpha = if (!enabled) .37f else if (down) .76f else 1f
    }
  val plate = when (style) {
    Style.Vita -> {
      val glow = if (main) Color(0xFF0099E6) else Color(0xFF044669)
      val body = Brush.verticalGradient(0f to lerp(glow, Color.White, .67f), .46f to glow,
        .5f to lerp(glow, Color.Black, .46f), 1f to lerp(glow, style.trim(), .69f))
      Modifier.padding(3.dp).shadow(3.dp, CircleShape).background(body)
        .border(1.dp, if (main) Color.White else style.trim(), CircleShape)
    }
    Style.Wii, Style.ThreeDS -> Modifier.padding(if (main) 3.dp else 5.dp).consoleKey(style, down, main || video)
    Style.Metro -> Modifier.padding(if (main) 2.dp else 5.dp).border(if (main) 3.dp else 2.dp, ink, CircleShape)
    Style.Dots -> Modifier.padding(if (main) 1.dp else 3.dp).background(
      if (main) Signal else if (video) Color(0xDB252527) else colors.surfaceContainerHigh, CircleShape)
    Style.Aero -> if (main) Modifier.padding(2.dp).shadow(4.dp, CircleShape).background(silver, CircleShape)
      .padding(3.dp).border(1.dp, Color(0xFF0B406D), CircleShape).background(blue, CircleShape)
      else Modifier.padding(5.dp).border(1.dp, Color.White.copy(.42f), CircleShape).background(steel, CircleShape)
    Style.Aqua -> if (video) Modifier else Modifier.padding(if (compact && !main) 6.dp else 3.dp)
      .shadow(2.dp, CircleShape).background(if (down) aquaBlue else if (dark) graphite else nickel)
      .border(1.dp, Color.Black.copy(.58f), CircleShape).padding(1.dp)
      .border(1.dp, Color.White.copy(if (dark) .23f else .77f), CircleShape)
    else -> if (main) Modifier.background(Brush.radialGradient(listOf(Color.White.copy(.52f), Color.Transparent))) else Modifier
  }
  Box(target.then(plate), contentAlignment = Alignment.Center) { content(ink) }
}

@Composable
internal fun Timecode(value: String, color: Color, modifier: Modifier = Modifier) {
  if (LocalDots.current && value.all { it in "0123456789:-" }) {
    CompositionLocalProvider(LocalContentColor provides color) {
      Matrix(value, 12.sp, value, modifier)
    }
  } else Text(value, modifier, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    maxLines = 1, color = color)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Timeline(
  value: Float,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: () -> Unit,
  modifier: Modifier,
  enabled: Boolean,
  video: Boolean = false,
  colors: SliderColors = SliderDefaults.colors(),
) {
  val style = playerStyle()
  if (style == null) {
    Slider(value, onValueChange, modifier, enabled, onValueChangeFinished = onValueChangeFinished, colors = colors)
    return
  }
  val ink = if (video || style == Style.Xmb) Color.White else MaterialTheme.colorScheme.onSurface
  val accent = when (style) {
    Style.Vita, Style.ThreeDS, Style.Wii -> style.trim()
    Style.Dots -> Signal
    Style.Metro -> MaterialTheme.colorScheme.primaryContainer
    Style.Aero -> Color(0xFF36BDFF)
    Style.Aqua -> if (video) Color(0xFFF0F0F0) else ink.copy(.72f)
    else -> ink
  }
  val shape = if (style == Style.Metro) RectangleShape else CircleShape
  val state = remember { SliderState(value) }
  state.value = value
  Slider(
    state = state, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
    modifier = modifier.alpha(if (enabled) 1f else .42f), enabled = enabled,
    thumb = {
      val handle = when (style) {
        Style.Vita, Style.ThreeDS, Style.Wii -> Modifier.size(17.dp)
          .shadow(2.dp, if (style == Style.ThreeDS) RoundedCornerShape(4.dp) else CircleShape)
          .background(silver).padding(2.dp).background(style.active(), shape)
        Style.Metro -> Modifier.size(7.dp, 19.dp).background(ink)
        Style.Aero -> Modifier.size(15.dp).background(silver, shape).padding(2.dp).background(blue, shape)
        Style.Aqua -> Modifier.size(14.dp).shadow(2.dp, shape).background(nickel).border(1.dp, Color(0xFF515359), shape)
        Style.Xmb -> Modifier.size(11.dp).shadow(3.dp, shape).background(ink, shape)
        else -> Modifier.size(13.dp).background(Signal, shape)
      }
      Spacer(handle)
    },
    track = { Rail(style, value, ink, accent) },
  )
}

@Composable
internal fun Rail(style: Style?, value: Float, ink: Color, accent: Color, compact: Boolean = false) {
  if (style == Style.Dots) {
    CompositionLocalProvider(LocalContentColor provides ink) {
      DotMeter(value, Modifier.fillMaxWidth().height(7.dp).clearAndSetSemantics {}, active = compact)
    }
    return
  }
  val shape = if (style == Style.Metro) RectangleShape else CircleShape
  val depth = when (style) {
    Style.Vita, Style.ThreeDS, Style.Wii -> if (compact) 5.dp else 8.dp
    Style.Aero -> 7.dp
    Style.Aqua -> if (compact) 4.dp else 6.dp
    Style.Metro -> 5.dp
    else -> 3.dp
  }
  val track = if (style == Style.Aero) Modifier.border(1.dp, Color(0x7780B3D9), shape).background(Color(0xCD081830))
    else if (style == Style.Aqua) Modifier.background(ink.copy(.18f)).border(1.dp, Color.Black.copy(.32f), shape)
    else Modifier.background(ink.copy(.30f))
  Box(Modifier.fillMaxWidth().height(depth).clip(shape).then(track)) {
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).background(accent))
  }
}
