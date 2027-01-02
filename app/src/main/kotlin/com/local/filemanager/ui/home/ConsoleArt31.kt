package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.letter
import kotlin.math.PI
import kotlin.math.sin

internal val horizonType = letter(Style.Switch, 16, 21, 510)
internal val orbitType = letter(Style.Ps4, 17, 22, 355)
internal val horizonRed = Color(0xffe60012)
internal val orbitBlue = Color(0xff053c9d)
internal val orbitTile = Brush.verticalGradient(0f to Color(0xff002783), .46f to Color(0xff002783),
  .86f to Color(0xff001e61), 1f to Color(0xff001f64))

internal fun horizonAccent(night: Boolean) = if (night) Color(0xff28f4d0) else Color(0xff00868a)

@Composable
internal fun Modifier.horizonFrame(active: Boolean, round: Boolean = false): Modifier {
  if (!active) return this
  val night = AquaNight
  val color = if (night) Color(0xff22ead7) else Color(0xff00c1bf)
  val pulse = if (LocalMotion.current) {
    val transition = rememberInfiniteTransition(label = "cursor")
    transition.animateFloat(.02f, .8f, infiniteRepeatable(tween(840), RepeatMode.Reverse), label = "focus")
  } else null
  return drawWithCache {
    val corner = CornerRadius(if (round) size.minDimension / 2 else 4.dp.toPx())
    val border = Stroke(3.dp.toPx())
    onDrawWithContent {
      drawContent()
      drawRoundRect(lerp(color, Color(0xff6ec8ff), pulse?.value ?: 0f), cornerRadius = corner, style = border)
    }
  }
}

private fun systemGlyph(name: String) = when (name) {
  "home" -> Icons.Filled.Home
  "drive", "storage", "computer" -> Icons.Filled.Storage
  "downloads", "update" -> Icons.Filled.FileDownload
  "music", "audio", "disc" -> Icons.Filled.MusicNote
  "movies", "video" -> Icons.Filled.Movie
  "picture", "image", "pictures", "camera" -> Icons.Filled.PhotoLibrary
  "documents", "file", "text", "pdf" -> Icons.Filled.Description
  "applications", "apps", "grid", "drawer", "launcher", "appearance" -> Icons.Filled.Apps
  "smart" -> Icons.Filled.FolderSpecial
  "folder", "folders" -> Icons.Filled.Folder
  "network", "language" -> Icons.Filled.Language
  "remote" -> Icons.Filled.Cloud
  "new", "bell" -> Icons.Filled.Notifications
  "recent", "clock" -> Icons.Filled.AccessTime
  "archive", "zips" -> Icons.Filled.FolderZip
  "tags" -> Icons.Filled.Sell
  "trash", "delete" -> Icons.Filled.Delete
  "details" -> Icons.Filled.Info
  "settings", "preferences" -> Icons.Filled.Settings
  "edit" -> Icons.Filled.Edit
  "refresh" -> Icons.Filled.Refresh
  "search" -> Icons.Filled.Search
  "pin", "unpin" -> Icons.Filled.PushPin
  "preview" -> Icons.Filled.VisibilityOff
  "sdcard" -> Icons.Filled.SdStorage
  "usb" -> Icons.Filled.Usb
  "newtab", "create" -> Icons.Filled.Add
  "tabs" -> Icons.Filled.Tab
  "menu" -> Icons.Filled.Menu
  "share" -> Icons.Filled.Share
  "copy" -> Icons.Filled.ContentCopy
  "sort" -> Icons.AutoMirrored.Filled.Sort
  "back", "up" -> Icons.AutoMirrored.Filled.ArrowBack
  "forward" -> Icons.AutoMirrored.Filled.ArrowForward
  else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

@Composable
internal fun HorizonMark(name: String, modifier: Modifier, ink: Color = MaterialTheme.colorScheme.onSurface) {
  val glyph = when (name) {
    "album", "pictures", "image" -> R.drawable.switch31_album
    "controllers" -> R.drawable.switch31_controllers
    "new", "news", "bell" -> R.drawable.switch31_news
    "shop", "applications", "apps" -> R.drawable.switch31_shop
    "settings", "preferences" -> R.drawable.switch31_settings
    "online" -> R.drawable.switch31_online
    else -> null
  }
  if (glyph != null) {
    Image(painterResource(glyph), null, modifier, colorFilter = ColorFilter.tint(ink))
  } else {
    Icon(systemGlyph(name), null, modifier.padding(2.dp), tint = ink)
  }
}

@Composable
internal fun SwitchIcon(name: String, modifier: Modifier) {
  val color = when (name) {
    "album", "image", "pictures" -> Color(0xff3983f3)
    "new", "news", "video", "movies", "bell" -> Color(0xffe5534d)
    "applications", "apps", "shop" -> Color(0xffe69b18)
    "music", "audio", "disc" -> Color(0xffd45393)
    "drive", "downloads", "storage", "update" -> horizonAccent(AquaNight)
    else -> MaterialTheme.colorScheme.onSurface
  }
  HorizonMark(name, modifier, color)
}

@Composable
internal fun Ps4Icon(name: String, modifier: Modifier) {
  val glyph = when (name) {
    "drive", "library", "documents" -> R.drawable.ps431_library
    "disc", "sdcard" -> R.drawable.ps431_disc
    "image", "pictures", "camera" -> R.drawable.ps431_gallery
    "movies", "video", "computer" -> R.drawable.ps431_screen
    "music", "audio", "usb" -> R.drawable.ps431_music
    "network", "remote", "language" -> R.drawable.ps431_web
    "applications", "apps", "grid", "drawer", "launcher" -> R.drawable.ps431_network
    "new", "appearance" -> R.drawable.ps431_new
    "details", "bell" -> R.drawable.ps431_message
    "settings", "preferences" -> R.drawable.ps431_settings
    "friends" -> R.drawable.ps431_friends
    "calendar" -> R.drawable.ps431_calendar
    "chat" -> R.drawable.ps431_chat
    "headset" -> R.drawable.ps431_headset
    "trophy" -> R.drawable.ps431_trophy
    "power" -> R.drawable.ps431_power
    else -> null
  }
  if (glyph == null) Icon(systemGlyph(name), null, modifier, tint = Color.White)
  else Image(painterResource(glyph), null, modifier)
}

@Composable
internal fun Ps4Backdrop(modifier: Modifier) {
  val movement = if (LocalMotion.current) {
    val wave = rememberInfiniteTransition(label = "flow")
    wave.animateFloat(0f, (PI * 2).toFloat(), infiniteRepeatable(tween(22000, easing = LinearEasing)), label = "wave")
  } else null
  Spacer(modifier.background(orbitBlue).drawWithCache {
    val w = size.width
    val h = size.height
    val base = Brush.linearGradient(listOf(Color(0xff1071c9), Color(0xff003998), Color(0xff00278b)),
      Offset(0f, -h * .1f), Offset(w * .47f, h))
    val glow = Brush.radialGradient(listOf(Color(0xff188ed6), Color.Transparent),
      Offset(-w * .13f, h * .11f), (w * .87f).coerceAtLeast(1f))
    val cyan = Color(0xff7ee8ff)
    val shine = Brush.linearGradient(0f to Color.Transparent, .31f to cyan.copy(.23f), .57f to cyan.copy(.075f),
      .8f to Color.White.copy(.21f), 1f to Color.Transparent, start = Offset(0f, h), end = Offset(w, 0f))
    val side = Brush.verticalGradient(listOf(Color.White.copy(.19f), cyan.copy(.04f), Color.Transparent))
    val path = Path()
    val edge = Stroke(.67.dp.toPx())
    onDrawBehind {
      drawRect(base)
      drawRect(glow)
      val t = movement?.value ?: 0f
      for (i in 0..3) {
        val x = sin(t + i * .72f)
        val y = sin(t + i * 1.45f + 1.1f)
        val middle = .51f + x * .084f
        val top = -.04f + .074f * y
        val foot = .08f + .09f * x
        path.reset()
        path.moveTo(w * foot, h * 1.08f)
        path.cubicTo(w * middle, h * (.98f + .07f * y), w * (.12f + i * .016f),
          h * (.08f + i * .043f + y * .026f), w * 1.12f, h * top)
        path.cubicTo(w * (.19f + i * .014f), h * (.14f + i * .043f + x * .06f),
          w * (middle + .08f), h * (.95f - y * .04f), w * foot, h * 1.08f)
        path.close()
        drawPath(path, if (i % 2 == 0) shine else side, alpha = if (i == 0) .94f else .51f)
        drawPath(path, cyan.copy(if (i == 0) .13f else .055f), style = edge)
      }
    }
  })
}
