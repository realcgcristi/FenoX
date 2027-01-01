package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*

internal class MediaSampleFile(val file: StorageItem, val length: Long) {
  fun close(other: MediaSampleFile) = abs(length - other.length) <= (minOf(length, other.length) / 100).coerceIn(80, 550)
  fun ready() = file.matches() && !TransferService.inUse(file.path)
}

private class MovieSample(val video: MediaSampleFile, val ratio: Float, val frames: List<IntArray>) {
  suspend fun matches(other: MovieSample): Boolean {
    if (!video.close(other.video) || ratio / other.ratio !in .954f..1.048f) return false
    var detailed = 0
    for (n in frames.indices) {
      val first = frames[n]
      val second = other.frames[n]
      var error = 0
      var smooth = 0
      for (i in first.indices) {
        for (shift in 0..16 step 8) {
          val a = first[i] ushr shift and 255
          val b = second[i] ushr shift and 255
          error += (a - b) * (a - b)
          if (i > 0) smooth += abs(a - (first[i - 1] ushr shift and 255))
        }
      }
      if (error > 16 * 16 * first.size * 3) return false
      if (smooth > first.size * 3 * 6) detailed++
    }
    return detailed >= 3 || identical(video.file, other.video.file)
  }
}

private suspend fun MediaSampleFile.sample(): MovieSample {
  val job = currentCoroutineContext()
  return File(file.path).inspect {
    var ratio = 1f
    val frames = listOf(13, 31, 51, 72, 89).map { part ->
      job.ensureActive()
      val source = frame(length * part / 100, 96)
      try {
        ratio = source.width.toFloat() / source.height
        val thumb = Bitmap.createScaledBitmap(source, 12, 12, true)
        try {
          IntArray(144).also { thumb.getPixels(it, 0, 12, 0, 0, 12, 12) }
        } finally { if (thumb !== source) thumb.recycle() }
      } finally { source.recycle() }
    }
    MovieSample(this@sample, ratio, frames)
  }
}

internal class MediaGroups(val groups: List<List<MediaSampleFile>>, val skipped: Boolean)
private val comparing = Dispatchers.IO.limitedParallelism(1)

private suspend fun FileRepository.matches(progress: (Int, Int) -> Unit): MediaGroups {
  val job = currentCoroutineContext()
  val index = scan(root, false, StorageAnalyzer(context)::categoryFor) { progress(it, 0) }
  val files = index.first.filter { it.category == AnalysisCategory.Videos }
  var skipped = index.second
  var next = 0L
  fun update(done: Int, total: Int) {
    val now = SystemClock.elapsedRealtime()
    if (now >= next) {
      progress(done, total)
      next = now + 140
    }
  }
  val videos = ArrayList<MediaSampleFile>()
  for ((i, file) in files.withIndex()) {
    job.ensureActive()
    update(i, files.size * 2)
    try {
      check(file.matches() && !TransferService.inUse(file.path))
      val length = File(file.path).inspect {
        check(extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
        checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
      }
      check(length in 1..Long.MAX_VALUE / 1000)
      videos += MediaSampleFile(file, length)
    } catch (_: Exception) { skipped = true }
  }
  videos.sortBy { it.length }
  val anchors = ArrayDeque<Pair<MovieSample, MutableList<MediaSampleFile>>>()
  val result = mutableListOf<List<MediaSampleFile>>()
  for ((i, video) in videos.withIndex()) {
    job.ensureActive()
    update(files.size + i, files.size + videos.size)
    while (anchors.isNotEmpty() && !video.close(anchors.first().first.video)) anchors.removeFirst()
    if (anchors.isEmpty() && videos.getOrNull(i + 1)?.let(video::close) != true) continue
    val sample = try {
      check(video.ready())
      video.sample().also { check(video.ready()) }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      skipped = true
      continue
    }
    val match = anchors.firstOrNull { (first, _) -> first.matches(sample) }
    if (match == null) {
      if (anchors.size >= 96) {
        anchors.removeFirst()
        skipped = true
      }
      anchors.addLast(sample to mutableListOf(video))
    } else {
      if (match.second.size == 1) result.add(match.second)
      match.second.add(video)
    }
  }
  return MediaGroups(result.map { it.sortedByDescending { match -> match.file.bytes } }, skipped)
}

@Composable
internal fun SimilarVideos(close: () -> Unit) {
  SimilarReview(R.string.video_similar, R.string.video_sample, R.string.video_review, close) { progress ->
    matches(progress)
  }
}

@Composable
internal fun SimilarReview(
  title: Int, status: Int, review: Int, close: () -> Unit,
  scan: suspend FileRepository.((Int, Int) -> Unit) -> MediaGroups,
) {
  val context = LocalContext.current
  val repo = remember(context) { FileRepository(context.applicationContext) }
  var generation by remember { mutableIntStateOf(0) }
  var matches by remember(generation) { mutableStateOf<MediaGroups?>(null) }
  var error by remember(generation) { mutableIntStateOf(0) }
  var progress by remember(generation) { mutableStateOf(0 to 0) }
  var preview by remember { mutableStateOf<Pair<List<MediaSampleFile>, MediaSampleFile>?>(null) }
  var pending by remember { mutableStateOf<Pair<List<MediaSampleFile>, MediaSampleFile>?>(null) }
  var moved by remember { mutableStateOf<TrashItem?>(null) }
  var busy by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(generation) {
    if (!repo.hasStorageAccess()) error = R.string.permission_denied
    else try {
      matches = withContext(comparing) { repo.scan { n, total -> progress = n to total } }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = R.string.analysis_failed }
  }
  fun change(item: TrashItem?, group: List<MediaSampleFile>, movie: MediaSampleFile?) {
    if (busy) return
    busy = true
    scope.launch {
      try {
        val result = withContext(comparing) {
          if (item != null) {
            val restored = checkNotNull(Trash.restore(context, item))
            repo.notifyFilesChanged(listOf(restored.path))
            null
          } else {
            val target = checkNotNull(movie)
            val removed = Trash.move(context, listOf(target.file.path)) {
              target.ready() && group.any { it !== target && it.ready() }
            }.single()
            repo.notifyFilesChanged(listOf(removed.path))
            removed
          }
        }
        pending = null
        moved = result
        if (result == null) generation++
        else matches?.let { old ->
          matches = MediaGroups(old.groups.map { it.filterNot { video -> video === movie } }.filter { it.size > 1 }, old.skipped)
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) {
        pending = null
        error = R.string.storage_failed
      } finally { busy = false }
    }
  }
  BrowserSheet(stringResource(title), { if (!busy) close() }) {
    val result = matches
    val confirm = pending
    if (error != 0) Detail(stringResource(error))
    if (busy) LoadingBar(Modifier.fillMaxWidth())
    when {
      confirm != null -> {
        Detail(stringResource(review))
        Detail(confirm.second.file.path)
        ActionButton({ change(null, confirm.first, confirm.second) }, Modifier.fillMaxWidth(), enabled = !busy) {
          Text(stringResource(R.string.bin_move))
        }
        PearlButton({ pending = null }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.rename_cancel)) }
      }
      result == null && error == 0 -> {
        Detail(stringResource(status))
        val (done, total) = progress
        if (total == 0) LoadingBar(Modifier.fillMaxWidth())
        else {
          LoadingBar(Modifier.fillMaxWidth(), progress = { done.toFloat() / total })
          Detail("$done / $total")
        }
      }
      else -> {
        moved?.let { item ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.bin_moved), Modifier.weight(1f))
            PearlButton({ change(item, emptyList(), null) }, enabled = !busy) { Text(stringResource(R.string.editor_undo)) }
          }
        }
        if (result != null) {
          if (result.skipped) Detail(stringResource(R.string.search_skipped))
          if (result.groups.isEmpty()) Detail(stringResource(R.string.storage_no_duplicates))
          else {
            Detail(stringResource(review))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 434.dp)) {
              for (group in result.groups) {
                item {
                  Detail(formatDuration(group.first().length) + "   ·   " +
                    stringResource(R.string.size_with_count, formatSize(group.sumOf { it.file.bytes }), group.size))
                }
                items(group, key = { it.file.path }) { movie ->
                  Row(Modifier.fillMaxWidth().clickable { preview = group to movie }.padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(movie.file.entry(), Modifier.size(60.dp))
                    Column(Modifier.weight(1f)) {
                      Text(movie.file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                      Text(movie.file.parent, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                      Text(formatSize(movie.file.bytes))
                    }
                    BorderButton({ pending = group to movie }, enabled = !busy) { Text(stringResource(R.string.trash)) }
                  }
                }
              }
            }
          }
        }
        PearlButton({ generation++ }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.rescan)) }
      }
    }
    if (confirm == null) PearlButton(close, Modifier.fillMaxWidth(), enabled = !busy) {
      Text(stringResource(if (result == null && error == 0) R.string.rename_cancel else R.string.review_done))
    }
  }
  preview?.let { (group, start) ->
    val files = remember(group) { group.map { it.file.entry() } }
    QuickLook(files, start.file.path, { preview = null }, onOpen = { entry ->
      preview = null
      runCatching { context.startActivity(checkNotNull(FileSharing.buildOpenIntent(context, File(entry.path)))) }
        .onFailure { error = R.string.open_with_failed }
    })
  }
}
