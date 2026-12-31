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

internal val Style.dim get() = this == Style.Walkman || this == Style.Ps2 || this == Style.Sense

@Composable
internal fun classicColors(style: Style, dark: Boolean, black: Boolean): androidx.compose.material3.ColorScheme {
  val night = dark || style.dim
  val base = aquaColors(night, black)
  return remember(style, base, night, black) {
    val tint = when (style) {
      Style.Luna -> Color(0xff1952a6)
      Style.Ios6 -> Color(0xff285286)
      Style.Walkman -> Color(0xffd84a00)
      Style.Ps2 -> Color(0xff1649a6)
      else -> Color(0xff536c20)
    }
    val page = when {
      black -> Color.Black
      style == Style.Walkman -> Color(0xff672006)
      style == Style.Ps2 -> Color(0xff010525)
      style == Style.Sense -> Color(0xff101010)
      night -> Color(0xff121922)
      else -> Color.White
    }
    val panel = when (style) {
      Style.Walkman -> Color(0xff8a3109)
      Style.Ps2 -> Color(0xff101b46)
      Style.Sense -> Color(0xff282828)
      Style.Ios6 -> if (night) Color(0xff26303b) else Color(0xffcbd3df)
      else -> if (night) Color(0xff29374b) else Color(0xffece9d8)
    }
    val accent = if (style.dim) style.trim() else if (night) Color(0xff9ecbff) else tint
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
  Style.Luna -> SolidColor(Color(0xff316ac5))
  Style.Ios6 -> focusBlue
  Style.Walkman -> amber
  Style.Ps2 -> focusSea
  else -> focusGreen
}

internal fun face(style: Style, night: Boolean, pressed: Boolean, active: Boolean): Brush = when {
  pressed || active -> classicSelection(style)
  style == Style.Ios6 -> iosKey
  style == Style.Walkman -> amber
  style == Style.Ps2 -> indigo
  night -> carbon
  else -> porcelain
}

internal fun Style.headerInk() = if (this == Style.Walkman) Color(0xff421800) else Color.White

@Composable
internal fun classicTitle(style: Style) = MaterialTheme.typography.titleMedium.copy(
  color = style.headerInk(), textAlign = if (style == Style.Luna || style == Style.Sense) TextAlign.Start else TextAlign.Center,
  fontWeight = when (style) {
    Style.Ps2, Style.Sense -> FontWeight.Normal
    else -> FontWeight.Bold
  }, shadow = when (style) {
    Style.Ps2 -> Shadow(Color(0xff168cff), Offset(0f, 1f), 9f)
    Style.Walkman -> Shadow(Color.White.copy(.65f), Offset(0f, 1f), 1f)
    Style.Ios6 -> Shadow(Color.Black.copy(.6f), Offset(0f, -2f), 1f)
    else -> Shadow(Color.Black.copy(.6f), Offset(1f, 2f), 2f)
  })

internal fun Modifier.classicBar(style: Style, title: Boolean, dark: Boolean) = background(when (style) {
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
