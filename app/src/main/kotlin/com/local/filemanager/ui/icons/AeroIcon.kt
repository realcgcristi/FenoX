package com.local.filemanager.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withTranslation
import com.local.filemanager.R

@DrawableRes
internal fun aero(name: String): Int? = when (name.substringAfterLast('.')) {
  "PhoneAndroid", "Storage" -> R.drawable.aero_drive
  "SdCard", "SdStorage" -> R.drawable.aero_sd
  "Computer", "DesktopWindows" -> R.drawable.aero_computer
  "Lan" -> R.drawable.aero_network
  "Cloud" -> R.drawable.aero_cloud
  "Home" -> R.drawable.aero_home
  "Folder" -> R.drawable.aero_folder
  "FolderOpen" -> R.drawable.aero_open
  "FolderSpecial" -> R.drawable.aero_favorite
  "Download" -> R.drawable.aero_download
  "FileDownload" -> R.drawable.aero_download_arrow
  "PhotoLibrary" -> R.drawable.aero_images
  "MusicNote", "LibraryMusic" -> R.drawable.aero_music
  "VideoLibrary" -> R.drawable.aero_videos
  "Description" -> R.drawable.aero_documents
  "NewReleases" -> R.drawable.aero_new
  "Android" -> R.drawable.aero_package
  "Apps" -> R.drawable.aero_apps
  "History", "AccessTime" -> R.drawable.aero_history
  "PieChart" -> R.drawable.aero_chart
  "Movie", "VideoFile" -> R.drawable.aero_movie
  "Image", "PhotoSizeSelectLarge" -> R.drawable.aero_picture
  "AudioFile" -> R.drawable.aero_audio
  "FolderZip", "Archive" -> R.drawable.aero_archive
  "Code" -> R.drawable.aero_code
  "InsertDriveFile" -> R.drawable.aero_file
  "Article" -> R.drawable.aero_document
  "DocumentScanner" -> R.drawable.aero_scan
  "TextSnippet" -> R.drawable.aero_text
  "Slideshow" -> R.drawable.aero_slides
  "TableChart" -> R.drawable.aero_table
  "CameraAlt" -> R.drawable.aero_camera
  "Notifications" -> R.drawable.aero_bell
  "NoteAdd" -> R.drawable.aero_new_file
  "CreateNewFolder" -> R.drawable.aero_new_folder
  "Add" -> R.drawable.aero_add
  "Remove" -> R.drawable.aero_zoomout
  "Search" -> R.drawable.aero_search
  "Refresh" -> R.drawable.aero_refresh
  "Settings" -> R.drawable.aero_settings
  "Tune" -> R.drawable.aero_tune
  "Language", "Translate" -> R.drawable.aero_globe
  "GridView" -> R.drawable.aero_grid
  "List" -> R.drawable.aero_list
  "SelectAll", "Checklist" -> R.drawable.aero_checklist
  "Keyboard" -> R.drawable.aero_keys
  "Tab", "TabUnselected" -> R.drawable.aero_tabs
  "VerticalSplit" -> R.drawable.aero_split
  "SwapVert", "Sort" -> R.drawable.aero_sort
  "Edit", "DriveFileRenameOutline" -> R.drawable.aero_edit
  "Share" -> R.drawable.aero_share
  "Undo", "Restore" -> R.drawable.aero_undo
  "Link" -> R.drawable.aero_link
  "PushPin" -> R.drawable.aero_pin
  "Sell", "Label" -> R.drawable.aero_tag
  "Info" -> R.drawable.aero_info
  "DriveFileMove" -> R.drawable.aero_move
  "ContentCopy" -> R.drawable.aero_copy
  "ContentPaste" -> R.drawable.aero_paste
  "ContentCut" -> R.drawable.aero_cut
  "Delete", "DeleteOutline" -> R.drawable.aero_trash
  "Bookmarks", "Bookmark", "Star" -> R.drawable.aero_star
  "BookmarkBorder", "StarBorder" -> R.drawable.aero_unstar
  else -> null
}

@Composable
internal fun AeroIcon(name: String, modifier: Modifier = Modifier) {
  Image(painterResource(aero(name) ?: R.drawable.aero_file), null, modifier.size(24.dp))
}

@Composable
internal fun AeroFolder(tint: Color) {
  val filter = remember(tint) {
    if (!tint.isSpecified) null else {
      // shift the gold jacket while keeping the white pages neutral
      fun amount(value: Float) = (1f - value) * 1.65f
      val red = amount(tint.red)
      val green = amount(tint.green)
      val blue = amount(tint.blue)
      ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        1f - red, 0f, red, 0f, 0f,
        1f - green, 0f, green, 0f, 0f,
        1f - blue, 0f, blue, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
      )))
    }
  }
  Image(painterResource(R.drawable.aero_folder), null, Modifier.fillMaxSize(), colorFilter = filter)
}

@Composable
internal fun AeroInsert(preview: ImageBitmap) {
  Image(painterResource(R.drawable.aero_folder_back), null, Modifier.fillMaxSize())
  Image(
    preview, null, Modifier.fillMaxSize().drawWithContent {
      drawContext.canvas.nativeCanvas.withTranslation(size.width * .185f, size.height * .115f) {
        skew(0f, .34f)
        scale(.404f, .613f)
        drawContent()
      }
    }.border(1.5.dp, Color.White),
    contentScale = ContentScale.Crop,
  )
  Image(painterResource(R.drawable.aero_folder_face), null, Modifier.fillMaxSize())
}
