package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.SoundTrack
import com.local.filemanager.data.Undo
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.mediaPlayer
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*

internal data class Cut(val start: Long, val end: Long) {
  val length get() = end - start
  fun media(file: File): MediaItem = MediaItem.Builder().setUri(Uri.fromFile(file)).setClippingConfiguration(
    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()).build()
}

internal data class Footage(val original: StorageItem, val file: File, val length: Long, val audio: Boolean)
private val thumbnails = Dispatchers.IO.limitedParallelism(1)

@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun FileRepository.exportCuts(
  movie: Footage, cuts: List<Cut>, suffix: String, soundtrack: File? = null,
  unchanged: () -> Boolean = { true }, progress: (Int) -> Unit,
): File {
  val source = movie.file
  val name = source.nameWithoutExtension + suffix + ".mp4"
  return mediaCopy(checkNotNull(source.parentFile), name, {
    movie.original.matches() && !TransferService.inUse(source.path) && unchanged()
  }) { stage ->
    withContext(Dispatchers.Main.immediate) {
      val completed = CompletableDeferred<Unit>()
      val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object : Transformer.Listener {
          override fun onCompleted(composition: Composition, exportResult: ExportResult) {
            completed.complete(Unit)
          }
          override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
            completed.completeExceptionally(exportException)
          }
        }).build()
      val items = cuts.map { EditedMediaItem.Builder(it.media(source)).setRemoveAudio(soundtrack != null).build() }
      try {
        if (soundtrack != null) {
          val audio = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(soundtrack))).setRemoveVideo(true).build()
          val video = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItems(items).build()
          val sound = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItems(listOf(audio)).build()
          transformer.start(Composition.Builder(listOf(video, sound)).build(), stage.path)
        } else if (items.size == 1) transformer.start(items.first(), stage.path)
        else {
          val tracks = if (movie.audio) setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO) else setOf(C.TRACK_TYPE_VIDEO)
          val sequence = EditedMediaItemSequence.Builder(tracks).addItems(items).build()
          transformer.start(Composition.Builder(listOf(sequence)).build(), stage.path)
        }
        val state = ProgressHolder()
        while (!completed.isCompleted) {
          if (transformer.getProgress(state) == Transformer.PROGRESS_STATE_AVAILABLE) progress(state.progress)
          delay(180)
        }
        completed.await()
      } finally {
        if (!completed.isCompleted) transformer.cancel()
      }
    }
    currentCoroutineContext().ensureActive()
    stage.inspect {
      check(extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
      if (movie.audio) check(extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
      val duration = checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
      check(duration > 0 && abs(duration - cuts.sumOf { it.length }) <= 450L + cuts.size * 90L)
    }
  }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun StoryPreview(movie: Footage, cuts: List<Cut>, track: SoundTrack? = null, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val player = remember(movie, cuts) { mediaPlayer(context).build() }
  var error by remember { mutableStateOf(false) }
  var index by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
  DisposableEffect(player) {
    player.addListener(object : Player.Listener {
      override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
        if (track != null && !player.audio(tracks, track)) {
          player.pause()
          error = true
        }
      }
      override fun onPlayerError(failure: PlaybackException) { error = true }
      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { index = player.currentMediaItemIndex }
    })
    player.setAudioAttributes(AudioAttributes.DEFAULT, true)
    player.setMediaItems(cuts.map { it.media(movie.file) })
    player.prepare()
    player.play()
    onDispose { player.release() }
  }
  BrowserSheet(stringResource(R.string.sync_preview), close) {
    AndroidView(factory = { PlayerView(it).apply { this.player = player; controllerShowTimeoutMs = 0 } },
      onRelease = { it.player = null }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    if (error) Detail(stringResource(R.string.player_video_error))
    cuts.getOrNull(index)?.let {
      Detail(stringResource(R.string.review_position, index + 1, cuts.size) + "   ·   " +
        timestamp(it.start) + " → " + timestamp(it.end))
    }
    com.local.filemanager.ui.browser.SheetDone(close)
  }
}

@Composable
private fun StripFrame(movie: Footage, position: Long, edge: Int, modifier: Modifier) {
  val image by produceState<ImageBitmap?>(null, movie, position) {
    delay(130)
    value = withContext(thumbnails) {
      runCatching {
        movie.file.inspect {
          val raw = frame(position, edge)
          val ratio = edge.toFloat() / maxOf(raw.height, raw.width)
          if (ratio >= 1f) raw.asImageBitmap() else try {
            Bitmap.createScaledBitmap(raw, maxOf(1, (raw.width * ratio).toInt()),
              maxOf(1, (raw.height * ratio).toInt()), true).asImageBitmap()
          } finally { raw.recycle() }
        }
      }.getOrNull()
    }
  }
  Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
    image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = if (edge < 200) ContentScale.Crop else ContentScale.Fit) }
  }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun Storyboard(entry: FileEntry, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val scope = rememberCoroutineScope()
  var movie by remember { mutableStateOf<Footage?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var joined by remember { mutableStateOf(false) }
  var selected by remember { mutableIntStateOf(0) }
  var preview by remember { mutableStateOf<List<Cut>?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  var percent by remember { mutableIntStateOf(0) }
  var saved by remember { mutableStateOf<List<File>?>(null) }
  val cuts = remember { mutableStateListOf<Cut>() }
  val list = rememberLazyListState()
  LaunchedEffect(entry.path) {
    try {
      val footage = withContext(Dispatchers.IO) {
        val original = repo.mediaInput(entry)
        val file = File(entry.path)
        file.inspect {
          check(extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
          val duration = checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
          check(duration in 100..Long.MAX_VALUE / 1000)
          Footage(original, file, duration, extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        }
      }
      cuts.add(Cut(0, minOf(10000L, footage.length)))
      movie = footage
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { error = R.string.viewer_failed }
  }
  fun run(source: Footage) {
    if (job != null) return
    val plan = if (joined) listOf(cuts.toList()) else cuts.map { listOf(it) }
    percent = 0
    error = 0
    job = scope.launch {
      val completed = mutableListOf<File>()
      try {
        withContext(Dispatchers.IO) {
          val history = Undo.Recorder(Undo.Kind.Copy)
          try {
            plan.forEachIndexed { index, batch ->
              ensureActive()
              val label = if (joined) "-joined" else "-" + (index + 1).toString().padStart(2, '0')
              val output = repo.exportCuts(source, batch, label) { percent = (index * 100 + it) / plan.size }
              completed += output
              history.add(source.file, output)
              percent = (index + 1) * 100 / plan.size
            }
          } finally { history.save(context) }
        }
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { error = R.string.video_save_error }
      finally {
        saved = completed.takeIf { it.isNotEmpty() }?.toList()
        job = null
      }
    }
  }
  fun dismiss() {
    val active = job
    if (active == null) close() else active.cancel()
  }
  val footage = movie
  val previewCuts = preview
  if (previewCuts != null && footage != null) {
    StoryPreview(footage, previewCuts) { preview = null }
    return
  }
  BrowserSheet(stringResource(R.string.video_storyboard), ::dismiss) {
    Detail(entry.name)
    if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    val exports = saved
    when {
      job != null -> {
        LoadingBar(Modifier.fillMaxWidth(), progress = { percent / 100f })
        Detail("$percent%")
      }
      exports != null -> {
        Detail(stringResource(R.string.editor_saved, exports.size.toString()))
        for (file in exports) Detail(file.path)
        PearlButton({ saved = null }) { Text(stringResource(R.string.player_back)) }
      }
      footage == null -> if (error == 0) LoadingBar(Modifier.fillMaxWidth())
      else -> {
        val range = cuts[selected]
        val length = footage.length
        var position by remember(selected) { mutableLongStateOf(range.start) }
        fun update(start: Long, end: Long, left: Boolean) {
          val a = start.coerceIn(0, length - 100)
          val b = end.coerceIn(a + 100, length)
          cuts[selected] = Cut(a, b)
          position = if (left) a else b - 1
        }
        Box(Modifier.fillMaxWidth().height(166.dp).clickable { preview = listOf(range) },
          contentAlignment = Alignment.Center) {
          StripFrame(footage, position.coerceIn(range.start, range.end - 1), 640, Modifier.fillMaxSize())
          Icon(Icons.Rounded.PlayCircle, stringResource(R.string.player_play), Modifier.size(49.dp), Color.White)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          for (left in listOf(true, false)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
              fun nudge(delta: Long) {
                if (left) update(minOf(range.start + delta, range.end - 100), range.end, true)
                else update(range.start, range.end + delta, false)
              }
              ToolButton({ nudge(-100) }) { Icon(Icons.Rounded.Remove, "−0.1 s") }
              Text(timestamp(if (left) range.start else range.end), style = MaterialTheme.typography.labelSmall,
                maxLines = 1, modifier = Modifier.weight(1f, fill = false))
              ToolButton({ nudge(100) }) { Icon(Icons.Rounded.Add, "+0.1 s") }
            }
          }
        }
        RangeSlider(value = range.start.toFloat()..range.end.toFloat(), valueRange = 0f..length.toFloat(),
          onValueChange = { value ->
            val start = value.start.toLong()
            val end = value.endInclusive.toLong()
            update(minOf(start, end - 100), end, start != range.start)
          }, modifier = Modifier.fillMaxWidth())
        StoryRows(footage, cuts, list, selected, { selected = it }, { preview = listOf(it) })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          PearlButton({
            val start = range.end.takeIf { length - it >= 100 } ?: 0L
            cuts += Cut(start, minOf(start + 10000, length))
            selected = cuts.lastIndex
            scope.launch { list.scrollToItem(selected) }
          }, Modifier.weight(1f), enabled = cuts.size < 32) {
            Icon(Icons.Rounded.Add, null)
            Text(stringResource(R.string.clip_add))
          }
          PearlButton({ preview = cuts.toList() }, Modifier.weight(1f)) {
            Text(stringResource(R.string.sync_preview) + " · " + formatDuration(cuts.sumOf { it.length }))
          }
        }
        if (cuts.size > 1) MediaSetting(R.string.clip_join, joined, { joined = it })
        ActionButton({ run(footage) }, Modifier.fillMaxWidth()) {
          Text(if (joined || cuts.size == 1) stringResource(R.string.editor_copy) else stringResource(R.string.images_save, cuts.size))
        }
      }
    }
    com.local.filemanager.ui.browser.SheetDone(::dismiss, job != null)
  }
}

@Composable
private fun StoryRows(
  movie: Footage, cuts: MutableList<Cut>, list: androidx.compose.foundation.lazy.LazyListState,
  selected: Int, select: (Int) -> Unit, preview: (Cut) -> Unit,
) {
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 188.dp), state = list) {
    itemsIndexed(cuts) { index, cut ->
      val background = if (selected == index) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
      fun move(to: Int) {
        cuts.add(to, cuts.removeAt(index))
        select(to)
      }
      Row(Modifier.fillMaxWidth().background(background).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable { select(index) }, verticalAlignment = Alignment.CenterVertically) {
          StripFrame(movie, cut.start, 140, Modifier.size(58.dp, 47.dp))
          Column(Modifier.padding(start = 5.dp)) {
            Text((index + 1).toString() + " · " + formatDuration(cut.length), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(cut.start) + " → " + formatDuration(cut.end), style = MaterialTheme.typography.bodySmall)
          }
        }
        ToolButton({ preview(cut) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.player_play)) }
        ToolButton({ move(index - 1) }, enabled = index > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_up)) }
        ToolButton({ move(index + 1) }, enabled = index < cuts.lastIndex) {
          Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_down))
        }
        ToolButton({
          cuts.removeAt(index)
          select(if (selected > index) selected - 1 else selected.coerceAtMost(cuts.lastIndex))
        }, enabled = cuts.size > 1) { Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.queue_remove)) }
      }
    }
  }
}
