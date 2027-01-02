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
internal class PendingUpload(val name: String, failure: Exception) : IOException(failure)

private class Upload(input: InputStream, private val expected: Long) : java.io.FilterInputStream(input) {
  var sent = 0L
    private set

  init {
    if (expected == 0L) finish()
  }

  private fun finish() {
    if (super.read() >= 0) throw java.io.EOFException()
  }

  private fun count(n: Int) {
    if (n > 0) sent = Math.addExact(sent, n.toLong())
    if (expected < 0) return
    if (sent > expected || n < 0 && sent != expected) throw java.io.EOFException()
    // check eof before the server can accept the final bytes
    if (n > 0 && sent == expected) finish()
  }

  override fun read(): Int =
    if (sent == expected) -1 else super.read().also { count(if (it < 0) -1 else 1) }

  override fun read(bytes: ByteArray, offset: Int, length: Int): Int = when {
    length == 0 -> 0
    sent == expected -> -1
    else -> super.read(bytes, offset, length).also(::count)
  }
}

data class RemoteEntry(
  val name: String, val directory: Boolean, val size: Long, val revision: String? = null,
  val canMove: Boolean = true, val canDelete: Boolean = canMove, val modified: Long = 0L, val ambiguous: Boolean = false,
)

internal fun remoteTime(value: String): Long {
  if (value.isBlank()) return 0L
  return runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrElse {
    runCatching { java.time.ZonedDateTime.parse(value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
      .toInstant().toEpochMilli() }.getOrDefault(0L)
  }
}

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

class Remote(
  val address: String, val username: String, private val password: String, private val trusted: HostKey? = null,
  private val identity: ByteArray? = null, private val region: String = "",
  private val cloudScope: String? = null,
) {
  private val endpoint = requireNotNull(runCatching { URI(address.replace(" ", "%20")) }.getOrNull())
  private val protocol = endpoint.scheme?.lowercase()
  private val root = endpoint.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }

  init {
    require(protocol in setOf("https", "ftp", "ftps", "sftp", "smb", "cloud", "s3", "nfs"))
    require(endpoint.host != null && endpoint.userInfo == null && endpoint.validMount() && endpoint.fragment == null)
    require(endpoint.port == -1 || endpoint.port in 1..65535)
    require(root.all(::valid))
    require(username.none { it.isISOControl() } && password.none { it.isISOControl() })
    require(identity == null || protocol == "sftp")
    require(protocol != "cloud" || root.isEmpty() && endpoint.port == -1)
    require(cloudScope == null || protocol == "cloud" && endpoint.host == "dropbox" && cloudScope.isNotBlank())
    require(protocol != "nfs" || root.isNotEmpty() && username.isEmpty() && password.isEmpty())
    require(protocol != "s3" || root.isNotEmpty())
    require(protocol != "https" || ':' !in username)
    require(protocol != "sftp" || username.isNotBlank())
    require(protocol != "smb" || (root.isNotEmpty() && username.substringAfter('\\').isNotBlank()))
  }

  private val files: RemoteFiles? = when (protocol) {
    "nfs" -> Nfs(endpoint, root)
    "sftp" -> Sftp(endpoint, username, password, trusted, identity)
    "s3" -> Bucket(endpoint, region, username, password, http)
    "cloud" -> Cloud(endpoint.host, password, http)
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
    return Offline.seal(place, username, password, trusted, identity, region, cloudScope, reference(place.path))
  }

  internal fun reference(path: List<String>) = (files as? Cloud)?.reference(path).orEmpty()

  internal fun confirm(path: List<String>) {
    (files as? Cloud)?.confirm(path)
  }

  internal fun bind(path: List<String>, expected: String) {
    (files as? Cloud)?.bind(path, expected)
  }

  internal val cloud get() = files is Cloud
  internal val sessions get() = protocol == "cloud" && endpoint.host in setOf("google", "onedrive")
  internal val readonly get() = files is Nfs
  private val dates = LinkedHashMap<List<String>, Pair<RemoteEntry, Int>>()

  fun date(path: List<String>, saved: RemoteEntry, modified: Long): Int? {
    if (modified < 1000 || saved.modified <= 0) return null
    val status = if (modified / 1000 == saved.modified / 1000) com.local.filemanager.R.string.remote_date_kept
      else com.local.filemanager.R.string.remote_date_assigned
    synchronized(dates) {
      dates[path + saved.name] = saved to status
      if (dates.size > 2000) dates.remove(dates.keys.first())
    }
    return status
  }

  fun date(path: List<String>, item: RemoteEntry): Int? = synchronized(dates) {
    dates[path + item.name]?.takeIf { it.first == item }?.second
  }
  internal val account by lazy {
    val scope = if (cloudScope != null) org.json.JSONArray().put(address).put("oauth").put(cloudScope)
      else org.json.JSONArray().put(address).put(username).put(region)
      .put(trusted?.key.orEmpty()).put(if (protocol == "cloud") password else "")
    java.security.MessageDigest.getInstance("SHA-256").digest(scope.toString().toByteArray())
  }

  internal val createOnly get() = protocol in setOf("https", "s3", "smb") ||
    (files is Cloud && files.editable)
  internal val editable get() = canMove || files is Bucket || (files is Cloud && files.editable)
  internal val shareable get() = protocol in setOf("https", "smb", "sftp", "nfs") &&
    root.none { it.startsWith('.') || reserved(it) }
  internal val canMove get() = protocol in setOf("https", "sftp", "smb")
  internal val streams get() = files != null || protocol == "https" || protocol == "ftps" || protocol == "ftp"

  internal fun edit(path: List<String>, item: RemoteEntry, target: List<String>?) {
    require(streams && !item.directory && item.revision != null && valid(item.name) && path.all(::valid))
    require(if (target == null) item.canDelete else item.canMove)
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

  internal fun stream(path: List<String>, offset: Long, revision: String? = null): RemoteRead {
    require(streams && path.isNotEmpty() && path.all(::valid) && offset >= 0)
    val read = RemoteRead()
    try {
      if (files is Nfs) {
        files.stream(root + path, offset, read, revision)
      } else if (files != null) {
        files.stream(root + path, offset, read)
      } else if (protocol == "ftp" || protocol == "ftps") {
        ftp(path.dropLast(1), read) {
          val entry = entries().single { it.name == path.last() && !it.directory }
          read.size = entry.size
          if (offset > 0) setRestartOffset(offset)
          val stream = retrieveFileStream(entry.name) ?: throw RemoteError(replyCode)
          val client = this
          read.input = read.keep(object : java.io.FilterInputStream(stream) {
            private var complete = false
            private fun checked(n: Int): Int {
              if (n < 0 && !complete) {
                complete = true
                super.close()
                client.verify(client.completePendingCommand())
              }
              return n
            }
            override fun read(): Int = if (complete) -1 else checked(super.read())
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
              if (complete) -1 else checked(super.read(bytes, offset, length))
          })
        }
      } else {
        val request = dav(path).header("Accept-Encoding", "identity")
        if (revision != null) request.header("If-Match", revision)
        if (offset > 0) request.header("Range", "bytes=$offset-")
        read.accept(http.newCall(request.build()).execute(), offset)
      }
      return read
    } catch (failure: Throwable) {
      read.close()
      throw failure
    }
  }

  internal suspend fun replace(context: android.content.Context, path: List<String>, item: RemoteEntry,
    previous: ByteArray, updated: ByteArray) {
    require(item.revision != null && !item.directory && valid(item.name) && path.all(::valid))
    val target = path + item.name
    check(list(path).single { it.name == item.name } == item && contents(target, previous.size).contentEquals(previous))
    if (updated.contentEquals(previous)) return
    when {
      files is Cloud -> files.put(target, updated.inputStream(), updated.size.toLong(), item.revision)
      files is Bucket -> files.put(root + target, updated.inputStream(), updated.size.toLong(), item.revision)
      protocol == "https" -> {
        val request = dav(target).header("If-Match", item.revision).put(updated.toRequestBody()).build()
        http.newCall(request).execute().use { if (!it.isSuccessful) throw RemoteError(it.code) }
      }
      files is Sftp || files is Smb -> {
        RemoteTrash(context, Location.Server(this, path, true)).replace(item, previous, updated)
        return
      }
      else -> throw RemoteError(403)
    }
    check(contents(target, updated.size).contentEquals(updated))
  }

  internal fun contents(path: List<String>, expected: Int): ByteArray = stream(path, 0).use { read ->
    require(read.size == -1L || read.size == expected.toLong())
    require(read.end == -1L || read.end == expected.toLong())
    val bytes = ByteArray(expected)
    java.io.DataInputStream(read.input).readFully(bytes)
    check(read.input.read() < 0)
    bytes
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

  fun upload(path: List<String>, input: InputStream, size: Long = -1L) =
    upload(path, input, size, 0L)

  internal fun upload(path: List<String>, input: InputStream, size: Long, modified: Long,
    context: android.content.Context? = null, proof: UploadProof? = null,
  ) {
    require(path.isNotEmpty() && path.all(::valid))
    val checked = Upload(input, size)
    send(path, checked, size, modified, context, proof)
    check(size < 0 || checked.sent == size)
  }

  private fun send(path: List<String>, input: Upload, size: Long, modified: Long,
    context: android.content.Context?, proof: UploadProof?,
  ) {
    if (files is Bucket) return files.put(root + path, input, size)
    if (files is Cloud) return files.put(path, input, size, context = context, proof = proof, modified = modified)
    if (files is Sftp) return files.put(root + path, input, modified)
    if (files is Smb) return files.put(root + path, input, modified)
    files?.let { return it.upload(root + path, input) }
    if (protocol == "https") {
      val body = object : RequestBody() {
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun isOneShot() = true
        override fun contentLength() = size
        override fun writeTo(sink: BufferedSink) {
          input.copyTo(sink.outputStream())
        }
      }
      val request = dav(path).header("If-None-Match", "*").apply {
        if (modified >= 1000) header("X-OC-MTime", (modified / 1000).toString())
      }.put(body).build()
      http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw RemoteError(response.code)
      }
    } else {
      ftp(path.dropLast(1)) {
        val name = path.last()
        val temp = "FenoX-${java.util.UUID.randomUUID()}.part"
        if (entries(true).any { it.name.equals(name, true) || it.name.equals(temp, true) }) throw RemoteError(553)
        try {
          verify(storeFile(temp, input))
          check(size < 0 || input.sent == size)
          if (modified > 0) {
            val value = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss", java.util.Locale.ROOT)
              .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochMilli(modified))
            setModificationTime(temp, value)
          }
          synchronized(publication) {
            val staged = entries(true)
            check(staged.single { it.name == temp && !it.directory }.size == input.sent)
            if (staged.any { it.name.equals(name, true) }) throw RemoteError(553)
            verify(rename(temp, name))
          }
        } catch (error: Exception) {
          throw PendingUpload(temp, error)
        }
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

  private fun <T> ftp(path: List<String>, read: RemoteRead? = null, block: FTPClient.() -> T): T {
    val client = if (protocol == "ftps") SecureFtp(endpoint.host) else FTPClient()
    read?.keep(AutoCloseable { client.disconnect() })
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
      if (read == null) client.disconnect()
    }
  }

  private fun FTPClient.verify(success: Boolean) {
    if (!success) throw RemoteError(replyCode)
  }

  private fun FTPClient.entries(all: Boolean = false): List<RemoteEntry> {
    var files = mlistDir()
    if (!FTPReply.isPositiveCompletion(replyCode)) files = listFiles()
    verify(FTPReply.isPositiveCompletion(replyCode))
    return files.filter { valid(it.name) && (all || it.isFile || it.isDirectory) }.map {
      val modified = runCatching { it.timestampInstant.toEpochMilli() }.getOrDefault(0L)
      RemoteEntry(it.name, it.isDirectory, it.size, modified.takeIf { time -> time > 0 }?.toString(),
        canMove = false, modified = modified)
    }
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
    var modified = 0L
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
              modified = 0L
            }
            "href" -> if (parser.depth == 3) href = base.resolve(parser.nextText().trim())
            "collection" -> folder = true
            "getcontentlength" -> size = parser.nextText().trim().toLongOrNull() ?: -1L
            "getlastmodified" -> modified = remoteTime(parser.nextText().trim())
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
          if (valid(name)) entries.add(RemoteEntry(name, folder, size, etag, modified = modified))
        }
      }
    }
  }

  companion object {
    internal val stage = Regex("FenoX-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}[.]part")
    private val publication = Any()
    private val http = OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .build()

    private val properties = """<propfind xmlns="DAV:"><prop><resourcetype/><getcontentlength/><getetag/><getlastmodified/></prop></propfind>"""
      .toRequestBody("application/xml; charset=utf-8".toMediaType())

    private fun valid(name: String): Boolean =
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
