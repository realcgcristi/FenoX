package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FilterInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod

internal class ZipChanges(
  private val book: ArchiveIndex,
  private val folder: String,
  private val selected: List<ArchiveItem>,
  private val rename: String?,
  private val additions: List<Uri>,
) {
  suspend fun save(context: Context, password: CharArray?, replace: Boolean): File {
    val job = currentCoroutineContext()
    val file = book.file
    val directory = requireNotNull(file.parentFile)
    check(book.volumes.type == ".zip" && book.volumes.parts.size == 1)
    book.unchanged()
    if (directory.usableSpace < book.size + 16L * 1024 * 1024) throw ArchiveSpace()
    val stage = File.createTempFile(".fenox-", ".zip", directory)
    val secret = password?.copyOf()
    try {
      val expected = mutableMapOf<String, Long>()
      val buffer = ByteArray(128 * 1024)
      file.inputStream().use { input ->
        stage.outputStream().use { output ->
          while (true) {
            job.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
          }
          output.fd.sync()
        }
      }
      book.unchanged()
      val chosen = selected.mapTo(hashSetOf()) { it.path }
      fun matches(path: String): String? {
        var key = path
        while (key.isNotEmpty()) {
          if (key in chosen) return key
          key = key.substringBeforeLast('/', "")
        }
        return null
      }
      ZipFile(stage, secret).use { zip ->
        val remove = mutableListOf<String>()
        val names = mutableMapOf<String, String>()
        val original = zip.fileHeaders
        val encrypted = original.any { it.isEncrypted }
        val taken = book.items.keys.mapTo(HashSet()) { it.lowercase() }
        val destination = rename?.let {
          require(FileOperations.isValidName(it))
          val old = selected.single().path
          val path = old.dropLast(old.substringAfterLast('/').length) + it
          if (path.lowercase() in taken && !old.equals(path, true)) throw ArchiveConflict()
          path
        }
        for (header in original) {
          job.ensureActive()
          val key = header.fileName.removeSuffix("/").split('/').filterNot { it == "." }.joinToString("/")
          check(key in book.items || key.isEmpty() && header.isDirectory)
          val match = matches(key)
          if (match != null && destination == null) {
            remove.add(header.fileName)
            continue
          }
          val next = if (match == null) header.fileName else destination + key.removePrefix(match) +
            if (header.isDirectory) "/" else ""
          if (next != header.fileName) names[header.fileName] = next
          check(expected.put(next, header.uncompressedSize) == null)
        }
        if (names.isNotEmpty()) zip.renameFiles(names)
        if (remove.isNotEmpty()) zip.removeFiles(remove)
        val resolver = context.contentResolver
        for (uri in additions) {
          job.ensureActive()
          require(uri.scheme == "content")
          val info = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            check(it.moveToFirst())
            it.getString(0) to if (it.isNull(1)) null else it.getLong(1)
          } ?: error("document")
          val name = info.first
          require(FileOperations.isValidName(name))
          val path = if (folder.isEmpty()) name else "$folder/$name"
          if (!taken.add(path.lowercase())) throw ArchiveConflict()
          val parameters = ZipParameters().apply {
            fileNameInZip = path
            isOverrideExistingFilesInZip = false
            if (encrypted) {
              check(secret != null)
              isEncryptFiles = true
              encryptionMethod = EncryptionMethod.AES
            }
          }
          var count = 0L
          val input = checkNotNull(resolver.openInputStream(uri))
          object : FilterInputStream(input) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
              job.ensureActive()
              if (directory.usableSpace < 16L * 1024 * 1024) throw ArchiveSpace()
              return super.read(b, off, len).also { if (it > 0) count += it }
            }
          }.use { zip.addStream(it, parameters) }
          info.second?.takeIf { it >= 0 }?.let { check(count == it) }
          expected[path] = count
        }
      }
      ZipFile(stage, secret).use { zip ->
        val headers = zip.fileHeaders
        check(headers.size == expected.size && headers.all { expected[it.fileName] == it.uncompressedSize })
      }
      val verified = Archives.read(stage, secret) { job.ensureActive() }
      Archives.test(verified, secret, { job.ensureActive() }) { _, _, _ -> }
      job.ensureActive()
      val target = if (replace) file else FileOperations.uniqueDestination(directory, file.name, false)
      synchronized(Trash) {
        book.unchanged()
        val backup = if (!replace) null else checkNotNull(Trash.move(context, listOf(file.path)) {
          book.unchanged()
          job.isActive
        }.singleOrNull())
        try {
          Trash.transfer(stage, target, false) {
            verified.unchanged()
            job.isActive
          }
        } catch (failure: Exception) {
          if (backup != null && !file.exists()) Trash.restore(context, backup)
          throw failure
        }
      }
      FileRepository(context).notifyFilesChanged(listOf(target.path))
      return target
    } finally {
      secret?.fill('\u0000')
      stage.delete()
    }
  }
}
