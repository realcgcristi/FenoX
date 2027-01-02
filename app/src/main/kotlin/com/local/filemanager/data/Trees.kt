package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*

internal fun File.ordinary(root: File) = startsWith(root) && canonicalFile == this &&
  !Trash.reserved(path) && !FileOperations.staging(path)

internal suspend fun visibleFiles(root: File, base: File, progress: (String) -> Unit): List<File> {
  check(base.ordinary(root) && base.isDirectory)
  val task = currentCoroutineContext()
  val result = ArrayList<File>()
  val pending = ArrayDeque<File>()
  pending.add(base)
  while (pending.isNotEmpty()) {
    task.ensureActive()
    val folder = pending.removeFirst()
    for (child in checkNotNull(folder.listFiles())) {
      task.ensureActive()
      if (child.isHidden || !child.ordinary(root)) continue
      if (folder.parentFile == root && folder.name == "Android" && child.name in setOf("data", "obb")) continue
      if (child.isDirectory) pending.add(child)
      else if (child.isFile) {
        result.add(child)
        if (result.size % 128 == 0) progress(result.size.toString())
      }
    }
  }
  return result
}

private class Tree(val dir: File, val digest: String, val size: Long, val count: Int)

internal suspend fun twins(root: File, base: File, progress: (String) -> Unit): List<List<File>> {
  val task = currentCoroutineContext()
  val matches = mutableMapOf<String, MutableList<Tree>>()
  val buf = ByteArray(128 * 1024)
  var scanned = 0
  fun digest(file: File): ByteArray {
    check(!TransferService.inUse(file.path))
    val before = checkNotNull(stamp(file.path))
    val hash = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      while (true) {
        task.ensureActive()
        val n = input.read(buf)
        if (n < 0) break
        hash.update(buf, 0, n)
      }
    }
    check(before == stamp(file.path))
    return hash.digest()
  }
  fun walk(dir: File, depth: Int): Tree? {
    task.ensureActive()
    if (depth > 96 || !dir.ordinary(root)) return null
    val paths = dir.listFiles()?.sortedBy(File::getName) ?: return null
    val hash = MessageDigest.getInstance("SHA-256")
    var complete = true
    var size = 0L
    var count = 0
    for (file in paths) {
      task.ensureActive()
      if (file.isHidden) { complete = false; continue }
      try {
        check(file.ordinary(root))
        hash.update(file.name.toByteArray())
        hash.update(0.toByte())
        if (file.isDirectory) {
          val nested = checkNotNull(walk(file, depth + 1))
          hash.update(1.toByte())
          hash.update(nested.digest.toByteArray())
          size += nested.size
          count += nested.count
        } else {
          check(file.isFile)
          if (scanned++ % 16 == 0) progress(file.name)
          hash.update(2.toByte())
          hash.update(digest(file))
          size += file.length()
          count++
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { complete = false }
    }
    if (!complete) return null
    val key = android.util.Base64.encodeToString(hash.digest(), android.util.Base64.NO_WRAP)
    val tree = Tree(dir, key, size, count)
    if (count != 0 && dir != base) matches.getOrPut(key) { mutableListOf() }.add(tree)
    return tree
  }
  walk(base, 0)
  return matches.values.filter { it.size > 1 }.sortedByDescending { it.first().size }
    .map { group -> group.map { it.dir } }
}

internal fun makeTemplate(context: Context, parent: File, name: String, body: String,
  contents: Map<String, String> = emptyMap()): File {
  val root = FileRepository(context).root
  require(parent.ordinary(root) && parent.isDirectory && FileOperations.isValidName(name))
  val target = File(parent, name)
  require(target.ordinary(root) && !target.exists() && !TransferService.inUse(target.path))
  val entries = templatePaths(body)
  val created = java.time.LocalDate.now().toString()
  fun expand(text: String) = text.replace("{date}", created).replace("{name}", name)
  val expanded = templatePaths(entries.joinToString("\n") { expand(it) })
  check(expanded.size == entries.size)
  val owned = mutableMapOf<File, String?>()
  var budget = 128L * 1024 * 1024
  val staging = File(parent, ".fenox-" + java.util.UUID.randomUUID())
  val made = mutableListOf<File>()
  check(staging.mkdir())
  try {
    for ((index, entry) in expanded.withIndex()) {
      val file = File(staging, entry)
      val folder = if (entry.endsWith('/')) file else checkNotNull(file.parentFile)
      var ancestor = staging
      if (folder != staging) for (component in folder.relativeTo(staging).path.split('/')) {
        ancestor = File(ancestor, component)
        check(ancestor.canonicalFile == ancestor)
        if (ancestor !in made) { check(ancestor.mkdir()); made.add(ancestor) }
      }
      if (file != folder) {
        check(file.createNewFile())
        owned[file] = stamp(file.path, true)
        made.add(file)
        val spec = contents[entries[index]] ?: continue
        val source = if (spec.startsWith("uri:")) {
          val uri = android.net.Uri.parse(spec.drop(4))
          require(uri.scheme == "content")
          checkNotNull(context.contentResolver.openInputStream(uri))
        } else expand(spec.removePrefix("text:")).byteInputStream()
        source.use { input ->
          file.outputStream().use { output ->
            val bytes = ByteArray(65536)
            while (true) {
              val n = input.read(bytes)
              if (n < 0) break
              budget -= n
              check(n > 0 && budget >= 0)
              output.write(bytes, 0, n)
            }
            output.fd.sync()
          }
        }
        check(stamp(file.path, true) == owned[file])
      }
    }
    Trash.transfer(staging, target, true) { parent.ordinary(root) && staging.canonicalFile == staging }
  } catch (e: Exception) {
    for (item in made.asReversed()) if (item.canonicalFile == item && (item.isDirectory || owned[item] != null && stamp(item.path, true) == owned[item])) item.delete()
    staging.delete()
    throw e
  }
  FileRepository(context).notifyFilesChanged(expanded.filterNot { it.endsWith('/') }.map { File(target, it).path })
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
