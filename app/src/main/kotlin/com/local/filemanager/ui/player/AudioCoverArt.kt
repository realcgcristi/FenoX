package com.local.filemanager.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.swipe
import com.local.filemanager.ui.theme.Signal
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.aquaBlue
import com.local.filemanager.ui.theme.consoleKey
import com.local.filemanager.ui.theme.radius
import com.local.filemanager.ui.theme.trim
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.crystal

/**
 * Album cover with a themed placeholder when no artwork is available.
 * Used by both the full audio player and the mini player bar.
 */
@Composable
fun AudioCoverArt(
  artworkUri: String?,
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 14.dp,
  glyphFraction: Float = 0.40f,
) {
  val context = LocalContext.current
  val inspection = LocalInspectionMode.current
  val uri = artworkUri?.takeIf { it.isNotBlank() }
  val key = uri?.let { ThumbnailLoader.cacheKey(it, COVER_SIZE_PX) }
  var bitmap by remember(key) {
    mutableStateOf(if (key != null) ThumbnailLoader.cached(key) else null)
  }
  LaunchedEffect(key, inspection) {
    // Previews have no media decoders, so keep the placeholder there.
    if (!inspection && bitmap == null && uri != null) {
      val embedded = if (uri.startsWith("file:///")) com.local.filemanager.data.Cover.Audio else null
      bitmap = ThumbnailLoader.load(context, uri, COVER_SIZE_PX, cover = embedded)
    }
  }

  val glass = LocalGlass.current
  val style = playerStyle()
  if (style?.classic == true && bitmap == null) {
    BlankAlbum(style, modifier)
    return
  }
  if (style.deck && bitmap == null) {
    val pre = style == Style.Palm
    val sleeve = remember(pre) {
      Brush.linearGradient(if (pre) listOf(Color(0xFF243E50), Color(0xFF4784AC), Color(0xFF0B2039))
        else listOf(Color(0xFFACD8FF), Color(0xFF2868A4), Color(0xFF12366B)))
    }
    Box(modifier.background(sleeve, RoundedCornerShape(cornerRadius)), contentAlignment = Alignment.Center) {
      if (pre) Record(full = true) {
        Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(.74f), MaterialTheme.colorScheme.onSurface)
      } else {
        Box(Modifier.fillMaxSize(.6f).graphicsLayer { rotationZ = -12f }
          .shadow(3.dp, RoundedCornerShape(3.dp)).background(Color(0xFF88ACD5)))
        Box(Modifier.fillMaxSize(.56f).graphicsLayer { rotationZ = 4f }
          .shadow(3.dp, RoundedCornerShape(3.dp)).background(Color(0xFFDFEDFF)))
        Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(.54f), bladeInk)
      }
    }
    return
  }
  if (LocalAqua.current && bitmap == null) {
    val disc = remember {
      Brush.sweepGradient(listOf(Color(0xFFA8ABB1), Color.White, Color(0xFFB5D9EE), Color(0xFF91949B),
        Color(0xFFEEEAE2), Color.White, Color(0xFFADB8CE), Color(0xFF9A9DA1), Color.White, Color(0xFFA8ABB1)))
    }
    Box(modifier.background(disc, CircleShape).border(1.dp, Color.White.copy(.65f), CircleShape),
      contentAlignment = Alignment.Center) {
      Box(Modifier.fillMaxSize(.29f).border(1.dp, Color(0xFF71747A), CircleShape).padding(2.dp)
        .background(Color(0xFFFBFBFD), CircleShape))
      Box(Modifier.fillMaxSize(.13f).background(Color(0xFF17191D), CircleShape))
      Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(.88f)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
          onDrawWithContent {
            drawContent()
            drawRect(aquaBlue, blendMode = BlendMode.SrcIn)
          }
        })
    }
    return
  }
  if (LocalXmb.current) {
    val shape = RoundedCornerShape(4.dp)
    Box(modifier.shadow(10.dp, shape).border(2.dp, Color.White.copy(.91f), shape).padding(2.dp)
      .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
      val art = bitmap
      if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      else Symbol(R.drawable.xmb_music, Modifier.fillMaxSize(.78f), glow = true)
      Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Color.White.copy(.18f), .45f to Color.Transparent, 1f to Color.Black.copy(.13f))))
    }
    return
  }
  val shape = RoundedCornerShape(cornerRadius)
  val frame = if (glass) {
    modifier.crystal(shape).padding(if (cornerRadius > 24.dp) 6.dp else 2.dp)
  } else modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
  Box(
    modifier = frame,
    contentAlignment = Alignment.Center,
  ) {
    val bmp = bitmap
    if (bmp != null) {
      Image(
        bitmap = bmp,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().clip(shape),
      )
    } else {
      BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        if (glass && side >= 120.dp) {
          Record()
        } else {
          NoteGlyph(
            modifier = Modifier.size(side * glyphFraction),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
internal fun Sleeve(
  uri: String?, index: Int, side: Dp, radius: Dp, previous: (() -> Unit)?, next: (() -> Unit)?,
) {
  val style = playerStyle()
  if (!style.deck) {
    Album(uri, side, radius)
    return
  }
  val motion = LocalMotion.current
  val pre = style == Style.Palm || style?.classic == true
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
  val flick = when {
    !pre || previous == null && next == null -> Modifier
    direction == 1 -> Modifier.swipe(previous, next)
    else -> Modifier.swipe(next, previous)
  }
  AnimatedContent(index to uri, Modifier.size(side).then(flick), transitionSpec = {
    val sign = targetState.first.compareTo(initialState.first) * direction
    when {
      !motion -> EnterTransition.None togetherWith ExitTransition.None
      pre && sign != 0 -> (slideInHorizontally(tween(225)) { it * sign } + fadeIn(tween(160))) togetherWith
        (slideOutHorizontally(tween(180)) { -it * sign } + fadeOut(tween(140)))
      else -> fadeIn(tween(160)) togetherWith fadeOut(tween(110))
    }
  }, label = "album") { item ->
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Album(item.second, side, radius) }
  }
}

@Composable
internal fun Album(uri: String?, side: Dp, radius: Dp) {
  when (val style = playerStyle()) {
    Style.Luna, Style.Ios6, Style.Walkman, Style.Ps2, Style.Sense,
      Style.TouchWiz, Style.Winamp, Style.Xbox, Style.Holo, Style.Win11, Style.Platinum,
      Style.Win98, Style.Switch, Style.Ps4, Style.Ipod, Style.Unity, Style.Next, Style.Newton, Style.Beos, Style.S60, Style.Mobile65,
      Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
      Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> ClassicAlbum(style, uri, side)
    Style.Palm, Style.Blades -> {
      val pre = style == Style.Palm
      val small = side <= 60.dp
      val size = if (small) side else side * if (pre) .81f else .88f
      val corner = RoundedCornerShape(if (pre) 1.dp else 3.dp)
      val tilt = if (pre && !small) Modifier.graphicsLayer { rotationZ = -7.5f } else Modifier
      val frame = Modifier.size(size).then(tilt).shadow(if (small) 2.dp else 8.dp, corner)
        .border(1.dp, if (pre) Color.White.copy(.4f) else bladeInk, corner)
      val jacket = if (pre) frame else frame.background(Brush.linearGradient(listOf(Color.White,
        Color(0xFFAAC0DB), Color.White))).padding(if (small) 2.dp else 4.dp)
      AudioCoverArt(uri, jacket, cornerRadius = 1.dp)
    }
    Style.Vita -> {
      val rim = Brush.radialGradient(.75f to Color.Transparent, 1f to Color.White.copy(.4f))
      val shine = Brush.verticalGradient(listOf(Color.White.copy(.75f), Color.White.copy(0f)))
      Box(Modifier.size(side).shadow(6.dp, CircleShape).border(1.dp, style.trim(), CircleShape).padding(1.dp),
        contentAlignment = Alignment.Center) {
        if (uri != null) AudioCoverArt(uri, Modifier.fillMaxSize(), cornerRadius = side / 2)
        else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF9A002E),
          Color(0xFFFF6590))), CircleShape), contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(.61f), Color.White)
        }
        Box(Modifier.fillMaxSize().background(rim, CircleShape))
        Box(Modifier.align(Alignment.TopCenter).padding(top = side * .025f).size(side * .75f, side * .42f)
          .background(shine, CircleShape))
      }
    }
    Style.ThreeDS, Style.Wii -> {
      val edge = RoundedCornerShape(style.radius())
      val frame = Modifier.size(side).shadow(3.dp, edge).consoleKey(style, false, false).padding(side * .045f)
      AudioCoverArt(uri, frame, cornerRadius = style.radius() * .65f)
    }
    Style.Dots -> Box(Modifier.size(side), contentAlignment = Alignment.Center) {
      Record(true) {
        AudioCoverArt(uri, Modifier.fillMaxSize().clip(CircleShape), cornerRadius = 0.dp)
        Box(Modifier.fillMaxSize(.09f).background(Signal, CircleShape))
      }
    }
    Style.Metro -> AudioCoverArt(uri, Modifier.size(side), cornerRadius = 0.dp)
    Style.Aqua, Style.Xmb, Style.Aero -> {
      if (style == Style.Aqua && side <= 60.dp) {
        AudioCoverArt(uri, Modifier.size(side), cornerRadius = 2.dp)
        return
      }
      val aero = style == Style.Aero
      val cover = side * if (aero) .85f else .8f
      val edge = RoundedCornerShape(3.dp)
      val frame = if (aero) Modifier.shadow(10.dp, edge)
        .background(Brush.linearGradient(listOf(Color.White, Color(0xFF91ACBF), Color.White)), edge).padding(2.dp)
      else Modifier
      Box(Modifier.size(cover, side).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
          val mask = Brush.verticalGradient(0f to Color.White, .02f to Color.White.copy(.31f), 1f to Color.Transparent,
            startY = size.width, endY = size.height)
          onDrawWithContent {
            drawContent()
            scale(1f, -1f, Offset(0f, size.width + 2.dp.toPx())) { this@onDrawWithContent.drawContent() }
            drawRect(mask, blendMode = BlendMode.DstIn)
          }
        }) {
        AudioCoverArt(uri, Modifier.size(cover).then(frame), cornerRadius = 2.dp)
      }
    }
    else -> AudioCoverArt(uri, Modifier.size(side), cornerRadius = radius)
  }
}

@Composable
private fun Record(full: Boolean = false, label: @Composable () -> Unit = {
  Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.54f))
}) {
  val sheen = remember {
    val ink = Color(0xFF151517)
    val shine = Color(0xFF57575B)
    Brush.sweepGradient(listOf(ink, shine, ink, ink, ink, shine, ink, ink, ink))
  }
  Box(
    Modifier.fillMaxSize(if (full) .96f else .76f).shadow(8.dp, CircleShape).background(sheen).drawBehind {
      val radius = size.minDimension / 2f
      for (groove in 0..15) {
        drawCircle(Color.White.copy(alpha = 0.075f), radius * (0.49f + groove * 0.032f), style = Stroke(1f))
      }
    },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.fillMaxSize(if (full) .55f else .41f).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).crystal(),
      contentAlignment = Alignment.Center,
    ) {
      label()
    }
  }
}

private const val COVER_SIZE_PX = 512
