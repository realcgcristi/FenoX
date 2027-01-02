package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.letter
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Date

internal fun walkmanArt(name: String): Int? = when (name) {
  "drive" -> R.drawable.walk29_drive
  "storage" -> R.drawable.walk29_storage
  "downloads", "update" -> R.drawable.walk29_downloads
  "camera" -> R.drawable.walk29_camera
  "pictures", "image" -> R.drawable.walk29_pictures
  "audio", "disc", "music" -> R.drawable.walk29_music
  "video", "movies" -> R.drawable.walk29_movies
  "documents" -> R.drawable.walk29_documents
  "text", "file" -> R.drawable.walk29_text
  "pdf" -> R.drawable.walk29_pdf
  "apps", "applications" -> R.drawable.walk29_apps
  "new", "bell" -> R.drawable.walk29_new
  "recent" -> R.drawable.walk29_recent
  "tags" -> R.drawable.walk29_tags
  "trash" -> R.drawable.walk29_trash
  "folder" -> R.drawable.walk29_folder
  "archive", "zips" -> R.drawable.walk29_archive
  "smart" -> R.drawable.walk29_smart
  "language", "network" -> R.drawable.walk29_network
  "remote" -> R.drawable.walk29_remote
  "preferences", "settings" -> R.drawable.walk29_settings
  "appearance" -> R.drawable.walk29_appearance
  "search" -> R.drawable.walk29_search
  "details" -> R.drawable.walk29_info
  "edit" -> R.drawable.walk29_edit
  "refresh" -> R.drawable.walk29_refresh
  "headset" -> R.drawable.walk29_headset
  else -> null
}

internal val walkShadow = Shadow(Color(0xB55D1000), Offset(0f, 2f), 3f)
private val clockType = letter(Style.Walkman, 16, 20, 690).copy(color = Color.White, shadow = walkShadow,
  fontFeatureSettings = "tnum")

@Composable
internal fun WalkmanBackdrop(modifier: Modifier = Modifier) {
  val black = MaterialTheme.colorScheme.background == Color.Black
  val shift = if (LocalMotion.current && !black) {
    val transition = rememberInfiniteTransition(label = "silk")
    transition.animateFloat(0f, 1f, infiniteRepeatable(
      tween(9700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sweep")
  } else null
  Box(modifier.fillMaxSize().drawWithCache {
    val w = size.width
    val h = size.height
    val ground = Brush.verticalGradient(
      0f to Color(0xFFDE400A), .17f to Color(0xFFC52D03),
      .45f to Color(0xFFC02605), .81f to Color(0xFFC92204), 1f to Color(0xFFE4480A))
    val upper = Path().apply {
      moveTo(-.5f * w, -.35f * h)
      lineTo(1.6f * w, -.35f * h)
      lineTo(1.6f * w, .29f * h)
      cubicTo(1.12f * w, .48f * h, .56f * w, .22f * h, .30f * w, .18f * h)
      cubicTo(0f, .13f * h, -.12f * w, .24f * h, -.5f * w, .36f * h)
      close()
    }
    val lower = Path().apply {
      moveTo(-.55f * w, .74f * h)
      cubicTo(.07f * w, .50f * h, .35f * w, .76f * h, .72f * w, .78f * h)
      cubicTo(1.07f * w, .81f * h, 1.21f * w, .62f * h, 1.55f * w, .53f * h)
      lineTo(1.55f * w, 1.30f * h)
      lineTo(-.55f * w, 1.30f * h)
      close()
    }
    val tail = Path().apply {
      moveTo(-.50f * w, .52f * h)
      cubicTo(.06f * w, .45f * h, .08f * w, .91f * h, .73f * w, .89f * h)
      cubicTo(1.02f * w, .88f * h, 1.18f * w, .75f * h, 1.5f * w, .61f * h)
      lineTo(1.5f * w, 1.35f * h)
      lineTo(-.50f * w, 1.35f * h)
      close()
    }
    val sunlight = Brush.linearGradient(listOf(Color(0x66FF7C00), Color(0x0FF53800), Color(0x73FF7708)),
      Offset(0f, -.2f * h), Offset(w, .34f * h))
    val flame = Brush.linearGradient(listOf(Color(0x27FF5A00), Color(0x49FF7A0E), Color(0x09F52D00)),
      Offset(0f, .65f * h), Offset(.91f * w, .99f * h))
    val sweep = Brush.horizontalGradient(listOf(Color(0x06AE1300), Color(0x57B31400), Color(0x30F46F04)))
    onDrawBehind {
      if (black) drawRect(Color.Black) else {
        val x = ((shift?.value ?: .5f) - .5f) * w
        drawRect(ground)
        translate(x * .52f, x * .02f) { drawPath(upper, sunlight) }
        translate(-x * .66f, x * .022f) { drawPath(lower, flame) }
        translate(x * .44f, 0f) { drawPath(tail, sweep) }
      }
    }
  })
}

@Composable
internal fun WalkmanStatus(refreshing: Boolean, compact: Boolean) {
  val context = LocalContext.current
  val now by produceState(System.currentTimeMillis()) {
    while (true) {
      value = System.currentTimeMillis()
      delay(60_000L - value % 60_000L)
    }
  }
  val battery = remember(now) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      ?.takeIf { it in 0..100 }
  }
  val network = remember(now) {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    runCatching { manager?.getNetworkCapabilities(manager.activeNetwork) }.getOrNull()
  }
  val strength = if (Build.VERSION.SDK_INT >= 29 && network != null) {
    network.signalStrength.takeIf { it in -140..0 }?.let {
      if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) ((it + 100) / 10).coerceIn(1, 5)
      else ((it + 130) / 12).coerceIn(1, 5)
    }
  } else null
  Box(Modifier.fillMaxWidth().height(if (compact) 25.dp else 34.dp).padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center) {
    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
      if (strength != null) {
        Canvas(Modifier.size(35.dp, 19.dp)) {
          repeat(5) { n ->
            val h = (5 + n * 3).dp.toPx()
            val x = (n * 7).dp.toPx()
            val top = Offset(x, size.height - h)
            val bounds = Size(5.5.dp.toPx(), h)
            drawRect(if (n < strength) Color(0xFF049DC7) else Color(0x7F532A28), top, bounds)
            drawRect(Color.White, top, bounds, style = Stroke(1.dp.toPx()))
          }
        }
      } else if (network != null) {
        val id = if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) R.drawable.walk29_remote
          else R.drawable.walk29_network
        Image(painterResource(id), null, Modifier.size(24.dp))
      }
      if (refreshing) Image(painterResource(R.drawable.walk29_refresh), null, Modifier.padding(start = 4.dp).size(20.dp))
    }
    BasicText(DateFormat.getTimeFormat(context).format(Date(now)), style = clockType, maxLines = 1)
    if (battery != null) {
      val label = NumberFormat.getPercentInstance().format(battery / 100.0)
      Box(Modifier.align(Alignment.CenterEnd).size(39.dp, 17.dp).semantics { contentDescription = label }
        .drawWithCache {
          val px = 1.dp.toPx()
          val radius = CornerRadius(1.6f * px)
          val inset = Offset(5f * px, 2.5f * px)
          val body = Size(size.width - 3f * px, size.height)
          val juice = Size((size.width - 7.5f * px) * battery / 100f, size.height - 5f * px)
          val tint = if (battery <= 15) Color(0xFFE3310F) else Color(0xFF44BA0E)
          val fill = Brush.verticalGradient(0f to tint, .28f to Color.White, .46f to tint,
            .80f to lerp(tint, Color.Black, .26f), 1f to tint)
          onDrawBehind {
            drawRect(Color.White, Offset(0f, size.height * .25f), Size(4f * px, size.height * .50f))
            drawRoundRect(Color(0xFF747C77), Offset(3f * px, 0f), body, radius)
            drawRoundRect(Color.White, Offset(3f * px, 0f), body, radius, style = Stroke(1.6f * px))
            drawRect(fill, inset, juice)
          }
        })
    }
  }
}
