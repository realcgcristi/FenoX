package com.local.filemanager.data

import com.google.crypto.tink.AccessesPartialKey
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.AesGcmHkdfStreamingKey
import com.google.crypto.tink.streamingaead.PredefinedStreamingAeadParameters
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import com.google.crypto.tink.util.SecretBytes
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

internal object Portable {
  private val version = "FenoX.vault.1\n".toByteArray()

  @AccessesPartialKey
  private fun cipher(password: CharArray, salt: ByteArray): StreamingAead {
    require(password.isNotEmpty())
    StreamingAeadConfig.register()
    val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withSalt(salt)
      .withMemoryAsKB(19456).withIterations(2).withParallelism(1).build()
    val bytes = ByteArray(32)
    try {
      Argon2BytesGenerator().apply { init(params) }.generateBytes(password, bytes)
      val key = AesGcmHkdfStreamingKey.create(PredefinedStreamingAeadParameters.AES256_GCM_HKDF_1MB,
        SecretBytes.copyFrom(bytes, InsecureSecretKeyAccess.get()))
      return KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(key).withFixedId(1).makePrimary())
        .build().getPrimitive(StreamingAead::class.java)
    } finally {
      bytes.fill(0)
    }
  }

  fun open(input: InputStream, password: CharArray?): InputStream {
    val source = DataInputStream(input)
    val marker = ByteArray(version.size)
    val salt = ByteArray(16)
    source.readFully(marker)
    require(marker.contentEquals(version))
    source.readFully(salt)
    if (password == null) throw ArchiveLocked(false)
    val aead = cipher(password, salt)
    return try {
      aead.newDecryptingStream(source, marker + salt).buffered().apply {
        mark(1)
        check(read() >= 0)
        reset()
      }
    } catch (_: IOException) {
      throw ArchiveLocked(true)
    }
  }

  fun write(out: OutputStream, password: CharArray, inputs: List<ArchiveSource>, checkpoint: () -> Unit) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val header = version + salt
    out.write(header)
    val encrypted = cipher(password, salt).newEncryptingStream(out, header)
    TarArchiveOutputStream(encrypted, "UTF-8").use { tar ->
      tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
      tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
      val buffer = ByteArray(65536)
      try {
        for (input in inputs) {
          val entry = TarArchiveEntry(if (input.folder) input.name + "/" else input.name)
          entry.size = input.size
          entry.setModTime(input.file.lastModified())
          tar.putArchiveEntry(entry)
          input.read(buffer, checkpoint) { tar.write(buffer, 0, it) }
          tar.closeArchiveEntry()
        }
      } finally {
        buffer.fill(0)
      }
    }
  }
}
