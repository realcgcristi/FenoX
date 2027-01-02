package com.local.filemanager.ui.icons

import android.net.Uri
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.local.filemanager.ui.theme.LocalMetro
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import com.local.filemanager.data.SettingsStore
import androidx.compose.runtime.collectAsState
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.Cover
import com.local.filemanager.data.bit
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.entry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.ThumbnailLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun cover(name: String, kind: FileKind = fileKindFor(name)): Cover? = when {
  kind == FileKind.Image -> Cover.Image
  kind == FileKind.Video -> Cover.Video
  kind == FileKind.Audio -> Cover.Audio
  name.endsWith(".pdf", true) -> Cover.Pdf
  name.endsWith(".apk", true) -> Cover.Apk
  else -> null
}

private val folders = Dispatchers.IO.limitedParallelism(2)

data class FolderPreview(val count: Int?, val files: List<FileEntry> = emptyList())

@Composable
fun rememberFolder(entry: FileEntry, hidden: Boolean, revision: Int): FolderPreview {
  val settings = SettingsStore.get(LocalContext.current)
  val masks by settings.previewRules.collectAsState()
  val omitted by settings.omissions.collectAsState()
  var folder by remember(entry, hidden, revision, masks, omitted) { mutableStateOf(FolderPreview(entry.itemCount)) }
  if (!LocalInspectionMode.current) LaunchedEffect(entry, hidden, revision, masks, omitted) {
    folder = withContext(folders) {
      val names = runCatching {
        if (OsConstants.S_ISDIR(Os.lstat(entry.path).st_mode)) File(entry.path).list() else null
      }.getOrNull() ?: return@withContext FolderPreview(null)
      val files = mutableListOf<FileEntry>()
      var count = 0
      for (name in names) {
        ensureActive()
        if (name.startsWith('.') && (!hidden || FileOperations.staging(File(entry.path, name).path))) continue
        val path = File(entry.path, name).path
        if (settings.omitted(path)) continue
        count++
        if (files.size == 3) continue
        val kind = cover(name) ?: continue
        if (settings.mask(path) and kind.bit != 0) continue
        val stat = runCatching { Os.lstat(path) }.getOrNull() ?: continue
        if (OsConstants.S_ISREG(stat.st_mode) && stat.st_size > 0) {
          files += stat.entry(name, path)
        }
      }
      FolderPreview(count, files)
    }
  }
  return folder
}

@Composable
fun FolderThumbnail(folder: FolderPreview?, modifier: Modifier, badge: FolderBadge) {
  val context = LocalContext.current
  val skin = LocalConsole.current
  if (skin != null && skin.custom) return StudioIcon(skin, "folder", modifier)
  if (LocalConsole.current == Style.Beos) return BeIcon("folder", modifier)
  if (LocalConsole.current == Style.Mobile65) return Mobile65Icon("folder", modifier)
  if (LocalConsole.current == Style.S60) return S60Icon("folder", modifier)
  if (LocalConsole.current == Style.Newton) return NewtonIcon("folder", modifier)
  val settings = SettingsStore.get(context)
  val masks by settings.previewRules.collectAsState()
  val files = remember(folder, masks) { folder?.files.orEmpty().filter {
    settings.mask(it.path) and (cover(it.name)?.bit ?: 0) == 0
  } }
  var size by remember { mutableIntStateOf(0) }
  var bitmap by remember(files, size) { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(files, size) {
    if (size > 0) {
      bitmap = files.firstNotNullOfOrNull { file ->
        cover(file.name)?.let { ThumbnailLoader.load(context, file, size, it) }
      }
    }
  }
  Box(modifier.onSizeChanged { size = it.width.coerceAtMost(256) }, contentAlignment = Alignment.Center) {
    val image = bitmap
    if (image != null && LocalAero.current) {
      AeroInsert(image)
      return@Box
    }
    FolderRowIcon(Modifier.fillMaxSize(), if (image == null) badge else FolderBadge.None)
    if (image != null) {
      val shape = RoundedCornerShape(14)
      Image(
        image, null,
        Modifier.offset(y = 2.dp).fillMaxWidth(0.66f).aspectRatio(1.48f)
          .border(1.dp, MaterialTheme.colorScheme.onPrimary, shape).clip(shape),
        contentScale = ContentScale.Crop,
      )
    }
  }
}

@Composable
fun Thumbnail(entry: FileEntry, modifier: Modifier) {
  val kind = remember(entry.name) { fileKindFor(entry.name) }
  val settings = SettingsStore.get(LocalContext.current)
  val masks by settings.previewRules.collectAsState()
  val cover = remember(entry.path, kind, masks) { cover(entry.name, kind)?.takeIf { settings.mask(entry.path) and it.bit == 0 } }
  if (cover == null || entry.sizeBytes == 0L || LocalInspectionMode.current) {
    Box(modifier, contentAlignment = Alignment.Center) {
      FileRowIcon(if (LocalMetro.current || LocalAero.current || LocalAqua.current) Modifier.fillMaxSize() else Modifier.size(56.dp), kind)
    }
    return
  }

  val context = LocalContext.current
  var size by remember { mutableIntStateOf(0) }
  val key = ThumbnailLoader.cacheKey(entry, size)
  var bitmap by remember(key) { mutableStateOf(ThumbnailLoader.cached(key)) }
  LaunchedEffect(key) {
    if (size > 0 && bitmap == null) bitmap = ThumbnailLoader.load(context, entry, size, cover)
  }
  Preview(kind, bitmap, modifier.size(40.dp).onSizeChanged { size = maxOf(it.width, it.height).coerceAtMost(512) })
}

@Composable
fun Thumbnail(uri: Uri, name: String, mime: String?, modified: Long, bytes: Long?, providerOnly: Boolean = false) {
  val kind = remember(name, mime) {
    when (mime?.substringBefore('/')) {
      "image" -> FileKind.Image
      "video" -> FileKind.Video
      "audio" -> FileKind.Audio
      else -> fileKindFor(name)
    }
  }
  val cover = if (mime == "application/pdf") Cover.Pdf else cover(name, kind)
  if ((!providerOnly && cover == null) || LocalInspectionMode.current) {
    FileRowIcon(if (LocalMetro.current || LocalAqua.current) Modifier.fillMaxSize() else Modifier, kind)
    return
  }
  val context = LocalContext.current
  val size = with(LocalDensity.current) { 40.dp.roundToPx() }
  val key = ThumbnailLoader.cacheKey("$uri#$modified:$bytes", size)
  var bitmap by remember(key) { mutableStateOf(ThumbnailLoader.cached(key)) }
  LaunchedEffect(key) {
    if (bitmap == null) bitmap = ThumbnailLoader.load(context, uri.toString(), size, key, providerOnly, cover)
  }
  Preview(kind, bitmap, Modifier.size(40.dp))
}

@Composable
private fun Preview(kind: FileKind, preview: ImageBitmap?, modifier: Modifier) {
  Box(modifier, contentAlignment = Alignment.Center) {
    if (preview == null) {
      FileRowIcon(kind = kind)
    } else {
      val glass = LocalGlass.current
      val newton = LocalConsole.current == Style.Newton
      val page = kind == FileKind.Document
      val aero = LocalAero.current || LocalAqua.current
      val shape = RoundedCornerShape(if (LocalMetro.current || aero) 0 else if (page) 6 else 20)
      val frame = when {
        page -> {
          val ratio = preview.width.toFloat() / preview.height
          val fit = if (ratio > 1f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()
          fit.aspectRatio(ratio).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        }
        newton -> Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outline)
        aero && kind != FileKind.Apk -> Modifier.fillMaxSize().border(1.dp, Color(0xFF718A9B))
          .padding(1.dp).border(2.dp, Color.White)
        glass -> Modifier.fillMaxSize().border(1.dp, Color.White.copy(0.52f), shape)
        else -> Modifier.fillMaxSize()
      }
      Image(
        bitmap = preview,
        contentDescription = null,
        modifier = frame.clip(shape),
        colorFilter = if (newton) lcd else null,
        contentScale = if (kind == FileKind.Document || kind == FileKind.Apk) ContentScale.Fit else ContentScale.Crop,
      )
      if (kind == FileKind.Video) {
        Icon(
          Icons.Rounded.PlayArrow,
          null,
          Modifier.align(Alignment.BottomEnd).padding(3.dp).size(16.dp)
            .then(if (glass) Modifier.crystal(dark = true) else Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape))
            .padding(1.dp),
          Color.White,
        )
      }
    }
  }
}
