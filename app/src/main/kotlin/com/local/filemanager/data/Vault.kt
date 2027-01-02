package com.local.filemanager.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.streamingaead.PredefinedStreamingAeadParameters
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.KeyGenerator
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SealedFile(val id: String, val name: String, val size: Long, val modified: Long)

internal class Vault private constructor(private val context: Context, private val dir: File, private val cipher: StreamingAead) {
  companion object {
    private const val alias = "fenox.vault.v1"

    @Synchronized
    fun open(context: Context): Vault {
      val folder = File(context.noBackupFilesDir, "vault")
      check(folder.isDirectory || folder.mkdirs())
      val file = AtomicFile(File(folder, "keyset"))
      val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
      if (!keys.containsAlias(alias)) {
        check(!file.baseFile.exists() && folder.listFiles()?.none { it.extension == "sealed" } == true)
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
          .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(30,
          KeyProperties.AUTH_DEVICE_CREDENTIAL or KeyProperties.AUTH_BIOMETRIC_STRONG)
        else @Suppress("DEPRECATION") spec.setUserAuthenticationValidityDurationSeconds(30)
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
          init(spec.build())
          generateKey()
        }
      }
      StreamingAeadConfig.register()
      val master = AndroidKeystoreKmsClient().getAead("android-keystore://$alias")
      val aad = alias.toByteArray()
      if (!file.baseFile.exists()) {
        require(folder.listFiles()?.none { it.extension == "sealed" } == true)
        val keyset = KeysetHandle.generateNew(PredefinedStreamingAeadParameters.AES128_GCM_HKDF_4KB)
        val wrapped = TinkJsonProtoKeysetFormat.serializeEncryptedKeyset(keyset, master, aad)
        val stream = file.startWrite()
        try {
          stream.write(wrapped.toByteArray())
          file.finishWrite(stream)
        } catch (e: Exception) { file.failWrite(stream); throw e }
      }
      val handle = TinkJsonProtoKeysetFormat.parseEncryptedKeyset(file.readFully().decodeToString(), master, aad)
      return Vault(context, folder, handle.getPrimitive(StreamingAead::class.java))
    }
  }

  private fun path(id: String) = File(dir, "${UUID.fromString(id)}.sealed")
  private fun input(id: String): DataInputStream {
    val source = path(id).inputStream()
    return try { DataInputStream(cipher.newDecryptingStream(source, id.toByteArray())) }
    catch (e: Exception) { source.close(); throw e }
  }

  private fun header(stream: DataInputStream, id: String): SealedFile =
    SealedFile(id, stream.readUTF(), stream.readLong(), stream.readLong()).also {
      require(it.size >= 0 && FileOperations.isValidName(it.name))
    }

  suspend fun list(): Pair<List<SealedFile>, Int> {
    val files = checkNotNull(dir.listFiles()).filter { it.extension == "sealed" }
    val entries = files.mapNotNull { file ->
      currentCoroutineContext().ensureActive()
      val id = file.nameWithoutExtension
      try {
        check(path(id) == file)
        input(id).use { header(it, id) }
      } catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (_: Exception) { null }
    }.sortedBy { it.name.lowercase() }
    return entries to (files.size - entries.size)
  }

  private suspend fun copy(from: InputStream, output: OutputStream, expected: Long) {
    val task = currentCoroutineContext()
    val bytes = ByteArray(64 * 1024)
    var written = 0L
    try {
      while (true) {
        task.ensureActive()
        val n = from.read(bytes)
        if (n < 0) break
        written += n
        check(written <= expected)
        output.write(bytes, 0, n)
      }
      check(written == expected)
    } finally { bytes.fill(0) }
  }

  suspend fun seal(file: File) {
    require(file.canonicalFile == file && file.startsWith(FileRepository(context).root) && !Trash.reserved(file.path))
    require(!FileOperations.staging(file.path) && FileOperations.isValidName(file.name))
    val stat = Os.lstat(file.path)
    check(OsConstants.S_ISREG(stat.st_mode) && dir.usableSpace > stat.st_size + stat.st_size / 100 + 16L * 1024 * 1024)
    val id = UUID.randomUUID().toString()
    val temp = File.createTempFile("sealed", ".part", dir)
    try {
      file.inputStream().use { source ->
        check(Os.fstat(source.fd).stamp() == stat.stamp())
        temp.outputStream().use { output ->
          DataOutputStream(cipher.newEncryptingStream(output, id.toByteArray())).use {
            it.writeUTF(file.name)
            it.writeLong(stat.st_size)
            it.writeLong(file.lastModified())
            copy(source, it, stat.st_size)
          }
        }
        check(Os.lstat(file.path).stamp() == stat.stamp())
      }
      currentCoroutineContext().ensureActive()
      check(temp.renameTo(path(id)))
    } finally { temp.delete() }
  }

  suspend fun <T> preview(entry: SealedFile, decode: (ByteArray) -> T): T {
    require(entry.size in 0..8L * 1024 * 1024)
    val bytes = ByteArray(entry.size.toInt())
    try {
      input(entry.id).use { source ->
        check(header(source, entry.id) == entry)
        var offset = 0
        while (offset < bytes.size) {
          currentCoroutineContext().ensureActive()
          val n = source.read(bytes, offset, minOf(65536, bytes.size - offset))
          check(n > 0)
          offset += n
        }
        check(source.read() < 0)
      }
      currentCoroutineContext().ensureActive()
      return decode(bytes)
    } finally { bytes.fill(0) }
  }

  suspend fun export(entry: SealedFile, output: File): File {
    require(output.canonicalFile == output && output.isDirectory && output.startsWith(FileRepository(context).root))
    require(!Trash.reserved(output.path) && !FileOperations.staging(output.path))
    val target = FileOperations.uniqueDestination(output, entry.name, false)
    val temp = File.createTempFile(".fenox-", ".part", output)
    try {
      input(entry.id).use { source ->
        check(header(source, entry.id) == entry)
        temp.outputStream().use { sink ->
          copy(source, sink, entry.size)
          sink.fd.sync()
        }
      }
      currentCoroutineContext().ensureActive()
      temp.setLastModified(entry.modified)
      Trash.transfer(temp, target, false) { output.canonicalFile == output && temp.length() == entry.size }
      FileRepository(context).notifyFilesChanged(listOf(target.path))
      return target
    } finally { temp.delete() }
  }

  fun remove(entry: SealedFile) {
    check(input(entry.id).use { header(it, entry.id) } == entry && path(entry.id).delete())
  }
}
