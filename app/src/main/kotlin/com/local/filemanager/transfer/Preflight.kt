package com.local.filemanager.transfer

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import java.io.File
import java.util.Locale

internal data class Obstacle(val label: Int, val name: String, val blocks: Boolean = true) {
  fun message(context: Context) = context.getString(label) + "\n" + name
}

internal class Destination(
  val folder: File?,
  private val removable: Boolean = false,
  private val windows: Boolean = false,
) {
  private val type by lazy { folder?.let(::filesystem) }
  private val fat by lazy { type in setOf("vfat", "msdos", "fat", "fat32") }
  private val strict by lazy { windows || fat || type == "exfat" }
  val unknown get() = type == null && (removable || folder == null)
  val portable get() = strict || unknown || type == "emulated"
  val limited get() = fat || unknown
  private val legacy = Regex("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])")
  var problem: Obstacle? = null
    private set

  fun inspect(name: String, size: Long, siblings: MutableSet<String>? = null) {
    if (problem?.blocks == true) return
    if (!FileOperations.isValidName(name)) {
      problem = Obstacle(R.string.copy_bad_name, name)
    } else if ((strict || unknown) && (name.endsWith('.') ||
        name.any { it.code < 32 || it in "<>:\"|?*" } || legacy.matches(name.substringBefore('.').trimEnd()))) {
      problem = Obstacle(R.string.copy_bad_name, name, strict)
    } else if (siblings != null && !siblings.add(name.lowercase(Locale.ROOT))) {
      problem = Obstacle(R.string.copy_case, name, strict || removable || folder == null || type == "emulated")
    } else if (size >= 0x1_0000_0000L && (fat || unknown)) {
      problem = Obstacle(R.string.copy_fat, name, fat)
    }
  }

  companion object {
    fun device(context: Context, uri: Uri): Destination {
      if (uri.scheme == "file") return Destination(uri.path?.let(::File))
      if (uri.authority != "com.android.externalstorage.documents") return Destination(null)
      val id = DocumentsContract.getDocumentId(uri).substringBefore(':')
      if (id == "primary") return Destination(Environment.getExternalStorageDirectory())
      val drive = context.getSystemService(StorageManager::class.java)?.storageVolumes
        ?.firstOrNull { it.uuid?.equals(id, true) == true }
      val folder = when {
        drive == null -> null
        Build.VERSION.SDK_INT >= 30 -> drive.directory
        id.matches(Regex("[a-zA-Z0-9-]+")) -> File("/storage", id)
        else -> null
      }
      return Destination(folder, removable = true)
    }

    private fun filesystem(folder: File): String? {
      if (runCatching { Environment.isExternalStorageEmulated(folder) }.getOrDefault(false)) return "emulated"
      val path = folder.absolutePath
      val visible = if (Build.VERSION.SDK_INT >= 26) runCatching {
        java.nio.file.Files.getFileStore(folder.toPath()).type().lowercase(Locale.ROOT)
      }.getOrNull() else null
      if (visible in setOf("vfat", "msdos", "fat", "fat32", "exfat", "ext4", "f2fs", "ntfs")) return visible
      // android can expose a fuse mount above the real removable volume
      return runCatching {
        val alias = if (path.startsWith("/storage/")) "/mnt/media_rw/" + path.substringAfter("/storage/").substringBefore('/') else ""
        File("/proc/self/mounts").useLines { rows ->
          rows.map { it.split(' ', limit = 4) }.firstOrNull { entry ->
            entry.size >= 3 && entry[1] in listOf(path, alias) && entry[2] !in setOf("fuse", "fuseblk", "sdcardfs")
          }?.get(2)
        }
      }.getOrNull()
    }
  }
}
