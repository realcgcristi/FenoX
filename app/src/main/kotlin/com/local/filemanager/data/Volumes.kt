package com.local.filemanager.data

import com.github.junrar.Archive
import com.github.junrar.ArchiveOptions
import com.github.junrar.exception.RarException
import com.github.junrar.exception.WrongPasswordException
import com.github.junrar.volume.FileVolume
import com.github.junrar.volume.VolumeManager
import com.local.filemanager.transfer.stamp
import java.io.File
import java.io.IOException
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.util.FileUtils

internal class ArchiveParts : IOException()
internal class ArchiveRar : IOException()

private fun identify(file: File): String {
  val suffix = Archives.suffix(file.name)
  if (suffix.isNotEmpty()) return suffix
  val data = ByteArray(512)
  val count = file.inputStream().use { it.read(data) }
  fun matches(vararg magic: Int) = count >= magic.size && magic.indices.all { data[it].toInt() and 255 == magic[it] }
  return when {
    matches(0x50, 0x4b, 3, 4) || matches(0x50, 0x4b, 5, 6) -> ".zip"
    matches(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c) -> ".7z"
    matches(0x52, 0x61, 0x72, 0x21, 0x1a, 7) -> ".rar"
    matches(0x1f, 0x8b) -> ".gz"
    matches(0xfd, 0x37, 0x7a, 0x58, 0x5a, 0) -> ".xz"
    matches(0x42, 0x5a, 0x68) -> ".bz2"
    count == 512 && String(data, 257, 5, Charsets.US_ASCII) == "ustar" -> ".tar"
    else -> throw IOException()
  }
}

private fun numbered(file: File): List<File> {
  val files = FileUtils.getAllSortedNumberedSplitFiles(file).toList()
  val prefix = file.nameWithoutExtension
  if (files.size !in 1..256 || files.withIndex().any { (index, part) ->
      part.name != "$prefix.${(index + 1).toString().padStart(3, '0')}"
    }) throw ArchiveParts()
  return files
}

private val rarPart = Regex("""(?i)(.*\.part)([0-9]+)(\.rar)""")

internal fun rarLeader(file: File): File {
  val part = rarPart.matchEntire(file.name) ?: return file
  val digits = part.groupValues[2]
  val number = digits.toIntOrNull()?.takeIf { it in 2..256 } ?: return file
  fun sibling(index: Int) = File(file.parentFile, part.groupValues[1] + index.toString().padStart(digits.length, '0') + part.groupValues[3])
  for (i in 1 until number) if (!sibling(i).isFile) return file
  return sibling(1)
}

private fun rar(file: File): List<File> {
  val part = rarPart.matchEntire(file.name)
  if (part != null && part.groupValues[2].toIntOrNull() != 1) throw ArchiveParts()
  return buildList {
    add(file)
    for (index in 2..257) {
      val name = if (part == null) file.nameWithoutExtension + ".r" + (index - 2).toString().padStart(2, '0')
        else part.groupValues[1] + index.toString().padStart(part.groupValues[2].length, '0') + part.groupValues[3]
      val next = File(file.parentFile, name)
      if (!next.exists()) break
      if (index > 256) throw ArchiveParts()
      add(next)
    }
  }
}

internal class Volumes(val file: File) {
  val type = identify(file)
  val parts = when (type) {
    ".rar" -> rar(file)
    ".7z.001", ".zip.001" -> numbered(file)
    ".zip", ".jar" -> {
      if (file.name.endsWith(".001")) throw ArchiveParts()
      ZipFile(file).use { if (it.isSplitArchive) it.splitZipFiles else listOf(file) }
    }
    else -> listOf(file)
  }
  private val stamps = parts.map {
    if (it.parentFile != file.parentFile || it.canonicalFile != it || !it.isFile ||
      FileOperations.staging(it.path) || Trash.reserved(it.path)) throw ArchiveParts()
    stamp(it.path) ?: throw ArchiveChanged()
  }

  fun unchanged() {
    if (parts.indices.any { stamp(parts[it].path) != stamps[it] || parts[it].canonicalFile != parts[it] }) throw ArchiveChanged()
    if (type.endsWith(".001") && numbered(file) != parts) throw ArchiveChanged()
  }

  fun rar(
    password: CharArray?, budget: Long, checkpoint: () -> Unit,
    entry: (String, Boolean, Long) -> String?,
    consume: (String, Long, Long, (ByteArray) -> Int) -> Unit,
  ) {
    val options = ArchiveOptions.builder().maxDictionarySize(budget).apply {
      if (password != null) this.password(password)
    }.build()
    var continuation: String? = null
    try {
      for (index in parts.indices) {
        checkpoint()
        var position = index
        val volumes = VolumeManager { archive, last ->
          if (last != null) position++
          val next = parts.getOrNull(position) ?: throw ArchiveParts()
          if (next.canonicalFile != next || stamp(next.path) != stamps[position]) throw ArchiveChanged()
          FileVolume(archive, next)
        }
        Archive(volumes, options).use { archive ->
          if (archive.hasBrokenHeaders()) throw ArchiveRar()
          if (archive.isPasswordProtected && password == null) throw ArchiveLocked(false)
          if (parts.size > 1 && archive.mainHeader?.isMultiVolume != true) throw ArchiveParts()
          if (index > 0 && archive.mainHeader?.isFirstVolume == true) throw ArchiveParts()
          val files = archive.fileHeaders
          if (files.size > 50_000 || files.isEmpty() && parts.size > 1) throw ArchiveRar()
          for (item in files) {
            checkpoint()
            val name = item.fileName.replace('\\', '/')
            if (item.isSplitBefore != (continuation != null) || item.isSplitBefore && name != continuation) throw ArchiveParts()
            continuation = if (item.isSplitAfter) name else null
            if (item.isSplitBefore) continue
            val bytes = item.fullUnpackSize
            if (bytes < 0 || item.isUnpSizeUnknown) throw ArchiveRar()
            val path = entry(name, item.isDirectory, bytes) ?: continue
            archive.getInputStream(item).use { stream -> consume(path, bytes, -1, stream::read) }
          }
        }
      }
      if (continuation != null) throw ArchiveParts()
    } catch (error: Exception) {
      val cause = generateSequence<Throwable>(error) { it.cause }.take(8)
      if (cause.any { it is WrongPasswordException }) throw ArchiveLocked(password != null)
      if (cause.any { it is RarException }) throw ArchiveRar()
      throw error
    }
  }
}
