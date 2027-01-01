package com.local.filemanager

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object Home : NavKey

@Serializable data object ThemePhotos : NavKey

@Serializable data class Browser(val path: String? = null, val tab: Long = 0, val reveal: String? = null, val arrivals: Boolean = false, val scan: Boolean = false) : NavKey

@Serializable data class DualFolders(val path: String, val workspace: String? = null) : NavKey

@Serializable data class Archive(val path: String) : NavKey

@Serializable data class TextFile(val path: String, val line: Int = 0) : NavKey

@Serializable data class HexFile(val path: String) : NavKey

@Serializable data class PdfEdit(val path: String, val page: Int) : NavKey

@Serializable data class PreviewFile(val path: String, val page: Int = -1, val scoped: Boolean = false) : NavKey {
  @kotlinx.serialization.Transient internal var photos: List<com.local.filemanager.data.FileEntry>? = null
}

@Serializable data class Connections(val tree: String? = null) : NavKey

@Serializable data object Bin : NavKey

@Serializable data object Server : NavKey

@Serializable data class LibraryKey(val apps: Boolean) : NavKey

@Serializable data class Analysis(val page: String = "Overview", val folder: String? = null, val query: String? = null) : NavKey

/** Media category grid. [kind] is a [com.local.filemanager.data.MediaKind] name: Image / Audio / Video. */
@Serializable data class Media(val kind: String) : NavKey

/** Settings: appearance (system, light or dark theme), transitions, language entry and about. */
@Serializable data object Settings : NavKey

/** Separate "Languages and input" menu for choosing the app display language. */
@Serializable data object LanguageSettings : NavKey

/** Built-in video player. [uri] is a content:// or file:// URI; [title] is the display name. */
@Serializable data class VideoPlayer(val uri: String, val title: String? = null) : NavKey

/** Built-in audio player (plays in the background through PlaybackService). */
@Serializable data object AudioPlayer : NavKey
