package com.local.filemanager.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.WalkmanBackdrop
import com.local.filemanager.ui.home.senseFloor
import com.local.filemanager.ui.home.senseGlass
import com.local.filemanager.ui.home.senseGreen
import com.local.filemanager.ui.home.senseShade
import com.local.filemanager.ui.theme.*

private val ipod = Brush.verticalGradient(0f to Color(0xff333333), .09f to Color(0xff1a1a1a),
  .47f to Color(0xff0f0f0f), 1f to Color(0xff030303))
internal val ipodKeys = Brush.verticalGradient(0f to Color(0xff666666), .04f to Color(0xff292929),
  .56f to Color(0xff1f1f1f), 1f to Color(0xff121212))
private val citrus = Brush.verticalGradient(0f to Color(0xfffed4a6), .06f to Color(0xffe9691d),
  .48f to Color(0xffc4480e), 1f to Color(0xff942908))
private val carmine = Brush.verticalGradient(0f to Color(0xffc7400b), .33f to Color(0xff9d2600), 1f to Color(0xff631300))
private val space = Brush.horizontalGradient(listOf(Color(0xf701061c), Color(0xef172e70), Color(0xf701061c)))
private val playerBlue = Brush.verticalGradient(0f to Color(0xffacdaff), .06f to Color(0xff4180d6),
  .38f to Color(0xff1f469d), .75f to Color(0xff0c2678), 1f to Color(0xff336bc8))
private val steelRing = Brush.sweepGradient(listOf(Color(0xffd0d2d7), Color.White, Color(0xffa4a4a2),
  Color.White, Color(0xffa8a9a9), Color.White, Color(0xffb1b2b5), Color.White, Color(0xffd0d2d7)))
internal val walkFocus = Brush.horizontalGradient(0f to Color.White, .68f to Color(0xffffebd4), 1f to Color(0xfff79b57))
internal val walkInk = Color(0xff29162e)

internal fun Style.light() = when (this) {
  Style.Pebble -> Color(0xffffaa00)
  Style.Fsn -> Color(0xff9fefbd)
  Style.Risc -> Color(0xfff5e358)
  Style.Courier -> Color(0xffffd09d)
  Style.Mobile65 -> Color(0xff61caff)
  Style.S60 -> Color(0xff9edbff)
  Style.Beos -> Color(0xffffcc00)
  Style.Luna -> Color(0xffb1ef57)
  Style.Ipod -> Color(0xff61b3ff)
  Style.Ios6 -> Color(0xffff912c)
  Style.Walkman -> Color(0xffffe873)
  Style.Sense -> senseGreen
  else -> trim()
}

@Composable
internal fun ClassicBackdrop(style: Style, modifier: Modifier) {
  val black = MaterialTheme.colorScheme.background == Color.Black
  when {
    style == Style.Timescape -> Box(modifier.background(Brush.verticalGradient(listOf(Color(0xff006ab4), Color(0xff002750), Color(0xff001025)))))
    style == Style.Arena -> Box(modifier.background(Brush.radialGradient(listOf(Color(0xff535463), Color(0xff141416)))))
    style == Style.Fsn -> Box(modifier.background(Brush.verticalGradient(listOf(Color(0xff163d53), Color(0xff0f3a29)))))
    style == Style.Courier -> Box(modifier.background(style.surface().player).epoch(style, true))
    style.custom -> Box(modifier.background(style.surface().player))
    style == Style.Xbox -> com.local.filemanager.ui.home.XboxBackdrop(modifier)
    style == Style.Winamp -> Box(modifier.background(Color(0xff151521)))
    style == Style.TouchWiz -> Box(modifier.background(Brush.verticalGradient(listOf(Color(0xff153958), Color(0xff071422)))))
    style == Style.Holo -> Box(modifier.background(Color(0xff121212)))
    style == Style.Win11 -> Box(modifier.background(Brush.linearGradient(listOf(Color(0xff162740), Color(0xff1a1e2b)))))
    style == Style.Ps4 -> com.local.filemanager.ui.home.Ps4Backdrop(modifier)
    style == Style.Switch -> Box(modifier.background(Color(0xff2d2d2d)))
    style == Style.Beos -> Box(modifier.background(if (black) Color.Black else Color(0xff336698)))
    style == Style.Mobile65 -> Box(modifier.mobile65Sky(black))
    style == Style.S60 -> Box(modifier.s60Sky(black))
    style == Style.Newton -> Box(modifier.background(if (black) Color.Black else NewtonInk))
    style == Style.Next -> Box(modifier.background(if (black) Color.Black else Color(0xff363636)))
    style == Style.Win98 -> Box(modifier.background(Color(0xff004b4b)))
    style == Style.Ipod -> Box(modifier.background(Brush.verticalGradient(listOf(Color(0xff3a3b3e), Color.Black))))
    style == Style.Unity -> Box(modifier.background(Brush.linearGradient(listOf(Color(0xff41022b), Color(0xff24122d)))))
    style == Style.Platinum -> Box(modifier.background(Color(0xff454545)))
    style == Style.Walkman -> WalkmanBackdrop(modifier)
    style == Style.Sense -> Box(modifier.senseFloor())
    black || style == Style.Ios6 -> Box(modifier.background(Color.Black))
    style == Style.Luna -> Box(modifier.background(Brush.verticalGradient(listOf(Color(0xff1b3877),
      Color(0xff07183e), Color(0xff07132e)))))
    else -> Box(modifier.background(Brush.radialGradient(0f to Color(0xff123779),
      .68f to Color(0xff070e3d), 1f to Color(0xff010415))))
  }
}

internal fun Modifier.classicDeck(style: Style, title: Boolean = false): Modifier {
  if (style.collection) return when (style) {
    Style.Fsn -> background(Color(0xff484848)).irix()
    Style.Risc -> background(Color(0xff353535)).border(1.dp, Color.Black)
    else -> epoch(style, true)
  }
  if (style.custom) return background(if (title) style.surface().player else style.surface().focus)
  if (style == Style.Mobile65) return background(Brush.verticalGradient(0f to Color(0xff394b73),
    .48f to Color(0xff172546), .51f to Color(0xff020921), 1f to Color(0xff0d1d4b)))
  if (style == Style.S60) return s60Player(title)
  if (style == Style.Beos) return background(if (title) Color(0xff303030) else Color(0xff545454)).beEdge(outline = true)
  if (style == Style.Newton) return background(NewtonInk).border(1.dp, NewtonPaper)
  val panel = when (style) {
    Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next,
    Style.Win11, Style.Platinum, Style.Xbox, Style.Winamp, Style.TouchWiz, Style.Holo -> classicBar(style, title, true)
    Style.Luna -> background(if (title) lunaBlue else playerBlue)
    Style.Ios6 -> background(ipod)
    Style.Walkman -> background(if (title) citrus else carmine)
    Style.Ps2 -> background(space)
    else -> senseShade()
  }
  return panel.drawWithCache {
    val px = 1.dp.toPx()
    onDrawBehind {
      drawLine(Color.White.copy(.24f), Offset.Zero, Offset(size.width, 0f), px)
      drawLine(Color.Black.copy(.7f), Offset(0f, size.height), Offset(size.width, size.height), px * 2f)
    }
  }
}

internal fun Modifier.ipodBack(lit: Boolean): Modifier = padding(horizontal = 3.dp, vertical = 7.dp).drawWithCache {
  val width = size.width
  val height = size.height
  val rtl = layoutDirection == LayoutDirection.Rtl
  fun dx(x: Float) = if (rtl) width - x else x
  val inset = width * .31f
  val radius = 4.dp.toPx()
  val tab = Path().apply {
    moveTo(dx(0f), height * .5f)
    lineTo(dx(inset), 0f)
    lineTo(dx(width - radius), 0f)
    quadraticTo(dx(width), 0f, dx(width), radius)
    lineTo(dx(width), height - radius)
    quadraticTo(dx(width), height, dx(width - radius), height)
    lineTo(dx(inset), height)
    close()
  }
  onDrawBehind {
    drawPath(tab, if (lit) ipod else ipodKeys)
    drawPath(tab, Color.Black, style = Stroke(.8.dp.toPx()))
  }
}

internal fun Modifier.classicKey(style: Style, main: Boolean, embedded: Boolean, lit: Boolean): Modifier {
  if (embedded && !lit) return this
  val shape = RoundedCornerShape(style.radius())
  if (style.collection) {
    val ink = style.light()
    val key = padding(3.dp)
    return when (style) {
      Style.Fsn -> key.background(if (lit) style.surface().focus else Color(0xff555555)).irix(lit)
      Style.Risc -> key.background(Color.Black).border(1.dp, if (lit) ink else Color.White)
      Style.Timescape, Style.Arena -> key.clip(shape).epoch(style, true, lit)
        .border(1.dp, if (main) ink else Color.White.copy(.4f), shape)
      Style.Kin -> key.border(if (main) 3.dp else 1.dp, ink, CircleShape)
      Style.Courier -> key.border(1.dp, ink, shape)
      else -> key.border(2.dp, if (main) ink else Color.White)
    }
  }
  return when (style) {
    Style.Mobile65 -> {
      val cap = if (main) CircleShape else RoundedCornerShape(4.dp)
      val face = if (lit || main) Brush.verticalGradient(0f to Color(0xff3fbaee), .49f to Color(0xff146db9),
        .51f to Color(0xff003992), 1f to Color(0xff0372c4)) else ipodKeys
      padding(3.dp).background(face, cap).border(1.dp, if (lit) Color.White else Color(0xff8caadd), cap)
    }
    Style.S60 -> s60Control(main, lit)
    Style.Beos -> padding(3.dp).background(Color(if (lit) 0xff14345a else 0xff424242)).beEdge(lit, true)
    Style.Newton -> padding(3.dp).background(if (lit) Color.Black else NewtonInk, shape).border(1.5.dp, NewtonPaper, shape)
    Style.Next -> padding(3.dp).background(if (lit) Color.Black else Color(0xff484848)).stepEdge(lit)
    Style.Win98, Style.Winamp, Style.Platinum -> padding(3.dp).background(if (lit) Color(0xff313354) else Color(0xff585c70))
      .border(1.dp, if (lit) Color.Black else Color(0xff919ab4)).padding(2.dp).border(1.dp, Color.Black)
    Style.Ps4, Style.Switch, Style.Unity, Style.Holo, Style.TouchWiz, Style.Xbox, Style.Win11 -> padding(3.dp).clip(shape)
      .background(if (lit) style.active() else face(style, true, false, false))
      .border(1.dp, if (main || lit) style.light() else Color.White.copy(.25f), shape)
    Style.Luna -> {
      val lens = Brush.verticalGradient(0f to Color.White, .2f to Color(0xff9dc6ff),
        .49f to Color(0xff1751c3), .71f to Color(0xff0b3094), 1f to Color(0xff529bfa))
      padding(if (main) 3.dp else 5.dp).shadow(3.dp, CircleShape)
        .background(steelRing).padding(if (main) 3.dp else 1.dp)
        .background(if (lit) playerBlue else lens, CircleShape).border(1.dp, Color(0xff192f75), CircleShape)
    }
    Style.Ipod, Style.Ios6 -> if (!lit) this else background(Color.Black.copy(.65f)).border(.7.dp, Color.Black)
    Style.Walkman -> if (lit) padding(2.dp).background(walkFocus, shape)
      else if (main) padding(4.dp).shadow(2.dp, CircleShape).background(citrus)
        .border(1.dp, Color.White.copy(.7f), CircleShape) else this
    Style.Ps2 -> {
      val glow = if (lit) Color(0xff00cfff) else if (main) Color(0xff196de0) else Color(0xff183c7a)
      padding(2.dp).background(Brush.radialGradient(listOf(glow, glow.copy(.55f), glow.copy(0f))))
    }
    else -> padding(horizontal = 3.dp, vertical = 4.dp).clip(shape).senseGlass()
      .then(if (lit) Modifier.border(1.dp, senseGreen, shape) else Modifier)
  }
}

internal fun Style.knob(): Modifier = when (this) {
  Style.Kin, Style.Timescape, Style.Arena -> Modifier.size(16.dp).background(light(), CircleShape).border(1.dp, Color.White, CircleShape)
  Style.Risc, Style.Pebble, Style.Fsn, Style.Courier -> Modifier.size(11.dp, 16.dp).background(light()).border(1.dp, Color.Black)
  Style.Ps4, Style.Switch, Style.Unity, Style.Holo, Style.Win11, Style.Xbox, Style.TouchWiz -> Modifier.size(18.dp).background(light().copy(.32f), CircleShape)
    .border(1.dp, light(), CircleShape).padding(5.dp).background(light(), CircleShape)
  Style.Mobile65 -> Modifier.size(14.dp, 20.dp).background(playerBlue, RoundedCornerShape(3.dp))
    .border(1.dp, Color(0xffa5ddff), RoundedCornerShape(3.dp))
  Style.S60 -> s60Knob()
  Style.Beos -> Modifier.size(14.dp, 20.dp).background(Color(0xffffcc00)).beEdge(outline = true)
  Style.Newton -> Modifier.size(13.dp).graphicsLayer { rotationZ = 45f }.background(NewtonPaper)
  Style.Next -> Modifier.size(21.dp, 16.dp).background(Color.LightGray).stepEdge()
  Style.Win98, Style.Winamp, Style.Platinum -> Modifier.size(21.dp, 14.dp).background(steelRing).border(1.dp, Color.Black)
  Style.Ipod, Style.Ios6 -> Modifier.size(21.dp).shadow(3.dp, CircleShape).background(steelRing)
    .border(.75.dp, Color.White.copy(.56f), CircleShape)
  Style.Luna -> Modifier.size(11.dp, 21.dp).shadow(2.dp, RoundedCornerShape(2.dp))
    .background(steelRing).border(1.dp, Color(0xff1a427e), RoundedCornerShape(2.dp))
  Style.Walkman -> Modifier.size(12.dp, 20.dp).shadow(2.dp, RoundedCornerShape(2.dp))
    .background(citrus).border(1.dp, Color.White, RoundedCornerShape(2.dp))
  Style.Ps2 -> Modifier.size(22.dp).background(Brush.radialGradient(0f to Color.White, .3f to light(),
    1f to light().copy(0f)))
  else -> Modifier.size(13.dp).shadow(1.dp, CircleShape).background(senseGreen).padding(3.dp)
    .background(Color.White, CircleShape)
}

@Composable
internal fun ClassicRail(style: Style, fraction: Float, compact: Boolean) {
  val height = when (style) {
    Style.Sense -> 2.dp
    Style.Ps2 -> 3.dp
    else -> if (compact) 5.dp else 9.dp
  }
  val track = when (style) {
    Style.Beos -> SolidColor(Color(0xff323232))
    Style.Mobile65 -> SolidColor(Color(0xff101f36))
    Style.S60 -> SolidColor(Color(0xff003677))
    Style.Newton -> SolidColor(NewtonPaper.copy(.24f))
    Style.Walkman -> SolidColor(Color(0xfff2d9c9))
    Style.Sense, Style.Ps2 -> SolidColor(Color.White.copy(.44f))
    else -> Brush.verticalGradient(listOf(Color.Black, Color(0xff35353a)))
  }
  val fill = when (style) {
    Style.Ipod, Style.Ios6 -> Brush.verticalGradient(listOf(Color(0xff89898c), Color(0xffeeeeee)))
    Style.Walkman -> citrus
    Style.Luna -> Brush.verticalGradient(listOf(Color(0xffceff77), Color(0xff5fb406)))
    else -> SolidColor(style.light())
  }
  val shape = if (style == Style.Next || style == Style.Beos || style == Style.Newton || style == Style.Risc || style == Style.Fsn || style == Style.Pebble) RectangleShape else CircleShape
  Box(Modifier.fillMaxWidth().height(height).clip(shape).background(track)) {
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(fill))
  }
}

internal fun Modifier.songSelection(style: Style): Modifier = when (style) {
  Style.Walkman -> background(walkFocus)
  Style.Ipod, Style.Ios6 -> background(ipodKeys)
  else -> background(classicSelection(style))
}
