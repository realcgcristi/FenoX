package com.local.filemanager.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.Signal

private fun outline(icon: ImageVector) = when (icon.name) {
  "AutoMirrored.Rounded.ArrowBack" -> Icons.AutoMirrored.Outlined.ArrowBack
  "AutoMirrored.Rounded.ArrowForward" -> Icons.AutoMirrored.Outlined.ArrowForward
  "AutoMirrored.Rounded.Sort" -> Icons.AutoMirrored.Outlined.Sort
  "AutoMirrored.Rounded.InsertDriveFile" -> Icons.AutoMirrored.Outlined.InsertDriveFile
  "AutoMirrored.Rounded.TextSnippet" -> Icons.AutoMirrored.Outlined.TextSnippet
  "Rounded.Search" -> Icons.Outlined.Search
  "Rounded.Home" -> Icons.Outlined.Home
  "Rounded.GridView" -> Icons.Outlined.GridView
  "Rounded.Tab" -> Icons.Outlined.Tab
  "Rounded.CreateNewFolder" -> Icons.Outlined.CreateNewFolder
  "Rounded.History" -> Icons.Outlined.History
  "Rounded.VerticalSplit" -> Icons.Outlined.VerticalSplit
  "Rounded.NoteAdd" -> Icons.Outlined.NoteAdd
  "Rounded.FolderOpen" -> Icons.Outlined.FolderOpen
  "Rounded.Settings" -> Icons.Outlined.Settings
  "Rounded.BrightnessAuto" -> Icons.Outlined.BrightnessAuto
  "Rounded.LightMode" -> Icons.Outlined.LightMode
  "Rounded.DarkMode" -> Icons.Outlined.DarkMode
  "Rounded.Category" -> Icons.Outlined.Category
  "Rounded.Grain" -> Icons.Rounded.Apps
  "Rounded.DocumentScanner" -> Icons.Outlined.DocumentScanner
  "Rounded.Tune" -> Icons.Outlined.Tune
  "Rounded.Keyboard" -> Icons.Outlined.Keyboard
  "Rounded.Language" -> Icons.Outlined.Language
  "Rounded.Info" -> Icons.Outlined.Info
  "Rounded.NewReleases" -> Icons.Outlined.NewReleases
  "Rounded.Lock" -> Icons.Outlined.Lock
  "Rounded.LockOpen" -> Icons.Outlined.LockOpen
  "Rounded.Bookmarks" -> Icons.Outlined.Bookmarks
  "Rounded.Edit" -> Icons.Outlined.Edit
  "Rounded.Share" -> Icons.Outlined.Share
  "Rounded.Delete" -> Icons.Outlined.Delete
  "Rounded.DriveFileMove" -> Icons.Outlined.DriveFileMove
  "Rounded.Download" -> Icons.Outlined.Download
  "Rounded.FolderZip" -> Icons.Outlined.FolderZip
  "Rounded.Image" -> Icons.Outlined.Image
  "Rounded.AudioFile" -> Icons.Outlined.AudioFile
  "Rounded.VideoFile" -> Icons.Outlined.VideoFile
  "Rounded.Description" -> Icons.Outlined.Description
  "Rounded.PhotoLibrary" -> Icons.Outlined.PhotoLibrary
  "Rounded.VideoLibrary" -> Icons.Outlined.VideoLibrary
  "Rounded.LibraryMusic" -> Icons.Outlined.LibraryMusic
  "Rounded.Lyrics" -> Icons.Outlined.Lyrics
  else -> icon
}

@Composable
internal fun Icon(
  imageVector: ImageVector,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  tint: Color = LocalContentColor.current,
) {
  if (LocalXmb.current) {
    val art = when (imageVector.name.substringAfterLast('.')) {
      "PlayArrow" -> R.drawable.xmb_mp_play
      "Pause" -> R.drawable.xmb_mp_pause
      "SkipPrevious" -> R.drawable.xmb_mp_prev
      "SkipNext" -> R.drawable.xmb_mp_next
      "Shuffle" -> R.drawable.xmb_mp_shuffle
      "Repeat" -> R.drawable.xmb_mp_repeat
      "RepeatOne" -> R.drawable.xmb_mp_repeat1
      "VolumeUp" -> R.drawable.xmb_mp_volume
      "Search" -> R.drawable.xmb_inet_search
      "Refresh" -> R.drawable.xmb_update
      "Settings" -> R.drawable.xmb_setting
      "ArrowBack" -> R.drawable.xmb_glyph_circle
      "MoreVert", "MoreHoriz" -> R.drawable.xmb_glyph_triangle
      "Delete" -> R.drawable.xmb_mp_delete
      "Folder", "FolderOpen" -> R.drawable.xmb_folder
      "CreateNewFolder" -> R.drawable.xmb_item_tex_ps3game_folder
      "FolderZip" -> R.drawable.xmb_savedata
      "Info" -> R.drawable.xmb_tex_info
      "LibraryMusic", "MusicNote" -> R.drawable.xmb_music
      "PhotoLibrary" -> R.drawable.xmb_photo
      "Movie", "VideoLibrary" -> R.drawable.xmb_video
      "Storage", "Usb" -> R.drawable.xmb_storage
      else -> null
    }
    if (art != null) {
      Image(painterResource(art), contentDescription, modifier.size(25.dp), alpha = tint.alpha)
      return
    }
  }
  if (LocalAero.current) {
    val asset = aero(imageVector.name)
    if (asset != null) {
      Image(painterResource(asset), contentDescription, modifier.size(24.dp), alpha = tint.alpha)
      return
    }
  }
  if (com.local.filemanager.ui.theme.LocalMetro.current) {
    MaterialIcon(metro(imageVector.name) ?: outline(imageVector), contentDescription, modifier, tint)
    return
  }
  if (!LocalDots.current) {
    MaterialIcon(imageVector, contentDescription, modifier, tint)
    return
  }
  val accent = when (imageVector.name) {
    "Rounded.Grain" -> modifier.drawWithContent {
      drawContent()
      drawCircle(Signal, radius = size.minDimension / 12f, alpha = tint.alpha)
    }
    else -> modifier
  }
  MaterialIcon(outline(imageVector), contentDescription, accent, tint)
}
