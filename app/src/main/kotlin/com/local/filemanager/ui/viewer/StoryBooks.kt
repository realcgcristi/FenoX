package com.local.filemanager.ui.viewer

import android.text.Html
import android.util.Xml
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser

internal val storyFormats = setOf("fb2", "mobi", "prc", "djvu", "djv")
private const val maxText = 8 * 1024 * 1024

private class Chapters {
  val pages = mutableListOf<DocumentPage>()
  private var current = mutableListOf<Paragraph>()
  private var size = 0
  private var total = 0

  fun flush() {
    if (current.isNotEmpty()) pages.add(DocumentPage(current))
    bound(pages.size <= 4096)
    current = mutableListOf()
    size = 0
  }

  fun line(value: String, title: Boolean) {
    var text = value.trim()
    if (title && size > 600) flush()
    total += text.length
    bound(total <= maxText)
    while (text.isNotBlank()) {
      val end = if (text.length <= 8192) text.length else text.lastIndexOf(' ', 8192)
        .takeIf { it > 4096 } ?: if (text[8191].isHighSurrogate()) 8191 else 8192
      if (current.size >= 64 || size + end > 16000) flush()
      current.add(Paragraph(text.substring(0, end), title))
      size += end
      text = text.substring(end)
    }
  }
}

private fun File.fiction(job: Job, chapters: Chapters) = inputStream().buffered().use { stream ->
  val xml = Xml.newPullParser()
  xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  xml.setInput(stream, null)
  var body = false
  var heading = false
  val line = StringBuilder()
  var paragraph = 0
  while (true) {
    job.ensureActive()
    when (xml.nextToken()) {
      XmlPullParser.END_DOCUMENT -> break
      XmlPullParser.DOCDECL -> error("doctype")
      XmlPullParser.START_TAG -> {
        bound(xml.depth <= 128)
        when (xml.name) {
          "body" -> body = true
          "title" -> heading = true
          "p", "v", "subtitle", "text-author" -> if (body && paragraph == 0) paragraph = xml.depth
        }
      }
      XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> if (paragraph != 0) {
        bound(line.length + (xml.text?.length ?: 0) <= 65536)
        line.append(xml.text.orEmpty())
      }
      XmlPullParser.END_TAG -> {
        if (paragraph == xml.depth) {
          chapters.line(line.toString(), heading || xml.name == "subtitle")
          paragraph = 0
          line.clear()
        }
        when (xml.name) {
          "body" -> body = false
          "title" -> heading = false
        }
      }
    }
  }
}

private fun ByteArray.unit(at: Int) = this[at].toInt() and 255

private fun ByteArray.unpack(flags: Int, packed: Boolean): ByteArray {
  var end = size
  var extras = flags ushr 1
  while (extras > 0) {
    if (extras and 1 != 0) {
      var drop = 0
      for (i in maxOf(0, end - 4) until end) {
        val n = unit(i)
        if (n >= 128) drop = 0
        drop = (drop shl 7) or (n and 127)
      }
      bound(drop in 1..end)
      end -= drop
    }
    extras = extras ushr 1
  }
  if (flags and 1 != 0) end -= 1 + (unit(end - 1) and 3)
  bound(end in 0..65536)
  if (!packed) return copyOf(end)
  val out = ByteArray(65536)
  var cursor = 0
  var used = 0
  while (cursor < end) {
    val n = unit(cursor++)
    bound(used <= out.size - 10)
    when (n) {
      in 1..8 -> {
        bound(cursor + n <= end)
        copyInto(out, used, cursor, cursor + n)
        cursor += n
        used += n
      }
      in 128..191 -> {
        bound(cursor < end)
        val pair = ((n and 63) shl 8) or unit(cursor++)
        val back = pair ushr 3
        bound(back in 1..used)
        repeat((pair and 7) + 3) {
          out[used] = out[used - back]
          used++
        }
      }
      in 192..255 -> {
        out[used++] = 32
        out[used++] = (n xor 128).toByte()
      }
      else -> out[used++] = n.toByte()
    }
  }
  return out.copyOf(used)
}

private fun File.palm(job: Job, chapters: Chapters) = RandomAccessFile(this, "r").use { file ->
  file.seek(60)
  val kind = file.readLong()
  val mobi = kind == 0x424f4f4b4d4f4249L
  require(mobi || kind == 0x5445587452454164L)
  file.seek(76)
  val count = file.readUnsignedShort()
  val offsets = List(count) { file.readInt().also { file.skipBytes(4) } } + file.length().toInt()
  bound(count > 1 && offsets.first() >= 78 + 8 * count && offsets.zipWithNext().all { it.second >= it.first })
  file.seek(offsets.first().toLong())
  val compression = file.readUnsignedShort()
  require(compression == 1 || compression == 2)
  file.skipBytes(2)
  val length = file.readInt()
  val records = file.readUnsignedShort()
  bound(length in 1..maxText && records in 1 until count)
  file.skipBytes(2)
  require(file.readUnsignedShort() == 0)
  file.skipBytes(2)
  var flags = 0
  var encoding = 1252
  if (mobi) {
    require(file.readInt() == 0x4d4f4249)
    val header = file.readInt()
    file.skipBytes(4)
    encoding = file.readInt()
    require(encoding == 1252 || encoding == 65001)
    if (header >= 228 && offsets[1] - offsets[0] >= 244) {
      file.seek(offsets[0] + 242L)
      flags = file.readUnsignedShort()
    }
  }
  val stream = ByteArrayOutputStream(length)
  for (i in 1..records) {
    job.ensureActive()
    val size = offsets[i + 1] - offsets[i]
    bound(size in 1..131072)
    file.seek(offsets[i].toLong())
    val bytes = ByteArray(size).also { file.readFully(it) }.unpack(flags, compression == 2)
    stream.write(bytes, 0, minOf(bytes.size, length - stream.size()))
    if (stream.size() == length) break
  }
  require(stream.size() == length)
  val text = stream.toString(if (encoding == 65001) "UTF-8" else "windows-1252")
  if (!mobi) text.lineSequence().forEach { chapters.line(it, false) }
  else {
    val blocks = Regex("(?i)(?<=</p>)|(?<=</h[1-6]>)|(?<=</div>)")
    for (block in blocks.splitToSequence(text)) {
      job.ensureActive()
      bound(block.length <= 512 * 1024)
      val header = block.contains("<h1", true) || block.contains("<h2", true)
      val rendered = Html.fromHtml(block, Html.FROM_HTML_MODE_COMPACT).toString()
      rendered.lineSequence().forEach { chapters.line(it, header) }
    }
  }
}

internal fun File.stories(job: Job): List<DocumentPage> {
  if (extension.lowercase() in setOf("djvu", "djv")) return djvu(job)
  bound(length() in 1..(64L * 1024 * 1024))
  val chapters = Chapters()
  if (extension.equals("fb2", true)) fiction(job, chapters) else palm(job, chapters)
  chapters.flush()
  return chapters.pages
}
