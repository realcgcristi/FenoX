package com.local.filemanager.ui.theme

import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.ui.home.WindowDialog
import com.local.filemanager.ui.home.clock
import com.local.filemanager.ui.icons.Mobile65Icon

internal val Mobile65Blue = Color(0xff1748ad)
internal val mobile65Shadow = Shadow(Color(0xe0000010), Offset(1f, 2f), 3f)
private val indigo = Color(0xff090d35)
private val selected = Brush.verticalGradient(0f to Color(0xff4376ca), .06f to Color(0xff295cc5),
  .94f to Color(0xff1947ad), 1f to Color(0xff133480))

internal fun mobile65Selection(): Brush = selected

@Composable
internal fun mobile65Colors(dark: Boolean, black: Boolean): ColorScheme {
  val night = dark || black
  val base = aquaColors(night, black)
  return remember(base, night, black) {
    fun tint(day: Long, shade: Long) = Color(if (night) shade else day)
    val paper = if (black) Color.Black else tint(0xffffffff, 0xff0a1020)
    val panel = tint(0xffedf0fa, 0xff1a253c)
    val fill = tint(0xffcedbf6, 0xff284374)
    val ink = tint(0xff162738, 0xffebf6ff)
    val blue = if (night) Color(0xffadcfff) else Mobile65Blue
    base.copy(primary = blue, secondary = blue, tertiary = blue, onPrimary = paper, onSecondary = paper,
      onTertiary = paper, primaryContainer = fill, secondaryContainer = fill, tertiaryContainer = fill,
      onPrimaryContainer = ink, onSecondaryContainer = ink, onTertiaryContainer = ink,
      background = paper, surface = paper, onBackground = ink, onSurface = ink, surfaceVariant = panel,
      onSurfaceVariant = tint(0xff40516a, 0xffbaceed), surfaceContainer = panel,
      surfaceContainerLowest = paper, surfaceContainerLow = lerp(paper, panel, .55f),
      surfaceContainerHigh = lerp(panel, fill, .4f), surfaceContainerHighest = fill,
      surfaceBright = paper, surfaceDim = panel, outline = tint(0xff656e84, 0xff8292ad),
      outlineVariant = tint(0xffb9c3d6, 0xff384969), inverseSurface = ink, inverseOnSurface = paper)
  }
}

internal fun Modifier.mobile65Sky(black: Boolean = false): Modifier = if (black) background(Color.Black) else drawWithCache {
  val w = size.width.coerceAtLeast(1f)
  val h = size.height.coerceAtLeast(1f)
  val dusk = Brush.horizontalGradient(0f to Color(0xff070426), .29f to Color(0xff0d1047),
    .64f to Color(0xff142b76), 1f to Color(0xff1e3787))
  val bands = listOf(.04f, .63f).map { top ->
    val start = Offset(w * .47f, h * top)
    val end = Offset(w * .89f, h * (top + .2f))
    Brush.linearGradient(0f to Color.Transparent, .32f to Color(0x0d7884da),
      .48f to Color(0x12a6cfff), .50f to Color(0x05bfe0ff), .57f to Color.Transparent,
      start = start, end = end)
  }
  val light = listOf(.1f, .675f).flatMap { y ->
    listOf(
      Brush.radialGradient(listOf(Color(0x6a3642ad), Color.Transparent), Offset(w * .27f, h * y), h * .37f),
      Brush.radialGradient(listOf(Color(0x744f83d5), Color.Transparent), Offset(w * .77f, h * (y + .06f)), h * .27f),
      Brush.radialGradient(listOf(Color(0x66865f75), Color.Transparent), Offset(w, h * (y - .045f)), h * .23f),
    )
  }
  onDrawBehind {
    drawRect(dusk)
    light.forEach { drawRect(it) }
    bands.forEach { drawRect(it) }
  }
}

private val titleBar = Brush.horizontalGradient(0f to Color(0xff030724), .43f to Color(0xff0b123f),
  .76f to Color(0xff172653), 1f to Color(0xff303453))
private val softBar = Brush.horizontalGradient(0f to Color(0xee01041a), .48f to Color(0xe305103b), 1f to Color(0xdb0d2051))
private val silver = Brush.verticalGradient(0f to Color.White, .12f to Color(0xfff8f9ff),
  .52f to Color(0xffeceefa), .55f to Color(0xffdce1f6), 1f to Color(0xffcbd3ee))
private val slate = Brush.verticalGradient(0f to Color(0xff3d4c68), .52f to Color(0xff25354e),
  .55f to Color(0xff1b2b47), 1f to Color(0xff101f36))

@Composable
internal fun Modifier.mobile65Rule(title: Boolean): Modifier {
  val night = AquaNight
  val brush = if (title) titleBar else if (night) slate else silver
  val edge = if (title) Color(0xff000728) else MaterialTheme.colorScheme.outline
  return background(brush).drawWithCache {
    val line = .65.dp.toPx().coerceAtLeast(1f)
    onDrawBehind {
      drawLine(Color.White.copy(if (title || night) .15f else .8f), Offset.Zero, Offset(size.width, 0f), line * 2)
      drawLine(edge, Offset(0f, size.height), Offset(size.width, size.height), line * 2)
    }
  }
}

@Composable
internal fun Modifier.mobile65Key(active: Boolean = false): Modifier {
  val shape = RoundedCornerShape(2.dp)
  val face = if (active) selected else if (AquaNight) slate else silver
  val outline = if (active) Color(0xff082456) else MaterialTheme.colorScheme.outline
  return background(face, shape).border(1.dp, outline, shape)
}

@Composable
private fun Status(compact: Boolean) {
  val context = LocalContext.current
  val tick = clock()
  val level = remember(context, tick) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      ?.takeIf { it in 0..100 }
  }
  val caps = remember(context, tick) {
    runCatching {
      val manager = context.getSystemService(ConnectivityManager::class.java)
      manager?.getNetworkCapabilities(manager.activeNetwork)
    }.getOrNull()
  }
  val sound = remember(context, tick) {
    context.getSystemService(AudioManager::class.java)?.ringerMode == AudioManager.RINGER_MODE_NORMAL
  }
  Canvas(Modifier.size(if (compact) 26.dp else 111.dp, 23.dp)) {
    val d = size.height / 23
    val white = Color.White
    fun line(x: Int, y: Int, xx: Int, yy: Int, stroke: Float = 1.8f) =
      drawLine(white, Offset(x * d, y * d), Offset(xx * d, yy * d), d * stroke, StrokeCap.Round)
    if (!compact) {
      for (i in 0..1) {
        val x = if (i == 0) 20 else 2
        val y = if (i == 0) 7 else 15
        val dir = if (i == 0) -1 else 1
        line(x, y, x + dir * 16, y)
        line(x, y, x + dir * 4, y - 4)
        line(x, y, x + dir * 4, y + 4)
      }
      line(30, 3, 43, 3)
      line(30, 3, 37, 13)
      line(43, 3, 37, 13)
      line(37, 4, 37, 20)
      if (caps == null) {
        line(43, 13, 50, 20)
        line(43, 20, 50, 13)
      } else {
        val strength = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
        val bars = if (strength !in -140..0) 0 else
          ((strength + if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 100 else 130) / 9).coerceIn(1, 4)
        if (bars > 0) repeat(4) { i ->
          drawRect(white.copy(if (i < bars) 1f else .3f),
            Offset(d * (41 + i * 3), d * (18 - i * 3)), Size(2 * d, d * (3 + i * 3)))
        }
      }
      drawPath(Path().apply {
        moveTo(60 * d, 8 * d)
        lineTo(65 * d, 8 * d)
        lineTo(72 * d, 2 * d)
        lineTo(72 * d, 21 * d)
        lineTo(65 * d, 15 * d)
        lineTo(60 * d, 15 * d)
        close()
      }, white)
      if (sound) {
        line(76, 11, 81, 11)
        line(76, 7, 80, 3)
        line(76, 15, 80, 19)
      } else {
        line(76, 9, 81, 14)
        line(76, 14, 81, 9)
      }
    }
    val start = size.width - 22 * d
    drawRect(white, Offset(start - 3 * d, 8 * d), Size(3 * d, 7 * d))
    drawRect(white, Offset(start, 4 * d), Size(20 * d, 15 * d), style = Stroke(1.7f * d))
    if (level != null) repeat((level + 24) / 25) { bar ->
      drawRect(white, Offset(start + (15 - 4 * bar) * d, 6 * d), Size(2.5f * d, 11 * d))
    }
  }
}

@Composable
private fun Close(action: () -> Unit) {
  val label = stringResource(R.string.properties_close)
  Box(Modifier.size(48.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = action),
    contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(21.dp)) {
      drawLine(Color.White, Offset.Zero, Offset(size.width, size.height), 3.dp.toPx())
      drawLine(Color.White, Offset(size.width, 0f), Offset(0f, size.height), 3.dp.toPx())
    }
  }
}

@Composable
internal fun Mobile65Banner(
  title: String, start: (() -> Unit)? = null, close: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
  CompositionLocalProvider(LocalContentColor provides Color.White) {
    BoxWithConstraints(Modifier.fillMaxWidth().mobile65Rule(true)) {
      val small = maxWidth < 306.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
      Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        val link = if (start == null) Modifier else Modifier.clickable(role = Role.Button, onClick = start)
        Row(Modifier.weight(1f).then(link).heightIn(min = 48.dp).padding(horizontal = 7.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
          Mobile65Icon("start", Modifier.size(27.dp))
          Text(title, Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold,
              shadow = mobile65Shadow))
        }
        if (trailing == null) Status(small) else trailing()
        if (close == null) Spacer(Modifier.width(10.dp)) else Close(close)
      }
    }
  }
}

@Composable
internal fun Mobile65Heading(title: String, back: () -> Unit) {
  Box(Modifier.fillMaxWidth().background(indigo).statusBarsPadding()) { Mobile65Banner(title, close = back) }
}

@Composable
internal fun Mobile65Softkeys(
  left: Int, action: () -> Unit, right: Int, back: () -> Unit, center: (@Composable () -> Unit)? = null,
) {
  val direction = LocalLayoutDirection.current
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalContentColor provides Color.White) {
    Row(Modifier.fillMaxWidth().background(softBar), verticalAlignment = Alignment.CenterVertically) {
      @Composable
      fun RowScope.Key(label: Int, run: () -> Unit) {
        val taps = remember { MutableInteractionSource() }
        val down by taps.collectIsPressedAsState()
        val focus by taps.collectIsFocusedAsState()
        val button = if (down || focus) Modifier.background(selected) else Modifier
        Box(Modifier.weight(1f).then(button).clickable(taps, null, role = Role.Button, onClick = run)
          .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
          CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Text(stringResource(label), textAlign = TextAlign.Center,
              style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold,
                shadow = mobile65Shadow))
          }
        }
      }
      Key(left, action)
      if (center != null) CompositionLocalProvider(LocalLayoutDirection provides direction, content = center)
      else Spacer(Modifier.fillMaxWidth(.19f))
      Key(right, back)
    }
  }
}

@Composable
internal fun Mobile65Window(
  dismiss: () -> Unit, title: @Composable () -> Unit, actions: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier, properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
  content: @Composable ColumnScope.() -> Unit,
) {
  WindowDialog(dismiss, properties) {
    DialogBars()
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.widthIn(max = 510.dp).fillMaxWidth().padding(10.dp).then(modifier), color = colors.surface,
      contentColor = colors.onSurface, shape = RoundedCornerShape(4.dp), border = BorderStroke(1.dp, colors.outline),
      shadowElevation = 8.dp) {
      Column {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
          Row(Modifier.fillMaxWidth().mobile65Rule(true).padding(start = 9.dp).heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Mobile65Icon("start", Modifier.size(25.dp))
            Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp)) {
              ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(shadow = mobile65Shadow), title)
            }
            if (properties.dismissOnBackPress || properties.dismissOnClickOutside) Close(dismiss)
          }
        }
        Column(Modifier.fillMaxWidth().weight(1f, false), content = content)
        if (actions != null) FlowRow(Modifier.fillMaxWidth().mobile65Rule(false).padding(horizontal = 9.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(5.dp)) { actions() }
      }
    }
  }
}

@Composable
internal fun Mobile65Menu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val colors = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  LaunchedEffect(expanded) { if (expanded) scroll.scrollTo(0) }
  val hints = Modifier.drawWithContent {
    drawContent()
    fun arrow(y: Float, direction: Float) {
      val x = center.x
      val d = 1.dp.toPx()
      drawRect(colors.surfaceContainer, Offset(0f, y), Size(size.width, 12 * d))
      drawPath(Path().apply {
        moveTo(x - 6 * d, y + (6 - 3 * direction) * d)
        lineTo(x + 6 * d, y + (6 - 3 * direction) * d)
        lineTo(x, y + (6 + 3 * direction) * d)
        close()
      }, colors.onSurface)
    }
    if (scroll.canScrollBackward) arrow(0f, -1f)
    if (scroll.canScrollForward) arrow(size.height - 12.dp.toPx(), 1f)
  }
  DropdownMenu(expanded, dismiss, modifier = Modifier.widthIn(min = 200.dp, max = 340.dp).then(hints), scrollState = scroll,
    shape = RoundedCornerShape(5.dp), containerColor = colors.surface, tonalElevation = 0.dp, shadowElevation = 7.dp,
    border = BorderStroke(1.dp, colors.outline)) {
    Column(Modifier.background(Brush.verticalGradient(listOf(colors.surface, colors.surfaceContainer)))
      .padding(horizontal = 3.dp), content = content)
  }
}
