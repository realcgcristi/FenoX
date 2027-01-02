package com.local.filemanager.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.data.Style
import com.local.filemanager.R
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.*

internal val Style?.deck get() = this == Style.Palm || this == Style.Blades || this?.classic == true

@Composable
internal fun playerStyle(): Style? = when {
  LocalDots.current -> Style.Dots
  LocalMetro.current -> Style.Metro
  LocalAero.current -> Style.Aero
  LocalConsole.current.deck -> LocalConsole.current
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

private val palm = Brush.verticalGradient(0f to Color(0xF2707379), .1f to Color(0xF2494C52),
  .46f to Color(0xF2252830), .51f to Color(0xF2050810), .88f to Color(0xF2141820), 1f to Color(0xF239404B))
private val pressed = Brush.verticalGradient(0f to Color(0xFF153248), .5f to Color(0xFF114A74), 1f to Color(0xFF4289BC))
private val blade = Brush.verticalGradient(0f to Color(0xFF6498C0), .05f to Color(0xF5376D9A),
  .65f to Color(0xF5214875), 1f to Color(0xF5102A4B))
private val key = Brush.verticalGradient(0f to Color.White.copy(.34f), .45f to Color.White.copy(.16f), 1f to Color.Black.copy(.14f))
private val highlight = Brush.verticalGradient(listOf(Color(0xFFF7FCFF), Color(0xFF9AD1FF)))
private val green = Brush.verticalGradient(0f to Color(0xFFC9FF89), .17f to Color(0xFF65BA21),
  .52f to Color(0xFF308200), 1f to Color(0xFF165100))
internal val bladeInk = Color(0xFF061C35)

@Composable
internal fun Modifier.stage(style: Style?): Modifier {
  if (!style.deck) return this
  if (style?.classic == true) return background(Color.Black).safeDrawingPadding()
  val surface = MaterialTheme.colorScheme.background
  val black = surface == Color.Black
  val dark = AquaNight
  return background(surface).safeDrawingPadding().drawWithCache {
    val pre = style == Style.Palm
    val wash = when {
      black -> SolidColor(Color.Black)
      pre && dark -> Brush.verticalGradient(listOf(Color(0xFF07111E), Color(0xFF172F55), Color(0xFF02040B)))
      pre -> Brush.verticalGradient(0f to Color(0xFF0B1C34), .52f to Color(0xFF274A80), 1f to Color(0xFF030815))
      dark -> Brush.verticalGradient(listOf(Color(0xFF122743), Color(0xFF1E497B), Color(0xFF101D32)))
      else -> Brush.verticalGradient(listOf(Color(0xFF91ACCD), Color(0xFF75B2EE), Color(0xFFB8DBEF)))
    }
    val light = Brush.radialGradient(listOf(Color.White.copy(if (pre) .19f else .12f), Color.White.copy(0f)),
      center = Offset(size.width * .76f, size.height * .34f), radius = size.maxDimension.coerceAtLeast(1f) * .55f)
    val width = (size.width * .024f).coerceIn(5.dp.toPx(), 14.dp.toPx())
    val side = Path().apply {
      lineTo(width, 0f)
      quadraticTo(width * 1.75f, size.height / 2f, width, size.height)
      lineTo(0f, size.height)
      close()
    }
    val metal = Brush.horizontalGradient(0f to Color(0xFF5E6469), .13f to Color(0xFFADB4BD),
      .61f to Color(0xFFF1F6F9), .77f to Color(0xFF646F7F), 1f to Color(0xFF223A53), endX = width * 1.28f)
    onDrawBehind {
      drawRect(wash)
      if (!black) drawRect(light)
      if (!pre) {
        drawPath(side, metal)
        scale(-1f, 1f, center) { drawPath(side, metal) }
      }
    }
  }
}

@Composable
internal fun DeckTitle(style: Style, back: () -> Unit, content: @Composable RowScope.() -> Unit) {
  val frame = if (style.classic) Modifier.classicDeck(style, title = true)
    else Modifier.padding(horizontal = if (style == Style.Palm) 5.dp else 18.dp, vertical = 6.dp).controls(style)
  Row(Modifier.fillMaxWidth().then(frame), verticalAlignment = Alignment.CenterVertically) {
    Transport(style, R.string.player_back, back, compact = true, embedded = true) { BackArrowGlyph(tint = it) }
    CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
  }
}

@Composable
internal fun Seam() {
  Spacer(Modifier.size(1.dp, 32.dp).background(Color.White.copy(.28f)))
}

@Composable
internal fun Modifier.lcd(): Modifier {
  val dark = AquaNight
  val edge = RoundedCornerShape(6.dp)
  return border(1.dp, Color.White.copy(if (dark) .20f else .68f), edge).padding(1.dp)
    .background(if (dark) midnight else ice, edge).border(1.dp, Color.Black.copy(.55f), edge)
}

@Composable
internal fun Modifier.controls(style: Style?, video: Boolean = false): Modifier {
  if (style?.classic == true) return classicDeck(style)
  if (style.deck) {
    val pre = style == Style.Palm
    val shape = RoundedCornerShape(if (pre) 24.dp else 7.dp)
    return shadow(if (pre) 3.dp else 1.dp, shape).background(if (pre) palm else blade)
      .border(1.dp, Color.Black.copy(.72f), shape).padding(1.dp)
      .border(1.dp, Color.White.copy(.25f), shape)
  }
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
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  main: Boolean = false,
  compact: Boolean = false,
  video: Boolean = false,
  embedded: Boolean = false,
  active: Boolean? = null,
  content: @Composable (Color) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val lit = down || focused || active == true
  val motion = LocalMotion.current
  val dark = AquaNight
  val ink = when {
    style == Style.Walkman && lit -> walkInk
    style.classic && lit -> style.light()
    style == Style.Ios6 -> Color(0xffdedede)
    style == Style.Blades && lit && !main -> bladeInk
    style.deck -> Color.White
    style.console && (main || down) -> Color.White
    style == Style.Aqua && down -> Color.White
    video || style == Style.Aero || style == Style.Xmb || style == Style.Dots && main -> Color.White
    else -> colors.onSurface
  }
  val diameter = if (compact) 48.dp else if (main) (if (style.deck) 56.dp else 68.dp) else 52.dp
  val button = if (style.classic && label == R.string.queue_title) modifier.heightIn(min = 48.dp) else modifier.size(diameter)
  val target = button.label(label)
    .then(if (active != null) Modifier.semantics { selected = active } else Modifier)
    .clickable(source, null, enabled, role = Role.Button, onClick = click)
    .graphicsLayer {
      scaleX = if (down && motion) .91f else 1f
      scaleY = scaleX
      alpha = if (!enabled) .37f else if (down && !style.deck) .76f else 1f
    }
  val plate = if (style == Style.Ios6 && label == R.string.player_back) Modifier.ipodBack(lit) else when (style) {
    Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier ->
      Modifier.classicKey(style, main, embedded, lit)
    Style.Palm -> when {
      embedded && !lit -> Modifier
      embedded -> Modifier.padding(2.dp).background(pressed, CircleShape)
      else -> Modifier.padding(3.dp).shadow(2.dp, CircleShape).background(if (lit) pressed else palm)
        .border(1.dp, if (lit) Color(0xFFA8DCFF) else Color.Black, CircleShape).padding(1.dp)
        .border(1.dp, Color.White.copy(.28f), CircleShape)
    }
    Style.Blades -> {
      val shape = RoundedCornerShape(4.dp)
      val brush = when {
        main && down -> pressed
        main -> green
        lit -> highlight
        else -> key
      }
      if (embedded && !lit) Modifier else Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
        .background(brush, shape).border(1.dp, if (focused) Color.White else Color.White.copy(.43f), shape)
    }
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
  Box(target.then(plate), contentAlignment = Alignment.Center) {
    if (style.deck) CompositionLocalProvider(LocalContentColor provides ink) { content(ink) } else content(ink)
  }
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
    Style.Palm, Style.Blades -> Color(0xFF72C2FF)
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
        Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> style.knob()
        Style.Palm -> Modifier.size(19.dp).shadow(2.dp, shape)
          .background(Brush.verticalGradient(listOf(Color(0xFFA6DDFF), Color(0xFF326AA4))), shape)
          .border(1.dp, Color(0xFF0F2842), shape)
        Style.Blades -> Modifier.size(10.dp, 21.dp).shadow(2.dp, RoundedCornerShape(2.dp))
          .background(nickel).border(1.dp, bladeInk, RoundedCornerShape(2.dp))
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
  if (style?.classic == true) return ClassicRail(style, value, compact)
  if (style == Style.Dots) {
    CompositionLocalProvider(LocalContentColor provides ink) {
      DotMeter(value, Modifier.fillMaxWidth().height(7.dp).clearAndSetSemantics {}, active = compact)
    }
    return
  }
  val shape = if (style == Style.Metro) RectangleShape else CircleShape
  val depth = when (style) {
    Style.Palm, Style.Blades -> if (compact) 5.dp else 8.dp
    Style.Vita, Style.ThreeDS, Style.Wii -> if (compact) 5.dp else 8.dp
    Style.Aero -> 7.dp
    Style.Aqua -> if (compact) 4.dp else 6.dp
    Style.Metro -> 5.dp
    else -> 3.dp
  }
  val track = if (style.deck) Modifier.background(Color(0xDB061429)).border(1.dp, Color.White.copy(.36f), shape)
    else if (style == Style.Aero) Modifier.border(1.dp, Color(0x7780B3D9), shape).background(Color(0xCD081830))
    else if (style == Style.Aqua) Modifier.background(ink.copy(.18f)).border(1.dp, Color.Black.copy(.32f), shape)
    else Modifier.background(ink.copy(.30f))
  Box(Modifier.fillMaxWidth().height(depth).clip(shape).then(track)) {
    val fill = when (style) {
      Style.Blades -> Modifier.background(highlight)
      Style.Palm -> Modifier.background(Color(0xFF73B7E9))
      else -> Modifier.background(accent)
    }
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0f, 1f)).then(fill))
  }
}
