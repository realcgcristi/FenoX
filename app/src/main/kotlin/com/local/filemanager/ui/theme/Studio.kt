package com.local.filemanager.ui.theme

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.Style

internal class Face(base: Long, paper: Long, text: Long, top: Long, tint: Long, selection: Long, bottom: Long, val heading: Color = Color.White) {
  val page = Color(base)
  val panel = Color(paper)
  val ink = Color(text)
  val bar = Color(top)
  val accent = Color(tint)
  val focus = Color(selection)
  val player = Color(bottom)
}

private val silica = Face(0xff062436, 0xff0c3c4a, 0xfff1ffff, 0xff073040, 0xff8dffeb, 0xff136376, 0xff092c38)
private val inbox = Face(0xffedf0f3, 0xffffffff, 0xff303336, 0xff3976db, 0xff165bc4, 0xff265db5, 0xff2e65be)
private val tape = Face(0xffe6e5df, 0xfff9f8f2, 0xff212322, 0xff11191b, 0xff006276, 0xff285c67, 0xff10191a)
private val garmin = Face(0xfff4f4ee, 0xffffffff, 0xff151f23, 0xff007438, 0xff006337, 0xff8d1377, 0xff223844)
private val gear = Face(0xff000000, 0xff191b1d, 0xfff8fbff, 0xff000000, 0xff66d4ff, 0xff005e91, 0xff111214)
private val vim = Face(0xff1a1b26, 0xff24283b, 0xffc0caf5, 0xff16161e, 0xff7aa2f7, 0xff394b70, 0xff16161e)

private val kin = Face(0xff070807, 0xff1a1b19, 0xfffafaf7, 0xff090a08, 0xffafe63d, 0xff466714, 0xff050603)
private val fsn = Face(0xffc7c6c3, 0xffdededc, 0xff101010, 0xff494949, 0xff184b45, 0xff7c3736, 0xff37393c, Color.Black)
private val xperia = Face(0xff00264d, 0xff074574, 0xfff8fcff, 0xff00162f, 0xff88e4ff, 0xff005c8f, 0xff051933)
private val arena = Face(0xff232328, 0xff35353c, 0xfff7f7ff, 0xff17171b, 0xffffce59, 0xff80520d, 0xff19191e)
private val pebble = Face(0xffffffff, 0xffffffff, 0xff000000, 0xff000000, 0xff0055aa, 0xff0055aa, 0xff000000)
private val riscos = Face(0xffdddddd, 0xffeeeeee, 0xff000000, 0xff333333, 0xff003388, 0xff000000, 0xff000000, Color.Black)
private val journal = Face(0xfff9f6ec, 0xfffffef9, 0xff28221e, 0xff3d3027, 0xff963b24, 0xff795739, 0xff332820)

internal fun Style.surface() = when (this) {
  Style.Kin -> kin
  Style.Fsn -> fsn
  Style.Timescape -> xperia
  Style.Arena -> arena
  Style.Pebble -> pebble
  Style.Risc -> riscos
  Style.Courier -> journal
  Style.Silica -> silica
  Style.Inbox -> inbox
  Style.Tape -> tape
  Style.Garmin -> garmin
  Style.Gear -> gear
  Style.Vim -> vim
  else -> error(name)
}

internal fun profileColors(style: Style, black: Boolean): ColorScheme = with(style.surface()) {
  val background = if (style.dim && black) Color.Black else page
  val base = if (style.dim) darkColorScheme() else lightColorScheme()
  val mid = lerp(panel, ink, .12f)
  val low = lerp(background, panel, .55f)
  base.copy(primary = accent, onPrimary = if (style.dim) Color.Black else Color.White,
    secondary = accent, onSecondary = if (style.dim) Color.Black else Color.White,
    tertiary = accent, onTertiary = if (style.dim) Color.Black else Color.White,
    primaryContainer = focus, onPrimaryContainer = Color.White, secondaryContainer = focus,
    onSecondaryContainer = Color.White, tertiaryContainer = mid, onTertiaryContainer = ink,
    background = background, onBackground = ink, surface = background, onSurface = ink,
    surfaceVariant = panel, onSurfaceVariant = lerp(panel, ink, .78f), surfaceTint = Color.Transparent,
    surfaceContainerLowest = background, surfaceContainerLow = low, surfaceContainer = panel,
    surfaceContainerHigh = panel, surfaceContainerHighest = mid, outline = lerp(panel, ink, .5f),
    outlineVariant = lerp(panel, ink, .2f), inverseSurface = ink, inverseOnSurface = panel, inversePrimary = focus)
}

internal fun terminal(): Typography = with(Typography()) {
  fun androidx.compose.ui.text.TextStyle.mono() = copy(fontFamily = FontFamily.Monospace)
  copy(displayLarge.mono(), displayMedium.mono(), displaySmall.mono(), headlineLarge.mono(), headlineMedium.mono(),
    headlineSmall.mono(), titleLarge.mono(), titleMedium.mono(), titleSmall.mono(), bodyLarge.mono(), bodyMedium.mono(),
    bodySmall.mono(), labelLarge.mono(), labelMedium.mono(), labelSmall.mono())
}

internal fun Modifier.instrument(style: Style, pressed: Boolean, active: Boolean): Modifier {
  val shape = RoundedCornerShape(when (style) {
    Style.Gear, Style.Kin -> 28.dp
    Style.Timescape, Style.Arena -> 6.dp
    Style.Courier -> 2.dp
    Style.Inbox, Style.Tape, Style.Garmin -> 5.dp
    else -> 0.dp
  })
  val face = style.surface()
  if (style.collection) {
    val tint = when {
      pressed -> lerp(face.focus, Color.Black, .26f)
      active -> face.focus
      style == Style.Risc -> Color(0xfffaf7c2)
      style == Style.Fsn -> face.page
      else -> face.panel
    }
    val key = background(tint, shape)
    return when (style) {
      Style.Fsn -> key.irix(pressed)
      Style.Risc -> key.border(1.dp, Color.Black)
      Style.Pebble -> key.border(2.dp, Color.Black)
      Style.Timescape, Style.Arena -> if (pressed || active) key else clip(shape).epoch(style, true).border(1.dp, face.ink.copy(.4f), shape)
      Style.Courier -> key.border(1.dp, face.accent, shape)
      else -> key.border(1.dp, face.accent, shape)
    }
  }
  return when {
    pressed -> background(lerp(face.focus, Color.Black, .26f), shape)
    active -> background(face.focus, shape)
    style == Style.Tape -> border(1.dp, Color.Gray.copy(.42f), shape)
    style == Style.Gear -> background(face.panel, shape)
    else -> this
  }
}

@Composable
internal fun StudioWindow(style: Style, dismiss: () -> Unit, title: @Composable () -> Unit,
  actions: (@Composable () -> Unit)?, modifier: Modifier, properties: DialogProperties, content: @Composable ColumnScope.() -> Unit,
) {
  val palette = style.surface()
  Dialog(onDismissRequest = dismiss, properties = properties) {
    DialogBars()
    val corners = when (style) {
      Style.Gear -> 29.dp
      Style.Vim, Style.Silica, Style.Fsn, Style.Pebble, Style.Risc, Style.Kin -> 0.dp
      Style.Tape -> 10.dp
      else -> 5.dp
    }
    val shape = RoundedCornerShape(corners)
    Surface(Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(14.dp).then(modifier), shape,
      color = palette.panel, contentColor = palette.ink, shadowElevation = 12.dp,
      border = when (style) {
        Style.Vim, Style.Silica, Style.Kin, Style.Arena, Style.Timescape -> BorderStroke(1.dp, palette.accent.copy(.65f))
        Style.Fsn, Style.Risc, Style.Pebble -> BorderStroke(1.dp, Color.Black)
        else -> null
      }) {
      Column {
        val plain = style == Style.Inbox || style == Style.Silica
        Row(Modifier.fillMaxWidth().epoch(style, !plain).padding(18.dp, 15.dp),
          horizontalArrangement = when (style) {
            Style.Silica -> Arrangement.End
            Style.Gear, Style.Risc, Style.Arena -> Arrangement.Center
            else -> Arrangement.Start
          }, verticalAlignment = Alignment.CenterVertically) {
          CompositionLocalProvider(LocalContentColor provides (if (plain) palette.ink else palette.heading)) {
            if (style == Style.Vim) Text(": ", color = palette.accent)
            ProvideTextStyle(MaterialTheme.typography.titleMedium) { title() }
          }
        }
        Column(Modifier.weight(1f, false).fillMaxWidth(), content = content)
        if (actions != null) {
          HorizontalDivider(color = palette.ink.copy(.15f))
          FlowRow(Modifier.fillMaxWidth().padding(12.dp, 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
        }
      }
    }
  }
}

@Composable
internal fun StudioHeading(style: Style, title: String, back: () -> Unit) {
  val face = style.surface()
  if (style == Style.Risc) {
    Box(Modifier.fillMaxWidth().background(face.bar).statusBarsPadding()) {
      com.local.filemanager.ui.home.RiscTitle(title, back)
    }
    return
  }
  Row(Modifier.fillMaxWidth().background(face.bar).statusBarsPadding().epoch(style, true)
    .padding(horizontal = 5.dp).heightIn(min = 58.dp),
    verticalAlignment = Alignment.CenterVertically) {
    IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up), tint = face.heading) }
    val end = style == Style.Silica
    Text(if (style == Style.Vim) ":set  " + title else if (style == Style.Kin) title.uppercase() else title,
      Modifier.weight(1f).padding(end = 14.dp), style = when (style) {
        Style.Fsn -> MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
        Style.Courier -> MaterialTheme.typography.titleLarge.copy(fontStyle = FontStyle.Italic)
        Style.Pebble, Style.Kin -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        else -> MaterialTheme.typography.titleLarge
      }, maxLines = 2, overflow = TextOverflow.Ellipsis,
      textAlign = if (end) TextAlign.End else if (style == Style.Gear) TextAlign.Center else TextAlign.Start,
      color = if (end || style == Style.Vim || style == Style.Kin) face.accent else face.heading)
  }
}

internal fun Modifier.irix(inset: Boolean = false) = drawWithContent {
  drawContent()
  val light = Color.White.copy(.65f)
  val dark = Color.Black.copy(.66f)
  val d = 3.dp.toPx()
  val edge = Offset(size.width, size.height)
  val ne = Offset(size.width, 0f)
  val sw = Offset(0f, size.height)
  drawLine(if (inset) dark else light, Offset.Zero, ne, d)
  drawLine(if (inset) dark else light, Offset.Zero, sw, d)
  drawLine(if (inset) light else dark, ne, edge, d)
  drawLine(if (inset) light else dark, sw, edge, d)
}

internal fun Modifier.epoch(style: Style, title: Boolean, pressed: Boolean = false): Modifier {
  val p = style.surface()
  if (pressed) return background(p.focus)
  return when (style) {
    Style.Kin -> background(if (title) p.bar else p.panel).drawWithContent {
      drawContent()
      drawLine(p.accent, Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx())
    }
    Style.Fsn -> background(if (title) Color(0xffa4a4a4) else p.page).irix()
    Style.Timescape -> background(Brush.verticalGradient(0f to Color(0xff4987ad), .06f to Color(0xff175588),
      .46f to Color(0xff003368), .91f to Color(0xff001935), 1f to Color(0xff1a558b)))
    Style.Arena -> background(Brush.verticalGradient(0f to Color(0xff949497), .036f to Color(0xff565659),
      .48f to Color(0xff38383c), .5f to Color(0xff222226), .95f to Color(0xff151517), 1f to Color(0xff414145)))
    Style.Pebble -> background(if (title) Color.Black else Color.White).drawWithContent {
      drawContent()
      val y = if (title) size.height else 0f
      drawLine(Color.Black, Offset(0f, y), Offset(size.width, y), 5.dp.toPx())
    }
    Style.Risc -> background(if (title) Color(0xffbebebe) else Color(0xffdddddd)).border(1.dp, Color.Black)
    Style.Courier -> background(if (title) p.bar else p.page).drawWithContent {
      drawContent()
      val y = if (title) size.height - 4.dp.toPx() else 4.dp.toPx()
      drawLine((if (title) p.heading else p.ink).copy(.55f), Offset(0f, y), Offset(size.width, y),
        1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
    }
    else -> background(if (title) p.bar else p.panel)
  }
}

internal fun Modifier.plate(style: Style, folder: Boolean = false): Modifier {
  val p = style.surface()
  return when (style) {
    Style.Kin -> background(if (folder) p.panel else p.page)
    Style.Fsn -> background(if (folder) p.page else p.panel).irix()
    Style.Timescape -> background(Brush.verticalGradient(listOf(Color(0xff216192), Color(0xff06477b),
      Color(0xff003368), Color(0xff052c53)))).border(1.dp, Color(0xff4081ac))
    Style.Arena -> background(Brush.verticalGradient(listOf(Color(0xff3f3f43), Color(0xff2e2e33))))
    Style.Risc -> background(Color(0xffdddddd))
    Style.Pebble -> background(Color.White).drawWithContent {
      drawContent()
      drawRect(if (folder) Color(0xffffaa00) else Color(0xff00aaff), Offset.Zero,
        androidx.compose.ui.geometry.Size(5.dp.toPx(), size.height))
    }
    Style.Courier -> background(if (folder) p.page else p.panel).drawWithContent {
      drawContent()
      val x = 6.dp.toPx()
      drawLine(Color(0xffe6bfad), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
    }
    else -> this
  }
}
