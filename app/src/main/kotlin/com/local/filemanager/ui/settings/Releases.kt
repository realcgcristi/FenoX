package com.local.filemanager.ui.settings

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.pm.PackageInfoCompat
import com.local.filemanager.R
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private val client = OkHttpClient.Builder()
  .followRedirects(false)
  .followSslRedirects(false)
  .callTimeout(15, TimeUnit.SECONDS)
  .build()

internal const val releases = "https://github.com/realcgcristi/FenoX/releases"
private const val endpoint = "https://api.github.com/repos/realcgcristi/FenoX/releases"
private val numeric = Regex("""[vV]?[0-9]+(\.[0-9]+)*""")

private class Version(val name: String) : Comparable<Version> {
  init {
    require(numeric.matches(name))
  }

  private val parts = name.trimStart('v', 'V').split('.').map { it.toLong() }

  override fun compareTo(other: Version): Int {
    for (i in 0 until maxOf(parts.size, other.parts.size)) {
      val order = (parts.getOrNull(i) ?: 0L).compareTo(other.parts.getOrNull(i) ?: 0L)
      if (order != 0) return order
    }
    return 0
  }
}

internal data class Status(
  @param:StringRes val message: Int,
  val version: String? = null,
  val retry: Boolean = false,
  val release: Release? = null,
  val progress: Int? = null,
  val ready: Boolean = false,
)

internal suspend fun check(installed: String): Status = withContext(Dispatchers.IO) {
  val current = Version(installed)
  var latest: Version? = null
  var asset: Release? = null
  var unrecognized = false
  var page = 1
  do {
    ensureActive()
    val request = Request.Builder()
      .url("$endpoint?per_page=100&page=$page")
      .header("Accept", "application/vnd.github+json")
      .header("X-GitHub-Api-Version", "2026-03-10")
      .build()
    val count = client.newCall(request).execute().use { response ->
      if (response.code != 200) {
        val limited = response.code == 429 || response.code == 403 && (
          response.header("X-RateLimit-Remaining") == "0" || response.header("Retry-After") != null ||
            response.peekBody(2048L).string().contains("rate limit", ignoreCase = true)
        )
        return@withContext when {
          limited -> Status(R.string.updates_limited)
          response.code == 404 -> Status(R.string.updates_missing)
          else -> Status(R.string.updates_service, retry = true)
        }
      }
      val parser = JSONTokener(response.body.string())
      val items = parser.nextValue() as JSONArray
      require(parser.nextClean() == '\u0000')
      require(items.length() <= 100)
      for (i in 0 until items.length()) {
        val item = items.getJSONObject(i)
        val draft = item.get("draft") as Boolean
        val preview = item.get("prerelease") as Boolean
        if (draft || preview) continue
        val tag = item.getString("tag_name")
        if (!numeric.matches(tag)) {
          unrecognized = true
          continue
        }
        val release = Version(tag)
        val best = latest
        if (best == null || release > best) {
          latest = release
          asset = artifact(item, tag)
        }
      }
      items.length()
    }
    page++
  } while (count == 100)
  val stable = latest
  when {
    stable != null && stable > current -> if (asset != null) {
      Status(R.string.updates_new, stable.name, release = asset)
    } else Status(R.string.update_verify, retry = true)
    unrecognized -> Status(R.string.updates_invalid)
    stable == null -> Status(R.string.updates_empty)
    else -> Status(R.string.updates_current, installed)
  }
}

internal data class Release(val tag: String, val size: Long, val hash: String) {
  init {
    require(numeric.matches(tag) && size in 1..200L * 1024 * 1024)
    require(hash.matches(Regex("[0-9a-f]{64}")))
  }

  val version = tag.trimStart('v', 'V')
  val name = "FenoX-$version.apk"
  val url = "$releases/download/$tag/$name"

  fun newer(installed: String) = Version(tag) > Version(installed)
  fun file(context: Context) = File(context.cacheDir, "updates/$hash.apk")
  fun encode() = JSONObject().put("tag", tag).put("size", size).put("hash", hash).toString()

  companion object {
    fun decode(encoded: String) = JSONObject(encoded).run {
      Release(getString("tag"), getLong("size"), getString("hash"))
    }
  }
}

private fun artifact(item: JSONObject, tag: String): Release? {
  val assets = item.optJSONArray("assets") ?: return null
  for (i in 0 until assets.length()) {
    val asset = assets.getJSONObject(i)
    val digest = asset.optString("digest")
    if (!digest.startsWith("sha256:") || asset.optString("state") != "uploaded") continue
    val apk = runCatching { Release(tag, asset.getLong("size"), digest.removePrefix("sha256:")) }.getOrNull() ?: continue
    if (asset.optString("name") == apk.name && asset.optString("browser_download_url") == apk.url) return apk
  }
  return null
}

private val downloads = client.newBuilder()
  .callTimeout(5, TimeUnit.MINUTES)
  .followRedirects(true)
  .addNetworkInterceptor { chain ->
    val url = chain.request().url
    if (!url.isHttps || url.port != 443 || url.host !in setOf(
        "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
      )) throw IOException()
    chain.proceed(chain.request())
  }
  .build()

internal suspend fun Release.fetch(context: Context, progress: (Long) -> Unit) {
  val target = file(context)
  val dir = requireNotNull(target.parentFile)
  if (!dir.mkdirs() && !dir.isDirectory) throw IOException()
  val temp = File.createTempFile("update", ".part", dir)
  try {
    val reused = try {
      reconstruct(File(context.applicationInfo.sourceDir), temp, size, progress) { start, end ->
        val request = Request.Builder().url(url)
          .header("Accept-Encoding", "identity").header("Range", "bytes=$start-${end - 1}").build()
        downloads.newCall(request).execute().use { response ->
          require(response.code == 206 && response.header("Content-Range") == "bytes $start-${end - 1}/$size")
          val bytes = ByteArray(end - start)
          val input = java.io.DataInputStream(response.body.byteStream())
          input.readFully(bytes)
          require(input.read() == -1)
          bytes
        }
      }.also { if (it) verify(context, temp) }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      currentCoroutineContext().ensureActive()
      if (temp.length() != 0L) progress(0)
      false
    }
    if (!reused) downloads.newCall(Request.Builder().url(url).build()).execute().use { response ->
      if (response.code != 200) throw IOException()
      val length = response.body.contentLength()
      require(length < 0 || length == size)
      val input = response.body.byteStream()
      temp.outputStream().use { out ->
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        while (true) {
          currentCoroutineContext().ensureActive()
          val n = input.read(buffer)
          if (n == -1) break
          total += n
          require(total <= size)
          out.write(buffer, 0, n)
          progress(total)
        }
      }
    }
    if (!reused) verify(context, temp)
    currentCoroutineContext().ensureActive()
    if (!temp.renameTo(target)) throw IOException()
  } finally {
    temp.delete()
  }
}

@Suppress("DEPRECATION")
internal suspend fun Release.verify(context: Context, apk: File = file(context)) {
  require(apk.length() == size)
  val digest = MessageDigest.getInstance("SHA-256")
  apk.inputStream().use { input ->
    val buffer = ByteArray(64 * 1024)
    while (true) {
      currentCoroutineContext().ensureActive()
      val n = input.read(buffer)
      if (n == -1) break
      digest.update(buffer, 0, n)
    }
  }
  require(digest.digest().toHexString() == hash)
  val manager = context.packageManager
  val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
  val installed = manager.getPackageInfo(context.packageName, flags)
  val candidate = requireNotNull(manager.getPackageArchiveInfo(apk.path, flags))
  require(candidate.packageName == installed.packageName && candidate.versionName == version)
  require(PackageInfoCompat.getLongVersionCode(candidate) > PackageInfoCompat.getLongVersionCode(installed))
  fun PackageInfo.signers() =
    (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures).orEmpty().toSet()
  val trusted = installed.signers()
  require(trusted.isNotEmpty() && candidate.signers() == trusted)
}
