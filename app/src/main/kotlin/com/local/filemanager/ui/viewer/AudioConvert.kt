package com.local.filemanager.ui.viewer

import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*

private fun File.tagFd(edit: Boolean = false) = ParcelFileDescriptor.open(this,
  if (edit) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY).detachFd()

private fun File.transferTags(to: File) {
  val tags = if (extension.lowercase() in audioTags) TagLib.getMetadata(tagFd()) else null
  val fields = tags?.propertyMap ?: hashMapOf<String, Array<String>>()
  val covers = tags?.pictures?.toMutableList() ?: mutableListOf()
  if (tags == null) inspect {
    val names = mapOf("TITLE" to MediaMetadataRetriever.METADATA_KEY_TITLE,
      "ARTIST" to MediaMetadataRetriever.METADATA_KEY_ARTIST, "ALBUM" to MediaMetadataRetriever.METADATA_KEY_ALBUM,
      "GENRE" to MediaMetadataRetriever.METADATA_KEY_GENRE, "DATE" to MediaMetadataRetriever.METADATA_KEY_YEAR)
    for ((name, key) in names) extractMetadata(key)?.takeIf(String::isNotBlank)?.let { fields[name] = arrayOf(it) }
    embeddedPicture?.let { bytes ->
      val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
      android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
      covers.add(Picture(bytes, "", "Front Cover", checkNotNull(options.outMimeType)))
    }
  }
  val keys = setOf("TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "TRACKNUMBER", "DISCNUMBER", "DATE",
    "GENRE", "COMPOSER", "COMMENT", "LYRICS", "COPYRIGHT")
  fields.keys.retainAll(keys)
  if (fields.isEmpty() && covers.isEmpty()) return
  if (fields.isNotEmpty()) check(TagLib.savePropertyMap(to.tagFd(true), fields))
  if (covers.isNotEmpty()) check(TagLib.savePictures(to.tagFd(true), covers.toTypedArray()))
  val verified = checkNotNull(TagLib.getMetadata(to.tagFd()))
  for (key in listOf("ARTIST", "TITLE", "ALBUM")) {
    val first = fields[key]?.firstOrNull()
    if (!first.isNullOrBlank()) check(first == verified.propertyMap[key]?.firstOrNull())
  }
  check(covers.all { cover -> verified.pictures.any { it.data.contentEquals(cover.data) } })
}

private data class Conversion(val kind: SoundOutput, val rate: Int, val trim: Boolean, val tags: Boolean)
private class DecodedPacket : Exception()

private suspend fun FileRepository.convert(item: FileEntry, plan: Conversion, progress: (Int) -> Unit): File {
  val before = mediaInput(item)
  val source = File(item.path)
  val name = source.nameWithoutExtension + "." + plan.kind.ext
  val job = currentCoroutineContext().job
  fun valid() = before.matches() && !TransferService.inUse(item.path)
  return mediaCopy(checkNotNull(source.parentFile), name, ::valid) { stage ->
    var first = if (plan.trim) Long.MAX_VALUE else 0L
    var last = if (plan.trim) -1L else Long.MAX_VALUE
    var samples = 0L
    var layout: SoundFormat? = null
    var percent = -1
    fun report(time: Long, length: Long, offset: Int) {
      if (length <= 0L) return
      val value = offset + (time.toDouble() / length * if (plan.trim) 49 else 98).toInt().coerceIn(0, 98)
      if (value > percent) {
        percent = value
        progress(value.coerceAtMost(98))
      }
    }
    if (plan.trim) {
      source.decode(context) { data, format, time, duration ->
        check(layout == null || format == layout)
        layout = format
        while (data.hasRemaining()) {
          var loud = false
          repeat(format.channels) { if (abs(data.short.toInt()) >= 131) loud = true }
          if (loud) {
            if (first == Long.MAX_VALUE) first = maxOf(0, samples - format.rate / 20)
            last = samples + format.rate / 20 + 1
          }
          samples++
        }
        report(time, duration, 0)
      }
      check(last > first && valid())
      last = minOf(samples, last)
    }
    samples = 0
    var writer: SoundWriter? = null
    val expected = try {
      source.decode(context) { data, format, time, duration ->
        check(layout == null || layout == format)
        layout = format
        val frames = data.remaining() / format.stride
        val start = (first - samples).coerceIn(0, frames.toLong()).toInt()
        val end = (last - samples).coerceIn(0, frames.toLong()).toInt()
        if (end > start) {
          if (writer == null) {
            writer = SoundWriter(stage, plan.kind, format, plan.rate, job)
            checkNotNull(writer).start()
          }
          data.position(start * format.stride)
          data.limit(end * format.stride)
          checkNotNull(writer).write(data)
        }
        samples += frames
        report(time, duration, if (plan.trim) 49 else 0)
      }
      checkNotNull(writer).finish()
    } finally { writer?.close() }
    job.ensureActive()
    check(expected > 0)
    if (plan.tags) source.transferTags(stage)
    stage.inspect {
      check(extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
      val duration = checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
      check(duration > 0 && abs(duration - expected) < 500)
    }
    try {
      stage.decode(context) { data, output, _, _ ->
        check(output == layout)
        if (data.hasRemaining()) throw DecodedPacket()
      }
      error("empty output")
    } catch (_: DecodedPacket) { }
    progress(100)
  }
}

@Composable
internal fun AudioConvert(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var plan by remember { mutableStateOf(Conversion(SoundOutput.M4A, 192, false, true)) }
  var task by remember { mutableStateOf<Job?>(null) }
  var current by remember { mutableIntStateOf(0) }
  var progress by remember { mutableIntStateOf(0) }
  var saved by remember { mutableStateOf<List<File>?>(null) }
  val failed = remember { mutableStateListOf<String>() }
  fun run() {
    if (task != null) return
    val options = plan
    failed.clear()
    saved = null
    task = scope.launch {
      val completed = mutableListOf<File>()
      try {
        withContext(Dispatchers.IO) {
          val repo = FileRepository(context)
          val history = Undo.Recorder(Undo.Kind.Copy)
          try {
            for ((i, entry) in entries.withIndex()) {
              ensureActive()
              current = i
              progress = 0
              try {
                val target = repo.convert(entry, options) { progress = it }
                completed += target
                history.add(File(entry.path), target)
              } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { failed.add(entry.name) }
              catch (_: LinkageError) { failed.add(entry.name) }
            }
          } finally { history.save(context) }
        }
      } finally {
        saved = completed.takeIf { it.isNotEmpty() || failed.isNotEmpty() }?.toList()
        task = null
      }
    }
  }
  fun dismiss() {
    val job = task
    if (job != null) job.cancel() else close()
  }
  BrowserSheet(stringResource(R.string.audio_convert), ::dismiss) {
    val copies = saved
    when {
      task != null -> {
        Detail(entries[current].name)
        LoadingBar(Modifier.fillMaxWidth(), progress = { (current + progress / 100f) / entries.size })
        Detail(stringResource(R.string.review_position, current + 1, entries.size) + "   ·   $progress%")
      }
      copies != null -> {
        Detail(stringResource(R.string.connected_partial, copies.size, failed.size))
        copies.take(5).forEach { Detail(it.path + "   ·   " + formatSize(it.length())) }
        if (failed.isNotEmpty()) {
          Text(stringResource(R.string.video_save_error), color = MaterialTheme.colorScheme.error)
          failed.take(5).forEach { Detail(it) }
        }
        PearlButton({ saved = null }) { Text(stringResource(R.string.player_back)) }
      }
      else -> {
        Detail(entries.singleOrNull()?.name ?: stringResource(R.string.selected_count, entries.size))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
          for (kind in SoundOutput.entries) ScopeButton(plan.kind == kind, { plan = plan.copy(kind = kind) },
            { Text(if (kind == SoundOutput.M4A) "AAC · M4A" else kind.name) })
        }
        Detail(stringResource(R.string.images_quality))
        if (plan.kind == SoundOutput.M4A) {
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (kbps in listOf(64, 96, 128, 192, 256, 320)) ScopeButton(kbps == plan.rate,
              { plan = plan.copy(rate = kbps) }, { Text("$kbps kb/s") })
          }
        } else Detail("PCM · 16 bit")
        MediaSetting(R.string.audio_trim, plan.trim, { plan = plan.copy(trim = it) })
        MediaSetting(R.string.audio_keep, plan.tags, { plan = plan.copy(tags = it) })
        ActionButton(::run, Modifier.fillMaxWidth()) {
          Text(if (entries.size == 1) stringResource(R.string.editor_copy) else stringResource(R.string.images_save, entries.size))
        }
      }
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(if (task != null) R.string.rename_cancel else R.string.review_done)) }
  }
}
