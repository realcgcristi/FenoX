package com.local.filemanager.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

internal val speechPacks = listOf(
  SpeechPack("de", "0.15", 46499967L, "b7e53c90b1f0a38456f4cd62b366ecd58803cd97cd42b06438e2c131713d5e43"),
  SpeechPack("en-us", "0.15", 41205931L, "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"),
  SpeechPack("es", "0.42", 39817833L, "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f"),
  SpeechPack("fr", "0.22", 42233323L, "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad"),
  SpeechPack("it", "0.22", 49665141L, "9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267"),
  SpeechPack("nl", "0.22", 40441176L, "039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a"),
  SpeechPack("pl", "0.22", 52979372L, "c4cd16498ea544f446f9e9a55cbd602b71cfe5a2b6f2b0834d81e1b6fce15f0d"),
  SpeechPack("pt", "0.3", 32453112L, "6e1ce909032e1afa7a88e68a3d628ecafff302bdf195befab308826c395e93b7"),
  SpeechPack("ru", "0.22", 46236750L, "961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4"),
  SpeechPack("tr", "0.3", 36855784L, "8c8d07cec1bce31add14967c16891c84152cdf76d391e33c08278119b9ea96e5"),
)

private val gate = Mutex()
private val downloads by lazy { OkHttpClient.Builder().followRedirects(false).build() }

internal class SpeechPack(val language: String, version: String, val size: Long, private val hash: String) {
  val locale: Locale = Locale.forLanguageTag(language)
  private val name = "vosk-model-small-$language-$version"

  fun folder(context: Context) = File(context.noBackupFilesDir, "speech/$name")
  fun installed(context: Context) = valid(folder(context))

  private fun valid(folder: File) = File(folder, "am/final.mdl").isFile || File(folder, "final.mdl").isFile

  suspend fun remove(context: Context) = gate.withLock {
    check(folder(context).deleteRecursively())
  }

  suspend fun install(context: Context, source: android.net.Uri? = null, progress: (Int) -> Unit) = gate.withLock {
    if (installed(context)) return@withLock
    val job = currentCoroutineContext()
    val destination = folder(context)
    val parent = checkNotNull(destination.parentFile)
    check(parent.isDirectory || parent.mkdirs())
    check(parent.usableSpace > 4 * size)
    val file = File.createTempFile("pack", ".zip", parent)
    val stage = File(parent, file.name + ".part")
    val buffer = ByteArray(128 * 1024)
    val digest = MessageDigest.getInstance("SHA-256")
    try {
      fun verify(stream: java.io.InputStream) {
        var received = 0L
        stream.use { input ->
          file.outputStream().use { output ->
            while (true) {
              job.ensureActive()
              val n = input.read(buffer)
              if (n < 0) break
              received += n
              check(received <= size)
              output.write(buffer, 0, n)
              digest.update(buffer, 0, n)
              progress((received * 100 / size).toInt())
            }
          }
        }
        check(received == size && digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) } == hash)
      }
      if (source != null) verify(checkNotNull(context.contentResolver.openInputStream(source)))
      else {
        val request = Request.Builder().url("https://alphacephei.com/vosk/models/$name.zip").build()
        downloads.newCall(request).execute().use { response ->
          check(response.code == 200)
          verify(response.body.byteStream())
        }
      }
      check(stage.mkdir())
      var written = 0L
      ZipInputStream(file.inputStream().buffered()).use { archive ->
        while (true) {
          job.ensureActive()
          val entry = archive.nextEntry ?: break
          require(entry.name.startsWith("$name/"))
          if (entry.isDirectory) continue
          val target = File(stage, entry.name.removePrefix("$name/"))
          require(target.canonicalFile == target && target.startsWith(stage) && target != stage)
          val directory = checkNotNull(target.parentFile)
          check(directory.isDirectory || directory.mkdirs())
          check(target.createNewFile())
          target.outputStream().use { output ->
            while (true) {
              job.ensureActive()
              val n = archive.read(buffer)
              if (n < 0) break
              written += n
              check(written <= 3 * size)
              output.write(buffer, 0, n)
            }
          }
        }
      }
      check(valid(stage))
      job.ensureActive()
      if (destination.exists()) check(destination.deleteRecursively())
      check(stage.renameTo(destination))
    } finally {
      stage.deleteRecursively()
      file.delete()
    }
  }
}

internal data class Cue(val start: Long, val end: Long, val text: String) {
  fun time(ms: Long, vtt: Boolean): String = String.format(Locale.ROOT, "%02d:%02d:%02d%s%03d",
    ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, if (vtt) "." else ",", ms % 1000)
}

internal suspend fun transcript(context: Context, file: File, rows: List<Cue>, extension: String): File {
  val job = currentCoroutineContext()
  val directory = checkNotNull(file.parentFile)
  require(file.canonicalFile == file && file.startsWith(FileRepository(context).root) && !Trash.reserved(file.path))
  val output = FileOperations.uniqueDestination(directory, file.nameWithoutExtension + "." + extension, false)
  val stage = File.createTempFile(".fenox-", ".part", directory)
  val vtt = extension == "vtt"
  try {
    stage.bufferedWriter().use { writer ->
      if (vtt) writer.appendLine("WEBVTT").appendLine()
      rows.forEachIndexed { index, cue ->
        job.ensureActive()
        if (extension != "txt") {
          if (!vtt) writer.appendLine((index + 1).toString())
          writer.appendLine(cue.time(cue.start, vtt) + " --> " + cue.time(cue.end, vtt))
        }
        writer.appendLine(cue.text)
        if (extension != "txt") writer.appendLine()
      }
    }
    job.ensureActive()
    Trash.transfer(stage, output, false)
    FileRepository(context).notifyFilesChanged(listOf(output.path))
    return output
  } finally { stage.delete() }
}

private class Speech(private val engine: Recognizer) {
  val rows = mutableListOf<Cue>()
  private val pcm = ShortArray(4000)
  private var filled = 0
  private var phase = 0L
  private var offset = -1L
  private var sum = 0L
  private var samples = 0

  fun feed(buffer: ByteBuffer, format: MediaFormat, time: Long) {
    if (offset < 0) offset = time.coerceAtLeast(0L) / 1000
    val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING)
      else AudioFormat.ENCODING_PCM_16BIT
    val bytes = when (encoding) {
      AudioFormat.ENCODING_PCM_16BIT -> 2
      AudioFormat.ENCODING_PCM_FLOAT -> 4
      AudioFormat.ENCODING_PCM_8BIT -> 1
      else -> error("pcm")
    }
    require(rate in 4000..384000 && channels in 1..32)
    buffer.order(ByteOrder.nativeOrder())
    while (buffer.remaining() >= channels * bytes) {
      repeat(channels) {
        sum += when (bytes) {
          1 -> ((buffer.get().toInt() and 255) - 128) * 256
          2 -> buffer.short.toInt()
          else -> (buffer.float.coerceIn(-1f, 1f) * 32767).toInt()
        }
      }
      samples += channels
      phase += 16000
      if (phase >= rate) {
        val value = (sum / samples).toShort()
        while (phase >= rate) {
          phase -= rate
          pcm[filled++] = value
          if (filled == pcm.size) flush()
        }
        sum = 0
        samples = 0
      }
    }
  }

  private fun flush() {
    if (filled > 0 && engine.acceptWaveForm(pcm, filled)) append(engine.result)
    filled = 0
  }

  private fun append(json: String) {
    val words = JSONObject(json).optJSONArray("result") ?: return
    var first = 0L
    var last = 0L
    val text = StringBuilder()
    fun finish() {
      if (text.isNotEmpty()) rows.add(Cue(first, maxOf(first + 1, last), text.toString()))
      text.clear()
    }
    for (i in 0 until words.length()) {
      val word = words.getJSONObject(i)
      val start = offset + (word.getDouble("start") * 1000).toLong()
      if (text.length > 66 || start - first >= 6000 || start - last > 800) finish()
      if (text.isEmpty()) first = start else text.append(' ')
      text.append(word.getString("word"))
      last = offset + (word.getDouble("end") * 1000).toLong()
    }
    finish()
  }

  fun finish() {
    flush()
    append(engine.finalResult)
  }
}

internal suspend fun transcribe(
  context: Context, file: File, pack: SpeechPack, progress: (Int, List<Cue>) -> Unit,
): List<Cue> = gate.withLock {
  require(file.isFile && file.canonicalFile == file && pack.installed(context))
  Model(pack.folder(context).path).use { model ->
    Recognizer(model, 16000f).use { engine ->
      engine.setWords(true)
      val speech = Speech(engine)
      var next = 0L
      samples(context, android.net.Uri.fromFile(file)) { buffer, output, time, duration ->
        speech.feed(buffer, output, time)
        if (time >= next) {
          val percent = if (duration > 0) (time * 100 / duration).toInt().coerceIn(0, 99) else 0
          progress(percent, speech.rows.toList())
          next = time + 3000000L
        }
      }
      speech.finish()
      speech.rows.toList()
    }
  }
}

internal suspend fun samples(
  context: Context, uri: android.net.Uri, startUs: Long = 0, receive: (ByteBuffer, MediaFormat, Long, Long) -> Unit,
) {
  val job = currentCoroutineContext()
  val source = MediaExtractor()
  try {
    if (uri.scheme == "file") source.setDataSource(checkNotNull(uri.path)) else {
      require(uri.scheme == "content")
      source.setDataSource(context, uri, null)
    }
    val track = (0 until source.trackCount).first { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
    source.selectTrack(track)
    if (startUs > 0) source.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val format = source.getTrackFormat(track)
    val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0
    val mime = checkNotNull(format.getString(MediaFormat.KEY_MIME))
    fun consume(data: ByteBuffer, output: MediaFormat, time: Long) = receive(data, output, time, duration)
    if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
      val raw = ByteBuffer.allocateDirect(1024 * 1024)
      while (true) {
        job.ensureActive()
        raw.clear()
        val n = source.readSampleData(raw, 0)
        if (n < 0) break
        raw.position(0).limit(n)
        consume(raw, format, source.sampleTime)
        if (!source.advance()) break
      }
    } else {
      val codec = MediaCodec.createDecoderByType(mime)
      try {
        codec.configure(format, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var end = false
        var idle = 0
        while (true) {
          job.ensureActive()
          check(++idle < 2000)
          if (!end) {
            val slot = codec.dequeueInputBuffer(5000)
            if (slot >= 0) {
              val n = source.readSampleData(checkNotNull(codec.getInputBuffer(slot)), 0)
              if (n < 0) {
                codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                end = true
              } else {
                codec.queueInputBuffer(slot, 0, n, source.sampleTime, 0)
                source.advance()
              }
              idle = 0
            }
          }
          val slot = codec.dequeueOutputBuffer(info, 10000)
          if (slot >= 0) {
            try {
              if (info.size > 0) consume(checkNotNull(codec.getOutputBuffer(slot)), codec.outputFormat, info.presentationTimeUs)
            } finally { codec.releaseOutputBuffer(slot, false) }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            idle = 0
          }
        }
      } finally { codec.release() }
    }
  } finally { source.release() }
}

internal class Peaks(val bins: FloatArray, val length: Long)

internal suspend fun waveform(context: Context, uri: android.net.Uri): Peaks {
  var length = 0L
  val peaks = FloatArray(960)
  samples(context, uri) { buffer, format, start, duration ->
    length = duration / 1000
    val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    require(rate in 4000..384000 && channels in 1..32 && duration > 0)
    val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING)
      else AudioFormat.ENCODING_PCM_16BIT
    val width = when (encoding) {
      AudioFormat.ENCODING_PCM_16BIT -> 2
      AudioFormat.ENCODING_PCM_FLOAT -> 4
      AudioFormat.ENCODING_PCM_8BIT -> 1
      else -> error("pcm")
    }
    buffer.order(ByteOrder.nativeOrder())
    var i = 0L
    while (buffer.remaining() >= channels * width) {
      val time = start + i++ * 1000000 / rate
      val at = (time.toDouble() / duration * peaks.size).toInt().coerceIn(peaks.indices)
      repeat(channels) {
        val value = when (width) {
          1 -> ((buffer.get().toInt() and 255) - 128) / 128f
          2 -> buffer.short / 32768f
          else -> buffer.float
        }
        if (value.isFinite()) peaks[at] = maxOf(peaks[at], kotlin.math.abs(value))
      }
    }
  }
  val max = peaks.maxOrNull()?.coerceAtLeast(.0001f) ?: 1f
  return Peaks(FloatArray(peaks.size) { kotlin.math.sqrt(peaks[it] / max) }, length)
}
