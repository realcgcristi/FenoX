package com.local.filemanager.ui.icons

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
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
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.ThumbnailLoader

@Composable
fun Thumbnail(entry: FileEntry, modifier: Modifier) {
  val kind = remember(entry.name) { fileKindFor(entry.name) }
  val video = kind == FileKind.Video
  if ((!video && kind != FileKind.Image) || entry.sizeBytes == 0L || LocalInspectionMode.current) {
    Box(modifier, contentAlignment = Alignment.Center) {
      FileRowIcon(Modifier.size(56.dp), kind)
    }
    return
  }

  var size by remember { mutableIntStateOf(0) }
  val key = ThumbnailLoader.cacheKey(entry, size)
  var bitmap by remember(key) { mutableStateOf(ThumbnailLoader.cached(key)) }
  LaunchedEffect(key) {
    if (size > 0 && bitmap == null) bitmap = ThumbnailLoader.load(entry, size, video)
  }
  Preview(kind, bitmap, modifier.size(40.dp).onSizeChanged { size = maxOf(it.width, it.height).coerceAtMost(512) })
}

@Composable
fun Thumbnail(uri: Uri, name: String, mime: String?, modified: Long, bytes: Long?, providerOnly: Boolean = false) {
  val kind = remember(name, mime) {
    when (mime?.substringBefore('/')) {
      "image" -> FileKind.Image
      "video" -> FileKind.Video
      else -> fileKindFor(name)
    }
  }
  if ((kind != FileKind.Image && kind != FileKind.Video) || LocalInspectionMode.current) {
    FileRowIcon(kind = kind)
    return
  }
  val context = LocalContext.current
  val size = with(LocalDensity.current) { 40.dp.roundToPx() }
  val key = ThumbnailLoader.cacheKey("$uri#$modified:$bytes", size)
  var bitmap by remember(key) { mutableStateOf(ThumbnailLoader.cached(key)) }
  LaunchedEffect(key) {
    if (bitmap == null) bitmap = ThumbnailLoader.load(context, uri.toString(), size, key, providerOnly)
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
      val shape = RoundedCornerShape(20)
      val frame = if (glass) Modifier.border(1.dp, Color.White.copy(0.52f), shape) else Modifier
      Image(
        bitmap = preview,
        contentDescription = null,
        modifier = Modifier.fillMaxSize().then(frame).clip(shape),
        contentScale = ContentScale.Crop,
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
