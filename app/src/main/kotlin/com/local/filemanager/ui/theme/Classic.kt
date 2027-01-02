package com.local.filemanager.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode

internal val Style.dim get() = this == Style.Kin || this == Style.Timescape || this == Style.Arena ||
  this == Style.Silica || this == Style.Gear || this == Style.Vim ||
   this == Style.Walkman || this == Style.Ps2 || this == Style.Sense ||
  this == Style.Ps4 || this == Style.Xbox || this == Style.Winamp || this == Style.Holo || this == Style.TouchWiz

internal fun Style.appearance(mode: ThemeMode): ThemeMode = when {
  this == Style.Ps2 -> ThemeMode.Dark
  custom && !dim -> ThemeMode.Light
  (dim || this == Style.Vita) && mode != ThemeMode.Amoled -> ThemeMode.Dark
  else -> mode
}

@Composable
internal fun classicColors(style: Style, dark: Boolean, black: Boolean): androidx.compose.material3.ColorScheme {
  val night = dark || style.dim
  val base = aquaColors(night, black)
  return remember(style, base, night, black) {
    val tint = when (style) {
      Style.TouchWiz -> Color(0xff28607e)
      Style.Winamp -> Color(0xff312f51)
      Style.Xbox -> Color(0xff184400)
      Style.Holo -> Color(0xff006691)
      Style.Win11 -> Color(0xff145ca5)
      Style.Next -> Color(0xff151515)
      Style.Win98 -> Color(0xff000080)
      Style.Switch -> Color(0xff006d71)
      Style.Ps4 -> Color(0xff1366d5)
      Style.Ipod -> Color(0xff185ca8)
      Style.Unity -> Color(0xffae380d)
      Style.Platinum -> Color(0xff343478)
      Style.Luna -> Color(0xff1952a6)
      Style.Ios6 -> Color(0xff285286)
      Style.Walkman -> Color(0xffd84a00)
      Style.Ps2 -> Color(0xff1649a6)
      else -> Color(0xff536c20)
    }
    val page = when {
      black -> Color.Black
      style == Style.TouchWiz -> Color(0xff152839)
      style == Style.Winamp -> Color(0xff171723)
      style == Style.Xbox -> Color(0xff030903)
      style == Style.Holo -> Color(0xff111111)
      style == Style.Ps4 -> Color(0xff073e9e)
      style == Style.Switch -> if (night) Color(0xff2d2d2d) else Color(0xffebebeb)
      style == Style.Unity -> if (night) Color(0xff302f2b) else Color(0xfff2f1f0)
      style == Style.Next -> if (night) Color(0xff181818) else Color(0xffdedede)
      style == Style.Win98 -> if (night) Color(0xff202020) else Color.White
      style == Style.Ipod -> if (night) Color(0xff141517) else Color.White
      !night && style == Style.Win11 -> Color(0xfff5f8fc)
      !night && style == Style.Platinum -> Color(0xffefefef)
      style == Style.Walkman -> Color(0xff672006)
      style == Style.Ps2 -> Color(0xff010525)
      style == Style.Sense -> Color(0xff101010)
      night -> Color(0xff121922)
      else -> Color.White
    }
    val panel = when (style) {
      Style.TouchWiz -> Color(0xff20394a)
      Style.Winamp -> Color(0xff353452)
      Style.Xbox -> Color(0xff11200c)
      Style.Holo -> Color(0xff262626)
      Style.Win11 -> if (night) Color(0xff26292f) else Color(0xffe3eaf3)
      Style.Next -> if (night) Color(0xff3d3d3d) else Color(0xffaaaaaa)
      Style.Win98 -> if (night) Color(0xff424242) else Color(0xffc0c0c0)
      Style.Switch -> if (night) Color(0xff3f3f3f) else Color.White
      Style.Ps4 -> Color(0xff1257b6)
      Style.Ipod -> if (night) Color(0xff2f3134) else Color(0xffe6e9ec)
      Style.Unity -> if (night) Color(0xff454440) else Color(0xffe4e0dc)
      Style.Platinum -> if (night) Color(0xff424242) else Color(0xffcecece)
      Style.Walkman -> Color(0xff8a3109)
      Style.Ps2 -> Color(0xff101b46)
      Style.Sense -> Color(0xff282828)
      Style.Ios6 -> if (night) Color(0xff26303b) else Color(0xffcbd3df)
      else -> if (night) Color(0xff29374b) else Color(0xffece9d8)
    }
    val accent = if (style == Style.Next && night) Color.White else if (style.dim) style.trim() else if (night) Color(0xff9ecbff) else tint
    val selected = lerp(page, if (night) style.trim() else tint, if (night) .23f else .17f)
    val ink = if (night) Color.White else Color(0xff121419)
    val detail = lerp(ink, panel, .24f)
    val divider = lerp(page, ink, .24f)
    return@remember base.copy(primary = accent, onPrimary = page, secondary = accent, onSecondary = page,
      tertiary = accent, onTertiary = page, primaryContainer = selected, secondaryContainer = selected,
      tertiaryContainer = selected, onPrimaryContainer = ink, onSecondaryContainer = ink,
      onTertiaryContainer = ink, background = page, surface = page, onBackground = ink, onSurface = ink,
      inverseSurface = ink, inverseOnSurface = page, onSurfaceVariant = detail, surfaceVariant = panel,
      surfaceContainer = panel, surfaceContainerLow = lerp(page, panel, .36f), surfaceContainerLowest = page,
      surfaceContainerHigh = panel, surfaceContainerHighest = selected, surfaceBright = page, surfaceDim = panel,
      outline = lerp(ink, page, .44f), outlineVariant = divider)
  }
}

private fun vertical(vararg stops: Pair<Float, Long>) =
  Brush.verticalGradient(*stops.map { it.first to Color(it.second) }.toTypedArray())

internal val lunaBlue = vertical(0f to 0xff81aefa, .06f to 0xff2878fc, .17f to 0xff0055e5,
  .52f to 0xff0050dc, .91f to 0xff1669f3, 1f to 0xff003caf)
internal val iosBlue = vertical(0f to 0xffd2dde9, .04f to 0xffa6b8ce, .49f to 0xff8198b6,
  .5f to 0xff758eae, .98f to 0xff536e93, 1f to 0xff2e4667)
internal val iosBlack = vertical(0f to 0xff858585, .03f to 0xff505050, .49f to 0xff242424,
  .5f to 0xff050505, 1f to 0xff000000)
private val iosKey = vertical(0f to 0xff859cb8, .47f to 0xff55729a, .5f to 0xff456389, 1f to 0xff395477)
private val porcelain = vertical(0f to 0xffffffff, .7f to 0xfff3f1e9, .93f to 0xffe6e2d6, 1f to 0xffc3b9a2)
private val orange = vertical(0f to 0xffffe66b, .08f to 0xffffb732, .62f to 0xffff8420, 1f to 0xffed6706)
private val amber = vertical(0f to 0xffcc4d03, .4f to 0xffaa3903, 1f to 0xff87270a)
private val carbon = vertical(0f to 0xff505050, .06f to 0xff343434, .51f to 0xff262626,
  .52f to 0xff1d1d1d, 1f to 0xff0a0a0a)
private val indigo = Brush.horizontalGradient(listOf(Color(0xff020424), Color(0xff172d70), Color(0xff01031e)))
private val focusBlue = vertical(0f to 0xff5b9efb, .08f to 0xff388af9, .97f to 0xff0054cf, 1f to 0xff00387d)
private val focusSea = Brush.horizontalGradient(listOf(Color(0xff153d92), Color(0xff175885), Color(0xff102161)))
private val focusGreen = vertical(0f to 0xff688e23, 1f to 0xff324d09)

internal fun classicSelection(style: Style): Brush = when (style) {
  Style.TouchWiz -> vertical(0f to 0xff287ebd, 1f to 0xff155688)
  Style.Holo -> SolidColor(Color(0xff007cae))
  Style.Winamp -> SolidColor(Color(0xff03008a))
  Style.Xbox -> vertical(0f to 0xff659718, .56f to 0xff336900, 1f to 0xff204b03)
  Style.Switch -> SolidColor(Color(0xff007175))
  Style.Ps4 -> vertical(0f to 0xff2a78cf, 1f to 0xff00428d)
  Style.Ipod -> vertical(0f to 0xff66baff, .07f to 0xff4aa8fa, .96f to 0xff106ed0, 1f to 0xff06519b)
  Style.Unity -> vertical(0f to 0xffe85b2a, 1f to 0xffb6390e)
  Style.Beos -> SolidColor(Color(0xff245dad))
  Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
  Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> SolidColor(style.surface().focus)
  Style.Mobile65 -> mobile65Selection()
  Style.S60 -> s60Selection()
  Style.Newton -> SolidColor(NewtonInk)
  Style.Next -> SolidColor(Color(0xff222222))
  Style.Win98,
  Style.Platinum -> SolidColor(Color(0xff000080))
  Style.Win11 -> SolidColor(Color(0xff005a9e))
  Style.Luna -> SolidColor(Color(0xff316ac5))
  Style.Ios6 -> focusBlue
  Style.Walkman -> amber
  Style.Ps2 -> focusSea
  else -> focusGreen
}

internal fun face(style: Style, night: Boolean, pressed: Boolean, active: Boolean): Brush = when {
  pressed || active -> classicSelection(style)
  style == Style.Holo -> SolidColor(Color(0xff383838))
  style == Style.Winamp -> vertical(0f to 0xff929abe, .08f to 0xff565876, .88f to 0xff303349, 1f to 0xff171825)
  style == Style.TouchWiz -> vertical(0f to 0xff51758d, 1f to 0xff22425d)
  style == Style.Xbox -> vertical(0f to 0xff38601c, 1f to 0xff13220a)
  style == Style.Next -> SolidColor(if (night) Color(0xff444444) else Color(0xffaaaaaa))
  style == Style.Win98 -> SolidColor(if (night) Color(0xff424242) else Color(0xffc0c0c0))
  style == Style.Ps4 -> SolidColor(Color(0xff1657ae))
  style == Style.Switch -> SolidColor(if (night) Color(0xff444444) else Color.White)
  style == Style.Ipod -> if (night) carbon else vertical(0f to 0xffffffff, 1f to 0xffd0d4db)
  style == Style.Unity -> if (night) carbon else vertical(0f to 0xfffbfbfa, 1f to 0xffdad8d4)
  style == Style.Platinum -> if (night) carbon else vertical(0f to 0xffffffff, .09f to 0xffe7e7e7, .93f to 0xffbbbbbb, 1f to 0xff5d5d5d)
  style == Style.Win11 -> SolidColor(if (night) Color(0xff323337) else Color.White)
  style == Style.Ios6 -> iosKey
  style == Style.Walkman -> amber
  style == Style.Ps2 -> indigo
  night -> carbon
  else -> porcelain
}

@Composable
internal fun Style.headerInk() = when (this) {
  Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
  Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> surface().heading
  Style.Walkman -> Color(0xff421800)
  Style.Beos, Style.Newton, Style.Ipod, Style.Switch, Style.Platinum, Style.Win11 -> MaterialTheme.colorScheme.onSurface
  Style.Xbox -> Color(0xffc4ff7b)
  Style.Winamp -> Color(0xfffaf8ca)
  else -> Color.White
}

@Composable
internal fun classicTitle(style: Style) = MaterialTheme.typography.titleMedium.copy(
  color = style.headerInk(), textAlign = if (style == Style.Luna || style == Style.Sense || style == Style.Holo || style == Style.Win11 || style == Style.TouchWiz) TextAlign.Start else TextAlign.Center,
  fontWeight = when (style) {
    Style.Ps2, Style.Sense -> FontWeight.Normal
    else -> FontWeight.Bold
  }, shadow = when (style) {
    Style.Beos, Style.S60, Style.Mobile65, Style.Newton, Style.Next, Style.Win11, Style.Holo, Style.Platinum, Style.Switch, Style.Ipod, Style.Ps4 -> null
    Style.Ps2 -> Shadow(Color(0xff168cff), Offset(0f, 1f), 9f)
    Style.Walkman -> Shadow(Color.White.copy(.65f), Offset(0f, 1f), 1f)
    Style.Ios6 -> Shadow(Color.Black.copy(.6f), Offset(0f, -2f), 1f)
    else -> Shadow(Color.Black.copy(.6f), Offset(1f, 2f), 2f)
  })

internal fun Modifier.classicBar(style: Style, title: Boolean, dark: Boolean) = background(when (style) {
  Style.Holo -> SolidColor(if (title) Color(0xff222222) else Color(0xff171717))
  Style.TouchWiz -> vertical(0f to 0xff317baa, .07f to 0xff285f84, .96f to 0xff163951, 1f to 0xff101f2a)
  Style.Winamp -> vertical(0f to 0xff6a6b93, .12f to 0xff242245, .5f to 0xff3f4060, .89f to 0xff1a1b37, 1f to 0xff77768c)
  Style.Xbox -> Brush.horizontalGradient(listOf(Color(0xff0e2307), Color(0xff284314), Color(0xff0e2307)))
  Style.Win11 -> SolidColor(if (dark) Color(0xff22252c) else Color(0xffe4edf8))
  Style.Next -> SolidColor(if (title) Color.Black else if (dark) Color(0xff3d3d3d) else Color(0xffaaaaaa))
  Style.Win98 -> if (title) Brush.horizontalGradient(listOf(Color(0xff000080), Color(0xff1084d0)))
    else SolidColor(if (dark) Color(0xff3a3a3a) else Color(0xffc0c0c0))
  Style.Switch -> SolidColor(if (dark) Color(0xff2d2d2d) else Color(0xffebebeb))
  Style.Ps4 -> vertical(0f to 0xff05317c, 1f to 0xff0748a8)
  Style.Ipod -> if (dark) carbon else vertical(0f to 0xffffffff, .96f to 0xffc2c6cb, 1f to 0xff85888b)
  Style.Unity -> vertical(0f to 0xff565550, 1f to 0xff3c3b37)
  Style.Platinum -> if (dark) carbon else vertical(0f to 0xfffbfbfb, .06f to 0xffdedede, .94f to 0xffc7c7c7, 1f to 0xff707070)
  Style.Luna -> if (title) lunaBlue else if (dark) carbon else SolidColor(Color(0xffece9d8))
  Style.Ios6 -> if (title) iosBlue else if (dark) iosBlack else vertical(0f to 0xfffcfcfe, .08f to 0xffd3dbe6, 1f to 0xff9eafc5)
  Style.Ps2 -> indigo
  Style.Walkman -> if (title) orange else amber
  else -> carbon
}).palmLine()

internal fun Modifier.pinstripe(dark: Boolean) = drawWithCache {
  val line = if (dark) Color(0xff303640) else Color(0xffc5ceda)
  val fill = if (dark) Color(0xff272d37) else Color(0xffccd4df)
  val step = 5.dp.toPx()
  val stroke = 1.dp.toPx()
  onDrawBehind {
    drawRect(fill)
    var x = 0f
    while (x < size.width) {
      drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
      x += step
    }
  }
}

@Composable
internal fun ClassicSwitch(style: Style, checked: Boolean) {
  if (style == Style.Beos) return BeMark(checked)
  if (style == Style.Newton) return NewtonMark(checked)
  if (style == Style.Win11 || style == Style.Xbox) {
    val thumb by animateDpAsState(if (checked) 21.dp else 0.dp,
      if (LocalMotion.current) tween(138) else snap(), label = "toggle")
    val shade = if (checked) style.trim() else MaterialTheme.colorScheme.outline
    Box(Modifier.size(42.dp, 21.dp).background(if (checked) shade else Color.Transparent, CircleShape)
      .border(1.dp, shade, CircleShape).padding(4.dp)) {
      Box(Modifier.offset { IntOffset(thumb.roundToPx(), 0) }.size(13.dp)
        .background(if (!checked) shade else if (style == Style.Xbox) Color.Black else Color.White, CircleShape))
    }
    return
  }
  if (style == Style.Holo || style == Style.TouchWiz || style == Style.Ps2) {
    val slider by animateDpAsState(if (checked) 28.dp else 0.dp, if (LocalMotion.current) tween(128) else snap(), label = "slider")
    val shape = RoundedCornerShape(if (style == Style.TouchWiz) 4.dp else 0.dp)
    Box(Modifier.size(60.dp, 29.dp).background(Color(0xff101010), shape).border(1.dp, Color(0xff4a4b4c), shape).padding(2.dp)) {
      Box(Modifier.offset { IntOffset(slider.roundToPx(), 0) }.size(28.dp, 25.dp)
        .background(if (checked) style.trim() else Color(0xff696a6c), shape)
        .border(1.dp, Color.White.copy(.28f), shape), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
          repeat(3) { Spacer(Modifier.size(1.dp, 11.dp).background(Color.Black.copy(.35f))) }
        }
      }
    }
    return
  }
  val ios = style == Style.Ios6
  val rail = if (ios) CircleShape else RoundedCornerShape(3.dp)
  val travel by animateDpAsState(if (checked) 27.dp else 0.dp,
    if (LocalMotion.current) tween(150) else snap(), label = "toggle")
  val silver = remember { vertical(0f to 0xffe4e6eb, .65f to 0xffffffff, 1f to 0xffc1c6cd) }
  val track = if (checked) style.active() else if (ios) silver else carbon
  Box(Modifier.size(57.dp, 30.dp).background(track, rail).border(1.dp, Color.Black.copy(.5f), rail).padding(2.dp)) {
    Box(Modifier.offset { IntOffset(travel.roundToPx(), 0) }.size(26.dp)
      .background(silver, rail).border(.7.dp, Color.Black.copy(.52f), rail))
  }
}
