package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Matrix
import java.io.RandomAccessFile
import java.util.zip.Inflater
import kotlin.math.pow

private class Tiff(private val file: RandomAccessFile) {
  private val little = when (file.readUnsignedShort()) {
    0x4949 -> true
    0x4d4d -> false
    else -> error("tiff")
  }

  private fun short(): Int {
    val n = file.readUnsignedShort()
    return if (little) (n ushr 8) or ((n and 255) shl 8) else n
  }

  private fun int(): Int {
    val n = file.readInt()
    return if (little) Integer.reverseBytes(n) else n
  }

  private val tags = mutableMapOf<Int, Long>()
  private fun tags(at: Int): Int {
    tags.clear()
    file.seek(at.toLong())
    val count = short()
    bound(count in 1..8192)
    repeat(count) {
      tags[short()] = file.filePointer
      file.skipBytes(10)
    }
    return int()
  }

  private fun values(tag: Int, limit: Int = 65536): IntArray {
    val position = tags[tag] ?: return IntArray(0)
    file.seek(position)
    val kind = short()
    val width = when (kind) {
      1, 7 -> 1
      3 -> 2
      4, 13 -> 4
      5 -> 8
      else -> error("type")
    }
    val count = int()
    bound(count in 1..limit)
    if (count * width > 4) file.seek(int().toLong())
    return IntArray(count) {
      when (width) {
        1 -> file.readUnsignedByte()
        2 -> short()
        4 -> int()
        else -> int() / maxOf(1, int())
      }
    }
  }

  private fun tag(id: Int, fallback: Int = 0) = values(id, 16).firstOrNull() ?: fallback

  fun read(index: Int, edge: Int, raw: Boolean): RasterLayer {
    require(short() == 42)
    var next = int()
    val pages = linkedSetOf<Int>()
    while (next != 0) {
      bound(next >= 8 && pages.size < 4096 && pages.add(next))
      file.seek(next.toLong())
      val entries = short()
      file.skipBytes(12 * entries)
      next = int()
    }
    tags(pages.elementAt(index))
    var angle = tag(274, 1)
    if (raw && tag(262) != 32803) {
      for (part in values(330, 128)) {
        tags(part)
        if (tag(262) == 32803) break
      }
      angle = tag(274, angle)
    }
    val width = tag(256)
    val height = tag(257)
    val mode = tag(262)
    val channels = tag(277, 1)
    val depth = tag(258, 1)
    val strips = values(273)
    val sizes = values(279)
    val rows = tag(278, height).let { if (it == -1) height else it }
    val compression = tag(259, 1)
    val predictor = tag(317, 1)
    val palette = if (mode == 3) values(320) else null
    require(tag(284, 1) == 1 && predictor in 1..2 && channels in 1..4)
    require(mode in 0..3 || mode == 32803)
    require(mode != 2 || channels >= 3)
    require(depth in setOf(1, 2, 4, 8, 10, 12, 14, 16) && (depth >= 8 || channels == 1))
    require(predictor != 2 || depth == 8)
    require(strips.size == sizes.size && strips.isNotEmpty())
    require(rows > 0 && rows.toLong() * strips.size >= height)
    val plane = Plane(width, height, edge, if (mode == 32803) 2 else 1)
    val stride = (width * channels * depth + 7) / 8
    val cfa = if (mode == 32803) values(33422, 4) else null
    if (cfa != null) require(channels == 1 && cfa.size == 4 && cfa.sorted() == listOf(0, 1, 1, 2))
    val black = if (cfa != null) tag(50714) else 0
    val white = if (cfa != null) tag(50717, (1 shl depth) - 1) else (1 shl depth) - 1
    val gamma = if (cfa != null) IntArray(1 shl depth) {
      (((it - black).toDouble() / maxOf(1, white - black)).coerceIn(0.0, 1.0).pow(1.0 / 2.2) * 255).toInt()
    } else null
    var y = 0
    var previous = IntArray(plane.w)
    for (strip in strips.indices) {
      if (y >= height) break
      val lines = minOf(rows, height - y)
      val limit = stride.toLong() * lines
      file.seek(strips[strip].toLong())
      val chunk = if (compression == 1) {
        require(sizes[strip] >= limit)
        null
      } else {
        bound(sizes[strip] in 1..(24 shl 20) && limit in 1..(24L shl 20))
        val data = ByteArray(sizes[strip]).also { file.readFully(it) }
        when (compression) {
          32773 -> data.unpackBits(limit.toInt())
          8, 32946 -> data.unzip(limit.toInt())
          5 -> data.lzw(limit.toInt())
          else -> error("compression")
        }
      }
      val row = ByteArray(stride + 2)
      repeat(lines) { n ->
        if (chunk == null) file.readFully(row, 0, stride)
        else chunk.copyInto(row, 0, n * stride, (n + 1) * stride)
        if (predictor == 2) for (pos in channels until stride) row[pos] = (row[pos] + row[pos - channels]).toByte()
        fun sample(index: Int): Int {
          val bit = index * depth
          val pos = bit ushr 3
          val hi = row[pos].toInt() and 255
          if (depth == 8) return hi
          val mid = row[pos + 1].toInt() and 255
          if (depth == 16) return if (little) (mid shl 8) or hi else (hi shl 8) or mid
          val bits = (hi shl 16) or (mid shl 8) or (row[pos + 2].toInt() and 255)
          return (bits ushr (24 - (bit and 7) - depth)) and ((1 shl depth) - 1)
        }
        fun component(position: Int) = sample(position) * 255 / white
        val rowInBlock = y % plane.step
        if (rowInBlock == 0 || (cfa != null && rowInBlock == 1)) {
          for (i in 0 until plane.w) {
            val x = i * plane.step
            val start = x * channels
            val pixel = y / plane.step * plane.w + i
            if (cfa != null && gamma != null) {
              var value = if (rowInBlock == 0) 0 else previous[i]
              for (dx in 0..1) {
                val kind = cfa[(y and 1) * 2 + ((x + dx) and 1)]
                val tone = gamma[sample(minOf(x + dx, width - 1))]
                value += (if (kind == 1) tone / 2 else tone) shl (16 - kind * 8)
              }
              previous[i] = value
              plane.pixels[pixel] = 0xff000000.toInt() or value
            } else {
              val rgb = when (mode) {
                2 -> (component(start) shl 16) or (component(start + 1) shl 8) or component(start + 2)
                3 -> {
                  val color = sample(start)
                  val colors = checkNotNull(palette)
                  val offset = 1 shl depth
                  (colors[color] ushr 8 shl 16) or (colors[color + offset] ushr 8 shl 8) or
                    (colors[color + 2 * offset] ushr 8)
                }
                else -> (if (mode == 0) 255 - component(start) else component(start)) * 0x010101
              }
              val alpha = if (channels == 4 || channels == 2) component(start + channels - 1) else 255
              plane.pixels[pixel] = (alpha shl 24) or rgb
            }
          }
        }
        y++
      }
    }
    val bitmap = plane.bitmap()
    val display = if (angle !in 2..8) bitmap else {
      val transform = Matrix()
      if (angle in setOf(2, 4, 5, 7)) transform.postScale(-1f, 1f)
      transform.postRotate(when (angle) { 3, 4 -> 180f; 6, 7 -> 90f; 5, 8 -> -90f; else -> 0f })
      Bitmap.createBitmap(bitmap, 0, 0, plane.w, plane.h, transform, false)
    }
    return RasterLayer(List(pages.size) { "" }, display)
  }
}

private fun ByteArray.unzip(size: Int): ByteArray {
  val stream = Inflater()
  val result = ByteArray(size)
  try {
    stream.setInput(this)
    var used = 0
    while (used < size) {
      val read = stream.inflate(result, used, size - used)
      require(read > 0)
      used += read
    }
    return result
  } finally { stream.end() }
}

private fun ByteArray.lzw(size: Int): ByteArray {
  val result = ByteArray(size)
  val head = IntArray(4096)
  val tail = ByteArray(4096) { it.toByte() }
  val stack = ByteArray(4096)
  var width = 9
  var next = 258
  var previous = -1
  var used = 0
  var bits = 0
  var first = 0.toByte()
  while (used < size) {
    var code = 0
    repeat(width) {
      code = (code shl 1) or ((this[bits ushr 3].toInt() ushr (7 - (bits and 7))) and 1)
      bits++
    }
    when (code) {
      256 -> { width = 9; next = 258; previous = -1; continue }
      257 -> break
    }
    require(code <= next && (previous >= 0 || code < 256))
    var at = code
    var top = 0
    if (at == next) {
      stack[top++] = first
      at = previous
    }
    while (at >= 258) {
      stack[top++] = tail[at]
      at = head[at]
    }
    first = at.toByte()
    stack[top++] = first
    while (top > 0) result[used++] = stack[--top]
    if (previous != -1 && next < 4096) {
      head[next] = previous
      tail[next++] = first
      if (width < 12 && next == (1 shl width) - 1) width++
    }
    previous = code
  }
  require(used == size)
  return result
}

internal fun RandomAccessFile.tiff(index: Int, edge: Int, raw: Boolean = false) = Tiff(this).read(index, edge, raw)
