package com.local.filemanager.data

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

// RFC 5531, RFC 1813. Only mount, lookup, list and read are exposed.
internal class Nfs(private val endpoint: URI, private val root: List<String>) : RemoteFiles {
  private val directory = ("/" + root.joinToString("/")).toByteArray().also { require(it.size <= 1024) }

  private inner class Rpc(port: Int) : Closeable {
    private val socket = Socket().apply {
      soTimeout = 20_000
      tcpNoDelay = true
      try {
        connect(InetSocketAddress(endpoint.host, port), 10_000)
      } catch (failure: Exception) {
        close()
        throw failure
      }
    }
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    var auth = true

    override fun close() = socket.close()

    fun call(procedure: Int, program: Int = 100003, body: DataOutputStream.() -> Unit): DataInputStream {
      val id = next.incrementAndGet()
      val request = ByteArrayOutputStream()
      DataOutputStream(request).apply {
        ints(id, 0, 2, program, if (program == 100000) 2 else 3, procedure)
        if (auth) {
          ints(1, 28, 0)
          opaque("fenox".toByteArray())
          ints(65534, 65534, 0)
        } else ints(0, 0)
        ints(0, 0)
        body()
      }
      output.writeInt(request.size() or Int.MIN_VALUE)
      request.writeTo(output)
      output.flush()
      val result = ByteArrayOutputStream()
      var fragments = 0
      do {
        val record = input.readInt()
        val size = record and Int.MAX_VALUE
        if (++fragments > 512 || size > 1_048_576 - result.size()) throw IOException()
        result.write(ByteArray(size).also(input::readFully))
      } while (record >= 0)
      return DataInputStream(result.toByteArray().inputStream()).apply {
        if (readInt() != id || readInt() != 1) throw IOException()
        if (readInt() != 0) throw RemoteError(403)
        readInt()
        opaque(400)
        when (readInt()) {
          0 -> Unit
          3 -> throw UnsupportedOperationException()
          else -> throw IOException()
        }
      }
    }

    private fun lookup(parent: ByteArray, name: String): Pair<ByteArray, Stat> {
      val reply = call(3) { opaque(parent); opaque(name.toByteArray()) }.success()
      val handle = reply.opaque(64)
      val info = reply.post() ?: call(1) { opaque(handle) }.success().stat()
      return handle to info
    }

    fun resolve(mount: ByteArray, path: List<String>, folder: Boolean): Pair<ByteArray, Stat?> {
      require(path.take(root.size) == root && path.size - root.size <= 128)
      var handle = mount
      var info: Stat? = null
      for (index in root.size until path.size) {
        val name = path[index]
        require(name != "." && name != ".." && '/' !in name && name.toByteArray().size <= 255)
        val node = lookup(handle, name)
        info = node.second
        if (info.type != (if (folder || index < path.lastIndex) 2 else 1)) throw RemoteError(403)
        handle = node.first
      }
      return handle to info
    }

    fun contents(handle: ByteArray, plus: Boolean): List<RemoteEntry> {
      var cookie = 0L
      var verifier = 0L
      var count = 0
      val files = mutableListOf<RemoteEntry>()
      do {
        val previous = cookie
        val reply = call(if (plus) 17 else 16) {
          opaque(handle)
          writeLong(cookie)
          writeLong(verifier)
          writeInt(32 * 1024)
          if (plus) writeInt(128 * 1024)
        }.success()
        reply.post()
        val changed = reply.readLong()
        if (previous != 0L && verifier != changed) throw RemoteError(409)
        verifier = changed
        while (reply.flag()) {
          if (++count > 100_000) throw IOException()
          reply.readLong()
          val name = reply.opaque(255).decodeToString(throwOnInvalidSequence = true)
          cookie = reply.readLong()
          val info = if (plus) reply.post() else null
          if (plus && reply.flag()) reply.opaque(64)
          if (!FileOperations.isValidName(name) || name.any(Char::isISOControl) || '/' in name || name == "." || name == "..") continue
          val stat = info ?: lookup(handle, name).second
          if (stat.type == 1 || stat.type == 2) files.add(
            RemoteEntry(name, stat.type == 2, stat.size, stat.revision, canMove = false, modified = stat.modified)
          )
        }
        if (reply.flag()) break
        if (cookie == previous || cookie == 0L) throw IOException()
      } while (true)
      return files
    }

    fun reader(handle: ByteArray, info: Stat, start: Long) = object : InputStream() {
      var position = start
      var bytes = ByteArray(0)
      var cursor = 0

      override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
      }

      override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || off > buffer.size - len) throw IndexOutOfBoundsException()
        if (len == 0) return 0
        if (position == info.size) return -1
        if (cursor >= bytes.size) {
          val max = minOf(info.size - position, 65536L).toInt()
          val reply = call(6) { opaque(handle); writeLong(position); writeInt(max) }.success()
          if (reply.post()?.let { it != info } == true) throw RemoteError(409)
          val count = reply.readInt()
          val end = reply.flag()
          bytes = reply.opaque(max)
          if (bytes.size != count || count == 0 || end && position + count < info.size) throw EOFException()
          cursor = 0
        }
        val count = minOf(len, bytes.size - cursor)
        bytes.copyInto(buffer, off, cursor, cursor + count)
        position += count
        cursor += count
        return count
      }
    }
  }

  private fun open(read: RemoteRead): Pair<Rpc, ByteArray> {
    val port = endpoint.rawQuery?.substringAfter('=')?.toInt() ?: Rpc(111).use {
      it.auth = false
      it.call(3, 100000) { ints(100005, 3, 6, 0) }.readInt()
    }
    if (port !in 1..65535) throw RemoteError(404)
    Rpc(port).use { mount ->
      val reply = mount.call(1, 100005) { opaque(directory) }.success()
      val handle = reply.opaque(64)
      val flavors = List(reply.readInt().also { if (it !in 0..64) throw IOException() }) { reply.readInt() }
      // UMNT removes the bookkeeping entry. NFSv3 handles are stateless.
      runCatching { mount.call(3, 100005) { opaque(directory) } }
      if (flavors.isNotEmpty() && 0 !in flavors && 1 !in flavors) throw RemoteError(403)
      val rpc = read.keep(Rpc(endpoint.port.takeIf { it > 0 } ?: 2049))
      rpc.auth = 1 in flavors
      return rpc to handle
    }
  }

  override fun list(path: List<String>) = RemoteRead().use {
    val (rpc, mount) = open(it)
    val (folder) = rpc.resolve(mount, path, true)
    try {
      rpc.contents(folder, true)
    } catch (_: UnsupportedOperationException) {
      rpc.contents(folder, false)
    }
  }

  override fun stream(path: List<String>, offset: Long, read: RemoteRead) = stream(path, offset, read, null)

  fun stream(path: List<String>, offset: Long, read: RemoteRead, revision: String?) {
    val (rpc, mount) = open(read)
    val (handle, metadata) = rpc.resolve(mount, path, false)
    val info = checkNotNull(metadata)
    if (offset > info.size || revision != null && revision != info.revision) throw RemoteError(409)
    read.size = info.size
    read.input = rpc.reader(handle, info, offset)
  }

  override fun download(path: List<String>, output: OutputStream) {
    RemoteRead().use {
      stream(path, 0, it)
      it.input.copyTo(output)
    }
  }

  override fun upload(path: List<String>, input: InputStream): Nothing = throw RemoteError(403)
  override fun mkdir(path: List<String>): Nothing = throw RemoteError(403)
  override fun edit(path: List<String>, item: RemoteEntry, target: List<String>?): Nothing = throw RemoteError(403)

  private data class Stat(val type: Int, val size: Long, val modified: Long, val revision: String)

  private companion object {
    val next = AtomicInteger()

    fun DataOutputStream.ints(vararg values: Int) = values.forEach { writeInt(it) }
    fun DataOutputStream.opaque(bytes: ByteArray) {
      writeInt(bytes.size)
      write(bytes)
      repeat((-bytes.size) and 3) { writeByte(0) }
    }

    fun DataInputStream.opaque(limit: Int): ByteArray {
      val length = readInt()
      if (length !in 0..limit) throw IOException()
      val bytes = ByteArray(length).also { readFully(it) }
      repeat((-length) and 3) { readByte() }
      return bytes
    }

    fun DataInputStream.flag() = when (readInt()) {
      0 -> false
      1 -> true
      else -> throw IOException()
    }

    fun DataInputStream.success(): DataInputStream {
      when (readInt()) {
        0 -> return this
        1, 13 -> throw RemoteError(403)
        2, 70 -> throw RemoteError(404)
        10004 -> throw UnsupportedOperationException()
        else -> throw IOException()
      }
    }

    fun DataInputStream.post() = if (flag()) stat() else null

    fun DataInputStream.stat(): Stat {
      val type = readInt()
      repeat(4) { readInt() }
      val size = readLong().also { if (it < 0) throw IOException() }
      readLong()
      readLong()
      val fs = readLong()
      val file = readLong()
      readLong()
      val time = readLong()
      val changed = readLong()
      val modified = (time ushr 32) * 1000 + (time and 0xffffffffL) / 1_000_000L
      return Stat(type, size, modified, "nfs:$fs:$file:$size:$time:$changed")
    }
  }
}

internal fun URI.validMount() = rawQuery == null || scheme.equals("nfs", true) &&
  rawQuery.matches(Regex("mountport=[0-9]{1,5}")) && rawQuery.substringAfter('=').toInt() in 1..65535
