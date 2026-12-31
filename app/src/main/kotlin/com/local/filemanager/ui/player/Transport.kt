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
  LocalXmb.current -> Style.Xmb
  else -> null
}

private val silver = Brush.verticalGradient(listOf(Color.White, Color(0xFF8293AB), Color(0xFFE7F8FF)))
private val blue = Brush.verticalGradient(0f to Color(0xFF8DDEFF), .46f to Color(0xFF2367BA),
  .49f to Color(0xFF003978), .82f to Color(0xFF007EE4), 1f to Color(0xFF85F6FF))
private val steel = Brush.verticalGradient(0f to Color(0xED6C839F), .48f to Color(0xEB344B67),
  .51f to Color(0xF011213A), 1f to Color(0xED283E58))
private val console = Brush.verticalGradient(listOf(Color(0xAD46505F), Color(0xDC090E17)))

internal fun Modifier.controls(style: Style?, video: Boolean = false): Modifier {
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
  val ink = when {
    video || style == Style.Aero || style == Style.Xmb || style == Style.Dots && main -> Color.White
    else -> colors.onSurface
  }
  val diameter = if (compact) 48.dp else if (main) 68.dp else 52.dp
  val target = Modifier.size(diameter).label(label)
    .clickable(source, null, enabled, role = Role.Button, onClick = click)
    .graphicsLayer {
      scaleX = if (down) .91f else 1f
      scaleY = scaleX
      alpha = if (!enabled) .37f else if (down) .76f else 1f
    }
  val plate = when (style) {
    Style.Metro -> Modifier.padding(if (main) 2.dp else 5.dp).border(if (main) 3.dp else 2.dp, ink, CircleShape)
    Style.Dots -> Modifier.padding(if (main) 1.dp else 3.dp).background(
      if (main) Signal else if (video) Color(0xDB252527) else colors.surfaceContainerHigh, CircleShape)
    Style.Aero -> if (main) Modifier.padding(2.dp).shadow(4.dp, CircleShape).background(silver, CircleShape)
      .padding(3.dp).border(1.dp, Color(0xFF0B406D), CircleShape).background(blue, CircleShape)
      else Modifier.padding(5.dp).border(1.dp, Color.White.copy(.42f), CircleShape).background(steel, CircleShape)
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
    Style.Dots -> Signal
    Style.Metro -> MaterialTheme.colorScheme.primaryContainer
    Style.Aero -> Color(0xFF36BDFF)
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
        Style.Metro -> Modifier.size(7.dp, 19.dp).background(ink)
        Style.Aero -> Modifier.size(15.dp).background(silver, shape).padding(2.dp).background(blue, shape)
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
    Style.Aero -> 7.dp
    Style.Metro -> 5.dp
    else -> 3.dp
  }
  val track = if (style == Style.Aero) Modifier.border(1.dp, Color(0x7780B3D9), shape).background(Color(0xCD081830))
    else Modifier.background(ink.copy(.30f))
  Box(Modifier.fillMaxWidth().height(depth).clip(shape).then(track)) {
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).background(accent))
  }
}
