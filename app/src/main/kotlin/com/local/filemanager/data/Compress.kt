package com.local.filemanager.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.DataInputStream
import java.io.IOException
import java.util.IdentityHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class PdfQuality(val edge: Int, val quality: Int) {
  Detail(2560, 89), Balanced(1920, 76), Small(1280, 58),
}

private fun PDImageXObject.jpeg(sample: Int): Bitmap? {
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  cosObject.createRawInputStream().use { BitmapFactory.decodeStream(it, null, options) }
  if (options.outWidth != width || options.outHeight != height || options.outMimeType != "image/jpeg") return null
  options.inJustDecodeBounds = false
  options.inSampleSize = sample
  return cosObject.createRawInputStream().use { BitmapFactory.decodeStream(it, null, options) }
}

// sample the decoded rows directly so large scans don't need a full-size bitmap
private suspend fun PDImageXObject.pixels(sample: Int, channels: Int): Bitmap {
  val bitmap = Bitmap.createBitmap((width + sample - 1) / sample, (height + sample - 1) / sample, Bitmap.Config.ARGB_8888)
  try {
    val row = ByteArray(width * channels)
    val pixels = IntArray(bitmap.width)
    DataInputStream(cosObject.createInputStream()).use { input ->
      val context = currentCoroutineContext()
      for (y in 0 until height) {
        context.ensureActive()
        input.readFully(row)
        if (y % sample != 0) continue
        for (x in pixels.indices) {
          val i = x * channels * sample
          val r = row[i].toInt() and 255
          val g = if (channels == 1) r else (row[i + 1].toInt() and 255)
          val b = if (channels == 1) r else (row[i + 2].toInt() and 255)
          pixels[x] = android.graphics.Color.rgb(r, g, b)
        }
        bitmap.setPixels(pixels, 0, pixels.size, 0, y / sample, pixels.size, 1)
      }
    }
    return bitmap
  } catch (error: Throwable) {
    bitmap.recycle()
    throw error
  }
}

private suspend fun PDImageXObject.reduce(document: PDDocument, preset: PdfQuality): PDImageXObject? {
  val stream = cosObject
  if (bitsPerComponent != 8 || isStencil || stream.length < 8192L ||
    width !in 1..65535 || height !in 1..65535 || width.toLong() * height > 120_000_000L ||
    stream.containsKey(COSName.SMASK) || stream.containsKey(COSName.MASK) || stream.containsKey(COSName.DECODE)
  ) return null
  val channels = when (stream.getDictionaryObject(COSName.COLORSPACE)) {
    COSName.DEVICERGB -> 3
    COSName.DEVICEGRAY -> 1
    else -> return null
  }
  val filters = stream.getDictionaryObject(COSName.FILTER)
  val filter = if (filters is COSArray && filters.size() == 1) filters.getObject(0) else filters
  var sample = 1
  val limit = minOf(6_000_000L, Runtime.getRuntime().maxMemory() / 32)
  while (maxOf(width, height) >= 2 * preset.edge * sample ||
    width.toLong() * height > limit * sample * sample) sample *= 2
  val image = when (filter) {
    COSName.DCT_DECODE -> if (stream.containsKey(COSName.DECODE_PARMS)) null else jpeg(sample)
    COSName.FLATE_DECODE, null -> pixels(sample, channels)
    else -> null
  } ?: return null
  try {
    val ratio = minOf(1f, preset.edge.toFloat() / maxOf(image.width, image.height))
    val smaller = if (ratio == 1f) image else Bitmap.createScaledBitmap(
      image, (image.width * ratio).roundToInt().coerceAtLeast(1), (image.height * ratio).roundToInt().coerceAtLeast(1), true,
    )
    try {
      currentCoroutineContext().ensureActive()
      smaller.setHasAlpha(false)
      val replacement = JPEGFactory.createFromImage(document, smaller, preset.quality / 100f)
      if (replacement.cosObject.length !in 1L until stream.length) return null
      for (key in listOf(COSName.OC, COSName.INTERPOLATE, COSName.STRUCT_PARENT, COSName.INTENT)) {
        stream.getItem(key)?.let { replacement.cosObject.setItem(key, it) }
      }
      return replacement
    } finally {
      if (smaller !== image) smaller.recycle()
    }
  } finally {
    image.recycle()
  }
}

internal suspend fun PDDocument.compress(preset: PdfQuality, progress: (Int) -> Unit) {
  val seen = mutableSetOf<COSDictionary>()
  val converted = IdentityHashMap<COSStream, PDImageXObject?>()
  suspend fun visit(resources: PDResources?, depth: Int) {
    if (resources == null || depth > 24 || !seen.add(resources.cosObject)) return
    for (name in resources.xObjectNames.toList()) {
      currentCoroutineContext().ensureActive()
      try {
        when (val item = resources.getXObject(name)) {
          is PDImageXObject -> {
            val stream = item.cosObject
            if (!converted.containsKey(stream)) converted[stream] = item.reduce(this@compress, preset)
            converted[stream]?.let { resources.put(name, it) }
          }
          is PDFormXObject -> visit(item.resources, depth + 1)
        }
      } catch (_: IOException) {
        // keep the original object if its image codec is unsupported
      }
    }
  }
  for ((index, page) in pages.withIndex()) {
    currentCoroutineContext().ensureActive()
    progress(index)
    visit(page.resources, 0)
    val streams = page.contentStreams.asSequence().toList()
    val compact = streams.map { stream ->
      val data = stream.cosObject
      if (data.length < 512L || data.keySet().any { it != COSName.LENGTH }) stream
      else PDStream(this, data.createRawInputStream(), COSName.FLATE_DECODE).takeIf { it.cosObject.length < data.length } ?: stream
    }
    if (compact != streams) page.setContents(compact)
  }
}
