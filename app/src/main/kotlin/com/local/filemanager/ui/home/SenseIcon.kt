package com.local.filemanager.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun badge(name: String, vararg paths: String) =
  ImageVector.Builder("Manila.$name", 24.dp, 24.dp, 48f, 48f).apply {
    for (path in paths) addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.White))
  }.build()

internal object Manila {
  val home = badge("Home", "M1 22L22 4Q24 2 26 4L47 22L44 25L24 8L4 25Z",
    "M7 25L24 11L41 25V43Q41 46 38 46H28V33Q28 30 25 30H23Q20 30 20 33V46H10Q7 46 7 43Z")
  val folder = badge("Folder", "M3 16V9Q3 6 6 6H18L23 11H42Q45 11 45 14V16Z",
    "M3 18H45V39Q45 42 42 42H6Q3 42 3 39Z")
  val camera = badge("Camera", "M4 10H11V7H19V10H44Q47 10 47 13V38Q47 41 44 41H4Q1 41 1 38V13Q1 10 4 10Z" +
    "M6 14H12V37H6Z M30 15A11 11 0 1 0 30 37A11 11 0 1 0 30 15Z",
    "M30 17A9 9 0 1 0 30 35A9 9 0 1 0 30 17Z")
  val music = badge("Music", "M17 5Q17 2 20 2H44Q47 2 47 5V31C47 43 29 44 29 34C29 28 34 25 40 26V15H24V38" +
    "C24 49 2 50 2 40C2 34 8 31 17 32Z")
  val globe = badge("Globe", "M24 1A23 23 0 1 0 24 47A23 23 0 1 0 24 1Z M24 4A20 20 0 1 0 24 44A20 20 0 1 0 24 4Z",
    "M24 2A11 22 0 1 0 24 46A11 22 0 1 0 24 2Z M24 5A8 19 0 1 0 24 43A8 19 0 1 0 24 5Z",
    "M3 22.5H45V25.5H3Z M6 13H42V16H6Z M6 32H42V35H6Z")
}

internal fun senseArt(name: String): ImageVector = when (name) {
  "home" -> Manila.home
  "folder" -> Manila.folder
  "smart" -> Icons.Filled.FolderSpecial
  "camera", "pictures", "image" -> Manila.camera
  "music", "audio", "disc" -> Manila.music
  "network", "language" -> Manila.globe
  "drive", "sdcard" -> Icons.Filled.SdStorage
  "usb" -> Icons.Filled.Usb
  "storage" -> Icons.Filled.PieChart
  "remote" -> Icons.Filled.Computer
  "downloads", "update" -> Icons.Filled.Download
  "recent", "clock" -> Icons.Filled.Alarm
  "settings", "preferences" -> Icons.Filled.Settings
  "apps", "applications" -> Icons.Filled.Apps
  "new" -> Icons.Filled.CalendarToday
  "bell" -> Icons.Filled.Notifications
  "search" -> Icons.Filled.Search
  "trash", "delete" -> Icons.Filled.Delete
  "appearance" -> Icons.Filled.Palette
  "pdf" -> Icons.Filled.PictureAsPdf
  "details" -> Icons.Filled.Info
  "video", "movies" -> Icons.Filled.Movie
  "archive", "zips" -> Icons.Filled.FolderZip
  "tags" -> Icons.Filled.Sell
  else -> Icons.Filled.Description
}

@Composable
internal fun SenseIcon(name: String, modifier: Modifier) {
  Silver(senseArt(name), null, true, modifier.padding(3.dp))
}
