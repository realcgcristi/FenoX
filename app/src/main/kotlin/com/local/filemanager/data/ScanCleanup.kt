package com.local.filemanager.data

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class ScanTone { Original, Paper, Ink }

private fun brightness(rgb: Int) = ((rgb shr 16 and 255) * 54 + (rgb shr 8 and 255) * 183 + (rgb and 255) * 19) shr 8

internal fun Bitmap.clean(tone: ScanTone) {
  if (tone == ScanTone.Original) return
  val block = (max(width, height) / 30).coerceIn(12, 144)
  val columns = (width + block - 1) / block
  val rows = (height + block - 1) / block
  val pixels = IntArray(width)
  val levels = IntArray(rows * columns)
  val histograms = Array(columns) { IntArray(256) }
  // estimate paper brightness from the lightest fifth of each tile
  for (row in 0 until rows) {
    for (histogram in histograms) histogram.fill(0)
    val top = row * block
    val bottom = min(top + block, height)
    for (y in top until bottom) {
      getPixels(pixels, 0, width, 0, y, width, 1)
      for (x in pixels.indices) histograms[x / block][brightness(pixels[x])]++
    }
    for (col in 0 until columns) {
      var count = ((bottom - top) * min(block, width - col * block) / 5).coerceAtLeast(1)
      val histogram = histograms[col]
      var light = 255
      while (light > 90) {
        count -= histogram[light]
        if (count <= 0) break
        light--
      }
      levels[row * columns + col] = light
    }
  }
  val scale = FloatArray(columns)
  val gains = IntArray(width)
  for (y in 0 until height) {
    val fy = (y.toFloat() / block - .5f).coerceIn(0f, rows - 1f)
    val a = fy.toInt()
    val b = min(a + 1, rows - 1)
    for (i in scale.indices) scale[i] = levels[a * columns + i] * (1f - (fy - a)) + levels[b * columns + i] * (fy - a)
    getPixels(pixels, 0, width, 0, y, width, 1)
    for (x in gains.indices) {
      val fx = (x.toFloat() / block - .5f).coerceIn(0f, columns - 1f)
      val i = fx.toInt()
      val white = scale[i] * (1f - (fx - i)) + scale[min(i + 1, columns - 1)] * (fx - i)
      val rgb = pixels[x]
      gains[x] = if (tone == ScanTone.Ink) {
        if (brightness(rgb) < white * .83f) Color.BLACK else Color.WHITE
      } else {
        val gain = (267f * 256f / white).roundToInt()
        fun channel(value: Int) = (((value and 255) * gain shr 8) - 8).coerceIn(0, 255)
        Color.rgb(channel(rgb shr 16), channel(rgb shr 8), channel(rgb))
      }
    }
    setPixels(gains, 0, width, 0, y, width, 1)
  }
}
