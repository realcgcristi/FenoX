package com.local.filemanager.playback

import android.util.Xml
import java.io.StringReader
import kotlin.math.roundToLong
import org.xmlpull.v1.XmlPullParser

internal data class LyricWord(val time: Long, val text: String, val end: Long? = null)
internal data class LyricLine(
  val time: Long?,
  val text: String,
  val words: List<LyricWord> = emptyList(),
  val voice: Int? = null,
  val backing: List<LyricLine> = emptyList(),
) {
  val karaoke get() = words.size > 1 || backing.any { it.words.size > 1 }
}

internal const val LYRIC_LIMIT = 512 * 1024
private val offset = Regex("""(?im)^[ \t]*\[offset:[ \t]*([+-]?\d{1,9})[ \t]*]""")
private val label = Regex("""(?i)^\[(?:ar|al|ti|au|by|length|offset|re|ve|la|tool|id):.*]$""")
private const val CLOCK = """(\d{1,4}):([0-5]?\d)(?:[.,:](\d{1,3}))?"""
private val lineTag = Regex("""\[$CLOCK]\s*""")
private val wordTag = Regex("""<$CLOCK>""")
private val background = Regex("""(?i)\[bg\s*[:：]\s*((?:\[$CLOCK])?[^\[\]]*)]""")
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

private fun verse(text: String, start: Long?, voice: Int?): LyricLine? {
  val verse = Verse(start, voice)
  var index = 0
  for (match in wordTag.findAll(text)) {
    verse.text.append(text, index, match.range.first)
    verse.mark(match.millis())
    index = match.range.last + 1
  }
  verse.text.append(text, index, text.length)
  return verse.line()
}

private fun LyricLine.shift(delta: Long): LyricLine {
  if (delta == 0L) return this
  fun move(time: Long) = (time + delta).coerceAtLeast(0L)
  return copy(time = time?.let(::move), words = words.map { it.copy(time = move(it.time), end = it.end?.let(::move)) },
    backing = backing.map { it.shift(delta) })
}

private fun lrc(source: String): List<LyricLine> {
  data class Row(val lyric: LyricLine, val times: List<Long>, val backing: MutableList<LyricLine>)
  val advance = offset.find(source)?.groupValues?.get(1)?.toLong() ?: 0L
  val rows = mutableListOf<Row>()
  for (row in source.lineSequence()) {
    if (rows.size >= 8192) break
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
    val voice = prefix?.groupValues?.get(1)?.toInt()
    val parts = mutableListOf<LyricLine>()
    val body = background.replace(line.substring(index)) { match ->
      val raw = match.groupValues[1].trim()
      val tag = lineTag.matchAt(raw, 0)
      val text = raw.substring(tag?.value?.length ?: 0)
      verse(text, tag?.millis(), voice)?.let { if (parts.size < 32) parts += it }
      ""
    }
    val lead = verse(body.trim(), times.firstOrNull(), voice)
    if (lead == null) {
      if (parts.isEmpty()) continue
      val last = rows.lastOrNull()
      if (last != null && last.lyric.text.isNotEmpty()) {
        for (part in parts) {
          if (last.backing.size >= 32) break
          last.backing += if (part.time != null) part else part.copy(time = times.firstOrNull())
        }
        continue
      }
    }
    val lyric = lead ?: LyricLine(times.firstOrNull() ?: parts.first().time, "", voice = voice)
    if (times.isEmpty() && lyric.time != null) times += lyric.time
    rows += Row(lyric, times, parts)
  }
  val lines = mutableListOf<LyricLine>()
  var words = 0
  for ((lyric, times, backing) in rows) {
    val line = if (backing.isEmpty()) lyric else lyric.copy(backing = backing)
    words += times.size.coerceAtLeast(1) * (line.words.size + backing.sumOf { 1 + it.words.size })
    if (words > 32768 || lines.size >= 8192) break
    if (line.time == null) lines += line
    else for (time in times) lines += line.shift(time - line.time - advance)
  }
  return lines
}

internal class Verse(val start: Long? = null, var voice: Int? = null) {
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

private fun XmlPullParser.attribute(name: String): String? =
  (0 until attributeCount).firstOrNull { getAttributeName(it) == name }?.let { getAttributeValue(it) }

private fun XmlPullParser.singer(): Int? = when (attribute("agent")?.lowercase()) {
  "v1" -> 1
  "v2" -> 2
  else -> null
}

private fun ttml(source: String): List<LyricLine> {
  val xml = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    setInput(StringReader(source))
  }
  val lines = mutableListOf<LyricLine>()
  var verse: Verse? = null
  val parts = mutableListOf<LyricLine>()
  var backing: Verse? = null
  var depth = 0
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
          "br" -> (backing ?: verse)?.text?.append('\n')
          "span" -> when (xml.attribute("role")) {
            "x-translation", "x-transliteration" -> skip = xml.depth
            "x-bg" -> if (verse != null && backing == null) {
              depth = xml.depth
              backing = Verse(begin, xml.singer())
              if (begin != null) backing.mark(begin, xml.getAttributeValue(null, "end")?.clock())
            }
            else -> (backing ?: verse)?.let {
              if (it.voice == null) it.voice = xml.singer()
              if (begin != null) it.mark(begin, xml.getAttributeValue(null, "end")?.clock())
            }
          }
        }
      }
      XmlPullParser.TEXT -> (backing ?: verse)?.text?.append(xml.text.replace(indentation, " "))
      XmlPullParser.END_TAG -> when {
        xml.depth == depth -> {
          backing?.line()?.let { if (parts.size < 32) parts += it }
          backing = null
          depth = 0
        }
        xml.name == "p" -> {
          val lead = verse?.line() ?: parts.firstOrNull()?.let { LyricLine(verse?.start ?: it.time, "", voice = verse?.voice) }
          if (lead != null) lines += lead.copy(backing = parts.toList())
          verse = null
          parts.clear()
        }
      }
    }
  }
  return lines
}
