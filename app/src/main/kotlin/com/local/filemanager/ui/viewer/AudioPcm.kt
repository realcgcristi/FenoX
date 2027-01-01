package com.local.filemanager.ui.viewer

import android.content.Context
import android.media.*
import android.net.Uri
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.available
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*

internal fun FileRepository.mediaInput(entry: FileEntry): StorageItem {
  val file = File(entry.path)
  require(file.startsWith(root) && !Trash.reserved(file.path) && !TransferService.inUse(file.path))
  return file.snapshot().also {
    check(it.bytes == entry.sizeBytes && it.modified / 1000 == entry.lastModified / 1000)
  }
}

internal suspend fun FileRepository.mediaCopy(
  folder: File, name: String, valid: () -> Boolean, write: suspend (File) -> Unit,
): File {
  val job = currentCoroutineContext()
  require(FileOperations.isValidName(name) && folder.available(root) && valid())
  val parent = checkNotNull(stamp(folder.path, true))
  val stage = File.createTempFile(".fenox-", "." + name.substringAfterLast('.'), folder)
  val temporary = checkNotNull(stamp(stage.path, true))
  fun owned() = stamp(folder.path, true) == parent && stamp(stage.path, true) == temporary
  try {
    write(stage)
    job.ensureActive()
    check(owned() && stage.length() > 0)
    val target = FileOperations.uniqueDestination(folder, name, false)
    check(FileOperations.isValidName(target.name) && !Trash.reserved(target.path))
    Trash.transfer(stage, target, false) { job.isActive && folder.available(root) && owned() && valid() }
    notifyFilesChanged(listOf(target.path))
    TransferService.changed()
    return target
  } finally { if (owned()) stage.delete() }
}

internal data class SoundFormat(val rate: Int, val channels: Int) {
  val stride = channels * 2
  init { require(rate in 4000..384000 && channels in 1..16) }
}

internal suspend fun File.decode(
  context: Context, start: Long = 0, read: (ByteBuffer, SoundFormat, Long, Long) -> Unit,
) {
  var temporary = ByteBuffer.allocate(0)
  samples(context, Uri.fromFile(this), start) { input, output, time, duration ->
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
    read(pcm, format, time, duration)
  }
}

internal enum class SoundOutput(val ext: String) { M4A("m4a"), WAV("wav"), FLAC("flac") }

internal class SoundWriter(
  private val file: File, private val kind: SoundOutput, private val format: SoundFormat,
  private val bitrate: Int, private val job: Job,
) : Closeable {
  private val info = MediaCodec.BufferInfo()
  private var codec: MediaCodec? = null
  private var mp4: MediaMuxer? = null
  private var raw: RandomAccessFile? = null
  private var track = -1
  private var samples = 0L
  private var packets = 0
  private var origin = 0L
  private var previous = -1L
  private var done = false
  private var streaminfo = false

  fun start() {
    require(format.channels <= 2)
    if (kind == SoundOutput.WAV) {
      raw = RandomAccessFile(file, "rw").apply { seek(44) }
      return
    }
    val aac = kind == SoundOutput.M4A
    val mime = if (aac) MediaFormat.MIMETYPE_AUDIO_AAC else MediaFormat.MIMETYPE_AUDIO_FLAC
    val options = MediaFormat.createAudioFormat(mime, format.rate, format.channels)
    if (aac) {
      options.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
      options.setInteger(MediaFormat.KEY_BIT_RATE, bitrate * 1000)
      mp4 = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    } else {
      options.setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
      raw = RandomAccessFile(file, "rw")
    }
    val encoder = MediaCodec.createEncoderByType(mime)
    codec = encoder
    encoder.configure(options, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    encoder.start()
  }

  private fun bytes(buffer: ByteBuffer) {
    val channel = checkNotNull(raw).channel
    while (buffer.hasRemaining()) {
      job.ensureActive()
      check(channel.write(buffer) > 0)
    }
  }

  private fun header(buffer: ByteBuffer) {
    if (streaminfo) return
    val data = buffer.duplicate().order(ByteOrder.BIG_ENDIAN)
    val stream = checkNotNull(raw)
    if (data.remaining() == 34) {
      stream.writeInt(0x664c6143)
      stream.writeInt(0x80000022.toInt())
    } else {
      check(data.remaining() >= 42 && data.getInt(data.position()) == 0x664c6143 &&
        (data.getInt(data.position() + 4) and Int.MAX_VALUE) == 34)
      if (data.remaining() == 42) {
        stream.writeInt(0x664c6143)
        stream.writeInt(0x80000022.toInt())
        data.position(data.position() + 8)
      }
    }
    bytes(data)
    streaminfo = true
  }

  private fun drain(wait: Long): Boolean {
    val encoder = checkNotNull(codec)
    val slot = encoder.dequeueOutputBuffer(info, wait)
    if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
      if (kind == SoundOutput.M4A) {
        val muxer = checkNotNull(mp4)
        track = muxer.addTrack(encoder.outputFormat)
        muxer.start()
      } else encoder.outputFormat.getByteBuffer("csd-0")?.let(::header)
      return true
    }
    if (slot < 0) return false
    try {
      if (info.size > 0) {
        val data = checkNotNull(encoder.getOutputBuffer(slot))
        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
          if (kind == SoundOutput.FLAC) header(data)
        } else {
          if (kind == SoundOutput.FLAC) {
            check(streaminfo)
            bytes(data)
          } else {
            // aac priming can put the first packet before time zero
            if (packets == 0) origin = info.presentationTimeUs
            info.presentationTimeUs = maxOf(previous + 1, info.presentationTimeUs - origin)
            checkNotNull(mp4).writeSampleData(track, data, info)
            previous = info.presentationTimeUs
          }
          packets++
        }
      }
      done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
      return true
    } finally { encoder.releaseOutputBuffer(slot, false) }
  }

  private fun feed(input: ByteBuffer?) {
    val encoder = checkNotNull(codec)
    var stalls = 0
    do {
      job.ensureActive()
      check(++stalls <= 1000 && !done)
      val slot = encoder.dequeueInputBuffer(5000)
      if (slot >= 0) {
        val target = checkNotNull(encoder.getInputBuffer(slot))
        val time = samples * 1000000 / format.rate
        if (input == null) encoder.queueInputBuffer(slot, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        else {
          val size = minOf(input.remaining(), target.remaining()) / format.stride * format.stride
          check(size > 0)
          val end = input.limit()
          input.limit(input.position() + size)
          target.put(input)
          input.limit(end)
          encoder.queueInputBuffer(slot, 0, size, time, 0)
          samples += size / format.stride
        }
        stalls = 0
      }
      if (drain(if (slot < 0) 5000 else 0)) stalls = 0
      if (slot >= 0 && (input == null || !input.hasRemaining())) return
    } while (true)
  }

  fun write(data: ByteBuffer) {
    if (!data.hasRemaining()) return
    if (kind == SoundOutput.WAV) {
      samples += data.remaining() / format.stride
      require(samples * format.stride <= 0xffffffffL - 36)
      bytes(data)
    } else feed(data)
  }

  fun finish(): Long {
    check(samples > 0)
    if (kind == SoundOutput.WAV) {
      val data = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
      val length = (samples * format.stride).toInt()
      data.put("RIFF".toByteArray()).putInt(length + 36).put("WAVEfmt ".toByteArray())
      data.putInt(16).putShort(1).putShort(format.channels.toShort()).putInt(format.rate)
      data.putInt(format.rate * format.stride).putShort(format.stride.toShort()).putShort(16)
      data.put("data".toByteArray()).putInt(length).flip()
      checkNotNull(raw).seek(0)
      bytes(data)
    } else {
      feed(null)
      var stalls = 0
      while (!done) {
        job.ensureActive()
        check(++stalls <= 1000)
        if (drain(10000)) stalls = 0
      }
      check(packets > 0)
      mp4?.stop()
      if (kind == SoundOutput.FLAC) {
        val stream = checkNotNull(raw)
        require(samples < (1L shl 36))
        stream.seek(18)
        val header = stream.readLong()
        stream.seek(18)
        stream.writeLong((header and (-1L shl 36)) or samples)
      }
    }
    raw?.fd?.sync()
    return samples * 1000 / format.rate
  }

  override fun close() {
    runCatching { codec?.release() }
    runCatching { mp4?.release() }
    raw?.close()
  }
}
