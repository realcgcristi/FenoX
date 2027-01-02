package com.local.filemanager.ui.theme

import com.local.filemanager.data.Style
import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.local.filemanager.R

internal fun flex(size: Int, line: Int, weight: Int, width: Float, roundness: Float): TextStyle {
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

private val geist = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
  FontFamily(listOf(400, 450, 500, 550, 600, 700).map { weight ->
    Font(R.font.geist, weight = FontWeight(weight),
      variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
  })
} else FontFamily(Font(R.font.geist))

private fun type(size: Int, line: Int, weight: Int = 400) = TextStyle(
  fontFamily = geist, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight),
  fontFeatureSettings = "tnum",
)

internal val DotType = Typography(
  fontFamily = geist,
  displayLarge = type(57, 64),
  displayMedium = type(45, 50),
  displaySmall = type(36, 42),
  headlineLarge = type(32, 38),
  headlineMedium = type(28, 34),
  headlineSmall = type(24, 30),
  titleLarge = type(22, 28, 450),
  titleMedium = type(16, 22, 500),
  titleSmall = type(14, 20, 500),
  bodyLarge = type(16, 24),
  bodyMedium = type(14, 20),
  bodySmall = type(12, 16),
  labelLarge = type(14, 20, 500),
  labelMedium = type(13, 18, 500),
  labelSmall = type(12, 16, 500),
)

private fun family(regular: Int, bold: Int? = null, light: Int? = null) = FontFamily(buildList {
  add(Font(regular))
  if (bold != null) add(Font(bold, FontWeight.Bold))
  if (light != null) add(Font(light, FontWeight.Light))
})

private val segoe = family(R.font.segoe, R.font.segoeb, R.font.segoel)
private val helvetica = family(R.font.helvetica, R.font.helveticab, R.font.helvetical)
private val tahoma = family(R.font.tahoma, R.font.tahomab)
private val sony = family(R.font.sst, R.font.sstb, R.font.sstl)
private val lucida = family(R.font.lucida, R.font.lucidab)

internal fun face(style: Style): FontFamily = when (style) {
  Style.Material -> requireNotNull(body.fontFamily)
  Style.Dots -> geist
  Style.Glass -> family(R.font.sf, R.font.sfb)
  Style.Aero, Style.Metro, Style.Kin, Style.Blades, Style.Courier -> segoe
  Style.Luna, Style.Mobile65 -> tahoma
  Style.Win11 -> family(R.font.segvar, R.font.segvarb, R.font.segvarl)
  Style.Win98, Style.Winamp -> family(R.font.ms98, R.font.ms98b)
  Style.Ps2, Style.Xmb, Style.Vita, Style.Walkman, Style.Ps4 -> sony
  Style.ThreeDS -> family(R.font.seurat)
  Style.Wii, Style.Switch -> family(R.font.rodin)
  Style.Palm -> family(R.font.palm)
  Style.Gear -> family(R.font.gear)
  Style.TouchWiz -> family(R.font.samsung)
  Style.Silica -> family(R.font.sail)
  Style.Timescape, Style.Sense -> family(R.font.droid)
  Style.Holo, Style.Inbox -> family(R.font.roboto, R.font.robotob)
  Style.Tape, Style.Pebble, Style.Garmin -> family(R.font.pebble, R.font.pebbleb)
  Style.Vim -> family(R.font.jetbrains)
  Style.S60 -> family(R.font.nokia)
  Style.Platinum -> family(R.font.chicago)
  Style.Aqua, Style.Newton -> lucida
  Style.Ipod -> family(R.font.myriad)
  Style.Ios6, Style.Next, Style.Beos, Style.Fsn, Style.Risc, Style.Arena -> helvetica
  Style.Unity -> family(R.font.ubuntu31)
  Style.Xbox -> family(R.font.xbox30)
}

internal fun letter(style: Style, size: Int, line: Int, weight: Int) = TextStyle(
  fontFamily = face(style), fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight),
)

internal fun type(style: Style, base: Typography): Typography {
  if (style == Style.Material || style == Style.Dots) return base
  val font = face(style)
  fun TextStyle.change() = copy(fontFamily = font)
  return with(base) {
    copy(
      displayLarge = displayLarge.change(), displayMedium = displayMedium.change(), displaySmall = displaySmall.change(),
      headlineLarge = headlineLarge.change(), headlineMedium = headlineMedium.change(), headlineSmall = headlineSmall.change(),
      titleLarge = titleLarge.change(), titleMedium = titleMedium.change(), titleSmall = titleSmall.change(),
      bodyLarge = bodyLarge.change(), bodyMedium = bodyMedium.change(), bodySmall = bodySmall.change(),
      labelLarge = labelLarge.change(), labelMedium = labelMedium.change(), labelSmall = labelSmall.change(),
    )
  }
}
