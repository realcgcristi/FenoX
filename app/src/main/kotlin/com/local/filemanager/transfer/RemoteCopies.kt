package com.local.filemanager.transfer

import android.content.Context
import com.local.filemanager.data.Location
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.data.RemoteError
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import org.json.JSONArray
import kotlin.math.min

internal class RemoteCopies(private val context: Context, private val source: Location.Server) {
  private val directory = File(context.cacheDir, "receiving")

  companion object {
    const val block = 4 * 1024 * 1024
    val active = ConcurrentHashMap.newKeySet<File>()

    fun unfinished(context: Context): Int {
      val directory = File(context.cacheDir, "receiving")
      val key = Regex("[0-9a-f]{64}")
      val stale = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
      return directory.listFiles().orEmpty().count { file ->
        val hashes = File(directory, file.name + ".sha")
        file !in active && key.matches(file.name) && file.isFile && file.lastModified() >= stale &&
          file.length() > 0 && hashes.isFile && hashes.lastModified() >= stale && hashes.length() >= 32
      }
    }

    fun transient(error: Exception): Boolean = when (error) {
      is com.local.filemanager.data.PendingUpload -> (error.cause as? Exception)?.let { transient(it) } == true
      is SSLException, is com.local.filemanager.data.VerifyKey -> false
      is RemoteError -> error.status in listOf(408, 421, 425, 426, 429, 450, 451, 500, 502, 503, 504)
      is com.jcraft.jsch.SftpException -> error.id == com.jcraft.jsch.ChannelSftp.SSH_FX_CONNECTION_LOST ||
        error.id == com.jcraft.jsch.ChannelSftp.SSH_FX_NO_CONNECTION
      is java.net.SocketException, is java.net.UnknownHostException, is java.net.SocketTimeoutException,
      is java.net.ProtocolException, is EOFException -> true
      else -> error.cause is java.net.SocketException || error.cause is java.net.SocketTimeoutException
    }

    fun retry(failure: Exception, attempt: Int, ready: () -> Unit) {
      if (attempt >= 3 || !transient(failure)) throw failure
      repeat(4 shl attempt) { ready(); Thread.sleep(100) }
    }

  }

  private fun key(item: RemoteEntry): File {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(source.client.account)
    val version = JSONArray(source.path).put(item.name).put(item.size).put(item.revision)
    val key = digest.digest(version.toString().toByteArray()).joinToString("") {
      (it.toInt() and 255).toString(16).padStart(2, '0')
    }
    return File(directory, key)
  }

  private fun hashes(file: File) = File(directory, file.name + ".sha")

  fun pending(entries: List<RemoteEntry>): Map<String, Long> {
    val stale = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    val files = directory.listFiles().orEmpty().mapTo(mutableSetOf()) { part ->
      if (part.lastModified() < stale) {
        val key = File(directory, part.name.removeSuffix(".sha"))
        if (active.add(key)) try {
          if (part.lastModified() < stale) part.delete()
        } finally {
          active.remove(key)
        }
      }
      part.name
    }
    if (files.isEmpty()) return emptyMap()
    return buildMap {
      for (item in entries) {
        if (item.directory || item.revision == null || item.size <= 0) continue
        val file = key(item)
        if (file.name in files && file !in active) {
          val count = min(item.size, hashes(file).length() / 32 * block)
          if (count > 0L && count <= file.length()) put(item.name, count)
        }
      }
    }
  }

  fun reconnect(saved: Download, ready: () -> Unit): Pair<RemoteEntry, Long> {
    require(saved.place.matches(source))
    val item = source.client.list(source.path).single { it.name == saved.name && !it.directory }
    val file = key(item)
    check(saved.key == file.name && active.add(file))
    try {
      if (min(file.lastModified(), hashes(file).lastModified()) < System.currentTimeMillis() - 7L * 86400000L) {
        check(!file.exists() || file.delete())
        hashes(file).delete()
      }
      return item to checked(file, item, ready)
    } finally { active.remove(file) }
  }

  fun discard(item: RemoteEntry) {
    val file = key(item)
    check(active.add(file))
    try {
      check(!file.exists() || file.delete())
      hashes(file).delete()
      Downloads.done(context, file)
    } finally {
      active.remove(file)
    }
  }

  fun possible(item: RemoteEntry): Boolean {
    if (item.revision == null || item.size <= 0) return false
    val file = key(item)
    val saved = min(item.size, min(file.length(), hashes(file).length() / 32 * block))
    return saved > 0 || enough(item, 0)
  }

  private fun enough(item: RemoteEntry, saved: Long): Boolean {
    val remaining = item.size - saved
    return item.size < directory.parentFile!!.usableSpace - 16L * 1024 * 1024 - remaining
  }

  // a completed block is reusable only when its private checkpoint still matches
  private fun checked(file: File, item: RemoteEntry, ready: () -> Unit): Long {
    if (!file.exists()) {
      hashes(file).delete()
      return 0L
    }
    var offset = 0L
    val digest = MessageDigest.getInstance("SHA-256")
    val expected = ByteArray(32)
    val buffer = ByteArray(128 * 1024)
    RandomAccessFile(file, "rw").use { data ->
      RandomAccessFile(hashes(file), "rw").use { sums ->
        while (offset < item.size && sums.filePointer + 32 <= sums.length()) {
          val next = offset + min(block.toLong(), item.size - offset)
          if (next > data.length()) break
          while (data.filePointer < next) {
            ready()
            val n = min(buffer.size.toLong(), next - data.filePointer).toInt()
            data.readFully(buffer, 0, n)
            digest.update(buffer, 0, n)
          }
          sums.readFully(expected)
          if (!digest.digest().contentEquals(expected)) break
          offset = next
        }
        data.setLength(offset)
        sums.setLength((offset + block - 1) / block * 32)
      }
    }
    return offset
  }

  private fun compare(file: File, input: InputStream, offset: Long, ready: () -> Unit) {
    val bytes = ByteArray(128 * 1024)
    val other = ByteArray(bytes.size)
    val remote = java.io.DataInputStream(input)
    file.inputStream().use { local ->
      var left = offset
      while (left > 0) {
        ready()
        val n = local.read(bytes, 0, min(left, bytes.size.toLong()).toInt())
        check(n > 0)
        remote.readFully(other, 0, n)
        check((0 until n).all { bytes[it] == other[it] })
        left -= n
      }
    }
  }

  fun deliver(item: RemoteEntry, ready: () -> Unit, destination: String, publish: (InputStream) -> Unit) {
    val file = key(item)
    check(active.add(file))
    try {
      check(checked(file, item, ready) == item.size)
      runCatching { Downloads.note(context, source, file, item, destination) }
      file.inputStream().use(publish)
      file.delete()
      hashes(file).delete()
      Downloads.done(context, file)
    } finally { active.remove(file) }
  }

  fun <T> receive(
    item: RemoteEntry,
    ready: () -> Unit,
    progress: (Long) -> Unit,
    destination: String? = null,
    keep: Boolean = false,
    publish: (InputStream) -> T,
  ): T {
    val file = key(item)
    check(active.add(file))
    try {
      check(directory.isDirectory || directory.mkdirs())
      runCatching { Downloads.note(context, source, file, item, destination) }
      val client = source.client
      val path = source.path + item.name
      val digest = MessageDigest.getInstance("SHA-256")
      val buffer = ByteArray(128 * 1024)
      var failures = 0
      var ranges = client.address.substringBefore(':').lowercase() in setOf("https", "s3", "cloud", "nfs")
      while (true) {
        ready()
        var offset = checked(file, item, ready)
        if (!enough(item, offset)) throw com.local.filemanager.data.Offline.Space()
        try {
          check(client.list(source.path).single { it.name == item.name } == item)
          progress(offset)
          if (offset > 0 && offset == item.size && ranges) break
          val start = if (ranges) offset else 0
          client.stream(path, start, item.revision).use { read ->
            check(read.size < 0 || read.size == item.size)
            if (start < offset) {
              try {
                compare(file, read.input, offset, ready)
              } catch (different: IllegalStateException) {
                file.delete()
                hashes(file).delete()
                throw different
              }
            }
            val limit = if (read.end == -1L) item.size else read.end
            check(limit == item.size)
            RandomAccessFile(file, "rw").use { data ->
              RandomAccessFile(hashes(file), "rw").use { sums ->
                data.seek(offset)
                sums.seek(sums.length())
                while (offset < item.size) {
                  digest.reset()
                  val next = offset + min(block.toLong(), item.size - offset)
                  while (offset < next) {
                    ready()
                    val n = read.input.read(buffer, 0, min(buffer.size.toLong(), next - offset).toInt())
                    if (n <= 0) throw EOFException()
                    data.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    offset += n
                    progress(offset)
                  }
                  sums.write(digest.digest())
                }
                check(read.input.read() < 0)
                data.fd.sync()
                sums.fd.sync()
              }
            }
          }
          check(client.list(source.path).single { it.name == item.name } == item)
          break
        } catch (failure: Exception) {
          if (failure is RemoteError && failure.status == 200 && ranges) {
            ranges = false
            continue
          }
          retry(failure, failures++, ready)
        }
      }
      ready()
      val result = file.inputStream().use(publish)
      if (keep) return result
      file.delete()
      hashes(file).delete()
      Downloads.done(context, file)
      return result
    } finally {
      active.remove(file)
    }
  }
}
