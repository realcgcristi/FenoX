package com.local.filemanager.ui.icons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style

@Composable
internal fun ConsoleIcon(style: Style, name: String, modifier: Modifier) {
  val glyph = when (name) {
    "storage" -> Icons.Rounded.PieChart
    "drive" -> Icons.Rounded.Storage
    "search" -> Icons.Rounded.Search
    "trash" -> Icons.Rounded.Delete
    "recent" -> Icons.Rounded.History
    "settings", "preferences" -> Icons.Rounded.Settings
    "appearance" -> Icons.Rounded.Palette
    "language" -> Icons.Rounded.Language
    "update" -> Icons.Rounded.SystemUpdate
    "apps", "applications" -> Icons.Rounded.Apps
    "archive", "zips" -> Icons.Rounded.FolderZip
    "documents", "text" -> Icons.Rounded.Description
    "pdf" -> Icons.Rounded.PictureAsPdf
    "details" -> Icons.Rounded.Info
    "audio", "disc", "music" -> Icons.Rounded.MusicNote
    "camera" -> Icons.Rounded.PhotoCamera
    "image", "pictures" -> Icons.Rounded.Photo
    "video", "movies" -> Icons.Rounded.Movie
    "network" -> Icons.Rounded.Cloud
    "remote" -> Icons.Rounded.Lan
    "tags" -> Icons.Rounded.Sell
    "smart" -> Icons.Rounded.FilterAlt
    "downloads" -> Icons.Rounded.Download
    "folder" -> Icons.Rounded.Folder
    "bell" -> Icons.Rounded.Notifications
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
  }
  val tone = Color(when (name) {
    "audio", "disc", "music", "appearance" -> 0xFFE95282
    "settings", "preferences", "trash", "drive" -> 0xFF586D84
    "image", "pictures", "camera", "recent" -> 0xFFCF6A17
    "video", "movies", "remote" -> 0xFF795CBA
    "pdf", "update" -> 0xFFC52C2A
    "archive", "zips", "folder" -> if (style == Style.Wii) 0xFF008DC6 else 0xFFDE9617
    "smart", "downloads", "apps", "storage" -> 0xFF199869
    else -> 0xFF1189CB
  })
  val vita = style == Style.Vita
  val shape = if (vita) CircleShape else RoundedCornerShape(if (style == Style.ThreeDS) 24 else 32)
  val fill = if (vita) Brush.verticalGradient(0f to lerp(tone, Color.White, .35f), .48f to tone,
    1f to lerp(tone, Color.Black, .35f)) else Brush.verticalGradient(listOf(Color.White, Color(0xFFE8F2F9), Color.White))
  Box(modifier.padding(2.dp).shadow(1.5.dp, shape).background(fill).border(.75.dp,
    if (vita) Color.White.copy(.66f) else Color(0xFFB6CBD4), shape), contentAlignment = Alignment.Center) {
    Icon(glyph, null, Modifier.fillMaxSize(if (vita) .67f else .74f), tint = if (vita) Color.White else tone)
    if (vita) Spacer(Modifier.align(Alignment.TopCenter).fillMaxWidth(.77f).fillMaxHeight(.38f)
      .background(Brush.verticalGradient(listOf(Color.White.copy(.66f), Color.White.copy(.02f))), CircleShape))
  }
}
