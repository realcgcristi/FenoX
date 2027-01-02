package com.local.filemanager.ui.editor

import android.system.Os
import com.local.filemanager.data.FileOperations
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.available
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

internal class TooLarge : IOException()
internal class Changed : IOException()

internal fun String.normalized() = replace("\r\n", "\n").replace('\r', '\n')

internal fun File.bytes(): ByteArray {
  val size = length()
  if (size > limit) throw TooLarge()
  val bytes = ByteArray(size.toInt())
  DataInputStream(inputStream()).use {
    it.readFully(bytes)
    if (it.read() != -1) throw Changed()
  }
  return bytes
}

internal fun sourceText(file: File) = Document(file, file.bytes()).text

internal fun excerpt(file: File): Pair<String, Boolean> {
  val bytes = ByteArray(minOf(file.length(), 16 * 1024L).toInt())
  val more = DataInputStream(file.inputStream()).use {
    it.readFully(bytes)
    it.read() != -1
  }
  val text = Document(file, bytes, partial = more).text
  val sample = text.lineSequence().take(320).joinToString("\n")
  return sample to (more || sample.length < text.length)
}

internal enum class Encoding(val charset: Charset, val prefix: ByteArray = byteArrayOf()) {
  Utf8(Charsets.UTF_8),
  Marked(Charsets.UTF_8, byteArrayOf(-17, -69, -65)),
  Little(Charsets.UTF_16LE, byteArrayOf(-1, -2)),
  Big(Charsets.UTF_16BE, byteArrayOf(-2, -1)),
  RawLittle(Charsets.UTF_16LE),
  RawBig(Charsets.UTF_16BE),
  Latin(Charsets.ISO_8859_1),
  Windows(Charset.forName("windows-1252"));

  val label get() = charset.name() + if (prefix.isEmpty()) "" else " + BOM"

  fun decode(bytes: ByteArray, offset: Int = 0, partial: Boolean = false): String {
    val decoder = charset.newDecoder()
    val source = ByteBuffer.wrap(bytes, offset, bytes.size - offset)
    val raw = if (partial) {
      val buffer = CharBuffer.allocate(bytes.size)
      val result = decoder.decode(source, buffer, false)
      if (result.isError) result.throwException()
      String(buffer.array(), 0, buffer.position())
    } else decoder.decode(source).toString()
    if ('\u0000' in raw) throw CharacterCodingException()
    return raw
  }

  companion object {
    fun detect(bytes: ByteArray, requested: Encoding?): Encoding {
      val detected = entries.firstOrNull { mode ->
        mode.prefix.isNotEmpty() && mode.prefix.indices.all { mode.prefix[it] == bytes.getOrNull(it) }
      } ?: Utf8
      if (requested == null || detected.charset == requested.charset) return detected
      return entries.first { it.prefix.isEmpty() && it.charset == requested.charset }
    }
  }
}

internal enum class Ending(val sequence: String) { LF("\n"), CRLF("\r\n"), CR("\r") }

internal data class Format(val encoding: Encoding, val ending: Ending? = null)

internal class Document(
  val file: File,
  val bytes: ByteArray,
  requested: Encoding? = null,
  partial: Boolean = false,
) {
  private val endings: ByteArray
  val format = Format(Encoding.detect(bytes, requested))
  val text: String
  val lines: String

  init {
    val codec = format.encoding
    val raw = codec.decode(bytes, codec.prefix.size, partial)
    if ('\r' !in raw) {
      text = raw
      endings = ByteArray(0)
      lines = "LF"
    } else {
      text = raw.normalized()
      endings = ByteArray(text.count { it == '\n' })
      var index = 0
      for (i in raw.indices) {
        when (raw[i]) {
          '\r' -> endings[index++] = if (raw.getOrNull(i + 1) == '\n') 1 else 2
          '\n' -> if (raw.getOrNull(i - 1) != '\r') endings[index++] = 0
        }
      }
      lines = Ending.entries.filter { it.ordinal.toByte() in endings }.joinToString("/")
    }
  }

  fun label(output: Format) = output.encoding.label + " · " + (output.ending?.name ?: lines)

  fun encode(value: String, output: Format): ByteArray {
    if (value.length > limit) throw TooLarge()
    val raw = when {
      output.ending != null -> value.replace("\n", output.ending.sequence)
      endings.isEmpty() -> value
      else -> buildString(value.length) {
        val lines = value.count { it == '\n' }
        val shift = lines - endings.size
        val suffix = if (shift == 0) 0 else value.commonSuffixWith(text).count { it == '\n' }
        var index = 0
        for (c in value) {
          if (c != '\n') append(c) else {
            val original = if (index >= lines - suffix) index - shift else index
            append(Ending.entries[(endings.getOrNull(original) ?: endings.last()).toInt()].sequence)
            index++
          }
        }
      }
    }
    val prefix = output.encoding.prefix
    val encoded = output.encoding.charset.newEncoder().encode(CharBuffer.wrap(raw))
    if (prefix.size + encoded.remaining() > limit) throw TooLarge()
    val updated = prefix.copyOf(prefix.size + encoded.remaining())
    encoded.get(updated, prefix.size, encoded.remaining())
    return updated
  }

  fun write(value: String, copy: Boolean, output: Format, destination: File? = null): Document {
    val updated = encode(value, output)
    val folder = destination ?: requireNotNull(file.parentFile)
    val drawer = destination?.let {
      require(copy && it.available(android.os.Environment.getExternalStorageDirectory()))
      checkNotNull(stamp(it.path, true))
    }
    val target = if (drawer != null && folder != file.parentFile) {
      require(FileOperations.isValidName(file.name))
      FileOperations.uniqueDestination(folder, file.name, false)
    } else if (copy) {
      var index = 1
      var candidate: File
      do {
        candidate = File(folder, FileOperations.numberedName(file.name, false, index++))
      } while (candidate.exists())
      candidate
    } else file
    val next = Document(target, updated, output.encoding)
    if (next.text != value) throw CharacterCodingException()
    val temp = File.createTempFile(".fenox-", ".tmp", folder)
    try {
      temp.outputStream().use {
        it.write(updated)
        it.fd.sync()
      }
      if (copy) {
        if (drawer != null && (stamp(folder.path, true) != drawer || folder.canonicalFile != folder)) throw Changed()
        if (!target.createNewFile()) throw Changed()
      } else if (file.length() != bytes.size.toLong() || !file.isFile || !file.bytes().contentEquals(bytes)) {
        throw Changed()
      }
      try {
        Os.rename(temp.path, target.path)
      } catch (error: Exception) {
        if (copy) target.delete()
        throw error
      }
      return next
    } finally {
      temp.delete()
    }
  }
}
