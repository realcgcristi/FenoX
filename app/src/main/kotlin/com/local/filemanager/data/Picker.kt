package com.local.filemanager.data

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import org.json.JSONObject

internal object Picker {
  private fun state(app: Context) = AtomicFile(File(app.noBackupFilesDir, "picker-snapshots"))

  private fun rows(app: Context) = runCatching {
    JSONObject(state(app).readFully().decodeToString())
  }.getOrElse { JSONObject() }

  @Synchronized
  fun active(app: Context, key: String) = rows(app).has(key)

  @Synchronized
  fun folders(app: Context): List<Tag> {
    val items = rows(app)
    return items.keys().asSequence().mapNotNull { key ->
      val row = items.getJSONObject(key)
      val paths = row.getJSONObject("files")
      val files = paths.keys().asSequence().associateWith { path ->
        val entry = paths.getJSONObject(path)
        TaggedFile(entry.getString("id"), entry.getString("stamp"))
      }
      Tag(key, row.getString("name"), 0, files.keys, TagFolder(row.getString("folder"), files))
    }.toList()
  }

  fun stat(app: Context, key: String, path: String) = if (key.startsWith("offline:")) runCatching {
    val root = File(app.noBackupFilesDir.canonicalFile, "offline/" + UUID.fromString(key.substringAfter(':')))
    val file = File(path)
    require(file.startsWith(root) && file.canonicalFile == file && "/." !in path && !FileOperations.staging(path))
    Os.lstat(path).also { require(OsConstants.S_ISREG(it.st_mode) && it.st_nlink == 1L) }
  }.getOrNull() else if (SettingsStore.get(app).omitted(path)) null else tagged(path)

  @Synchronized
  fun prune(app: Context, kept: Set<String>) {
    val items = rows(app)
    val stale = items.keys().asSequence().filter { it.startsWith("offline:") && it.substringAfter(':') !in kept }.toList()
    if (stale.isEmpty()) return
    val before = folders(app)
    stale.forEach { items.remove(it) }
    save(app, items, before)
  }

  @Synchronized
  fun publish(app: Context, key: String, name: String, paths: List<String>?) {
    val items = rows(app)
    if (paths == null && !items.has(key)) return
    val before = folders(app)
    if (paths == null) items.remove(key) else {
      require(SettingsStore.get(app).recording)
      fun id() = UUID.randomUUID().toString()
      val files = JSONObject()
      for (path in paths) {
        val stamp = stat(app, key, path)?.stamp() ?: continue
        files.put(path, JSONObject().put("id", id()).put("stamp", stamp))
      }
      require(files.length() > 0)
      items.put(key, JSONObject().put("folder", id()).put("name", name).put("files", files))
    }
    save(app, items, before)
  }

  private fun save(app: Context, items: JSONObject, before: List<Tag>) {
    val file = state(app)
    val stream = file.startWrite()
    try {
      stream.write(items.toString().encodeToByteArray())
      file.finishWrite(stream)
    } catch (e: Exception) {
      file.failWrite(stream)
      throw e
    }
    TagIndex(app).changed(before, folders(app), true)
  }
}
