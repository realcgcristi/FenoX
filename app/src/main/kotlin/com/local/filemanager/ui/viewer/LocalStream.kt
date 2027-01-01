package com.local.filemanager.ui.viewer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.FileSharing
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import okio.BufferedSource
import okio.buffer
import okio.source

internal data class HomeNetwork(val address: Inet4Address, val bits: Int) {
  fun contains(ip: InetAddress): Boolean {
    if (ip !is Inet4Address || ip == address || !ip.isSiteLocalAddress) return false
    val left = ip.address
    val right = address.address
    return (0 until bits).all { (left[it / 8].toInt() xor right[it / 8].toInt()) and (128 shr (it % 8)) == 0 }
  }
}

internal fun Context.homeNetwork(): HomeNetwork {
  val manager = checkNotNull(getSystemService(ConnectivityManager::class.java))
  val active = checkNotNull(manager.activeNetwork)
  val network = checkNotNull(manager.getNetworkCapabilities(active))
  require(network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
    network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
  val link = checkNotNull(manager.getLinkProperties(active)).linkAddresses.first {
    it.address is Inet4Address && it.address.isSiteLocalAddress && it.prefixLength in 8..30
  }
  return HomeNetwork(link.address as Inet4Address, link.prefixLength)
}

internal fun BufferedSource.fields(): Map<String, String> {
  val headers = mutableMapOf<String, String>()
  repeat(64) {
    val line = readUtf8LineStrict(2048)
    if (line.isEmpty()) return headers
    headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
  }
  error("headers")
}

private fun String.range(size: Long): LongRange {
  require(startsWith("bytes=") && ',' !in this)
  val range = substring(6)
  val start = range.substringBefore('-')
  val end = range.substringAfter('-')
  val first = if (start.isEmpty()) maxOf(0, size - end.toLong()) else start.toLong()
  val last = if (end.isEmpty() || start.isEmpty()) size - 1 else minOf(size - 1, end.toLong())
  require(first in 0 until size && last in first until size)
  return first..last
}

internal class LocalStream(
  context: Context, item: FileEntry, private val network: HomeNetwork, private val receiver: InetAddress,
) : Closeable {
  private val input = FileRepository(context).mediaInput(item)
  private val file = File(input.path)
  val mime = FileSharing.mimeTypeFor(file)
  private val path = "/" + UUID.randomUUID().toString() + "/media"
  private val size = input.bytes
  private val server = ServerSocket()
  private val peers = ConcurrentHashMap.newKeySet<Socket>()
  private val channel = try {
    require(network.contains(receiver) && file.canonicalFile == file && size > 0)
    require(mime.startsWith("video/") || mime.startsWith("audio/"))
    server.bind(java.net.InetSocketAddress(network.address, 0), 4)
    server.soTimeout = 500
    FileInputStream(file).channel.also {
      if (!input.matches() || it.size() != size) {
        it.close()
        error("file changed")
      }
    }
  } catch (e: Exception) {
    server.close()
    throw e
  }
  val url = "http://" + network.address.hostAddress + ":" + server.localPort + path

  suspend fun listen() = coroutineScope {
    while (isActive && !server.isClosed) {
      val client = try { server.accept() }
      catch (_: SocketTimeoutException) { continue }
      catch (e: Exception) { if (server.isClosed) break else throw e }
      if (client.inetAddress != receiver || peers.size >= 6) {
        client.close()
        continue
      }
      peers.add(client)
      launch(Dispatchers.IO) {
        try {
          client.use { socket ->
            socket.soTimeout = 8000
            serve(socket)
          }
        } catch (_: java.io.IOException) { }
        catch (_: IllegalArgumentException) { }
        catch (_: IllegalStateException) { }
        finally { peers.remove(client) }
      }
    }
  }

  private suspend fun serve(socket: Socket) {
    val request = socket.source().buffer()
    val line = request.readUtf8LineStrict(1024).split(' ')
    if (line.size != 3 || line[1] != path || !input.matches()) return
    val method = line[0]
    if (method !in listOf("GET", "HEAD", "OPTIONS")) return
    val header = request.fields()
    val output = socket.getOutputStream()
    val range = header["range"]
    val bytes = try { range?.range(size) ?: (0 until size) }
    catch (_: Exception) {
      output.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + size + "\r\nContent-Length: 0\r\n\r\n").toByteArray())
      return
    }
    val length = bytes.last - bytes.first + 1
    val reply = buildString {
      append(if (range == null) "HTTP/1.1 200 OK\r\n" else "HTTP/1.1 206 Partial Content\r\n")
      append("Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range, Content-Type\r\n")
      append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
      append("Content-Type: ").append(mime).append("\r\nAccept-Ranges: bytes\r\n")
      append("Content-Length: ").append(if (method == "OPTIONS") 0 else length).append("\r\n")
      if (range != null) append("Content-Range: bytes ").append(bytes.first).append('-').append(bytes.last).append('/').append(size).append("\r\n")
      append("transferMode.dlna.org: Streaming\r\n")
      append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
      append("Cache-Control: no-store\r\nConnection: close\r\n\r\n")
    }
    output.write(reply.toByteArray())
    if (method != "GET") return
    var offset = bytes.first
    val buffer = ByteBuffer.allocate(65536)
    while (offset <= bytes.last) {
      currentCoroutineContext().ensureActive()
      buffer.clear()
      buffer.limit(minOf(buffer.capacity().toLong(), bytes.last - offset + 1).toInt())
      val count = channel.read(buffer, offset)
      if (count < 1) return
      output.write(buffer.array(), 0, count)
      offset += count
    }
  }

  override fun close() {
    runCatching { server.close() }
    peers.forEach { runCatching { it.close() } }
    runCatching { channel.close() }
  }
}
