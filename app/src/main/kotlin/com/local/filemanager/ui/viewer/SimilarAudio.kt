package com.local.filemanager.ui.viewer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.compose.runtime.Composable
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.mediaFiles
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import java.io.File
import kotlin.math.*
import kotlinx.coroutines.*

private const val bins = 1024
private const val bands = 48
private const val rate = 8000

private val taper = DoubleArray(bins) { .5 - .5 * cos(2 * PI * it / bins) }
private val mapping = DoubleArray(bins / 2) {
  log2(max(1, it) * rate.toDouble() / bins / 40) * 7
}

private fun FloatArray.normalize(): FloatArray {
  var square = 0f
  for (x in this) square += x * x
  if (square > 0) {
    val length = sqrt(square)
    for (i in indices) this[i] /= length
  }
  return this
}

private fun FloatArray.similarity(other: FloatArray): Float {
  var score = 0f
  for (i in indices) score += this[i] * other[i]
  return score
}

private class Spectrum {
  private val real = DoubleArray(bins)
  private val imag = DoubleArray(bins)

  // overlapping hann windows, log-spaced frequency bands and amplitude normalization
  fun analyze(mono: FloatArray, offset: Int): FloatArray {
    var power = 0.0
    for (i in 0 until bins) {
      val j = Integer.reverse(i) ushr 22
      val x = mono[offset + i] * taper[i]
      real[j] = x
      imag[j] = 0.0
      power += x * x
    }
    val result = FloatArray(bands)
    if (power < bins * 16) return result
    var step = 1
    while (step < bins) {
      val c = cos(PI / step)
      val s = -sin(PI / step)
      for (base in 0 until bins step step * 2) {
        var a = 1.0
        var b = 0.0
        for (i in base until base + step) {
          val j = i + step
          val x = a * real[j] - b * imag[j]
          val y = a * imag[j] + b * real[j]
          real[j] = real[i] - x
          imag[j] = imag[i] - y
          real[i] += x
          imag[i] += y
          val next = a * c - b * s
          b = a * s + b * c
          a = next
        }
      }
      step *= 2
    }
    for (i in 5 until bins / 2) {
      val band = mapping[i].coerceIn(0.0, bands - 1.01)
      val index = band.toInt()
      val energy = (real[i] * real[i] + imag[i] * imag[i]) / (power * bins)
      result[index] += (energy * (1 - band + index)).toFloat()
      result[index + 1] += (energy * (band - index)).toFloat()
    }
    for (i in result.indices) result[i] = ln(1f + result[i] * 2000f)
    return result.normalize()
  }
}

private class Window(private val frames: List<FloatArray>) {
  private val mean = FloatArray(bands) { i -> frames.sumOf { it[i].toDouble() }.toFloat() }.normalize()

  fun matches(other: Window): Boolean {
    if (mean.similarity(other.mean) < .93f) return false
    val size = minOf(frames.size, other.frames.size)
    val tolerance = minOf(10, size / 4)
    for (distance in 0..tolerance) for (shift in if (distance == 0) 0..0 else -distance..distance step distance * 2) {
      var score = 0f
      var count = 0
      for (i in maxOf(0, -shift) until minOf(frames.size, other.frames.size - shift)) {
        val a = frames[i]
        val b = other.frames[i + shift]
        val match = a.similarity(b)
        if (match <= .0001f && a.none { it > 0 } && b.none { it > 0 }) continue
        score += match
        count++
      }
      if (count >= maxOf(4, size / 3) && score / count >= .924f) return true
    }
    return false
  }
}

private class EnoughSamples : Exception()

private suspend fun File.window(context: Context, start: Long, length: Long): Window {
  val mono = FloatArray((length * rate / 1000).toInt())
  var count = 0
  var phase = 0
  var sum = 0f
  var n = 0
  try {
    decode(context, start * 1000) { pcm, format, time, _ ->
      if (count == 0 && time < start * 1000) {
        val frames = ((start * 1000 - time) * format.rate / 1000000).coerceIn(0L, (pcm.remaining() / format.stride).toLong())
        pcm.position(frames.toInt() * format.stride)
      }
      while (pcm.hasRemaining()) {
        repeat(format.channels) { sum += pcm.short.toInt() }
        n += format.channels
        phase += rate
        if (phase >= format.rate) {
          phase -= format.rate
          mono[count++] = sum / n
          if (count == mono.size) throw EnoughSamples()
          sum = 0f
          n = 0
        }
      }
    }
  } catch (_: EnoughSamples) { }
  val spectrum = Spectrum()
  val frames = mutableListOf<FloatArray>()
  for (at in 0..count - bins step bins / 2) {
    currentCoroutineContext().ensureActive()
    frames += spectrum.analyze(mono, at)
  }
  check(frames.size >= 4)
  return Window(frames)
}

private fun MediaSampleFile.near(other: MediaSampleFile) =
  abs(length - other.length) <= (minOf(length, other.length) / 50).coerceIn(180, 1000)

private suspend fun MediaSampleFile.fingerprint(context: Context): List<Window> {
  check(ready())
  val width = minOf(length, 3200)
  val positions = if (length <= 4800) listOf(0L) else listOf(11L, 50L, 89L).map { (length - width) * it / 100 }
  return positions.map { File(file.path).window(context, it, width) }.also { check(ready()) }
}

private class Reference(val sample: List<Window>, val group: MutableList<MediaSampleFile>) {
  fun matches(other: List<Window>) = other.size == sample.size && sample.indices.all { sample[it].matches(other[it]) }
}

private suspend fun FileRepository.compareAudio(
  folder: File, entries: List<FileEntry>, progress: (Int, Int) -> Unit,
): MediaGroups {
  var skipped = false
  val files = if (entries.isEmpty()) {
    val (media, partial) = mediaFiles(folder) { progress(it, 0) }
    skipped = partial
    media.filter { fileKindFor(it.name) == FileKind.Audio }.map { it.entry() }
  } else entries.distinctBy { it.path }
  val recordings = mutableListOf<MediaSampleFile>()
  val job = currentCoroutineContext()
  var next = 0L
  fun report(i: Int) {
    job.ensureActive()
    val now = SystemClock.elapsedRealtime()
    if (now >= next) {
      next = now + 130
      progress(i, files.size * 2)
    }
  }
  files.forEachIndexed { index, entry ->
    report(index)
    try {
      val row = mediaInput(entry)
      val length = File(row.path).inspect {
        checkNotNull(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
      }
      check(length in 500..Long.MAX_VALUE / 1000)
      recordings += MediaSampleFile(row, length)
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped = true }
  }
  recordings.sortBy { it.length }
  val references = ArrayDeque<Reference>()
  val groups = mutableListOf<List<MediaSampleFile>>()
  for ((i, track) in recordings.withIndex()) {
    report(files.size + i)
    while (references.isNotEmpty() && !track.near(references.first().group.first())) references.removeFirst()
    if (references.isEmpty() && recordings.getOrNull(i + 1)?.let(track::near) != true) continue
    val sample = try { track.fingerprint(context) }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped = true; continue }
    val ref = references.firstOrNull { it.matches(sample) }
    if (ref != null) {
      if (ref.group.size == 1) groups.add(ref.group)
      ref.group.add(track)
    } else {
      if (references.size >= 128) {
        references.removeFirst()
        skipped = true
      }
      references.addLast(Reference(sample, mutableListOf(track)))
    }
  }
  return MediaGroups(groups.map { group -> group.sortedByDescending { it.file.bytes } }, skipped)
}

@Composable
internal fun SimilarAudio(folder: File, entries: List<FileEntry>, close: () -> Unit) {
  SimilarReview(R.string.audio_similar, R.string.audio_similar, R.string.audio_listen, close) { progress ->
    compareAudio(folder, entries, progress)
  }
}
