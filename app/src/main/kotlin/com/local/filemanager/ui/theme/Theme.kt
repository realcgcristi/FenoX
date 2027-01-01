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
  val paper = if (darkTheme) Color(0xFF0B0D10) else Color(0xFFE6E9ED)
  val colors = if (console != null) consoleColors(console, darkTheme, amoled)
  else if (aqua) aquaColors(darkTheme, amoled) else if (xmb) xmbColors(darkTheme, amoled, wave)
  else if (aero) aeroColors(darkTheme, amoled) else if (metro) metroColors(darkTheme, amoled, accent) else if (dots) {
    if (amoled) blackDots else if (darkTheme) nightDots else dayDots
  } else if (amoled) black else if (glass) base.copy(
    surface = paper, background = paper,
    surfaceContainer = if (darkTheme) Color(0xFF24262A) else Color.White,
    outlineVariant = if (darkTheme) Color(0xFF494C51) else Color(0xFFCFD3D7),
    onSurfaceVariant = if (darkTheme) Color(0xFFC5C8CD) else Color(0xFF45494F),
  ) else base
  CompositionLocalProvider(
    LocalGlassMotion provides (glass && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f),
    LocalGlass provides glass, LocalOpaque provides opaque, LocalDots provides dots, LocalMetro provides metro,
    LocalAqua provides (aqua || console != null), LocalConsole provides console,
    LocalXmb provides xmb, LocalWave provides wave,
    LocalAero provides aero, LocalTint provides tint,
    LocalWindowAlpha provides if (aero) 1f - transparency.coerceIn(0, 25) / 100f else 1f,
  ) {
    MaterialExpressiveTheme(
      colorScheme = colors, shapes = if (xmb) XmbShapes else if (aero || aqua || console != null) AeroShapes else if (metro) MetroShapes else null,
      typography = if (console != null) consoleType(console) else if (aqua) AquaType else if (xmb) MetroType else if (aero) AeroType else if (metro) MetroType else if (dots) DotType else Typography, content = content,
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
