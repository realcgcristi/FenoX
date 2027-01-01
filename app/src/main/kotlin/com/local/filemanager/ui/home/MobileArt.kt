package com.local.filemanager.ui.home

import com.local.filemanager.R

internal fun touchArt(name: String): Int? = when (name) {
  "computer", "drive", "launcher" -> R.drawable.touch30_storage
  "storage" -> R.drawable.touch30_drive
  "usb" -> R.drawable.touch30_usb
  "sdcard" -> R.drawable.touch30_sdcard
  "downloads", "update" -> R.drawable.touch30_downloads
  "image", "pictures", "camera" -> R.drawable.touch30_pictures
  "music", "disc" -> R.drawable.touch30_music
  "movies" -> R.drawable.touch30_movies
  "audio" -> R.drawable.touch30_audio
  "video" -> R.drawable.touch30_video
  "documents" -> R.drawable.touch30_documents
  "text" -> R.drawable.touch30_text
  "file" -> R.drawable.touch30_file
  "pdf" -> R.drawable.touch30_pdf
  "apps", "applications" -> R.drawable.touch30_apps
  "new", "bell" -> R.drawable.touch30_note
  "recent", "clock" -> R.drawable.touch30_recent
  "tags" -> R.drawable.touch30_tags
  "folder" -> R.drawable.touch30_folder
  "smart" -> R.drawable.touch30_smart
  "network", "language" -> R.drawable.touch30_remote
  "remote" -> R.drawable.touch30_network
  "settings", "preferences" -> R.drawable.touch30_settings
  "details" -> R.drawable.touch30_detail
  "search" -> R.drawable.touch30_search
  "trash", "delete" -> R.drawable.touch30_delete
  "sort" -> R.drawable.touch30_sort
  "share" -> R.drawable.touch30_share
  "copy" -> R.drawable.touch30_copy
  "appearance", "grid" -> R.drawable.touch30_grid
  "create" -> R.drawable.touch30_create
  "refresh" -> R.drawable.touch30_widget_btn_refresh
  "home" -> R.drawable.touch30_home
  "up" -> R.drawable.touch30_up
  "edit" -> R.drawable.touch30_edit
  "drawer" -> R.drawable.touch30_drawer
  "archive", "zips" -> R.drawable.holo30_ic_doc_compressed
  else -> null
}

internal fun holoArt(name: String): Int? = when (name) {
  "computer", "drive", "sdcard" -> R.drawable.holo30_ic_root_sdcard
  "storage" -> R.drawable.holo30_ic_settings_data_usage
  "usb" -> R.drawable.holo30_ic_root_usb
  "downloads", "update" -> R.drawable.holo30_ic_launcher_download
  "camera" -> R.drawable.holo30_ic_launcher_camera
  "pictures" -> R.drawable.holo30_ic_launcher_gallery
  "image" -> R.drawable.holo30_ic_doc_image
  "music", "disc" -> R.drawable.holo30_app_music
  "movies" -> R.drawable.holo30_app_video
  "audio" -> R.drawable.holo30_ic_doc_audio_am
  "video" -> R.drawable.holo30_ic_doc_video_am
  "documents", "text" -> R.drawable.holo30_ic_doc_text_am
  "file" -> R.drawable.holo30_ic_doc_generic_am
  "pdf" -> R.drawable.holo30_ic_doc_pdf
  "apps", "applications" -> R.drawable.holo30_ic_doc_apk
  "new", "bell" -> R.drawable.holo30_ic_open_am
  "recent", "clock" -> R.drawable.holo30_ic_launcher_alarmclock
  "tags" -> R.drawable.holo30_ic_launcher_shortcut_browser_bookmark
  "folder" -> R.drawable.holo30_ic_grid_folder
  "smart" -> R.drawable.holo30_ic_root_folder_am
  "archive", "zips" -> R.drawable.holo30_ic_doc_compressed
  "network", "language" -> R.drawable.holo30_ic_launcher_browser
  "remote" -> R.drawable.holo30_ic_settings_wifi
  "settings", "preferences" -> R.drawable.holo30_ic_launcher_settings
  "details" -> R.drawable.holo30_ic_settings_storage
  "search" -> R.drawable.holo30_ic_menu_search_holo_dark
  "trash", "delete" -> R.drawable.holo30_ic_menu_delete
  "sort" -> R.drawable.holo30_ic_menu_sortby_am
  "share" -> R.drawable.holo30_ic_menu_share_holo_dark
  "appearance", "grid" -> R.drawable.holo30_ic_menu_view_grid
  "list" -> R.drawable.holo30_ic_menu_view_list
  "create", "edit" -> R.drawable.holo30_ic_menu_new_folder_am
  "refresh" -> R.drawable.holo30_ic_settings_sync
  "home" -> R.drawable.holo30_ic_drawer_glyph
  "drawer", "launcher" -> R.drawable.holo30_ic_allapps
  else -> null
}
