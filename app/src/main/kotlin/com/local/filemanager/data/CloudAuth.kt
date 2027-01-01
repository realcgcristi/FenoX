package com.local.filemanager.data

import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal class CloudAuth(
  private val service: String, private val app: String, val changes: Boolean,
  private val http: OkHttpClient = transport,
) {
  companion object {
    private const val microsoft = "https://login.microsoftonline.com/common/oauth2/v2.0/"
    private const val dropbox = "https://www.dropbox.com/oauth2/authorize"
    private const val token = "https://api.dropboxapi.com/oauth2/token"
    private val transport = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
      .retryOnConnectionFailure(false).build()

    fun valid(service: String, app: String) = when (service) {
      "onedrive" -> app.matches(Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
      "dropbox" -> app.matches(Regex("[a-zA-Z0-9_-]{6,128}"))
      else -> false
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)
  }

  init {
    require(valid(service, app) && !http.followRedirects)
  }

  private val scopes = if (service == "onedrive") {
    if (changes) "Files.ReadWrite" else "Files.Read"
  } else "files.metadata.read files.content.read" + if (changes) " files.content.write" else ""

  private var secret: String? = null
  private var deadline = 0L
  private var interval = 0L
  var user: String? = null
    private set
  var account: String? = null
    private set

  private fun post(endpoint: String, form: FormBody.Builder): JSONObject {
    val request = Request.Builder().url(endpoint).post(form.add("client_id", app).build()).build()
    http.newCall(request).execute().use { response ->
      if (response.code != 400 && !response.isSuccessful) throw RemoteError(response.code)
      val result = try {
        JSONObject(response.peekBody(128 * 1024L).string())
      } catch (_: org.json.JSONException) {
        throw RemoteError(401)
      }
      if (!response.isSuccessful && !result.has("error")) throw RemoteError(401)
      return result
    }
  }

  fun start(): String {
    check(secret == null)
    account = null
    if (service == "dropbox") {
      val verifier = encode(ByteArray(64).also { SecureRandom().nextBytes(it) })
      val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
      secret = verifier
      return dropbox.toHttpUrl().newBuilder()
        .addQueryParameter("client_id", app)
        .addQueryParameter("response_type", "code")
        .addQueryParameter("token_access_type", "online")
        .addQueryParameter("scope", scopes)
        .addQueryParameter("code_challenge", challenge)
        .addQueryParameter("code_challenge_method", "S256")
        .build().toString()
    }
    val reply = post(microsoft + "devicecode", FormBody.Builder().add("scope", "https://graph.microsoft.com/$scopes"))
    val url = reply.getString("verification_uri").toHttpUrl()
    require(url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
      url.host in setOf("microsoft.com", "www.microsoft.com", "login.microsoftonline.com"))
    val code = reply.getString("user_code")
    require(code.matches(Regex("[A-Za-z0-9-]{4,32}")))
    user = code
    secret = reply.getString("device_code")
    interval = reply.optLong("interval", 5).coerceIn(5, 120) * 1000
    deadline = SystemClock.elapsedRealtime() + reply.getLong("expires_in").coerceIn(1, 1800) * 1000
    return url.toString()
  }

  suspend fun finish(code: String = ""): String {
    val proof = checkNotNull(secret)
    try {
      if (service == "dropbox") {
        require(code.isNotBlank() && code.length <= 2048)
        return access(post(token, FormBody.Builder().add("grant_type", "authorization_code")
          .add("code", code).add("code_verifier", proof)))
      }
      while (true) {
        delay(interval)
        if (SystemClock.elapsedRealtime() >= deadline) throw RemoteError(401)
        currentCoroutineContext().ensureActive()
        val result = post(microsoft + "token", FormBody.Builder()
          .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code").add("device_code", proof))
        when (result.optString("error")) {
          "authorization_pending" -> continue
          "slow_down" -> interval += 5000
          "" -> return access(result)
          else -> throw RemoteError(401)
        }
      }
    } finally {
      secret = null
      user = null
    }
  }

  private fun access(reply: JSONObject): String {
    if (!reply.optString("token_type").equals("bearer", ignoreCase = true)) throw RemoteError(401)
    val granted = reply.optString("scope")
    if (granted.isNotBlank()) {
      val received = granted.split(' ').map { it.substringAfterLast('/').lowercase() }.toSet()
      require(scopes.lowercase().split(' ').all { it in received })
      require(changes || received.none { "write" in it })
    }
    return reply.getString("access_token").also {
      require(it.length in 1..16384 && it.all { c -> c in '!'..'~' })
      if (service == "dropbox") {
        val id = reply.opt("account_id") as? String
        if (!id.isNullOrBlank() && id != "null") account = "$app:$id"
      }
    }
  }
}
