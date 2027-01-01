package com.local.filemanager.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.local.filemanager.R

@Composable
internal fun Mobile65Icon(name: String, modifier: Modifier) {
  val art = when (name) {
    "start" -> R.drawable.mobile65_start
    "windows", "flag", "logo" -> R.drawable.mobile65_flag
    "home", "today" -> R.drawable.mobile65_home
    "drive", "volume" -> R.drawable.mobile65_drive
    "storage", "analysis", "card" -> R.drawable.mobile65_storage
    "folder", "folders" -> R.drawable.mobile65_folder
    "files", "explorer" -> R.drawable.mobile65_explorer
    "bookmark", "favorites" -> R.drawable.mobile65_bookmark
    "smart" -> R.drawable.mobile65_smart
    "downloads", "update" -> R.drawable.mobile65_downloads
    "pictures", "gallery" -> R.drawable.mobile65_pictures
    "image", "photo", "preview" -> R.drawable.mobile65_photo
    "camera", "scan" -> R.drawable.mobile65_camera
    "movies", "video", "player" -> R.drawable.mobile65_movies
    "music", "audio" -> R.drawable.mobile65_music
    "disc" -> R.drawable.mobile65_disc
    "documents" -> R.drawable.mobile65_documents
    "pdf" -> R.drawable.mobile65_pdf
    "apps", "applications" -> R.drawable.mobile65_apps
    "archive", "zips", "box", "package" -> R.drawable.mobile65_archive
    "recent", "history", "time", "clock" -> R.drawable.mobile65_clock
    "alarm", "alarms" -> R.drawable.mobile65_alarm
    "new", "latest", "bell" -> R.drawable.mobile65_new
    "tag", "tags" -> R.drawable.mobile65_tags
    "trash", "delete" -> R.drawable.mobile65_trash
    "network" -> R.drawable.mobile65_network
    "language" -> R.drawable.mobile65_language
    "remote", "computer", "server" -> R.drawable.mobile65_remote
    "search", "find" -> R.drawable.mobile65_search
    "settings" -> R.drawable.mobile65_settings
    "preferences", "tune" -> R.drawable.mobile65_preferences
    "appearance" -> R.drawable.mobile65_appearance
    "tools", "extras" -> R.drawable.mobile65_tools
    "details", "info" -> R.drawable.mobile65_details
    "refresh" -> R.drawable.mobile65_refresh
    "tabs", "copy", "panes" -> R.drawable.mobile65_tabs
    "newtab" -> R.drawable.mobile65_newtab
    "grid" -> R.drawable.mobile65_grid
    "more", "list" -> R.drawable.mobile65_list
    "sort" -> R.drawable.mobile65_sort
    "undo" -> R.drawable.mobile65_undo
    "pin", "unpin" -> R.drawable.mobile65_pin
    "edit", "pen", "rename" -> R.drawable.mobile65_edit
    "check", "select" -> R.drawable.mobile65_check
    "shelf", "clipboard", "paste" -> R.drawable.mobile65_clipboard
    "vault", "lock", "private" -> R.drawable.mobile65_lock
    else -> R.drawable.mobile65_text
  }
  Image(painterResource(art), null, modifier)
}
