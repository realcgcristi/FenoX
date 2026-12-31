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

private inline fun <T> File.inspect(block: MediaMetadataRetriever.() -> T): T {
  val reader = MediaMetadataRetriever()
  try {
    reader.setDataSource(path)
    return reader.block()
  } finally { reader.release() }
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun Clip.export(context: Context, source: File, status: (Int) -> Unit): File {
  val repo = FileRepository(context)
  val folder = checkNotNull(source.parentFile)
  require(folder.available(repo.root) && source.canonicalFile == source && !FileOperations.staging(source.path))
  val before = source.snapshot()
  val ext = if (audio) ".m4a" else ".mp4"
  val stage = File.createTempFile(".fenox-", ext, folder)
  try {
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
  var target by remember { mutableStateOf("") }
  var position by remember { mutableLongStateOf(0) }
  var progress by remember { mutableIntStateOf(0) }
  var task by remember { mutableStateOf<Job?>(null) }
  var result by remember { mutableStateOf<File?>(null) }
  var failure by remember { mutableIntStateOf(0) }
  val still by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file, position, clip.audio) {
    if (clip.audio) return@produceState
    delay(140)
    value = withContext(Dispatchers.IO) {
      runCatching { file.inspect {
        val method = MediaMetadataRetriever.OPTION_CLOSEST
        if (android.os.Build.VERSION.SDK_INT >= 27) getScaledFrameAtTime(position * 1000, method, 620, 420)
        else getFrameAtTime(position * 1000, method)
      }?.asImageBitmap() }.getOrNull()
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
        Detail(formatDuration(clip.start) + "   →   " + formatDuration(clip.end) + "   ·   " + formatDuration(clip.duration))
        RangeSlider(value = clip.start.toFloat()..clip.end.toFloat(), valueRange = 0f..length.toFloat(),
          onValueChange = { range ->
            val start = range.start.toLong().coerceIn(0L, length - 1)
            val end = range.endInclusive.toLong().coerceIn(start + 1, length)
            position = if (start != clip.start) start else end - 1
            clip = clip.copy(start = start, end = end)
          }, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
        if (info?.second == true) {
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
          EntryField(target, {
            if (it.length <= 5 && it.all(Char::isDigit)) {
              target = it
              clip = clip.copy(bytes = (it.toLongOrNull() ?: 0L) * 1000000)
            }
          }, Modifier.fillMaxWidth().padding(8.dp), label = { Text(stringResource(R.string.video_target)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        if (failure != 0 || !clip.valid) Text(stringResource(if (!clip.valid) R.string.video_limit else failure),
          color = MaterialTheme.colorScheme.error)
        ActionButton({
          val plan = clip
          failure = 0
          progress = 0
          task = scope.launch {
            try {
              result = withContext(Dispatchers.IO) { plan.export(context, file) { progress = it } }
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Oversize) {
              failure = R.string.video_limit
            } catch (_: Exception) {
              failure = R.string.video_save_error
            } finally { task = null }
          }
        }, Modifier.fillMaxWidth(), enabled = clip.valid) { Text(stringResource(R.string.editor_copy)) }
      }
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(if (task == null) R.string.review_done else R.string.rename_cancel)) }
  }
}
