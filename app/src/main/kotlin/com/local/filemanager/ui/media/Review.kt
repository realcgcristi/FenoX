package com.local.filemanager.ui.media

import com.local.filemanager.ui.home.AquaMeter
import android.net.Uri
import android.os.Build
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalOpaque
import com.local.filemanager.ui.theme.crystal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

internal fun FileEntry.reviewable() = !isDirectory && when (fileKindFor(name)) {
  FileKind.Image -> true
  FileKind.Video -> !name.endsWith(".ts", true)
  else -> false
}

private val FileEntry.video get() = fileKindFor(name) == FileKind.Video
private val FileEntry.cover get() = if (video) Cover.Video else Cover.Image
private data class Mark(val index: Int, val file: FileEntry, val identity: String)
private data class Outcome(val moved: List<TrashItem>, val skipped: Int, val restored: Int? = null)

@Composable
internal fun Review(files: List<FileEntry>, onClose: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var index by remember { mutableIntStateOf(0) }
  val marks = remember { mutableStateListOf<Mark>() }
  val excluded = remember { mutableStateMapOf<Int, Boolean>() }
  var summary by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var outcome by remember { mutableStateOf<Outcome?>(null) }
  val current = files.getOrNull(index)

  fun exit() {
    if (busy) return
    if (outcome != null || marks.size == excluded.size) onClose() else leaving = true
  }
  fun back() {
    if (busy) return
    if (summary && current != null) summary = false else exit()
  }
  fun undo() {
    if (busy || index == 0) return
    index--
    if (marks.lastOrNull()?.index == index) marks.removeAt(marks.lastIndex)
    excluded.remove(index)
    summary = false
  }
  fun apply() {
    if (busy) return
    val batch = marks.filterNot { it.index in excluded }
    busy = true
    scope.launch {
      val repo = FileRepository(context.applicationContext)
      outcome = withContext(Dispatchers.IO) {
        val moved = batch.mapNotNull { mark ->
          val path = mark.file.path
          if (TransferService.inUse(path) || mark.identity != stamp(path)) null
          else Trash.move(context, listOf(path)).singleOrNull()
        }
        val paths = moved.map { it.path }
        FileClipboard.prune(paths)
        repo.notifyFilesChanged(paths)
        Outcome(moved, batch.size - moved.size)
      }
      TransferService.changed()
      busy = false
    }
  }
  fun restore(result: Outcome) {
    if (busy) return
    busy = true
    scope.launch {
      val repo = FileRepository(context.applicationContext)
      outcome = withContext(Dispatchers.IO) {
        val restored = result.moved.mapNotNull { Trash.restore(context, it)?.path }
        repo.notifyFilesChanged(restored)
        result.copy(restored = restored.size)
      }
      TransferService.changed()
      busy = false
    }
  }
  Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    BackHandler { back() }
    val aqua = LocalAqua.current
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
      Column(
        Modifier.safeDrawingPadding().widthIn(max = 780.dp).fillMaxHeight().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val result = outcome
        if (aqua) Column {
          AquaTitle(stringResource(R.string.storage_review))
          AquaBar {
            AquaTool(R.string.properties_close, ::back, enabled = !busy) {
              Icon(if (summary && current != null && result == null) Icons.Rounded.ExpandMore else Icons.Rounded.Close, null)
            }
            Spacer(Modifier.weight(1f))
            if (!summary) TextButton(onClick = { summary = true }, enabled = marks.isNotEmpty()) {
              Text(stringResource(R.string.review_marked, marks.size - excluded.size))
            }
          }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = ::back, modifier = Modifier.crystal(), enabled = !busy) {
            Icon(if (summary && current != null && result == null) Icons.Rounded.ExpandMore else Icons.Rounded.Close,
              stringResource(R.string.properties_close))
          }
          Text(
            stringResource(R.string.storage_review), Modifier.padding(horizontal = 10.dp).weight(1f),
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
          )
          if (!summary) {
            TextButton(onClick = { summary = true }, modifier = Modifier.crystal(), enabled = marks.isNotEmpty()) {
              Text(stringResource(R.string.review_marked, marks.size - excluded.size))
            }
          }
        }
        when {
          busy -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
          result != null -> {
            Spacer(Modifier.weight(1f))
            Icon(if (result.skipped == 0) Icons.Rounded.CheckCircle else Icons.Rounded.Info, null, Modifier.size(56.dp))
            Text(
              stringResource(if (result.restored == null) R.string.review_moved else R.string.review_restored,
                result.restored ?: result.moved.size),
              style = MaterialTheme.typography.headlineSmall,
            )
            if (result.skipped > 0) Text(stringResource(R.string.storage_skipped, result.skipped))
            if (result.restored != null && result.restored != result.moved.size) {
              Text(stringResource(R.string.bin_undo_failed, result.moved.size - result.restored))
            }
            Spacer(Modifier.weight(1f))
            if (result.restored == null && result.moved.isNotEmpty()) {
              OutlinedButton(onClick = { restore(result) }, modifier = Modifier.fillMaxWidth().crystal()) {
                Text(stringResource(R.string.editor_undo))
              }
            }
            ActionButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
              Text(stringResource(R.string.review_done))
            }
          }
          summary && marks.isEmpty() -> {
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(56.dp))
            Text(stringResource(R.string.review_finish), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = ::undo, modifier = Modifier.fillMaxWidth().crystal()) {
              Text(stringResource(R.string.editor_undo))
            }
            ActionButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
              Text(stringResource(R.string.review_done))
            }
          }
          summary || current == null -> {
            val chosen = marks.filterNot { it.index in excluded }
            Text(stringResource(R.string.review_pending), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.review_note), style = MaterialTheme.typography.bodyMedium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              items(marks, key = { it.index }) { mark ->
                val selected = mark.index !in excluded
                Row(
                  Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainer).crystal(MaterialTheme.shapes.large)
                    .toggleable(selected, role = Role.Checkbox) {
                      if (it) excluded.remove(mark.index) else excluded[mark.index] = true
                    }.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  val thumb by produceState<ImageBitmap?>(null, mark) {
                    value = ThumbnailLoader.load(context, mark.file, 160, mark.file.cover)
                  }
                  Box(Modifier.size(54.dp).clip(MaterialTheme.shapes.medium)) {
                    thumb?.let { Image(it, null, Modifier.fillMaxSize()) }
                  }
                  Column(Modifier.weight(1f)) {
                    Text(mark.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(mark.file.path, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  Checkbox(checked = selected, onCheckedChange = null)
                }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              if (index > 0) OutlinedButton(onClick = ::undo, modifier = Modifier.crystal()) {
                Text(stringResource(R.string.editor_undo))
              }
              if (current != null) TextButton(onClick = { summary = false }) { Text(stringResource(R.string.review_continue)) }
            }
            if (chosen.isNotEmpty()) {
              ActionButton(onClick = ::apply, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.bin_move) + " (${chosen.size}) · " + formatSize(chosen.sumOf { it.file.sizeBytes }))
              }
            } else {
              ActionButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
            }
          }
          else -> {
            if (aqua) AquaMeter(index.toLong(), files.size.toLong()) else LinearProgressIndicator(
              progress = { index.toFloat() / files.size }, modifier = Modifier.fillMaxWidth(),
            )
            key(current.path) {
              Card(current, files.getOrNull(index + 1), index, files.size, ::undo) { identity ->
                if (identity != null) marks.add(Mark(index, current, identity))
                index++
                if (index == files.size) summary = true
              }
            }
          }
        }
      }
    }
    if (leaving) AlertDialog(
      onDismissRequest = { leaving = false },
      title = { Text(stringResource(R.string.review_leave)) },
      text = { Text(stringResource(R.string.review_later)) },
      confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.editor_discard)) } },
      dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.review_continue)) } },
    )
  }
}

@Composable
private fun ColumnScope.Card(
  file: FileEntry, next: FileEntry?, index: Int, count: Int, undo: () -> Unit, choose: (String?) -> Unit,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
  var identity by remember { mutableStateOf<String?>(null) }
  var loaded by remember { mutableStateOf(false) }
  var playable by remember { mutableStateOf(false) }
  var width by remember { mutableFloatStateOf(1f) }
  var drag by remember { mutableFloatStateOf(0f) }
  var sliding by remember { mutableStateOf(false) }
  LaunchedEffect(file) {
    val before = withContext(Dispatchers.IO) {
      val source = File(file.path)
      if (source.isFile && source.length() == file.sizeBytes &&
        source.lastModified() / 1000 == file.lastModified / 1000 && source.canonicalFile == source
      ) stamp(file.path) else null
    }
    thumb = ThumbnailLoader.load(context, file, 1440, file.cover)
    identity = before
    loaded = true
    if (next != null) ThumbnailLoader.load(context, next, 1440, next.cover)
  }
  val ready = identity != null && (thumb != null || playable)
  val canMark by rememberUpdatedState(ready)
  fun slide(choice: Int) {
    if (sliding) return
    sliding = true
    scope.launch {
      val end = choice * width * 1.15f
      Animatable(drag).animateTo(end, spring(if (choice == 0) 0.78f else 1f, 590f)) { drag = value }
      if (choice == 0) sliding = false else choose(if (choice < 0) identity else null)
    }
  }

  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) {
      Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(listOfNotNull(File(file.path).parentFile?.name, formatSize(file.sizeBytes)).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(stringResource(R.string.review_position, index + 1, count), style = MaterialTheme.typography.labelLarge)
  }
  Box(
    Modifier.weight(1f).fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1).toFloat() }
      .pointerInput(file) {
        detectHorizontalDragGestures(
          onDragCancel = { slide(0) },
          onDragEnd = {
            slide(when {
              drag > width * .23f -> 1
              drag < -width * .23f && canMark -> -1
              else -> 0
            })
          },
        ) { change, amount ->
          if (!sliding) {
            change.consume()
            val past = abs(drag) > width * .23f
            drag = (drag + amount).coerceIn(if (canMark) -width else -width * .12f, width)
            if (!past && abs(drag) > width * .23f) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          }
        }
      }, contentAlignment = Alignment.Center,
  ) {
    if (abs(drag) > width * .08f) {
      val keep = drag > 0
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (keep) Icons.Rounded.CheckCircle else Icons.Rounded.DeleteOutline, null, Modifier.size(42.dp))
        Text(stringResource(if (keep) R.string.review_keep else R.string.trash))
      }
    }
    Box(
      Modifier.fillMaxSize().graphicsLayer {
        translationX = drag
        rotationZ = drag / width * 7f
      }.clip(RoundedCornerShape(if (LocalAqua.current) 3.dp else 28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
      contentAlignment = Alignment.Center,
    ) {
      val image = thumb
      if (image != null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !LocalOpaque.current && !file.video) {
          Image(image, null, Modifier.fillMaxSize().blur(30.dp), contentScale = ContentScale.Crop, alpha = .34f)
        }
        Image(image, file.name, Modifier.fillMaxSize())
      } else if (!loaded) CircularProgressIndicator()
      else if (!playable) Text(stringResource(R.string.review_failed))
      if (file.video) Movie(file) { playable = true }
      if (abs(drag) > width * .1f) {
        val keep = drag > 0
        Surface(
          modifier = Modifier.align(if (keep) Alignment.TopStart else Alignment.TopEnd).padding(18.dp),
          color = MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.extraLarge,
        ) {
          Text(stringResource(if (keep) R.string.review_keep else R.string.trash),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.titleLarge)
        }
      }
    }
  }
  Text(stringResource(if (index == 0) R.string.review_hint else R.string.review_later),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    OutlinedButton(
      onClick = { slide(-1) }, enabled = ready && !sliding,
      modifier = Modifier.weight(1f).heightIn(min = 54.dp).crystal(),
      contentPadding = PaddingValues(8.dp),
    ) {
      Icon(Icons.Rounded.DeleteOutline, null)
      Spacer(Modifier.width(6.dp))
      Text(stringResource(R.string.trash))
    }
    IconButton(onClick = undo, enabled = index > 0 && !sliding, modifier = Modifier.crystal()) {
      Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
    }
    ActionButton(onClick = { slide(1) }, enabled = !sliding, modifier = Modifier.weight(1f).heightIn(min = 54.dp)) {
      Icon(Icons.Rounded.Check, null)
      Spacer(Modifier.width(6.dp))
      Text(stringResource(R.string.review_keep))
    }
  }
}

@Composable
private fun BoxScope.Movie(file: FileEntry, onReady: () -> Unit) {
  val context = LocalContext.current
  var ratio by remember { mutableFloatStateOf(1f) }
  var visible by remember { mutableStateOf(false) }
  var playing by remember { mutableStateOf(true) }
  var muted by remember { mutableStateOf(true) }
  val player = remember {
    ExoPlayer.Builder(context.applicationContext).build().apply {
      volume = 0f
      repeatMode = Player.REPEAT_MODE_ONE
      addListener(object : Player.Listener {
        override fun onVideoSizeChanged(size: VideoSize) {
          if (size.height > 0 && size.width > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
        }
        override fun onRenderedFirstFrame() {
          visible = true
          onReady()
        }
      })
      setMediaItem(MediaItem.fromUri(Uri.fromFile(File(file.path))))
      prepare()
    }
  }
  DisposableEffect(player) { onDispose { player.release() } }
  LifecycleResumeEffect(player, playing) {
    player.playWhenReady = playing
    onPauseOrDispose { player.pause() }
  }
  AndroidView(
    factory = { TextureView(it).also(player::setVideoTextureView) },
    modifier = Modifier.aspectRatio(ratio).graphicsLayer { alpha = if (visible) 1f else 0f },
  )
  if (visible) Row(
    Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(50))
      .background(Color.Black.copy(alpha = .64f)).crystal(dark = true),
  ) {
    IconButton(onClick = { playing = !playing }) {
      Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        stringResource(if (playing) R.string.player_pause else R.string.player_play), tint = Color.White)
    }
    IconButton(onClick = {
      muted = !muted
      player.volume = if (muted) 0f else 1f
    }) {
      Icon(if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
        stringResource(if (muted) R.string.video_unmute else R.string.video_mute), tint = Color.White)
    }
  }
}
