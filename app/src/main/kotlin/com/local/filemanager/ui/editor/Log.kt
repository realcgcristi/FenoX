package com.local.filemanager.ui.editor

import androidx.compose.ui.text.TextRange
import java.io.RandomAccessFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val block = 64 * 1024L

internal class LogPage(
  val number: Long,
  val pages: Long,
  val bytes: Long,
  val modified: Long,
  val codec: Encoding,
  val draft: Draft,
  val first: Long?,
  val breaks: Int,
  val hit: TextRange? = null,
  val query: String = "",
  val flags: Match = Match(),
)

internal class Log(private val file: RandomAccessFile, private val modified: Long, encoding: Encoding?) {
  private val bytes = file.length()
  private val codec = Encoding.detect(ByteArray(minOf(bytes, 3).toInt()).also { file.readFully(it) }, encoding)
  private val start = codec.prefix.size.toLong()
  private val pages = 1 + (bytes - start - 1).coerceAtLeast(0) / block
  private val cache = object : LinkedHashMap<Long, String>(4, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, String>?) = size > 3
  }

  private fun unit(at: Long): Int {
    file.seek(at)
    return when (codec.charset) {
      Charsets.UTF_16LE -> file.readUnsignedByte() or (file.readUnsignedByte() shl 8)
      Charsets.UTF_16BE -> file.readUnsignedShort()
      else -> file.readUnsignedByte()
    }
  }

  // both neighbours choose the same boundary, including for CRLF and surrogate pairs
  internal fun boundary(part: Long): Long {
    if (part >= pages) return bytes
    val offset = start + part * block
    if (offset <= start) return start
    val wide = codec.charset == Charsets.UTF_16LE || codec.charset == Charsets.UTF_16BE
    if (wide && offset + 1 >= bytes) return offset
    val first = unit(offset)
    if (first == 10) {
      val previous = offset - if (wide) 2 else 1
      if (unit(previous) == 13) return previous
    }
    if (wide && first in 0xDC00..0xDFFF) return offset - 2
    if (codec.charset == Charsets.UTF_8 && first in 0x80..0xBF) {
      for (i in 1L..3L) if (unit(offset - i) !in 0x80..0xBF) return offset - i
    }
    return offset
  }

  private fun read(part: Long): String {
    if (part !in 0 until pages) return ""
    return cache.getOrPut(part) {
      val first = boundary(part)
      val end = boundary(part + 1)
      val data = ByteArray((end - first).toInt())
      file.seek(first)
      file.readFully(data)
      codec.decode(data, partial = end == bytes).normalized()
    }
  }

  private fun page(
    part: Long, first: Long?, cursor: Int = 0, hit: TextRange? = null,
    query: String = "", flags: Match = Match(), tail: Boolean = false,
  ): LogPage {
    val body = read(part)
    val visible = when {
      tail && part > 0 && body.length < 8192 -> {
        val prior = read(part - 1)
        prior.substring(prior.edge(prior.length - 8192)) + body
      }
      hit != null && hit.end > body.length -> body + read(part + 1).take(hit.end - body.length)
      else -> body
    }
    val draft = Draft(visible)
    draft.locate(if (tail) visible.length else cursor)
    return LogPage(part, pages, bytes, modified, codec, draft, first, body.count { it == '\n' }, hit, query, flags)
  }

  private fun same(old: LogPage?) = old != null && old.bytes == bytes && old.modified == modified && old.codec == codec

  fun at(requested: Long, old: LogPage?): LogPage {
    val part = requested.coerceIn(0, pages - 1)
    val base = old?.first
    val first = when {
      part == 0L -> 0L
      old == null || base == null || !same(old) -> null
      part == old.number -> base
      part == old.number + 1 -> base + old.breaks
      part == old.number - 1 -> base - read(part).count { it == '\n' }
      else -> null
    }
    return page(part, first)
  }

  fun tail(old: LogPage?): LogPage {
    if (old != null && same(old)) return old
    return page(pages - 1, if (pages == 1L) 0 else null, tail = true)
  }

  suspend fun line(target: Long): LogPage? {
    val job = currentCoroutineContext()
    var first = 1L
    for (part in 0 until pages) {
      job.ensureActive()
      val text = read(part)
      var current = first
      var at = 0
      while (current < target) {
        val found = text.indexOf('\n', at)
        if (found < 0) break
        current++
        at = found + 1
      }
      if (current == target && (at < text.length || part == pages - 1)) return page(part, first - 1, at)
      first = current
    }
    return null
  }

  suspend fun search(origin: LogPage, query: String, flags: Match, reverse: Boolean): LogPage? {
    require(query.isNotEmpty())
    val job = currentCoroutineContext()
    var part = origin.number.coerceAtMost(pages - 1)
    var base = origin.first.takeIf { same(origin) }
    val previous = origin.hit?.takeIf { same(origin) && origin.query == query && origin.flags == flags }
    for (step in 0..pages) {
      job.ensureActive()
      val text = read(part)
      if (part == 0L) base = 0L
      val prefix = read(part - 1).takeLast(2)
      val sample = prefix + text + read(part + 1).take(query.length + 2)
      val start = when {
        step == 0L && previous != null -> if (reverse) previous.start - 1 else previous.end
        reverse -> text.lastIndex
        else -> 0
      }
      val match = flags.next(sample, query, prefix.length + start, reverse) - prefix.length
      if (match in text.indices) return page(part, base, match, TextRange(match, match + query.length), query, flags)
      if (reverse) {
        part = if (part == 0L) pages - 1 else part - 1
        base = if (part == pages - 1) null else base?.minus(read(part).count { it == '\n' })
      } else {
        part = (part + 1) % pages
        base = base?.plus(text.count { it == '\n' })
      }
    }
    return null
  }
}
