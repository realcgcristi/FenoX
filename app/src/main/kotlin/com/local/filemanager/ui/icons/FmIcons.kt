package com.local.filemanager.ui.icons

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.MediaKind
import com.local.filemanager.ui.editor.code
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.LocalGlass
import java.util.Locale

@Composable
fun Modifier.label(@StringRes res: Int): Modifier {
  val text = stringResource(res)
  return semantics { contentDescription = text }
}

@Composable
fun StorageIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.PhoneAndroid, null, modifier.size(32.dp))

@Composable
fun DownloadIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Download, null, modifier.size(32.dp))

@Composable
fun StorageAnalysisIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.PieChart, null, modifier.size(32.dp))

@Composable
fun ImagesIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.PhotoLibrary, null, modifier.size(32.dp))

@Composable
fun AudioIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.MusicNote, null, modifier.size(32.dp))

@Composable
fun VideoIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.VideoLibrary, null, modifier.size(32.dp))

@Composable
fun DocumentsIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Description, null, modifier.size(32.dp))

@Composable
fun AppsIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Apps, null, modifier.size(32.dp))

@Composable
fun NewFilesIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.NewReleases, null, modifier.size(32.dp))

@Composable
fun CloudIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Cloud, null, modifier.size(32.dp))

@Composable
fun RemoteStorageIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Computer, null, modifier.size(32.dp))

@Composable
fun NetworkAccessIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Lan, null, modifier.size(32.dp))

enum class FolderBadge { None, Camera, Download, Film, Music, Picture, Document, Archive, Bell, Apps }

@Composable
fun FolderRowIcon(modifier: Modifier = Modifier, badge: FolderBadge = FolderBadge.None, tint: Color = Color.Unspecified) {
  if (LocalAqua.current && !tint.isSpecified) {
    AquaIcon(when (badge) {
      FolderBadge.None -> "folder"
      FolderBadge.Picture -> "pictures"
      FolderBadge.Camera -> "camera"
      FolderBadge.Download -> "downloads"
      FolderBadge.Film -> "movies"
      FolderBadge.Music -> "music"
      FolderBadge.Document -> "documents"
      FolderBadge.Archive -> "zips"
      FolderBadge.Bell -> "bell"
      FolderBadge.Apps -> "applications"
    }, modifier.size(44.dp))
    return
  }
  if (LocalXmb.current && !tint.isSpecified) {
    val art = when (badge) {
      FolderBadge.Picture, FolderBadge.Camera -> R.drawable.xmb_photo_folder
      FolderBadge.Music -> R.drawable.xmb_music_folder
      FolderBadge.Film -> R.drawable.xmb_video_folder
      FolderBadge.Download -> R.drawable.xmb_download
      else -> R.drawable.xmb_item_tex_ps3game_folder
    }
    Symbol(art, modifier.size(48.dp))
    return
  }
  if (LocalAero.current && !tint.isSpecified) {
    val asset = when (badge) {
      FolderBadge.Download -> R.drawable.aero_download
      FolderBadge.Music -> R.drawable.aero_folder_music
      FolderBadge.Film -> R.drawable.aero_folder_video
      FolderBadge.Picture -> R.drawable.aero_folder_pictures
      FolderBadge.Document -> R.drawable.aero_folder_documents
      else -> null
    }
    if (asset != null) {
      Image(painterResource(asset), null, modifier.size(40.dp))
      return
    }
  }
  val symbol = when (badge) {
    FolderBadge.None -> null
    FolderBadge.Camera -> Icons.Rounded.CameraAlt
    FolderBadge.Download -> Icons.Rounded.Download
    FolderBadge.Film -> Icons.Rounded.Movie
    FolderBadge.Music -> Icons.Rounded.MusicNote
    FolderBadge.Picture -> Icons.Rounded.Image
    FolderBadge.Document -> Icons.Rounded.Description
    FolderBadge.Archive -> Icons.Rounded.Archive
    FolderBadge.Bell -> Icons.Rounded.Notifications
    FolderBadge.Apps -> Icons.Rounded.Android
  }
  Box(modifier.size(40.dp), contentAlignment = Alignment.Center) {
    if (LocalAero.current) {
      AeroFolder(tint)
      val overlay = when (badge) {
        FolderBadge.None -> null
        FolderBadge.Download -> "FileDownload"
        FolderBadge.Music -> "AudioFile"
        FolderBadge.Document -> "Article"
        else -> symbol?.name
      }
      if (overlay != null) AeroIcon(overlay, Modifier.align(Alignment.BottomEnd).fillMaxSize(.62f))
      return@Box
    }
    val fill = tint.takeOrElse { MaterialTheme.colorScheme.primary }
    if (LocalGlass.current) {
      Image(
        painterResource(R.drawable.launch_glass_fg), null, Modifier.fillMaxSize().scale(1.82f),
        colorFilter = if (tint.isSpecified) ColorFilter.tint(tint.copy(.86f), BlendMode.SrcAtop) else null,
      )
      if (symbol != null) {
        val ink = if (tint.isSpecified && tint.luminance() > .4f) Color.Black.copy(.72f) else Color.White
        Icon(symbol, null, Modifier.padding(top = 5.dp).fillMaxSize(.45f), ink)
      }
      return@Box
    }
    if (LocalDots.current) {
      Glyph(Doticon.Folder, Modifier.fillMaxSize().padding(1.dp), fill)
      if (symbol != null) {
        Box(
          Modifier.align(Alignment.BottomEnd).fillMaxSize(.48f)
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(2.dp)
            .background(fill, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(symbol, null, Modifier.fillMaxSize(.72f), if (fill.luminance() > .18f) Color.Black else Color.White)
        }
      }
      return@Box
    }
    Icon(Icons.Rounded.Folder, null, Modifier.fillMaxSize(), fill)
    if (symbol != null) {
      Icon(symbol, null, Modifier.padding(top = 4.dp).fillMaxSize(0.45f), if (fill.luminance() > 0.18f) Color.Black else Color.White)
    }
  }
}

enum class FileKind { Code, Image, Audio, Video, Document, Text, Spreadsheet, Presentation, Archive, Apk, Other }

fun fileKindFor(name: String): FileKind {
  val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
  if (ext != "ts" && ext != "svg" && code(name)) return FileKind.Code
  return when (ext) {
    "jpg", "jpeg", "avif", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg",
    in com.local.filemanager.data.rawExtensions -> FileKind.Image
    "mp3", "wav", "flac", "aac", "ogg", "oga", "opus", "m4a", "m4b", "wma", "amr", "mid", "midi", "awb" -> FileKind.Audio
    "mp4", "mkv", "avi", "mov", "webm", "3gp", "3g2", "m4v", "flv", "wmv", "mpg", "mpeg", "ts", "m2ts", "mts" -> FileKind.Video
    "txt", "md", "log", "rtf", "text", "markdown", "rst", "env", "cfg" -> FileKind.Text
    "csv", "xls", "xlsx", "ods" -> FileKind.Spreadsheet
    "ppt", "pptx", "odp" -> FileKind.Presentation
    "doc", "docx", "odt", "pdf", "epub", "html", "htm" -> FileKind.Document
    "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "jar", "cab", "deb", "rpm", "zst",
    "lz4", "cpio", "ar", "xar", "lha", "lzh", "lzma", "aar", "fxv" -> FileKind.Archive
    "apk", "xapk", "apks" -> FileKind.Apk
    else -> FileKind.Other
  }
}

@Composable
fun FileRowIcon(modifier: Modifier = Modifier, kind: FileKind = FileKind.Other) {
  if (LocalAqua.current) {
    AquaIcon(when (kind) {
      FileKind.Image -> "image"
      FileKind.Audio -> "audio"
      FileKind.Video -> "video"
      FileKind.Document, FileKind.Presentation -> "pdf"
      FileKind.Apk -> "apps"
      FileKind.Archive -> "archive"
      else -> "text"
    }, modifier.size(42.dp))
    return
  }
  if (LocalXmb.current) {
    val art = when (kind) {
      FileKind.Image -> R.drawable.xmb_photo
      FileKind.Audio -> R.drawable.xmb_music
      FileKind.Video -> R.drawable.xmb_video
      FileKind.Apk -> R.drawable.xmb_game
      FileKind.Archive -> R.drawable.xmb_savedata
      FileKind.Code -> R.drawable.xmb_browser
      FileKind.Text, FileKind.Document, FileKind.Spreadsheet, FileKind.Presentation -> R.drawable.xmb_playlist
      FileKind.Other -> {
        com.local.filemanager.ui.theme.Emblem(Icons.AutoMirrored.Rounded.InsertDriveFile, modifier.size(42.dp).padding(6.dp))
        return
      }
    }
    Symbol(art, modifier.size(44.dp))
    return
  }
  if (LocalDots.current) {
    val glyph = when (kind) {
      FileKind.Image -> Doticon.Images
      FileKind.Audio -> Doticon.Audio
      FileKind.Video -> Doticon.Video
      FileKind.Document, FileKind.Other -> Doticon.Document
      FileKind.Apk -> Doticon.Apps
      else -> null
    }
    if (glyph != null) {
      Glyph(glyph, modifier.size(40.dp).padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
      return
    }
  }
  val symbol = when (kind) {
    FileKind.Code -> Icons.Rounded.Code
    FileKind.Image -> Icons.Rounded.Image
    FileKind.Audio -> Icons.Rounded.AudioFile
    FileKind.Video -> Icons.Rounded.VideoFile
    FileKind.Document -> Icons.Rounded.Description
    FileKind.Text -> Icons.AutoMirrored.Rounded.TextSnippet
    FileKind.Spreadsheet -> Icons.Rounded.TableChart
    FileKind.Presentation -> Icons.Rounded.Slideshow
    FileKind.Archive -> Icons.Rounded.FolderZip
    FileKind.Apk -> Icons.Rounded.Android
    FileKind.Other -> Icons.AutoMirrored.Rounded.InsertDriveFile
  }
  if (LocalAero.current) {
    AeroIcon(if (kind == FileKind.Document) "Article" else symbol.name, modifier.size(40.dp))
  } else if (LocalGlass.current) {
    Icon(symbol, null, modifier.size(40.dp).padding(2.dp), MaterialTheme.colorScheme.primary)
  } else if (com.local.filemanager.ui.theme.LocalMetro.current) {
    Box(modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
      Icon(symbol, null, Modifier.fillMaxSize(.6f), MaterialTheme.colorScheme.onSurface)
    }
  } else Icon(symbol, null, modifier.size(40.dp).padding(2.dp), MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun CategoryGlyph(category: AnalysisCategory, modifier: Modifier = Modifier.size(18.dp)) {
  val symbol = when (category) {
    AnalysisCategory.Images -> Icons.Rounded.PhotoLibrary
    AnalysisCategory.Videos -> Icons.Rounded.VideoLibrary
    AnalysisCategory.Audio -> Icons.Rounded.MusicNote
    AnalysisCategory.Documents -> Icons.Rounded.Description
    AnalysisCategory.Archives -> Icons.Rounded.FolderZip
    AnalysisCategory.Others -> Icons.Rounded.MoreHoriz
    AnalysisCategory.Apps -> Icons.Rounded.Apps
    AnalysisCategory.Apks -> Icons.Rounded.Android
  }
  Icon(symbol, null, modifier)
}

@Composable
fun MediaKindGlyph(kind: MediaKind, modifier: Modifier = Modifier.size(22.dp)) {
  val symbol = when (kind) {
    MediaKind.Image -> Icons.Rounded.PhotoLibrary
    MediaKind.Audio -> Icons.Rounded.MusicNote
    MediaKind.Video -> Icons.Rounded.VideoLibrary
  }
  Icon(symbol, null, modifier)
}

enum class MediaBadge { Camera, Folder, Chat, Play, Music, Generic }

@Composable
fun MediaBadgeGlyph(badge: MediaBadge, modifier: Modifier = Modifier.size(22.dp)) {
  val symbol = when (badge) {
    MediaBadge.Camera -> Icons.Rounded.CameraAlt
    MediaBadge.Folder -> Icons.Rounded.Folder
    MediaBadge.Generic -> Icons.Rounded.PhotoLibrary
    MediaBadge.Chat -> Icons.AutoMirrored.Rounded.Chat
    MediaBadge.Play -> Icons.Rounded.PlayCircle
    MediaBadge.Music -> Icons.Rounded.MusicNote
  }
  Icon(symbol, null, modifier.background(Color.Black.copy(alpha = 0.65f), CircleShape).padding(3.dp), Color.White)
}

@Composable
fun MenuGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Menu, null, modifier, tint)

@Composable
fun BackArrowGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  if (LocalXmb.current) Symbol(R.drawable.xmb_glyph_circle, modifier.size(25.dp))
  else if (LocalGlass.current) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, modifier.size(32.dp), tint)
  else Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier, tint)

@Composable
fun MoreGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  if (LocalXmb.current) Symbol(R.drawable.xmb_glyph_triangle, modifier.size(25.dp))
  else if (LocalGlass.current) Icon(Icons.Rounded.MoreHoriz, null, modifier, tint)
  else Icon(Icons.Rounded.MoreVert, null, modifier, tint)

@Composable
fun SearchGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  if (LocalXmb.current) Symbol(R.drawable.xmb_inet_search, modifier.size(36.dp))
  else Icon(Icons.Rounded.Search, null, modifier, tint)

@Composable
fun SortGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.AutoMirrored.Rounded.Sort, null, modifier, tint)

@Composable
fun CloseGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Close, null, modifier, tint)

@Composable
fun ChevronRightGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, modifier.size(18.dp), tint)

@Composable
fun HomeBreadcrumbIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.Home, null, modifier.size(24.dp))

@Composable
fun StorageCrumbIcon(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.PhoneAndroid, null, modifier.size(22.dp))

@Composable
fun UsagePieGlyph(modifier: Modifier = Modifier) =
  Icon(Icons.Rounded.PieChart, null, modifier.size(16.dp))
