package com.local.filemanager.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.local.filemanager.R

@Composable
internal fun S60Icon(name: String, modifier: Modifier) {
  val art = when (name) {
    "drive", "volume" -> R.drawable.s60_drive
    "storage" -> R.drawable.s60_storage
    "folder", "folders" -> R.drawable.s60_folder
    "bookmark" -> R.drawable.s60_bookmark
    "smart" -> R.drawable.s60_smart
    "downloads", "update" -> R.drawable.s60_downloads
    "image", "pictures", "photo" -> R.drawable.s60_pictures
    "camera", "scan" -> R.drawable.s60_camera
    "movies", "video" -> R.drawable.s60_movies
    "music", "audio", "disc" -> R.drawable.s60_music
    "documents" -> R.drawable.s60_documents
    "pdf" -> R.drawable.s60_pdf
    "apps", "applications" -> R.drawable.s60_apps
    "archive", "zips", "box", "package" -> R.drawable.s60_archive
    "recent", "history", "time" -> R.drawable.s60_recent
    "new", "latest", "bell" -> R.drawable.s60_new
    "tag", "tags" -> R.drawable.s60_tags
    "trash", "delete" -> R.drawable.s60_trash
    "language", "network" -> R.drawable.s60_network
    "remote", "computer", "server" -> R.drawable.s60_remote
    "search", "find" -> R.drawable.s60_search
    "settings" -> R.drawable.s60_settings
    "preferences", "tune" -> R.drawable.s60_preferences
    "appearance" -> R.drawable.s60_appearance
    "tools", "extras" -> R.drawable.s60_tools
    "details", "info" -> R.drawable.s60_details
    "refresh" -> R.drawable.s60_refresh
    "home" -> R.drawable.s60_home
    "tabs", "newtab", "copy", "panes" -> R.drawable.s60_tabs
    "grid" -> R.drawable.s60_grid
    "more", "list" -> R.drawable.s60_list
    "sort" -> R.drawable.s60_sort
    "undo" -> R.drawable.s60_undo
    "pin", "unpin" -> R.drawable.s60_pin
    "edit", "pen", "rename" -> R.drawable.s60_edit
    "check", "select" -> R.drawable.s60_check
    "preview" -> R.drawable.s60_pictures
    else -> R.drawable.s60_text
  }
  Image(painterResource(art), null, modifier)
}
