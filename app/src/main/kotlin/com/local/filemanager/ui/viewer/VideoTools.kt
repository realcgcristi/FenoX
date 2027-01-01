package com.local.filemanager.ui.viewer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RotateRight
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.*
import androidx.media3.transformer.Composition
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.available
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

private class Oversize : Exception()
private data class Clip(
  val start: Long, val end: Long, val turns: Int = 0, val aspect: Aspect = Aspect.Original,
  val mute: Boolean = false, val audio: Boolean = false, val bytes: Long = 0,
) {
  val duration get() = end - start
  val rate get() = (bytes * 7600L / duration.coerceAtLeast(1L) - if (mute) 0 else 160000).coerceAtMost(60000000).toInt()
  val valid get() = duration > 0 && (audio || bytes == 0L || rate >= 96000)
}

internal inline fun <T> File.inspect(block: MediaMetadataRetriever.() -> T): T {
  val reader = MediaMetadataRetriever()
  try {
    reader.setDataSource(path)
    return reader.block()
  } finally { reader.release() }
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun Clip.export(context: Context, source: File, frames: Frames, status: (Int) -> Unit): File {
  val repo = FileRepository(context)
  val folder = checkNotNull(source.parentFile)
  require(folder.available(repo.root) && source.canonicalFile == source && !FileOperations.staging(source.path))
  val before = source.snapshot()
  val ext = if (audio) ".m4a" else "." + frames.type.ext
  val stage = File.createTempFile(".fenox-", ext, folder)
  try {
    if (frames.type != VideoOutput.Movie) {
      frames.export(source, stage, start, end, turns, aspect, status)
      val suffix = if (frames.type == VideoOutput.Frame) "-$start" else ""
      val copy = FileOperations.uniqueDestination(folder, source.nameWithoutExtension + suffix + ext, false)
      val job = currentCoroutineContext()
      job.ensureActive()
      Trash.transfer(stage, copy, false) { job.isActive && before.matches() && folder.available(repo.root) }
      repo.notifyFilesChanged(listOf(copy.path))
      return copy
    }
    val input = MediaItem.Builder().setUri(Uri.fromFile(source)).setClippingConfiguration(
      MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()).build()
    val effects = mutableListOf<Effect>()
    if (!audio) {
      if (turns != 0) effects += ScaleAndRotateTransformation.Builder().setRotationDegrees(270f * turns).build()
      if (aspect != Aspect.Original) effects += Presentation.createForAspectRatio(
        aspect.w.toFloat() / aspect.h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
      if (bytes > 0L) {
        val size = source.inspect {
          val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 720
          val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
          val angle = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
          if ((angle / 90 + turns) % 2 == 0) height else width
        }
        val cap = when { rate < 500000 -> 360; rate < 1400000 -> 540; rate < 4000000 -> 720; else -> 1080 }
        effects += Presentation.createForHeight(minOf(size, cap).coerceAtLeast(2) / 2 * 2)
      }
    }
    val edit = EditedMediaItem.Builder(input).setRemoveVideo(audio).setRemoveAudio(mute && !audio)
      .setEffects(Effects(emptyList(), effects)).build()
    var bitrate = rate
    for (attempt in 0..1) {
      withContext(Dispatchers.Main.immediate) {
        val complete = CompletableDeferred<Unit>()
        val builder = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
        if (!audio) builder.setVideoMimeType(MimeTypes.VIDEO_H264)
        if (!audio && bytes > 0L) builder.setEncoderFactory(
          DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
        val transformer = builder.addListener(object : Transformer.Listener {
          override fun onCompleted(composition: Composition, exportResult: ExportResult) {
            complete.complete(Unit)
          }
          override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
            complete.completeExceptionally(exportException)
          }
        }).build()
        try {
          transformer.start(edit, stage.path)
          val progress = ProgressHolder()
          while (!complete.isCompleted) {
            if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) status(progress.progress)
            delay(180)
          }
          complete.await()
        } finally {
          if (!complete.isCompleted) transformer.cancel()
        }
      }
      if (audio || bytes == 0L || stage.length() <= bytes) break
      if (attempt == 1) throw Oversize()
      bitrate = (bitrate * .88 * bytes / stage.length()).toInt().coerceAtLeast(96000)
      stage.outputStream().close()
    }
    currentCoroutineContext().ensureActive()
    stage.inspect {
      check((extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0)
      check((extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") == !audio)
      val sound = extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
      if (audio || mute) check(sound == audio)
    }
    val target = FileOperations.uniqueDestination(folder, source.nameWithoutExtension + ext, false)
    Trash.transfer(stage, target, false) { before.matches() && folder.available(repo.root) }
    repo.notifyFilesChanged(listOf(target.path))
    return target
  } finally {
    stage.delete()
  }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun VideoTools(file: File, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val info by produceState<Pair<Long, Boolean>?>(null, file) {
    value = withContext(Dispatchers.IO) {
      runCatching { file.inspect {
        (extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) to
          (extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
      } }.getOrDefault(0L to false)
    }
  }
  val length = info?.first ?: 0L
  var clip by remember(length) { mutableStateOf(Clip(0, length, mute = info?.second == false)) }
  var frames by remember(file) { mutableStateOf(Frames()) }
  val movie = frames.type == VideoOutput.Movie
  val singleFrame = frames.type == VideoOutput.Frame
  val gif = frames.type == VideoOutput.Gif
  val valid = if (movie) clip.valid else frames.valid(clip.duration)
  var target by remember { mutableStateOf("") }
  var position by remember { mutableLongStateOf(0) }
  var progress by remember { mutableIntStateOf(0) }
  var task by remember { mutableStateOf<Job?>(null) }
  var result by remember { mutableStateOf<File?>(null) }
  var failure by remember { mutableIntStateOf(0) }
  fun configure(next: Frames) {
    failure = 0
    val start = if (singleFrame) position else clip.start
    val previousEnd = if (singleFrame) length else clip.end
    val end = if (next.type == VideoOutput.Gif) minOf(previousEnd, start + next.maximum) else previousEnd
    frames = next
    position = start
    clip = clip.copy(start = start, end = maxOf(start + 1, end), audio = false)
  }
  val still by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file, position, clip.audio) {
    if (clip.audio) return@produceState
    delay(140)
    value = withContext(Dispatchers.IO) {
      runCatching { file.inspect { frame(position, 620) }.asImageBitmap() }.getOrNull()
    }
  }
  fun dismiss() {
    val active = task
    if (active == null) close() else active.cancel()
  }
  BrowserSheet(stringResource(R.string.video_tools), ::dismiss) {
    Detail(file.name + " · " + formatSize(file.length()))
    val saved = result
    when {
      saved != null -> {
        Detail(stringResource(R.string.editor_saved, saved.name) + " · " + formatSize(saved.length()))
        if (reveal != null) ActionButton({ close(); reveal(saved.path) }) { Text(stringResource(R.string.open_location)) }
      }
      info == null -> LoadingBar(Modifier.fillMaxWidth())
      length <= 0 -> Detail(stringResource(R.string.viewer_failed))
      task != null -> {
        LoadingBar(Modifier.fillMaxWidth())
        Detail("$progress%")
      }
      else -> {
        OutputMode({ configure(frames.copy(type = it)) }, frames.type)
        if (!clip.audio) still?.let { bitmap ->
          val turns = clip.turns
          val sideways = turns % 2 != 0
          val ratio = if (clip.aspect == Aspect.Original) {
            if (sideways) bitmap.height.toFloat() / bitmap.width else bitmap.width.toFloat() / bitmap.height
          } else clip.aspect.w.toFloat() / clip.aspect.h
          BoxWithConstraints(Modifier.fillMaxWidth().height(154.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            val width = minOf(maxWidth, maxHeight * ratio)
            val height = width / ratio
            Box(Modifier.size(width, height).graphicsLayer { this.clip = true }, contentAlignment = androidx.compose.ui.Alignment.Center) {
              Image(bitmap, null, Modifier.requiredSize(if (sideways) height else width, if (sideways) width else height)
                .graphicsLayer { rotationZ = 90f * turns }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            }
          }
        }
        if (singleFrame) {
          Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            PearlButton({ position = (position - 100).coerceAtLeast(0) }) { Text("−0.1 s") }
            Text(timestamp(position))
            PearlButton({ position = (position + 100).coerceAtMost(length - 1) }) { Text("+0.1 s") }
          }
          AquaSlider(position.toFloat(), { position = it.toLong().coerceIn(0, length - 1) },
            Modifier.fillMaxWidth(), valueRange = 0f..length.toFloat())
        } else {
          Detail(timestamp(clip.start) + "   →   " + timestamp(clip.end) + "   ·   " + formatDuration(clip.duration))
          RangeSlider(value = clip.start.toFloat()..clip.end.toFloat(), valueRange = 0f..length.toFloat(),
          onValueChange = { range ->
            var start = range.start.toLong().coerceIn(0L, length - 1)
            var end = range.endInclusive.toLong().coerceIn(start + 1, length)
            val left = start != clip.start
            if (gif && end - start > frames.maximum) {
              if (left) end = start + frames.maximum else start = end - frames.maximum
            }
            position = if (left) start else end - 1
            clip = clip.copy(start = start, end = end)
          }, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
          FrameSettings(frames, clip.duration, ::configure)
        }
        if (movie && info?.second == true) {
          MediaSetting(R.string.video_extract, clip.audio, { clip = clip.copy(audio = it, mute = false) })
          if (!clip.audio) MediaSetting(R.string.video_mute, clip.mute, { clip = clip.copy(mute = it) })
        }
        if (!clip.audio) {
          Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PearlButton({ clip = clip.copy(turns = (clip.turns + 1) % 4) }) {
              Icon(Icons.Rounded.RotateRight, stringResource(R.string.images_rotate))
              Text((clip.turns * 90).toString() + "°")
            }
            Aspect.entries.forEach { option ->
              ScopeButton(clip.aspect == option, { clip = clip.copy(aspect = option) }, {
                Text(if (option == Aspect.Original) stringResource(R.string.images_original) else option.label)
              })
            }
          }
          if (movie) EntryField(target, {
            if (it.length <= 5 && it.all(Char::isDigit)) {
              target = it
              clip = clip.copy(bytes = (it.toLongOrNull() ?: 0L) * 1000000)
            }
          }, Modifier.fillMaxWidth().padding(8.dp), label = { Text(stringResource(R.string.video_target)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        if (failure != 0 || !valid) Text(stringResource(if (!valid) R.string.video_limit else failure),
          color = MaterialTheme.colorScheme.error)
        ActionButton({
          val plan = if (singleFrame) clip.copy(start = position, end = position + 1) else clip
          val output = frames
          failure = 0
          progress = 0
          task = scope.launch {
            try {
              result = withContext(Dispatchers.IO) { plan.export(context, file, output) { progress = it } }
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Oversize) {
              failure = R.string.video_limit
            } catch (_: Exception) {
              failure = R.string.video_save_error
            } finally { task = null }
          }
        }, Modifier.fillMaxWidth(), enabled = valid) { Text(stringResource(R.string.editor_copy)) }
      }
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(if (task == null) R.string.review_done else R.string.rename_cancel)) }
  }
}
