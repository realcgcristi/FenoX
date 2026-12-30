package com.local.filemanager.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract as Documents
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import org.json.JSONObject

internal data class TaggedFile(val id: String, val stamp: String)

internal data class TagFolder(
  val id: String = UUID.randomUUID().toString(),
  val files: Map<String, TaggedFile> = emptyMap(),
) {
  fun remap(paths: Set<String>, changes: Map<String, String?>): TagFolder {
    val result = buildMap {
      for ((path, file) in files) {
        val target = relocate(path, changes) ?: continue
        if (target !in paths) continue
        if (target == path) put(target, file) else {
          val stamp = tagged(target)?.stamp() ?: continue
          // renaming the same inode updates its change time
          if (stamp.substringBeforeLast('/') == file.stamp.substringBeforeLast('/')) {
            put(target, file.copy(stamp = stamp))
          }
        }
      }
    }
    return copy(files = result)
  }
}

internal fun relocate(path: String, changes: Map<String, String?>): String? {
  if (changes.isEmpty()) return path
  var parent = path
  while (parent.isNotEmpty()) {
    if (parent in changes) return changes[parent]?.plus(path.substring(parent.length))
    parent = parent.substringBeforeLast('/', "")
  }
  return path
}

internal fun tagged(path: String): StructStat? = runCatching {
  require(!path.contains("/.") && !FileOperations.staging(path))
  val file = Trash.original(path)
  val root = Environment.getExternalStorageDirectory()
  val relative = path.removePrefix(root.path + "/")
  require(!relative.startsWith("Android/data/", true) && !relative.startsWith("Android/obb/", true))
  val stat = Os.lstat(path)
  require(OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L)
  require(stat.st_dev == Os.lstat(root.path).st_dev && file.canRead())
  stat
}.getOrNull()

internal fun StructStat.stamp(): String {
  val modified = if (Build.VERSION.SDK_INT >= 27) st_mtim.tv_nsec else 0
  val changed = if (Build.VERSION.SDK_INT >= 27) st_ctim.tv_nsec else 0
  return "$st_dev:$st_ino:$st_size:$st_mtime:$modified/$st_ctime:$changed"
}

internal class TagIndex(private val app: Context) {
  private val state = AtomicFile(File(app.noBackupFilesDir, "tag-picker-v1"))
  private val authority = app.packageName + ".tags"

  fun load(): Map<String, TagFolder> = runCatching {
    val saved = JSONObject(state.readFully().decodeToString())
    saved.keys().asSequence().associateWith { key ->
      val folder = saved.getJSONObject(key)
      val files = folder.getJSONObject("files")
      TagFolder(folder.getString("id"), files.keys().asSequence().associateWith { path ->
        val file = files.getJSONObject(path)
        TaggedFile(file.getString("id"), file.getString("stamp"))
      })
    }
  }.getOrDefault(emptyMap())

  fun write(tags: List<Tag>): Boolean = runCatching {
    val saved = JSONObject()
    for (tag in tags) {
      val picker = tag.picker ?: continue
      val files = JSONObject()
      for ((path, file) in picker.files) {
        files.put(path, JSONObject().put("id", file.id).put("stamp", file.stamp))
      }
      saved.put(tag.id, JSONObject().put("id", picker.id).put("files", files))
    }
    val stream = state.startWrite()
    try {
      stream.write(saved.toString().encodeToByteArray())
      state.finishWrite(stream)
    } catch (error: Exception) {
      state.failWrite(stream)
      throw error
    }
    true
  }.getOrElse {
    state.delete()
    false
  }

  fun changed(before: List<Tag>, after: List<Tag>, notify: Boolean) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val current = after.mapNotNull { it.picker }.associateBy { it.id }
    for (tag in before) {
      val folder = tag.picker ?: continue
      val next = current[folder.id]
      if (next == folder) continue
      if (next == null) {
        runCatching { app.revokeUriPermission(Documents.buildTreeDocumentUri(authority, folder.id), flags) }
        runCatching { app.revokeUriPermission(Documents.buildDocumentUri(authority, folder.id), flags) }
      }
      val keep = next?.files?.values.orEmpty().mapTo(hashSetOf()) { it.id }
      for (file in folder.files.values) if (file.id !in keep) {
        runCatching { app.revokeUriPermission(Documents.buildDocumentUri(authority, file.id), flags) }
      }
    }
    if (!notify) return
    val resolver = app.contentResolver
    val old = before.mapNotNull { it.picker?.id }
    runCatching {
      if (old.toSet() != current.keys) resolver.notifyChange(Documents.buildRootsUri(authority), null)
      for (id in old + TagProvider.ROOT) {
        resolver.notifyChange(Documents.buildChildDocumentsUri(authority, id), null)
      }
    }
  }
}
