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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.Style

internal class Face(base: Long, paper: Long, text: Long, top: Long, tint: Long, selection: Long, bottom: Long) {
  val page = Color(base)
  val panel = Color(paper)
  val ink = Color(text)
  val bar = Color(top)
  val heading = Color.White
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

internal fun Style.surface() = when (this) {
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
    Style.Gear -> 28.dp
    Style.Inbox, Style.Tape, Style.Garmin -> 5.dp
    else -> 0.dp
  })
  val face = style.surface()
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
      Style.Vim, Style.Silica -> 0.dp
      Style.Tape -> 10.dp
      else -> 5.dp
    }
    val shape = RoundedCornerShape(corners)
    Surface(Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(14.dp).then(modifier), shape,
      color = palette.panel, contentColor = palette.ink, shadowElevation = 12.dp,
      border = if (style == Style.Vim || style == Style.Silica) BorderStroke(1.dp, palette.accent.copy(.65f)) else null) {
      Column {
        val plain = style == Style.Inbox || style == Style.Silica
        Row(Modifier.fillMaxWidth().background(if (plain) palette.panel else palette.bar).padding(18.dp, 15.dp),
          horizontalArrangement = when (style) {
            Style.Silica -> Arrangement.End
            Style.Gear -> Arrangement.Center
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
  Row(Modifier.fillMaxWidth().background(face.bar).statusBarsPadding().padding(horizontal = 5.dp).heightIn(min = 58.dp),
    verticalAlignment = Alignment.CenterVertically) {
    IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up), tint = face.heading) }
    val end = style == Style.Silica
    Text(if (style == Style.Vim) ":set  " + title else title, Modifier.weight(1f).padding(end = 14.dp),
      style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
      textAlign = if (end) TextAlign.End else if (style == Style.Gear) TextAlign.Center else TextAlign.Start,
      color = if (end || style == Style.Vim) face.accent else face.heading)
  }
}
