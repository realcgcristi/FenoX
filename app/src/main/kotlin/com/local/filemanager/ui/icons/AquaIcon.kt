package com.local.filemanager.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R

@Composable
internal fun AquaIcon(name: String, modifier: Modifier) {
  val console = com.local.filemanager.ui.theme.LocalConsole.current
  if (console != null) {
    ConsoleIcon(console, name, modifier)
    return
  }
  AppleIcon(name, modifier)
}

@Composable
internal fun AppleIcon(name: String, modifier: Modifier) {
  val art = when (name) {
    "drive" -> R.drawable.aqua_drive
    "storage" -> R.drawable.aqua_storage
    "trash" -> R.drawable.aqua_trash
    "settings" -> R.drawable.aqua_settings
    "search" -> R.drawable.aqua_search
    "network" -> R.drawable.aqua_network
    "remote" -> R.drawable.aqua_remote
    "recent" -> R.drawable.aqua_recent
    "image" -> R.drawable.aqua_image
    "text" -> R.drawable.aqua_text
    "apps" -> R.drawable.aqua_apps
    "pdf" -> R.drawable.aqua_pdf
    "archive" -> R.drawable.aqua_archive
    "audio" -> R.drawable.aqua_audio
    "video" -> R.drawable.aqua_video
    "smart" -> R.drawable.aqua_smart
    "tags" -> R.drawable.aqua_tags
    "language" -> R.drawable.aqua_language
    "update" -> R.drawable.aqua_update
    "appearance" -> R.drawable.aqua_appearance
    "preferences" -> R.drawable.aqua_preferences
    "details" -> R.drawable.aqua_details
    "disc" -> R.drawable.aqua_music
    else -> null
  }
  if (art != null) {
    Image(painterResource(art), null, modifier)
    return
  }
  val badge = when (name) {
    "downloads" -> Icons.Rounded.ArrowDownward
    "documents" -> Icons.Rounded.Description
    "pictures" -> Icons.Rounded.Landscape
    "movies" -> Icons.Rounded.Theaters
    "music" -> Icons.Rounded.MusicNote
    "applications" -> Icons.Rounded.Handyman
    "new" -> Icons.Rounded.Schedule
    "camera" -> Icons.Rounded.PhotoCamera
    "zips" -> Icons.Rounded.FolderZip
    "bell" -> Icons.Rounded.Notifications
    else -> null
  }
  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.matchParentSize().aspectRatio(1f)) {
      scale(size.width / 100f, size.height / 100f, Offset.Zero) {
        val back = Path().apply {
          moveTo(5f, 19f)
          quadraticTo(5f, 14f, 10f, 14f)
          lineTo(36f, 14f)
          cubicTo(41f, 14f, 42f, 20f, 47f, 20f)
          lineTo(90f, 20f)
          quadraticTo(95f, 20f, 95f, 25f)
          lineTo(93f, 83f)
          lineTo(7f, 83f)
          close()
        }
        drawRoundRect(Color.Black.copy(.14f), Offset(5f, 77f), Size(90f, 12f), CornerRadius(5f))
        drawPath(back, Brush.verticalGradient(listOf(Color(0xFF92C9EB), Color(0xFF4689B6)), 14f, 36f))
        drawPath(back, Color(0xFF4989B1), style = Stroke(1.1f))
        drawRoundRect(Color(0xFFD8F4FF), Offset(9f, 24f), Size(82f, 27f), CornerRadius(2f))
        val cover = Path().apply {
          moveTo(4f, 33f)
          quadraticTo(4f, 28f, 9f, 28f)
          lineTo(91f, 28f)
          quadraticTo(96f, 28f, 96f, 33f)
          lineTo(94f, 81f)
          quadraticTo(94f, 86f, 89f, 86f)
          lineTo(11f, 86f)
          quadraticTo(6f, 86f, 6f, 81f)
          close()
        }
        drawPath(cover, Brush.verticalGradient(0f to Color(0xFFD3F4FF), .06f to Color(0xFFA3D8F3),
          .53f to Color(0xFF8CC7E9), 1f to Color(0xFF70AEDE), startY = 28f, endY = 86f))
        drawPath(cover, Color(0xFF5795BB), style = Stroke(1.15f))
        drawLine(Color.White.copy(.65f), Offset(9f, 29.5f), Offset(91f, 29.5f), 1.3f)
        for (i in 0..24) drawLine(Color.White.copy(.09f), Offset(7f, 34f + i*2), Offset(93f, 34f + i*2), .75f)
      }
    }
    if (badge != null) {
      val icon = Modifier.fillMaxSize(.42f)
      Icon(badge, null, icon.graphicsLayer { translationY = size.height * .20f }, tint = Color.White.copy(.48f))
      Icon(badge, null, icon.graphicsLayer { translationY = size.height * .16f }, tint = Color(0xC93D7CAB))
    }
  }
}
