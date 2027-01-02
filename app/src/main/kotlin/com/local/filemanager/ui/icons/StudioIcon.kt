package com.local.filemanager.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon as Glyph
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.*
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style

internal fun glyph(name: String, line: Boolean) = when (name) {
  "home" -> if (line) Icons.Outlined.Home else Icons.Rounded.Home
  "drive", "volume", "computer" -> Icons.Outlined.Storage
  "storage", "analysis" -> Icons.Outlined.DataUsage
  "downloads", "update" -> Icons.Outlined.FileDownload
  "camera", "scan" -> Icons.Outlined.DocumentScanner
  "image", "pictures" -> if (line) Icons.Outlined.Image else Icons.Rounded.PhotoLibrary
  "audio", "disc", "music" -> Icons.Rounded.MusicNote
  "video", "movies" -> if (line) Icons.Outlined.Movie else Icons.Rounded.Videocam
  "apps", "applications" -> Icons.Rounded.Apps
  "text", "documents", "pdf" -> if (line) Icons.Outlined.Description else Icons.Rounded.Description
  "archive", "shelf", "zips" -> Icons.Outlined.Inventory2
  "folder" -> if (line) Icons.Outlined.Folder else Icons.Rounded.Folder
  "smart" -> Icons.Outlined.FolderSpecial
  "language", "network" -> Icons.Outlined.Public
  "remote" -> Icons.Outlined.Dns
  "recent", "history", "later" -> Icons.Outlined.Schedule
  "new", "latest", "inbox" -> Icons.Outlined.MoveToInbox
  "bell" -> Icons.Outlined.Notifications
  "bookmark" -> Icons.Outlined.StarOutline
  "pins", "pin", "unpin" -> Icons.Outlined.PushPin
  "tag", "tags" -> Icons.Outlined.Sell
  "edit" -> Icons.Outlined.Edit
  "trash" -> Icons.Outlined.Delete
  "tabs" -> Icons.Outlined.Tab
  "appearance" -> Icons.Outlined.Palette
  "tools", "commands" -> Icons.Outlined.Terminal
  "settings", "preferences" -> if (line) Icons.Outlined.Settings else Icons.Rounded.Settings
  "search" -> Icons.Outlined.Search
  "refresh" -> Icons.Outlined.Refresh
  "customize" -> Icons.Outlined.Tune
  "details", "info" -> Icons.Outlined.Info
  else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

internal fun swatch(name: String) = Color(when (name) {
  "audio", "disc", "music", "pins", "pin" -> 0xffff8740
  "camera", "scan", "apps", "applications", "refresh" -> 0xff09b47b
  "image", "pictures", "later", "bookmarks" -> 0xffae59dd
  "video", "movies", "trash", "pdf" -> 0xffed5263
  "downloads", "network", "remote", "search" -> 0xff00a2c2
  "settings", "preferences", "tools", "edit" -> 0xff72839d
  "folder", "smart", "archive", "bookmark" -> 0xffec9e13
  else -> 0xff4285ed
})

@Composable
internal fun StudioIcon(style: Style, name: String, modifier: Modifier) {
  val tone = swatch(name)
  if (style.collection) return EpochIcon(style, name, tone, modifier)
  val color = when (style) {
    Style.Tape -> Color(0xff303233)
    Style.Vim -> lerp(tone, Color.White, .42f)
    Style.Garmin -> lerp(tone, Color.Black, .26f)
    else -> Color.White
  }
  val area = when (style) {
    Style.Inbox -> modifier.background(tone, CircleShape)
    Style.Gear -> modifier.background(Brush.verticalGradient(listOf(lerp(tone, Color.White, .11f), tone,
      lerp(tone, Color.Black, .19f))), CircleShape)
    Style.Tape -> modifier.background(Color(0xffd7d6d1), RoundedCornerShape(6.dp))
    else -> modifier
  }
  Box(area, contentAlignment = Alignment.Center) {
    val line = style == Style.Silica || style == Style.Vim
    val scale = when (style) {
      Style.Inbox, Style.Gear -> .59f
      Style.Tape -> .72f
      else -> .91f
    }
    Glyph(glyph(name, line), null, Modifier.fillMaxSize(scale), tint = color)
  }
}

@Composable
private fun EpochIcon(style: Style, name: String, tone: Color, modifier: Modifier) {
  val disk = name in listOf("drive", "storage", "volume")
  val folder = name in listOf("folder", "downloads", "folders")
  val color = when (style) {
    Style.Pebble, Style.Risc -> Color.Black
    Style.Courier -> lerp(tone, Color(0xff352316), .53f)
    Style.Fsn -> Color(0xff143f53)
    Style.Kin -> Color(0xffc7fa51)
    else -> Color.White
  }
  val area = when (style) {
    Style.Arena -> {
      val gloss = RoundedCornerShape(15)
      modifier.shadow(2.dp, gloss).background(Brush.verticalGradient(
        0f to lerp(tone, Color.White, .67f), .46f to lerp(tone, Color.White, .21f),
        .49f to tone, .8f to lerp(tone, Color.Black, .35f), 1f to lerp(tone, Color.Black, .18f)
      ), gloss).border(1.dp, Color.White.copy(.65f), gloss)
    }
    Style.Courier -> modifier.rotate(if (disk || folder) -3f else 2f)
    else -> modifier
  }
  Box(area, contentAlignment = Alignment.Center) {
    when {
      style == Style.Risc -> Canvas(Modifier.fillMaxSize()) {
        val n = size.minDimension / 24f
        fun part(tint: Long, x: Int, y: Int, w: Int, h: Int) = drawRect(Color(tint), Offset(n * x, n * y), Size(n * w, n * h))
        when {
          disk -> {
            part(0xff000000, 1, 5, 22, 14)
            part(0xfff0ebc1, 2, 6, 20, 12)
            part(0xffffffff, 2, 6, 19, 1)
            part(0xff9f9e71, 2, 16, 20, 2)
            for (i in 0..4) part(0xff676743, 4 + 2 * i, 8, 1, 4)
            part(0xff2a2a27, 4, 13, 16, 1)
            part(0xffec1717, 17, 8, 3, 3)
          }
          folder -> {
            part(0xff000000, 2, 4, 10, 4)
            part(0xff000000, 1, 7, 22, 13)
            part(0xffd6970c, 3, 5, 8, 2)
            part(0xfff5ba10, 2, 8, 20, 11)
            part(0xffffec73, 2, 9, 18, 8)
            part(0xffffffff, 2, 9, 18, 1)
            part(0xffffffff, 2, 9, 1, 8)
            part(0xffdc6700, 3, 18, 18, 1)
          }
          name == "settings" -> {
            part(0xff000000, 3, 4, 18, 13)
            part(0xffbbbbbb, 4, 5, 16, 11)
            part(0xffffffff, 6, 6, 12, 9)
            part(0xff000000, 5, 18, 14, 2)
            part(0xff777777, 7, 17, 10, 2)
            for (i in 0..2) part(listOf(0xff1144cc, 0xff118533, 0xffffcc00)[i], 6 + 4 * i, 6, 4, 9)
          }
          else -> {
            part(0xff000000, 4, 1, 16, 22)
            part(0xffffffff, 5, 2, 14, 20)
            part(0xffacacac, 5, 21, 14, 1)
            part(0xffacacac, 18, 2, 1, 20)
          }
        }
      }
      style == Style.Fsn && (disk || folder) -> Canvas(Modifier.fillMaxSize()) {
        fun block(x: Float, y: Float, w: Float, h: Float, paint: Color) {
          val m = size.minDimension / 48f
          drawRect(paint, Offset(x*m,y*m), Size(w*m,h*m))
          drawPath(Path().apply {
            moveTo((x+w)*m, y*m); relativeLineTo(4*m, -4*m); relativeLineTo(0f,h*m)
            relativeLineTo(-4*m,4*m); close()
          }, lerp(paint, Color.Black, .4f))
          drawPath(Path().apply {
            moveTo(x*m, y*m); relativeLineTo(4*m, -4*m); relativeLineTo(w*m,0f)
            relativeLineTo(-4*m,4*m); close()
          }, lerp(paint, Color.White, .38f))
        }
        block(2f,32f,39f,10f,Color(0xfff4ffff))
        block(5f,19f,9f,13f,Color(0xffaf2432))
        block(16f,10f,9f,22f,Color(0xff1a8061))
        block(27f,15f,9f,17f,Color(0xff0071b9))
      }
      style == Style.Pebble -> Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black, Offset(size.width * .08f, size.height * .08f), size * .84f)
        drawRect(Color.White, Offset(size.width * .14f, size.height * .14f), size * .72f)
      }
    }
    if ((style == Style.Risc && (disk || folder || name == "settings")) ||
      (style == Style.Fsn && (disk || folder))) return@Box
    val scale = when (style) {
      Style.Risc, Style.Pebble -> .55f
      Style.Arena -> .73f
      else -> .91f
    }
    if (style == Style.Timescape || style == Style.Arena) {
      Glyph(glyph(name, style == Style.Timescape), null, Modifier.fillMaxSize(scale).offset(y = 1.dp),
        tint = Color.Black.copy(.55f))
    }
    Glyph(glyph(name, style == Style.Courier || style == Style.Timescape), null, Modifier.fillMaxSize(scale),
      tint = if (style == Style.Risc) lerp(tone, color, .36f) else color)
  }
}
