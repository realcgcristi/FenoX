package com.local.filemanager.playback

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

internal fun localLyrics(context: Context, uri: Uri): Pair<String, List<LyricLine>>? {
  val media = uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY
  if (uri.scheme != "file" && !media) return null
  val embedded = try {
    embedded(context, uri)
  } catch (_: Exception) {
    emptyList()
  }
  val sidecar = if (embedded.quality() == 3) emptyList() else try {
    val path = if (media) {
      context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } else uri.path
    if (path == null) emptyList() else sidecar(File(path))
  } catch (_: Exception) {
    emptyList()
  }
  return when {
    sidecar.quality() > embedded.quality() -> "sidecar" to sidecar
    embedded.isNotEmpty() -> "embedded" to embedded
    else -> null
  }
}

private fun List<LyricLine>.quality(): Int = when {
  isEmpty() -> 0
  any { it.words.size > 1 } -> 3
  first().time != null -> 2
  else -> 1
}

private fun sidecar(audio: File): List<LyricLine> {
  val parent = audio.parentFile ?: return emptyList()
  var best = emptyList<LyricLine>()
  for (extension in listOf("lrc", "ttml", "LRC", "TTML")) {
    val file = File(parent, audio.nameWithoutExtension + "." + extension)
    val size = file.length()
    if (size !in 1L..LYRIC_LIMIT.toLong() || !file.isFile || file.canonicalFile.parentFile != parent.canonicalFile) continue
    val data = ByteArray(size.toInt())
    DataInputStream(file.inputStream()).use { it.readFully(data) }
    val lines = parseLyrics(String(data, data.bom(0) ?: Charsets.UTF_8))
    if (lines.quality() > best.quality()) best = lines
    if (best.quality() == 3) break
  }
  return best
}

private val lyricTags = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCED LYRICS", "USLT", "SYLT")

@androidx.annotation.OptIn(UnstableApi::class)
private fun embedded(context: Context, uri: Uri): List<LyricLine> {
  var best = emptyList<LyricLine>()
  MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use { retriever ->
    val groups = retriever.retrieveTrackGroups().get(6, TimeUnit.SECONDS)
    for (i in 0 until groups.length) {
      val format = groups[i].getFormat(0)
      val metadata = format.metadata ?: continue
      for (j in 0 until metadata.length()) {
        val lines = when (val tag = metadata[j]) {
          is BinaryFrame -> when (tag.id) {
            "ULT", "USLT" -> id3(tag.data, false, format.sampleRate)
            "SLT", "SYLT" -> id3(tag.data, true, format.sampleRate)
            else -> continue
          }
          is TextInformationFrame -> {
            if (tag.id != "USLT" && (tag.id != "TXXX" || tag.description.orEmpty().uppercase() !in lyricTags)) continue
            parseLyrics(tag.values.first())
          }
          is VorbisComment -> if (tag.key in lyricTags) parseLyrics(tag.value) else continue
          else -> continue
        }
        if (lines.quality() > best.quality()) best = lines
        if (best.quality() == 3) return best
      }
    }
  }
  return best
}

private fun ByteArray.bom(start: Int) = when {
  start + 2 > size -> null
  this[start].toInt() == -1 && this[start + 1].toInt() == -2 -> Charsets.UTF_16LE
  this[start].toInt() == -2 && this[start + 1].toInt() == -1 -> Charsets.UTF_16BE
  else -> null
}

private fun id3(data: ByteArray, synced: Boolean, rate: Int): List<LyricLine> {
  var position = if (synced) 6 else 4
  if (data.size !in (position + 1)..LYRIC_LIMIT) return emptyList()
  val encoding = data[0].toInt()
  var charset = when (encoding) {
    0 -> Charsets.ISO_8859_1
    1 -> Charsets.UTF_16LE
    2 -> Charsets.UTF_16BE
    3 -> Charsets.UTF_8
    else -> return emptyList()
  }
  val width = if (encoding == 1 || encoding == 2) 2 else 1
  fun field(): String {
    val start = position
    while (position + width <= data.size) {
      if (data[position].toInt() == 0 && data[position + width - 1].toInt() == 0) break
      position += width
    }
    if (encoding == 1 && position >= start + 2) charset = data.bom(start) ?: charset
    val text = String(data, start, position - start, charset).removePrefix("\uFEFF")
    position += width
    return text
  }
  field()
  if (position >= data.size) return emptyList()
  if (!synced) return parseLyrics(field())
  if (data[5].toInt() !in 0..1) return emptyList()
  val scale = when (data[4].toInt()) {
    2 -> 1.0
    1 -> if (rate > 0) (if (rate >= 32000) 1152000.0 else 576000.0) / rate else return emptyList()
    else -> return emptyList()
  }
  val cues = mutableListOf<LyricWord>()
  val buffer = ByteBuffer.wrap(data)
  while (position + width + 4 <= data.size && cues.size < 16384) {
    val text = field()
    if (position + 4 > data.size) break
    val time = (buffer.getInt(position).toLong() and 0xffffffffL) * scale
    position += 4
    if (text.isNotEmpty()) cues += LyricWord(time.toLong(), text)
  }
  return sylt(cues)
}

private fun sylt(cues: List<LyricWord>): List<LyricLine> {
  val lines = mutableListOf<LyricLine>()
  val breaks = cues.any { '\n' in it.text || '\r' in it.text }
  val separated = !breaks && cues.none { it.text.first().isWhitespace() || it.text.last().isWhitespace() }
  val whole = separated && cues.any { ' ' in it.text }
  var verse = Verse()
  fun flush() {
    verse.line()?.let { lines += it }
    verse = Verse()
  }
  for ((i, cue) in cues.withIndex()) {
    if (!breaks && i > 0 && (whole || verse.text.length >= 64 || cue.time - cues[i - 1].time >= 2500L)) flush()
    for ((j, text) in cue.text.lineSequence().withIndex()) {
      if (j != 0) flush()
      if (text.isEmpty()) continue
      if (separated && verse.text.isNotEmpty()) verse.text.append(' ')
      verse.mark(cue.time)
      verse.text.append(text)
    }
  }
  flush()
  return lines.sortedBy { it.time }
}
