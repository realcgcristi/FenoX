package com.local.filemanager.data

import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal class Cloud(
  private val service: String, private val token: String, private val client: OkHttpClient,
) : RemoteFiles {
  private val ids = ConcurrentHashMap<List<String>, String>()
  private val bound = ConcurrentHashMap<List<String>, String>()
  private val identified = service in setOf("google", "box", "onedrive")
  private val host = when (service) {
    "google" -> "www.googleapis.com"
    "onedrive" -> "graph.microsoft.com"
    "dropbox" -> "api.dropboxapi.com"
    "box" -> "api.box.com"
    "pcloud" -> "api.pcloud.com"
    "pcloud-eu" -> "eapi.pcloud.com"
    "yandex" -> "cloud-api.yandex.net"
    else -> throw IllegalArgumentException()
  }
  val editable get() = service == "dropbox" || service == "box"

  init {
    require(token.isNotBlank() && token.length <= 16384 && token.all { it in '!'..'~' })
  }

  private fun url(path: String, server: String = host) = "https://$server/$path".toHttpUrl().newBuilder()
  private fun HttpUrl.Builder.query(key: String, value: String?) = apply { if (value != null) addQueryParameter(key, value) }

  private fun request(url: HttpUrl): Request.Builder {
    require(url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
      (url.host == host || service == "dropbox" && url.host == "content.dropboxapi.com" ||
        service == "box" && url.host == "upload.box.com"))
    val scheme = if (service == "yandex") "OAuth" else "Bearer"
    return Request.Builder().url(url).header("Authorization", "$scheme $token")
  }

  private fun json(request: Request.Builder): JSONObject = client.newCall(request.build()).execute().use { response ->
    if (!response.isSuccessful) throw RemoteError(response.code)
    val data = response.peekBody(16L * 1024 * 1024).string()
    val reply = if (data.isBlank()) JSONObject() else JSONObject(data)
    if (reply.optInt("result") != 0) throw RemoteError(403)
    reply
  }

  private fun JSONObject.body() = toString().toRequestBody("application/json".toMediaType())
  private fun List<String>.location() = if (isEmpty()) "" else joinToString("/", "/")
  private fun dropbox(path: String, data: JSONObject) = json(request(url("2/files/$path").build()).post(data.body()))
  private fun argument(data: JSONObject): String = buildString {
    for (c in data.toString()) if (c in ' '..'~') append(c) else append("\\u" + c.code.toString(16).padStart(4, '0'))
  }

  fun reference(path: List<String>): String {
    if (!identified || path.isEmpty()) return ""
    return bound[path] ?: ids[path] ?: throw RemoteError(409)
  }

  fun bind(path: List<String>, expected: String) {
    if (!identified || path.isEmpty()) return
    if (expected.isBlank() || ids[path]?.let { it != expected } == true ||
      (bound.putIfAbsent(path, expected) ?: expected) != expected) throw RemoteError(409)
  }

  fun confirm(path: List<String>) {
    if (!identified || path.isEmpty()) return
    val expected = reference(path)
    for (index in path.indices) {
      val name = path[index]
      if (list(path.take(index)).none { it.name == name && it.directory }) throw RemoteError(409)
    }
    bind(path, expected)
  }

  private fun id(path: List<String>): String {
    if (path.isEmpty()) return if (service == "box") "0" else "root"
    if (path !in ids.keys) list(path.dropLast(1))
    val value = ids[path] ?: throw RemoteError(404)
    if (bound[path]?.let { it != value } == true) throw RemoteError(409)
    return value
  }

  private fun folder(parent: String) = if (parent == "root") url("v1.0/me/drive/root/children")
    else url("v1.0/me/drive/items").addPathSegment(parent).addPathSegment("children")

  override fun list(path: List<String>): List<RemoteEntry> {
    val result = mutableListOf<RemoteEntry>()
    val seen = hashSetOf<String>()
    val names = hashSetOf<String>()
    val duplicate = hashSetOf<String>()
    var cursor: String? = null
    require(path.size <= 96)
    val parent = if (identified) id(path) else ""
    if (identified) bind(path, parent)
    fun add(rows: JSONArray, directory: (JSONObject) -> Boolean) {
      require(result.size + rows.length() <= 100_000)
      for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        if (service == "box" && row.optString("type") == "web_link") continue
        val folder = directory(row)
        val id = row.optString("id")
        var name = row.getString("name")
        if (!names.add(name)) {
          require(service == "google" && id.isNotBlank())
          duplicate.add(name)
          name = "$id $name"
          require(names.add(name))
        }
        if (id.isNotBlank() && parent.isNotEmpty()) ids[path + name] = id
        val revision = when (service) {
          "google" -> row.optString("version")
          "onedrive" -> row.optString("eTag")
          "box" -> row.optString("etag")
          "dropbox" -> row.optString("rev")
          "yandex" -> row.optString("revision")
          else -> row.optString("hash")
        }
        val stamp = revision.takeUnless { folder || it.isBlank() }?.let { "$id:$it" }
        val modified = row.optString(when (service) {
          "google" -> "modifiedTime"
          "onedrive" -> "lastModifiedDateTime"
          "dropbox" -> "server_modified"
          "box" -> "modified_at"
          else -> "modified"
        })
        result += RemoteEntry(name, folder, if (folder) 0 else row.optLong("size", -1), stamp, false,
          modified = remoteTime(modified))
      }
    }
    do {
      cursor = when (service) {
        "google" -> {
          require(parent.matches(Regex("[a-zA-Z0-9_-]+")))
          val page = json(request(url("drive/v3/files")
            .query("q", "'$parent' in parents and trashed = false")
            .query("fields", "nextPageToken,files(id,name,mimeType,size,version,modifiedTime)")
            .query("pageSize", "500").query("pageToken", cursor).build()))
          add(page.getJSONArray("files")) { it.optString("mimeType") == "application/vnd.google-apps.folder" }
          page.optString("nextPageToken")
        }
        "onedrive" -> {
          val next = cursor?.toHttpUrl() ?: folder(parent).build()
          val page = json(request(next))
          add(page.getJSONArray("value")) { it.has("folder") }
          page.optString("@odata.nextLink")
        }
        "dropbox" -> {
          val page = if (cursor == null) dropbox("list_folder", JSONObject().put("path", path.location()))
            else dropbox("list_folder/continue", JSONObject().put("cursor", cursor))
          add(page.getJSONArray("entries")) { it.getString(".tag") == "folder" }
          if (page.getBoolean("has_more")) page.getString("cursor") else ""
        }
        "box" -> {
          val page = json(request(url("2.0/folders").addPathSegment(parent).addPathSegment("items")
            .query("fields", "id,name,type,size,etag,modified_at").query("usemarker", "true").query("marker", cursor).build()))
          add(page.getJSONArray("entries")) { it.getString("type") == "folder" }
          if (page.isNull("next_marker")) "" else page.getString("next_marker")
        }
        "yandex" -> {
          val page = json(request(url("v1/disk/resources").query("path", path.location().ifEmpty { "/" })
            .query("limit", "500").query("offset", cursor ?: "0").build())).getJSONObject("_embedded")
          add(page.getJSONArray("items")) { it.optString("type") == "dir" }
          if (result.size < page.getInt("total")) result.size.toString() else ""
        }
        else -> {
          val page = json(request(url("listfolder").query("path", path.location().ifEmpty { "/" }).build()))
          add(page.getJSONObject("metadata").getJSONArray("contents")) { it.getBoolean("isfolder") }
          ""
        }
      }.takeIf { it.isNotBlank() }
      if (cursor != null) check(seen.add(cursor) && seen.size <= 1000)
    } while (cursor != null)
    if (duplicate.isNotEmpty()) return result.map { if (it.name in duplicate) it.copy(ambiguous = true) else it }
    return result
  }

  // pre-authorized content links never receive the account token
  private fun content(link: String): Request.Builder {
    val url = link.toHttpUrl()
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.port == 443)
    return Request.Builder().url(url)
  }

  override fun stream(path: List<String>, offset: Long, read: RemoteRead) {
    var call = when (service) {
      "google" -> request(url("drive/v3/files").addPathSegment(id(path)).query("alt", "media").build())
      "onedrive" -> request(url("v1.0/me/drive/items").addPathSegment(id(path)).addPathSegment("content").build())
      "dropbox" -> request(url("2/files/download", "content.dropboxapi.com").build())
        .header("Dropbox-API-Arg", argument(JSONObject().put("path", path.location())))
        .post(byteArrayOf().toRequestBody())
      "box" -> request(url("2.0/files").addPathSegment(id(path)).addPathSegment("content").build())
      "yandex" -> content(json(request(url("v1/disk/resources/download")
        .query("path", path.location()).build())).getString("href"))
      else -> {
        val link = json(request(url("getfilelink").query("path", path.location()).build()))
        content("https://" + link.getJSONArray("hosts").getString(0) + link.getString("path"))
      }
    }
    repeat(4) {
      call.header("Accept-Encoding", "identity")
      if (offset > 0) call.header("Range", "bytes=$offset-")
      val response = client.newCall(call.build()).execute()
      if (!response.isRedirect) return read.accept(response, offset)
      response.use { call = content(it.header("Location") ?: throw RemoteError(it.code)) }
    }
    throw RemoteError(403)
  }

  override fun download(path: List<String>, output: OutputStream) {
    RemoteRead().use {
      stream(path, 0, it)
      it.input.copyTo(output)
    }
  }

  private fun metadata(path: List<String>): JSONObject {
    val parent = id(path.dropLast(1))
    val info = JSONObject().put("name", path.last())
    return if (service == "box") info.put("parent", JSONObject().put("id", parent))
      else info.put("parents", JSONArray().put(parent))
  }

  override fun mkdir(path: List<String>) {
    val created = when (service) {
      "google" -> json(request(url("drive/v3/files").build()).post(
        metadata(path).put("mimeType", "application/vnd.google-apps.folder").body()))
      "onedrive" -> json(request(folder(id(path.dropLast(1))).build()).post(JSONObject()
        .put("name", path.last()).put("folder", JSONObject()).put("@microsoft.graph.conflictBehavior", "fail").body()))
      "pcloud", "pcloud-eu" -> json(request(url("createfolder").query("path", path.location()).build())
        .post(byteArrayOf().toRequestBody()))
      "dropbox" -> dropbox("create_folder_v2", JSONObject().put("path", path.location()))
      "box" -> json(request(url("2.0/folders").build()).post(metadata(path).body()))
      "yandex" -> json(request(url("v1/disk/resources").query("path", path.location()).build())
        .put(byteArrayOf().toRequestBody()))
      else -> throw RemoteError(403)
    }
    if (identified) bind(path, created.getString("id"))
  }

  private fun session(path: List<String>, size: Long, modified: Long, fileId: String?): Pair<String, String?> {
    if (service == "google") {
      val file = fileId ?: json(request(url("drive/v3/files/generateIds").query("count", "1").build()))
        .getJSONArray("ids").getString(0)
      val item = metadata(path).put("id", file)
      if (modified > 0) item.put("modifiedTime", java.time.Instant.ofEpochMilli(modified).toString())
      val start = request(url("upload/drive/v3/files").query("uploadType", "resumable").build())
        .header("X-Upload-Content-Length", size.toString()).header("X-Upload-Content-Type", "application/octet-stream")
        .post(item.body()).build()
      return client.newCall(start).execute().use { reply ->
        if (!reply.isSuccessful) throw RemoteError(reply.code)
        checkNotNull(reply.header("Location")) to file
      }
    }
    require(path.last().none { it in "\\:*?\"<>|" })
    val id = id(path.dropLast(1))
    val parent = if (id == "root") json(request(url("v1.0/me/drive/root").build())).getString("id") else id
    val route = url("v1.0/me/drive/items").addPathSegment("$parent:")
      .addPathSegment(path.last() + ":").addPathSegment("createUploadSession").build()
    val item = JSONObject().put("@microsoft.graph.conflictBehavior", "fail").put("name", path.last())
    return json(request(route).post(JSONObject().put("item", item).body())).getString("uploadUrl") to null
  }

  fun put(path: List<String>, input: InputStream, size: Long, revision: String? = null,
    context: android.content.Context? = null, proof: UploadProof? = null, modified: Long = 0L,
  ) {
    require(revision == null || editable)
    if (revision == null && list(path.dropLast(1)).any { it.name.equals(path.last(), true) }) throw RemoteError(553)
    if (size > UploadProof.block && (service == "onedrive" || service == "google")) {
      val scope = JSONArray().put(service).put(token).put(id(path.dropLast(1))).put(JSONArray(path)).toString()
      return UploadSession(context, client, service == "google", size, proof, scope).send(input) {
        session(path, size, modified, it)
      }
    }
    val body = input.outgoing(size)
    val call = when (service) {
      "google" -> request(url("upload/drive/v3/files").query("uploadType", "multipart").build())
        .post(MultipartBody.Builder().setType("multipart/related".toMediaType())
          .addPart(metadata(path).apply {
            if (modified > 0) put("modifiedTime", java.time.Instant.ofEpochMilli(modified).toString())
          }.body()).addPart(body).build())
      "onedrive" -> {
        require(path.last().none { it in "\\:*?\"<>|" })
        val parent = id(path.dropLast(1))
        val root = if (parent == "root") url("v1.0/me/drive/root:")
          else url("v1.0/me/drive/items").addPathSegment("$parent:")
        request(root.addPathSegment(path.last() + ":").addPathSegment("content")
          .query("@microsoft.graph.conflictBehavior", "fail").build()).put(body)
      }
      "pcloud", "pcloud-eu" -> request(url("uploadfile").query("path", path.dropLast(1).location().ifEmpty { "/" })
        .query("nopartial", "1").query("renameifexists", "1").build()).post(
          MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", path.last(), body).build())
      "box" -> {
        val route = url("api/2.0/files", "upload.box.com")
        if (revision != null) route.addPathSegment(revision.substringBefore(':'))
        val file = request(route.addPathSegment("content").build())
        if (revision != null) file.header("If-Match", revision.substringAfter(':'))
        val attributes = if (revision == null) metadata(path) else JSONObject().put("name", path.last())
        file.post(MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("attributes", attributes.toString())
          .addFormDataPart("file", path.last(), body).build())
      }
      "dropbox" -> {
        val mode: Any = if (revision == null) "add" else JSONObject().put(".tag", "update")
          .put("update", revision.substringAfterLast(':'))
        request(url("2/files/upload", "content.dropboxapi.com").build()).header(
          "Dropbox-API-Arg", argument(JSONObject().put("path", path.location()).put("mode", mode)
            .put("autorename", false).put("strict_conflict", true))).post(body)
      }
      "yandex" -> content(json(request(url("v1/disk/resources/upload").query("path", path.location())
        .query("overwrite", "false").build())).getString("href")).put(body)
      else -> throw RemoteError(403)
    }
    val reply = json(call)
    if (service.startsWith("pcloud") && reply.getJSONArray("metadata").getJSONObject(0).getString("name") != path.last())
      throw RemoteError(553)
  }

  override fun upload(path: List<String>, input: InputStream) = put(path, input, -1)
  override fun edit(path: List<String>, item: RemoteEntry, target: List<String>?) = throw RemoteError(403)
}
