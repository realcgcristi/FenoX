package com.local.filemanager.data

import android.util.Xml
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import org.xmlpull.v1.XmlPullParser

internal fun InputStream.outgoing(size: Long) = object : RequestBody() {
  override fun contentType() = "application/octet-stream".toMediaType()
  override fun contentLength() = size
  override fun isOneShot() = true
  override fun writeTo(sink: BufferedSink) {
    val sent = this@outgoing.copyTo(sink.outputStream(), 64 * 1024)
    if (size >= 0 && sent != size) throw IOException()
  }
}

private val rangeHeader = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)

internal fun RemoteRead.accept(response: Response, offset: Long) {
  keep(response)
  if (!response.header("Content-Encoding", "identity").equals("identity", true)) throw IOException()
  val length = response.body.contentLength()
  when {
    response.code == 200 && offset == 0L -> size = length
    response.code == 206 -> {
      val range = rangeHeader.matchEntire(response.header("Content-Range").orEmpty()) ?: throw IOException()
      val (from, to, total) = range.destructured
      size = total.toLong()
      val last = to.toLong()
      if (from.toLong() != offset || last !in offset until size) throw IOException()
      end = last + 1
      if (length >= 0 && length != end - offset) throw IOException()
    }
    else -> throw RemoteError(response.code)
  }
  input = response.body.byteStream()
}

internal class Bucket(
  endpoint: URI,
  private val region: String,
  private val access: String,
  private val key: String,
  private val client: OkHttpClient,
) : RemoteFiles {
  private val host = ("https://" + endpoint.rawAuthority).toHttpUrl()
  private val origin = host.toString().removePrefix("https://").removeSuffix("/")
  private val time = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

  init {
    require(access.matches(Regex("[a-zA-Z0-9._-]{1,256}")) && key.isNotEmpty())
    require(region.matches(Regex("[a-z0-9-]{1,80}")))
  }

  private fun escape(part: String) = URLEncoder.encode(part, "UTF-8")
    .replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

  private fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

  private fun sign(key: ByteArray, value: String): ByteArray = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(key, "HmacSHA256"))
    doFinal(value.toByteArray())
  }

  private fun request(
    path: List<String>, query: Map<String, String> = emptyMap(), body: RequestBody? = null,
    offset: Long = 0, expected: String? = null, delete: Boolean = false,
  ): Response {
    val stamp = time.format(Instant.now())
    val date = stamp.take(8)
    val scope = "$date/$region/s3/aws4_request"
    val parameters = query.toSortedMap().entries.joinToString("&") { escape(it.key) + "=" + escape(it.value) }
    val url = host.newBuilder().encodedPath(path.joinToString("/", "/", transform = ::escape))
      .encodedQuery(parameters.ifEmpty { null }).build()
    val headers = sortedMapOf("host" to origin, "x-amz-content-sha256" to "UNSIGNED-PAYLOAD", "x-amz-date" to stamp)
    if (body != null || delete) {
      if (expected == null) headers["if-none-match"] = "*" else headers["if-match"] = expected
    }
    if (offset > 0) headers["range"] = "bytes=$offset-"
    val method = if (delete) "DELETE" else if (body == null) "GET" else "PUT"
    val names = headers.keys.joinToString(";")
    val lines = headers.entries.joinToString("\n") { it.key + ":" + it.value }
    val canonical = "$method\n${url.encodedPath}\n$parameters\n$lines\n\n$names\nUNSIGNED-PAYLOAD"
    val hash = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()).hex()
    val key = listOf(date, region, "s3", "aws4_request").fold(("AWS4" + this.key).toByteArray(), ::sign)
    val signature = sign(key, "AWS4-HMAC-SHA256\n$stamp\n$scope\n$hash").hex()
    val request = Request.Builder().url(url).method(method, body).header("Accept-Encoding", "identity")
    for ((name, value) in headers) request.header(name, value)
    request.header("Authorization", "AWS4-HMAC-SHA256 Credential=$access/$scope, SignedHeaders=$names, Signature=$signature")
    return client.newCall(request.build()).execute()
  }

  override fun list(path: List<String>): List<RemoteEntry> {
    val prefix = path.drop(1).joinToString("/").let { if (it.isEmpty()) "" else "$it/" }
    val query = mutableMapOf("list-type" to "2", "delimiter" to "/", "prefix" to prefix)
    val entries = mutableListOf<RemoteEntry>()
    val seen = hashSetOf<String>()
    do {
      var cursor = ""
      var more = false
      request(listOf(path.first()), query).use { response ->
        if (!response.isSuccessful) throw RemoteError(response.code)
        val xml = Xml.newPullParser()
        xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        xml.setInput(response.body.byteStream(), null)
        var name = ""
        var size = -1L
        var tag: String? = null
        var modified = 0L
        var listing = false
        while (true) {
          when (xml.nextToken()) {
            XmlPullParser.END_DOCUMENT -> break
            XmlPullParser.DOCDECL -> throw IOException()
            XmlPullParser.START_TAG -> when (xml.name) {
              "ListBucketResult" -> listing = true
              "Contents", "CommonPrefixes" -> { name = ""; size = -1; tag = null; modified = 0L }
              "Key", "Prefix" -> if (xml.depth == 3) name = xml.nextText()
              "Size" -> size = xml.nextText().toLong()
              "LastModified" -> modified = remoteTime(xml.nextText())
              "ETag" -> tag = xml.nextText().takeIf { it.matches(Regex("\"[a-zA-Z0-9_-]+\"")) }
              "IsTruncated" -> more = xml.nextText().toBooleanStrict()
              "NextContinuationToken" -> cursor = xml.nextText()
            }
            XmlPullParser.END_TAG -> if (xml.name == "Contents" || xml.name == "CommonPrefixes") {
              val directory = xml.name == "CommonPrefixes"
              if (!name.startsWith(prefix) || name == prefix) continue
              val child = name.removePrefix(prefix)
              entries.add(RemoteEntry(if (directory) child.removeSuffix("/") else child, directory, size, tag, false, true, modified))
              require(entries.size <= 100_000)
            }
          }
        }
        check(listing)
      }
      if (!more) break
      check(cursor.isNotEmpty() && seen.add(cursor) && seen.size <= 1000)
      query["continuation-token"] = cursor
    } while (true)
    return entries
  }

  override fun stream(path: List<String>, offset: Long, read: RemoteRead) =
    read.accept(request(path, offset = offset), offset)

  override fun download(path: List<String>, output: OutputStream) {
    RemoteRead().use {
      stream(path, 0, it)
      it.input.copyTo(output)
    }
  }

  fun put(path: List<String>, input: InputStream, size: Long, expected: String? = null) {
    request(path, body = input.outgoing(size), expected = expected).use {
      if (!it.isSuccessful) throw RemoteError(it.code)
    }
  }

  override fun upload(path: List<String>, input: InputStream) = put(path, input, -1)

  override fun mkdir(path: List<String>) = put(path + "", byteArrayOf().inputStream(), 0)
  override fun edit(path: List<String>, item: RemoteEntry, target: List<String>?) {
    require(target == null && !item.directory && item.revision != null)
    request(path, expected = item.revision, delete = true).use { if (!it.isSuccessful) throw RemoteError(it.code) }
  }
}
