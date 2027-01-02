package com.local.filemanager.ui.icons

import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style

private fun glyph(name: String, line: Boolean) = when (name) {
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
