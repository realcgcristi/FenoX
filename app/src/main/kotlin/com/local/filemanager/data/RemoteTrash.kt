package com.local.filemanager.data

import android.content.Context
import android.provider.DocumentsContract.Document
import android.util.AtomicFile
import android.util.Base64
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.serial
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal data class RemoteRemoval(
  val id: String, val path: List<String>, val name: String, val time: Long, val hash: String,
) {
  val marker get() = ".fenox-trash-$id"
}

internal class RemoteTrash(private val context: Context, private val server: Location.Server) {
  private val key = Base64.encodeToString(server.client.account, Base64.NO_WRAP or Base64.URL_SAFE)
  private val directory = File(context.noBackupFilesDir, "recycle/$key")
  private fun file(id: String) = AtomicFile(File(directory, id))

  companion object {
    private val lock = Mutex()
    fun supports(place: Location, items: List<LinkedItem>) = place is Location.Server &&
      place.client.canMove && place.writable && items.all {
        it.supports(Document.FLAG_SUPPORTS_RENAME) && !it.name.startsWith(".fenox-trash-")
      }
  }

  fun list() = directory.list().orEmpty().mapNotNull { id ->
    runCatching {
      require(UUID.fromString(id).toString() == id)
      val row = JSONObject(file(id).readFully().toString(Charsets.UTF_8))
      val path = row.getJSONArray("path")
      RemoteRemoval(id, List(path.length()) { path.getString(it) }, row.getString("name"),
        row.getLong("time"), row.getString("hash"))
    }.getOrNull()
  }.sortedByDescending { it.time }

  private suspend fun hash(folder: Location.Server, item: LinkedItem): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val task = currentCoroutineContext()
    val buffer = ByteArray(128 * 1024)
    var total = 0L
    folder.read(context, item) { input ->
      while (true) {
        task.ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        check(n > 0)
        digest.update(buffer, 0, n)
        total += n
      }
    }
    check(item.bytes < 0 || total == item.bytes)
    folder.current(context, item)
    return digest.digest().serial()
  }

  suspend fun move(item: LinkedItem) = lock.withLock {
    check(supports(server, listOf(item)) && FileOperations.isValidName(item.name))
    val record = RemoteRemoval(UUID.randomUUID().toString(), server.path, item.name,
      System.currentTimeMillis(), hash(server, item))
    val data = JSONObject().put("path", JSONArray(record.path)).put("name", record.name)
      .put("time", record.time).put("hash", record.hash)
    check(directory.isDirectory || directory.mkdirs())
    val log = file(record.id)
    val output = log.startWrite()
    try {
      output.write(data.toString().toByteArray())
      log.finishWrite(output)
    } catch (error: Exception) {
      log.failWrite(output)
      throw error
    }
    try {
      server.change(context, item, server, record.marker)
    } catch (error: Exception) {
      runCatching {
        val live = server.listing(context).items
        if (item in live && live.none { it.name == record.marker }) log.delete()
      }
      throw error
    }
  }

  suspend fun finish(record: RemoteRemoval, permanent: Boolean): String = lock.withLock {
    check(server.writable && record in list())
    val folder = server.copy(path = record.path)
    val items = folder.listing(context).items
    val marked = items.single { it.name == record.marker }
    check(hash(folder, marked) == record.hash)
    var target = record.name
    if (permanent) folder.change(context, marked, null)
    else {
      val existing = items.mapTo(hashSetOf()) { it.name.lowercase() }
      var index = 0
      while (target.lowercase() in existing) target = FileOperations.numberedName(record.name, false, ++index)
      check(FileOperations.isValidName(target))
      folder.change(context, marked, folder, target)
    }
    file(record.id).delete()
    TransferService.changed()
    target
  }
}
