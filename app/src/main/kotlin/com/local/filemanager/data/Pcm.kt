package com.local.filemanager.data

import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class SoundTrack(val number: Int = 0, val language: String? = null, val id: String? = null)

internal fun MediaExtractor.audioTracks() = (0 until trackCount).filter {
  getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
}

internal fun File.sounds(): List<SoundTrack> {
  val source = MediaExtractor()
  return try {
    source.setDataSource(path)
    source.audioTracks().mapIndexed { number, track ->
      val format = source.getTrackFormat(track)
      val language = format.getString(MediaFormat.KEY_LANGUAGE)?.takeIf { it.isNotBlank() && it != "und" }
      val id = runCatching { format.getInteger(MediaFormat.KEY_TRACK_ID).toString() }.getOrNull()
      SoundTrack(number, language, id)
    }
  } finally { source.release() }
}

internal data class SoundFormat(val rate: Int, val channels: Int) {
  val stride = channels * 2
  init { require(rate in 4000..384000 && channels in 1..32) }
}

internal class Pcm {
  private var temporary = ByteBuffer.allocate(0)

  fun convert(input: ByteBuffer, output: MediaFormat): Pair<ByteBuffer, SoundFormat> {
    val format = SoundFormat(output.getInteger(MediaFormat.KEY_SAMPLE_RATE), output.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
    val encoding = if (output.containsKey(MediaFormat.KEY_PCM_ENCODING)) output.getInteger(MediaFormat.KEY_PCM_ENCODING)
      else AudioFormat.ENCODING_PCM_16BIT
    val data = input.slice().order(ByteOrder.LITTLE_ENDIAN)
    val pcm = if (encoding == AudioFormat.ENCODING_PCM_16BIT) data else {
      val width = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> error("pcm")
      }
      require(data.remaining() % width == 0)
      val bytes = data.remaining() / width * 2
      if (temporary.capacity() < bytes) temporary = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
      temporary.clear()
      while (data.hasRemaining()) {
        val value = when (encoding) {
          AudioFormat.ENCODING_PCM_8BIT -> ((data.get().toInt() and 255) - 128) shl 8
          AudioFormat.ENCODING_PCM_24BIT_PACKED -> { data.get(); data.short.toInt() }
          AudioFormat.ENCODING_PCM_32BIT -> data.int shr 16
          else -> (data.float.coerceIn(-1f, 1f) * 32767f).toInt()
        }
        temporary.putShort(value.toShort())
      }
      temporary.flip()
      temporary
    }
    require(pcm.remaining() % format.stride == 0)
    return pcm to format
  }
}
