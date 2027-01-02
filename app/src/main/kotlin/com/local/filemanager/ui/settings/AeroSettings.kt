package com.local.filemanager.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.ui.browser.CustomizeToolbar
import com.local.filemanager.ui.browser.KeyboardHelp
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.icons.AeroIcon
import com.local.filemanager.ui.theme.*
import java.text.NumberFormat
import kotlin.math.roundToInt

private val gloss = Brush.verticalGradient(
  0f to Color.White.copy(.76f), .45f to Color.White.copy(.29f),
  .47f to Color.White.copy(.02f), 1f to Color.White.copy(.42f),
)

@Composable
internal fun Sample(style: Style, tint: Color, framed: Boolean = true) {
  val alpha = LocalWindowAlpha.current
  val color = when (style) {
    Style.TouchWiz -> Color(0xff28607e)
    Style.Winamp -> Color(0xff312f51)
    Style.Xbox -> Color(0xff184400)
    Style.Holo -> Color(0xff006691)
    Style.Win11 -> Color(0xff145ca5)
    Style.Win98 -> Color(0xff008080)
    Style.Switch -> Color(0xffebebeb)
    Style.Ps4 -> Color(0xff073e9e)
    Style.Ipod -> Color(0xffb7bcc1)
    Style.Beos -> Color(0xff336698)
    Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
    Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> style.surface().page
    Style.Mobile65 -> Color(0xff12234d)
    Style.S60 -> Color(0xff0752b6)
    Style.Newton -> Color(0xffc7d4a9)
    Style.Next -> Color(0xff777777)
    Style.Unity -> Color(0xff5a1640)
    Style.Platinum -> Color(0xff343478)
    Style.Luna -> Color(0xff225ce0)
    Style.Ios6 -> Color(0xff617795)
    Style.Walkman -> Color(0xfff8750d)
    Style.Ps2 -> Color(0xff021952)
    Style.Sense -> Color(0xff252525)
    Style.Vita -> Color(0xFF1152CF)
    Style.ThreeDS -> Color(0xFF4AAC59)
    Style.Blades -> Color(0xFF7CC958)
    Style.Palm -> Color(0xFF486231)
    Style.Wii -> Color(0xFF18ABE7)
    Style.Aqua -> Color(0xFF719DBC)
    Style.Xmb -> waves.first()
    Style.Aero -> tint
    Style.Metro -> MetroBlue
    Style.Dots -> Color(0xFF383838)
    Style.Material -> Color(0xFFBEC1C7)
    Style.Glass -> Color(0xFF8A96B2)
  }
  val frame = if (framed) Modifier.size(86.dp, 62.dp)
    else Modifier.size(60.dp, 40.dp).border(1.dp, Color(0x409198A3), RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))
  val preview = when (style) {
    Style.Luna -> R.drawable.wide_luna
    Style.Ios6 -> R.drawable.wide_ios6
    Style.Walkman -> R.drawable.wide_walkman
    Style.Ps2 -> R.drawable.wide_ps2
    Style.TouchWiz -> R.drawable.wide_touchwiz
    Style.Winamp -> R.drawable.wide_winamp
    Style.Xbox -> R.drawable.wide_xbox
    Style.Holo -> R.drawable.wide_holo
    Style.Win11 -> R.drawable.wide_win11
    Style.Platinum -> R.drawable.wide_platinum
    Style.Win98 -> R.drawable.wide_win98
    Style.Switch -> R.drawable.wide_switch
    Style.Ps4 -> R.drawable.wide_ps4
    Style.Ipod -> R.drawable.wide_ipod
    Style.Unity -> R.drawable.wide_unity
    Style.Sense -> R.drawable.wide_sense
    else -> null
  }?.let { ImageBitmap.imageResource(it) }
  Canvas(frame) {
    withTransform({
      if (framed) scale(size.width / 86f, size.height / 62f, Offset.Zero)
      else {
        scale(size.width / 70f, size.height / 46f, Offset.Zero)
        translate(-13f, -3f)
      }
    }) {
      val origin = Offset(13f, 3f)
      val screen = Size(70f, 46f)
      val ink = Color(0xFF222733)
      fun tile(x: Float, y: Float, w: Float, h: Float, paint: Color, r: Float = 0f) {
        drawRoundRect(paint, Offset(x, y), Size(w, h), CornerRadius(r))
      }
      tile(14f, 5f, 70f, 46f, Color.Black.copy(.18f), 2f)
      tile(12f, 2f, 72f, 48f, Color(0xFF52617A), 1f)
      when (style) {
        Style.Beos -> {
          drawRect(color, origin, screen)
          tile(57f, 4f, 25f, 7f, Color.LightGray)
          tile(23f, 12f, 23f, 6f, Color(0xffffcc00))
          tile(22f, 18f, 45f, 24f, ink)
          tile(23f, 19f, 43f, 22f, Color.White)
          tile(23f, 19f, 43f, 5f, Color.LightGray)
          repeat(3) { i -> tile(26f + 12f * i, 28f, 8f, 6f, Color(0xff77a3ce)) }
        }
        Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
        Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> {
          val p = style.surface()
          drawRect(color, origin, screen)
          tile(13f, 3f, 70f, 9f, p.bar)
          tile(18f, 7f, 25f, 2f, p.heading)
          if (style == Style.Gear) repeat(8) {
            val a = it * Math.PI / 4
            drawCircle(p.accent, 3.5f, Offset(48f + kotlin.math.cos(a).toFloat() * 14, 30f + kotlin.math.sin(a).toFloat() * 14))
          } else repeat(4) { i ->
            tile(14f, 13f + i * 9f, 68f, 8f, p.panel)
            drawCircle(p.accent, 3f, Offset(20f, 17f + i * 9f))
            tile(27f, 16f + i * 9f, 21f + 6f * (i % 3), 2f, p.ink)
          }
        }
        Style.Mobile65 -> {
          drawRect(color, origin, screen)
          tile(13f, 3f, 70f, 6f, ink)
          tile(16f, 5f, 6f, 3f, Color(0xff72ceff))
          tile(13f, 21f, 70f, 9f, Color(0xff5485aa))
          repeat(5) { i -> tile(20f, 11f + i * 7f, if (i == 2) 32f else 17f, 2f, Color.White) }
          tile(13f, 43f, 70f, 6f, Color(0xff172546))
        }
        Style.S60 -> {
          drawRect(color, origin, screen)
          tile(14f, 10f, 68f, 32f, Color(0xffe6eefb))
          repeat(9) { i ->
            tile(24f + 20f * (i % 3), 13f + 10f * (i / 3), 8f, 6f,
              if (i % 2 == 0) color else Color(0xffec8c1d), 1f)
          }
          tile(16f, 45f, 13f, 1.5f, Color.White)
          tile(67f, 45f, 13f, 1.5f, Color.White)
        }
        Style.Newton -> {
          drawRect(color, origin, screen)
          tile(13f, 3f, 70f, 5f, ink)
          tile(50f, 5f, 30f, 5f, color, 2f)
          tile(17f, 11f, 61f, 1f, ink)
          repeat(4) { i ->
            tile(18f, 15f + 6f * i, 4f, 4f, ink)
            tile(24f, 16f + 6f * i, 23f - 3f * i, 1.6f, ink)
          }
          tile(13f, 40f, 70f, 9f, ink.copy(.34f))
          repeat(7) { i -> drawCircle(color, 3f, Offset(18f + i * 10, 44f)) }
        }
        Style.Next -> {
          tile(13f, 3f, 70f, 46f, color)
          tile(16f, 6f, 54f, 40f, Color.LightGray)
          tile(16f, 6f, 54f, 4f, Color.Black)
          tile(35f, 8f, 14f, 1f, Color.White)
          repeat(4) { i ->
            tile(72f, 5f + 9f * i, 9f, 9f, Color.LightGray)
            tile(74f, 7f + 9f * i, 5f, 5f, Color.DarkGray)
          }
          repeat(3) { i ->
            tile(19f + i * 10, 12f, 6f, 5f, Color.DarkGray)
            tile(18f + i * 17, 21f, 16f, 23f, Color.White)
            repeat(4) { j -> tile(20f + i * 17, 23f + j * 4f, 9f, 1.5f, ink) }
          }
        }
        Style.Vita -> {
          drawRect(Brush.linearGradient(listOf(Color(0xFF071453), color, Color(0xFF20ACFD))), origin, screen)
          val tones = listOf(0xFF2BB5F3, 0xFFF56827, 0xFF91C333, 0xFFF4AE27, 0xFFCA60CC)
          for (i in 0..8) {
            val p = Offset(28f + i % 3 * 18f - (i / 3 % 2) * 5, 12f + i / 3 * 14f)
            drawCircle(Color(tones[i % 5]), 6.5f, p)
            drawCircle(Color.White.copy(.65f), 3f, p - Offset(1f, 2f))
          }
        }
        Style.ThreeDS -> {
          tile(13f, 3f, 70f, 46f, Color(0xFFE5E9EC))
          tile(13f, 3f, 70f, 17f, Color.White)
          tile(41f, 6f, 14f, 11f, Color(0xFF62B6F9), 2f)
          for (i in 0..4) {
            val left = 17f + i * 12.5f
            if (i == 1) tile(left - 1.5f, 24.5f, 13f, 13f, color, 3f)
            tile(left, 26f, 10f, 10f, Color.White, 2f)
            drawCircle(if (i % 2 == 0) Color(0xFFFF8B4F) else Color(0xFF339DDA), 3f, Offset(left + 5f, 31f))
          }
          tile(30f, 41f, 36f, 5f, Color.White, 3f)
        }
        Style.Blades -> {
          tile(13f, 3f, 70f, 46f, Color(0xff888888))
          tile(23f, 3f, 45f, 46f, Color(0xff51903b), 2f)
          tile(24f, 10f, 43f, 32f, color, 3f)
          for (x in listOf(14f, 19f, 69f, 74f, 79f)) {
            tile(x, 3f, 4f, 46f, Color(0xffe6e5e5), 1.5f)
            tile(x, 13f, 2.7f, 20f, if (x == 19f) color else Color(0xffacabad), 1f)
          }
          repeat(4) { i ->
            tile(27f, 13f + i * 6f, 34f, 4f, Color.White.copy(if (i == 0) .68f else .14f))
            tile(29f, 14f + i * 6f, 17f - i * 2f, 2f, ink.copy(.72f))
          }
          drawCircle(Color(0xff88e95f), 1.9f, Offset(62f, 45f))
          drawCircle(Color(0xffe13c34), 1.9f, Offset(56f, 45f))
        }
        Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity -> {
          tile(13f, 3f, 70f, 46f, Color.Black)
          if (preview != null) drawImage(preview, dstOffset = IntOffset(13, 10), dstSize = IntSize(70, 32),
            filterQuality = FilterQuality.Medium)
        }
        Style.Palm -> {
          tile(13f, 3f, 70f, 46f, color)
          drawCircle(Color(0xffdd652e), 19f, Offset(49f, 25f))
          tile(13f, 3f, 70f, 5f, Color.Black)
          tile(17f, 4f, 15f, 3f, Color.DarkGray, 1f)
          tile(33f, 10f, 30f, 27f, Color.White.copy(.91f), 3f)
          tile(33f, 10f, 30f, 6f, Color(0xff474a4a), 2f)
          repeat(3) { i ->
            tile(36f, 19f + i * 6f, 4f, 4f, Color(0xff369cd2), 1f)
            tile(42f, 20f + i * 6f, 17f - 2f * i, 2f, ink.copy(.72f))
          }
          tile(15f, 39f, 66f, 9f, ink.copy(.64f), 4f)
          listOf(0xfff5cc5a, 0xff86bf57, 0xffe6f4ff, 0xffff9757, 0xffb1b1b1).forEachIndexed { i, c ->
            drawCircle(Color(c), 3.2f, Offset(24f + i * 12f, 43.5f))
          }
        }
        Style.Wii -> {
          tile(13f, 3f, 70f, 46f, Color(0xFFEEF1F2))
          for (i in 0..11) {
            val left = 17f + i % 4 * 16f
            val top = 7f + i / 4 * 10f
            tile(left, top, 14f, 9f, Color(0xFFADB8BE), 2f)
            tile(left + 1f, top + 1f, 12f, 7f, if (i == 0 || i == 6) color else Color.White, 2f)
          }
          tile(13f, 40f, 70f, 1f, color)
          drawCircle(color, 4f, Offset(74f, 42f))
          tile(16f, 39f, 12f, 6f, color, 3f)
        }
        Style.Aqua -> {
          drawRect(Brush.verticalGradient(listOf(Color(0xFF352259), Color(0xFFB04683))), origin, screen)
          tile(17f, 6f, 62f, 38f, Color.White, 2f)
          tile(17f, 6f, 62f, 8f, Color(0xFFD5D5D5), 2f)
          for ((i, c) in listOf(0xFFE54533, 0xFFEBA51F, 0xFF68A633).withIndex()) drawCircle(Color(c), 1.65f, Offset(21f + i * 5, 10f))
          tile(17f, 14f, 14f, 30f, Color(0xFFD2DCE6))
          tile(17f, 21f, 14f, 4f, Color(0xFF4485D0))
          for (i in 0..5) {
            val x = 35f + (i % 3) * 14f
            val y = 19f + (i / 3) * 12f
            tile(x, y - 2f, 5f, 3f, color)
            tile(x, y, 11f, 7f, Color(0xFF89C3E5), 1f)
          }
        }
        Style.Xmb -> {
          drawRect(Brush.verticalGradient(listOf(Color(0xFF021332), color, Color(0xFF071223))), origin, screen)
          for (i in 0..4) drawCircle(Color.White, if (i == 1) 4f else 2f, Offset(22f + i * 13f, 16f))
          for (i in 0..2) tile(32f, 24f + 7f * i, if (i == 0) 28f else 19f, 2f, Color.White.copy(.8f))
        }
        Style.Aero -> {
          drawRect(Brush.radialGradient(listOf(Color(0xFF8AE6FF), color, Color(0xFF073879)),
            Offset(39f, 37f), 54f), origin, screen)
          val curve = Path().apply {
            moveTo(13f, 40f)
            cubicTo(36f, 50f, 56f, 17f, 83f, 16f)
            lineTo(83f, 19f)
            cubicTo(62f, 17f, 40f, 49f, 13f, 40f)
          }
          drawPath(curve, Color.White.copy(.69f))
          tile(41f, 12f, 33f, 25f, Color.White.copy(.65f * alpha), 2f)
          tile(43f, 18f, 29f, 17f, Color.White.copy(alpha))
          tile(63f, 13f, 9f, 3f, Color(0xFFCD4A32))
          tile(46f, 21f, 8f, 6f, Color(0xFFFFC757))
          tile(57f, 21f, 10f, 2f, color)
          tile(57f, 25f, 13f, 1f, ink.copy(.5f))
        }
        Style.Metro -> {
          drawRect(Color.Black, origin, screen)
          for (i in 0..5) tile(22f + (i % 3) * 18f, 9f + (i / 3) * 17f, 16f, 15f, color)
          tile(40f, 9f, 34f, 15f, color)
          drawCircle(Color.White, 4f, Offset(48f, 16f))
        }
        Style.Dots -> {
          drawRect(Color(0xFF171819), origin, screen)
          for (i in 0..39) {
            val p = Offset(24f + (i % 8) * 6.5f, 12f + (i / 8) * 6.5f)
            drawCircle(if (i == 6) Color.Red else Color.White, 1.65f, p)
          }
        }
        Style.Glass -> {
          drawRect(Brush.linearGradient(listOf(ink, Color(0xFFB4CBE8)), origin, Offset(72f, 42f)), origin, screen)
          tile(20f, 9f, 55f, 13f, Color.White.copy(.42f), 7f)
          for (i in 0..2) tile(21f + i * 19f, 26f, 15f, 15f, Color.White.copy(.68f), 5f)
        }
        Style.Material -> {
          drawRect(Color(0xFFF4F4F4), origin, screen)
          tile(20f, 10f, 55f, 14f, ink, 7f)
          for (i in 0..2) tile(21f + i * 19f, 28f, 15f, 14f, color, 5f)
        }
      }
      if (!framed) return@withTransform
      val chip = Offset(2f, 26f)
      val box = Size(33f, 33f)
      val r = CornerRadius(4f)
      drawRoundRect(color.copy(.82f), chip, box, r)
      drawRoundRect(gloss, chip, box, r)
      drawRoundRect(Color(0xFF627489), chip, box, r, Stroke(1f))
    }
  }
}

@Composable
private fun Label(@StringRes label: Int) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(label), Modifier.semantics { heading() },
      style = MaterialTheme.typography.titleMedium, color = colors.primary)
    HorizontalDivider(Modifier.padding(start = 9.dp).weight(1f), color = colors.outlineVariant)
  }
}

@Composable
private fun StylePicker(prefs: SettingsStore, tint: Color) {
  val colors = MaterialTheme.colorScheme
  BoxWithConstraints(Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant).padding(5.dp).selectableGroup()) {
    val n = (maxWidth.value / (100f * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 5)
    Column {
      Style.entries.chunked(n).forEach { group ->
        Row {
          for (style in group) {
            val selected = style == Style.Aero
            val source = remember { MutableInteractionSource() }
            Column(
              Modifier.weight(1f).padding(2.dp).aeroItem(selected, source)
                .selectable(selected, source, null, role = Role.RadioButton) { prefs.style(style) }
                .padding(vertical = 5.dp, horizontal = 2.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Sample(style, tint)
              Text(style.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
          }
          if (group.size < n) Spacer(Modifier.weight((n - group.size).toFloat()))
        }
      }
    }
  }
}

@Composable
private fun Colors(index: Int, choose: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    glassColors.forEachIndexed { i, color ->
      val label = stringResource(accents[i].first)
      val active = index == i
      val source = remember { MutableInteractionSource() }
      Box(
        Modifier.size(48.dp).aeroItem(active, source).semantics { contentDescription = label }
          .selectable(active, source, null, role = Role.RadioButton) { choose(i) },
        contentAlignment = Alignment.Center,
      ) {
        val shape = RoundedCornerShape(4.dp)
        Box(Modifier.size(35.dp).border(1.dp, if (active) colors.primary else colors.outline, shape)
          .background(color, shape).background(gloss, shape),
          contentAlignment = Alignment.Center) {
          if (active) Canvas(Modifier.size(18.dp)) {
            val mark = Path().apply {
              moveTo(size.width * .1f, size.height * .51f)
              lineTo(size.width * .39f, size.height * .8f)
              lineTo(size.width * .92f, size.height * .17f)
            }
            drawPath(mark, Color(0xFF183853), style = Stroke(4.dp.toPx()))
            drawPath(mark, Color.White, style = Stroke(2.dp.toPx()))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Transparency(prefs: SettingsStore) {
  val level by prefs.transparency.collectAsStateWithLifecycle()
  val slider = rememberSliderState(level.toFloat(), 4, 0f..25f)
  val colors = MaterialTheme.colorScheme
  val name = stringResource(R.string.aero_transparency)
  val locale = LocalResources.current.configuration.locales[0]
  val percent = remember(locale) { NumberFormat.getPercentInstance(locale) }.format(level / 100.0)
  Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Text(percent, color = colors.primary, style = MaterialTheme.typography.bodyMedium)
  }
  Slider(
    state = slider,
    onValueChange = {
      slider.value = it
      prefs.transparency(it.roundToInt())
    },
    modifier = Modifier.fillMaxWidth().semantics {
      contentDescription = name
      stateDescription = percent
    },
    thumb = {
      val shape = RoundedCornerShape(3.dp)
      Box(Modifier.size(16.dp, 25.dp).border(1.dp, colors.primary, shape)
        .background(colors.primaryContainer, shape).background(gloss, shape))
    },
    track = {
      val shape = RoundedCornerShape(2.dp)
      Box(Modifier.fillMaxWidth().height(6.dp).border(1.dp, colors.outline, shape)
        .background(colors.surfaceContainerHighest, shape)) {
        Box(Modifier.fillMaxWidth(level / 25f).fillMaxHeight().background(colors.primary, shape))
      }
    },
  )
}

@Composable
internal fun AeroTick(on: Boolean) {
  val colors = MaterialTheme.colorScheme
  Box(
    Modifier.size(19.dp).border(1.dp, colors.outline).padding(2.dp)
      .background(Brush.linearGradient(listOf(colors.surfaceContainerHighest, colors.surface))),
    contentAlignment = Alignment.Center,
  ) {
    androidx.compose.animation.AnimatedVisibility(
      visible = on,
      enter = androidx.compose.animation.fadeIn(tween(if (LocalMotion.current) 110 else 0)),
      exit = androidx.compose.animation.fadeOut(tween(if (LocalMotion.current) 90 else 0)),
    ) {
      Canvas(Modifier.size(13.dp)) {
        drawPath(Path().apply {
          moveTo(0f, size.height * .45f)
          lineTo(size.width * .37f, size.height * .82f)
          lineTo(size.width, size.height * .12f)
        }, colors.primary, style = Stroke(2.4.dp.toPx()))
      }
    }
  }
}

@Composable
private fun Check(@StringRes label: Int, checked: Boolean, change: (Boolean) -> Unit) {
  val source = remember { MutableInteractionSource() }
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).aeroItem(source = source)
      .toggleable(checked, source, null, role = Role.Checkbox, onValueChange = change)
      .padding(horizontal = 7.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    AeroTick(checked)
    Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun Control(@StringRes label: Int, icon: String, detail: String? = null, open: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).aeroItem(source = source)
      .clickable(source, null, role = Role.Button, onClick = open).padding(horizontal = 4.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    AeroIcon(icon, Modifier.size(26.dp))
    Column {
      Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
      if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun Mode(mode: ThemeMode, theme: (ThemeMode) -> Unit) {
  var opened by remember { mutableStateOf(false) }
  val current = themes.first { it.mode == mode }
  val colors = MaterialTheme.colorScheme
  Box(Modifier.fillMaxWidth()) {
    ActionButton({ opened = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
      Text(stringResource(current.title), Modifier.weight(1f))
      Canvas(Modifier.size(11.dp, 6.dp)) {
        drawPath(Path().apply {
          moveTo(0f, 0f)
          lineTo(size.width, 0f)
          lineTo(size.width / 2f, size.height)
          close()
        }, colors.onSurface)
      }
    }
    ActionMenu(opened, { opened = false }) {
      for (entry in themes) DropdownMenuItem(
        text = { Text(stringResource(entry.title)) },
        modifier = Modifier.aeroItem(entry == current),
        leadingIcon = { if (entry == current) AeroTick(true) },
        onClick = { opened = false; theme(entry.mode) },
      )
    }
  }
  Text(stringResource(current.description), Modifier.padding(top = 5.dp, bottom = 3.dp),
    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
internal fun AeroSettings(
  mode: ThemeMode, transition: TransitionMode, language: AppLanguage, version: String,
  theme: (ThemeMode) -> Unit, motion: (TransitionMode) -> Unit, languages: () -> Unit, back: () -> Unit,
  modifier: Modifier, prefs: SettingsStore,
) {
  val colors = MaterialTheme.colorScheme
  val compact by prefs.compact.collectAsStateWithLifecycle()
  val sounds by prefs.sounds.collectAsStateWithLifecycle()
  val tint by prefs.tint.collectAsStateWithLifecycle()
  val accent = tint.coerceIn(glassColors.indices)
  val panel = LocalPanel.current
  val pack = currentOcr()
  var about by rememberSaveable { mutableStateOf(false) }
  val styleScroll = rememberScrollState()
  val aboutScroll = rememberScrollState()
  val tabs = listOf(R.string.settings_appearance, R.string.settings_about)
  Scaffold(
    modifier = modifier,
    topBar = {
      Column {
        AeroHeading(stringResource(R.string.settings), back)
        AeroStrip(Modifier.selectableGroup()) {
          for (title in tabs) {
            val target = title == R.string.settings_about
            val source = remember { MutableInteractionSource() }
            Box(
              Modifier.weight(1f).heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 3.dp)
                .aeroItem(target == about, source)
                .selectable(target == about, source, null, role = Role.Tab) { about = target }
                .padding(vertical = 8.dp, horizontal = 4.dp),
              contentAlignment = Alignment.Center,
            ) { Text(stringResource(title), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge) }
          }
        }
      }
    },
  ) { insets ->
    Crossfade(about, modifier = Modifier.fillMaxSize().padding(insets),
      animationSpec = tween(if (LocalMotion.current) 180 else 0)) { details ->
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
          Modifier.widthIn(max = 730.dp).fillMaxWidth().verticalScroll(if (details) aboutScroll else styleScroll)
            .padding(horizontal = 16.dp).padding(bottom = 16.dp),
        ) {
          if (details) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(15.dp)) {
              val context = LocalContext.current
              val icon = remember(context) {
                context.packageManager.getApplicationIcon(context.packageName).toBitmap(144, 144).asImageBitmap()
              }
              Image(icon, null, Modifier.size(58.dp))
              Column {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = colors.primary)
                Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.bodyMedium)
              }
            }
            Text(stringResource(R.string.settings_made_by))
            Text(stringResource(R.string.settings_original))
            Control(R.string.whats_new, "NewReleases") { panel { WhatsNew(version, it) } }
            Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Updates()
          } else {
            Label(R.string.interface_style)
            BrowseStyles(prefs)
            StylePicker(prefs, glassColors[accent])
            Label(R.string.metro_accent)
            Colors(accent, prefs::tint)
            Transparency(prefs)
            Label(R.string.settings_appearance)
            Mode(mode, theme)
            Check(R.string.compact_mode, compact, prefs::compact)
            com.local.filemanager.ui.player.ResumePlayback()
            Check(R.string.interface_sounds, sounds, prefs::sounds)
            Check(R.string.settings_transitions, transition != TransitionMode.Instant) {
              motion(if (it) TransitionMode.Fade else TransitionMode.Instant)
            }
            HorizontalDivider(Modifier.padding(vertical = 5.dp), color = colors.outlineVariant)
            Control(R.string.settings_language, "Language", language.label(), languages)
            Control(R.string.ocr_packs, "DocumentScanner", pack?.native() ?: stringResource(R.string.loading)) {
              panel { OcrLanguages(it) }
            }
            Control(R.string.toolbar, "Tune") { panel { CustomizeToolbar(prefs, it) } }
            Control(R.string.shortcuts, "Keyboard") { panel { KeyboardHelp(it) } }
            Control(R.string.setup_title, "Restore") { panel { Setup(it) } }
          }
        }
      }
    }
  }
}
