package com.local.filemanager.data

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.JSchHostKeyException
import com.jcraft.jsch.JSchUnknownHostKeyException
import com.jcraft.jsch.SftpException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.UUID

internal class VerifyKey(val key: HostKey, val fingerprint: String) : IOException()

internal class Sftp(
  private val endpoint: URI,
  private val username: String,
  private val password: String,
  private val trusted: HostKey?,
) : RemoteFiles {
  private fun <T> open(path: List<String>, read: RemoteRead? = null, block: ChannelSftp.(String) -> T): T {
    val ssh = JSch()
    trusted?.let { ssh.hostKeyRepository.add(it, null) }
    val host = endpoint.host.removeSurrounding("[", "]")
    val session = ssh.getSession(username, host, if (endpoint.port == -1) 22 else endpoint.port)
    read?.keep(AutoCloseable { session.disconnect() })
    session.setConfig("StrictHostKeyChecking", "yes")
    session.setConfig("PreferredAuthentications", "password")
    session.timeout = 30_000
    try {
      if (trusted != null) {
        val bytes = password.toByteArray()
        session.setPassword(bytes)
        bytes.fill(0)
      }
      session.connect(10_000)
      val channel = session.openChannel("sftp") as ChannelSftp
      channel.connect(10_000)
      val base = if (endpoint.path.isNullOrEmpty()) channel.pwd().trimEnd('/') else ""
      return channel.block(base + "/" + path.joinToString("/"))
    } catch (error: JSchUnknownHostKeyException) {
      if (trusted != null) throw RemoteError(495)
      val key = session.hostKey ?: throw error
      val fingerprint = key.getFingerPrint(ssh)
      if (!fingerprint.startsWith("SHA256:")) throw error
      throw VerifyKey(key, fingerprint)
    } catch (_: JSchHostKeyException) {
      throw RemoteError(495)
    } catch (error: JSchException) {
      if (error.message?.startsWith("Auth fail") == true) throw RemoteError(401)
      throw error.cause ?: error
    } catch (error: SftpException) {
      if (error.id == ChannelSftp.SSH_FX_PERMISSION_DENIED) throw RemoteError(403)
      throw error
    } finally {
      if (read == null) session.disconnect()
    }
  }

  // jsch expands wildcards on reads, uploads and renames but not mkdir
  private fun String.literal() = replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")

  override fun list(path: List<String>) = open(path) { folder ->
    ls(folder.literal()).filterNot { it.attrs.isLink }.map {
      RemoteEntry(it.filename, it.attrs.isDir, it.attrs.size)
    }
  }

  override fun stream(path: List<String>, offset: Long, read: RemoteRead) {
    open(path, read) { file ->
      val name = file.literal()
      val info = lstat(name)
      if (info.isLink || info.isDir) throw RemoteError(403)
      read.size = info.size
      read.input = read.keep(get(name, null, offset))
    }
  }

  override fun download(path: List<String>, output: OutputStream) = open(path) { file ->
    get(file.literal(), output)
  }

  override fun mkdir(path: List<String>) = open(path) { folder -> mkdir(folder) }

  override fun upload(path: List<String>, input: InputStream) = open(path) { file ->
    val target = file.literal()
    vacant(target)
    val partial = target.substringBeforeLast('/') + "/.fenox-" + UUID.randomUUID()
    try {
      put(input, partial)
      vacant(target)
      if (getExtension("hardlink@openssh.com") == "1") hardlink(partial, target)
      else rename(partial, target)
    } finally {
      runCatching { rm(partial) }
    }
  }

  private fun ChannelSftp.vacant(target: String) {
    try {
      lstat(target)
      throw RemoteError(553)
    } catch (error: SftpException) {
      if (error.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw error
    }
  }
}
