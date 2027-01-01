package com.local.filemanager.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalMotion
import kotlin.math.*

internal val xboxFont = FontFamily(Font(R.font.xbox30))

internal fun xboxArt(name: String): Int? = when (name) {
  "home", "computer", "launcher" -> R.drawable.xbox30_xbox4
  "drive", "storage", "apps", "applications" -> R.drawable.xbox30_xboxlogo128
  "folder", "folders", "smart" -> R.drawable.xbox30_folder
  "music", "audio", "video", "movies", "play" -> R.drawable.xbox30_play
  else -> bladeArt(name) ?: lunaArt(name)
}

@Composable
internal fun XboxBackdrop(modifier: Modifier = Modifier) {
  val wall = ImageBitmap.imageResource(R.drawable.xbox30_cellwall)
  Box(modifier.background(Color(0xff001102)).drawWithCache {
    val r = size.maxDimension.coerceAtLeast(1f)
    val center = size.center
    val mesh = Path()
    val range = 19
    fun project(x: Float, y: Float): Offset {
      val d = x * x + y * y
      val warp = .54f / (.46f + d * .33f)
      return center + Offset(x * warp * size.width, y * warp * size.height)
    }
    fun curve(x: Int, y: Int, horizontal: Boolean) {
      val scale = 1f / range
      for (t in 0..5) {
        val u = (x + if (horizontal) t / 5f else 0f) * scale
        val v = (y + if (horizontal) 0f else t / 5f) * scale
        val pt = project(u, v)
        if (t == 0) mesh.moveTo(pt.x, pt.y) else mesh.lineTo(pt.x, pt.y)
      }
    }
    for (x in -range until range) for (y in -range until range) {
      if (x * x + y * y < 36) continue
      curve(x, y, true)
      curve(x, y, false)
    }
    val shade = Brush.radialGradient(0f to Color(0xff000700), .5f to Color(0xff011903),
      .82f to Color(0xff092509), 1f to Color(0xff011202), radius = r * .8f)
    val lines = Brush.radialGradient(0f to Color.Transparent, .44f to Color(0x0569c634),
      .86f to Color(0x286bac35), 1f to Color(0x116c9430), radius = r * .61f)
    val cell = ShaderBrush(ImageShader(wall, TileMode.Mirror, TileMode.Mirror))
    onDrawBehind {
      drawRect(shade)
      drawRect(cell, alpha = .026f)
      drawPath(mesh, lines, style = Stroke(.88.dp.toPx()))
      for (y in 0 until size.height.toInt() step 4) {
        drawLine(Color(0x0b000000), Offset(0f, y.toFloat()), Offset(size.width, y.toFloat()))
      }
    }
  })
}

@Composable
internal fun XboxOrb(modifier: Modifier, selected: Int) {
  val motion = LocalMotion.current
  val t = if (!motion) remember { mutableFloatStateOf(.025f) }
  else rememberInfiniteTransition(label = "dashboard").animateFloat(0f, 1f,
    infiniteRepeatable(tween(26500, easing = LinearEasing)), label = "reactor")
  val turn = animateFloatAsState(selected * 12f, if (motion) spring(.68f, 160f) else snap(), label = "turn")
  Box(modifier.aspectRatio(1f).drawWithCache {
    val origin = size.center
    val r = (size.minDimension / 2f).coerceAtLeast(1f)
    val halo = Brush.radialGradient(0f to Color(0xff0f2d03), .7f to Color(0xff031104),
      .82f to Color(0x6330660d), 1f to Color.Transparent, radius = r * .99f)
    val glow = Brush.radialGradient(0f to Color(0x52ffff04), .51f to Color(0x50acff07),
      .82f to Color(0x3027ff06), 1f to Color.Transparent, radius = r)
    val wing = Path().apply {
      moveTo(-.56f * r, -.05f * r)
      cubicTo(-.76f * r, -.33f * r, -.54f * r, -.83f * r, -.13f * r, -.97f * r)
      cubicTo(.07f * r, -1.02f * r, .40f * r, -.18f * r, .09f * r, .12f * r)
      cubicTo(.14f * r, -.33f * r, -.24f * r, -.54f * r, -.56f * r, -.05f * r)
      close()
    }
    val vapor = Brush.linearGradient(listOf(Color(0x07218407), Color(0x280f7306), Color(0x417cb638),
      Color(0x0522920f), Color(0x370b7e04)), Offset(-r * .33f, 0f), Offset(r * .26f, -.3f * r))
    val membrane = Brush.radialGradient(0f to Color.Transparent, .74f to Color(0x0b72ff16),
      .94f to Color(0x4179df1e), .99f to Color(0x928ffb25), 1f to Color.Transparent,
      center = Offset.Zero, radius = r * .68f)
    val pearl = Brush.radialGradient(0f to Color.Transparent, .52f to Color(0x303bfd22),
      .91f to Color(0x5df8ff59), .98f to Color(0xa6fdffa0), 1f to Color.Transparent,
      center = Offset.Zero, radius = r * .17f)
    onDrawWithContent {
      val phase = t.value * 2f * PI.toFloat()
      val angle = t.value * 360f + turn.value
      drawCircle(halo, r)
      drawCircle(Color(0x3644761a), r * .82f, style = Stroke(r * .016f))
      drawCircle(Color(0x1819a23c), r * .798f, style = Stroke(r * .046f))
      translate(origin.x, origin.y) {
        for (i in 0..2) rotate(angle + i * 120f, Offset.Zero) {
          drawPath(wing, vapor)
          drawPath(wing, Color(0x1729a525), style = Stroke(r * .005f))
        }
      }
      drawContent()
      drawCircle(glow, r, alpha = .58f + .27f * sin(phase * 5))
      translate(origin.x, origin.y) {
        rotate(angle * .5f, Offset.Zero) {
          scale(.96f, 1.04f, Offset.Zero) { drawCircle(membrane, r * .68f, Offset.Zero) }
        }
        for (i in 0..2) {
          val beta = i * 2.0944f + phase + .34f
          rotate(beta * 57.29578f + turn.value, Offset.Zero) {
            translate(r * .55f, r * .05f) {
              scale(.74f + .15f * sin(beta), 1.43f, Offset.Zero) {
                drawCircle(pearl, r * .17f, Offset.Zero)
              }
            }
          }
        }
      }
    }
  }, contentAlignment = Alignment.Center) {
    Image(painterResource(R.drawable.xbox30_xbox4), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
  }
}

internal fun Modifier.xboxBall(active: Boolean, color: Color = Color(0xffa4ef43)) = drawWithCache {
  val r = (size.minDimension * .5f).coerceAtLeast(1f)
  val bubble = Brush.radialGradient(0f to if (active) Color(0xff8a8633) else Color(0xff000700),
    .46f to if (active) Color(0xff687626) else Color(0xff051806),
    .72f to color.copy(.42f), .89f to color.copy(.84f), .98f to color.copy(.30f), 1f to Color.Transparent,
    radius = r)
  val reflection = Brush.linearGradient(listOf(Color.White.copy(.66f), color.copy(.08f), Color.Transparent),
    start = Offset(r * .23f, 0f), end = Offset(r * .97f, r * .94f))
  onDrawBehind {
    drawCircle(bubble, r)
    drawCircle(reflection, r * .88f)
    drawArc(color.copy(.74f), 45f, 75f, false, size = size, style = Stroke(.9.dp.toPx()))
  }
}
