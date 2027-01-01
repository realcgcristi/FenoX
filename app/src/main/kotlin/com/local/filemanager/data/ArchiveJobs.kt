package com.local.filemanager.data

import android.system.Os
import android.system.OsConstants
import com.local.filemanager.transfer.TransferService
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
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
