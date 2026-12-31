package com.local.filemanager.ui.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val LocalAqua = staticCompositionLocalOf { false }

internal val AquaType = Typography(
  titleLarge = flex(19, 24, 610, 99f, 0f),
  titleMedium = flex(16, 21, 590, 99f, 0f),
  titleSmall = flex(14, 19, 600, 99f, 0f),
  bodyLarge = flex(15, 21, 450, 98f, 0f),
  bodyMedium = flex(14, 19, 425, 98f, 0f),
  bodySmall = flex(12, 16, 450, 99f, 0f),
  labelLarge = flex(14, 18, 535, 99f, 0f),
  labelMedium = flex(13, 17, 510, 99f, 0f),
  labelSmall = flex(12, 16, 570, 99f, 0f),
)

@Composable
internal fun aquaColors(dark: Boolean, black: Boolean) = remember(dark, black) {
  fun tone(light: Long, night: Long) = Color(if (dark) night else light)
  val paper = if (black) Color.Black else tone(0xFFFFFFFF, 0xFF202124)
  val pane = if (black) Color(0xFF111316) else tone(0xFFEDEDED, 0xFF303236)
  val ink = tone(0xFF191B20, 0xFFF9F9FA)
  val muted = tone(0xFF505762, 0xFFC7CAD0)
  val fill = tone(0xFFCDDEF6, 0xFF2D5077)
  val blue = tone(0xFF1357AB, 0xFF91C4FF)
  val base = if (dark) darkColorScheme() else lightColorScheme()
  base.copy(primary = blue, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
    secondary = blue, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
    tertiary = blue, onTertiary = paper, tertiaryContainer = fill, onTertiaryContainer = ink,
    surface = paper, background = paper, surfaceVariant = pane, surfaceTint = Color.Transparent,
    onSurface = ink, onBackground = ink, onSurfaceVariant = muted, surfaceContainer = pane,
    surfaceContainerLowest = paper, surfaceContainerLow = tone(0xFFF3F6FB, 0xFF292C30),
    surfaceContainerHigh = tone(0xFFDFE5EC, 0xFF3B3E42), surfaceContainerHighest = tone(0xFFD3DCE6, 0xFF434950),
    surfaceBright = paper, surfaceDim = pane, outline = tone(0xFF85878C, 0xFF92969D),
    outlineVariant = tone(0xFFBEC1C5, 0xFF54575C), inverseOnSurface = paper, inverseSurface = ink,
    inversePrimary = fill, error = tone(0xFFAA2418, 0xFFFFA899), onError = paper)
}

internal val AquaNight: Boolean
  @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < .4f

@Composable
internal fun Modifier.alloy(title: Boolean = false): Modifier {
  val dark = AquaNight
  return drawWithCache {
    val top = if (dark) 0xFF626368 else 0xFFE9E9E9
    val mid = if (dark) 0xFF48494D else 0xFFCECECE
    val low = if (dark) 0xFF313235 else 0xFFA8A9AA
    val metal = Brush.verticalGradient(listOf(Color(if (title) top else mid), Color(if (title) mid else low)))
    onDrawBehind {
      drawRect(metal)
      if (title) drawLine(Color.White.copy(.65f), Offset.Zero, Offset(size.width, 0f), 2f)
      else {
        drawLine(Color.White.copy(.44f), Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f))
        drawLine(Color.Black.copy(.6f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f)
      }
    }
  }
}

@Composable
internal fun AquaTitle(title: String, modifier: Modifier = Modifier) {
  val night = AquaNight
  Box(modifier.fillMaxWidth().alloy(true).heightIn(min = 32.dp).padding(horizontal = 10.dp)) {
    Canvas(Modifier.size(54.dp, 16.dp).align(Alignment.CenterStart)) {
      val r = size.height * .39f
      for ((i, tint) in listOf(0xFFF42D23, 0xFFF7A800, 0xFF6AC421).withIndex()) {
        val center = Offset(r + 1.dp.toPx() + i * (size.width - 2 * r - 2.dp.toPx()) / 2, size.height / 2)
        drawCircle(Color.White.copy(.6f), r, center.copy(y = center.y + 1.dp.toPx()))
        drawCircle(Brush.verticalGradient(0f to Color.Black.copy(.9f), .22f to Color(tint),
          .6f to Color(tint), 1f to lerp(Color(tint), Color.White, .68f)), r, center)
        drawCircle(Color.Black.copy(.46f), r, center, style = Stroke(.75.dp.toPx()))
        drawOval(Color.White.copy(.84f), Offset(center.x - r * .52f, center.y - r * .8f),
          androidx.compose.ui.geometry.Size(r * 1.04f, r * .54f))
      }
    }
    Text(title, Modifier.align(Alignment.Center).padding(horizontal = 57.dp).semantics { heading() },
      maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
      style = MaterialTheme.typography.titleSmall.copy(shadow = Shadow(
        if (night) Color.Black else Color.White, Offset(0f, 1.6f), .5f)))
  }
}

@Composable
internal fun AquaBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Row(modifier.fillMaxWidth().alloy().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, content = content)
  }
}

private val aquaShape = RoundedCornerShape(5.dp)
private val pearl = Brush.verticalGradient(0f to Color.White, .49f to Color(0xFFF0F0F0),
  .52f to Color(0xFFDFDFDF), 1f to Color(0xFFFEFEFE))
private val graphite = Brush.verticalGradient(listOf(Color(0xFF6B6D70), Color(0xFF424346)))
private val inset = Brush.verticalGradient(listOf(Color(0xFF585A5E), Color(0xFF88898C)))
internal val aquaBlue = Brush.verticalGradient(0f to Color(0xFF70AEF9), .46f to Color(0xFF2A81EA),
  .5f to Color(0xFF0062D1), 1f to Color(0xFF9DD9FF))

@Composable
internal fun Modifier.bezel(pressed: Boolean = false, active: Boolean = false): Modifier {
  val night = AquaNight
  val brush = when {
    pressed -> inset
    active -> aquaBlue
    night -> graphite
    else -> pearl
  }
  return border(1.dp, Color.Black.copy(.42f), aquaShape).background(brush, aquaShape)
}

@Composable
internal fun AquaButton(
  click: () -> Unit, modifier: Modifier, enabled: Boolean, content: @Composable RowScope.() -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val ink = if (enabled) Color.White else MaterialTheme.colorScheme.onSurface.copy(.45f)
  Box(modifier.heightIn(min = 48.dp).clickable(source, null, enabled, role = Role.Button, onClick = click),
    contentAlignment = Alignment.Center) {
    Row(Modifier.bezel(pressed = down, active = enabled).heightIn(min = 32.dp).padding(horizontal = 16.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
      }
    }
  }
}

@Composable
internal fun AquaTool(
  @StringRes label: Int, click: () -> Unit, enabled: Boolean = true,
  selected: Boolean = false, content: @Composable () -> Unit,
) {
  val title = stringResource(label)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(Modifier.size(48.dp).semantics { contentDescription = title; if (selected) this.selected = true }
    .clickable(source, null, enabled, role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
    Box(Modifier.size(42.dp, 31.dp).bezel(down || selected), contentAlignment = Alignment.Center) {
      val ink = if (down || selected) Color.White else MaterialTheme.colorScheme.onSurface
      CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(.42f), content = content)
    }
  }
}
