package com.local.filemanager.ui.viewer

import android.os.SystemClock
import android.text.TextUtils
import android.util.Xml
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import kotlinx.coroutines.*
import okio.Buffer
import okio.buffer
import okio.source
import org.xmlpull.v1.XmlPullParser

private const val renderer = "urn:schemas-upnp-org:device:MediaRenderer:1"
private const val transport = "urn:schemas-upnp-org:service:AVTransport:"
private const val maximum = 196608L

private fun URI.checked(address: InetAddress): URI {
  require(scheme == "http" && host == address.hostAddress && userInfo == null && fragment == null)
  require(port == -1 || port in 1..65535)
  return this
}

private fun URI.exchange(ip: InetAddress, action: String? = null, body: String = ""): String {
  checked(ip)
  val path = rawPath.orEmpty().ifEmpty { "/" } + rawQuery?.let { "?" + it }.orEmpty()
  val payload = body.toByteArray()
  val request = buildString {
    append(if (action == null) "GET " else "POST ").append(path).append(" HTTP/1.1\r\n")
    append("Host: ").append(rawAuthority).append("\r\nConnection: close\r\n")
    if (action != null) {
      append("Content-Type: text/xml; charset=\"utf-8\"\r\n")
      append("SOAPACTION: \"").append(action).append("\"\r\n")
      append("Content-Length: ").append(payload.size).append("\r\n")
    }
    append("\r\n")
  }
  return Socket().use { socket ->
    socket.connect(InetSocketAddress(ip, if (port == -1) 80 else port), 2300)
    socket.soTimeout = 3800
    socket.getOutputStream().apply {
      write(request.toByteArray())
      if (payload.isNotEmpty()) write(payload)
      flush()
    }
    val response = socket.source().buffer()
    require(response.readUtf8LineStrict(512).split(' ')[1].toInt() in 200..299)
    val fields = response.fields()
    val size = fields["content-length"]?.toLong()
    val buffer = Buffer()
    when {
      fields["transfer-encoding"].equals("chunked", true) -> {
        while (true) {
          val next = response.readUtf8LineStrict(128).substringBefore(';').trim().toLong(16)
          if (next == 0L) break
          require(next in 1..(maximum - buffer.size))
          response.readFully(buffer, next)
          require(response.readUtf8LineStrict(8).isEmpty())
        }
      }
      size != null -> {
        require(size in 0..maximum)
        response.readFully(buffer, size)
      }
      else -> while (buffer.size < maximum && response.read(buffer, maximum - buffer.size) != -1L) Unit
    }
    buffer.readUtf8()
  }
}

private fun String.parse(tag: (String, String) -> Unit) {
  require(!contains("<!DOCTYPE", true))
  val parser = Xml.newPullParser()
  parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  parser.setInput(reader())
  var current = ""
  while (true) {
    when (parser.next()) {
      XmlPullParser.END_DOCUMENT -> return
      XmlPullParser.START_TAG -> {
        require(parser.depth <= 96)
        current = parser.name
        if (current == "service") tag(current, "")
      }
      XmlPullParser.TEXT -> if (current.isNotEmpty()) tag(current, parser.text.trim())
      XmlPullParser.END_TAG -> current = ""
    }
  }
}

internal data class Dlna(val name: String, val address: InetAddress, val url: URI, val service: String) {
  private fun send(action: String, body: String = ""): String {
    val xml = """<?xml version="1.0" encoding="utf-8"?>
      <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
      <s:Body><u:$action xmlns:u="$service"><InstanceID>0</InstanceID>$body</u:$action></s:Body></s:Envelope>"""
    return url.exchange(address, "$service#$action", xml)
  }

  fun start(source: LocalStream, title: String) {
    val kind = if (source.mime.startsWith("audio/")) "audioItem.musicTrack" else "videoItem"
    val xml = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
      <item id="1" parentID="0" restricted="1"><dc:title>""" + TextUtils.htmlEncode(title) +
      "</dc:title><upnp:class>object.item." + kind + "</upnp:class><res protocolInfo=\"http-get:*:" + source.mime +
      ":*\">" + source.url + "</res></item></DIDL-Lite>"
    send("SetAVTransportURI", "<CurrentURI>" + source.url + "</CurrentURI><CurrentURIMetaData>" +
      TextUtils.htmlEncode(xml) + "</CurrentURIMetaData>")
    play(true)
  }

  fun play(active: Boolean) {
    if (active) send("Play", "<Speed>1</Speed>") else send("Pause")
  }

  fun stop(own: String) {
    var same = false
    send("GetMediaInfo").parse { key, value -> if (key == "CurrentURI") same = value == own }
    if (same) send("Stop")
  }
}

private fun URI.describe(ip: InetAddress): Dlna {
  var name = ip.hostAddress.orEmpty()
  var api = ""
  var path = ""
  var base = this
  var result: Dlna? = null
  exchange(ip).parse { tag, value ->
    when (tag) {
      "friendlyName" -> name = value.take(96)
      "URLBase" -> if (value.isNotEmpty()) base = URI(value).checked(ip)
      "service" -> { api = ""; path = "" }
      "serviceType" -> api = value
      "controlURL" -> path = value
    }
    if (result == null && api.startsWith(transport) && api.removePrefix(transport) in setOf("1", "2", "3") && path.isNotEmpty()) {
      result = Dlna(name, ip, base.resolve(path).checked(ip), api)
    }
  }
  return checkNotNull(result)
}

internal suspend fun HomeNetwork.receivers(): List<Dlna> = withContext(Dispatchers.IO) {
  val addresses = mutableMapOf<InetAddress, URI>()
  DatagramSocket(InetSocketAddress(address, 0)).use { socket ->
    socket.soTimeout = 300
    val query = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
      "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + renderer + "\r\n\r\n").toByteArray()
    socket.send(DatagramPacket(query, query.size, InetAddress.getByName("239.255.255.250"), 1900))
    val end = SystemClock.elapsedRealtime() + 2600
    val data = ByteArray(4096)
    while (isActive && SystemClock.elapsedRealtime() < end && addresses.size < 12) {
      val packet = DatagramPacket(data, data.size)
      try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
      val sender = packet.address
      if (!contains(sender) || sender in addresses) continue
      val lines = String(data, 0, packet.length).lines()
      if (!lines.first().startsWith("HTTP/1.1 200")) continue
      fun field(key: String) = lines.firstOrNull { it.substringBefore(':').equals(key, true) }?.substringAfter(':')?.trim()
      if (field("ST") != renderer) continue
      val location = field("LOCATION") ?: continue
      runCatching { URI(location).checked(sender) }.onSuccess { addresses[sender] = it }
    }
  }
  addresses.map { (ip, location) -> async { runCatching { location.describe(ip) }.getOrNull() } }
    .awaitAll().filterNotNull()
}
