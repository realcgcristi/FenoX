package com.local.filemanager.playback

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

private data class Song(val title: String, val artist: String, val album: String, val seconds: Long)

private val cache = LruCache<Song, List<LyricLine>>(8)
private val client by lazy {
  OkHttpClient.Builder()
    .callTimeout(10, TimeUnit.SECONDS)
    .followRedirects(false)
    .build()
}

internal suspend fun betterLyrics(context: Context, uri: Uri, state: AudioPlaybackState): List<LyricLine>? {
  if (uri.scheme == "fenox-stream") return null
  val song = tags(context, uri, state) ?: return null
  cache.get(song)?.let { return it }
  for (provider in listOf("", "qq/", "kugou/")) {
    val url = ("https://api.betterlyrics.org/" + provider + "getLyrics").toHttpUrl().newBuilder()
      .addQueryParameter("s", song.title)
      .addQueryParameter("a", song.artist)
      .addQueryParameter("al", song.album)
      .addQueryParameter("d", song.seconds.toString())
      .build()
    val request = Request.Builder().url(url)
      .header("User-Agent", "FenoX (https://github.com/realcgcristi/FenoX)")
      .header("Accept", "application/json")
      .build()
    val response = fetch(request) ?: continue
    val raw = response.optString(if (provider.isEmpty()) "ttml" else "lyrics")
    val lines = if (provider == "qq/") qrc(raw) else parseLyrics(raw)
    if (lines.isNotEmpty() && lines.first().time != null) {
      cache.put(song, lines)
      return lines
    }
  }
  return emptyList()
}

private fun tags(context: Context, uri: Uri, state: AudioPlaybackState): Song? {
  val reader = MediaMetadataRetriever()
  fun String?.clean() = this?.trim()?.takeIf { it.isNotEmpty() && it.length <= 256 && it != "<unknown>" }
  try {
    reader.setDataSource(context, uri)
    val title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).clean() ?: return null
    val artist = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).clean()
      ?: state.artist.clean() ?: return null
    val album = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).clean().orEmpty()
    val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: state.durationMs
    return Song(title, artist, album, (duration + 500L) / 1000)
  } finally {
    reader.release()
  }
}

private suspend fun fetch(request: Request): JSONObject? = suspendCancellableCoroutine { result ->
  val call = client.newCall(request)
  result.invokeOnCancellation { call.cancel() }
  call.enqueue(object : Callback {
    override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)

    override fun onResponse(call: Call, response: Response) {
      try {
        result.resume(response.use {
          when (it.code) {
            401, 404, 422 -> null
            200 -> {
              val source = it.body.source()
              if (source.request(LYRIC_LIMIT + 1L)) throw IOException()
              JSONObject(source.readUtf8())
            }
            else -> throw IOException()
          }
        })
      } catch (e: Exception) {
        result.resumeWithException(e)
      }
    }
  })
}

private val row = Regex("""\[(\d{1,9}),\d{1,9}]""")
private val stamp = Regex("""\((\d{1,9}),(\d{1,9})\)""")

private fun qrc(xml: String): List<LyricLine> {
  val body = xml.substringAfter("LyricContent=\"", "").substringBefore('"')
    .replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
  val rows = row.findAll(body).take(8192).toList()
  return rows.mapIndexedNotNull { i, match ->
    val start = match.range.last + 1
    val end = rows.getOrNull(i + 1)?.range?.first ?: body.length
    if (end - start > 8192) return@mapIndexedNotNull null
    val line = body.substring(start, end).trim()
    val verse = Verse(match.groupValues[1].toLong())
    var cursor = 0
    for (token in stamp.findAll(line)) {
      val time = token.groupValues[1].toLong()
      verse.mark(time, time + token.groupValues[2].toLong())
      verse.text.append(line, cursor, token.range.first)
      cursor = token.range.last + 1
    }
    verse.text.append(line, cursor, line.length)
    verse.line()
  }.sortedBy { it.time }
}
