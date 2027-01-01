package com.local.filemanager.ui.viewer

import java.io.RandomAccessFile
import java.util.zip.Inflater
import kotlin.math.abs

private data class PsdChannel(val id: Int, val size: Int)
private class PsdLayer(
  val width: Int, val height: Int, val channels: List<PsdChannel>, val name: String,
) {
  var offset = 0L
}

private fun RandomAccessFile.limit(size: Int): Long {
  val end = filePointer + size
  bound(size >= 0 && end <= length())
  return end
}

private fun RandomAccessFile.section() = seek(limit(readInt()))

private fun RandomAccessFile.layers(end: Long): Pair<Boolean, List<PsdLayer>> {
  if (end == filePointer) return false to emptyList()
  val block = limit(readInt())
  require(block <= end)
  if (block == filePointer) return false to emptyList()
  val number = readShort().toInt()
  bound(abs(number) <= 4096)
  val list = List(abs(number)) {
    val top = readInt()
    val left = readInt()
    val bottom = readInt()
    val right = readInt()
    val count = readUnsignedShort()
    bound(count <= 56)
    val ids = List(count) {
      val channel = readShort().toInt()
      val size = readInt()
      bound(size >= 0)
      PsdChannel(channel, size)
    }
    skipBytes(12)
    val extra = limit(readInt())
    require(extra <= block)
    section()
    section()
    val length = readUnsignedByte()
    val bytes = ByteArray(length)
    readFully(bytes)
    var title = String(bytes, Charsets.ISO_8859_1)
    skipBytes((3 - length) and 3)
    while (filePointer + 12 <= extra) {
      if (readInt() != 0x3842494d) break
      val tag = readInt()
      val size = readInt()
      val next = limit(size)
      require(next <= extra)
      if (tag == 0x6c756e69 && size >= 4) {
        val n = readInt()
        if (n in 1..2048 && n * 2 + 4 <= size) {
          title = String(ByteArray(n * 2).also { readFully(it) }, Charsets.UTF_16BE).trimEnd('\u0000')
        }
      }
      seek(next + (size and 1))
    }
    seek(extra)
    PsdLayer(right - left, bottom - top, ids, title)
  }
  for (layer in list) {
    layer.offset = filePointer
    for (channel in layer.channels) seek(limit(channel.size))
    require(filePointer <= block)
  }
  return (number < 0) to list.filter { it.width > 0 && it.height > 0 && it.channels.any { c -> c.id == 0 } }
}

private fun RandomAccessFile.psdPlane(
  surface: Plane, id: Int, depth: Int, gray: Boolean, rows: IntArray?, index: Int, compressed: ByteArray? = null,
) {
  val stride = surface.width * (depth / 8)
  val row = ByteArray(stride)
  for (y in 0 until surface.height) {
    val count = rows?.get(index * surface.height + y) ?: stride
    if (y % surface.step != 0 || id !in -1..2) {
      if (compressed == null) seek(limit(count))
      continue
    }
    val raw = when {
      compressed != null -> compressed.copyInto(row, 0, stride * y, stride * (y + 1))
      rows == null -> row.also { readFully(it) }
      else -> ByteArray(count).also { readFully(it) }.unpackBits(stride)
    }
    var out = y / surface.step * surface.w
    for (x in 0 until surface.width step surface.step) {
      val channel = raw[x * (depth / 8)].toInt() and 255
      val old = surface.pixels[out]
      surface.pixels[out++] = when {
        id == -1 -> (old and 0xffffff) or (channel shl 24)
        gray -> (old and 0xff000000.toInt()) or (channel * 0x010101)
        else -> old or (channel shl (16 - id * 8))
      }
    }
  }
}

private fun RandomAccessFile.psdZip(end: Long, plane: Plane, count: Int, depth: Int, prediction: Boolean): ByteArray {
  val stride = plane.width * (depth / 8)
  val total = stride.toLong() * plane.height * count
  bound(total in 1..(24L shl 20) && end - filePointer in 1..(24L shl 20))
  val data = ByteArray(total.toInt())
  val stream = Inflater()
  try {
    stream.setInput(ByteArray((end - filePointer).toInt()).also { readFully(it) })
    var out = 0
    while (out < data.size) {
      val n = stream.inflate(data, out, data.size - out)
      require(n > 0)
      out += n
    }
  } finally { stream.end() }
  if (prediction) {
    require(depth == 8)
    for (start in data.indices step stride) for (x in start + 1 until start + stride)
      data[x] = (data[x].toInt() + data[x - 1]).toByte()
  }
  return data
}

internal fun RandomAccessFile.photoshop(index: Int, edge: Int): RasterLayer {
  require(readInt() == 0x38425053 && readUnsignedShort() == 1)
  skipBytes(6)
  val channels = readUnsignedShort()
  val height = readInt()
  val width = readInt()
  val depth = readUnsignedShort()
  val mode = readUnsignedShort()
  val gray = mode == 1
  bound(channels in 1..56 && (depth == 8 || depth == 16) && (gray || mode == 3))
  section()
  section()
  val end = limit(readInt())
  val (transparent, layers) = layers(end)
  val names = listOf("") + layers.map { it.name }
  if (index == 0) {
    val plane = Plane(width, height, edge)
    seek(end)
    val encoding = readUnsignedShort()
    require(encoding in 0..3)
    val rows = if (encoding == 1) IntArray(channels * height) { readUnsignedShort() } else null
    val zip = if (encoding >= 2) psdZip(length(), plane, channels, depth, encoding == 3) else null
    val color = if (gray) 1 else 3
    for (channel in 0 until minOf(channels, color + if (transparent) 1 else 0)) {
      val raw = zip?.let {
        val n = it.size / channels
        it.copyOfRange(channel * n, (channel + 1) * n)
      }
      psdPlane(plane, if (channel == color) -1 else channel, depth, gray, rows, channel, raw)
    }
    return RasterLayer(names, plane.bitmap())
  }
  val layer = layers[index - 1]
  val plane = Plane(layer.width, layer.height, edge)
  seek(layer.offset)
  for (channel in layer.channels) {
    val next = limit(channel.size)
    if (channel.id in -1..(if (gray) 0 else 2) && channel.size >= 2) {
      val encoding = readUnsignedShort()
      require(encoding in 0..3)
      val rows = if (encoding == 1) IntArray(layer.height) { readUnsignedShort() } else null
      val zip = if (encoding >= 2) psdZip(next, plane, 1, depth, encoding == 3) else null
      psdPlane(plane, channel.id, depth, gray, rows, 0, zip)
      require(filePointer <= next)
    }
    seek(next)
  }
  return RasterLayer(names, plane.bitmap())
}
