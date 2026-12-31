package com.local.filemanager.ui.viewer

import android.content.Context
import android.util.AtomicFile
import com.local.filemanager.data.PdfPage
import com.local.filemanager.data.pdfCount
import com.local.filemanager.transfer.stamp
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import kotlinx.coroutines.*

private val writing = Dispatchers.IO.limitedParallelism(1)
private val cleanup = CoroutineScope(SupervisorJob() + writing)
private val occupied = mutableSetOf<File>()

internal class PdfJournal(private val app: Context, private val file: File) {
  private val key = UUID.nameUUIDFromBytes(file.absolutePath.encodeToByteArray())
  private val root = File(app.noBackupFilesDir, "pdf/$key")
  var workspace = File(root, UUID.randomUUID().toString())
    private set
  private val record get() = AtomicFile(File(workspace, "markup"))
  var version = ""
  var found = false
    private set
  val changed get() = stamp(file.path) != version

  suspend fun open(): Book? = withContext(writing) {
    val inactive = root.listFiles().orEmpty().filter { it.isDirectory && it !in occupied }
    val sessions = inactive.filter {
      File(it, "markup").exists() || File(it, "markup.bak").exists()
    }
    for (folder in inactive - sessions.toSet()) folder.deleteRecursively()
    val prior = sessions.maxByOrNull { it.lastModified() }
    if (prior != null) {
      found = true
      workspace = prior
    }
    occupied.add(workspace)
    if (prior == null) {
      check(workspace.mkdirs())
      return@withContext null
    }
    val crc = CRC32()
    val sources = mutableMapOf<File, Pair<Int, Boolean>>()
    DataInputStream(CheckedInputStream(record.openRead().buffered(), crc)).use { data ->
      require(data.readInt() == 1 && data.readUTF() == file.absolutePath)
      version = data.readUTF()
      val active = data.readInt()
      val count = data.readInt()
      require(count in 1..100000 && active in 0 until count)
      val pages = ArrayList<Sheet>()
      repeat(count) {
        ensureActive()
        val name = data.readUTF()
        require(name.startsWith("source") && name.endsWith(".pdf") && '/' !in name)
        val source = File(workspace, name)
        val (size, forms) = sources.getOrPut(source) {
          var fields = false
          val size = pdfCount(app, source) { fields = it }
          size to fields
        }
        val index = data.readInt()
        val turns = data.readInt()
        require(index in 0 until size && turns in 0..3)
        pages.add(Sheet(PdfPage(source, index, turns), data.marks(), forms, size))
      }
      require(crc.value == data.readLong() && data.read() == -1)
      Book(pages, active)
    }
  }

  private fun write(book: Book?) {
    val state = record
    if (book == null) {
      state.delete()
      check(!state.baseFile.exists())
      return
    }
    val stream = state.startWrite()
    try {
      val crc = CRC32()
      val data = DataOutputStream(CheckedOutputStream(stream.buffered(), crc))
      data.writeInt(1)
      data.writeUTF(file.absolutePath)
      data.writeUTF(version)
      data.writeInt(book.index)
      data.writeInt(book.pages.size)
      for (sheet in book.pages) {
        check(sheet.source.file.parentFile == workspace)
        data.writeUTF(sheet.source.file.name)
        data.writeInt(sheet.source.index)
        data.writeInt(sheet.source.turns)
        data.marks(sheet.marks)
      }
      data.writeLong(crc.value)
      data.flush()
      state.finishWrite(stream)
    } catch (error: Exception) {
      state.failWrite(stream)
      throw error
    }
  }

  suspend fun store(book: Book?) = withContext(writing) { write(book) }

  fun close(keep: Boolean, pending: Book?) {
    cleanup.launch {
      try {
        if (!keep) {
          workspace.deleteRecursively()
          root.delete()
        } else if (pending != null) runCatching { write(pending) }
      } finally {
        occupied.remove(workspace)
      }
    }
  }
}
