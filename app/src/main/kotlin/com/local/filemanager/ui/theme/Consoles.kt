package com.local.filemanager.ui.theme

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.BladeButton
import com.local.filemanager.ui.home.bladePaper

internal val LocalConsole = staticCompositionLocalOf<Style?> { null }

private fun consoleFont(round: Float, weight: Int, width: Float) = Typography(
  titleLarge = flex(21, 26, weight + 170, width, round),
  titleMedium = flex(17, 22, weight + 135, width, round),
  titleSmall = flex(15, 20, weight + 120, width, round),
  bodyLarge = flex(16, 22, weight, width, round),
  bodyMedium = flex(14, 20, weight, width, round),
  bodySmall = flex(12, 16, weight, width, round),
  labelLarge = flex(15, 20, weight + 90, width, round),
  labelMedium = flex(13, 17, weight + 100, width, round),
  labelSmall = flex(12, 16, weight + 90, width, round),
)

@Composable
internal fun consoleType(style: Style) = remember(style) {
  when (style) {
    Style.TouchWiz -> consoleFont(0f, 450, 98f)
    Style.Winamp -> consoleFont(0f, 510, 91f)
    Style.Xbox -> consoleFont(0f, 505, 109f)
    Style.Holo -> consoleFont(0f, 385, 99f)
    Style.Win11 -> consoleFont(0f, 420, 98f)
    Style.Beos -> consoleFont(0f, 480, 95f)
    Style.Silica -> consoleFont(0f, 340, 96f)
    Style.Tape -> consoleFont(0f, 515, 94f)
    Style.Garmin -> consoleFont(0f, 530, 89f)
    Style.Inbox -> consoleFont(0f, 420, 99f)
    Style.Gear -> consoleFont(28f, 425, 99f)
    Style.Vim -> terminal()
    Style.Fsn, Style.Risc -> consoleFont(0f, 505, 95f)
    Style.Arena, Style.Kin, Style.Timescape -> consoleFont(0f, 420, 99f)
    Style.Pebble -> consoleFont(0f, 570, 91f)
    Style.Courier -> consoleFont(0f, 425, 97f)
    Style.Mobile65 -> consoleFont(0f, 450, 94f)
    Style.S60 -> consoleFont(0f, 540, 85f)
    Style.Newton -> consoleFont(0f, 530, 93f)
    Style.Next -> consoleFont(0f, 450, 98f)
    Style.Win98 -> consoleFont(0f, 450, 90f)
    Style.Switch -> consoleFont(5f, 465, 99f)
    Style.Ps4 -> consoleFont(0f, 365, 102f)
    Style.Ipod -> consoleFont(0f, 580, 95f)
    Style.Unity -> {
      val family = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(R.font.ubuntu31))
      with(consoleFont(0f, 410, 98f)) {
        copy(titleLarge = titleLarge.copy(fontFamily = family),
          titleMedium = titleMedium.copy(fontFamily = family),
          titleSmall = titleSmall.copy(fontFamily = family),
          bodyLarge = bodyLarge.copy(fontFamily = family),
          bodyMedium = bodyMedium.copy(fontFamily = family),
          bodySmall = bodySmall.copy(fontFamily = family),
          labelLarge = labelLarge.copy(fontFamily = family),
          labelMedium = labelMedium.copy(fontFamily = family),
          labelSmall = labelSmall.copy(fontFamily = family))
      }
    }
    Style.Platinum -> consoleFont(0f, 530, 93f)
    Style.Luna -> consoleFont(0f, 450, 94f)
    Style.Ios6 -> consoleFont(0f, 495, 98f)
    Style.Walkman -> consoleFont(12f, 485, 93f)
    Style.Ps2 -> consoleFont(0f, 410, 107f)
    Style.Sense -> consoleFont(0f, 405, 96f)
    Style.Blades -> consoleFont(6f, 470, 101f)
    Style.Palm -> consoleFont(18f, 455, 97f)
    Style.Vita -> consoleFont(16f, 445, 96f)
    Style.ThreeDS -> consoleFont(72f, 480, 98f)
    else -> consoleFont(97f, 455, 99f)
  }
}

@Composable
internal fun consoleColors(style: Style, dark: Boolean, black: Boolean): ColorScheme {
  if (style.custom) return profileColors(style, black)
  if (style == Style.Mobile65) return mobile65Colors(dark, black)
  if (style == Style.S60) return s60Colors(dark, black)
  if (style == Style.Beos) return beColors(dark, black)
  if (style == Style.Newton) return newtonColors(dark, black)
  if (style.classic) return classicColors(style, dark, black)
  val night = dark || style == Style.Vita
  val base = aquaColors(night, black)
  return remember(style, base) {
    if (style == Style.Palm || style == Style.Blades) {
      val palm = style == Style.Palm
      fun tint(day: Long, night: Long) = Color(if (dark) night else day)
      val paper = if (black) Color.Black else if (palm) tint(0xFFF3F3F3, 0xFF232426) else tint(0xFFD8EBCD, 0xFF142318)
      val panel = if (palm) tint(0xFFDADADB, 0xFF353639) else tint(0xFFBADBAF, 0xFF243E2B)
      val ink = if (palm) tint(0xFF25282B, 0xFFF1F1F1) else tint(0xFF101A18, 0xFFF9FFF1)
      val accent = if (palm) tint(0xFF165881, 0xFF9CD9FF) else tint(0xFF225307, 0xFFB4ED70)
      val selected = if (palm) tint(0xFFC1D9E7, 0xFF355774) else tint(0xFFA5D882, 0xFF3B6331)
      val edge = if (palm) tint(0xFF656669, 0xFFA6A8AC) else tint(0xFF55704C, 0xFF92AE8C)
      return@remember base.copy(primary = accent, onPrimary = paper, secondary = accent, onSecondary = paper,
        tertiary = accent, onTertiary = paper, primaryContainer = selected, secondaryContainer = selected,
        tertiaryContainer = selected, onPrimaryContainer = ink, onSecondaryContainer = ink,
        onTertiaryContainer = ink, background = paper, surface = paper, onBackground = ink, onSurface = ink,
        inverseSurface = ink, inverseOnSurface = paper, onSurfaceVariant = if (palm) tint(0xFF464B50, 0xFFCAD0D5) else tint(0xFF243425, 0xFFD5E9CE),
        surfaceContainer = panel, surfaceVariant = panel, surfaceContainerLow = lerp(paper, panel, .55f),
        surfaceContainerLowest = paper, surfaceContainerHigh = panel, surfaceContainerHighest = selected,
        surfaceBright = paper, surfaceDim = panel, outline = edge, outlineVariant = lerp(panel, edge, .56f))
    }
    val vita = style == Style.Vita
    val ds = style == Style.ThreeDS
    fun tone(v: Long, d: Long, t: Long, w: Long) =
      Color(when { vita -> v; dark -> d; ds -> t; else -> w })
    val ink = tone(0xFFF5FEFF, 0xFFE9F4F7, 0xFF393D43, 0xFF384F5C)
    val quiet = tone(0xFFCFD1E2, 0xFFC1D2D9, 0xFF565D62, 0xFF4A6370)
    val accent = if (ds && dark) Color(0xFF6EE495) else tone(0xFF9CD6FF, 0xFF7EDFFF, 0xFF0A713B, 0xFF00658D)
    val paper = if (black) Color.Black else tone(0xFF252536, 0xFF17272F, 0xFFF9FAFB, 0xFFFEFFFF)
    val panel = if (black) Color(0xFF0B1118) else tone(0xFF363647, 0xFF223640, 0xFFE9EEF0, 0xFFEDF6F9)
    val fill = tone(0xFF344C75, 0xFF25485B, 0xFFC8F6D6, 0xFFBDEFFA)
    val alt = tone(0xFF303143, 0xFF20333C, 0xFFF1F4F6, 0xFFF0F8FD)
    val outline = tone(0xFFA8ABB8, 0xFF889DA7, 0xFF869590, 0xFF6B9BB1)
    base.copy(primary = accent, onPrimary = paper, secondary = accent, onSecondary = paper,
      tertiary = accent, onTertiary = paper, primaryContainer = fill, secondaryContainer = fill,
      tertiaryContainer = fill, onPrimaryContainer = ink, onSecondaryContainer = ink,
      onTertiaryContainer = ink, background = paper, surface = paper, onBackground = ink,
      inverseSurface = ink, inverseOnSurface = paper, onSurface = ink, onSurfaceVariant = quiet,
      surfaceContainer = panel, surfaceVariant = panel, surfaceContainerLow = alt,
      surfaceContainerLowest = paper, surfaceContainerHigh = panel, surfaceContainerHighest = fill,
      surfaceBright = paper, surfaceDim = panel, outline = outline, outlineVariant = lerp(panel, outline, .55f))
  }
}

internal fun Style.radius() = when (this) {
  Style.TouchWiz -> 6.dp
  Style.Winamp -> 0.dp
  Style.Xbox -> 18.dp
  Style.Holo -> 0.dp
  Style.Win11 -> 8.dp
  Style.Beos -> 0.dp
  Style.Gear -> 24.dp
  Style.Inbox -> 3.dp
  Style.Tape -> 5.dp
  Style.Garmin, Style.Silica, Style.Vim, Style.Kin, Style.Fsn, Style.Risc, Style.Pebble -> 0.dp
  Style.Courier -> 2.dp
  Style.Arena, Style.Timescape -> 6.dp
  Style.Mobile65 -> 1.dp
  Style.S60 -> 3.dp
  Style.Newton -> 4.dp
  Style.Next, Style.Win98, Style.Ps4, Style.Ipod -> 0.dp
  Style.Switch -> 4.dp
  Style.Unity -> 5.dp
  Style.Platinum -> 2.dp
  Style.Luna -> 3.dp
  Style.Ios6 -> 9.dp
  Style.Walkman -> 5.dp
  Style.Ps2 -> 0.dp
  Style.Sense -> 3.dp
  Style.Palm -> 13.dp
  Style.Blades -> 5.dp
  Style.Vita -> 7.dp
  Style.ThreeDS -> 7.dp
  else -> 22.dp
}

internal fun Style.trim() = when (this) {
  Style.TouchWiz -> Color(0xff99d330)
  Style.Winamp -> Color(0xff5dff37)
  Style.Xbox -> Color(0xffa1fd2f)
  Style.Holo -> Color(0xff33b5e5)
  Style.Win11 -> Color(0xff1870c6)
  Style.Beos -> Color(0xff245dad)
  Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
  Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> surface().accent
  Style.Mobile65 -> Mobile65Blue
  Style.S60 -> S60Blue
  Style.Newton -> NewtonPaper
  Style.Next -> Color(0xffd0d0d0)
  Style.Win98 -> Color(0xff000080)
  Style.Switch -> Color(0xff28f4d0)
  Style.Ps4 -> Color(0xff91ecff)
  Style.Ipod -> Color(0xff48a3ef)
  Style.Unity -> Color(0xffdd4814)
  Style.Platinum -> Color(0xff444499)
  Style.Luna -> Color(0xFF2068DB)
  Style.Ios6 -> Color(0xFF7396C7)
  Style.Walkman -> Color(0xFFFFB133)
  Style.Ps2 -> Color(0xFF6ADEFF)
  Style.Sense -> Color(0xFF99CF35)
  Style.Palm -> Color(0xFF75B5DC)
  Style.Blades -> Color(0xFF8EE34A)
  Style.Vita -> Color(0xFFB8CEFF)
  Style.ThreeDS -> Color(0xFF28C76B)
  else -> Color(0xFF17B6ED)
}

private val LocalBladeMedia = staticCompositionLocalOf { false }

@Composable
internal fun BladeMedia(content: @Composable () -> Unit) {
  if (LocalConsole.current != Style.Blades) return content()
  val colors = MaterialTheme.colorScheme
  val dark = AquaNight
  val blue = remember(colors, dark) {
    fun tint(light: Long, shade: Long) = Color(if (dark) shade else light)
    val wash = if (colors.background == Color.Black) Color.Black else tint(0xffbfdef6, 0xff132337)
    val panel = tint(0xff90bde2, 0xff193651)
    val accent = tint(0xff11466e, 0xff98d9ff)
    val fill = tint(0xffdcefff, 0xff28547d)
    val ink = tint(0xff09223b, 0xfff1f8ff)
    colors.copy(surface = wash, background = wash, onSurface = ink, onBackground = ink,
      primary = accent, onPrimary = wash, secondary = accent, onSecondary = wash,
      primaryContainer = fill, secondaryContainer = fill, onPrimaryContainer = ink, onSecondaryContainer = ink,
      onSurfaceVariant = tint(0xff173954, 0xffd4e4f6), surfaceVariant = panel, surfaceContainer = panel,
      surfaceContainerLowest = wash, surfaceContainerLow = lerp(wash, panel, .55f), surfaceContainerHigh = panel,
      surfaceContainerHighest = fill, outline = tint(0xff376988, 0xff759ab9), outlineVariant = tint(0xff6497bb, 0xff346389))
  }
  CompositionLocalProvider(LocalBladeMedia provides true) {
    MaterialTheme(colorScheme = blue, content = content)
  }
}

private val blade = Brush.verticalGradient(0f to Color(0xFF507D2F), .48f to Color(0xFF355F11),
  .53f to Color(0xFF2D550F), 1f to Color(0xFF467220))
private val marine = Brush.verticalGradient(0f to Color(0xFF279CD0), .46f to Color(0xFF116C9C),
  .5f to Color(0xFF075580), 1f to Color(0xFF0C7CA8))
private val sky = Brush.verticalGradient(0f to Color(0xFF0F96CE), .65f to Color(0xFF026291), 1f to Color(0xFF047DB3))
private val leaf = Brush.verticalGradient(0f to Color(0xFF158758), .7f to Color(0xFF086137), 1f to Color(0xFF108152))
private val mist = Brush.verticalGradient(0f to Color.White, .38f to Color(0xFFF7FCFE),
  .88f to Color(0xFFD8E6EC), 1f to Color.White)
private val tile = Brush.verticalGradient(listOf(Color.White, Color(0xFFEBEFF0), Color(0xFFD5DBDF)))
private val deep = Brush.verticalGradient(listOf(Color(0xFF4A616F), Color(0xFF192F3D)))
private val glassy = Brush.verticalGradient(0f to Color(0xFF9395A1), .42f to Color(0xFF515365),
  .52f to Color(0xFF393B4B), 1f to Color(0xFF242331))

internal fun Style.active() = when (this) {
  Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> classicSelection(this)
  Style.Palm -> palmPress
  Style.Blades -> blade
  Style.Vita -> marine
  Style.ThreeDS -> leaf
  else -> sky
}

internal val palmBar = Brush.verticalGradient(0f to Color(0xff656565), .14f to Color(0xff515151),
  .72f to Color(0xff353535), 1f to Color(0xff262626))
internal val palmDock = Brush.verticalGradient(0f to Color(0xff575d64), .13f to Color(0xff3d434a),
  .50f to Color(0xff22262b), 1f to Color(0xff373c42))
internal val palmPanel = Brush.verticalGradient(0f to Color(0xf465686b), .13f to Color(0xf25a6066),
  .83f to Color(0xf14c4e51), 1f to Color(0xf23a3b3d))
internal val palmBlue = Brush.verticalGradient(0f to Color(0xff5982a2), .36f to Color(0xff456e8d),
  .86f to Color(0xff335b78), 1f to Color(0xff274764))
private val palmPress = Brush.verticalGradient(0f to Color(0xff246893), .4f to Color(0xff306f9f),
  .88f to Color(0xff4784b0), 1f to Color(0xff28699b))
private val palmGreen = Brush.verticalGradient(0f to Color(0xff699344), .07f to Color(0xff4a801c),
  .55f to Color(0xff35700c), .96f to Color(0xff42791a), 1f to Color(0xff315314))

internal fun Modifier.palmLine() = drawWithCache {
  val line = .6.dp.toPx().coerceAtLeast(1f)
  val y = size.height - line * 1.5f
  onDrawBehind {
    drawLine(Color.Black.copy(.21f), Offset(0f, y), Offset(size.width, y), line)
    drawLine(Color.White.copy(.35f), Offset(0f, y + line), Offset(size.width, y + line), line)
  }
}

@Composable
internal fun Modifier.palmFrame() = background(Color.Black).statusBarsPadding()
  .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(MaterialTheme.colorScheme.background)

@Composable
internal fun PalmHeading(title: String, back: () -> Unit) {
  Box(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding()) {
    Row(Modifier.fillMaxWidth().background(palmBlue, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
      .heightIn(min = 53.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      AquaTool(R.string.navigate_up, back) {
        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, Modifier.size(30.dp), tint = Color.White)
      }
      Text(title, Modifier.weight(1f).semantics { heading() }.padding(vertical = 7.dp), color = Color.White,
        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black.copy(.65f), Offset(0f, 2f), 3f)))
      Spacer(Modifier.width(48.dp))
    }
  }
}

private val metal = Brush.verticalGradient(0f to Color(0xffa4a5a8), .12f to Color(0xffe6e5e5),
  .41f to Color(0xfff8f8f9), .82f to Color(0xffc7c7c9), 1f to Color(0xffaaa9ad))
private val charcoal = Brush.verticalGradient(listOf(Color(0xff57585c), Color(0xff343539), Color(0xff202124)))
internal val bladeShade = Brush.verticalGradient(listOf(Color.Black.copy(.49f), Color.Black.copy(.34f), Color.Black.copy(.50f)))

@Composable
internal fun Modifier.bladeFrame(page: Int): Modifier {
  val night = AquaNight
  val panel = if (MaterialTheme.colorScheme.surface == Color.Black) background(Color.Black) else bladePaper(page, night)
  return panel.drawWithCache {
    val width = 17.dp.toPx().coerceAtMost(size.width * .061f)
    val rail = Path().apply {
      lineTo(width * .86f, 0f)
      cubicTo(width * 1.16f, size.height * .21f, width * 1.22f, size.height * .54f, width * .74f, size.height * .83f)
      quadraticTo(width * .58f, size.height * .91f, width, size.height)
      lineTo(0f, size.height)
      close()
    }
    val glint = Brush.horizontalGradient(0f to Color.Black.copy(.32f), .19f to Color.Transparent,
      .69f to Color.White.copy(.31f), .91f to Color.Black.copy(.05f), 1f to Color.Black.copy(.43f),
      endX = width.coerceAtLeast(1f))
    val edge = androidx.compose.ui.graphics.drawscope.Stroke(.9.dp.toPx())
    onDrawBehind {
      repeat(2) { side ->
        scale(if (side == 1) -1f else 1f, 1f, center) {
          drawPath(rail, if (night) charcoal else metal)
          drawPath(rail, glint)
          drawPath(rail, Color.Black.copy(.63f), style = edge)
        }
      }
    }
  }.padding(horizontal = 18.dp)
}

internal fun Modifier.bladeRidge() = drawWithCache {
  val line = .65.dp.toPx().coerceAtLeast(1f)
  val y = size.height - line * 2
  onDrawBehind {
    drawLine(Color.Black.copy(.36f), Offset(0f, y), Offset(size.width, y), line)
    drawLine(Color.White.copy(.37f), Offset(0f, y + line), Offset(size.width, y + line), line)
  }
}

@Composable
internal fun BladeHeading(title: String, back: () -> Unit) {
  Row(Modifier.fillMaxWidth().statusBarsPadding()
    .background(bladeShade, RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
    .heightIn(min = 60.dp).padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically) {
    AquaTool(R.string.navigate_up, back) { BladeButton('B', Modifier.size(25.dp)) }
    Text(title, Modifier.weight(1f).semantics { heading() }.padding(vertical = 6.dp), color = Color.White,
      maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        shadow = Shadow(Color.Black.copy(.8f), Offset(0f, 2f), 3f)))
  }
}

@Composable
internal fun Modifier.consoleKey(style: Style, pressed: Boolean, active: Boolean): Modifier {
  if (style.custom) return instrument(style, pressed, active)
  if (style == Style.Mobile65) return mobile65Key(pressed || active)
  if (style == Style.S60) return s60Key(pressed || active)
  if (style == Style.Beos) return beKey(pressed || active)
  if (style == Style.Newton) return newtonKey(pressed || active)
  val night = AquaNight
  val shape = RoundedCornerShape(style.radius())
  val brush = when {
    style.classic -> face(style, night, pressed, active)
    style == Style.Palm && pressed -> palmPress
    style == Style.Palm && active -> palmGreen
    style == Style.Palm -> if (night) palmBar else metal
    pressed -> deep
    active -> style.active()
    style == Style.Blades -> if (night) charcoal else metal
    style == Style.Vita -> glassy
    night -> deep
    style == Style.ThreeDS -> tile
    else -> mist
  }
  val rim = when {
    style == Style.Palm -> Color.Black.copy(.46f)
    active || pressed -> style.trim()
    style == Style.Wii -> if (night) Color(0xFF3A93B6) else Color(0xFF7ABEDC)
    style == Style.Vita -> Color(0xFF9CA0B4)
    else -> MaterialTheme.colorScheme.outlineVariant
  }
  if (style == Style.Next) return background(brush).stepEdge(pressed || active)
  return background(brush, shape).border(if (active) 1.5.dp else 1.dp, rim, shape)
}

@Composable
internal fun Modifier.consoleBar(style: Style, title: Boolean): Modifier {
  val dark = AquaNight
  if (style.custom) return epoch(style, title)
  if (style == Style.Mobile65) return mobile65Rule(title)
  if (style == Style.S60) {
    if (title || dark) return s60Rule(title)
    return background(Brush.verticalGradient(listOf(Color.White, Color(0xffdfedff), Color(0xffb3d4fc))))
  }
  if (style == Style.Beos) return beBar(title)
  if (style == Style.Newton) return newtonRule(title)
  if (style == Style.Next) return classicBar(style, title, dark).stepEdge()
  if (style.classic) return classicBar(style, title, dark)
  if (style == Style.Palm) {
    return background(if (title) palmBlue else if (dark) palmDock else metal).palmLine()
  }
  if (style == Style.Blades) {
    if (title) return background(if (LocalBladeMedia.current) marine else blade)
    return background(if (dark) charcoal else metal).bladeRidge()
  }
  return drawWithCache {
    val vita = style == Style.Vita
    val ds = style == Style.ThreeDS
    val top = when {
      vita -> if (title) Color(0xFF242430) else Color(0xFF373849)
      dark -> Color(0xFF2A404D)
      ds -> Color(0xFFF9F9FA)
      else -> Color.White
    }
    val bottom = when {
      vita -> if (title) Color(0xFF6D7083) else Color(0xFF1F202B)
      dark -> Color(0xFF14232E)
      ds -> Color(0xFFE3E7E9)
      else -> Color(0xFFD6E5F0)
    }
    val gradient = if (vita && title) Brush.verticalGradient(0f to Color(0xff191924),
      .19f to Color(0xff343443), .85f to bottom, 1f to Color(0xff48495c))
    else Brush.verticalGradient(listOf(top, bottom))
    val spacing = if (ds) 10.dp.toPx() else 3.dp.toPx()
    val light = if (dark) Color.White.copy(.045f) else Color.Black.copy(.035f)
    val trim = style.trim().copy(if (title && !ds) .84f else .38f)
    val stroke = if (title && !ds) 2.dp.toPx() else 1.dp.toPx()
    onDrawBehind {
      drawRect(gradient)
      if (!vita) {
        var i = 0f
        while (i < size.height) {
          drawLine(light, Offset(0f, i), Offset(size.width, i))
          i += spacing
        }
        if (ds) {
          i = 0f
          while (i < size.width) {
            drawLine(light, Offset(i, 0f), Offset(i, size.height))
            i += spacing
          }
        }
      }
      drawLine(trim, Offset(0f, size.height), Offset(size.width, size.height), stroke)
    }
  }
}

@Composable
internal fun ConsoleTool(style: Style, label: Int, down: Boolean, selected: Boolean, enabled: Boolean,
  content: @Composable () -> Unit,
) {
  val active = down || selected
  val colors = MaterialTheme.colorScheme
  val tint = if (enabled) 1f else .38f
  val ink = if (active) Color.White else colors.onSurface
  val prev = label == R.string.navigate_up || label == R.string.folder_previous || label == R.string.player_back
  val next = label == R.string.folder_next
  val more = label == R.string.more_options || label == R.string.action_more
  val icon = when {
    style == Style.Wii && prev -> R.drawable.wii27_prev_default
    style == Style.Wii && next -> R.drawable.wii27_next_default
    style == Style.Vita && (prev || next) -> R.drawable.vita27_back_button
    style == Style.Vita && more -> R.drawable.vita27_option_button
    else -> null
  }
  val area = Modifier.graphicsLayer {
    alpha = tint
    scaleX = if (down) .91f else 1f
    scaleY = scaleX
  }
  if (style.custom) return Box(area.size(48.dp).instrument(style, down, selected), contentAlignment = Alignment.Center) {
    CompositionLocalProvider(LocalContentColor provides (if (active) Color.White else if (style.collection) style.surface().ink else LocalContentColor.current)) { content() }
  }
  if (style.classic) {
    val key = if (style == Style.Beos || style == Style.Unity || style == Style.Win98) area.size(48.dp).padding(4.dp) else area.size(40.dp, 35.dp)
    if (style == Style.Beos) return Box(key, contentAlignment = Alignment.Center) { BeTool(label, active, content) }
    if (style == Style.S60 || style == Style.Newton) {
      Box(key, contentAlignment = Alignment.Center) {
        if (style == Style.Newton) NewtonTool(label, active, content)
        else Box(Modifier.s60Key(down || selected), contentAlignment = Alignment.Center) {
          CompositionLocalProvider(LocalContentColor provides ink, content = content)
        }
      }
      return
    }
    if (style == Style.Next || style == Style.Mobile65) {
      Box(key.consoleKey(style, down, selected), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides ink, content = content)
      }
      return
    }
    if (style == Style.Luna && !active) {
      val art = when (label) {
        R.string.folder_previous -> "back"
        R.string.folder_next -> "forward"
        R.string.navigate_up -> "up"
        R.string.grid_view -> "grid"
        R.string.list_view -> "list"
        R.string.quick_look -> "pictures"
        R.string.search -> "search"
        R.string.refresh -> "refresh"
        R.string.settings -> "settings"
        R.string.new_folder -> "folders"
        R.string.tabs -> "tabs"
        R.string.recent_opened -> "history"
        R.string.action_delete -> "trash"
        R.string.folder_history -> "folder"
        R.string.action_add_bookmark -> "favorites"
        else -> null
      }
      if (art != null) {
        com.local.filemanager.ui.home.LunaIcon(art, 25.dp, area)
        return
      }
    }
    val color = if (active) Color.White else LocalContentColor.current
    val box = if (active || style == Style.Ios6) key.consoleKey(style, down, selected) else key
    Box(box, contentAlignment = Alignment.Center) {
      CompositionLocalProvider(LocalContentColor provides if (style == Style.Ios6) Color.White else color, content = content)
    }
    return
  }
  if (style == Style.Palm) {
    val key = area.size(40.dp, 36.dp)
    val color = if (active) Color.White else LocalContentColor.current
    Box(if (active) key.background(palmPress, RoundedCornerShape(8.dp)) else key, contentAlignment = Alignment.Center) {
      CompositionLocalProvider(LocalContentColor provides color, content = content)
    }
    return
  }
  if (style == Style.Blades) {
    val button = if (active) area.size(40.dp, 36.dp).background(blade, RoundedCornerShape(8.dp))
      else area.size(40.dp, 36.dp)
    Box(button, contentAlignment = Alignment.Center) {
      val tone = if (active) Color.White else LocalContentColor.current
      CompositionLocalProvider(LocalContentColor provides tone, content = content)
    }
    return
  }
  if (style == Style.Wii && icon != null) {
    Image(androidx.compose.ui.res.painterResource(icon), null, area.size(31.dp))
    return
  }
  val shape = when (style) {
    Style.Vita -> if (prev) RoundedCornerShape(topEnd = 25.dp)
      else if (more) RoundedCornerShape(topStart = 25.dp) else RoundedCornerShape(8.dp)
    Style.Wii -> RoundedCornerShape(50)
    else -> RoundedCornerShape(5.dp)
  }
  val base = if (style == Style.ThreeDS && !active) area.size(38.dp, 36.dp)
    else area.size(if (style == Style.Wii) 38.dp else 42.dp, 36.dp)
      .background(if (active) style.active() else if (style == Style.Vita) glassy else if (AquaNight) deep else mist, shape)
      .border(1.dp, if (active || style == Style.Wii) style.trim() else colors.outlineVariant, shape)
  Box(base, contentAlignment = Alignment.Center) {
    if (icon != null) {
      Image(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(21.dp).graphicsLayer {
        if (next) scaleX = -1f
      }, colorFilter = ColorFilter.tint(Color.White))
    } else CompositionLocalProvider(LocalContentColor provides ink, content = content)
  }
}

@Composable
internal fun ConsoleTitle(style: Style, modifier: Modifier, content: @Composable () -> Unit) {
  if (style == Style.Beos) return Box(modifier) { BeTitle(content) }
  val vita = style == Style.Vita
  val ink = if (style.classic) style.headerInk() else if (style == Style.Blades || style == Style.Palm) Color.White else MaterialTheme.colorScheme.onSurface
  Box(modifier.fillMaxWidth().consoleBar(style, true).heightIn(min = if (vita) 42.dp else 39.dp),
    contentAlignment = if (style == Style.Luna || style == Style.Sense) Alignment.CenterStart else Alignment.Center) {
    if (vita) Canvas(Modifier.align(Alignment.TopEnd).size(27.dp)) {
      val fold = Path().apply {
        moveTo(0f, 0f)
        quadraticTo(size.width * .72f, size.height * .18f, size.width, size.height)
        lineTo(size.width, 0f)
        close()
      }
      drawPath(fold, Brush.linearGradient(listOf(Color(0xFF51AFC5), Color.White, Color(0xFF3887A1))))
    }
    Box(Modifier.padding(horizontal = if (vita) 26.dp else 14.dp, vertical = 6.dp).semantics { heading() }) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(if (style.classic) classicTitle(style) else MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center), content)
      }
    }
  }
}

@Composable
internal fun Immersive(enabled: Boolean) {
  val window = androidx.activity.compose.LocalActivity.current?.window ?: return
  val view = androidx.compose.ui.platform.LocalView.current
  DisposableEffect(enabled, view) {
    val bars = androidx.core.view.WindowCompat.getInsetsController(window, view)
    val mask = androidx.core.view.WindowInsetsCompat.Type.systemBars()
    val behavior = bars.systemBarsBehavior
    if (enabled) {
      bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      bars.hide(mask)
    }
    onDispose {
      if (enabled) {
        bars.show(mask)
        bars.systemBarsBehavior = behavior
      }
    }
  }
}
