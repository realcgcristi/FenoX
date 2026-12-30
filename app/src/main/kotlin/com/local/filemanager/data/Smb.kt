package com.local.filemanager.data

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class Smb(endpoint: URI, username: String, private val password: String) : RemoteFiles {
  private val host = endpoint.host.removeSurrounding("[", "]")
  private val port = if (endpoint.port == -1) 445 else endpoint.port
  private val user = username.substringAfter('\\')
  private val domain = username.substringBefore('\\', "")

  private fun valid(name: String) =
    !name.endsWith('.') && !name.endsWith(' ') && name.none { it in "<>:\"|?*" }

  private fun <T> open(path: List<String>, block: DiskShare.(String) -> T): T {
    require(path.all(::valid))
    val config = SmbConfig.builder()
      .withSigningRequired(true)
      .withEncryptData(true)
      .withTimeout(30, TimeUnit.SECONDS)
      .withSoTimeout(30, TimeUnit.SECONDS)
      .build()
    val secret = password.toCharArray()
    val credentials = AuthenticationContext(user, secret, domain)
    secret.fill('\u0000')
    try {
      SMBClient(config).use { client ->
        client.connect(host, port).use { connection ->
          connection.authenticate(credentials).use { session ->
            session.connectShare(path.first()).use { share ->
              if (share !is DiskShare) throw RemoteError(403)
              return share.block(path.drop(1).joinToString("\\"))
            }
          }
        }
      }
    } catch (error: SMBApiException) {
      throw when (error.status) {
        NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_ACCOUNT_DISABLED -> RemoteError(401)
        NtStatus.STATUS_ACCESS_DENIED, NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED -> RemoteError(403)
        NtStatus.STATUS_OBJECT_NAME_COLLISION -> RemoteError(553)
        else -> error
      }
    } finally {
      credentials.password.fill('\u0000')
    }
  }

  override fun list(path: List<String>) = open(path) { folder ->
    this.list(folder).mapNotNull { item ->
      if (!valid(item.fileName)) return@mapNotNull null
      if (item.fileAttributes and FileAttributes.FILE_ATTRIBUTE_REPARSE_POINT.value != 0L) return@mapNotNull null
      val directory = item.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
      RemoteEntry(item.fileName, directory, item.endOfFile)
    }
  }

  override fun download(path: List<String>, output: OutputStream) {
    open(path) { name ->
      openFile(name, setOf(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { file ->
        file.inputStream.use { it.copyTo(output, 64 * 1024) }
      }
    }
  }

  override fun upload(path: List<String>, input: InputStream) {
    open(path) { name ->
      val temp = name.removeSuffix(path.last()) + ".fenox-" + UUID.randomUUID()
      val access = setOf(AccessMask.GENERIC_WRITE, AccessMask.DELETE)
      openFile(temp, access, null, emptySet(), SMB2CreateDisposition.FILE_CREATE, null).use { file ->
        try {
          file.outputStream.use { input.copyTo(it, 64 * 1024) }
          file.rename(name, false)
        } catch (error: Exception) {
          runCatching { file.deleteOnClose() }
          throw error
        }
      }
    }
  }

  override fun mkdir(path: List<String>) = open(path) { folder -> this.mkdir(folder) }
}
