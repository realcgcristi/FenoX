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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal data class RemoteRemoval(
  val id: String, val path: List<String>, val name: String, val time: Long, val hash: String,
  val bytes: Long = -1, val marker: String = ".fenox-trash-$id", val missing: Boolean = false,
) {
  val unknown get() = hash.isEmpty()
}

internal class RemoteTrash(private val context: Context, private val server: Location.Server) {
  private val key = Base64.encodeToString(server.client.account, Base64.NO_WRAP or Base64.URL_SAFE)
  private val directory = File(context.noBackupFilesDir, "recycle/$key")
  private fun file(id: String) = AtomicFile(File(directory, id))

  companion object {
    private val lock = Mutex()
    fun supports(place: Location, items: List<LinkedItem>) = place is Location.Server &&
      place.client.canMove && place.writable && items.all {
        !it.folder && it.supports(Document.FLAG_SUPPORTS_RENAME) && !reserved(it.name)
      }
  }

  private fun list() = directory.list().orEmpty().mapNotNull { id ->
    runCatching {
      require(UUID.fromString(id).toString() == id)
      val row = JSONObject(file(id).readFully().toString(Charsets.UTF_8))
      val path = row.getJSONArray("path")
      val marker = row.optString("marker", ".fenox-trash-$id")
      require(marker in setOf(".fenox-trash-$id", ".fenox-$id", "FenoX-$id.bak"))
      RemoteRemoval(id, List(path.length()) { path.getString(it) }, row.getString("name"),
        row.getLong("time"), row.getString("hash"), row.optLong("bytes", -1), marker)
    }.getOrNull()
  }

  suspend fun review(unavailable: () -> Unit): List<RemoteRemoval> = lock.withLock {
    val records = list()
    val grouped = records.groupBy { it.path }
    val result = mutableListOf<RemoteRemoval>()
    for (path in grouped.keys + setOf(server.path)) {
      currentCoroutineContext().ensureActive()
      val saved = grouped[path].orEmpty()
      val live = try {
        server.copy(path = path).listing(context).items.associateBy { it.name }
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        unavailable()
        result.addAll(saved)
        continue
      }
      for (row in saved) result.add(row.copy(missing = row.marker !in live))
      val markers = saved.mapTo(hashSetOf()) { it.marker }
      for ((name, item) in live) {
        if (item.folder || name in markers || !trashMarker.matches(name) && !previousEdit.matches(name)) continue
        val id = name.removePrefix(".fenox-trash-").removePrefix("FenoX-").removeSuffix(".bak")
        result.add(RemoteRemoval(id, path, "FenoX-$id", item.modified, "", item.bytes, name))
      }
    }
    result.sortedByDescending { it.time }
  }

  private suspend fun hash(folder: Location.Server, item: LinkedItem, progress: (Long) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val task = currentCoroutineContext()
    val buffer = ByteArray(128 * 1024)
    var total = 0L
    var next = 0L
    task.ensureActive()
    progress(0)
    folder.read(context, item) { input ->
      while (true) {
        task.ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        check(n > 0)
        digest.update(buffer, 0, n)
        total += n
        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= next) {
          progress(total)
          next = now + 150
        }
      }
    }
    check(item.bytes < 0 || total == item.bytes)
    task.ensureActive()
    folder.current(context, item)
    progress(total)
    return digest.digest().serial()
  }

  private fun save(record: RemoteRemoval) {
    val data = JSONObject().put("path", JSONArray(record.path)).put("name", record.name)
      .put("time", record.time).put("hash", record.hash).put("bytes", record.bytes).put("marker", record.marker)
    check(directory.isDirectory || directory.mkdirs())
    val log = file(record.id)
    val output = log.startWrite()
    try {
      output.write(data.toString().toByteArray())
      log.finishWrite(output)
      check(log.baseFile.isFile)
    } catch (error: Exception) {
      log.failWrite(output)
      throw error
    }
  }

  suspend fun move(item: LinkedItem, progress: (Long) -> Unit = {}) = lock.withLock {
    check(supports(server, listOf(item)) && FileOperations.isValidName(item.name))
    val record = RemoteRemoval(UUID.randomUUID().toString(), server.path, item.name,
      System.currentTimeMillis(), hash(server, item, progress), item.bytes)
    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) {
      save(record)
      try {
        server.change(context, item, server, record.marker)
      } catch (error: Exception) {
        runCatching {
          val live = server.listing(context).items
          if (item in live && live.none { it.name == record.marker }) file(record.id).delete()
        }
        throw error
      }
      TransferService.changed()
    }
  }

  suspend fun finish(record: RemoteRemoval, permanent: Boolean, name: String = record.name,
    progress: (Long) -> Unit = {}): String = lock.withLock {
    val folder = server.copy(path = record.path)
    if (!record.unknown) check(record.copy(missing = false) in list())
    val items = folder.listing(context).items
    if (record.missing) {
      check(!record.unknown && !permanent && items.none { it.name == record.marker })
      file(record.id).delete()
      return@withLock ""
    }
    check(server.writable && (permanent || FileOperations.isValidName(name) && !reserved(name)))
    val marked = items.single { it.name == record.marker }
    if (record.unknown) check(!permanent && (trashMarker.matches(marked.name) || previousEdit.matches(marked.name)) &&
      marked.bytes == record.bytes && marked.modified == record.time)
    val value = hash(folder, marked, progress)
    check(record.unknown || value == record.hash)
    var target = name
    if (!permanent) {
      val existing = items.mapTo(hashSetOf()) { it.name.lowercase() }
      var index = 0
      while (target.lowercase() in existing) target = FileOperations.numberedName(name, false, ++index)
      check(FileOperations.isValidName(target))
    }
    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) {
      if (permanent) folder.change(context, marked, null)
      else folder.change(context, marked, folder, target)
      if (!record.unknown) file(record.id).delete()
      TransferService.changed()
    }
    target
  }

  suspend fun replace(item: RemoteEntry, previous: ByteArray, updated: ByteArray) = lock.withLock {
    val client = server.client
    val path = server.path
    val target = path + item.name
    fun revision(bytes: ByteArray, backup: Boolean): RemoteRemoval {
      val id = UUID.randomUUID().toString()
      val marker = if (backup) "FenoX-$id.bak" else ".fenox-$id"
      return RemoteRemoval(id, path, item.name, System.currentTimeMillis(),
        MessageDigest.getInstance("SHA-256").digest(bytes).serial(), bytes.size.toLong(), marker)
    }
    check(server.writable && !reserved(item.name))
    val old = revision(previous, true)
    val stage = revision(updated, false)
    val saved = path + old.marker
    val pending = path + stage.marker
    save(stage)
    client.upload(pending, updated.inputStream(), updated.size.toLong())
    val incoming = client.list(path).single { it.name == stage.marker }
    check(client.contents(pending, updated.size).contentEquals(updated))
    check(client.contents(target, previous.size).contentEquals(previous))
    save(old)
    client.edit(path, item, saved)
    try {
      val backup = client.list(path).single { it.name == old.marker }
      check(client.contents(saved, previous.size).contentEquals(previous))
      client.edit(path, incoming, target)
      check(client.contents(target, updated.size).contentEquals(updated))
      file(stage.id).delete()
      runCatching {
        if (client.contents(saved, previous.size).contentEquals(previous)) {
          client.edit(path, backup, null)
          file(old.id).delete()
        }
      }
    } catch (failure: Exception) {
      runCatching {
        val listing = client.list(path)
        if (listing.none { it.name.equals(item.name, true) } && client.contents(saved, previous.size).contentEquals(previous)) {
          client.edit(path, listing.single { it.name == old.marker }, target)
          file(old.id).delete()
        }
      }
      throw failure
    } finally {
      TransferService.changed()
    }
  }
}
