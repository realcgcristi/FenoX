package com.local.filemanager.data

import com.local.filemanager.transfer.stamp
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.BitSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.utils.MultiReadOnlySeekableByteChannel
import org.tukaani.xz.XZInputStream

internal class ArchiveItem(val path: String, val folder: Boolean, var size: Long = 0) {
  val name = path.substringAfterLast('/')
  val children: MutableList<ArchiveItem> = ArrayList()
  var start = 0
  var end = 0
  fun checked(selected: BitSet) = end > start && selected.nextClearBit(start) >= end
}

internal class ArchiveIndex(
  val file: File,
  val items: Map<String, ArchiveItem>,
  val leaves: List<ArchiveItem>,
  val modified: Long,
  val size: Long,
  val volumes: Volumes,
) {
  fun unchanged() {
    if (!file.isFile || file.lastModified() != modified || file.length() != size) throw ArchiveChanged()
    volumes.unchanged()
  }

  val single = items.getValue("").children.singleOrNull()?.takeUnless { it.name.startsWith('.') }

  fun destination(parent: File): File {
    single?.let { return FileOperations.uniqueDestination(parent, it.name, it.folder) }
    val name = file.name.dropLast(Archives.suffix(file.name).length).trim().takeIf {
      FileOperations.isValidName(it) && !it.startsWith('.')
    } ?: "Archive"
    return FileOperations.uniqueDestination(parent, name, true)
  }
}

internal class ArchiveSpace : IOException()
internal class ArchiveChanged : IOException()
internal class ArchiveConflict : IOException()
internal class ArchiveLocked(val wrong: Boolean) : IOException()

internal object Archives {
  private val extensions = listOf(
    ".tar.gz", ".tar.bz2", ".tar.xz", ".tar", ".tgz", ".tbz", ".tbz2", ".txz",
    ".zip", ".jar", ".aar", ".apks", ".apkm", ".xapk", ".fxv", ".7z", ".gz", ".bz2", ".xz", ".rar", ".7z.001", ".zip.001",
  ) + ArchiveFormats.extensions
  private val partial = ConcurrentHashMap.newKeySet<String>()
  const val previewLimit = 32L * 1024 * 1024
  private const val memory = 48 * 1024
  private const val reserve = 16L * 1024 * 1024

  fun staging(path: String) = partial.isNotEmpty() && partial.any { path.equals(it, true) || path.startsWith("$it/", true) }

  private var cleared = false

  @Synchronized
  fun scratch(cache: File): File {
    val directory = File(cache.canonicalFile, "archive-members")
    check(directory.canonicalFile == directory && (directory.isDirectory || directory.mkdir()))
    if (!cleared) {
      directory.listFiles()?.forEach { old ->
        if (old.canonicalFile == old && old.name.startsWith("inner-")) {
          old.listFiles()?.forEach { it.delete() }
          old.delete()
        } else if (old.name.startsWith("salvage") && old.name.endsWith(".part")) old.delete()
      }
      cleared = true
    }
    return directory
  }

  fun save(parent: File, name: String, directory: Boolean = false, write: (File) -> Unit): File {
    require(parent.canonicalFile == parent && parent.isDirectory && FileOperations.isValidName(name))
    val target = FileOperations.uniqueDestination(parent, name, directory)
    val stage = File(parent, ".fenox-${UUID.randomUUID()}.part")
    val identity = stamp(parent.path, true) ?: throw ArchiveChanged()
    check(if (directory) stage.mkdir() else stage.createNewFile())
    val owner = stamp(stage.path, true) ?: throw ArchiveChanged()
    fun owned() = stage.canonicalFile == stage && stamp(stage.path, true) == owner &&
      parent.canonicalFile == parent && stamp(parent.path, true) == identity
    var committed = false
    partial.add(stage.path)
    try {
      write(stage)
      Trash.transfer(stage, target, directory, ::owned)
      committed = true
      return target
    } finally {
      if (!committed) runCatching {
        if (owned()) {
          if (directory) stage.listFiles()?.forEach { it.delete() }
          stage.delete()
        }
      }
      partial.remove(stage.path)
    }
  }

  fun suffix(name: String): String = extensions.firstOrNull { name.endsWith(it, true) }.orEmpty()

  fun read(file: File, password: CharArray? = null, checkpoint: () -> Unit): ArchiveIndex {
    checkpoint()
    val modified = file.lastModified()
    val size = file.length()
    val volumes = Volumes(file)
    val root = ArchiveItem("", true)
    val items = hashMapOf("" to root)
    val leaves = ArrayList<ArchiveItem>()
    var budget = 8 * 1024 * 1024

    fun add(path: String, folder: Boolean, bytes: Long): ArchiveItem {
      items[path]?.let {
        require(folder && it.folder)
        return it
      }
      budget -= path.length
      require(budget >= 0 && items.size <= 50_000)
      val parent = add(path.substringBeforeLast('/', ""), true, 0)
      val child = ArchiveItem(path, folder, bytes)
      items[path] = child
      parent.children.add(child)
      return child
    }

    walk(volumes, password, checkpoint, { path, folder, bytes ->
      add(path, folder, bytes)
      false
    }, verify = true)
    val order = compareByDescending<ArchiveItem> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    // contiguous ranges let the picker select nested folders without copying every path
    fun index(item: ArchiveItem) {
      checkpoint()
      item.start = leaves.size
      if (item.children.isEmpty() && item !== root) leaves.add(item)
      item.children.sortWith(order)
      for (child in item.children) {
        index(child)
        item.size = Math.addExact(item.size, child.size)
      }
      item.end = leaves.size
    }
    index(root)
    return ArchiveIndex(file, items, leaves, modified, size, volumes).also { it.unchanged() }
  }

  fun test(
    book: ArchiveIndex,
    password: CharArray?,
    checkpoint: () -> Unit,
    progress: (String, Long, Long) -> Unit,
  ) {
    book.unchanged()
    val pending = book.leaves.associateByTo(HashMap()) { it.path }
    val total = book.items.getValue("").size
    val buffer = ByteArray(64 * 1024)
    var done = 0L
    walk(book.volumes, password, checkpoint, { path, folder, bytes ->
      val item = book.items[path] ?: throw ArchiveChanged()
      if (folder != item.folder || !folder && bytes != item.size) throw ArchiveChanged()
      if (pending.remove(path) == null && !folder) throw ArchiveChanged()
      !folder
    }) { path, size, crc, read ->
      progress(path, done, total)
      write(null, size, crc, read, checkpoint, buffer, Long.MAX_VALUE) { n ->
        done = Math.addExact(done, n.toLong())
        progress(path, done, total)
      }
    }
    checkpoint()
    book.unchanged()
    if (pending.isNotEmpty() || total >= 0 && done != total) throw ArchiveChanged()
  }

  internal fun hashes(
    book: ArchiveIndex, paths: Set<String>, password: CharArray?, checkpoint: () -> Unit,
  ): Map<String, ByteArray> {
    book.unchanged()
    val result = hashMapOf<String, ByteArray>()
    val buffer = ByteArray(64 * 1024)
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    walk(book.volumes, password, checkpoint, { path, folder, size ->
      !folder && path in paths && size in 0..previewLimit && book.items[path]?.size == size
    }) { path, size, crc, read ->
      write(null, size, crc, read, checkpoint, buffer, previewLimit) { digest.update(buffer, 0, it) }
      result[path] = digest.digest()
    }
    book.unchanged()
    return result
  }

  fun preview(book: ArchiveIndex, path: String, output: File, password: CharArray?, checkpoint: () -> Unit) {
    require(book.items.getValue(path).size in 0..previewLimit)
    member(book, path, output, password, checkpoint)
  }

  fun member(book: ArchiveIndex, path: String, output: File, password: CharArray?, checkpoint: () -> Unit) {
    val item = book.items.getValue(path)
    require(!item.folder && item.size >= 0)
    book.unchanged()
    val available = requireNotNull(output.parentFile).usableSpace - reserve
    if (item.size > available) throw ArchiveSpace()
    var found = false
    walk(book.volumes, password, checkpoint, { name, folder, size ->
      if (name == path && (found || folder || size != item.size)) throw ArchiveChanged()
      name == path
    }) { _, size, crc, read ->
      found = true
      write(output, size, crc, read, checkpoint, ByteArray(64 * 1024), available)
    }
    if (!found) throw ArchiveChanged()
    book.unchanged()
  }

  fun search(book: ArchiveIndex, term: String, partial: (Int) -> Unit, checkpoint: () -> Unit): Pair<String, String>? {
    var budget = 4L * 1024 * 1024
    var candidates = 128
    var match: Pair<String, String>? = null
    var skipped = 0
    if (book.leaves.any { it.size < 0 } || book.leaves.sumOf { it.size.coerceAtMost(67108865) } > 67108864) {
      val count = book.leaves.count { com.local.filemanager.ui.editor.editable(it.name) }
      if (count > 0) partial(count)
      return null
    }
    book.unchanged()
    walk(book.volumes, null, checkpoint, { name, folder, size ->
      val eligible = match == null && !folder && size != 0L && com.local.filemanager.ui.editor.editable(name.substringAfterLast('/'))
      val fits = size in 1..minOf(budget, 524288L) && candidates > 0
      if (eligible && !fits) skipped++
      eligible && fits
    }) { path, size, crc, read ->
      candidates--
      budget -= size
      val bytes = java.io.ByteArrayOutputStream(size.toInt())
      write(null, size, crc, { buffer ->
        read(buffer).also { n -> if (n > 0 && n <= size - bytes.size()) bytes.write(buffer, 0, n) }
      }, checkpoint, ByteArray(16384), size)
      val text = bytes.toString("UTF-8")
      val at = text.indexOf(term, ignoreCase = true)
      if (at >= 0 && '\u0000' !in text) {
        val excerpt = text.substring(maxOf(0, at - 24), minOf(text.length, at + term.length + 60))
        match = path to path + " · " + excerpt.replace('\n', ' ').replace('\r', ' ').trim()
      }
    }
    book.unchanged()
    if (skipped > 0) partial(skipped)
    return match
  }

  fun extract(
    book: ArchiveIndex,
    selected: BitSet,
    target: File,
    checkpoint: () -> Unit,
    password: CharArray? = null,
    progress: (String, Long, Long) -> Unit = { _, _, _ -> },
    wrap: Boolean = false,
    names: Map<String, String> = emptyMap(),
  ) {
    book.unchanged()
    val parent = requireNotNull(target.parentFile)
    require(parent.isDirectory && FileOperations.isValidName(target.name) && !target.name.startsWith('.'))
    if (target.exists()) throw ArchiveConflict()
    val remaining = book.leaves.filter { selected.isEmpty || selected[it.start] }.associateByTo(HashMap()) { it.path }
    fun output(path: String) = names[path] ?: path
    if (names.isNotEmpty()) {
      val keys = hashSetOf<String>()
      for (item in remaining.values) {
        val path = output(item.path)
        require(path.split('/').all(FileOperations::isValidName) && keys.add(path.lowercase()))
        require(path.count { it == '/' } == item.path.count { it == '/' })
      }
    }
    val total = remaining.values.sumOf { it.size }
    val available = parent.usableSpace - reserve
    if (total > available) throw ArchiveSpace()
    val stage = File(parent, ".fenox-${UUID.randomUUID()}.part")
    val created = ArrayList<File>()
    val buffer = ByteArray(64 * 1024)
    var done = 0L
    var committed = false
    partial.add(stage.path)
    try {
      check(stage.mkdir())
      created += stage
      val root = stage.canonicalFile
      require(root.parentFile == parent.canonicalFile)
      fun directory(folder: File) {
        if (folder == stage) return
        if (!folder.exists()) {
          directory(requireNotNull(folder.parentFile))
          check(folder.canonicalFile.startsWith(root) && folder.mkdir())
          created += folder
        }
        check(folder.isDirectory && folder.canonicalFile.startsWith(root))
      }
      walk(book.volumes, password, checkpoint, { path, folder, bytes ->
        val item = book.items[path] ?: throw ArchiveChanged()
        if (folder != item.folder || !folder && bytes != item.size) throw ArchiveChanged()
        val wanted = remaining.remove(path) != null
        if (wanted && folder) directory(File(stage, output(path)))
        wanted && !folder
      }) { path, size, crc, read ->
        val output = File(stage, output(path))
        directory(requireNotNull(output.parentFile))
        check(output.canonicalFile.startsWith(root) && output.createNewFile())
        created += output
        write(output, size, crc, read, checkpoint, buffer, available - done) { n ->
          done += n
          progress(path, done, total)
        }
      }
      checkpoint()
      book.unchanged()
      if (remaining.isNotEmpty()) throw ArchiveChanged()
      val single = book.single.takeUnless { wrap }
      val source = if (single == null) stage else File(stage, output(single.name))
      try {
        Trash.transfer(source, target, single?.folder != false)
      } catch (failure: Exception) {
        if (target.exists()) throw ArchiveConflict()
        throw failure
      }
      if (single != null) stage.delete()
      committed = true
    } finally {
      if (!committed) created.asReversed().forEach { runCatching { it.delete() } }
      partial.remove(stage.path)
    }
  }

  private fun write(
    output: File?,
    size: Long,
    crc: Long,
    read: (ByteArray) -> Int,
    checkpoint: () -> Unit,
    buffer: ByteArray,
    available: Long,
    progress: (Int) -> Unit = {},
  ) {
    val checksum = if (crc >= 0L) CRC32() else null
    var written = 0L
    output?.outputStream().use { out ->
      while (true) {
        checkpoint()
        val n = read(buffer)
        if (n < 0) break
        check(n > 0)
        if (written + n > available) throw ArchiveSpace()
        written += n
        check(size < 0 || written <= size)
        out?.write(buffer, 0, n)
        checksum?.update(buffer, 0, n)
        progress(n)
      }
    }
    check(size < 0 || written == size)
    check(checksum == null || checksum.value == crc)
  }

  private fun walk(
    volumes: Volumes,
    password: CharArray?,
    checkpoint: () -> Unit,
    include: (String, Boolean, Long) -> Boolean,
    verify: Boolean = false,
    consume: (String, Long, Long, (ByteArray) -> Int) -> Unit = { _, _, _, _ -> },
  ) {
    val file = volumes.file
    var count = 0
    fun entry(raw: String, folder: Boolean, bytes: Long): String? {
      checkpoint()
      require(++count <= 50_000 && raw.length <= 4096)
      require(!raw.startsWith('/') && raw.getOrNull(1) != ':')
      val parts = raw.removeSuffix("/").split('/').filterNot { it == "." }
      if (parts.isEmpty() && folder) return null
      require(parts.size in 1..64 && parts.all(FileOperations::isValidName))
      val path = parts.joinToString("/")
      return path.takeIf { include(it, folder, if (folder) 0 else bytes) }
    }
    when (val type = volumes.type) {
      in ArchiveFormats.extensions -> ArchiveFormats.read(file, type, checkpoint, ::entry, consume)
      ".zip", ".jar", ".aar", ".apks", ".apkm", ".xapk", ".zip.001" -> try {
        ZipFile(file, password).use { zip ->
          val headers = zip.fileHeaders
          require(headers.size <= 50_000)
          if (verify) headers.firstOrNull { it.isEncrypted && !it.isDirectory }?.let {
            if (password == null) throw ArchiveLocked(false)
            zip.getInputStream(it).close()
          }
          for (item in headers) {
            val path = entry(item.fileName, item.isDirectory, item.uncompressedSize) ?: continue
            val stream = zip.getInputStream(item)
            consume(path, item.uncompressedSize, if (item.isEncrypted) -1 else item.crc, stream::read)
            // zip4j retains every stream until the archive is closed
            zip.close()
          }
        }
      } catch (error: ZipException) {
        if (error.type == ZipException.Type.WRONG_PASSWORD) throw ArchiveLocked(password != null)
        throw error
      }
      ".rar" -> volumes.rar(password, memory * 1024L, checkpoint, ::entry, consume)
      ".7z", ".7z.001" -> try {
        MultiReadOnlySeekableByteChannel.forFiles(*volumes.parts.toTypedArray()).use { channel ->
          val builder = SevenZFile.builder().setSeekableByteChannel(channel).setMaxMemoryLimitKiB(memory)
          if (password != null) builder.setPassword(password)
          builder.get().use { zip ->
            while (true) {
              val item = zip.nextEntry ?: break
              require(!item.isAntiItem && item.size >= 0)
              val path = entry(requireNotNull(item.name), item.isDirectory, item.size) ?: continue
              consume(path, item.size, if (item.hasCrc) item.crcValue else -1, zip::read)
            }
          }
        }
      } catch (_: PasswordRequiredException) {
        throw ArchiveLocked(password != null)
      }
      "" -> throw IOException()
      else -> file.inputStream().buffered().use { input ->
        val stream = when {
          type == ".fxv" -> Portable.open(input, password)
          type.endsWith("gz") -> GZIPInputStream(input)
          type.endsWith("xz") -> XZInputStream(input, memory)
          type.endsWith("bz2") || type == ".tbz" -> BZip2CompressorInputStream(input, true)
          else -> input
        }
        stream.use {
          if (type == ".gz" || type == ".bz2" || type == ".xz") {
            val path = entry(file.nameWithoutExtension, false, -1)
            if (path != null) consume(path, -1, -1, stream::read)
          } else {
            val checked = object : FilterInputStream(stream) {
              override fun skip(n: Long): Long {
                checkpoint()
                return super.skip(n.coerceAtMost(65536))
              }
              override fun read(b: ByteArray, off: Int, len: Int): Int {
                checkpoint()
                return super.read(b, off, len)
              }
            }
            TarArchiveInputStream(checked).use { tar ->
              while (true) {
                val item = tar.nextEntry ?: break
                require(item.isCheckSumOK && !item.isLink && !item.isSymbolicLink && !item.isSparse)
                require(item.isDirectory || item.isFile)
                val path = entry(item.name, item.isDirectory, item.size) ?: continue
                consume(path, item.size, -1, tar::read)
              }
              if (stream !== input) {
                val tail = ByteArray(8192)
                while (checked.read(tail) != -1) checkpoint()
              }
            }
          }
        }
      }
    }
  }
}
