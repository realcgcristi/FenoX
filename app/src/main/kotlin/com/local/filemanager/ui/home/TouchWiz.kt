package com.local.filemanager.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.LocalMotion
import java.util.Calendar
import java.util.Date

@Composable
internal fun TouchWiz(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  open: (HomeCategory) -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) = Mobile(true, stats, links, access, refreshing, snackbar, drives, grant, open,
  refresh, search, settings, remove, launch, modifier)

private val numbers = intArrayOf(
  R.drawable.touch30_time_0, R.drawable.touch30_time_1, R.drawable.touch30_time_2,
  R.drawable.touch30_time_3, R.drawable.touch30_time_4, R.drawable.touch30_time_5,
  R.drawable.touch30_time_6, R.drawable.touch30_time_7, R.drawable.touch30_time_8,
  R.drawable.touch30_time_9,
)
private val clockFont = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
  color = Color.White, shadow = Shadow(Color.Black.copy(.94f), Offset(1f, 2f), 3f))
private val shade = Brush.verticalGradient(0f to Color.Transparent, .63f to Color.Transparent,
  .83f to Color.Black.copy(.16f), 1f to Color.Black.copy(.66f))

@Composable
private fun GalaxyDigits(time: Long, unit: Dp) {
  val context = LocalContext.current
  val clock = DateFormat.getTimeFormat(context).format(Date(time))
  val full = DateFormat.is24HourFormat(context)
  val calendar = Calendar.getInstance().apply { timeInMillis = time }
  val hour = calendar[Calendar.HOUR_OF_DAY]
  val prefix = if (full) hour.toString().padStart(2, '0') else ((hour + 11) % 12 + 1).toString()
  val suffix = calendar[Calendar.MINUTE].toString().padStart(2, '0')
  val digits = "$prefix:$suffix"
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(Modifier.clearAndSetSemantics { contentDescription = clock }, verticalAlignment = Alignment.CenterVertically) {
      for (digit in digits) {
        val width = when (digit) {
          '1' -> 90f
          ':' -> 50f
          else -> 102f
        }
        val id = if (digit == ':') R.drawable.touch30_time_dot else numbers[digit.digitToInt()]
        Image(painterResource(id), null, Modifier.size(unit * width, unit * 132f))
      }
    }
  }
}

@Composable
internal fun TouchWidget(
  stats: HomeStats, access: Boolean, refreshing: Boolean, open: HomeLink, refresh: () -> Unit, modifier: Modifier,
) {
  val time = senseTime()
  val locale = LocalConfiguration.current.locales[0]
  val date = remember(locale, time) { DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), time).toString() }
  val shape = RoundedCornerShape(4.dp)
  val full = DateFormat.is24HourFormat(LocalContext.current)
  val disk = stats.storage
  val available = access && disk.totalBytes > 0
  val detail = when {
    available -> stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes))
    access -> stringResource(R.string.loading)
    else -> stringResource(R.string.permission_grant)
  }
  val motion = LocalMotion.current
  val spin = if (refreshing && motion) {
    rememberInfiniteTransition(label = "storage").animateFloat(0f, 360f,
      infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "refresh")
  } else null
  BoxWithConstraints(modifier.aspectRatio(700f / 418f).shadow(1.dp, shape)
    .clip(shape).border(.7.dp, Color(0x950b3654), shape)
    .clickable(role = Role.Button, onClickLabel = open.title, onClick = open.open)) {
    val unit = maxWidth / 700
    val scale = (maxWidth.value / 350f).coerceIn(.75f, 1.24f)
    val backdrop = Modifier.matchParentSize().graphicsLayer {
      scaleX = 1.50f
      scaleY = 1.42f
    }
    Image(painterResource(R.drawable.touch30_sky), null, backdrop, contentScale = ContentScale.FillBounds)
    Image(painterResource(R.drawable.touch30_land), null, backdrop, contentScale = ContentScale.FillBounds)
    Box(Modifier.matchParentSize().background(shade))
    Image(painterResource(R.drawable.touch30_weather_widget_emboss_day), null,
      Modifier.align(Alignment.TopCenter).padding(1.dp).fillMaxWidth().height(unit * 28), contentScale = ContentScale.FillBounds)
    Box(Modifier.align(Alignment.TopCenter).padding(top = unit * 38).fillMaxWidth(), contentAlignment = Alignment.Center) {
      GalaxyDigits(time, unit)
      if (!full) Text(DateFormat.format("a", time).toString(), Modifier.align(Alignment.BottomEnd)
        .padding(bottom = unit * 12, end = unit * 20).widthIn(max = unit * 98),
        color = Color.White, style = clockFont, fontSize = (21f * scale).sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(date, Modifier.align(Alignment.TopCenter).padding(top = unit * 179),
      style = clockFont, color = Color(0xfffffabc), fontSize = (20 * scale).sp,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = unit * 25, bottom = unit * 5),
      verticalAlignment = Alignment.CenterVertically) {
      if (available) {
        Text("${disk.usedPercent}%", Modifier.padding(end = 8.dp), style = clockFont.copy(fontWeight = FontWeight.Normal),
          fontSize = (31 * scale).sp, maxLines = 1)
      }
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
        if (access) Text(open.title, style = clockFont, fontSize = (14 * scale).sp,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = clockFont.copy(fontWeight = FontWeight.Normal), fontSize = (14 * scale).sp,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (access) Box(Modifier.size(48.dp).clickable(enabled = !refreshing, role = Role.Button, onClick = refresh),
        contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.touch30_widget_btn_refresh),
          stringResource(if (refreshing) R.string.loading else R.string.refresh),
          Modifier.size(21.dp).graphicsLayer { rotationZ = spin?.value ?: 0f })
      } else Spacer(Modifier.width(14.dp))
    }
  }
}
