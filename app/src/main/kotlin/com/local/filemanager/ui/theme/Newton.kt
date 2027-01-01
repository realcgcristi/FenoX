package com.local.filemanager.ui.theme

import android.text.format.DateFormat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.ui.home.clock
import com.local.filemanager.ui.icons.NewtonIcon
import java.text.SimpleDateFormat
import java.util.Date

internal val NewtonInk = Color(0xff192319)
internal val NewtonPaper = Color(0xffc7d4a9)

@Composable
internal fun newtonColors(dark: Boolean, black: Boolean): ColorScheme {
  val base = aquaColors(dark, black)
  return remember(base) {
    val ink = if (dark) NewtonPaper else NewtonInk
    val paper = if (black) Color.Black else if (dark) NewtonInk else NewtonPaper
    val panel = lerp(paper, ink, .12f)
    val fill = lerp(paper, ink, .21f)
    val muted = lerp(ink, paper, .16f)
    base.copy(primary = ink, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
      secondary = ink, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
      tertiary = ink, onTertiary = paper, tertiaryContainer = fill, onTertiaryContainer = ink,
      background = paper, surface = paper, onSurface = ink, onBackground = ink, surfaceVariant = paper,
      onSurfaceVariant = muted, surfaceContainer = panel, surfaceContainerLowest = paper,
      surfaceContainerLow = paper, surfaceContainerHigh = panel, surfaceContainerHighest = fill,
      surfaceBright = paper, surfaceDim = panel, outline = ink, outlineVariant = lerp(ink, paper, .5f),
      inverseSurface = ink, inverseOnSurface = paper, inversePrimary = paper,
      error = ink, onError = paper, errorContainer = fill, onErrorContainer = ink)
  }
}

@Composable
internal fun Modifier.newtonFrame() = background(MaterialTheme.colorScheme.surface)
  .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))

@Composable
internal fun Modifier.newtonKey(active: Boolean = false): Modifier {
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(5.dp)
  return background(if (active) colors.onSurface else colors.surface, shape).border(1.7.dp, colors.onSurface, shape)
}

@Composable
internal fun Modifier.newtonRule(title: Boolean): Modifier {
  val colors = MaterialTheme.colorScheme
  return background(colors.surface).drawWithCache {
    val stroke = if (title) 3.dp.toPx() else 1.dp.toPx()
    onDrawBehind {
      drawLine(colors.onSurface, Offset(0f, stroke / 2), Offset(size.width, stroke / 2), stroke)
    }
  }
}

internal fun Modifier.ruled(ink: Color, vertical: Boolean = false) = drawWithCache {
  val p = 1.dp.toPx()
  val dash = PathEffect.dashPathEffect(floatArrayOf(p, 3 * p))
  onDrawBehind {
    if (vertical) {
      val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 36 * p else size.width - 36 * p
      drawLine(ink, Offset(x, 0f), Offset(x, size.height), p, pathEffect = dash)
    } else {
      val y = size.height - p
      drawLine(ink, Offset(0f, y), Offset(size.width, y), p, pathEffect = dash)
    }
  }
}

@Composable
internal fun NewtonMark(checked: Boolean, partial: Boolean = false) {
  val ink = LocalContentColor.current
  Box(Modifier.size(17.dp).drawWithCache {
    val p = 1.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(p, 2 * p))
    onDrawBehind {
      drawRect(ink, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f * p, pathEffect = dash))
    }
  }, contentAlignment = Alignment.Center) {
    if (partial) Spacer(Modifier.size(13.dp, 3.dp).background(ink))
    else if (checked) NewtonIcon("check", Modifier.size(19.dp))
  }
}

@Composable
internal fun NewtonTool(label: Int, active: Boolean, content: @Composable () -> Unit) {
  val name = when (label) {
    R.string.more_options, R.string.action_more, R.string.action_share -> "route"
    R.string.action_properties -> "info"
    R.string.action_delete -> "trash"
    R.string.action_copy -> "copy"
    R.string.action_rename -> "pen"
    R.string.new_folder -> "folder"
    R.string.tabs -> "tabs"
    R.string.sort -> "letter"
    R.string.search -> "find"
    R.string.settings -> "settings"
    R.string.refresh -> "refresh"
    R.string.properties_close -> "close"
    else -> null
  }
  val colors = MaterialTheme.colorScheme
  Box(Modifier.size(32.dp, 28.dp).newtonKey(active), contentAlignment = Alignment.Center) {
    CompositionLocalProvider(LocalContentColor provides if (active) colors.surface else colors.onSurface) {
      if (name == null) content() else NewtonIcon(name, Modifier.size(21.dp))
    }
  }
}

@Composable
internal fun NewtonTab(label: String, click: (() -> Unit)? = null) {
  val colors = MaterialTheme.colorScheme
  val time = clock()
  val locale = LocalConfiguration.current.locales[0]
  val format = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMd"), locale) }
  val date = remember(time, format) { format.format(Date()) }
  val tab = if (click == null) Modifier else Modifier.clickable(role = Role.Button, onClick = click)
  Row(Modifier.fillMaxWidth().background(colors.onSurface).padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Text("$time $date", Modifier.weight(1f).padding(end = 4.dp), color = colors.surface,
      maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
    Row(tab.fillMaxWidth(.56f).heightIn(min = 40.dp).padding(top = 8.dp).drawWithCache {
      val r = minOf(13.dp.toPx(), size.width / 5)
      val w = size.width
      val h = size.height
      val path = Path().apply {
        moveTo(0f, h)
        cubicTo(r, h, r * .45f, 0f, 1.7f * r, 0f)
        lineTo(w - 1.7f * r, 0f)
        cubicTo(w - r * .45f, 0f, w - r, h, w, h)
        close()
      }
      onDrawBehind { drawPath(path, colors.surface) }
    }.padding(start = 18.dp, end = 18.dp, top = 3.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
      if (click != null) {
        Box(Modifier.size(8.dp).graphicsLayer { rotationZ = 45f }.background(colors.onSurface))
        Spacer(Modifier.width(6.dp))
      }
      Text(label, Modifier.semantics { heading() }, color = colors.onSurface, style = MaterialTheme.typography.titleSmall,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
  }
}

@Composable
internal fun NewtonKey(label: Int, icon: String, click: () -> Unit, active: Boolean = false, enabled: Boolean = true) {
  val text = stringResource(label)
  val colors = MaterialTheme.colorScheme
  val width = when (icon) {
    "new" -> 70.dp
    "keyboard" -> 51.dp
    else -> 42.dp
  }
  Box(Modifier.size(width, 44.dp).semantics { contentDescription = text; if (active) selected = true }
    .clickable(enabled, role = Role.Button, onClick = click).graphicsLayer { alpha = if (enabled) 1f else .38f },
    contentAlignment = Alignment.Center) {
    Box(Modifier.size(width - 6.dp, 29.dp).newtonKey(active), contentAlignment = Alignment.Center) {
      val ink = if (active) colors.surface else colors.onSurface
      if (icon == "new") Text("▾ " + text, Modifier.padding(horizontal = 3.dp), color = ink, maxLines = 1,
        style = MaterialTheme.typography.labelLarge, overflow = TextOverflow.Ellipsis)
      else NewtonIcon(icon, Modifier.size(if (icon == "keyboard") 29.dp else 22.dp), ink)
    }
  }
}

@Composable
internal fun NewtonStrip(content: @Composable RowScope.() -> Unit) {
  val ink = MaterialTheme.colorScheme.onSurface
  Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).drawWithCache {
    onDrawBehind {
      drawLine(ink, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
    }
  }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun NewtonDock(
  names: () -> Unit, dates: () -> Unit, extras: () -> Unit, undo: () -> Unit, find: () -> Unit,
  assist: () -> Unit, page: (Int) -> Unit, overview: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val short = LocalConfiguration.current.screenHeightDp < 490
  val size = if (short) 20.dp else 28.dp
  val wide = LocalConfiguration.current.screenWidthDp >= 480
  val height = if (short) 60.dp else 72.dp
  val trim = lerp(colors.surface, colors.onSurface, .29f)
  Box(Modifier.fillMaxWidth().background(trim).drawWithCache {
    onDrawBehind { drawLine(colors.onSurface, Offset.Zero, Offset(this.size.width, 0f), 3.dp.toPx()) }
  }.navigationBarsPadding(),
    contentAlignment = Alignment.Center) {
    Column(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
      @Composable fun RowScope.step(label: Int, icon: String, click: () -> Unit) {
        val text = stringResource(label)
        Box(Modifier.then(if (wide) Modifier.width(48.dp) else Modifier.weight(1f)).fillMaxHeight()
          .semantics { contentDescription = text }.clickable(role = Role.Button, onClick = click),
          contentAlignment = Alignment.Center) {
          val shape = if (icon == "overview") Modifier.background(colors.surface, CircleShape) else Modifier
          NewtonIcon(icon, Modifier.size(24.dp).then(shape), colors.onSurface)
        }
      }
      @Composable fun RowScope.steps() {
        step(R.string.player_previous, "up") { page(-1) }
        step(R.string.newton_overview, "overview", overview)
        step(R.string.player_next, "down") { page(1) }
      }
      if (!wide) Row(Modifier.fillMaxWidth().height(48.dp)) { steps() }
      Row(Modifier.fillMaxWidth().height(height).padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        @Composable fun key(label: Int, name: String, click: () -> Unit) {
          Column(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = click),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(size + 10.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
              NewtonIcon(name, Modifier.size(size), colors.onSurface)
            }
            Text(stringResource(label), Modifier.padding(top = 1.dp), fontSize = if (short) 11.sp else 13.sp,
              maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurface, style = MaterialTheme.typography.labelMedium)
          }
        }
        key(R.string.newton_names, "names", names)
        key(R.string.newton_dates, "dates", dates)
        key(R.string.newton_extras, "extras", extras)
        if (wide) steps()
        key(R.string.editor_undo, "undo", undo)
        key(R.string.batch_find, "find", find)
        key(R.string.newton_assist, "assist", assist)
      }
    }
  }
}
