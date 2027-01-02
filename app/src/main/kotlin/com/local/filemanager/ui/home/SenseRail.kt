package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.letter
import kotlin.math.abs
import kotlin.math.roundToInt

internal val senseHeading = letter(Style.Sense, 30, 37, 235)
internal val senseBody = letter(Style.Sense, 23, 28, 295)
internal val senseCaption = letter(Style.Sense, 16, 20, 325)
internal val senseGreen = Color(0xff9fce3a)

internal class SenseTab(val title: String, val art: ImageVector, val link: HomeLink? = null)

internal fun Modifier.senseFloor() = drawWithCache {
  val width = size.width
  val height = size.height
  val horizon = height * .535f
  val floor = height * .39f
  val tiles = Path()
  fun point(x: Float, y: Float) = Offset(width * (.5f + x * (.078f + y * .422f)), horizon + y * floor)
  val stops = floatArrayOf(0f, .007f, .018f, .034f, .056f, .087f, .132f, .203f, .324f, .53f, .84f, 1.24f)
  for (row in 0 until stops.lastIndex) {
    val depth = stops[row + 1] - stops[row]
    val front = stops[row + 1] - depth * .097f
    val back = stops[row] + depth * .052f
    for (column in -7..6) {
      val left = column + .036f
      val right = column + .964f
      val a = point(left, back)
      val b = point(right, back)
      val c = point(right, front)
      val d = point(left, front)
      val edge = (b.x - a.x) * .063f
      val side = depth * floor * .123f
      tiles.moveTo(a.x + edge, a.y)
      tiles.lineTo(b.x - edge, b.y)
      tiles.quadraticTo(b.x, b.y, b.x + (c.x - b.x) * .1f, b.y + side)
      tiles.lineTo(c.x - (c.x - b.x) * .1f, c.y - side)
      tiles.quadraticTo(c.x, c.y, c.x - edge, c.y)
      tiles.lineTo(d.x + edge, d.y)
      tiles.quadraticTo(d.x, d.y, d.x - (d.x - a.x) * .1f, d.y - side)
      tiles.lineTo(a.x + (d.x - a.x) * .1f, a.y + side)
      tiles.quadraticTo(a.x, a.y, a.x + edge, a.y)
      tiles.close()
    }
  }
  val fade = Brush.verticalGradient(0f to Color(0xff0a0a0a), .22f to Color(0xff19191a),
    .4f to Color(0xff151516), .8f to Color.Black, 1f to Color.Black, startY = horizon,
    endY = (horizon + floor).coerceAtLeast(horizon + 1f))
  onDrawBehind {
    drawRect(Color.Black)
    clipRect { drawPath(tiles, fade) }
  }
}

internal fun Modifier.senseShade() = drawWithCache {
  val band = Brush.verticalGradient(listOf(Color.Black, Color(0xff202020)))
  val line = 1.dp.toPx().coerceAtLeast(1f)
  onDrawBehind {
    drawRect(band)
    var y = size.height
    while (y > 0) {
      drawLine(Color.Black.copy(.7f), Offset(0f, y), Offset(size.width, y), line * .45f)
      y -= line * 1.38f
    }
    drawRect(Color(0xff303030), size = Size(size.width, line * .6f))
  }
}

internal fun Modifier.senseRule() = drawWithCache {
  val d = 1.dp.toPx().coerceAtLeast(1f)
  val dash = PathEffect.dashPathEffect(floatArrayOf(d * .78f, d))
  onDrawBehind {
    val y = size.height - d * .5f
    drawLine(Color(0xffb3b3b4), Offset(0f, y), Offset(size.width, y), d * .65f, pathEffect = dash)
  }
}

private val glass = Brush.verticalGradient(0f to Color(0xff666667), .35f to Color(0xff404040),
  .76f to Color(0xff111112), 1f to Color(0xff070708))

internal fun Modifier.senseGlass() = drawWithCache {
  val curve = Path().apply {
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height * .34f)
    quadraticTo(size.width * .5f, size.height * .19f, 0f, size.height * .34f)
    close()
  }
  val edge = Brush.verticalGradient(listOf(Color.White.copy(.46f), Color.White.copy(.08f)))
  onDrawBehind {
    drawRect(glass)
    drawPath(curve, Color.White.copy(.075f))
    drawRect(edge, style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
  }
}

@Composable
internal fun Silver(art: ImageVector, label: String?, active: Boolean, modifier: Modifier) {
  val ink = if (active) Brush.verticalGradient(0f to Color.White, .46f to Color(0xfff9f9f9),
    1f to Color(0xffbababc)) else Brush.verticalGradient(listOf(Color(0xffaaaaac), Color(0xff79797b)))
  Icon(art, label, modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(ink, blendMode = BlendMode.SrcIn)
  }, tint = Color.White)
}

@Composable
internal fun SenseRail(
  tabs: List<SenseTab>, pager: PagerState, compact: Boolean, drag: Int?,
  scrub: (Int?) -> Unit, select: (Int) -> Unit,
) {
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val active = (drag ?: pager.currentPage).coerceIn(tabs.indices)
  val position by animateFloatAsState(active.toFloat(), tween(if (motion) 150 else 0), label = "tab")
  val height = if (compact) 59.dp else 74.dp
  val choose = rememberUpdatedState(select)
  BoxWithConstraints(Modifier.fillMaxWidth().height(height).clipToBounds().selectableGroup()
    .pointerInput(tabs.size, rtl) {
      fun tab(x: Float): Int {
        val fraction = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
        return ((if (rtl) 1f - fraction else fraction) * tabs.lastIndex).roundToInt()
      }
      var held = -1
      fun preview(x: Float) {
        held = tab(x)
        scrub(held)
      }
      detectHorizontalDragGestures(
        onDragStart = { preview(it.x) },
        onDragCancel = { scrub(null) },
        onDragEnd = { if (held in tabs.indices) choose.value(held); scrub(null) },
        onHorizontalDrag = { change, _ -> change.consume(); preview(change.position.x) },
      )
    }) {
    val count = if (maxWidth < 500.dp) minOf(5, tabs.size) else tabs.size
    val slot = maxWidth / (count + .42f)
    val lens = slot * 1.42f
    val track = height * .81f
    val start = (position - (count - 1) * .5f).coerceIn(0f, (tabs.size - count).toFloat())
    val glow = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(track).drawWithCache {
      val stripe = 1.45.dp.toPx()
      val surface = Brush.verticalGradient(0f to Color(0xff252525), .6f to Color(0xff303030), 1f to Color(0xff131313))
      onDrawBehind {
        drawRect(surface)
        var x = 0f
        while (x < size.width) {
          drawLine(Color.Black.copy(.47f), Offset(x, 0f), Offset(x, size.height), stripe * .46f)
          x += stripe
        }
        drawRect(Color.Gray.copy(.38f), size = Size(size.width, .7.dp.toPx()))
      }
    }
    Spacer(glow)
    val radius = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)
    Box(Modifier.offset(x = slot * (position - start)).width(lens).fillMaxHeight()
      .shadow(6.dp, radius).clip(radius).senseGlass())
    tabs.forEachIndexed { index, tab ->
      val delta = index - position
      val t = (1f - abs(delta)).coerceIn(0f, 1f)
      val selected = index == active
      val x = slot * (index - start + .21f + .21f * delta.coerceIn(-1f, 1f))
      val visible = index >= start - .9f && index < start + count
      if (visible) Box(
        Modifier.align(Alignment.BottomStart).offset(x = x).width(slot).height(track + (height - track) * t)
          .selectable(selected, role = Role.Tab) { select(index) },
        contentAlignment = Alignment.Center,
      ) {
        Silver(tab.art, tab.title, selected, Modifier.size(minOf(slot * .78f, track * .73f + 7.dp * t)))
      }
    }
  }
}

@Composable
internal fun SensePreview(tab: SenseTab) {
  Column(Modifier.fillMaxSize().background(Color.Black.copy(.84f)).clearAndSetSemantics { },
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Silver(tab.art, null, true, Modifier.size(110.dp))
    Text(tab.title, Modifier.padding(12.dp), style = senseHeading, color = Color.White, textAlign = TextAlign.Center,
      maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}
