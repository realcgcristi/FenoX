package com.local.filemanager.ui.editor

import android.util.AtomicFile
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.local.filemanager.R
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class Checkpoint(val source: Document, val output: Format, val value: String, val caret: Int)
internal class Recovery(val draft: Checkpoint, val disk: Document?) {
  val changed = disk == null || !disk.bytes.contentEquals(draft.source.bytes)
}

private val serial = Mutex()
private const val version = 1

private val occupied = mutableSetOf<File>()

private class Journal(private val folder: File) {
  private val slots = mutableMapOf<File, File>()
  private var closed = false

  private fun slot(file: File, recover: Boolean = false): AtomicFile = synchronized(occupied) {
    if (closed) throw CancellationException()
    val path = slots.getOrPut(file) {
      val key = UUID.nameUUIDFromBytes(file.absolutePath.encodeToByteArray()).toString()
      val legacy = File(folder, key)
      val prior = if (!recover) null else folder.listFiles().orEmpty().asSequence()
        .filter { it.name == key || it.name == "$key.bak" || it.name.startsWith("$key-") }
        .filter { !it.name.endsWith(".new") && File(folder, it.name.removeSuffix(".bak")) !in occupied }
        .maxByOrNull { it.lastModified() }?.let { File(folder, it.name.removeSuffix(".bak")) }
      val path = prior ?: if (legacy !in occupied && !legacy.exists() && !File(folder, "$key.bak").exists())
        legacy else File(folder, "$key-${UUID.randomUUID()}")
      occupied.add(path)
      path
    }
    AtomicFile(path)
  }

  fun close() = synchronized(occupied) {
    closed = true
    occupied.removeAll(slots.values.toSet())
    slots.clear()
  }

  suspend fun remove(file: File) = serial.withLock {
    val record = slot(file)
    record.delete()
    if (record.baseFile.exists()) throw IOException()
  }

  suspend fun store(draft: Checkpoint) = serial.withLock {
    val source = draft.source
    val record = slot(source.file)
    val stream = record.startWrite()
    try {
      val crc = CRC32()
      val data = DataOutputStream(CheckedOutputStream(stream.buffered(), crc))
      data.writeInt(version)
      data.writeUTF(source.file.absolutePath)
      data.writeUTF(source.format.encoding.name)
      data.writeUTF(draft.output.encoding.name)
      data.writeUTF(draft.output.ending?.name.orEmpty())
      data.writeInt(draft.caret)
      data.writeInt(source.bytes.size)
      data.write(source.bytes)
      val text = draft.value.encodeToByteArray(throwOnInvalidSequence = true)
      data.writeInt(text.size)
      data.write(text)
      data.writeLong(crc.value)
      data.flush()
      record.finishWrite(stream)
    } catch (error: Exception) {
      record.failWrite(stream)
      throw error
    }
  }

  suspend fun read(file: File): Checkpoint? = serial.withLock {
    val record = slot(file, recover = true)
    val stream = try {
      record.openRead()
    } catch (error: FileNotFoundException) {
      if (record.baseFile.exists()) throw error
      return@withLock null
    }
    val crc = CRC32()
    DataInputStream(CheckedInputStream(stream.buffered(), crc)).use { data ->
      fun block(max: Int): ByteArray {
        val size = data.readInt()
        require(size in 0..max)
        return ByteArray(size).also { data.readFully(it) }
      }
      require(data.readInt() == version && data.readUTF() == file.absolutePath)
      val codec = Encoding.valueOf(data.readUTF())
      val output = Format(Encoding.valueOf(data.readUTF()), data.readUTF().takeIf { it.isNotEmpty() }?.let(Ending::valueOf))
      val caret = data.readInt()
      val original = block(limit)
      val text = block(limit * 3)
      require(crc.value == data.readLong() && data.read() == -1)
      val value = text.decodeToString(throwOnInvalidSequence = true)
      require(value.length <= limit && caret in 0..value.length)
      Checkpoint(Document(file, original, codec), output, value, caret)
    }
  }
}

internal class Session(val original: File, directory: File?) : ViewModel() {
  private val journal = directory?.let(::Journal)
  override fun onCleared() {
    journal?.close()
  }

  private var started = false
  private var checkpoint: Job? = null
  var pending by mutableStateOf(false)
  var staged by mutableStateOf(false)
    private set

  var document by mutableStateOf<Document?>(null)
    private set
  var input by mutableStateOf<Draft?>(null)
    private set
  var output by mutableStateOf(Format(Encoding.Utf8))
  var failure by mutableIntStateOf(0)
  var busy by mutableStateOf(false)
    private set
  var conflict by mutableStateOf(false)
  var saved by mutableStateOf<File?>(null)
  var recovery by mutableStateOf<Recovery?>(null)
    private set
  var damaged by mutableStateOf(false)
    private set
  var warning by mutableStateOf(false)
    private set
  var large by mutableStateOf(false)
    private set
  val local get() = journal != null
  val dirty get() = input?.dirty == true || document?.let { it.format != output } == true

  init {
    if (local) viewModelScope.launch {
      var first = 0L
      snapshotFlow { if (busy) null else input?.let { Triple(it, it.revision, output) } }
        .collectLatest { change ->
          if (change == null) {
            first = 0L
            return@collectLatest
          }
          if (dirty) {
            val now = SystemClock.elapsedRealtime()
            if (first == 0L) first = now
            delay((first + 4000L - now).coerceIn(0L, 750L))
          }
          first = 0L
          flush()
        }
    }
  }

  fun flush() {
    val journal = journal ?: return
    val input = input ?: return
    val source = document ?: return
    if (busy || (!dirty && !staged)) return
    checkpoint?.cancel()
    val draft = if (dirty) Checkpoint(source, output, input.text(), input.caret) else null
    staged = true
    checkpoint = viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) {
          if (draft != null) journal.store(draft) else journal.remove(source.file)
        }
        staged = draft != null
        warning = false
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        warning = true
      }
    }
  }

  fun load(line: Int) {
    if (started) return
    started = true
    read(line)
  }

  fun reopen(encoding: Encoding) {
    if (!dirty) read(input?.row?.plus(1) ?: 0, encoding)
  }

  private fun read(line: Int, encoding: Encoding? = null) {
    if (busy) return
    val file = document?.file ?: original
    busy = true
    failure = 0
    viewModelScope.launch {
      try {
        val record = try {
          withContext(Dispatchers.IO) { journal?.read(file) }
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          damaged = true
          return@launch
        }
        val disk = withContext(Dispatchers.IO) {
          runCatching { Document(file, file.bytes(), encoding ?: record?.source?.format?.encoding) }
        }
        val source = disk.getOrNull()
        if (record != null) {
          val written = withContext(Dispatchers.IO) {
            source != null && record.value == source.text &&
              runCatching { record.source.encode(record.value, record.output).contentEquals(source.bytes) }.getOrDefault(false)
          }
          if (!written) {
            staged = true
            recovery = Recovery(record, source)
            return@launch
          }
          withContext(Dispatchers.IO) { journal?.remove(file) }
        }
        val loaded = disk.getOrThrow()
        val buffer = withContext(Dispatchers.Default) { Buffer(loaded.text) }
        install(loaded, Draft(loaded.text, line, buffer))
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: TooLarge) {
        large = true
      } catch (_: CharacterCodingException) {
        failure = R.string.editor_decode
      } catch (_: Exception) {
        failure = R.string.editor_read
      } finally {
        busy = false
      }
    }
  }

  private fun install(source: Document, draft: Draft) {
    input = draft
    document = source
    output = source.format
    recovery = null
  }

  fun restore() {
    val draft = recovery?.draft ?: return
    if (busy) return
    busy = true
    viewModelScope.launch {
      try {
        val buffer = withContext(Dispatchers.Default) { Buffer(draft.value) }
        val input = Draft(draft.source.text, buffer = buffer)
        input.saved(draft.source.text)
        input.locate(draft.caret)
        install(draft.source, input)
        output = draft.output
      } finally {
        busy = false
      }
    }
  }

  fun leave(keep: Boolean, done: (() -> Unit)? = null) {
    if (busy) return
    val file = document?.file ?: original
    val draft = if (keep && dirty) {
      val input = input ?: return
      Checkpoint(document ?: return, output, input.text(), input.caret)
    } else null
    busy = true
    checkpoint?.cancel()
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) {
          if (draft == null) journal?.remove(file) else journal?.store(draft)
        }
        staged = draft != null
        damaged = false
        recovery = null
        warning = false
        if (done == null) {
          busy = false
          read(0)
        } else done()
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        busy = false
        failure = R.string.editor_write
      }
    }
  }

  fun save(copy: Boolean = false, destination: File? = null) {
    require(destination == null || copy && local)
    val recovered = recovery?.draft
    val source = recovered?.source ?: document ?: return
    if (busy || (recovered != null && !copy)) return
    val value = recovered?.value ?: input?.text() ?: return
    val format = recovered?.output ?: output
    busy = true
    checkpoint?.cancel()
    conflict = false
    viewModelScope.launch {
      try {
        val updated = withContext(Dispatchers.IO) { source.write(value, copy, format, destination) }
        if (recovered == null) {
          input?.saved(updated.text)
          document = updated
          output = updated.format
        } else {
          val buffer = withContext(Dispatchers.Default) { Buffer(updated.text) }
          val input = Draft(updated.text, buffer = buffer)
          input.locate(recovered.caret)
          install(updated, input)
        }
        warning = withContext(Dispatchers.IO) { runCatching { journal?.remove(source.file) }.isFailure }
        staged = false
        saved = updated.file
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Changed) {
        conflict = true
      } catch (_: TooLarge) {
        failure = R.string.editor_limit
      } catch (_: CharacterCodingException) {
        failure = R.string.editor_encode
      } catch (_: Exception) {
        failure = R.string.editor_write
      } finally {
        busy = false
      }
    }
  }
}
