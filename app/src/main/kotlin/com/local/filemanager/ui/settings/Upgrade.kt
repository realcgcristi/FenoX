package com.local.filemanager.ui.settings

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val tail = 512 * 1024
private const val gap = 1024 * 1024
private data class Payload(val name: String, val crc: Int, val method: Int, val raw: Int, val length: Int)
private data class Span(val offset: Int, val end: Int, val payload: Payload)
private data class Header(val position: Int, val entry: Payload)

private fun ByteBuffer.short(at: Int) = getShort(at).toInt() and 65535

// only conventional aligned APKs without ZIP64 or streaming descriptors are eligible
private fun index(bytes: ByteArray, length: Int): List<Span> {
  val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
  val end = bytes.size - 22
  require(buffer.getInt(end) == 0x06054b50 && buffer.short(end + 20) == 0)
  val count = buffer.short(end + 10)
  require(count in 2..8192)
  var at = buffer.getInt(end + 16) - (length - bytes.size)
  require(at in 0 until end && end - at == buffer.getInt(end + 12))
  val headers = List(count) {
    require(buffer.getInt(at) == 0x02014b50 && buffer.short(at + 8) and 9 == 0)
    val size = buffer.getInt(at + 20)
    val nameSize = buffer.short(at + 28)
    val start = buffer.getInt(at + 42)
    require(start in 0 until length && size in 0..length && nameSize in 1..1024)
    val payload = Payload(String(bytes, at + 46, nameSize, Charsets.UTF_8), buffer.getInt(at + 16),
      buffer.short(at + 10), buffer.getInt(at + 24), size)
    at += 46 + nameSize + buffer.short(at + 30) + buffer.short(at + 32)
    Header(start, payload)
  }.sortedBy { it.position }
  require(at == end)
  // the final entry can be followed by a signing block
  return headers.zipWithNext().mapNotNull { (item, next) ->
    val start = next.position - item.entry.length
    require(start >= item.position + 30)
    if (item.entry.length > gap) Span(start, next.position, item.entry) else null
  }
}

internal suspend fun reconstruct(
  installed: File, output: File, size: Long, progress: (Long) -> Unit, fetch: suspend (Int, Int) -> ByteArray,
): Boolean {
  if (size !in 8L * gap..200L * gap || installed.length() !in tail.toLong()..200L * gap ||
    output.parentFile!!.usableSpace < size + 8L * gap) return false
  val length = size.toInt()
  RandomAccessFile(installed, "r").use { source ->
    source.seek(source.length() - tail)
    val old = index(ByteArray(tail).also { source.readFully(it) }, source.length().toInt()).associateBy { it.payload }
    if (old.isEmpty()) return false
    val footer = fetch(length - tail, length)
    require(footer.size == tail)
    val reuse = index(footer, length).filter { it.payload in old && it.end <= length - tail }
    if (reuse.size !in 1..48 || reuse.sumOf { it.payload.length } < length / 4) return false
    output.outputStream().buffered(65536).use { out ->
      val buffer = ByteArray(65536)
      var written = 0
      suspend fun download(end: Int) {
        while (written < end) {
          currentCoroutineContext().ensureActive()
          val next = minOf(end, written + 4 * gap)
          val bytes = fetch(written, next)
          require(bytes.size == next - written)
          out.write(bytes)
          written = next
          progress(written.toLong())
        }
      }
      for (part in reuse) {
        download(part.offset)
        source.seek(old.getValue(part.payload).offset.toLong())
        while (written < part.end) {
          currentCoroutineContext().ensureActive()
          val chunk = minOf(buffer.size, part.end - written)
          source.readFully(buffer, 0, chunk)
          out.write(buffer, 0, chunk)
          written += chunk
        }
        progress(written.toLong())
      }
      download(length - tail)
      out.write(footer)
    }
  }
  return true
}
