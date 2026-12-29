package com.local.filemanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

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

@Composable
fun FileManagerTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  glass: Boolean = false,
  opaque: Boolean = false,
  content: @Composable () -> Unit,
) {
  val base = if (darkTheme) dark else light
  val colors = when {
    !glass -> base
    darkTheme -> base.copy(surface = Color.Black, background = Color.Black,
      surfaceContainer = Color(0xFF1C1C1E), outlineVariant = Color(0xFF3A3A3C))
    else -> base.copy(surface = Color(0xFFF2F2F4), background = Color(0xFFF2F2F4),
      surfaceContainer = Color.White, outlineVariant = Color(0xFFD8D8DC))
  }
  CompositionLocalProvider(LocalGlass provides glass, LocalOpaque provides opaque) {
    MaterialExpressiveTheme(colorScheme = colors, typography = Typography, content = content)
  }
}
