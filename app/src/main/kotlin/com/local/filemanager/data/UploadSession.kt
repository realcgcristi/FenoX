package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.transfer.RemoteCopies
import com.local.filemanager.transfer.serial
import java.io.DataInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal class UploadProof(
  val digest: String, private val blocks: List<ByteArray>? = null,
  val ready: () -> Unit = {}, val progress: (Long) -> Unit = {},
) {
  fun verify(index: Int, bytes: ByteArray, count: Int) {
    if (blocks == null) return
    val part = MessageDigest.getInstance("SHA-256")
    part.update(bytes, 0, count)
    check(part.digest().contentEquals(blocks[index]))
  }

  companion object {
    const val block = 5 * 1024 * 1024

    fun capture(input: InputStream, size: Long, ready: () -> Unit, progress: (Long) -> Unit): UploadProof {
      val source = DataInputStream(input)
      val sum = MessageDigest.getInstance("SHA-256")
      val part = MessageDigest.getInstance("SHA-256")
      val buffer = ByteArray(block)
      val list = mutableListOf<ByteArray>()
      var left = size
      while (left > 0) {
        ready()
        val count = minOf(left, block.toLong()).toInt()
        source.readFully(buffer, 0, count)
        sum.update(buffer, 0, count)
        part.update(buffer, 0, count)
        list.add(part.digest())
        left -= count
      }
      check(input.read() < 0)
      return UploadProof(sum.digest().serial(), list, ready, progress)
    }
  }
}

internal class UploadSession(
  context: Context?, private val client: OkHttpClient, private val google: Boolean,
  private val size: Long, private val proof: UploadProof?, key: String,
) {
  private val store = context?.takeIf { proof != null && SettingsStore.get(it).recording }
    ?.getSharedPreferences("cloud_sessions", Context.MODE_PRIVATE)
  private val scope = MessageDigest.getInstance("SHA-256").digest(
    JSONArray().put("fenox.upload.v1").put(key).put(size).put(proof?.digest).toString().toByteArray())
  private val id = scope.serial()

  private companion object {
    val active = ConcurrentHashMap.newKeySet<String>()
    val binary = "application/octet-stream".toMediaType()
  }

  private fun remember(url: HttpUrl, file: String?) {
    val prefs = store ?: return
    val state = JSONObject().put("url", url.toString()).put("file", file).put("at", System.currentTimeMillis())
    val value = Offline.protect(scope, state.toString().toByteArray())
    check(prefs.edit().putString(id, value).commit())
  }

  private fun parse(uri: String): HttpUrl = uri.toHttpUrl().also {
    require(it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null)
    if (google) require(it.host == "www.googleapis.com" || it.host.endsWith(".googleapis.com"))
  }

  private fun position(url: HttpUrl, bytes: ByteArray? = null, start: Long = 0, offset: Int = 0, count: Int = 0): Long {
    proof?.ready?.invoke()
    val request = Request.Builder().url(url)
    if (bytes != null) {
      request.header("Content-Range", "bytes $start-${start + count - 1}/$size")
        .put(bytes.toRequestBody(binary, offset, count))
    } else if (google) {
      request.header("Content-Range", "bytes */$size").put(byteArrayOf().toRequestBody())
    }
    client.newCall(request.build()).execute().use { reply ->
      if (google) {
        if (reply.code == 308) {
          val range = reply.header("Range") ?: return 0
          require(range.startsWith("bytes=0-"))
          return Math.addExact(range.substringAfter('-').toLong(), 1L).also { check(it in 1 until size) }
        }
        if (reply.code == 200 || reply.code == 201) return size
      } else {
        if ((bytes == null && reply.code == 200) || (bytes != null && reply.code == 202)) {
          val ranges = JSONObject(reply.peekBody(128L * 1024).string()).getJSONArray("nextExpectedRanges")
          return (0 until ranges.length()).minOf { ranges.getString(it).substringBefore('-').toLong() }
            .also { check(it in 0 until size) }
        }
        if (reply.code == 200 || reply.code == 201) return size
      }
      throw RemoteError(reply.code)
    }
  }

  private fun confirmed(url: HttpUrl): Long {
    var attempts = 0
    while (true) {
      try { return position(url) }
      catch (error: Exception) { RemoteCopies.retry(error, attempts++, proof?.ready ?: {}) }
    }
  }

  fun send(input: InputStream, create: (String?) -> Pair<String, String?>) {
    check(active.add(id))
    try {
      val old = store?.getString(id, null)
      val prior = old?.let { runCatching { JSONObject(Offline.unseal(scope, it).toString(Charsets.UTF_8)) }.getOrNull() }
      val saved = prior?.let { parse(it.getString("url")) }
      var accepted = 0L
      val url = if (saved != null && try {
          accepted = confirmed(saved)
          true
        } catch (e: RemoteError) {
          if (e.status !in listOf(404, 410)) throw e
          false
        }) saved else {
        val (uri, driveId) = create(prior?.optString("file")?.takeIf { it.isNotBlank() })
        parse(uri).also { remember(it, driveId) }
      }
      proof?.progress?.invoke(accepted)
      val data = DataInputStream(input)
      val buffer = ByteArray(UploadProof.block)
      var current = 0L
      var index = 0
      while (current < size) {
        proof?.ready?.invoke()
        val count = minOf(size - current, buffer.size.toLong()).toInt()
        data.readFully(buffer, 0, count)
        proof?.verify(index++, buffer, count)
        val end = current + count
        var attempts = 0
        while (accepted < end) {
          check(accepted >= current)
          val skip = (accepted - current).toInt()
          val next = try {
            position(url, buffer, accepted, skip, count - skip)
          } catch (error: Exception) {
            if (error !is RemoteError || error.status != 416)
              RemoteCopies.retry(error, attempts++, proof?.ready ?: {})
            else if (++attempts > 3) throw error
            confirmed(url)
          }
          check(next in (accepted + 1)..end || next == accepted && ++attempts < 4)
          accepted = next
          proof?.progress?.invoke(accepted)
        }
        current = end
      }
      check(accepted == size && data.read() == -1)
      store?.edit()?.remove(id)?.apply()
    } finally { active.remove(id) }
  }
}
