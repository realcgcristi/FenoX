package com.local.filemanager.ui.browser

import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.material.icons.rounded.List
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.BorderButton
import java.io.File
import kotlinx.coroutines.*

private fun image(file: File): Boolean {
  val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(file.path, opts)
  if (opts.outWidth <= 0 || opts.outHeight <= 0) return false
  opts.inSampleSize = Integer.highestOneBit(maxOf(opts.outWidth, opts.outHeight) / 512).coerceAtLeast(1)
  opts.inJustDecodeBounds = false
  val bitmap = BitmapFactory.decodeFile(file.path, opts) ?: return false
  bitmap.recycle()
  return true
}

private fun playable(file: File, video: Boolean): Boolean {
  val extractor = MediaExtractor()
  try {
    extractor.setDataSource(file.path)
    val kind = if (video) "video/" else "audio/"
    val track = (0 until extractor.trackCount).firstOrNull {
      extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true
    } ?: return false
    extractor.selectTrack(track)
    if (extractor.sampleTime < 0L) return false
    val format = extractor.getTrackFormat(track)
    if (format.containsKey(MediaFormat.KEY_DURATION)) {
      val duration = format.getLong(MediaFormat.KEY_DURATION)
      if (duration > 1_000_000) {
        extractor.seekTo(duration - 500_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        if (extractor.sampleTime < 0L) return false
      }
    }
  } finally { extractor.release() }
  if (!video) return true
  val probe = MediaMetadataRetriever()
  try {
    probe.setDataSource(file.path)
    val frame = if (android.os.Build.VERSION.SDK_INT >= 27)
      probe.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320)
    else probe.frameAtTime
    frame?.recycle()
    return frame != null
  } finally { probe.release() }
}

private data class Findings(val checked: Int, val partial: Boolean, val issues: Map<StorageItem, Int>)

@Composable
internal fun Examine(folder: File, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val reveal = LocalReveal.current
  var photos by remember { mutableStateOf(true) }
  var music by remember { mutableStateOf(true) }
  var videos by remember { mutableStateOf(true) }
  var archives by remember { mutableStateOf(true) }
  var result by remember { mutableStateOf<Findings?>(null) }
  var export by remember { mutableStateOf(false) }
  val report = result
  if (report != null && export) {
    FileList(report.issues.keys.map { it.entry() }) { export = false }
    return
  }
  Workshop(R.string.integrity_scan, close) { work ->
    Detail(folder.path)
    if (report == null) {
      Detail(stringResource(R.string.inspection_scope))
      Choice(R.string.cat_images, photos) { photos = it }
      Choice(R.string.cat_audio, music) { music = it }
      Choice(R.string.cat_video, videos) { videos = it }
      Choice(R.string.cat_archives, archives) { archives = it }
      Run(R.string.integrity_scan, photos || music || videos || archives) {
        work.run({
          val analyzer = StorageAnalyzer(app)
          val (rows, partial, skips) = scan(folder, false, analyzer::categoryFor) { work.status = it.toString() }
          val problems = linkedMapOf<StorageItem, Int>()
          val selected = if (archives) rows.mapTo(hashSetOf()) { it.path } else emptySet<String>()
          var checked = 0
          var next = 0L
          val job = currentCoroutineContext()
          for (row in rows) {
            job.ensureActive()
            if (row.folder) continue
            val archive = Archives.suffix(row.name).isNotEmpty()
            val active = if (archive) archives else when (row.category) {
              AnalysisCategory.Images -> photos
              AnalysisCategory.Audio -> music
              AnalysisCategory.Videos -> videos
              else -> false
            }
            if (!active) continue
            if (SystemClock.elapsedRealtime() >= next) {
              work.status = "${checked + 1} · ${row.name}"
              next = SystemClock.elapsedRealtime() + 180
            }
            if (!row.matches() || TransferService.inUse(row.path)) {
              problems[row] = R.string.folder_unchecked
              continue
            }
            val file = File(row.path)
            if (archive && file.extension.equals("rar", true) && rarLeader(file).let { it != file && it.path in selected }) continue
            checked++
            try {
              if (archive) {
                val book = Archives.read(file) { job.ensureActive() }
                Archives.test(book, null, { job.ensureActive() }) { _, _, _ -> job.ensureActive() }
              } else if (row.category == AnalysisCategory.Images) check(image(file))
              else check(playable(file, row.category == AnalysisCategory.Videos))
              if (!row.matches()) problems[row] = R.string.not_available
            } catch (e: CancellationException) { throw e }
            catch (_: ArchiveLocked) { problems[row] = R.string.remote_pass }
            catch (_: Exception) { problems[row] = if (archive) R.string.archive_unreadable else R.string.inspect_media_issue }
          }
          Findings(checked, partial || skips.isNotEmpty(), problems)
        }) { result = it }
      }
    } else {
      Detail(stringResource(R.string.inspect_count, report.checked, report.issues.size))
      if (report.partial) Detail(stringResource(R.string.folder_partial))
      val issues = remember(report) { report.issues.entries.toList() }
      val entries = issues.map { stringResource(it.value) + "\n" + it.key.path.removePrefix(folder.path + "/") }
      if (issues.isNotEmpty()) {
        ReviewRows(entries) { i -> reveal?.let { close(); it(issues[i].key.path) } }
        Option(R.string.list_export, Icons.Rounded.List) { export = true }
      }
      BorderButton({ result = null }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rescan)) }
    }
  }
}
