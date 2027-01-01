package com.local.filemanager.data

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

private class Sample(bitmap: Bitmap) {
  val width = bitmap.width
  val height = bitmap.height
  val pixels = IntArray(width * height)
  private val shades = IntArray(256)
  private val border = IntArray(256)

  init {
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val pad = (minOf(width, height) / 30).coerceAtLeast(1)
    for (i in pixels.indices) {
      val rgb = pixels[i]
      val light = ((rgb shr 16 and 255) * 54 + (rgb shr 8 and 255) * 183 + (rgb and 255) * 19) shr 8
      pixels[i] = light
      shades[light]++
      if (i % width !in pad until (width - pad) || i / width !in pad until (height - pad)) border[light]++
    }
  }

  private fun IntArray.percentile(fraction: Float): Int {
    var count = sum() * fraction
    for (i in indices) {
      count -= this[i]
      if (count <= 0f) return i
    }
    return lastIndex
  }

  // fit the edges of the largest bright region and leave uncertain crops alone
  fun bounds(): FloatArray {
    val light = shades.percentile(.9f)
    val background = border.percentile(.5f)
    if (light - background < 32 || minOf(width, height) < 80) return corners()
    val threshold = (light + background) / 2
    val queue = IntArray(pixels.size)
    val seen = BooleanArray(pixels.size)
    var paper = IntArray(0)
    var count = 0
    fun visit(i: Int) {
      if (!seen[i] && pixels[i] >= threshold) {
        queue[count++] = i
        seen[i] = true
      }
    }
    for (at in pixels.indices) {
      if (seen[at] || pixels[at] < threshold) continue
      count = 0
      visit(at)
      var current = 0
      while (current < count) {
        val i = queue[current++]
        if (i >= width) visit(i - width)
        if (i < pixels.size - width) visit(i + width)
        if (i % width > 0) visit(i - 1)
        if (i % width < width - 1) visit(i + 1)
      }
      if (count > paper.size && count > pixels.size * .15f) paper = queue.copyOf(count)
    }
    if (paper.isEmpty() || paper.size > pixels.size * .96f) return corners()
    val left = IntArray(height) { width }
    val right = IntArray(height) { -1 }
    val top = IntArray(width) { height }
    val bottom = IntArray(width) { -1 }
    for (i in paper) {
      val x = i % width
      val y = i / width
      left[y] = minOf(left[y], x)
      right[y] = maxOf(right[y], x)
      top[x] = minOf(top[x], y)
      bottom[x] = maxOf(bottom[x], y)
    }
    val horizontal = left.min()..right.max()
    val vertical = top.min()..bottom.max()
    val l = fit(left, vertical) ?: return corners()
    val r = fit(right, vertical) ?: return corners()
    val t = fit(top, horizontal) ?: return corners()
    val b = fit(bottom, horizontal) ?: return corners()
    val crop = FloatArray(8)
    for (i in 0..3) {
      val (a, m) = if (i < 2) t else b
      val (c, n) = if (i == 0 || i == 3) l else r
      val x = (c + n * a) / (1 - n * m)
      val y = a + m * x
      if (x !in -width * .03f..width * 1.03f || y !in -height * .03f..height * 1.03f) return corners()
      crop[2 * i] = (x / width + if (i == 0 || i == 3) -.009f else .009f).coerceIn(0f, 1f)
      crop[2 * i + 1] = (y / height + if (i < 2) -.009f else .009f).coerceIn(0f, 1f)
    }
    var area = 0f
    for (i in 0..6 step 2) {
      val a = (i + 2) % 8
      val b = (i + 4) % 8
      val cross = (crop[a] - crop[i]) * (crop[b + 1] - crop[i + 1]) - (crop[b] - crop[i]) * (crop[a + 1] - crop[i + 1])
      if (cross < .04f) return corners()
      area += crop[i] * crop[a + 1] - crop[i + 1] * crop[a]
    }
    return if (paper.size / (pixels.size * area / 2) in .62f..1.08f) crop else corners()
  }

  private fun fit(samples: IntArray, range: IntRange): Pair<Float, Float>? {
    val margin = (range.last - range.first) / 5
    val core = range.first + margin..range.last - margin
    if (margin < 5) return null
    var a = 0f
    var b = 0f
    repeat(2) { pass ->
      var x = 0.0
      var y = 0.0
      var xx = 0.0
      var xy = 0.0
      var count = 0
      for (i in core) {
        val value = samples[i]
        if (pass > 0 && abs(value - a - b * i) > 5f) continue
        x += i
        y += value
        xx += i * i
        xy += i * value
        count++
      }
      if (count < margin * 2) return null
      b = ((xy * count - x * y) / (xx * count - x * x)).toFloat()
      a = ((y - b * x) / count).toFloat()
    }
    return if (abs(b) < .65f) a to b else null
  }

  // horizontal text produces the sharpest peaks in the row projection
  fun skew(): Float {
    if (width < 100 || height < 100) return 0f
    val dark = (shades.percentile(.85f) - 70).coerceIn(30, 150)
    val ink = IntArray(24000)
    var count = 0
    val stride = (pixels.size / 180000).coerceAtLeast(1)
    for (i in pixels.indices step stride) {
      if (pixels[i] >= dark || i % width !in width / 12 until width * 11 / 12 ||
        i / width !in height / 12 until height * 11 / 12) continue
      if (count == ink.size) return 0f
      ink[count++] = i
    }
    if (count < 350) return 0f
    val rows = IntArray(height + width)
    fun score(angle: Float): Long {
      rows.fill(0)
      val slope = tan(Math.toRadians(angle.toDouble())).toFloat()
      for (j in 0 until count) {
        val i = ink[j]
        rows[i / width + width / 2 - (i % width * slope).roundToInt()]++
      }
      return rows.sumOf { it.toLong() * it }
    }
    val initial = score(0f)
    var best = initial
    var angle = 0f
    for (step in -16..16) {
      val value = score(step * .5f)
      if (value > best) {
        best = value
        angle = step * .5f
      }
    }
    if (best <= initial * 1.08 || abs(angle) >= 8f) return 0f
    val coarse = angle
    for (step in -4..4) {
      val candidate = coarse + step * .1f
      val value = score(candidate)
      if (value > best) {
        best = value
        angle = candidate
      }
    }
    return if (best > initial * 1.15) angle else 0f
  }
}

private fun sample(item: ScanPage): Sample {
  val image = item.copy(tone = ScanTone.Original).render(640)
  return try { Sample(image) } finally { image.recycle() }
}

internal fun ScanPage.straighten() = copy(angle = sample(copy(angle = 0f)).skew())

internal fun ScanPage.detect(): ScanPage {
  val full = copy(crop = corners(), angle = 0f)
  val image = sample(full)
  val cut = full.copy(crop = image.bounds())
  val upright = if (cut.crop.contentEquals(full.crop)) image else sample(cut)
  return cut.copy(angle = upright.skew())
}
