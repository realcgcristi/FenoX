package com.local.filemanager.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.system.Os
import android.system.OsConstants
import android.util.Base64
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

data class TrashItem(
  val id: String,
  val path: String,
  val isDirectory: Boolean,
  val deleted: Long,
  internal val snapshot: String = "",
  internal val partial: Boolean = false,
)

object Trash {
  private val root = Environment.getExternalStorageDirectory()
  private val bin = File(root, ".FenoXTrash")
  private val key = Regex("[A-Za-z0-9_-]{43}")
  private const val format = "FenoX Trash 1"

  fun reserved(path: String): Boolean =
    path.equals(bin.path, ignoreCase = true) || path.startsWith("${bin.path}/", ignoreCase = true)

  @Synchronized
  fun move(
    context: Context,
    paths: List<String>,
    unchanged: () -> Boolean = { true },
  ): List<TrashItem> = paths.distinct().sortedBy { it.length }.mapNotNull { path ->
    runCatching {
      val source = original(path)
      val directory = inspect(source)
      val item = record(path, directory, System.currentTimeMillis(), snapshot(source))
      if (!bin.exists()) check(bin.mkdir())
      check(inspect(bin))
      val slot = File(bin, item.id)
      check(slot.mkdir())
      val metadata = File(slot, "metadata")
      try {
        check(inspect(slot) && metadata.createNewFile())
        metadata.outputStream().use { stream ->
          val out = DataOutputStream(stream)
          out.writeUTF(format)
          out.writeUTF(item.path)
          out.writeBoolean(item.isDirectory)
          out.writeLong(item.deleted)
          out.writeUTF(item.snapshot)
          stream.fd.sync()
        }
        check(read(slot) == item && slot.list()?.singleOrNull() == "metadata")
        check(inspect(source) == directory && unchanged())
        val payload = File(slot, "data")
        Os.rename(source.path, payload.path)
        Tags.get(context).moved(mapOf(source.path to payload.path))
        item
      } catch (error: Exception) {
        cleanup(slot, item)
        throw error
      }
    }.getOrNull()
  }

  @Synchronized
  fun list(): List<TrashItem> = runCatching {
    check(inspect(bin))
    bin.list().orEmpty().mapNotNull { id ->
      runCatching { load(id) }.getOrNull()
    }.sortedByDescending { it.deleted }
  }.getOrDefault(emptyList())

  @Synchronized
  internal fun preview(item: TrashItem): List<FileEntry> {
    check(load(item.id) == item)
    val data = File(bin, "${item.id}/data")
    val entries = if (item.isDirectory) checkNotNull(data.listFiles()).sortedBy { it.name.lowercase() } else listOf(data)
    return entries.mapNotNull { file ->
      runCatching {
        val directory = inspect(file)
        val name = if (item.isDirectory) file.name else File(item.path).name
        FileEntry(name, file.path, directory, if (directory) 0L else file.length(), file.lastModified())
      }.getOrNull()
    }
  }

  @Synchronized
  fun restore(context: Context, item: TrashItem, destination: File? = null, allowPartial: Boolean = false): File? = runCatching {
    check(load(item.id) == item && (!item.partial || allowPartial))
    val source = original(item.path)
    val slot = File(bin, item.id)
    val data = File(slot, "data")
    snapshot(data)
    val parent = destination ?: checkNotNull(source.parentFile)
    if (destination == null) {
      var directory = root
      for (name in parent.relativeTo(root).path.split('/').filter { it.isNotEmpty() }) {
        directory = File(directory, name)
        if (!directory.exists()) check(directory.mkdir())
        check(inspect(directory))
      }
    } else {
      check(parent.startsWith(root) && parent.normalize() == parent && !reserved(parent.path))
      check(inspect(parent) && parent.canWrite() && !FileOperations.staging(parent.path))
    }
    val directory = Os.lstat(parent.path).st_ino
    val target = original(FileOperations.uniqueDestination(parent, source.name, item.isDirectory).path)
    transfer(data, target, item.isDirectory) {
      inspect(parent) && Os.lstat(parent.path).st_ino == directory && !FileOperations.staging(target.path)
    }
    Tags.get(context).moved(mapOf(data.path to target.path))
    if (item.partial) journal(context, item).delete()
    cleanup(slot, item)
    target
  }.getOrNull()

  @Synchronized
  internal fun backup(item: TrashItem): Backup {
    check(!item.partial && load(item.id) == item)
    return Backup(item.id, snapshot(File(bin, "${item.id}/data"), identity = true))
  }

  internal data class Backup(val id: String, val signature: String)

  private fun journal(context: Context, item: TrashItem) = AtomicFile(File(context.noBackupFilesDir, "purge-" + item.id))

  private fun token(file: File): ByteArray {
    val stat = Os.lstat(file.path)
    val version = if (OsConstants.S_ISDIR(stat.st_mode)) "dir" else
      "${stat.st_size}:${stat.st_mtime}:${stat.st_ctime}:${file.lastModified()}"
    return MessageDigest.getInstance("SHA-256").digest(
      "${file.path}\u0000${stat.st_dev}:${stat.st_ino}:$version".toByteArray())
  }

  @Synchronized
  internal fun exchange(
    context: Context,
    saved: Backup,
    current: File,
    origin: File?,
    unchanged: () -> Boolean,
  ) {
    val item = load(saved.id)
    check(!item.partial)
    val slot = File(bin, item.id)
    val data = File(slot, "data")
    val parent = checkNotNull(current.parent)
    val directory = Os.lstat(parent).st_ino
    val inode = Os.lstat(current.path).st_ino
    check(item.path == current.path && item.isDirectory == inspect(current))
    fun ready() = inspect(File(parent)) && Os.lstat(parent).st_ino == directory &&
      load(item.id) == item && snapshot(data, identity = true) == saved.signature
    check(ready())
    val displaced = if (origin == null) {
      checkNotNull(move(context, listOf(current.path), unchanged).singleOrNull())
    } else {
      transfer(current, origin, item.isDirectory, unchanged)
      null
    }
    try {
      transfer(data, current, item.isDirectory, ::ready)
    } catch (error: Exception) {
      if (!current.exists() && Os.lstat(parent).st_ino == directory) {
        if (displaced != null) restore(context, displaced)
        else if (origin != null) transfer(origin, current, item.isDirectory) { Os.lstat(origin.path).st_ino == inode }
      }
      throw error
    }
    val paths = mutableMapOf(data.path to current.path)
    if (origin != null) paths[current.path] = origin.path
    Tags.get(context).moved(paths)
    cleanup(slot, item)
  }

  internal fun canPurge(context: Context, item: TrashItem) =
    !item.partial || journal(context, item).baseFile.isFile

  @Synchronized
  fun delete(context: Context, item: TrashItem): Boolean = runCatching {
    check(load(item.id) == item)
    val slot = File(bin, item.id)
    val data = File(slot, "data")
    val entries = mutableListOf<File>()
    val tokens = mutableListOf<ByteArray>()
    val full = snapshot(data) { file ->
      entries.add(file)
      tokens.add(token(file))
    } == item.snapshot
    val log = journal(context, item)
    if (item.partial) {
      // deletion runs in reverse order, so only an unchanged prefix may remain
      DataInputStream(log.openRead().buffered()).use { input ->
        val saved = ByteArray(32)
        for (value in tokens) {
          input.readFully(saved)
          check(value.contentEquals(saved))
        }
      }
    } else {
      check(full)
      if (item.isDirectory) {
        val stream = log.startWrite()
        try {
          val out = stream.buffered()
          for (value in tokens) out.write(value)
          out.flush()
          log.finishWrite(stream)
        } catch (failure: Exception) {
          log.failWrite(stream)
          throw failure
        }
        check(File(slot, "purge").createNewFile())
      }
    }
    for (index in entries.indices.reversed()) {
      val file = entries[index]
      inspect(file)
      check(token(file).contentEquals(tokens[index]))
      check(file.delete())
    }
    check(!data.exists())
    if (item.isDirectory) log.delete()
    Tags.get(context).removed(listOf(data.path))
    cleanup(slot, item)
    true
  }.getOrDefault(false)

  internal fun original(path: String): File {
    val file = File(path)
    require(path.startsWith("${root.path}/") && !reserved(path))
    require(path == file.path && file.normalize() == file && '\u0000' !in path && '\\' !in path)
    require(file.canonicalFile == file)
    return file
  }

  private fun inspect(file: File): Boolean {
    val stat = Os.lstat(file.path)
    check(file.canonicalFile == file && stat.st_dev == Os.lstat(root.path).st_dev)
    if (OsConstants.S_ISDIR(stat.st_mode)) return true
    check(OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L)
    return false
  }

  internal fun signature(file: File) = snapshot(original(file.path), identity = true)

  // refuse permanent deletion if names, sizes or timestamps changed
  private fun snapshot(file: File, identity: Boolean = false, visit: ((File) -> Unit)? = null): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val pending = ArrayDeque<File>()
    pending.addLast(file)
    while (pending.isNotEmpty()) {
      val node = pending.removeLast()
      val directory = inspect(node)
      visit?.invoke(node)
      val relative = node.path.removePrefix(file.path)
      digest.update("$relative\u0000".toByteArray())
      if (identity) {
        check(!FileOperations.staging(node.path))
        val stat = Os.lstat(node.path)
        val modified = if (Build.VERSION.SDK_INT >= 27) stat.st_mtim.tv_nsec else node.lastModified()
        digest.update("${stat.st_dev}:${stat.st_ino}:${stat.st_mtime}:$modified\u0000".toByteArray())
        if (!directory && stat.st_size <= 256 * 1024) {
          val bytes = ByteArray(stat.st_size.toInt())
          DataInputStream(node.inputStream()).use {
            it.readFully(bytes)
            check(it.read() == -1)
          }
          digest.update(bytes)
        } else if (!directory) {
          // avoid reading a large file twice during a transfer
          val changed = if (Build.VERSION.SDK_INT >= 27) stat.st_ctim.tv_nsec else 0
          digest.update("${stat.st_ctime}:$changed\u0000".toByteArray())
        }
      }
      if (directory) {
        digest.update("dir\u0000".toByteArray())
        pending.addAll(checkNotNull(node.listFiles()).sortedBy { it.name })
      } else {
        digest.update("${node.length()}:${node.lastModified()}\u0000".toByteArray())
      }
    }
    return Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
  }

  private fun record(path: String, directory: Boolean, deleted: Long, snapshot: String): TrashItem {
    val fields = "$path\u0000$directory\u0000$deleted\u0000$snapshot"
    val digest = MessageDigest.getInstance("SHA-256").digest(fields.toByteArray())
    val id = Base64.encodeToString(digest, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    return TrashItem(id, path, directory, deleted, snapshot)
  }

  private fun load(id: String): TrashItem {
    require(key.matches(id))
    val slot = File(bin, id)
    check(inspect(bin) && inspect(slot))
    val contents = checkNotNull(slot.list()).toSet()
    val partial = "purge" in contents
    check(contents - "purge" == setOf("metadata", "data"))
    val item = read(slot)
    original(item.path)
    check(inspect(File(slot, "data")) == item.isDirectory)
    return if (partial) item.copy(partial = true) else item
  }

  private fun read(slot: File): TrashItem {
    val metadata = File(slot, "metadata")
    check(!inspect(metadata) && metadata.length() in 1L..16_384L)
    return DataInputStream(metadata.inputStream()).use { input ->
      check(input.readUTF() == format)
      val item = record(input.readUTF(), input.readBoolean(), input.readLong(), input.readUTF())
      check(item.id == slot.name && item.deleted > 0L && input.read() == -1)
      item
    }
  }

  internal fun transfer(source: File, target: File, directory: Boolean, unchanged: () -> Boolean = { true }) {
    // reserve the name exclusively before the same-volume rename
    check(if (directory) target.mkdir() else target.createNewFile())
    val reservation = Os.lstat(target.path)
    fun owned() = inspect(target) == directory && Os.lstat(target.path).st_ino == reservation.st_ino &&
      (if (directory) target.list()?.isEmpty() == true else target.length() == 0L)
    try {
      check(inspect(source) == directory && unchanged() && owned())
      Os.rename(source.path, target.path)
    } catch (error: Exception) {
      if (owned()) target.delete()
      throw error
    }
  }

  private fun cleanup(slot: File, item: TrashItem) {
    runCatching {
      check(inspect(slot) && read(slot) == item.copy(partial = false))
      val marker = File(slot, "purge")
      if (slot.list()?.toSet() == setOf("metadata", "purge") && !inspect(marker) && marker.length() == 0L)
        check(marker.delete())
      check(inspect(slot) && slot.list()?.singleOrNull() == "metadata")
      if (File(slot, "metadata").delete()) slot.delete()
    }
  }
}
