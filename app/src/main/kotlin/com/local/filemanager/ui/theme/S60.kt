package com.local.filemanager.ui.theme

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.ui.home.WindowDialog
import com.local.filemanager.ui.home.clock

internal val S60Blue = Color(0xff0752b6)
private val navy = Color(0xff082359)
internal val s60Shadow = Shadow(Color(0xb000164a), Offset(0f, 1.5f), 2f)
private val highlight = Brush.verticalGradient(0f to Color(0xff68c6ff), .08f to Color(0xff1477cf),
  .52f to Color(0xff0160bf), .56f to Color(0xff0055b7), .92f to Color(0xff004da7), 1f to Color(0xff2188dc))

internal fun s60Selection(): Brush = highlight

@Composable
internal fun s60Colors(dark: Boolean, black: Boolean): ColorScheme {
  val base = aquaColors(dark || black, black)
  return remember(base) {
    fun tint(day: Long, night: Long) = Color(if (dark || black) night else day)
    val paper = if (black) Color.Black else tint(0xfff8fbff, 0xff091d3c)
    val pane = tint(0xffe6f0fc, 0xff132e56)
    val fill = tint(0xffc7e2ff, 0xff16497f)
    val ink = tint(0xff0a1934, 0xfff7faff)
    val accent = tint(0xff034da8, 0xff93d5ff)
    base.copy(primary = accent, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
      secondary = accent, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
      tertiary = accent, onTertiary = paper, tertiaryContainer = fill, onTertiaryContainer = ink,
      surface = paper, background = paper, surfaceVariant = pane, onSurface = ink, onBackground = ink,
      onSurfaceVariant = tint(0xff354e6e, 0xffc0d8ef), surfaceContainer = pane, surfaceContainerLowest = paper,
      surfaceContainerLow = lerp(pane, paper, .45f), surfaceContainerHigh = lerp(pane, fill, .4f),
      surfaceContainerHighest = fill, surfaceBright = paper, surfaceDim = pane,
      outline = tint(0xff56779c, 0xff87a5cd), outlineVariant = tint(0xffa3beda, 0xff355378),
      inverseSurface = ink, inverseOnSurface = paper)
  }
}

internal fun Modifier.s60Sky(black: Boolean = false): Modifier = if (black) background(Color.Black) else drawWithCache {
  val w = size.width
  val h = size.height
  val blue = Brush.verticalGradient(0f to Color(0xff053281), .22f to Color(0xff0860bb),
    .55f to Color(0xff084dad), 1f to Color(0xff041d63))
  val light = Brush.radialGradient(listOf(Color(0x443acce9), Color.Transparent),
    Offset(.08f * w, .29f * h), .86f * size.maxDimension.coerceAtLeast(1f))
  val waves = List(4) { n ->
    val start = (.18f + n * .086f) * h
    val end = (.65f + n * .024f) * h
    Path().apply {
      moveTo(0f, start)
      cubicTo(w * .47f, start + .07f * h, w * .53f, end + .21f * h, w, end)
      cubicTo(w * .52f, end + (.12f + n * .021f) * h, w * .39f, start + .24f * h, 0f, start)
    }
  }
  onDrawBehind {
    drawRect(blue)
    drawRect(light)
    waves.forEach { drawPath(it, Color(0x1446defe)) }
  }
}

internal fun Modifier.s60Rule(title: Boolean): Modifier = drawWithCache {
  val w = size.width
  val h = size.height
  val gloss = Brush.verticalGradient(0f to Color(0xff4289d7), .045f to Color(0xff1666c7),
    .5f to Color(0xff064599), 1f to Color(0xff052865))
  val flare = Path().apply {
    moveTo(0f, h * .72f)
    cubicTo(.46f * w, h * .96f, .53f * w, h * .2f, w, h * .31f)
    lineTo(w, 0f)
    lineTo(0f, 0f)
    close()
  }
  val line = .8.dp.toPx()
  onDrawBehind {
    drawRect(gloss)
    if (title) drawPath(flare, Color(0x16b8ecff))
    drawLine(Color(0xff8ad3ff), Offset.Zero, Offset(w, 0f), line * 2)
    drawLine(if (title) Color(0xff52bcff) else navy, Offset(0f, h), Offset(w, h), line * 2)
  }
}

@Composable
internal fun Modifier.s60Key(active: Boolean = false): Modifier {
  val scheme = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(3.dp)
  val face = if (active) highlight else Brush.verticalGradient(listOf(scheme.surface,
    scheme.surfaceContainer, scheme.surfaceContainerHighest))
  return background(face, shape).border(1.dp, if (active) navy else scheme.outline, shape)
}

@Composable
private fun Status(battery: Boolean, tick: String) {
  val context = LocalContext.current
  val bars = remember(battery, tick, context) {
    if (battery) {
      context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        ?.takeIf { it in 0..100 }?.let { (it * 7 + 99) / 100 }
    } else {
      val manager = context.getSystemService(ConnectivityManager::class.java)
      val caps = runCatching { manager?.getNetworkCapabilities(manager.activeNetwork) }.getOrNull()
      if (caps == null) 0 else if (Build.VERSION.SDK_INT >= 29) caps.signalStrength.takeIf { it in -140..0 }?.let {
        (if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) (it + 100) / 7 else (it + 130) / 10).coerceIn(1, 7)
      } else null
    }
  }
  Canvas(Modifier.size(15.dp, 39.dp)) {
    val ink = Color.White
    val x = size.width * .5f
    val d = 1.dp.toPx()
    if (battery) {
      drawRect(ink, Offset(x - d * 1.5f, 0f), Size(d * 3, d * 2))
      drawRect(ink, Offset(x - d * 3, d * 2), Size(d * 6, d * 7), style = Stroke(d * 1.5f))
    } else {
      drawLine(ink, Offset(x, d), Offset(x, d * 10), d * 2)
      drawLine(ink, Offset(x - d * 5, d), Offset(x, d * 7), d * 1.5f)
      drawLine(ink, Offset(x + d * 5, d), Offset(x, d * 7), d * 1.5f)
    }
    if (bars != null) repeat(7) { i ->
      val width = (4 + i) * d
      drawRect(if (i < bars) ink else ink.copy(.25f),
        Offset(x - width / 2, size.height - (i * 4 + 3) * d), Size(width, 2.5f * d))
    }
  }
}

@Composable
internal fun S60Banner(title: String, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
  val tick = clock()
  CompositionLocalProvider(LocalContentColor provides Color.White) {
    Row(Modifier.fillMaxWidth().s60Rule(true).heightIn(min = 54.dp).padding(horizontal = 5.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Status(false, tick)
      leading?.invoke()
      Text(title, Modifier.padding(horizontal = 7.dp).weight(1f).semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(shadow = s60Shadow), maxLines = 2,
        overflow = TextOverflow.Ellipsis)
      if (trailing == null) Text(tick, Modifier.padding(end = 6.dp), maxLines = 1,
        style = MaterialTheme.typography.titleMedium.copy(shadow = s60Shadow, fontFeatureSettings = "tnum"))
      else trailing()
      Status(true, tick)
    }
  }
}

@Composable
internal fun S60Heading(title: String, back: () -> Unit) {
  Box(Modifier.fillMaxWidth().background(navy).statusBarsPadding()) {
    S60Banner(title, leading = {
      IconButton(back) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
        stringResource(R.string.navigate_up), Modifier.size(32.dp)) }
    })
  }
}

@Composable
internal fun S60Softkeys(
  left: Int, action: () -> Unit, right: Int, back: () -> Unit, center: (@Composable () -> Unit)? = null,
) {
  val direction = LocalLayoutDirection.current
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalContentColor provides Color.White) {
    Row(Modifier.fillMaxWidth().s60Rule(false), verticalAlignment = Alignment.CenterVertically) {
      @Composable
      fun RowScope.Key(label: Int, align: TextAlign, run: () -> Unit) {
        Box(Modifier.weight(1f).clickable(role = Role.Button, onClick = run).heightIn(min = 50.dp)
          .padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
          CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Text(stringResource(label), Modifier.fillMaxWidth(), textAlign = align,
              style = MaterialTheme.typography.titleMedium.copy(shadow = s60Shadow, fontSize = 18.sp))
          }
        }
      }
      Key(left, TextAlign.Left, action)
      if (center != null) CompositionLocalProvider(LocalLayoutDirection provides direction, content = center)
      Key(right, TextAlign.Right, back)
    }
  }
}

@Composable
internal fun S60Window(
  dismiss: () -> Unit, title: @Composable () -> Unit, actions: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier, properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
  content: @Composable ColumnScope.() -> Unit,
) {
  WindowDialog(dismiss, properties) {
    DialogBars()
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.widthIn(max = 510.dp).fillMaxWidth().padding(12.dp).then(modifier),
      color = scheme.surface, contentColor = scheme.onSurface, shape = RoundedCornerShape(3.dp),
      border = BorderStroke(1.dp, navy), shadowElevation = 7.dp) {
      Column {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
          Box(Modifier.fillMaxWidth().s60Rule(true).heightIn(min = 42.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.CenterStart) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(shadow = s60Shadow), title)
          }
        }
        Column(Modifier.fillMaxWidth().weight(1f, false), content = content)
        if (actions != null) FlowRow(Modifier.fillMaxWidth().background(scheme.surfaceContainer)
          .padding(horizontal = 9.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
      }
    }
  }
}

@Composable
internal fun S60Menu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val scheme = MaterialTheme.colorScheme
  DropdownMenu(expanded, dismiss, modifier = Modifier.widthIn(min = 190.dp, max = 330.dp), shape = RectangleShape,
    containerColor = scheme.surface, tonalElevation = 0.dp, shadowElevation = 6.dp,
    border = BorderStroke(1.dp, scheme.primary)) {
    Column(Modifier.background(Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainer))),
      content = content)
  }
}
