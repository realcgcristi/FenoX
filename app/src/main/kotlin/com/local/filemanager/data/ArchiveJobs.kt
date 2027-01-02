package com.local.filemanager.data

import android.system.Os
import android.system.OsConstants
import com.local.filemanager.transfer.TransferService
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import org.json.JSONObject
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.lingala.zip4j.io.outputstream.ZipOutputStream as ZipWriter
import net.lingala.zip4j.model.enums.CompressionLevel
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZMethodConfiguration

internal class ArchiveSource(val file: File, val name: String) {
  private val identity = Os.lstat(file.path)
  val folder = OsConstants.S_ISDIR(identity.st_mode)
  val size = if (folder) 0 else identity.st_size

  init {
    check((folder || OsConstants.S_ISREG(identity.st_mode)) && file.canonicalFile == file)
    check(!Trash.reserved(file.path) && !FileOperations.staging(file.path) && !TransferService.inUse(file.path))
  }

  fun unchanged() {
    check(file.canonicalFile == file && Os.lstat(file.path).stamp() == identity.stamp())
  }

  fun read(buffer: ByteArray, checkpoint: () -> Unit, send: (Int) -> Unit) {
    checkpoint()
    unchanged()
    if (folder) return
    file.inputStream().use { source ->
      check(Os.fstat(source.fd).stamp() == identity.stamp())
      var done = 0L
      while (true) {
        checkpoint()
        val n = source.read(buffer)
        if (n < 0) break
        done += n
        check(done <= size)
        send(n)
      }
      check(done == size)
    }
    unchanged()
  }
}

internal class ArchiveJobs(
  private val repo: FileRepository,
  private val parent: File,
  private val status: (String) -> Unit,
) {
  private val buffer = ByteArray(65536)
  private fun validate(file: File) {
    require(repo.hasStorageAccess() && file.startsWith(repo.root) && file != repo.root)
    require(file.canonicalFile == file && FileOperations.isValidName(file.name))
    require(parent.startsWith(repo.root) && parent.canonicalFile == parent && parent.isDirectory &&
      !FileOperations.staging(parent.path) && !Trash.reserved(parent.path))
  }

  suspend fun unpack(source: File, output: File): File {
    validate(source)
    val task = currentCoroutineContext()
    val book = Archives.read(source) { task.ensureActive() }
    check(!output.exists() && output.parentFile == parent)
    status(source.name)
    Archives.extract(book, java.util.BitSet(), output, { task.ensureActive() }, wrap = true)
    return output
  }

  suspend fun pack(
    files: List<File>, format: String, name: String, password: CharArray?, part: Long = 0, level: Int = 5,
  ): File {
    require(password == null || format == ".fxv" || format == ".zip")
    require(files.isNotEmpty())
    val task = currentCoroutineContext()
    val inputs = ArrayList<ArchiveSource>()
    val names = mutableSetOf<String>()
    var budget = 8 * 1024 * 1024
    fun visit(file: File, path: String, depth: Int) {
      task.ensureActive()
      budget -= path.length
      require(depth <= 64 && path.length <= 4096 && budget >= 0 && inputs.size < 50_000 && names.add(path))
      validate(file)
      val source = ArchiveSource(file, path)
      inputs.add(source)
      if (source.folder) {
        require(!parent.startsWith(file))
        for (child in checkNotNull(file.listFiles())) visit(child, "$path/${child.name}", depth + 1)
      }
    }
    val roots = FileOperations.Names()
    for (file in files) visit(file, roots.reserve(file.name, file.isDirectory), 1)
    fun write(target: File) {
      status(name + format)
      when (format) {
        ".fxv" -> target.outputStream().use { Portable.write(it, requireNotNull(password), inputs) { task.ensureActive() } }
        ".zip" -> ZipWriter(target.outputStream().buffered(), password).use { zip ->
          val compression = CompressionLevel.values().first { it.level == level }
          for (input in inputs) {
            task.ensureActive()
            status(input.name)
            val path = if (input.folder) input.name + "/" else input.name
            val options = FileOperations.zipParameters(input.file, path, input.folder, password != null)
            options.compressionLevel = compression
            zip.putNextEntry(options)
            input.read(buffer, { task.ensureActive() }) { zip.write(buffer, 0, it) }
            zip.closeEntry()
          }
        }
        ".7z" -> SevenZOutputFile(target).use { zip ->
          zip.setContentMethods(listOf(SevenZMethodConfiguration(SevenZMethod.LZMA2, 1 shl 20)))
          for (source in inputs) {
            task.ensureActive()
            status(source.name)
            zip.putArchiveEntry(zip.createArchiveEntry(source.file, source.name))
            source.read(buffer, { task.ensureActive() }) { zip.write(buffer, 0, it) }
            zip.closeArchiveEntry()
          }
        }
        else -> ArchiveFormats.write(target, format, inputs) { task.ensureActive() }
      }
      inputs.forEach { it.unchanged() }
      task.ensureActive()
    }
    if (part > 0) {
      require((format == ".7z" || format == ".zip") && FileOperations.isValidName(name + format))
      return Archives.save(parent, name, true) { stage ->
        val file = File(stage, name + format)
        check(file.createNewFile())
        write(file)
        divide(file, stage, part) { task.ensureActive() }
        check(file.delete())
      }
    }
    return Archives.save(parent, name + format, write = ::write)
  }

  // zip4j treats every sibling beginning with "name.zip." as a volume
  private fun checksum(name: String) = if (name.endsWith(".zip", true) || name.endsWith(".7z", true))
    "SHA256-$name.txt" else "$name.sha256"

  private fun manifest(directory: File, name: String): File {
    val key = MessageDigest.getInstance("SHA-256").digest(name.toByteArray()).toHexString().take(24)
    return File(directory, "FenoX-$key.parts.json")
  }

  fun verifiable(first: File): Boolean {
    val name = first.nameWithoutExtension
    val directory = requireNotNull(first.parentFile)
    return manifest(directory, name).exists() || File(directory, checksum(name)).exists()
  }

  private fun divide(file: File, directory: File, part: Long, checkpoint: () -> Unit) {
    val identity = Os.lstat(file.path)
    require(file.canonicalFile == file && OsConstants.S_ISREG(identity.st_mode))
    require(part in 1..8192L * 1024 * 1024 && identity.st_size in 1..part * 256 && FileOperations.isValidName(checksum(file.name)))
    val digest = MessageDigest.getInstance("SHA-256")
    var index = 0
    var remaining = identity.st_size
    file.inputStream().use { source ->
      check(Os.fstat(source.fd).stamp() == identity.stamp())
      while (remaining > 0) {
        val target = File(directory, file.name + "." + (++index).toString().padStart(3, '0'))
        status(target.name)
        check(target.createNewFile())
        target.outputStream().use { out ->
          var left = minOf(part, remaining)
          while (left > 0) {
            checkpoint()
            val n = source.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            check(n > 0)
            out.write(buffer, 0, n)
            digest.update(buffer, 0, n)
            remaining -= n
            left -= n
          }
          out.fd.sync()
        }
      }
      check(source.read() < 0 && Os.fstat(source.fd).stamp() == identity.stamp())
    }
    val hash = File(directory, checksum(file.name))
    check(hash.createNewFile())
    val hex = digest.digest().toHexString()
    hash.writeText(hex + "  " + file.name + "\n")
    val record = manifest(directory, file.name)
    check(record.createNewFile())
    record.writeText(JSONObject().put("name", file.name).put("bytes", identity.st_size)
      .put("parts", index).put("partBytes", part).put("sha256", hex).toString())
    checkpoint()
  }

  suspend fun split(file: File, part: Long): File {
    val task = currentCoroutineContext()
    validate(file)
    val source = ArchiveSource(file, file.name)
    require(!source.folder)
    return Archives.save(parent, file.name + ".parts", true) { stage ->
      divide(file, stage, part) { task.ensureActive() }
      source.unchanged()
    }
  }

  suspend fun join(first: File, unchecked: Boolean = false): File {
    val task = currentCoroutineContext()
    validate(first)
    require(first.extension == "001")
    val name = first.nameWithoutExtension
    val directory = requireNotNull(first.parentFile)
    val files = checkNotNull(directory.listFiles()).filter {
      it.nameWithoutExtension == name && it.extension.length == 3 && it.extension.all(Char::isDigit)
    }.sortedBy { it.name }
    require(files.size in 1..256 && files.first() == first)
    val sources = files.mapIndexed { i, file ->
      if (file.extension.toInt() != i + 1) throw ArchiveParts()
      ArchiveSource(file, file.name).also { require(!it.folder) }
    }
    val hash = File(directory, checksum(name))
    val checksum = if (hash.exists()) {
      check(hash.canonicalFile == hash && hash.isFile && hash.length() in 64..512)
      DataInputStream(hash.inputStream()).use { input ->
        String(ByteArray(64).also(input::readFully), Charsets.US_ASCII)
      }
    } else null
    val record = manifest(directory, name)
    val expected = if (record.exists()) {
      val source = ArchiveSource(record, record.name)
      if (source.size !in 1..4096) throw ArchiveParts()
      val info = JSONObject(record.readText())
      source.unchanged()
      val width = info.getLong("partBytes")
      if (info.getString("name") != name || width !in 1..8192L * 1024 * 1024 ||
        sources.size != info.getInt("parts") || sources.dropLast(1).any { it.size != width } ||
        sources.last().size !in 1..width || sources.sumOf { it.size } != info.getLong("bytes")) throw ArchiveParts()
      info.getString("sha256").also { if (checksum != null && !it.equals(checksum, true)) throw ArchiveParts() }
    } else checksum
    if (expected == null && !unchecked) throw ArchiveParts()
    val digest = MessageDigest.getInstance("SHA-256")
    return Archives.save(parent, name) { output ->
      output.outputStream().use { out ->
        for (part in sources) {
          status(part.name)
          part.read(buffer, { task.ensureActive() }) {
            digest.update(buffer, 0, it)
            out.write(buffer, 0, it)
          }
        }
        out.fd.sync()
      }
      sources.forEach { it.unchanged() }
      if (expected != null && !digest.digest().toHexString().equals(expected, true)) throw ArchiveParts()
      task.ensureActive()
    }
  }

  suspend fun recover(file: File): Pair<File, Int> {
    validate(file)
    val task = currentCoroutineContext()
    val source = ArchiveSource(file, file.name)
    val names = mutableSetOf<String>()
    val scratch = File.createTempFile("salvage", ".part", Archives.scratch(repo.context.cacheDir))
    var recovered = 0
    try {
      val saved = Archives.save(parent, file.nameWithoutExtension + ".recovered.zip") { stage ->
        ZipOutputStream(stage.outputStream().buffered()).use { out ->
          var remaining = minOf(parent.usableSpace, scratch.parentFile!!.usableSpace) - 16L * 1024 * 1024
          var budget = 8 * 1024 * 1024
          fun copy(entry: ZipEntry, input: InputStream): Boolean {
            val name = entry.name
            budget -= name.length
            require(name.length <= 4096 && budget >= 0)
            status(name)
            val checksum = CRC32()
            // wait for both the size and crc before committing a member
            scratch.outputStream().use { temp ->
              while (true) {
                task.ensureActive()
                val count = try { input.read(buffer) } catch (_: IOException) { return false }
                if (count < 0) break
                remaining -= count
                if (remaining < 0) throw ArchiveSpace()
                temp.write(buffer, 0, count)
                checksum.update(buffer, 0, count)
              }
            }
            if (entry.isDirectory || entry.crc != checksum.value || entry.size != scratch.length()) return true
            val pieces = name.split('/')
            if (pieces.size > 64 || !pieces.all(FileOperations::isValidName) || !names.add(name)) return true
            out.putNextEntry(ZipEntry(name))
            scratch.inputStream().use { chunk ->
              while (true) {
                task.ensureActive()
                val n = chunk.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
              }
            }
            out.closeEntry()
            recovered++
            return true
          }
          val index = try { ZipFile(file) } catch (_: IOException) { null }
          if (index != null) index.use { zip ->
            require(zip.size() <= 50000)
            for (entry in zip.entries()) {
              task.ensureActive()
              if (entry.isDirectory) continue
              val stream = try { zip.getInputStream(entry) } catch (_: IOException) { continue }
              stream?.use { copy(entry, it) }
            }
          } else ZipInputStream(file.inputStream().buffered()).use { stream ->
            for (i in 1..50000) {
              task.ensureActive()
              val entry = try { stream.nextEntry } catch (_: IOException) { break }
              if (entry == null || !copy(entry, stream)) break
            }
          }
        }
        check(recovered > 0)
        source.unchanged()
        task.ensureActive()
      }
      return saved to recovered
    } finally {
      scratch.delete()
    }
  }
}
