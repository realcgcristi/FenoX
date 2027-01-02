package com.local.filemanager.ui.theme

import com.local.filemanager.data.Style
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

private fun monochrome(dark: Boolean) = with(if (dark) darkColorScheme() else lightColorScheme()) {
  fun tone(day: Int, night: Int) = (if (dark) night else day).let { Color(it, it, it) }
  val paper = tone(244, 16)
  val card = tone(255, 32)
  val ink = tone(23, 245)
  val muted = tone(85, 188)
  val fill = tone(225, 58)
  val strong = tone(48, 225)
  copy(
    primary = ink, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
    secondary = strong, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
    tertiary = strong, onTertiary = paper, tertiaryContainer = fill, onTertiaryContainer = ink,
    background = paper, onBackground = ink, surface = paper, onSurface = ink,
    surfaceVariant = fill, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
    surfaceDim = tone(218, 16), surfaceBright = tone(255, 65),
    surfaceContainerLowest = tone(255, 8), surfaceContainerLow = tone(250, 25),
    surfaceContainer = card, surfaceContainerHigh = tone(237, 44), surfaceContainerHighest = fill,
    inverseSurface = ink, inverseOnSurface = paper, inversePrimary = paper,
    error = ink, onError = paper, errorContainer = fill, onErrorContainer = ink,
    outline = tone(110, 150), outlineVariant = tone(210, 77), scrim = Color.Black,
    primaryFixed = Color.LightGray, primaryFixedDim = Color.Gray,
    onPrimaryFixed = Color.Black, onPrimaryFixedVariant = Color.DarkGray,
    secondaryFixed = Color.LightGray, secondaryFixedDim = Color.Gray,
    onSecondaryFixed = Color.Black, onSecondaryFixedVariant = Color.DarkGray,
    tertiaryFixed = Color.LightGray, tertiaryFixedDim = Color.Gray,
    onTertiaryFixed = Color.Black, onTertiaryFixedVariant = Color.DarkGray,
  )
}

private val light = monochrome(false)
private val dark = monochrome(true)
private val black = dark.copy(
  surface = Color.Black, background = Color.Black, surfaceDim = Color.Black,
  surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF090909),
  surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF1C1C1C),
  surfaceContainerHighest = Color(0xFF282828), outlineVariant = Color(0xFF424242),
  onPrimary = Color.Black, onSecondary = Color.Black, onTertiary = Color.Black,
)

internal val LocalDots = staticCompositionLocalOf { false }

private fun matrix(night: Boolean, amoled: Boolean = false) = with(if (amoled) black else if (night) dark else light) {
  val paper = if (amoled) Color.Black else if (night) Color(0xFF1C1C1C) else Color(0xFFF2F2F2)
  val panel = if (amoled) Color(0xFF1C1C1C) else if (night) Color(0xFF292929) else Color(0xFFFCFCFC)
  val ink = if (night) Color(0xFFF2F2F2) else Color(0xFF141414)
  val muted = if (night) Color(0xFFBEBEBF) else Color(0xFF59595C)
  copy(
    primary = ink, onPrimary = paper, onSurface = ink, onBackground = ink, onSurfaceVariant = muted,
    background = paper, surface = paper, surfaceContainer = panel, surfaceContainerLow = panel,
    surfaceContainerHigh = if (amoled) Color(0xFF252525) else if (night) Color(0xFF333333) else Color(0xFFFAFAFA),
    surfaceContainerHighest = if (amoled) Color(0xFF303030) else if (night) Color(0xFF3B3B3B) else Color(0xFFE9E9E9),
    inverseSurface = ink, inverseOnSurface = paper, error = if (night) Color(0xFFFF7773) else Color(0xFFB71317),
    onError = if (night) Color.Black else Color.White,
  )
}

private val dayDots = matrix(false)
private val nightDots = matrix(true)
private val blackDots = matrix(true, true)

private fun glassColors(night: Boolean, amoled: Boolean = false) = with(if (amoled) black else if (night) dark else light) {
  val paper = if (amoled) Color.Black else if (night) Color(0xFF0C0C0E) else Color(0xFFF2F2F6)
  val group = if (night) Color(0xFF1C1C1E) else Color.White
  val ink = if (night) Color.White else Color.Black
  val blue = if (night) Color(0xFF409CFF) else Color(0xFF0068DF)
  val active = if (night) Color(0xFF15395E) else Color(0xFFDCEBFF)
  val fill = if (night) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)
  copy(
    primary = blue, onPrimary = if (night) Color.Black else Color.White,
    primaryContainer = active, onPrimaryContainer = ink,
    secondary = blue, onSecondary = if (night) Color.Black else Color.White,
    secondaryContainer = active, onSecondaryContainer = ink,
    surface = paper, background = paper, onSurface = ink, onBackground = ink,
    surfaceContainer = group, surfaceContainerLow = group, surfaceContainerLowest = group,
    surfaceContainerHigh = if (night) Color(0xFF2C2C2E) else Color(0xFFF7F7FA),
    surfaceContainerHighest = fill, surfaceVariant = fill,
    onSurfaceVariant = if (night) Color(0xFFAEAEB2) else Color(0xFF67676E),
    outline = if (night) Color(0xFF8E8E93) else Color(0xFF909097),
    outlineVariant = if (night) Color(0xFF464649) else Color(0xFFC6C6C8),
    error = if (night) Color(0xFFFF6961) else Color(0xFFC52820),
  )
}

private val dayGlass = glassColors(false)
private val nightGlass = glassColors(true)
private val blackGlass = glassColors(true, true)

private val glassType = Typography.copy(
  displaySmall = flex(34, 41, 700, 99f, 0f),
  titleLarge = flex(20, 25, 600, 99f, 0f),
  titleMedium = flex(17, 22, 600, 98f, 0f),
  titleSmall = flex(15, 20, 600, 98f, 0f),
  bodyLarge = flex(17, 22, 400, 98f, 0f),
  bodyMedium = flex(15, 20, 400, 98f, 0f),
  bodySmall = flex(13, 17, 400, 98f, 0f),
  labelLarge = flex(15, 20, 500, 98f, 0f),
  labelMedium = flex(13, 17, 500, 98f, 0f),
  labelSmall = flex(11, 14, 600, 97f, 0f),
)

@Composable
fun FileManagerTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glass: Boolean = false,
  opaque: Boolean = false,
  amoled: Boolean = false,
  dots: Boolean = false,
  metro: Boolean = false,
  accent: Int = 0,
  aero: Boolean = false,
  tint: Int = 0,
  transparency: Int = 0,
  aqua: Boolean = false,
  console: Style? = null,
  xmb: Boolean = false,
  wave: Int = 0,
  content: @Composable () -> Unit,
) {
  val base = if (darkTheme) dark else light
  val colors = if (console != null) consoleColors(console, darkTheme, amoled)
  else if (aqua) aquaColors(darkTheme, amoled) else if (xmb) xmbColors(darkTheme, amoled, wave)
  else if (aero) aeroColors(darkTheme, amoled) else if (metro) metroColors(darkTheme, amoled, accent) else if (dots) {
    if (amoled) blackDots else if (darkTheme) nightDots else dayDots
  } else if (glass) {
    if (amoled) blackGlass else if (darkTheme) nightGlass else dayGlass
  } else if (amoled) black else base
  CompositionLocalProvider(
    LocalGlassMotion provides (glass && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f),
    LocalGlass provides glass, LocalOpaque provides opaque, LocalDots provides dots, LocalMetro provides metro,
    LocalAqua provides (aqua || console != null), LocalConsole provides console,
    LocalXmb provides xmb, LocalWave provides wave,
    LocalAero provides aero, LocalTint provides tint,
    LocalWindowAlpha provides if (aero) 1f - transparency.coerceIn(0, 25) / 100f else 1f,
  ) {
    val style = console ?: when {
      aqua -> Style.Aqua
      xmb -> Style.Xmb
      aero -> Style.Aero
      metro -> Style.Metro
      dots -> Style.Dots
      glass -> Style.Glass
      else -> Style.Material
    }
    val scale = if (console != null) consoleType(console) else if (aqua) AquaType else if (xmb) MetroType else if (aero) AeroType else if (metro) MetroType else if (dots) DotType else if (glass) glassType else Typography
    MaterialExpressiveTheme(
      colorScheme = colors, shapes = if (xmb) XmbShapes else if (aero || aqua || console != null) AeroShapes else if (metro) MetroShapes else null,
      typography = remember(style, scale) { type(style, scale) }, content = content,
    )
  }
}

@Composable
internal fun DialogBars() {
  val view = LocalView.current
  val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
  SideEffect {
    val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
    WindowCompat.getInsetsController(window, view).apply {
      isAppearanceLightStatusBars = light
      isAppearanceLightNavigationBars = light
    }
  }
}
