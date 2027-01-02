package com.local.filemanager.data

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.json.JSONObject

internal class LocalSender private constructor(private val base: HttpUrl, private val identity: Identity) {
  class Peer(val name: String, val address: String, val pin: String)
  private val trust = Pin()
  private val client = OkHttpClient.Builder()
    .sslSocketFactory(SSLContext.getInstance("TLS").apply {
      init(identity.keys.keyManagers, arrayOf(trust), null)
    }.socketFactory, trust)
    .hostnameVerifier { host, session ->
      host == base.host && session.peerCertificates.firstOrNull()?.let { sha(it.encoded) } == trust.pin.get()
    }
    .proxy(Proxy.NO_PROXY)
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(3, TimeUnit.MINUTES)
    .writeTimeout(1, TimeUnit.MINUTES)
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .build()

  private class Pin : X509TrustManager {
    val pin = AtomicReference<String>()
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException()
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
      val leaf = chain.firstOrNull() ?: throw CertificateException()
      leaf.checkValidity()
      val hash = sha(leaf.encoded)
      // Only registration can learn a new pin. No file names leave before confirmation.
      pin.compareAndSet(null, hash)
      if (pin.get() != hash) throw CertificateException()
    }
  }

  private class Identity {
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    val info: JSONObject
    init {
      val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
      val now = System.currentTimeMillis()
      val name = X500Name("CN=FenoX")
      val builder = JcaX509v3CertificateBuilder(name, BigInteger(128, SecureRandom()), Date(now - 86400000),
        Date(now + 7 * 86400000L), name, pair.public)
      val cert = builder.build(JcaContentSignerBuilder("SHA256withECDSA").build(pair.private)).encoded
      val leaf = CertificateFactory.getInstance("X.509").generateCertificate(cert.inputStream())
      val password = CharArray(0)
      keys.init(KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null)
        setKeyEntry("localsend", pair.private, password, arrayOf(leaf))
      }, password)
      info = JSONObject().put("alias", "FenoX").put("version", "2.0").put("deviceType", "mobile")
        .put("deviceModel", "Android").put("fingerprint", sha(cert)).put("port", PORT)
        .put("protocol", "https").put("download", false)
    }
  }

  lateinit var peer: Peer
    private set

  private fun post(path: String, payload: RequestBody, vararg params: Pair<String, String>): JSONObject {
    val url = base.newBuilder().addPathSegment(path)
    for ((key, value) in params) if (value.isNotEmpty()) url.addQueryParameter(key, value)
    val request = Request.Builder().url(url.build()).post(payload).build()
    val call = client.newCall(request)
    if (path == "register" || path == "cancel") call.timeout().timeout(12, TimeUnit.SECONDS)
    val response = call.execute()
    try {
      return response.use {
        if (!it.isSuccessful) throw RemoteError(it.code)
        if (it.code == 204 || path == "upload" || path == "cancel") JSONObject()
        else {
          val source = it.body.source()
          if (source.request(4 * 1024 * 1024L + 1)) throw RemoteError(400)
          JSONObject(source.readUtf8())
        }
      }
    } finally {
      if (response.protocol == okhttp3.Protocol.HTTP_1_0 && !response.header("Connection").equals("keep-alive", true))
        client.connectionPool.evictAll()
    }
  }

  fun stop() {
    client.dispatcher.cancelAll()
    client.connectionPool.evictAll()
  }

  suspend fun send(
    files: List<ArchiveSource>, pin: String, checkAccess: () -> Unit, progress: (String, Long, Long) -> Unit,
  ): List<String> {
    val job = currentCoroutineContext()
    val known = JSONObject()
    val sent = mutableListOf<String>()
    for ((index, item) in files.withIndex()) {
      job.ensureActive()
      val id = index.toString()
      check(!item.folder && item.name.length <= 4096 && '\\' !in item.name && !item.name.any(Char::isISOControl))
      item.unchanged()
      known.put(id, JSONObject().put("id", id).put("fileName", item.name).put("size", item.size)
        .put("fileType", FileSharing.mimeTypeFor(item.file))
        .put("metadata", JSONObject().put("modified", Instant.ofEpochMilli(item.file.lastModified()).toString())))
    }
    val request = JSONObject().put("info", identity.info).put("files", known)
    job.ensureActive()
    checkAccess()
    val plan = post("prepare-upload", request.body(), "pin" to pin)
    if (!plan.has("sessionId")) return emptyList()
    val session = "sessionId" to plan.getString("sessionId").also { check(it.isNotBlank()) }
    try {
      val allowed = plan.getJSONObject("files")
      val selected = files.indices.filter { allowed.has(it.toString()) }
      check(selected.size == allowed.length())
      val total = selected.sumOf { files[it].size }
      val buffer = ByteArray(128 * 1024)
      var done = 0L
      for (index in selected) {
        job.ensureActive()
        val item = files[index]
        val id = index.toString()
        val token = allowed.getString(id).also { check(it.isNotBlank()) }
        progress(item.name, done, total)
        post("upload", object : RequestBody() {
          override fun contentType() = "application/octet-stream".toMediaType()
          override fun contentLength() = item.size
          override fun isOneShot() = true
          override fun writeTo(sink: BufferedSink) {
            var next = 0L
            item.read(buffer, { job.ensureActive(); checkAccess() }) { n ->
              sink.write(buffer, 0, n)
              done += n
              val now = SystemClock.elapsedRealtime()
              if (now >= next || done == total) {
                progress(item.name, done, total)
                next = now + 140
              }
            }
          }
        }, session, "fileId" to id, "token" to token)
        sent += item.name
      }
      return sent
    } catch (failure: Exception) {
      runCatching { post("cancel", ByteArray(0).toRequestBody(), session) }
      throw failure
    }
  }

  companion object {
    private const val PORT = 53317
    private fun JSONObject.body() = toString().toRequestBody("application/json".toMediaType())

    private fun sha(bytes: ByteArray) =
      MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun InetAddress.local() = isSiteLocalAddress || isLinkLocalAddress ||
      (address.size == 16 && (address[0].toInt() and 254) == 252)

    private fun JSONObject.alias() = getString("alias").take(64)
      .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.trim()
      .also { require(it.isNotEmpty() && getString("version").startsWith("2.")) }

    fun connect(address: String, expected: String? = null): LocalSender {
      val endpoint = URI("https://" + address.trim().removePrefix("https://"))
      require(endpoint.host != null && endpoint.rawUserInfo == null && endpoint.rawPath.orEmpty() in setOf("", "/")
        && endpoint.rawQuery == null && endpoint.rawFragment == null)
      val ip = InetAddress.getAllByName(endpoint.host).first { it.local() }
      val url = HttpUrl.Builder().scheme("https").host(checkNotNull(ip.hostAddress))
        .port(if (endpoint.port == -1) PORT else endpoint.port).addPathSegments("api/localsend/v2").build()
      val sender = LocalSender(url, Identity())
      if (expected != null) sender.trust.pin.set(expected)
      try {
        val accepted = sender.post("register", sender.identity.info.body())
        val hash = checkNotNull(sender.trust.pin.get())
        sender.peer = Peer(accepted.alias(), url.toString().substringAfter("://").substringBefore('/'), hash)
        return sender
      } catch (failure: Exception) {
        sender.stop()
        throw failure
      }
    }

    @Suppress("DEPRECATION")
    suspend fun discover(context: Context, found: (Peer) -> Unit) {
      val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
      val lock = wifi?.createMulticastLock("fenox:localsend")
      lock?.acquire()
      try {
        MulticastSocket(PORT).use { socket ->
          val group = InetAddress.getByName("224.0.0.167")
          socket.joinGroup(group)
          socket.timeToLive = 1
          socket.soTimeout = 400
          val identity = Identity()
          val bytes = identity.info.put("announce", true).toString().toByteArray()
          socket.send(DatagramPacket(bytes, bytes.size, group, PORT))
          val until = SystemClock.elapsedRealtime() + 7000
          val buffer = ByteArray(4096)
          while (SystemClock.elapsedRealtime() < until) {
            currentCoroutineContext().ensureActive()
            val packet = DatagramPacket(buffer, buffer.size)
            try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
            if (!packet.address.local()) continue
            val peer = runCatching {
              val info = JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
              val hash = info.getString("fingerprint").lowercase()
              require(hash != identity.info.getString("fingerprint") && hash.matches(Regex("[a-f0-9]{64}")))
              val port = info.getInt("port")
              require(info.getString("protocol") == "https" && port in 1..65535)
              Peer(info.alias(), packet.address.hostAddress + ":" + port, hash)
            }.getOrNull()
            if (peer != null) found(peer)
          }
        }
      } finally {
        if (lock?.isHeld == true) lock.release()
      }
    }
  }
}
