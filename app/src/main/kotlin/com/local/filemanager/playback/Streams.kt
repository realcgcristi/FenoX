package com.local.filemanager.playback

import android.content.Context
import android.os.Build
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.common.Format
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.local.filemanager.data.Remote
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.data.RemoteRead
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

// media sessions and saved navigation keys only receive opaque, process-local ids
internal class Stream(
  val client: Remote,
  val folder: List<String>,
  val entry: RemoteEntry,
) {
  val uri: Uri = Uri.parse("fenox-stream://" + UUID.randomUUID())

  fun open(position: Long): RemoteRead {
    if (Streams.find(uri) !== this) throw IOException()
    val read = client.stream(folder + entry.name, position, entry.revision)
    if (entry.size > 0 && read.size >= 0 && read.size != entry.size) {
      read.close()
      throw IOException()
    }
    return read
  }
}

internal object Streams {
  @Volatile private var music = emptyMap<Uri, Stream>()
  @Volatile private var movie = emptyMap<Uri, Stream>()

  fun audio(tracks: List<Stream>): List<AudioTrack> {
    music = tracks.associateBy { it.uri }
    return tracks.map { AudioTrack(it.uri.toString(), audioTitleFromFileName(it.entry.name)) }
  }

  fun video(main: Stream, subtitles: List<Stream>): String {
    movie = (subtitles + main).associateBy { it.uri }
    return main.uri.toString()
  }

  fun find(uri: Uri): Stream? = music[uri] ?: movie[uri]

  fun subtitles(video: Uri): List<Stream> {
    val items = movie
    return if (video in items) items.values.filter { it.uri != video } else emptyList()
  }

  fun releaseVideo(uri: Uri) {
    if (uri in movie) movie = emptyMap()
  }

  fun releaseAudio() {
    music = emptyMap()
  }

  fun disconnect(client: Remote) {
    if (movie.values.firstOrNull()?.client === client) movie = emptyMap()
    if (music.values.firstOrNull()?.client === client) {
      releaseAudio()
      AudioPlayback.stopRemote()
    }
  }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun streamInput(uri: Uri): InputStream? =
  if (Streams.find(uri) == null) null else DataSourceInputStream(StreamSource(), DataSpec(uri))

@androidx.annotation.OptIn(UnstableApi::class)
internal fun mediaPlayer(context: Context, subtitleDelay: AtomicInteger? = null, software: AtomicBoolean? = null): ExoPlayer.Builder {
  val factory = DefaultDataSource.Factory(context, DataSource.Factory { StreamSource() })
  val platform = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
  if (software != null) platform.setMediaCodecSelector { mime, secure, tunnel ->
    val codecs = androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel)
    if (software.get() && !secure && !tunnel && mime.startsWith("video/")) codecs.sortedByDescending { it.softwareOnly }
    else codecs
  }
  val sources = DefaultMediaSourceFactory(factory)
  // on nougat the native library may be missing required platform symbols
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || FfmpegLibrary.isAvailable()) {
    val prefer = context.getSharedPreferences("codecs", Context.MODE_PRIVATE).getBoolean("ffmpeg", false)
    platform.setExtensionRendererMode(if (prefer) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
      else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
  } else if (subtitleDelay == null) {
    return ExoPlayer.Builder(context, platform).setMediaSourceFactory(sources)
  }
  val renderers = RenderersFactory { handler, video, audio, text, metadata ->
    val all = platform.createRenderers(handler, video, audio, text, metadata)
    if (subtitleDelay != null) {
      for (i in all.indices) {
        if (all[i].trackType != C.TRACK_TYPE_TEXT) continue
        all[i] = object : ForwardingRenderer(all[i]) {
          override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            super.render(positionUs - subtitleDelay.get() * 1000L, elapsedRealtimeUs)
          }
        }
      }
    }
    val fallback = all.filterIsInstance<FfmpegAudioRenderer>().firstOrNull()
    if (fallback != null) {
      val index = all.indexOfFirst { it.trackType == C.TRACK_TYPE_AUDIO && it !== fallback }
      if (index >= 0) all[index] = object : ForwardingRenderer(all[index]) {
        private val native = super.getCapabilities()
        private val formats = object : RendererCapabilities by native {
          override fun supportsFormat(format: Format): Int {
            // some platform decoders accept aac main but fail on the first frame
            if (format.codecs == "mp4a.40.1" &&
              RendererCapabilities.getFormatSupport(fallback.supportsFormat(format)) == C.FORMAT_HANDLED
            ) return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
            return native.supportsFormat(format)
          }
        }
        override fun getCapabilities() = formats
      }
    }
    all
  }
  return ExoPlayer.Builder(context, renderers).setMediaSourceFactory(sources)
}

@androidx.annotation.OptIn(UnstableApi::class)
private class StreamSource : BaseDataSource(true) {
  private var stream: Stream? = null
  private var current: RemoteRead? = null
  private var position = 0L
  private var remaining = -1L

  override fun getUri(): Uri? = stream?.uri

  override fun open(dataSpec: DataSpec): Long {
    transferInitializing(dataSpec)
    val source = Streams.find(dataSpec.uri) ?: throw IOException()
    position = dataSpec.position
    val known = source.entry.size
    if (known > 0 && position > known) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
    val size = if (known > 0 && known == position) known else {
      val read = connect(source)
      if (read.size >= 0) read.size else known.takeIf { it > 0 } ?: -1L
    }
    if (size >= 0 && position > size) {
      close()
      throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
    }
    remaining = when {
      size < 0 -> dataSpec.length
      dataSpec.length < 0 -> size - position
      else -> minOf(size - position, dataSpec.length)
    }
    stream = source
    transferStarted(dataSpec)
    return if (dataSpec.length >= 0) dataSpec.length else remaining
  }

  private fun connect(source: Stream): RemoteRead {
    current?.close()
    try {
      return source.open(position).also { current = it }
    } catch (_: Exception) {
      throw IOException()
    }
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    if (remaining == 0L) return C.RESULT_END_OF_INPUT
    val source = stream ?: throw IOException()
    if (Streams.find(source.uri) !== source) throw IOException()
    var read = current ?: throw IOException()
    if (position == read.end) read = connect(source)
    val limit = if (read.end >= 0) read.end - position else Long.MAX_VALUE
    val requested = minOf(length.toLong(), 128L * 1024, limit).toInt()
    val count = if (remaining < 0) requested else minOf(remaining, requested.toLong()).toInt()
    val received = try {
      read.input.read(buffer, offset, count)
    } catch (_: Exception) {
      throw IOException()
    }
    if (received == -1) {
      if (remaining > 0) throw EOFException()
      return C.RESULT_END_OF_INPUT
    }
    position += received
    if (remaining > 0) remaining -= received
    bytesTransferred(received)
    return received
  }

  override fun close() {
    current?.close()
    current = null
    if (stream != null) {
      stream = null
      transferEnded()
    }
  }
}
