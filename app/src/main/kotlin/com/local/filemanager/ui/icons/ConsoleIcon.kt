package com.local.filemanager.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Style

private fun vita(name: String) = when (name) {
  "drive", "storage", "details" -> R.drawable.vita27_cm
  "settings", "preferences" -> R.drawable.vita27_setting
  "appearance" -> R.drawable.vita27_changebg
  "network", "language", "search" -> R.drawable.vita27_browser
  "remote" -> R.drawable.vita27_ps4link
  "audio", "disc", "music" -> R.drawable.vita27_music
  "camera", "pictures", "image" -> R.drawable.vita27_photo
  "video", "movies" -> R.drawable.vita27_video
  "apps", "applications" -> R.drawable.vita27_store
  "downloads", "update" -> R.drawable.vita27_mail
  "recent", "bell" -> R.drawable.vita27_calendar
  "text", "documents" -> R.drawable.vita27_messages
  "tags" -> R.drawable.vita27_friend
  "folder", "smart" -> R.drawable.vita27_c_folder
  "archive", "zips" -> R.drawable.vita27_c_content_manager
  else -> null
}

private fun ds(name: String) = when (name) {
  "drive", "folder", "smart", "archive", "zips" -> R.drawable.ds27_folder_close
  "storage", "recent" -> R.drawable.ds27_activity
  "settings", "preferences", "appearance" -> R.drawable.ds27_settings
  "network", "remote", "language", "search" -> R.drawable.ds27_online
  "camera", "pictures", "image" -> R.drawable.ds27_camera
  "apps", "applications" -> R.drawable.ds27_eshop
  "downloads", "update" -> R.drawable.ds27_downloadplay
  "text", "documents", "pdf" -> R.drawable.ds27_gamenotes
  "tags" -> R.drawable.ds27_friends
  "details" -> R.drawable.ds27_health
  "bell" -> R.drawable.ds27_notes
  else -> null
}

private fun wii(name: String) = when (name) {
  "folder", "smart" -> R.drawable.wii27_channel_manager
  "drive", "storage", "downloads", "archive" -> R.drawable.wii27_sd
  "settings", "preferences" -> R.drawable.wii27_button
  "network", "remote", "language" -> R.drawable.wii27_news_map_colour
  "audio", "disc", "music", "video", "movies" -> R.drawable.wii27_disc_disc
  "camera", "pictures", "image" -> R.drawable.wii27_photo_fore
  "bell", "recent" -> R.drawable.wii27_mail
  "apps", "applications", "update" -> R.drawable.wii27_channels_shop_bags
  else -> null
}

internal fun nextArt(name: String): Int = when (name) {
  "home" -> R.drawable.next_home
  "computer", "appearance" -> R.drawable.next_computer
  "drive", "volume" -> R.drawable.next_drive
  "storage", "analysis" -> R.drawable.next_storage
  "network" -> R.drawable.next_network
  "remote", "language" -> R.drawable.next_remote
  "audio", "disc", "music" -> R.drawable.next_music
  "video", "movies" -> R.drawable.next_movies
  "downloads", "update" -> R.drawable.next_downloads
  "settings", "preferences" -> R.drawable.next_preferences
  "details" -> R.drawable.next_details
  "camera", "pictures", "image", "scan" -> R.drawable.next_pictures
  "shelf", "archive", "zips" -> R.drawable.next_shelf
  "new", "latest", "bell" -> R.drawable.next_new
  "trash" -> R.drawable.next_trash
  "search", "smart" -> R.drawable.next_search
  "apps", "applications" -> R.drawable.next_apps
  "recent", "history" -> R.drawable.next_recent
  "tag", "tags" -> R.drawable.next_tags
  "edit" -> R.drawable.next_edit
  "folder" -> R.drawable.next_folder
  else -> R.drawable.next_text
}

@Composable
internal fun ConsoleIcon(style: Style, name: String, modifier: Modifier) {
  if (style.custom) return StudioIcon(style, name, modifier)
  if (style == Style.Beos) return BeIcon(name, modifier)
  if (style == Style.Mobile65) return Mobile65Icon(name, modifier)
  if (style == Style.S60) return S60Icon(name, modifier)
  if (style == Style.Newton) return NewtonIcon(name, modifier)
  if (style == Style.Next) return Image(painterResource(nextArt(name)), null, modifier)
  if (style == Style.Sense) return com.local.filemanager.ui.home.SenseIcon(name, modifier)
  if (style == Style.Holo) return com.local.filemanager.ui.home.HoloIcon(name, modifier)
  if (style == Style.Win11) return com.local.filemanager.ui.home.Win11Icon(name, modifier)
  if (style == Style.Win98) return com.local.filemanager.ui.home.Win98Icon(name, modifier)
  if (style == Style.Switch) return com.local.filemanager.ui.home.SwitchIcon(name, modifier)
  if (style == Style.Ps4) return com.local.filemanager.ui.home.Ps4Icon(name, modifier)
  if (style == Style.Ipod) return com.local.filemanager.ui.home.IpodIcon(name, modifier)
  if (style == Style.Unity) return com.local.filemanager.ui.home.UnityIcon(name, modifier)
  if (style == Style.Platinum) return com.local.filemanager.ui.home.PlatinumIcon(name, modifier)
  if (style == Style.Ios6) return IosIcon(name, modifier)
  if (style == Style.Ps2) when (name) {
    "drive", "storage", "folder" -> return com.local.filemanager.ui.home.Ps2Card(modifier)
    "disc", "audio", "video", "music", "movies" -> return com.local.filemanager.ui.home.Ps2Disc(modifier)
    "settings", "preferences", "recent" -> return com.local.filemanager.ui.home.Ps2Clock(modifier)
  }
  val image = when (style) {
    Style.Vita -> vita(name)
    Style.ThreeDS -> ds(name)
    Style.Wii -> wii(name)
    Style.TouchWiz -> com.local.filemanager.ui.home.touchArt(name)
    Style.Winamp -> com.local.filemanager.ui.home.winampArt(name)
    Style.Xbox -> com.local.filemanager.ui.home.xboxArt(name)
    Style.Holo -> com.local.filemanager.ui.home.holoArt(name)
    Style.Win11 -> com.local.filemanager.ui.home.win11Art(name)
    Style.Platinum -> com.local.filemanager.ui.home.platinumArt(name)
    Style.Walkman -> com.local.filemanager.ui.home.walkmanArt(name)
    Style.Luna -> com.local.filemanager.ui.home.lunaArt(name)
    Style.Palm -> com.local.filemanager.ui.home.palmArt(name)
    Style.Blades -> com.local.filemanager.ui.home.bladeArt(name)
    else -> null
  }
  val area = modifier.padding(3.dp)
  when {
    image == R.drawable.holo30_ic_doc_compressed -> com.local.filemanager.ui.home.MobileBadge(image, area)
    image != null && style == Style.Blades -> Box(area) {
      val painter = painterResource(image)
      Image(painter, null, Modifier.matchParentSize().offset(.6.dp, .9.dp), colorFilter = ColorFilter.tint(Color.Black.copy(.7f)))
      Image(painter, null, Modifier.matchParentSize(), colorFilter = com.local.filemanager.ui.home.silverInk)
    }
    image == R.drawable.vita27_c_folder || image == R.drawable.vita27_changebg ->
      Image(painterResource(image), null, area, colorFilter = ColorFilter.tint(Color(0xffc7e9ff)))
    image != null -> Image(painterResource(image), null, area)
    style == Style.ThreeDS && name in listOf("audio", "disc", "music") -> {
      val sprite = ImageBitmap.imageResource(R.drawable.ds27_sound)
      Image(BitmapPainter(sprite, IntOffset(6, 6), IntSize(48, 48), FilterQuality.None), null, area)
    }
    else -> {
      val glyph = when (name) {
        "drive", "storage" -> Icons.Rounded.Storage
        "network", "language" -> Icons.Rounded.Language
        "downloads", "update" -> Icons.Rounded.Download
        "recent" -> Icons.Rounded.Schedule
        "settings", "preferences" -> Icons.Rounded.Settings
        "image", "pictures" -> Icons.Rounded.PhotoCamera
        "music", "audio", "disc" -> Icons.Rounded.MusicNote
        "remote" -> Icons.Rounded.Computer
        "apps", "applications" -> Icons.Rounded.Apps
        "new" -> Icons.Rounded.NewReleases
        "bell" -> Icons.Rounded.Notifications
        "search" -> Icons.Rounded.Search
        "trash" -> Icons.Rounded.Delete
        "appearance" -> Icons.Rounded.Palette
        "text", "documents" -> Icons.Rounded.Description
        "pdf" -> Icons.Rounded.PictureAsPdf
        "details" -> Icons.Rounded.Info
        "video", "movies" -> Icons.Rounded.Movie
        "tags" -> Icons.Rounded.Sell
        "folder", "smart", "zips" -> Icons.Rounded.Folder
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
      }
      Icon(glyph, null, area, tint = if (style == Style.Sense) Color(0xffe6e6e6) else MaterialTheme.colorScheme.primary)
    }
  }
}
