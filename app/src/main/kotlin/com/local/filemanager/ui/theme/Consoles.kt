package com.local.filemanager.ui.theme

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style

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
    Style.Vita -> consoleFont(16f, 445, 96f)
    Style.ThreeDS -> consoleFont(72f, 480, 98f)
    else -> consoleFont(97f, 455, 99f)
  }
}

@Composable
internal fun consoleColors(style: Style, dark: Boolean, black: Boolean): ColorScheme {
  val night = dark || style == Style.Vita
  val base = aquaColors(night, black)
  return remember(style, base) {
    val vita = style == Style.Vita
    val ds = style == Style.ThreeDS
    fun tone(v: Long, d: Long, t: Long, w: Long) =
      Color(when { vita -> v; dark -> d; ds -> t; else -> w })
    val ink = tone(0xFFF5FEFF, 0xFFE9F4F7, 0xFF393D43, 0xFF384F5C)
    val quiet = tone(0xFFB6E9FD, 0xFFC1D2D9, 0xFF565D62, 0xFF4A6370)
    val accent = if (ds && dark) Color(0xFF6EE495) else tone(0xFF77F3FF, 0xFF7EDFFF, 0xFF0A713B, 0xFF00658D)
    val paper = if (black) Color.Black else tone(0xFF063759, 0xFF17272F, 0xFFF9FAFB, 0xFFFEFFFF)
    val panel = if (black) Color(0xFF0B1118) else tone(0xFF02436B, 0xFF223640, 0xFFE9EEF0, 0xFFEDF6F9)
    val fill = tone(0xFF075F88, 0xFF25485B, 0xFFC8F6D6, 0xFFBDEFFA)
    val alt = tone(0xFF0C476C, 0xFF20333C, 0xFFF1F4F6, 0xFFF0F8FD)
    val outline = tone(0xFF7CADCC, 0xFF889DA7, 0xFF869590, 0xFF6B9BB1)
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
  Style.Vita -> 12.dp
  Style.ThreeDS -> 7.dp
  else -> 22.dp
}

internal fun Style.trim() = when (this) {
  Style.Vita -> Color(0xFF4FDEF2)
  Style.ThreeDS -> Color(0xFF28C76B)
  else -> Color(0xFF17B6ED)
}

private val marine = Brush.verticalGradient(0f to Color(0xFF279CD0), .46f to Color(0xFF116C9C),
  .5f to Color(0xFF075580), 1f to Color(0xFF0C7CA8))
private val sky = Brush.verticalGradient(0f to Color(0xFF0F96CE), .65f to Color(0xFF026291), 1f to Color(0xFF047DB3))
private val leaf = Brush.verticalGradient(0f to Color(0xFF158758), .7f to Color(0xFF086137), 1f to Color(0xFF108152))
private val mist = Brush.verticalGradient(0f to Color.White, .38f to Color(0xFFF7FCFE),
  .88f to Color(0xFFD8E6EC), 1f to Color.White)
private val tile = Brush.verticalGradient(listOf(Color.White, Color(0xFFEBEFF0), Color(0xFFD5DBDF)))
private val deep = Brush.verticalGradient(listOf(Color(0xFF4A616F), Color(0xFF192F3D)))
private val glassy = Brush.verticalGradient(0f to Color(0xFF267FA2), .47f to Color(0xFF125D82),
  .5f to Color(0xFF0B486D), 1f to Color(0xFF0D5F83))

internal fun Style.active() = when (this) {
  Style.Vita -> marine
  Style.ThreeDS -> leaf
  else -> sky
}

@Composable
internal fun Modifier.consoleKey(style: Style, pressed: Boolean, active: Boolean): Modifier {
  val night = AquaNight
  val shape = RoundedCornerShape(style.radius())
  val brush = when {
    pressed -> deep
    active -> style.active()
    style == Style.Vita -> glassy
    night -> deep
    style == Style.ThreeDS -> tile
    else -> mist
  }
  val rim = when {
    active || pressed -> style.trim()
    style == Style.Wii -> if (night) Color(0xFF3A93B6) else Color(0xFF7ABEDC)
    style == Style.Vita -> Color(0xFF45A1CA)
    else -> MaterialTheme.colorScheme.outlineVariant
  }
  return background(brush, shape).border(if (active) 1.5.dp else 1.dp, rim, shape)
}

@Composable
internal fun Modifier.consoleBar(style: Style, title: Boolean): Modifier {
  val dark = AquaNight
  return drawWithCache {
    val vita = style == Style.Vita
    val ds = style == Style.ThreeDS
    val top = when {
      vita -> if (title) Color(0xFF116795) else Color(0xFF085374)
      dark -> Color(0xFF2A404D)
      ds -> Color(0xFFF9F9FA)
      else -> Color.White
    }
    val bottom = when {
      vita -> if (title) Color(0xFF004262) else Color(0xFF033752)
      dark -> Color(0xFF14232E)
      ds -> Color(0xFFE3E7E9)
      else -> Color(0xFFD6E5F0)
    }
    val gradient = Brush.verticalGradient(listOf(top, bottom))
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
internal fun ConsoleTitle(style: Style, modifier: Modifier, content: @Composable () -> Unit) {
  val vita = style == Style.Vita
  val ink = MaterialTheme.colorScheme.onSurface
  Box(modifier.fillMaxWidth().consoleBar(style, true).heightIn(min = if (vita) 42.dp else 39.dp),
    contentAlignment = if (vita) Alignment.CenterStart else Alignment.Center) {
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
        ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(textAlign = if (vita) TextAlign.Start else TextAlign.Center), content)
      }
    }
  }
}
