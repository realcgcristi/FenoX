package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import com.local.filemanager.transfer.serial
import java.io.File
import java.io.InputStream
import java.lang.ref.WeakReference
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal data class OfflineReview(val files: Int, val folders: Int, val paths: List<String>)

private const val uuid = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}"
internal val trashMarker = Regex("""\.fenox-trash-$uuid""")
private val internalName = Regex("""\.fenox-(?:(?:sync-)?$uuid|(?:$uuid(?:-(?:$uuid|\d+))?|\d+)\.part|\d{10,19}\.zip)""")
internal val previousEdit = Regex("""FenoX-$uuid\.bak""")

internal fun staged(name: String) = internalName.matches(name) || trashMarker.matches(name)
internal fun reserved(name: String) = staged(name) || previousEdit.matches(name) || Remote.stage.matches(name)
internal fun Location.excluded(name: String) = if (this is Location.Server) reserved(name) else staged(name)

internal fun SettingsStore.conceals(file: File) =
  omitted(file.path) || omissions.value.any { it.startsWith(file.path + "/") }

internal fun Location.onPhone(): File? {
  if (this !is Location.Device || folder.authority != "com.android.externalstorage.documents") return local()
  val id = DocumentsContract.getDocumentId(folder)
  val root = android.os.Environment.getExternalStorageDirectory()
  val base = when (id.substringBefore(':')) {
    "primary" -> root
    "home" -> File(root, android.os.Environment.DIRECTORY_DOCUMENTS)
    else -> return null
  }
  return File(base, id.substringAfter(':', "")).normalize().takeIf { it.startsWith(root) }
}

internal fun Location.browser(context: Context, hidden: Boolean): Listing {
  val local = onPhone()
  val settings = SettingsStore.get(context)
  if (local != null) check(!settings.omitted(local.path))
  val page = listing(context, hidden)
  return page.copy(items = page.items.filterNot { item ->
    this is Location.Server && excluded(item.name) ||
      local != null && settings.omitted(File(local, item.name).path)
  })
}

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
  val review: OfflineReview? = null,
  val failed: Boolean = false,
  val owner: String = "",
  val reason: String = "",
) {
  val server get() = address.isNotBlank()
  val pinned get() = snapshot.isNotEmpty()

  fun device() = Location.Device(path.map { Uri.parse(it) })

  fun matches(location: Location) = when (location) {
    is Location.Server -> location.client.address == address && location.path == path && owner == location.client.account.serial()
    is Location.Device -> !server && location.same(device())
    else -> false
  }

  fun json() = JSONObject().put("id", id).put("name", name).put("address", address)
    .put("path", JSONArray(path)).put("snapshot", snapshot).put("bytes", bytes)
    .put("updated", updated).put("limit", limit).put("hours", hours).put("login", login)
    .put("review", JSONArray(review?.paths.orEmpty())).put("failed", failed)
    .put("owner", owner).put("reason", reason)
    .put("removedFiles", review?.files).put("removedFolders", review?.folders)

  init {
    UUID.fromString(id)
    require(name.isNotBlank() && name.length <= 96)
    if (server) {
      val uri = URI(address.replace(" ", "%20"))
      require(uri.host != null && uri.scheme.lowercase() in setOf("https", "sftp", "smb", "s3", "cloud", "ftps", "ftp", "nfs"))
      require(uri.userInfo == null && uri.validMount() && uri.fragment == null)
      require(path.all { FileOperations.isValidName(it) && it.none(Char::isISOControl) })
    } else {
      val location = device()
      require(location.trail.all {
        it.scheme == "content" && DocumentsContract.isTreeUri(it) && it.authority == location.folder.authority &&
          DocumentsContract.getTreeDocumentId(it) == location.tree && DocumentsContract.getDocumentId(it).isNotBlank() &&
          it.query == null && it.fragment == null
      } && location.trail.isNotEmpty())
    }
    if (pinned) UUID.fromString(snapshot)
  }

  companion object {
    fun from(name: String, location: Location): ConnectedPlace {
      val id = UUID.randomUUID().toString()
      return when (location) {
        is Location.Device -> ConnectedPlace(id, name, "", location.trail.map { it.toString() })
        is Location.Server -> ConnectedPlace(id, name, location.client.address, location.path,
          owner = location.client.account.serial())
        is Location.Local -> error("local")
      }
    }
  }
}

internal object ConnectedPlaces {
  private val changes = MutableStateFlow(0)
  val revision = changes.asStateFlow()
  private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val readers = mutableMapOf<String, WeakReference<File>>()
  private var started = false

  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "drives.json"))
  private fun folder(context: Context, id: String): File {
    require(UUID.fromString(id).toString() == id)
    return File(context.noBackupFilesDir.canonicalFile, "offline/$id")
  }

  @Synchronized
  fun local(context: Context, item: ConnectedPlace): Location.Local {
    val id = all(context).first { it.id == item.id && it.pinned }.snapshot
    // tabs, previews and queued copies share the same root through Location.Local.cache
    val directory = readers[id]?.get() ?: folder(context, id).also { readers[id] = WeakReference(it) }
    return Location.Local(directory, directory)
  }

  private fun retire(context: Context, id: String) {
    val old = folder(context, id)
    File(old.parentFile, "$id.etags").delete()
    val reader = readers.remove(id)
    cleanup.launch {
      while (reader?.get() != null) delay(15_000)
      runCatching { old.deleteRecursively() }
    }
  }

  @Synchronized
  fun all(context: Context): List<ConnectedPlace> = runCatching {
    val rows = JSONArray(file(context).readFully().toString(Charsets.UTF_8))
    val entries = (0 until rows.length()).mapNotNull { i ->
      runCatching {
        val row = rows.getJSONObject(i)
        val paths = row.getJSONArray("path")
        ConnectedPlace(row.getString("id"), row.getString("name"), row.getString("address"),
          List(paths.length()) { paths.getString(it) }, row.optString("snapshot"), row.optLong("bytes"),
          row.optLong("updated"), row.optInt("limit", 256), row.optInt("hours"), row.optString("login"),
          row.optJSONArray("review")?.takeIf { it.length() > 0 }?.let { values ->
            OfflineReview(row.optInt("removedFiles", -1), row.optInt("removedFolders", -1),
              List(values.length()) { values.getString(it) })
          },
          row.optBoolean("failed"), row.optString("owner"), row.optString("reason"))
      }.getOrNull()
    }
    if (!started && entries.size == rows.length()) {
      started = true
      val kept = entries.mapTo(hashSetOf()) { it.snapshot }
      runCatching { Picker.prune(context, kept) }
      File(context.noBackupFilesDir, "offline").listFiles()?.forEach { old ->
        if (old.name.endsWith(".etags") && old.name.removeSuffix(".etags") !in kept) old.delete()
        if (old.name !in kept && runCatching { UUID.fromString(old.name).toString() == old.name }.getOrDefault(false)) {
          retire(context, old.name)
        }
      }
    }
    entries
  }.getOrDefault(emptyList())

  @Synchronized
  fun save(context: Context, value: ConnectedPlace, remove: Boolean = false, expected: ConnectedPlace? = null) {
    val saved = all(context)
    val existing = saved.firstOrNull { it.id == value.id }
    val others = saved.filter { it.id != value.id }
    if (expected != null) check(existing == expected)
    if (existing != null && existing.server) {
      check(existing.address == value.address && existing.path == value.path)
      check(existing.owner == value.owner || existing.owner.isEmpty() && expected == existing)
    }
    check(if (remove) existing == value else value.hours in listOf(0, 1, 24))
    check(value.hours == 0 || value.pinned && (!value.server || value.login.isNotBlank()))
    check(remove || !value.pinned || folder(context, value.snapshot).isDirectory)
    if (!remove) require(others.none { it.name.equals(value.name, true) })
    val next = if (remove) others else listOf(value) + others
    val file = file(context)
    val unknown = if (file.baseFile.exists()) {
      val before = JSONArray(file.readFully().toString(Charsets.UTF_8))
      val known = saved.mapTo(mutableSetOf()) { it.id }
      List(before.length()) { before.get(it) }.filter { (it as? JSONObject)?.optString("id") !in known }
    } else emptyList()
    fun store(entries: List<ConnectedPlace>) {
      val out = file.startWrite()
      try {
        out.write(JSONArray(entries.map { it.json() } + unknown).toString().toByteArray())
        file.finishWrite(out)
      } catch (error: Exception) {
        file.failWrite(out)
        throw error
      }
    }
    store(next)
    if ((existing?.hours ?: 0) != value.hours || remove && value.hours > 0) {
      try {
        Offline.schedule(context, if (remove) value.copy(hours = 0) else value)
      } catch (failure: Exception) {
        store(saved)
        throw failure
      }
    }
    if (existing != null && existing.pinned && (remove || existing.snapshot != value.snapshot)) {
      runCatching { Picker.publish(context, "offline:" + existing.snapshot, "", null) }
      retire(context, existing.snapshot)
    }
    changes.value++
  }

  suspend fun removals(context: Context, place: ConnectedPlace, stage: File? = null): OfflineReview {
    val old = folder(context, place.snapshot)
    check(old.isDirectory)
    val job = currentCoroutineContext()
    var files = 0
    var folders = 0
    val sample = mutableListOf<String>()
    for (item in old.walkTopDown().onFail { _, error -> throw error }.drop(1)) {
      job.ensureActive()
      val path = item.relativeTo(old).path
      val directory = item.isDirectory
      if (stage != null) {
        val fresh = File(stage, path)
        if (fresh.exists() && fresh.isDirectory == directory) continue
      }
      if (directory) folders++ else files++
      if (sample.size < 12) sample.add(path)
    }
    return OfflineReview(files, folders, sample)
  }

  suspend fun refresh(
    context: Context, place: ConnectedPlace, source: Location,
    background: Boolean = false, expected: ConnectedPlace? = if (background) place else null,
    confirm: suspend (OfflineReview) -> Boolean = { false }, progress: (String, Long) -> Unit,
  ): Boolean {
    check(place.matches(source) && place.limit in 1..1_048_576)
    synchronized(this) { started = true }
    val job = currentCoroutineContext()
    val session = UUID.randomUUID().toString()
    val stage = folder(context, session)
    val cache = if (place.address.startsWith("https:", true) && place.pinned && place.owner == expected?.owner)
      folder(context, place.snapshot) else null
    val etags = File(stage.parentFile, "$session.etags")
    val prior = cache?.let { old ->
      runCatching { JSONObject(File(old.parentFile, "${old.name}.etags").readText()) }.getOrNull()
    }
    val proofs = JSONObject()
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
          if (location.excluded(item.name)) continue
          check(++count <= 100_000 && FileOperations.isValidName(item.name))
          val file = File(folder, item.name)
          check(file.canonicalFile == file && file.startsWith(stage))
          if (item.folder) {
            check(file.mkdir())
            copy(location.child(item), file, depth + 1)
          } else {
            if (item.bytes > maximum - bytes) throw Offline.Limit()
            check(file.createNewFile())
            val before = bytes
            val hash = MessageDigest.getInstance("SHA-256")
            fun write(input: InputStream) {
              file.outputStream().use { output ->
                while (true) {
                  job.ensureActive()
                  val n = input.read(buffer)
                  if (n < 0) break
                  check(n > 0)
                  if (n > maximum - bytes) throw Offline.Limit()
                  val now = android.os.SystemClock.elapsedRealtime()
                  if (now - last >= 100 || before == bytes) {
                    if (stage.usableSpace <= 16L * 1024 * 1024) throw Offline.Space()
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
            val revision = item.remote?.revision?.takeIf { place.address.startsWith("https:", true) && item.bytes >= 0 }
            val relative = file.relativeTo(stage).path
            val old = if (cache != null && revision != null) File(cache, relative) else null
            val saved = prior?.optJSONArray(relative)
            val reused = old != null && old.isFile && old.canonicalFile == old && old.length() == item.bytes &&
              saved != null && saved.optString(0) == revision && runCatching {
                old.inputStream().use(::write)
                hash.digest().serial() == saved.getString(1)
              }.getOrDefault(false)
            if (!reused) {
              job.ensureActive()
              hash.reset()
              bytes = before
              location.read(context, item, ::write)
            }
            check(item.bytes < 0 || bytes - before == item.bytes)
            val expected = if (reused) checkNotNull(saved).getString(1) else hash.digest().serial()
            file.inputStream().use { input ->
              while (true) {
                job.ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
              }
            }
            check(expected == hash.digest().serial())
            if (revision != null) proofs.put(relative, JSONArray().put(revision).put(expected))
            if (item.modified > 0) file.setLastModified(item.modified)
          }
        }
        check(location.listing(context).items == original.items)
      }
      com.local.filemanager.transfer.DeviceUse.use(source) { copy(source, stage, 0) }
      job.ensureActive()
      val missing = if (place.pinned) removals(context, place, stage).takeIf { it.paths.isNotEmpty() } else null
      if (missing != null && !background && !confirm(missing)) return false
      job.ensureActive()
      synchronized(this) {
        val previous = all(context).firstOrNull { it.id == place.id }
        check(previous == expected)
        if (missing != null && background) save(context, place.copy(review = missing, failed = false, reason = ""))
        else {
          if (proofs.length() > 0) etags.writeText(proofs.toString())
          save(context, place.copy(snapshot = session, bytes = bytes, updated = System.currentTimeMillis(),
            review = null, failed = false, reason = ""), expected = expected)
          complete = true
        }
      }
      return true
    } finally {
      if (!complete) {
        stage.deleteRecursively()
        etags.delete()
      }
    }
  }
}
