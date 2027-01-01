package com.local.filemanager.ui.home

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.LocalMotion
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun covers(context: Context, kind: Cover): List<FileEntry> {
  val uri = when (kind) {
    Cover.Image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    Cover.Audio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
  }
  val root = Environment.getExternalStorageDirectory()
  val columns = arrayOf(MediaStore.MediaColumns.DATA)
  val files = mutableListOf<FileEntry>()
  context.contentResolver.query(uri, columns, playable(uri), null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")?.use {
    var checked = 0
    while (files.size < 18 && checked++ < 120 && it.moveToNext()) {
      val path = it.getString(0) ?: continue
      val file = File(path)
      if (!file.startsWith(root) || "/." in path || Trash.reserved(path) || FileOperations.staging(path)) continue
      if (file.canonicalFile == file && file.isFile && file.canRead())
        files.add(FileEntry(file.name, path, false, file.length(), file.lastModified()))
    }
  }
  return files
}

@Composable
private fun CoverArt(kind: Cover, modifier: Modifier) {
  val material = Brush.linearGradient(listOf(Color(0xff565659), Color(0xff101011), Color(0xff252527)))
  Box(modifier.background(material).border(1.dp, Color(0xff858586)), contentAlignment = Alignment.Center) {
    val art = when (kind) {
      Cover.Image -> Manila.camera
      Cover.Audio -> Manila.music
      else -> Icons.Filled.Movie
    }
    Silver(art, null, true, Modifier.fillMaxSize(.5f))
  }
}

@Composable
private fun Sleeve(entry: FileEntry, kind: Cover, modifier: Modifier) {
  val context = LocalContext.current
  val cover by produceState<ImageBitmap?>(null, entry) {
    value = ThumbnailLoader.load(context.applicationContext, entry, 540, kind)
  }
  Box(modifier.background(if (kind == Cover.Audio) Color(0xff181818) else Color.White)
    .padding(if (kind == Cover.Audio) 1.dp else 5.dp), contentAlignment = Alignment.Center) {
    val bitmap = cover
    if (bitmap == null) {
      CoverArt(kind, Modifier.fillMaxSize())
    } else Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    if (kind == Cover.Audio) Spacer(Modifier.matchParentSize().background(Brush.linearGradient(
      0f to Color.White.copy(.22f), .38f to Color.White.copy(.055f), .385f to Color.Transparent, 1f to Color.Transparent)))
  }
}

@Composable
private fun Button(art: ImageVector, label: Int, action: () -> Unit) {
  Box(Modifier.size(49.dp).clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(4.dp)).senseGlass(), contentAlignment = Alignment.Center) {
      Icon(art, stringResource(label), Modifier.size(26.dp), tint = Color.White)
    }
  }
}

@Composable
internal fun SenseAlbum(
  link: HomeLink, enabled: Boolean, launch: ((FileEntry, List<FileEntry>) -> Unit)?, landscape: Boolean,
) {
  val context = LocalContext.current.applicationContext
  val motion = LocalMotion.current
  val kind = when (link.category) {
    HomeCategory.Audio -> Cover.Audio
    HomeCategory.Images -> Cover.Image
    else -> Cover.Video
  }
  var revision by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  val entries by produceState<List<FileEntry>>(emptyList(), enabled, revision, kind) {
    if (enabled && launch != null) {
      delay(120)
      value = withContext(Dispatchers.IO) { runCatching { covers(context, kind) }.getOrDefault(emptyList()) }
    } else value = emptyList()
  }
  val files = entries
  var index by rememberSaveable(kind) { mutableIntStateOf(0) }
  val at = if (files.isEmpty()) 0 else index.mod(files.size)
  val entry = files.getOrNull(at)
  fun change(by: Int) {
    if (files.isNotEmpty()) index = (at + by).mod(files.size)
  }
  fun open() {
    if (entry == null || launch == null) link.open() else launch(entry, files)
  }
  val frame: @Composable (Modifier) -> Unit = { modifier ->
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
      BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().pointerInput(files, at) {
        var dy = 0f
        detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = {
          if (kotlin.math.abs(dy) > 24.dp.toPx()) change(if (dy < 0) 1 else -1)
        }) { event, delta -> event.consume(); dy += delta }
      }.clickable(role = Role.Button, onClickLabel = entry?.name ?: link.title, onClick = ::open),
        contentAlignment = Alignment.Center) {
        val depth = minOf(maxWidth, maxHeight, 395.dp)
        if (entry == null) {
          CoverArt(kind, Modifier.size(depth * .69f).graphicsLayer {
            cameraDistance = 11 * density
            rotationY = if (kind == Cover.Audio) -32f else 17f
            rotationZ = if (kind == Cover.Audio) 0f else 4f
          })
        } else {
          val size = depth * .78f
          val album = kind == Cover.Audio
          for (offset in minOf(2, files.lastIndex) downTo 1) {
            val behind = files[(at + offset) % files.size]
            val shrink = 1f - .19f * offset
            Sleeve(behind, kind, Modifier.size(size * shrink)
              .offset(x = depth * (-.125f * offset), y = depth * (.067f * offset)).graphicsLayer {
                cameraDistance = 11 * density
                rotationY = if (album) -47f else 17f
                rotationZ = if (album) 0f else -9f * offset
                alpha = 1f - .2f * offset
              })
          }
          AnimatedContent(entry, transitionSpec = {
            if (!motion) EnterTransition.None togetherWith ExitTransition.None else {
              val next = files.indexOf(targetState) > files.indexOf(initialState)
              (slideInVertically(tween(265)) { if (next) it / 6 else -it / 6 } + fadeIn(tween(170)) +
                scaleIn(tween(240), initialScale = .85f)) togetherWith
                (slideOutVertically(tween(190)) { if (next) -it else it } + fadeOut(tween(155)))
            }
          }, label = "media") { current ->
            Sleeve(current, kind, Modifier.size(size).offset(x = depth * .06f).graphicsLayer {
              cameraDistance = 11 * density
              rotationY = if (album) -32f else 19f
              rotationZ = if (album) 0f else 4f
            })
          }
        }
      }
      if (entry != null) Column(Modifier.padding(end = if (landscape) 0.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (files.size > 1) Button(Icons.Filled.KeyboardArrowUp, R.string.quick_previous) { change(-1) }
        Button(if (kind == Cover.Image) Icons.Filled.Fullscreen else Icons.Filled.PlayArrow,
          if (kind == Cover.Image) R.string.quick_open else R.string.player_play, ::open)
        if (files.size > 1) Button(Icons.Filled.KeyboardArrowDown, R.string.quick_next) { change(1) }
      }
    }
  }
  val details: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Text(entry?.name ?: link.title, Modifier.fillMaxWidth().clickable(onClick = ::open).senseRule().padding(vertical = 9.dp),
        style = senseBody, color = Color.White, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, textAlign = TextAlign.Center)
      val detail = if (entry == null) link.detail else
        (at + 1).toString() + " / " + files.size + "   ·   " + formatSize(entry.sizeBytes)
      Text(detail, Modifier.padding(vertical = 10.dp), style = senseCaption, color = Color.LightGray)
    }
  }
  if (landscape) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
      frame(Modifier.weight(1.35f))
      Box(Modifier.weight(1f)) { details() }
    }
  } else {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
      frame(Modifier.fillMaxWidth().weight(1f))
      details()
    }
  }
}
