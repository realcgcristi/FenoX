package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*

internal fun File.ordinary(root: File) = startsWith(root) && canonicalFile == this &&
  !Trash.reserved(path) && !FileOperations.staging(path)

internal fun makeTemplate(context: Context, parent: File, name: String, body: String): File {
  val root = FileRepository(context).root
  require(parent.ordinary(root) && parent.isDirectory && FileOperations.isValidName(name))
  val target = File(parent, name)
  require(target.ordinary(root) && !target.exists() && !TransferService.inUse(target.path))
  val entries = templatePaths(body)
  val staging = File(parent, ".fenox-" + java.util.UUID.randomUUID())
  val made = mutableListOf<File>()
  check(staging.mkdir())
  try {
    for (entry in entries) {
      val file = File(staging, entry)
      val folder = if (entry.endsWith('/')) file else checkNotNull(file.parentFile)
      var ancestor = staging
      if (folder != staging) for (component in folder.relativeTo(staging).path.split('/')) {
        ancestor = File(ancestor, component)
        check(ancestor.canonicalFile == ancestor)
        if (ancestor !in made) { check(ancestor.mkdir()); made.add(ancestor) }
      }
      if (file != folder) { check(file.createNewFile()); made.add(file) }
    }
    Trash.transfer(staging, target, true) { parent.ordinary(root) && staging.canonicalFile == staging }
  } catch (e: Exception) {
    for (item in made.asReversed()) if (item.canonicalFile == item && (item.isDirectory || item.length() == 0L)) item.delete()
    staging.delete()
    throw e
  }
  TransferService.changed()
  return target
}

internal fun templatePaths(body: String): List<String> {
  val paths = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
  val names = mutableSetOf<String>()
  require(paths.size in 1..512)
  for (entry in paths) {
    val parts = entry.removeSuffix("/").split('/')
    require(parts.size <= 32 && parts.all { it != "." && it != ".." && FileOperations.isValidName(it) && !it.startsWith(".fenox-") })
    require(names.add(entry.removeSuffix("/").lowercase()))
  }
  return paths
}
