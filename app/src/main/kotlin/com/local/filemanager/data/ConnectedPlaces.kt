package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

internal data class ConnectedPlace(
  val id: String,
  val name: String,
  val address: String,
  val path: List<String>,
  val snapshot: String = "",
  val bytes: Long = 0,
  val updated: Long = 0,
  val limit: Int = 256,
  val hours: Int = 0,
  val login: String = "",
  val review: List<String> = emptyList(),
  val failed: Boolean = false,
) {
  val server get() = address.isNotBlank()
  val pinned get() = snapshot.isNotEmpty()

  fun device() = Location.Device(path.map { Uri.parse(it) })

  fun matches(location: Location) = when (location) {
    is Location.Server -> location.client.address == address && location.path == path
    is Location.Device -> !server && location.folder.toString() == path.lastOrNull()
    else -> false
  }

  fun json() = JSONObject().put("id", id).put("name", name).put("address", address)
    .put("path", JSONArray(path)).put("snapshot", snapshot).put("bytes", bytes)
    .put("updated", updated).put("limit", limit).put("hours", hours).put("login", login)
    .put("review", JSONArray(review)).put("failed", failed)

  init {
    UUID.fromString(id)
    require(name.isNotBlank() && name.length <= 96)
    if (server) {
      val uri = URI(address.replace(" ", "%20"))
      require(uri.host != null && uri.scheme.lowercase() in setOf("https", "sftp", "smb"))
      require(uri.userInfo == null && uri.query == null && uri.fragment == null)
      require(path.all { FileOperations.isValidName(it) && it.none(Char::isISOControl) })
    } else {
      val location = device()
      require(location.trail.all {
        it.scheme == "content" && DocumentsContract.isTreeUri(it) && it.authority == location.folder.authority &&
          DocumentsContract.getTreeDocumentId(it) == location.tree && it.query == null && it.fragment == null
      } && location.trail.isNotEmpty())
    }
    if (pinned) UUID.fromString(snapshot)
  }

  companion object {
    fun from(name: String, location: Location): ConnectedPlace {
      val id = UUID.randomUUID().toString()
      return when (location) {
        is Location.Device -> ConnectedPlace(id, name, "", location.trail.map { it.toString() })
        is Location.Server -> ConnectedPlace(id, name, location.client.address, location.path)
        is Location.Local -> error("local")
      }
    }
  }
}

internal object ConnectedPlaces {
  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "drives.json"))
  private fun folder(context: Context, id: String): File {
    require(UUID.fromString(id).toString() == id)
    return File(context.noBackupFilesDir.canonicalFile, "offline/$id")
  }

  fun local(context: Context, item: ConnectedPlace): Location.Local {
    val directory = folder(context, item.snapshot)
    return Location.Local(directory, directory)
  }

  @Synchronized
  fun all(context: Context): List<ConnectedPlace> = runCatching {
    val rows = JSONArray(file(context).readFully().toString(Charsets.UTF_8))
    (0 until rows.length()).mapNotNull { i ->
      runCatching {
        val row = rows.getJSONObject(i)
        val paths = row.getJSONArray("path")
        ConnectedPlace(row.getString("id"), row.getString("name"), row.getString("address"),
          List(paths.length()) { paths.getString(it) }, row.optString("snapshot"), row.optLong("bytes"),
          row.optLong("updated"), row.optInt("limit", 256), row.optInt("hours"), row.optString("login"),
          row.optJSONArray("review")?.let { values -> List(values.length()) { values.getString(it) } }.orEmpty(),
          row.optBoolean("failed"))
      }.getOrNull()
    }
  }.getOrDefault(emptyList())

  @Synchronized
  fun save(context: Context, value: ConnectedPlace, remove: Boolean = false) {
    val saved = all(context)
    val existing = saved.firstOrNull { it.id == value.id }
    val others = saved.filter { it.id != value.id }
    check(if (remove) existing == value else value.hours in listOf(0, 1, 24))
    check(value.hours == 0 || value.pinned && (!value.server || value.login.isNotBlank()))
    check(!value.pinned || folder(context, value.snapshot).isDirectory)
    if (!remove) require(others.none { it.name.equals(value.name, true) })
    val next = if (remove) others else listOf(value) + others
    val file = file(context)
    val out = file.startWrite()
    try {
      out.write(JSONArray(next.map { it.json() }).toString().toByteArray())
      file.finishWrite(out)
    } catch (error: Exception) {
      file.failWrite(out)
      throw error
    }
    if ((existing?.hours ?: 0) != value.hours || remove && value.hours > 0) {
      try {
        Offline.schedule(context, if (remove) value.copy(hours = 0) else value)
      } catch (failure: Exception) {
        val restore = file.startWrite()
        restore.write(JSONArray(saved.map { it.json() }).toString().toByteArray())
        file.finishWrite(restore)
        throw failure
      }
    }
    if (existing != null && existing.pinned && (remove || existing.snapshot != value.snapshot)) {
      runCatching { folder(context, existing.snapshot).deleteRecursively() }
    }
  }

  suspend fun refresh(
    context: Context, place: ConnectedPlace, source: Location,
    background: Boolean = false, progress: (String, Long) -> Unit,
  ) {
    check(place.matches(source) && place.limit in 1..1_048_576)
    val job = currentCoroutineContext()
    val session = UUID.randomUUID().toString()
    val stage = folder(context, session)
    val maximum = place.limit * 1_048_576L
    var bytes = 0L
    var last = 0L
    var count = 0
    val buffer = ByteArray(128 * 1024)
    check(!stage.exists() && stage.mkdirs())
    var complete = false
    try {
      fun copy(location: Location, folder: File, depth: Int) {
        job.ensureActive()
        check(depth < 96)
        val original = location.listing(context)
        for (item in original.items) {
          job.ensureActive()
          check(++count <= 100_000 && FileOperations.isValidName(item.name))
          val file = File(folder, item.name)
          check(file.canonicalFile == file && file.startsWith(stage))
          if (item.folder) {
            check(file.mkdir())
            copy(location.child(item), file, depth + 1)
          } else {
            check(item.bytes <= maximum - bytes && file.createNewFile())
            val before = bytes
            val hash = MessageDigest.getInstance("SHA-256")
            location.read(context, item) { input ->
              file.outputStream().use { output ->
                while (true) {
                  job.ensureActive()
                  val n = input.read(buffer)
                  if (n < 0) break
                  check(n > 0 && n <= maximum - bytes)
                  val now = android.os.SystemClock.elapsedRealtime()
                  if (now - last >= 100 || before == bytes) {
                    check(stage.usableSpace > 16L * 1024 * 1024)
                    progress(item.name, bytes)
                    last = now
                  }
                  hash.update(buffer, 0, n)
                  output.write(buffer, 0, n)
                  bytes += n
                }
                output.fd.sync()
              }
            }
            check(item.bytes < 0 || bytes - before == item.bytes)
            val expected = hash.digest()
            file.inputStream().use { input ->
              while (true) {
                job.ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
              }
            }
            check(expected.contentEquals(hash.digest()))
            if (item.modified > 0) file.setLastModified(item.modified)
          }
        }
        check(location.listing(context).items == original.items)
      }
      copy(source, stage, 0)
      job.ensureActive()
      val changes = if (background && place.pinned) {
        val old = folder(context, place.snapshot)
        check(old.isDirectory)
        old.walkTopDown().onFail { _, error -> throw error }.drop(1).mapNotNull { item ->
          job.ensureActive()
          val path = item.relativeTo(old).path
          val fresh = File(stage, path)
          path.takeIf { !fresh.exists() || fresh.isDirectory != item.isDirectory }
        }.take(12).toList()
      } else emptyList()
      job.ensureActive()
      synchronized(this) {
        val previous = all(context).firstOrNull { it.id == place.id }
        check(previous?.snapshot.orEmpty() == place.snapshot)
        if (background) check(previous == place)
        if (changes.isNotEmpty()) save(context, place.copy(review = changes, failed = false))
        else {
          save(context, place.copy(snapshot = session, bytes = bytes, updated = System.currentTimeMillis(),
            review = emptyList(), failed = false))
          complete = true
        }
      }
    } finally {
      if (!complete) stage.deleteRecursively()
    }
  }
}
