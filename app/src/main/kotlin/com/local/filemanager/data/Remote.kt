package com.local.filemanager.data

import android.util.Xml
import com.jcraft.jsch.HostKey
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.time.Duration
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import org.xmlpull.v1.XmlPullParser

class RemoteError(val status: Int) : IOException()

data class RemoteEntry(val name: String, val directory: Boolean, val size: Long, val revision: String? = null)

internal class RemoteRead : Closeable {
  private val handles = ArrayDeque<AutoCloseable>()
  lateinit var input: InputStream
  var size = -1L
  var end = -1L

  fun <T : AutoCloseable> keep(handle: T): T = handle.also { handles.addFirst(it) }

  override fun close() {
    while (handles.isNotEmpty()) {
      val handle = handles.removeFirst()
      runCatching { handle.close() }
    }
  }
}

internal interface RemoteFiles {
  fun stream(path: List<String>, offset: Long, read: RemoteRead)
  fun list(path: List<String>): List<RemoteEntry>
  fun download(path: List<String>, output: OutputStream)
  fun upload(path: List<String>, input: InputStream)
  fun mkdir(path: List<String>)
  fun edit(path: List<String>, item: RemoteEntry, target: List<String>?)
}

class Remote(val address: String, val username: String, private val password: String, private val trusted: HostKey? = null) {
  private val endpoint = requireNotNull(runCatching { URI(address.replace(" ", "%20")) }.getOrNull())
  private val protocol = endpoint.scheme?.lowercase()
  private val root = endpoint.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }

  init {
    require(protocol in setOf("https", "ftp", "ftps", "sftp", "smb"))
    require(endpoint.host != null && endpoint.userInfo == null && endpoint.query == null && endpoint.fragment == null)
    require(endpoint.port == -1 || endpoint.port in 1..65535)
    require(root.all(::valid))
    require(username.none { it.isISOControl() } && password.none { it.isISOControl() })
    require(protocol != "https" || ':' !in username)
    require(protocol != "sftp" || username.isNotBlank())
    require(protocol != "smb" || (root.isNotEmpty() && username.substringAfter('\\').isNotBlank()))
  }

  private val files: RemoteFiles? = when (protocol) {
    "sftp" -> Sftp(endpoint, username, password, trusted)
    "smb" -> Smb(endpoint, username, password)
    else -> null
  }

  fun list(path: List<String>): List<RemoteEntry> {
    require(path.all(::valid))
    files?.let { return it.list(root + path).filter { entry -> valid(entry.name) } }
    if (protocol != "https") return ftp(path) { entries() }
    val request = dav(path, directory = true)
      .header("Depth", "1")
      .method("PROPFIND", properties)
      .build()
    http.newCall(request).execute().use { response ->
      if (response.code != 207) throw RemoteError(response.code)
      return parse(request.url, response.body.byteStream())
    }
  }

  internal fun offline(place: ConnectedPlace): String {
    require(place.address == address && streams)
    return Offline.seal(place, username, password, trusted)
  }

  internal val streams get() = files != null || protocol == "https"

  internal fun edit(path: List<String>, item: RemoteEntry, target: List<String>?) {
    require(streams && !item.directory && item.revision != null && valid(item.name) && path.all(::valid))
    require(target == null || target.isNotEmpty() && target.all(::valid))
    val source = path + item.name
    require(source != target)
    if (files != null) return files.edit(root + source, item, target?.let { root + it })
    val request = dav(source).header("If-Match", item.revision)
    if (target == null) request.delete()
    else request.method("MOVE", null)
      .header("Destination", dav(target).build().url.toString()).header("Overwrite", "F")
    http.newCall(request.build()).execute().use { response ->
      if (response.code !in setOf(200, 201, 204)) throw RemoteError(response.code)
    }
  }

  internal fun stream(path: List<String>, offset: Long): RemoteRead {
    require(streams && path.isNotEmpty() && path.all(::valid) && offset >= 0)
    val read = RemoteRead()
    try {
      if (files != null) {
        files.stream(root + path, offset, read)
      } else {
        val request = dav(path)
          .header("Accept-Encoding", "identity")
          .header("Range", "bytes=$offset-")
          .build()
        val response = read.keep(http.newCall(request).execute())
        if (!response.header("Content-Encoding", "identity").equals("identity", true)) throw IOException()
        val length = response.body.contentLength()
        when {
          response.code == 200 && offset == 0L -> read.size = length
          response.code == 206 -> {
            val range = contentRange.matchEntire(response.header("Content-Range").orEmpty()) ?: throw IOException()
            val (from, to, total) = range.destructured
            read.size = total.toLong()
            val last = to.toLong()
            if (from.toLong() != offset || last !in offset until read.size) throw IOException()
            read.end = last + 1
            if (length >= 0 && length != read.end - offset) throw IOException()
          }
          else -> throw RemoteError(response.code)
        }
        read.input = response.body.byteStream()
      }
      return read
    } catch (failure: Throwable) {
      read.close()
      throw failure
    }
  }

  fun download(path: List<String>, output: OutputStream) {
    require(path.isNotEmpty() && path.all(::valid))
    files?.let { return it.download(root + path, output) }
    if (protocol == "https") {
      http.newCall(dav(path).build()).execute().use { response ->
        if (response.code != 200) throw RemoteError(response.code)
        response.body.byteStream().copyTo(output)
      }
    } else {
      ftp(path.dropLast(1)) { verify(retrieveFile(path.last(), output)) }
    }
  }

  fun upload(path: List<String>, input: InputStream) {
    require(path.isNotEmpty() && path.all(::valid))
    files?.let { return it.upload(root + path, input) }
    if (protocol == "https") {
      val body = object : RequestBody() {
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun isOneShot() = true
        override fun writeTo(sink: BufferedSink) {
          input.copyTo(sink.outputStream())
        }
      }
      val request = dav(path).header("If-None-Match", "*").put(body).build()
      http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw RemoteError(response.code)
      }
    } else {
      ftp(path.dropLast(1)) {
        val name = path.last()
        if (entries().any { it.name.equals(name, ignoreCase = true) }) throw RemoteError(553)
        verify(storeFile(name, input))
      }
    }
  }

  fun mkdir(path: List<String>) {
    require(path.isNotEmpty() && path.all(::valid))
    files?.let { return it.mkdir(root + path) }
    if (protocol == "https") {
      val request = dav(path, directory = true).method("MKCOL", null).build()
      http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw RemoteError(response.code)
      }
    } else {
      ftp(path.dropLast(1)) { verify(makeDirectory(path.last())) }
    }
  }

  private fun <T> ftp(path: List<String>, block: FTPClient.() -> T): T {
    val client = if (protocol == "ftps") SecureFtp(endpoint.host) else FTPClient()
    try {
      client.connectTimeout = 10_000
      client.defaultTimeout = 30_000
      client.setDataTimeout(Duration.ofSeconds(30))
      client.controlEncoding = "UTF-8"
      client.setIpAddressFromPasvResponse(false)
      client.connect(endpoint.host, if (endpoint.port == -1) 21 else endpoint.port)
      client.verify(FTPReply.isPositiveCompletion(client.replyCode))
      client.verify(client.login(username.ifEmpty { "anonymous" }, password))
      if (client is FTPSClient) {
        client.execPBSZ(0)
        client.execPROT("P")
      }
      client.enterLocalPassiveMode()
      client.verify(client.setFileType(FTP.BINARY_FILE_TYPE))
      val folder = (root + path).joinToString("/")
      val prefix = if (endpoint.path.isNullOrEmpty()) "" else "/"
      if (folder.isNotEmpty() || prefix.isNotEmpty()) client.verify(client.changeWorkingDirectory(prefix + folder))
      return client.block()
    } finally {
      client.disconnect()
    }
  }

  private fun FTPClient.verify(success: Boolean) {
    if (!success) throw RemoteError(replyCode)
  }

  private fun FTPClient.entries(): List<RemoteEntry> {
    var files = mlistDir()
    if (!FTPReply.isPositiveCompletion(replyCode)) files = listFiles()
    verify(FTPReply.isPositiveCompletion(replyCode))
    return files.filter { valid(it.name) }.map { RemoteEntry(it.name, it.isDirectory, it.size) }
  }

  private fun dav(path: List<String>, directory: Boolean = false): Request.Builder {
    val url = endpoint.toASCIIString().toHttpUrl().newBuilder()
    path.forEach { url.addPathSegment(it) }
    if (directory) url.addPathSegment("")
    val request = Request.Builder().url(url.build())
    if (username.isNotEmpty()) request.header("Authorization", Credentials.basic(username, password, Charsets.UTF_8))
    return request
  }

  private fun parse(base: HttpUrl, input: InputStream): List<RemoteEntry> {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(input, null)
    val entries = mutableListOf<RemoteEntry>()
    val parent = base.pathSegments.dropLast(1)
    var href: HttpUrl? = null
    var folder = false
    var size = -1L
    var etag: String? = null
    while (true) {
      when (parser.nextToken()) {
        XmlPullParser.END_DOCUMENT -> return entries
        XmlPullParser.DOCDECL -> throw IOException("WebDAV XML")
        XmlPullParser.START_TAG -> if (parser.namespace == "DAV:") {
          when (parser.name) {
            "response" -> {
              href = null
              folder = false
              size = -1L
              etag = null
            }
            "href" -> if (parser.depth == 3) href = base.resolve(parser.nextText().trim())
            "collection" -> folder = true
            "getcontentlength" -> size = parser.nextText().trim().toLongOrNull() ?: -1L
            "getetag" -> etag = parser.nextText().trim().takeIf {
              it.length in 2..512 && it.first() == '"' && it.last() == '"' &&
                it.substring(1, it.lastIndex).all { c -> c in '!'..'~' && c != '"' }
            }
          }
        }
        XmlPullParser.END_TAG -> if (parser.name == "response" && parser.namespace == "DAV:") {
          val url = href ?: continue
          if (!url.isHttps || url.host != base.host || url.port != base.port) continue
          val segments = url.pathSegments.dropLastWhile { it.isEmpty() }
          if (segments.size != parent.size + 1 || segments.dropLast(1) != parent) continue
          val name = segments.last()
          if (valid(name)) entries.add(RemoteEntry(name, folder, size, etag))
        }
      }
    }
  }

  private companion object {
    val contentRange = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)
    val http = OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .build()

    val properties = """<propfind xmlns="DAV:"><prop><resourcetype/><getcontentlength/><getetag/></prop></propfind>"""
      .toRequestBody("application/xml; charset=utf-8".toMediaType())

    fun valid(name: String): Boolean =
      name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it.isISOControl() }
  }

  private class SecureFtp(private val host: String) : FTPSClient(false, SSLContext.getDefault()) {
    init {
      setEndpointCheckingEnabled(true)
      setHostnameVerifier(http.hostnameVerifier)
    }

    // commons net checks the hostname only on the control connection
    override fun _openDataConnection_(command: String, arg: String?): Socket? {
      val socket = super._openDataConnection_(command, arg) ?: return null
      if (socket !is SSLSocket || !http.hostnameVerifier.verify(host, socket.session)) {
        socket.close()
        throw SSLHandshakeException("FTPS")
      }
      return socket
    }
  }
}
