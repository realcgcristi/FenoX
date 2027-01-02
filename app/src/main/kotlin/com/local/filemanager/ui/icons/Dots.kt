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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.LocalConsole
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
  val style = LocalConsole.current
  if (style?.custom == true) {
    val glyph = if (style == Style.Silica || style == Style.Vim) outline(imageVector) else imageVector
    androidx.compose.material3.Icon(glyph, contentDescription, modifier, tint)
    return
  }
  if (style == Style.S60 || style == Style.Mobile65 || style == Style.Beos) {
    val art = when (imageVector.name.substringAfterLast('.')) {
      "AddToDrive", "Storage", "Usb", "SdCard", "Save" -> "drive"
      "DataUsage", "PieChart", "DonutSmall", "BarChart", "Analytics" -> "storage"
      "Apps", "Android", "Adb", "Extension" -> "apps"
      "AccessTime", "History", "Schedule", "RecentActors", "Update" -> "recent"
      "DriveFileMove" -> "tools"
      "Queue", "PendingActions" -> "list"
      "Tag", "Label", "LocalOffer", "Sell", "LabelImportant" -> "tags"
      "Bookmark", "BookmarkBorder", "Star", "StarBorder", "Favorite", "FavoriteBorder" -> "bookmark"
      "AccountTree", "FolderSpecial", "RuleFolder", "AutoAwesome" -> "smart"
      "Visibility", "Preview", "Pageview", "RemoveRedEye" -> "preview"
      "PictureAsPdf" -> "pdf"
      "VideoFile", "Videocam", "Movie", "VideoLibrary", "MovieFilter" -> "video"
      "AudioFile", "Audiotrack", "LibraryMusic", "MusicNote", "Headphones" -> "audio"
      "DocumentScanner", "CameraAlt", "PhotoCamera", "Scanner" -> "camera"
      "Image", "Photo", "PhotoLibrary", "Collections", "Wallpaper" -> "image"
      "Home", "HomeWork" -> "home"
      "FileDownload", "Download", "DownloadForOffline", "MoveToInbox", "Inbox" -> "downloads"
      "Settings", "Tune", "Build", "Handyman", "Construction" -> "settings"
      "Bolt", "MoreTime", "FlashOn", "ElectricBolt", "AutoFixHigh", "Terminal" -> "tools"
      "Palette", "ColorLens", "Brush", "Style" -> "appearance"
      "Description", "Article", "TextSnippet", "InsertDriveFile" -> "documents"
      "ContentCopy", "CopyAll", "FileCopy" -> "copy"
      "TextFields", "DriveFileRenameOutline", "Edit", "EditNote", "EditDocument" -> "edit"
      "CreateNewFolder", "NoteAdd", "PostAdd", "NewReleases", "FiberNew" -> "new"
      "Folder", "FolderOpen", "DriveFolderUpload", "FolderCopy", "FolderShared" -> "folder"
      "Compress", "FolderZip", "Archive", "Unarchive", "Inventory2" -> "archive"
      "Tab", "TabUnselected", "WebAsset", "ViewCarousel", "OpenInNew", "AddBox" -> "tabs"
      "ViewWeek", "ViewColumn", "ViewSidebar", "VerticalSplit", "Splitscreen" -> "panes"
      "Sort", "SortByAlpha", "FilterList", "SwapVert" -> "sort"
      "Wifi", "Cloud", "CloudQueue", "Language", "Public", "TravelExplore" -> "network"
      "Lan", "Router", "Dns", "Devices", "DesktopWindows" -> "remote"
      "GridView", "ViewModule", "Dashboard" -> "grid"
      "List", "FormatListBulleted", "ViewList" -> "list"
      "Undo", "Restore", "RestorePage" -> "undo"
      "Refresh", "Sync", "Cached", "RestartAlt" -> "refresh"
      "Search", "FindInPage", "ManageSearch", "ContentPasteSearch" -> "search"
      "PushPin" -> "pin"
      "Delete", "DeleteForever", "DeleteOutline", "DeleteSweep" -> "trash"
      "Info", "Help", "HelpOutline", "InfoOutline", "ContactSupport" -> "info"
      "SelectAll", "Checklist", "DoneAll" -> "select"
      else -> null
    }
    if (art != null) {
      val icon = modifier.size(25.dp).alpha(tint.alpha).then(if (contentDescription == null) Modifier
        else Modifier.semantics { this.contentDescription = contentDescription })
      when (style) {
        Style.Mobile65 -> Mobile65Icon(art, icon)
        Style.S60 -> S60Icon(art, icon)
        else -> BeIcon(art, icon)
      }
      return
    }
  }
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
