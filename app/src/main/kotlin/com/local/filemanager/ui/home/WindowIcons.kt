package com.local.filemanager.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import kotlin.math.roundToInt

internal fun win11Art(name: String): Int? = when (name) {
  "home" -> R.drawable.w11_home
  "drive", "computer" -> R.drawable.w11_laptop
  "storage" -> R.drawable.w11_data_pie
  "downloads" -> R.drawable.w11_arrow_download_ink
  "camera" -> R.drawable.w11_camera
  "image", "pictures" -> R.drawable.w11_image
  "audio", "disc", "music" -> R.drawable.w11_headphones
  "video", "movies" -> R.drawable.w11_video
  "text", "file", "pdf", "documents" -> R.drawable.w11_document_text
  "apps", "applications" -> R.drawable.w11_apps
  "recent", "history" -> R.drawable.w11_history
  "new" -> R.drawable.w11_add_circle
  "bell" -> R.drawable.w11_alert
  "tags" -> R.drawable.w11_tag_ink
  "trash" -> R.drawable.w11_delete_ink
  "folder" -> R.drawable.w11_folder
  "folders", "smart" -> R.drawable.w11_document_folder
  "archive", "zips" -> R.drawable.w11_folder_zip_ink
  "remote" -> R.drawable.w11_cloud
  "network", "language", "location" -> R.drawable.w11_globe
  "settings", "preferences" -> R.drawable.w11_settings
  "appearance" -> R.drawable.w11_paint_brush
  "details" -> R.drawable.w11_options
  "edit" -> R.drawable.w11_edit
  "search" -> R.drawable.w11_search_ink
  "favorites", "pinned" -> R.drawable.w11_star
  "tabs" -> R.drawable.w11_window_multiple_ink
  "launcher" -> R.drawable.w11_grid_ink
  "grid" -> R.drawable.w11_grid_ink
  "list" -> R.drawable.w11_text_bullet_list_ltr_ink
  "preview" -> R.drawable.w11_eye_ink
  "menu" -> R.drawable.w11_navigation_ink
  "more" -> R.drawable.w11_more_horizontal_ink
  "update", "refresh" -> R.drawable.w11_arrow_clockwise_ink
  "back" -> R.drawable.w11_arrow_left_ink
  "forward" -> R.drawable.w11_arrow_right_ink
  "up" -> R.drawable.w11_arrow_up_ink
  "down" -> R.drawable.w11_chevron_down_ink
  "next" -> R.drawable.w11_chevron_right_ink
  "sort" -> R.drawable.w11_arrow_sort_ink
  "pin" -> R.drawable.w11_pin_ink
  "unpin" -> R.drawable.w11_pin_off_ink
  "newtab" -> R.drawable.w11_add_ink
  "close" -> R.drawable.w11_dismiss_ink
  "minimize" -> R.drawable.w11_subtract_ink
  "maximize" -> R.drawable.w11_square_ink
  "restore" -> R.drawable.w11_square_multiple_ink
  "user" -> R.drawable.w11_person
  else -> null
}

private class LibraryFolder(val top: Color, val front: Color, val edge: Color, val glyph: Int)
private val library = mapOf(
  "downloads" to LibraryFolder(Color(0xff087968), Color(0xff21ceb1), Color(0xff038578), R.drawable.w11_arrow_download_ink),
  "pictures" to LibraryFolder(Color(0xff0055ad), Color(0xff22c1fa), Color(0xff1166b3), R.drawable.w11_image_ink),
  "documents" to LibraryFolder(Color(0xff344658), Color(0xffa3c4e6), Color(0xff506b8b), R.drawable.w11_document_text_ink),
  "music" to LibraryFolder(Color(0xffbc5616), Color(0xffffac6b), Color(0xffbc3882), R.drawable.w11_music_note_2_ink),
  "movies" to LibraryFolder(Color(0xff583398), Color(0xffc28cff), Color(0xff6435b9), R.drawable.w11_video_ink),
)

@Composable
internal fun Win11Icon(name: String, modifier: Modifier, tint: Color? = null) {
  if (name == "launcher") {
    Canvas(modifier) {
      val split = size.minDimension * .036f
      val edge = (size.minDimension - split) / 2f
      val fill = Brush.linearGradient(listOf(Color(0xff29bdff), Color(0xff0078d4), Color(0xff064fe6)))
      for (x in 0..1) for (y in 0..1) drawRect(fill, Offset(x * (edge + split), y * (edge + split)), Size(edge, edge))
    }
    return
  }
  val folder = library[name]
  if (folder != null || name == "folder" || name == "folders") {
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
      val layer = if (folder == null) Modifier else Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
      }.drawWithCache {
        val tone = Brush.verticalGradient(0f to folder.top, .34f to folder.top, .37f to folder.front,
          .88f to folder.edge, .93f to folder.top)
        onDrawWithContent { drawContent(); drawRect(tone, blendMode = BlendMode.SrcIn) }
      }
      Image(painterResource(R.drawable.w11_folder), null, layer.fillMaxSize())
      if (folder != null) Image(painterResource(folder.glyph), null,
        Modifier.fillMaxSize(.5f).graphicsLayer { translationY = size.height * .28f },
        colorFilter = ColorFilter.tint(Color.White))
    }
    return
  }
  val color = when (name) {
    "home", "drive", "computer", "storage", "camera", "image", "audio", "disc", "video", "text",
    "file", "pdf", "apps", "applications", "recent", "history", "new", "bell", "smart", "remote",
    "network", "language", "location", "settings", "preferences", "appearance", "details", "edit",
    "favorites", "pinned", "user" -> null
    "tags" -> Color(0xffc45093)
    "archive", "zips" -> Color(0xffd48c00)
    "launcher" -> Color(0xff0078d4)
    else -> tint ?: MaterialTheme.colorScheme.onSurface
  }
  Image(painterResource(win11Art(name) ?: R.drawable.w11_document_text), null, modifier,
    colorFilter = color?.let { ColorFilter.tint(it) })
}

internal fun platinumArt(name: String): Int? = when (name) {
  "drive", "computer" -> R.drawable.pl30_drive
  "storage" -> R.drawable.pl30_chart_pie
  "downloads" -> R.drawable.pl30_drive_download
  "camera" -> R.drawable.pl30_camera
  "image", "pictures" -> R.drawable.pl30_pictures
  "disc" -> R.drawable.pl30_disc
  "audio", "music" -> R.drawable.pl30_music
  "video", "movies" -> R.drawable.pl30_film
  "documents" -> R.drawable.pl30_documents
  "text", "file" -> R.drawable.pl30_document_text
  "pdf" -> R.drawable.pl30_document_pdf
  "apps", "applications" -> R.drawable.pl30_applications
  "recent", "history" -> R.drawable.pl30_clock
  "bell", "new" -> R.drawable.pl30_newspaper
  "tags" -> R.drawable.pl30_tags
  "trash" -> R.drawable.pl30_bin_metal
  "folder", "folders" -> R.drawable.pl30_folder_stand
  "smart", "favorites" -> R.drawable.pl30_star
  "pinned", "pin", "unpin" -> R.drawable.pl30_bookmark
  "archive", "zips" -> R.drawable.pl30_document_zipper
  "network" -> R.drawable.pl30_network
  "remote" -> R.drawable.pl30_server
  "language", "location" -> R.drawable.pl30_globe
  "settings", "preferences" -> R.drawable.pl30_gear
  "appearance" -> R.drawable.pl30_color
  "edit" -> R.drawable.pl30_toolbox
  "details" -> R.drawable.pl30_information
  "search" -> R.drawable.pl30_magnifier
  "home", "launcher" -> R.drawable.pl30_computer
  "tabs" -> R.drawable.pl30_application
  "grid" -> R.drawable.pl30_application_tile
  "list" -> R.drawable.pl30_application_list
  "preview" -> R.drawable.pl30_application_detail
  "newtab" -> R.drawable.pl30_application_plus
  "refresh", "update" -> R.drawable.pl30_arrow_circle
  else -> null
}

private val folderBadges = setOf("downloads", "pictures", "music", "movies", "documents", "smart", "applications")

@Composable
internal fun PlatinumIcon(name: String, modifier: Modifier) {
  val folder = name == "folder" || name == "folders" || name in folderBadges
  Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
    if (folder) PlatinumFolder()
    if (name != "folder" && name != "folders") {
      val image = ImageBitmap.imageResource(platinumArt(name) ?: R.drawable.pl30_document_text)
      val detail = if (folder) Modifier.align(Alignment.BottomStart).fillMaxSize(.56f) else Modifier.fillMaxSize()
      Image(remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) }, null, detail)
    }
  }
}

@Composable
private fun PlatinumFolder() {
  Canvas(Modifier.fillMaxSize()) {
    val unit = size.minDimension / 32f
    fun edge(x: Int) = (x * unit).roundToInt().toFloat()
    fun line(x: Int, y: Int, height: Int, color: Color) {
      drawRect(color, Offset(edge(x), edge(y)), Size(edge(x + 1) - edge(x), edge(y + height) - edge(y)))
    }
    val ink = Color(0xff242550)
    for (x in 6..31) line(x, 19 + x / 5, (32 - x) / 3 + 1, Color.Black.copy(.21f))
    for (x in 4..26) {
      val start = (x - 4) / 2 + if (x in 17..25) 0 else 2
      line(x, start, 20, ink)
      if (x in 5..25) line(x, start + 1, 18, if (x >= 23) Color(0xff6566aa) else Color(0xff9699e8))
    }
    for (x in 2..24) {
      val y = 4 + (x - 2) / 2
      line(x, y, 17, ink)
      if (x in 3..23) {
        line(x, y + 1, 15, lerp(Color(0xffcacaff), Color(0xff9c9de6), x / 24f))
        line(x, y + 1, 1, Color(0xffe6e5ff))
        line(x, y + 15, 1, Color(0xff787ac1))
      }
    }
  }
}
