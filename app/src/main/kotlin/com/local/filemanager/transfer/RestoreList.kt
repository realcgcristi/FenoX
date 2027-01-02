package com.local.filemanager.transfer

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.data.export
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

internal class RestoreList private constructor(
  val root: String, private val folders: List<String>, val files: List<StoredCopy>,
) {
  val bytes = files.fold(0L) { total, file -> Math.addExact(total, file.bytes) }

  init {
    require(root in folders && files.isNotEmpty() && files.size + folders.size <= 100_000)
    val directories = folders.toHashSet()
    val seen = hashSetOf<String>()
    fun validate(path: String) {
      val parts = path.split('/')
      require(path.length <= 4096 && parts.size <= 96 && parts.first() == root && seen.add(path.lowercase()))
      require(parts.all { FileOperations.isValidName(it) && !it.startsWith('.') && it.none(Char::isISOControl) })
      if (path != root) require(path.substringBeforeLast('/') in directories)
    }
    folders.forEach(::validate)
    for (entry in files) {
      validate(entry.path)
      require(entry.bytes >= 0 && entry.hash.length == 44 && Base64.decode(entry.hash, Base64.NO_WRAP).size == 32)
    }
  }

  fun subset(excluded: Set<String>): RestoreList {
    if (excluded.isEmpty()) return this
    val kept = files.filterNot { it.path in excluded }
    val parents = hashSetOf(root)
    for (entry in kept) {
      var folder = entry.path.substringBeforeLast('/')
      while (parents.add(folder)) folder = folder.substringBeforeLast('/')
    }
    return RestoreList(root, folders.filter { it in parents }, kept)
  }

  companion object {
    private const val limit = 16 * 1024 * 1024
    private const val format = "FenoX backup 1"

    suspend fun export(context: Context, record: CopyRecord, uri: Uri) {
      require(record.verified && record.backup)
      val ledger = ServerLedger.get(context)
      val list = RestoreList(record.first, ledger.folders(record.id), ledger.files(record.id))
      check(list.files.size == record.files)
      val rows = JSONArray()
      val job = currentCoroutineContext()
      for (entry in list.files) {
        job.ensureActive()
        rows.put(JSONArray().put(entry.path).put(entry.bytes).put(entry.hash))
      }
      val data = JSONObject().put("format", format).put("root", list.root).put("folders", JSONArray(list.folders))
        .put("files", rows).toString().toByteArray()
      require(data.size <= limit)
      context.contentResolver.export(uri, data.inputStream(), data.size.toLong(), job)
    }

    suspend fun read(context: Context, uri: Uri): RestoreList {
      val job = currentCoroutineContext()
      val data = ByteArrayOutputStream()
      checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          job.ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          require(n > 0 && data.size() + n <= limit)
          data.write(buffer, 0, n)
        }
      }
      val json = JSONObject(data.toString("UTF-8"))
      require(json.getString("format") == format)
      val folders = json.getJSONArray("folders")
      val rows = json.getJSONArray("files")
      require(folders.length() + rows.length() <= 100_000)
      return RestoreList(json.getString("root"), List(folders.length()) { folders.getString(it) },
        List(rows.length()) {
          job.ensureActive()
          val row = rows.getJSONArray(it)
          StoredCopy(row.getString(0), "", row.getLong(1), row.getString(2), false)
        })
    }
  }

  suspend fun publish(context: Context, parent: File, write: (File, StoredCopy) -> Unit): File {
    val job = currentCoroutineContext()
    check(parent.canonicalFile == parent && parent.isDirectory && !FileOperations.staging(parent.path))
    check(parent.usableSpace - 16L * 1024 * 1024 > bytes)
    val owner = checkNotNull(stamp(parent.path, true))
    val target = Trash.original(FileOperations.uniqueDestination(parent, root, true).path)
    val stage = Trash.original(File(parent, ".fenox-${UUID.randomUUID()}.part").path)
    check(stage.mkdir())
    val created = linkedMapOf(stage to checkNotNull(stamp(stage.path, true)))
    val saved = linkedMapOf<File, String>()
    fun owned(file: File) = file.canonicalFile == file && stamp(file.path, true) == created.getValue(file)
    fun create(path: String, folder: Boolean): File {
      job.ensureActive()
      val file = Trash.original(File(stage, path.removePrefix("$root/")).path)
      check(file.startsWith(stage) && owned(checkNotNull(file.parentFile)))
      check(if (folder) file.mkdir() else file.createNewFile())
      created[file] = checkNotNull(stamp(file.path, true))
      return file
    }
    try {
      for (path in folders.sortedBy { it.length }) if (path != root) create(path, true)
      for (entry in files) {
        val file = create(entry.path, false)
        write(file, entry)
        saved[file] = checkNotNull(stamp(file.path))
      }
      Trash.transfer(stage, target, true) {
        job.ensureActive()
        stamp(parent.path, true) == owner && created.keys.all(::owned) &&
          saved.all { (file, version) -> stamp(file.path) == version }
      }
    } finally {
      if (owned(stage)) for (file in created.keys.toList().asReversed()) {
        if (owned(file) && (file !in saved || stamp(file.path) == saved[file])) file.delete()
      }
    }
    FileRepository(context).notifyFilesChanged(listOf(target.path))
    TransferService.changed()
    return target
  }
}
