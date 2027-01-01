package com.local.filemanager.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class Photo(
  val file: StorageItem,
  val width: Int,
  val height: Int,
  val detail: Int,
  private val colors: ByteArray,
  private val mean: Int,
  private val variance: Int,
  private val code: Long,
) {
  val soft get() = file.single && file.parent.endsWith("/DCIM/Camera", ignoreCase = true) &&
    file.name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "heic", "heif", "avif") &&
    !file.name.contains("screenshot", true) && minOf(width, height) >= 512 &&
    mean in 55..200 && variance in 100..1800 && detail < 6400

  fun band(index: Int) = index * 256 + ((code ushr (index * 8)).toInt() and 255)

  fun resembles(other: Photo): Boolean {
    if ((code xor other.code).countOneBits() > 9) return false
    val aspect = (width.toDouble() * other.height) / (height.toDouble() * other.width)
    if (aspect !in 0.94..1.06) return false
    val exposure = mean - other.mean
    if (exposure !in -30..30) return false
    val limit = minOf(18 * 18, variance / 5, other.variance / 5) * colors.size
    var error = 0
    for (i in colors.indices) {
      val delta = (colors[i].toInt() and 255) - (other.colors[i].toInt() and 255) - exposure
      error += delta * delta
      if (error > limit) return false
    }
    return true
  }

  fun unchanged(): Boolean {
    if (!file.matches()) return false
    val current = sample(file) ?: return false
    return width == current.width && height == current.height && detail == current.detail &&
      colors.contentEquals(current.colors) && file.matches()
  }
}

private fun sample(file: StorageItem): Photo? {
  val pixels = IntArray(32 * 32)
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  val rotated: Boolean
  try {
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth < 48 || bounds.outHeight < 48) return null
    val bitmap = ThumbnailLoader.image(File(file.path), 96)
    try {
      rotated = (bitmap.width < bitmap.height) != (bounds.outWidth < bounds.outHeight)
      val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
      try {
        small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
      } finally {
        if (small !== bitmap) small.recycle()
      }
    } finally {
      bitmap.recycle()
    }
  } catch (_: Exception) {
    return null
  }
  val channels = IntArray(64 * 3)
  var detail = 0
  for (i in pixels.indices) {
    val r = (pixels[i] ushr 16) and 255
    val g = (pixels[i] ushr 8) and 255
    val b = pixels[i] and 255
    val cell = (i / 128 * 8 + i % 32 / 4) * 3
    channels[cell] += r
    channels[cell + 1] += g
    channels[cell + 2] += b
    pixels[i] = (3 * r + 6 * g + b) / 10
    if (i % 32 != 0) detail += kotlin.math.abs(pixels[i] - pixels[i - 1])
    if (i >= 32) detail += kotlin.math.abs(pixels[i] - pixels[i - 32])
  }
  val luma = IntArray(64) { i ->
    (3 * channels[i * 3] + 6 * channels[i * 3 + 1] + channels[i * 3 + 2]) / 160
  }
  val mean = luma.sum() / 64
  val variance = luma.sumOf { (it - mean) * (it - mean) } / 64
  if (variance < 100) return null
  var code = 0L
  for (i in luma.indices) {
    if (luma[i] > mean) code = code or (1L shl ((i * 13) and 63))
  }
  return Photo(
    file, if (rotated) bounds.outHeight else bounds.outWidth, if (rotated) bounds.outWidth else bounds.outHeight,
    detail, ByteArray(channels.size) { (channels[it] / 16).toByte() }, mean, variance, code,
  )
}

internal class SimilarResult(val groups: List<List<Photo>>, val skipped: Int, val soft: List<Photo> = emptyList())

internal class PhotoIndex {
  private val cache = LruCache<String, Photo>(8192)
  private val formats = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "bmp")

  suspend fun scan(
    files: List<StorageItem>,
    busy: (String) -> Boolean,
    progress: (Int, Int) -> Unit,
  ): SimilarResult {
    val job = currentCoroutineContext()
    val images = files.filter {
      job.ensureActive()
      it.category == AnalysisCategory.Images && it.bytes > 0 && it.name.substringAfterLast('.').lowercase() in formats
    }.sortedByDescending { it.modified }
    val groups = mutableListOf<MutableList<Photo>>()
    val soft = mutableListOf<Photo>()
    val bands = Array(8 * 256) { ArrayDeque<MutableList<Photo>>() }
    var next = 0L
    var skipped = 0
    for ((i, file) in images.withIndex()) {
      job.ensureActive()
      if (SystemClock.elapsedRealtime() >= next) {
        progress(i, images.size)
        next = SystemClock.elapsedRealtime() + 180L
      }
      if (busy(file.path) || !file.matches()) {
        skipped++
        continue
      }
      val photo = cache.get(file.path)?.takeIf { it.file === file || it.file.matches() } ?: run {
        val fresh = sample(file)
        if (fresh != null && file.matches()) fresh.also { cache.put(file.path, it) } else null
      } ?: continue
      if (photo.soft) soft.add(photo)
      // bound comparisons to recent anchors sharing a band, never chain matches
      var match: MutableList<Photo>? = null
      for (band in 0 until 8) {
        match = bands[photo.band(band)].firstOrNull { it.first().resembles(photo) }
        if (match != null) break
      }
      if (match == null) {
        val group = mutableListOf(photo)
        for (band in 0 until 8) {
          val bucket = bands[photo.band(band)]
          if (bucket.size >= 24) bucket.removeLast()
          bucket.addFirst(group)
        }
      } else {
        if (match.any { it.file.bytes == file.bytes && identical(it.file, file) }) continue
        if (match.size == 1) groups.add(match)
        match.add(photo)
      }
    }
    val best = compareByDescending<Photo> { it.width.toLong() * it.height }
      .thenByDescending { it.detail }.thenByDescending { it.file.bytes }
    for (group in groups) {
      job.ensureActive()
      group.sortWith(best)
    }
    return SimilarResult(groups, skipped, soft.sortedBy { it.detail })
  }
}
