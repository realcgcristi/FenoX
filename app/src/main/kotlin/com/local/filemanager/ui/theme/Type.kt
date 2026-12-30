package com.local.filemanager.ui.theme

import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.local.filemanager.R

private fun flex(size: Int, line: Int, weight: Int, width: Float, roundness: Float): TextStyle {
  val family = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
      setOf(weight, 400, 500, 600, 700).map { value ->
        Font(
          R.font.google_sans_flex,
          weight = FontWeight(value),
          variationSettings = FontVariation.Settings(
            FontVariation.weight(value),
            FontVariation.width(width),
            FontVariation.opticalSizing(size.sp),
            FontVariation.Setting("ROND", roundness),
          ),
        )
      },
    )
  } else {
    FontFamily.SansSerif
  }
  return TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
  )
}

private val body = flex(16, 24, 440, 99f, 10f)

val Typography = Typography(
  fontFamily = requireNotNull(body.fontFamily),
  displayLarge = flex(57, 64, 650, 104f, 65f),
  displayMedium = flex(45, 52, 650, 104f, 65f),
  displaySmall = flex(36, 44, 650, 104f, 65f),
  headlineLarge = flex(32, 40, 620, 102f, 55f),
  headlineMedium = flex(28, 36, 620, 102f, 55f),
  headlineSmall = flex(24, 32, 600, 102f, 50f),
  titleLarge = flex(22, 28, 570, 100f, 35f),
  titleMedium = flex(16, 24, 540, 100f, 30f),
  titleSmall = flex(14, 20, 550, 100f, 30f),
  bodyLarge = body,
  bodyMedium = flex(14, 20, 440, 99f, 10f),
  bodySmall = flex(12, 16, 450, 99f, 10f),
  labelLarge = flex(14, 20, 560, 98f, 25f),
  labelMedium = flex(13, 18, 540, 97f, 20f),
  labelSmall = flex(12, 16, 520, 96f, 15f),
)

internal val DotType = Typography.copy(
  headlineLarge = flex(32, 38, 510, 100f, 0f),
  headlineMedium = flex(28, 34, 510, 100f, 0f),
  headlineSmall = flex(24, 30, 510, 100f, 0f),
  titleLarge = flex(22, 28, 500, 101f, 0f),
  titleMedium = flex(16, 22, 530, 100f, 0f),
  titleSmall = flex(14, 20, 520, 99f, 0f),
  bodySmall = flex(12, 16, 440, 97f, 0f).copy(fontFeatureSettings = "tnum"),
  labelLarge = flex(14, 20, 520, 98f, 0f).copy(fontFeatureSettings = "tnum"),
)
