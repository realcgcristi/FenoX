package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.letter
import kotlinx.coroutines.delay
import java.util.Date

internal val ps2Blue = Color(0xFF88D1FF)
private val menuType = letter(Style.Ps2, 30, 34, 485).copy(textAlign = TextAlign.Center)
private val hudType = letter(Style.Ps2, 20, 23, 570).copy(textAlign = TextAlign.Center)
private val flare = Shadow(Color(0xBC3F95E5), Offset.Zero, 7f)

@Composable
internal fun Ps2Text(
  value: String,
  point: Int,
  color: Color = Color.White,
  modifier: Modifier = Modifier,
  glow: Boolean = false,
  outline: Boolean = false,
) {
  val type = (if (point >= 24) menuType else hudType).copy(color = color, lineHeight = (point + 4).sp,
    shadow = if (glow) flare else null)
  val measure = TextAutoSize.StepBased(10.sp, point.sp, 1.sp)
  Box(modifier, contentAlignment = Alignment.Center) {
    if (outline) BasicText(value, Modifier.clearAndSetSemantics { }, style = type.copy(color = Color(0xFF050714),
      drawStyle = Stroke(width = point * .20f, join = StrokeJoin.Round)), maxLines = 1, autoSize = measure,
      overflow = TextOverflow.Ellipsis)
    BasicText(value, style = type, maxLines = 1, autoSize = measure, overflow = TextOverflow.Ellipsis)
  }
}

private enum class Symbol(val hue: Color) {
  Cross(Color(0xFFA8B8FF)),
  Circle(Color(0xFFFD8185)),
  Square(Color(0xFFF9A9DD)),
  Triangle(Color(0xFF76F8CA)),
}

@Composable
private fun RowScope.PadButton(symbol: Symbol, label: Int, small: Boolean, invoke: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Row(Modifier.weight(1f).clickable(source, null, role = Role.Button, onClick = invoke).heightIn(min = 48.dp)
    .padding(horizontal = 4.dp).graphicsLayer {
      scaleX = if (down) .94f else 1f
      scaleY = scaleX
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
    Canvas(Modifier.size(if (small) 21.dp else 24.dp)) {
      val r = size.minDimension / 2f
      val color = symbol.hue
      val width = r * .19f
      drawCircle(if (down) color.copy(alpha = .37f) else Color(0xFF1F202B))
      drawCircle(Color(0xFF060711), r * .88f)
      when (symbol) {
        Symbol.Cross -> {
          val d = Offset(r * .54f, r * .54f)
          val mirror = Offset(d.x, -d.y)
          drawLine(color, center - d, center + d, width)
          drawLine(color, center - mirror, center + mirror, width)
        }
        Symbol.Circle -> drawCircle(color, r * .65f, style = Stroke(width))
        Symbol.Square -> drawRect(color, center - Offset(r * .55f, r * .55f), Size(r * 1.10f, r * 1.10f),
          style = Stroke(width))
        Symbol.Triangle -> {
          val top = center - Offset(0f, r * .70f)
          val start = center + Offset(-r * .70f, r * .56f)
          val end = center + Offset(r * .70f, r * .56f)
          drawLine(color, top, start, width, StrokeCap.Round)
          drawLine(color, start, end, width, StrokeCap.Round)
          drawLine(color, end, top, width, StrokeCap.Round)
        }
      }
    }
    Spacer(Modifier.width(6.dp))
    Ps2Text(stringResource(label), if (small) 17 else 20, if (down) symbol.hue else Color(0xFFE6E9FB))
  }
}

@Composable
internal fun Ps2Buttons(
  boot: Boolean,
  info: Boolean,
  pending: Boolean,
  compact: Boolean,
  extra: Int,
  enter: () -> Unit,
  back: () -> Unit,
  find: () -> Unit,
  more: () -> Unit,
) {
  val list = !pending && !boot && !info
  val label = if (info) R.string.whats_new else R.string.ps2_enter
  BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = if (compact) 2.dp else 7.dp),
    contentAlignment = Alignment.Center) {
    val space = boot && maxWidth >= 630.dp
    val split = list && maxWidth < 480.dp && !compact
    val small = compact || (list && !split && maxWidth < 620.dp) || (info && maxWidth < 465.dp)
    Column(Modifier.widthIn(max = 900.dp)) {
      Row(Modifier.fillMaxWidth()) {
        if (space) Spacer(Modifier.weight(.88f))
        PadButton(Symbol.Cross, label, small, enter)
        if (!boot) PadButton(Symbol.Circle, R.string.player_back, small, back)
        if (list && !split) PadButton(Symbol.Square, R.string.search, small, find)
        if (!pending && !split) PadButton(Symbol.Triangle, extra, small, more)
      }
      if (split) Row(Modifier.fillMaxWidth()) {
        PadButton(Symbol.Square, R.string.search, small, find)
        PadButton(Symbol.Triangle, extra, small, more)
      }
    }
  }
}

private val midnight = Brush.linearGradient(listOf(Color(0xFF101737), Color(0xFF040B1D), Color(0xFF060914), Color(0xFF111327)))

@Composable
internal fun Ps2Version(version: String, wide: Boolean, notes: () -> Unit) {
  val context = LocalContext.current
  val now by produceState(System.currentTimeMillis()) {
    while (true) {
      value = System.currentTimeMillis()
      delay(1000L - value % 1000)
    }
  }
  val clock = Date(now)
  val stamp = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm:ss" else "hh:mm:ss a", clock)
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 7.dp),
      horizontalArrangement = Arrangement.SpaceBetween) {
      Ps2Text(DateFormat.getDateFormat(context).format(clock), 18)
      Ps2Text(stamp.toString(), 18)
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(midnight), contentAlignment = Alignment.Center) {
      val size = if (wide) minOf(maxWidth * .42f, maxHeight * .93f, 400.dp)
        else minOf(maxWidth * .86f, maxHeight * .55f, 390.dp)
      val center = if (wide) maxWidth * .224f else 0.dp
      Ps2Clock(Modifier.size(size).offset(-center, if (wide) 0.dp else -(size * .35f))
        .graphicsLayer {
          rotationX = 12f
          rotationY = -24f
        })
      val raise = if (wide) 0.dp else size * .5f
      Column(Modifier.width(if (wide) maxWidth * .49f else maxWidth * .92f).offset(center, raise)
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.whats_new), onClick = notes)
        .padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Ps2Text(stringResource(R.string.app_name), 32, ps2Blue, glow = true)
        Ps2Text(stringResource(R.string.settings_version, version), 23)
        Spacer(Modifier.height(15.dp))
        Ps2Text(Build.MODEL, 19, Color(0xFFCED9E8))
        Ps2Text("Android " + Build.VERSION.RELEASE, 19, Color(0xFFCED9E8))
      }
    }
  }
}
