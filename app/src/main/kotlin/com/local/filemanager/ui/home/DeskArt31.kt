package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.letter

internal fun win98Art(name: String): Int? = when (name) {
  "home", "computer" -> R.drawable.w98_31_computer
  "drive" -> R.drawable.w98_31_hard_disk_drive
  "storage" -> R.drawable.w98_31_hard_disk_drive_pie
  "downloads" -> R.drawable.w98_31_download
  "picture", "image", "pictures" -> R.drawable.w98_31_imagjpeg
  "camera" -> R.drawable.w98_31_camera
  "audio", "disc" -> R.drawable.w98_31_cd_audio_cd
  "music" -> R.drawable.w98_31_keyboard_musical
  "video" -> R.drawable.w98_31_active_movie
  "movies" -> R.drawable.w98_31_directory_movie
  "text" -> R.drawable.w98_31_notepad
  "file" -> R.drawable.w98_31_document
  "pdf" -> R.drawable.w98_31_file_lines
  "documents" -> R.drawable.w98_31_directory_open_file_mydocs
  "apps", "applications" -> R.drawable.w98_31_executable
  "recent", "history" -> R.drawable.w98_31_directory_closed_history
  "clock" -> R.drawable.w98_31_clock
  "new", "bell" -> R.drawable.w98_31_file_set
  "tags" -> R.drawable.w98_31_certificate_seal
  "trash" -> R.drawable.w98_31_recycle_bin_empty
  "folder" -> R.drawable.w98_31_directory_closed
  "folders" -> R.drawable.w98_31_computer_explorer
  "smart" -> R.drawable.w98_31_directory_explorer
  "archive", "zips" -> R.drawable.w98_31_filepack
  "remote" -> R.drawable.w98_31_network_drive
  "network", "location" -> R.drawable.w98_31_network_normal_two_pcs
  "language" -> R.drawable.w98_31_world
  "settings" -> R.drawable.w98_31_directory_control_panel
  "preferences" -> R.drawable.w98_31_settings_gear
  "appearance" -> R.drawable.w98_31_display_properties
  "details" -> R.drawable.w98_31_help_question_mark
  "edit" -> R.drawable.w98_31_directory_admin_tools
  "search" -> R.drawable.w98_31_search_file
  "find" -> R.drawable.w98_31_find
  "favorites", "pinned", "pin", "unpin" -> R.drawable.w98_31_directory_favorites
  "tabs" -> R.drawable.w98_31_windows_three
  "launcher" -> R.drawable.w98_31_start
  "windows" -> R.drawable.w98_31_windows
  "update" -> R.drawable.w98_31_windows_update_small
  "keyboard" -> R.drawable.w98_31_keyboard
  "restore" -> R.drawable.w98_31_briefcase
  "volume" -> R.drawable.w98_31_soundgrn
  "grid" -> R.drawable.w98_31_grid
  "list" -> R.drawable.w98_31_list
  "preview" -> R.drawable.w98_31_preview
  "tools", "more", "menu" -> R.drawable.w98_31_tools
  "refresh" -> R.drawable.w98_31_refresh
  "back" -> R.drawable.w98_31_back
  "forward", "next" -> R.drawable.w98_31_forward
  "up" -> R.drawable.w98_31_up
  "sort" -> R.drawable.w98_31_sort
  "newtab" -> R.drawable.w98_31_newtab
  "close" -> R.drawable.w98_31_shut_down_with_computer
  else -> null
}

internal fun unityArt(name: String): Int? = when (name) {
  "home", "documents-home" -> R.drawable.u31_user_home
  "computer" -> R.drawable.u31_computer
  "drive" -> R.drawable.u31_drive_harddisk
  "storage" -> R.drawable.u31_utilities_system_monitor
  "downloads" -> R.drawable.u31_folder_download
  "camera" -> R.drawable.u31_camera_photo
  "picture", "image" -> R.drawable.u31_image_x_generic
  "pictures" -> R.drawable.u31_folder_pictures
  "audio", "disc" -> R.drawable.u31_audio_x_generic
  "music" -> R.drawable.u31_folder_music
  "video" -> R.drawable.u31_video_x_generic
  "movies" -> R.drawable.u31_folder_videos
  "text" -> R.drawable.u31_accessories_text_editor
  "file" -> R.drawable.u31_text_x_generic
  "pdf" -> R.drawable.u31_application_pdf
  "documents" -> R.drawable.u31_folder_documents
  "apps", "applications" -> R.drawable.u31_applications_other
  "recent", "history" -> R.drawable.u31_folder_recent
  "clock" -> R.drawable.u31_clock
  "new", "bell" -> R.drawable.u31_document_new
  "tags" -> R.drawable.u31_tags
  "trash" -> R.drawable.u31_user_trash
  "folder", "folders" -> R.drawable.u31_folder
  "smart", "search", "find" -> R.drawable.u31_folder_saved_search
  "archive", "zips" -> R.drawable.u31_application_zip
  "remote" -> R.drawable.u31_folder_remote
  "network", "location" -> R.drawable.u31_network_workgroup
  "language" -> R.drawable.u31_preferences_desktop_locale
  "settings" -> R.drawable.u31_settings
  "preferences" -> R.drawable.u31_folder_system
  "appearance" -> R.drawable.u31_preferences_desktop_theme
  "details" -> R.drawable.u31_help_about
  "edit" -> R.drawable.u31_applications_graphics
  "favorites", "pinned", "pin", "unpin" -> R.drawable.u31_bookmark_new
  "tabs" -> R.drawable.u31_window_new
  "launcher" -> R.drawable.u31_launcher_bfb
  "update" -> R.drawable.u31_system_software_update
  "keyboard" -> R.drawable.u31_input_keyboard
  "restore" -> R.drawable.u31_folder_templates
  "volume" -> R.drawable.u31_volume
  "preview" -> R.drawable.u31_preview
  "tools", "more", "menu" -> R.drawable.u31_applications_system
  "refresh" -> R.drawable.u31_view_refresh
  "back" -> R.drawable.u31_go_previous
  "forward", "next" -> R.drawable.u31_go_next
  "up" -> R.drawable.u31_go_up
  "sort" -> R.drawable.u31_document_properties
  "newtab" -> R.drawable.u31_list_add
  "close" -> R.drawable.u31_close_dash
  "messages" -> R.drawable.u31_messages
  "session" -> R.drawable.u31_session
  "signal" -> R.drawable.u31_network
  "symbol" -> R.drawable.u31_symbol
  "magnify" -> R.drawable.u31_search_magnify
  else -> null
}

@Composable
internal fun Win98Icon(name: String, modifier: Modifier) {
  val image = ImageBitmap.imageResource(win98Art(name) ?: R.drawable.w98_31_document)
  Image(remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) }, null, modifier)
}

@Composable
internal fun UnityIcon(name: String, modifier: Modifier) {
  val tone = Ambiance.ink
  when (name) {
    "list", "grid" -> Canvas(modifier) {
      val step = size.width / 3
      for (y in 0..2) for (x in 0..2) {
        val width = if (name == "list" && x == 1) 1.77f else .77f
        if (x != 2 || name != "list") drawRect(tone, Offset(x * step, (y + .1f) * step),
          Size(width * step, if (name == "list") .45f * step else .73f * step))
      }
    }
    else -> Image(painterResource(unityArt(name) ?: R.drawable.u31_text_x_generic), null, modifier)
  }
}

internal object Ambiance {
  val font = FontFamily(Font(R.font.ubuntu31))
  val label = TextStyle(fontFamily = font, fontSize = 14.sp, lineHeight = 17.sp)
  val small = label.copy(fontSize = 12.sp, lineHeight = 15.sp)
  val bold = label.copy(fontWeight = FontWeight.Bold)
  val caption = bold.copy(shadow = Shadow(Color.Black.copy(.8f), Offset(0f, 1.75f), 1f))
  val light = Color(0xffdfdbd2)
  val accent = Color(0xffdd4814)
  val selection = Brush.verticalGradient(listOf(Color(0xffed6838), Color(0xffcb420e)))
  val panel = Brush.verticalGradient(listOf(Color(0xff4b4842), Color(0xff32312c), Color(0xff2e2e2b)))
  val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
  val surface @Composable get() = if (dark) Color(0xff232220) else Color.White
  val paper @Composable get() = if (dark) Color(0xff343330) else Color(0xfff2f1f0)
  val edge @Composable get() = if (dark) Color(0xff171614) else Color(0xffacaaa5)
  val ink @Composable get() = if (dark) light else Color(0xff3d3b37)
  val chrome @Composable get() = Brush.verticalGradient(if (dark) listOf(Color(0xff4a4845), Color(0xff343331))
    else listOf(Color(0xffefeeec), Color(0xffdfdcd8)))
}

internal object Shell98 {
  val label = letter(Style.Win98, 13, 16, 440)
  val small = letter(Style.Win98, 12, 15, 435)
  val caption = letter(Style.Win98, 14, 17, 725)
  val title = Brush.horizontalGradient(listOf(Color(0xff000080), Color(0xff1084d0)))
  val active = Color(0xff000080)
  val teal = Color(0xff008080)
  val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
  val face @Composable get() = if (dark) Color(0xff454545) else Color(0xffc0c0c0)
  val paper @Composable get() = if (dark) Color(0xff1a1a1a) else Color.White
  val ink @Composable get() = if (dark) Color.White else Color.Black
}

internal fun Modifier.bevel98(inset: Boolean = false, thin: Boolean = false, dark: Boolean = false) = drawWithCache {
  val px = 1.dp.toPx().coerceAtLeast(1f)
  val high = if (dark) Color(0xff818181) else Color.White
  val low = if (dark) Color(0xff212121) else Color(0xff808080)
  val base = if (dark) Color(0xff454545) else Color(0xffc0c0c0)
  onDrawWithContent {
    drawContent()
    fun edge(i: Float, a: Color, b: Color) {
      val top = if (inset) b else a
      val bottom = if (inset) a else b
      val width = size.width - 2f * i
      val height = size.height - 2f * i
      drawRect(bottom, Offset(i, i + height - px), Size(width, px))
      drawRect(bottom, Offset(i + width - px, i), Size(px, height))
      drawRect(top, Offset(i, i), Size(width - px, px))
      drawRect(top, Offset(i, i), Size(px, height - px))
    }
    edge(0f, high, if (thin) low else Color.Black)
    if (!thin) edge(px, base, low)
  }
}
