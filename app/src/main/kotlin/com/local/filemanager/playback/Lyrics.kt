package com.local.filemanager.playback

import android.util.Xml
import java.io.StringReader
import kotlin.math.roundToLong
import org.xmlpull.v1.XmlPullParser

internal data class LyricWord(val time: Long, val text: String, val end: Long? = null)
internal data class LyricLine(val time: Long?, val text: String, val words: List<LyricWord> = emptyList(), val voice: Int? = null)

internal const val LYRIC_LIMIT = 512 * 1024
private val offset = Regex("""(?im)^[ \t]*\[offset:[ \t]*([+-]?\d{1,9})[ \t]*]""")
private val label = Regex("""(?i)^\[(?:ar|al|ti|au|by|length|offset|re|ve|la|tool|id):.*]$""")
private const val CLOCK = """(\d{1,4}):([0-5]?\d)(?:[.,:](\d{1,3}))?"""
private val lineTag = Regex("""\[$CLOCK]\s*""")
private val wordTag = Regex("""<$CLOCK>""")
private val singer = Regex("""(?i)^\s*v([12])\s*[:：]\s*""")
private val markup = Regex("""^<(?:\?xml\b|(?:[\w.-]+:)?tt\b)""")

internal fun parseLyrics(text: String): List<LyricLine> {
  if (text.length > LYRIC_LIMIT) return emptyList()
  val source = text.trim('\u0000', '\uFEFF', ' ', '\n', '\r', '\t')
  if (source.isEmpty() || source.contains("<!DOCTYPE", ignoreCase = true)) return emptyList()
  val result = try {
    if (markup.containsMatchIn(source)) ttml(source) else lrc(source)
  } catch (_: Exception) {
    return emptyList()
  }
  return if (result.any { it.time != null }) result.filter { it.time != null }.sortedBy { it.time } else result
}

private fun MatchResult.millis(): Long {
  val (minutes, seconds, fraction) = destructured
  return minutes.toLong() * 60_000L + seconds.toLong() * 1_000L + fraction.padEnd(3, '0').toLong()
}

private fun lrc(source: String): List<LyricLine> {
  val advance = offset.find(source)?.groupValues?.get(1)?.toLong() ?: 0L
  val lines = mutableListOf<LyricLine>()
  var words = 0
  for (row in source.lineSequence()) {
    val line = row.trim()
    if (line.isEmpty() || line.length > 4096 || label.matches(line)) continue
    val times = mutableListOf<Long>()
    val prefix = singer.find(line)
    var index = prefix?.value?.length ?: 0
    while (times.size < 32) {
      val match = lineTag.matchAt(line, index) ?: break
      times += match.millis()
      index = match.range.last + 1
    }
    val verse = Verse(times.firstOrNull(), prefix?.groupValues?.get(1)?.toInt())
    for (match in wordTag.findAll(line, index)) {
      verse.text.append(line, index, match.range.first)
      verse.mark(match.millis())
      index = match.range.last + 1
    }
    verse.text.append(line, index, line.length)
    val lyric = verse.line() ?: continue
    if (lyric.time == null) {
      lines += lyric
    } else {
      if (times.isEmpty()) times += lyric.time
      words += times.size * lyric.words.size
      if (words > 32768) break
      for (time in times) {
        val shift = time - lyric.time - advance
        if (shift == 0L) lines += lyric else {
          lines += lyric.copy(time = (time - advance).coerceAtLeast(0L), words = lyric.words.map {
            it.copy(time = (it.time + shift).coerceAtLeast(0L), end = it.end?.let { end -> (end + shift).coerceAtLeast(0L) })
          })
        }
      }
    }
    if (lines.size >= 8192) break
  }
  return lines
}

internal class Verse(private val start: Long? = null, var voice: Int? = null) {
  private data class Mark(val index: Int, val time: Long, val end: Long?)
  val text = StringBuilder()
  private val marks = mutableListOf<Mark>()

  fun mark(time: Long, end: Long? = null) {
    if (marks.isEmpty() && start != null && text.isNotBlank()) marks += Mark(0, start, null)
    if (marks.size < 512) marks += Mark(text.length, time, end)
  }

  fun line(): LyricLine? {
    val value = text.toString().trimEnd()
    if (value.isEmpty() || value.length > 4096) return null
    val prefix = singer.find(value)
    val first = prefix?.value?.length ?: value.indexOfFirst { !it.isWhitespace() }
    if (first !in value.indices) return null
    val words = marks.mapIndexedNotNull { i, mark ->
      val next = marks.getOrNull(i + 1)
      val limit = minOf(next?.index ?: value.length, value.length)
      val from = maxOf(first, mark.index)
      if (from >= limit) return@mapIndexedNotNull null
      val word = value.substring(from, limit)
      val end = (mark.end ?: next?.time)?.takeIf { it > mark.time }
      LyricWord(mark.time, word, end)
    }
    return LyricLine(start ?: words.firstOrNull()?.time, value.substring(first), words,
      prefix?.groupValues?.get(1)?.toInt() ?: voice)
  }
}

private fun String.clock(): Long? {
  val value = trim()
  val units = when {
    value.endsWith("ms") -> value.removeSuffix("ms").toDoubleOrNull()
    else -> {
      val fields = value.removeSuffix("s").split(':')
      if (fields.size !in 1..3) return null
      fields.fold(0.0) { seconds, part -> seconds * 60 + (part.toDoubleOrNull() ?: return null) } * 1000
    }
  }
  return units?.takeIf { it in 0.0..604_800_000.0 }?.roundToLong()
}

private val indentation = Regex("""[\r\n][ \t\r\n]*""")

private fun XmlPullParser.singer(): Int? {
  for (i in 0 until attributeCount) {
    if (getAttributeName(i) == "agent") return when (getAttributeValue(i).lowercase()) {
      "v1" -> 1
      "v2" -> 2
      else -> null
    }
  }
  return null
}

private fun ttml(source: String): List<LyricLine> {
  val xml = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    setInput(StringReader(source))
  }
  val lines = mutableListOf<LyricLine>()
  var verse: Verse? = null
  var skip = 0
  while (xml.next() != XmlPullParser.END_DOCUMENT && lines.size < 8192) {
    if (xml.depth > 48) return emptyList()
    if (skip != 0) {
      if (xml.eventType == XmlPullParser.END_TAG && xml.depth == skip) skip = 0
      continue
    }
    when (xml.eventType) {
      XmlPullParser.START_TAG -> {
        val begin = xml.getAttributeValue(null, "begin")?.clock()
        when (xml.name) {
          "head", "metadata", "translation", "transliteration" -> skip = xml.depth
          "p" -> verse = Verse(begin, xml.singer())
          "br" -> verse?.text?.append('\n')
          "span" -> when (xml.getAttributeValue(null, "role")) {
            "x-translation", "x-transliteration" -> skip = xml.depth
            else -> verse?.let {
              if (it.voice == null) it.voice = xml.singer()
              if (begin != null) it.mark(begin, xml.getAttributeValue(null, "end")?.clock())
            }
          }
        }
      }
      XmlPullParser.TEXT -> verse?.text?.append(xml.text.replace(indentation, " "))
      XmlPullParser.END_TAG -> if (xml.name == "p") {
        verse?.line()?.let { lines += it }
        verse = null
      }
    }
  }
  return lines
}
