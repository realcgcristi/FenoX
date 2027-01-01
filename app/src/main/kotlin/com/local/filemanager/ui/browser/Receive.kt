package com.local.filemanager.ui.browser

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.fields
import com.local.filemanager.ui.viewer.homeNetwork
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.coroutines.*
import okio.buffer
import okio.source

private class IncomingFile(val name: String, val size: Long, val peer: String) {
  val answer = CompletableDeferred<Boolean>()
}

private fun code(link: String): Bitmap {
  val matrix = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 444, 444)
  val pixels = IntArray(444 * 444) { if (matrix[it % 444, it / 444]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
  return Bitmap.createBitmap(pixels, 444, 444, Bitmap.Config.RGB_565)
}

private fun Socket.reply(status: String, body: String = "") {
  val data = body.toByteArray()
  getOutputStream().apply {
    write(("HTTP/1.1 $status\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
      "Content-Type: text/html; charset=utf-8\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n" +
      "Content-Length: ${data.size}\r\nConnection: close\r\n\r\n").toByteArray())
    write(data)
    flush()
  }
}

@Composable
internal fun Receive(folder: File, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val title = stringResource(R.string.wifi_drop)
  if (Build.VERSION.SDK_INT >= 37) {
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    var granted by remember { mutableStateOf(app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
      BrowserSheet(title, close) { Run(R.string.remote_local) { grant.launch(permission) } }
      return
    }
  }
  var running by remember { mutableStateOf(false) }
  var link by remember { mutableStateOf<Pair<String, Bitmap>?>(null) }
  var pending by remember { mutableStateOf<IncomingFile?>(null) }
  var failure by remember { mutableStateOf(false) }
  var progress by remember { mutableLongStateOf(-1L) }
  var saved by remember { mutableStateOf(emptyList<File>()) }
  val scope = rememberCoroutineScope()
  var job by remember { mutableStateOf<Job?>(null) }
  var listener by remember { mutableStateOf<ServerSocket?>(null) }
  var peer by remember { mutableStateOf<Socket?>(null) }
  fun stop() {
    running = false
    pending?.answer?.complete(false)
    job?.cancel()
    runCatching { peer?.close() }
    runCatching { listener?.close() }
    pending = null
    progress = -1L
    link = null
  }
  LifecycleResumeEffect(folder) { onPauseOrDispose { stop() } }
  fun start() {
    failure = false
    running = true
    job = scope.launch {
      try {
        withTimeout(10 * 60_000L) {
          withContext(Dispatchers.IO) {
            val network = app.homeNetwork()
            val root = FileRepository(app).root
            require(folder.available(root))
            val identity = checkNotNull(com.local.filemanager.transfer.stamp(folder.path, true))
            val page = app.resources.openRawResource(R.raw.drop5).bufferedReader().use { it.readText() }
            ServerSocket(0, 3, network.address).use { server ->
              val path = "/" + UUID.randomUUID().toString()
              val host = checkNotNull(network.address.hostAddress) + ":" + server.localPort
              val location = "http://" + host + path
              val qr = code(location)
              withContext(Dispatchers.Main) {
                listener = server
                link = location to qr
              }
              server.soTimeout = 700
              while (isActive) {
                val client = try { server.accept() } catch (_: SocketTimeoutException) { continue }
                client.use { socket ->
                  if (!network.contains(socket.inetAddress) || app.homeNetwork() != network) return@use
                  socket.soTimeout = 6000
                  try {
                    withContext(Dispatchers.Main) { peer = socket }
                    val input = socket.source().buffer()
                    val line = input.readUtf8LineStrict(256).split(' ')
                    val headers = input.fields()
                    require(line.size == 3 && line[1] == path && headers["host"] == host)
                    if (line.first() == "GET") {
                      socket.reply("200 OK", page)
                      return@use
                    }
                    require(line.first() == "POST" && headers["origin"] == "http://$host" && "transfer-encoding" !in headers)
                    val name = Uri.decode(checkNotNull(headers["x-filename"]))
                    require(FileOperations.isValidName(name) && !name.startsWith('.') && name.none { it.isISOControl() || it in '\u202a'..'\u202e' })
                    val size = checkNotNull(headers["content-length"]).toLong()
                    require(size in 0L..536870912L && size + 8_388_608 < folder.usableSpace)
                    val offer = IncomingFile(name, size, socket.inetAddress.hostAddress.orEmpty())
                    withContext(Dispatchers.Main) { pending = offer }
                    if (withTimeoutOrNull(60_000) { offer.answer.await() } != true) {
                      socket.reply("403 Declined")
                      return@use
                    }
                    require(app.homeNetwork() == network && folder.available(root) &&
                      identity == com.local.filemanager.transfer.stamp(folder.path, true))
                    val task = currentCoroutineContext()
                    val file = Archives.save(folder, name) { stage ->
                      var total = 0L
                      val buf = ByteArray(64 * 1024)
                      stage.outputStream().use { out ->
                        while (total < size) {
                          task.ensureActive()
                          val count = input.read(buf, 0, minOf(size - total, buf.size.toLong()).toInt())
                          check(count > 0)
                          out.write(buf, 0, count)
                          total += count
                          if (total % 1048576 < count || total == size) progress = total
                        }
                        out.fd.sync()
                        task.ensureActive()
                      }
                    }
                    FileRepository(app).notifyFilesChanged(listOf(file.path))
                    withContext(Dispatchers.Main) { saved = (listOf(file) + saved).take(10) }
                    socket.reply("201 Created")
                  } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    ensureActive()
                    runCatching { socket.reply("400 Bad Request") }
                  } finally {
                    withContext(Dispatchers.Main) { pending = null; progress = -1L; peer = null }
                  }
                }
              }
            }
          }
        }
      } catch (_: TimeoutCancellationException) { }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { failure = true }
      finally { if (job === currentCoroutineContext()[Job]) stop() }
    }
  }
  BrowserSheet(title, { stop(); close() }) {
    Detail(folder.path)
    val file = pending
    if (failure) Detail(stringResource(R.string.remote_local))
    if (file != null) {
      Detail(file.peer)
      Text(file.name)
      Detail(formatSize(file.size))
      if (progress >= 0L || file.answer.isCompleted) {
        LoadingBar(Modifier.fillMaxWidth())
        Detail(formatSize(progress.coerceAtLeast(0L)))
      } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        PearlButton({ file.answer.complete(false) }) { Text(stringResource(R.string.rename_cancel)) }
        ActionButton({ file.answer.complete(true); progress = 0 }) { Text(stringResource(R.string.editor_save)) }
      }
    } else {
      Text(stringResource(R.string.drop_hint), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
      saved.firstOrNull()?.let { Detail("✓ " + it.name) }
      if (running) link?.let { (url, bitmap) ->
        Image(bitmap.asImageBitmap(), title, Modifier.align(Alignment.CenterHorizontally).size(192.dp))
        SelectionContainer { Detail(url) }
      } ?: LoadingBar(Modifier.fillMaxWidth())
    }
    if (file == null || progress >= 0L) ActionButton({ if (running) stop() else start() }, Modifier.fillMaxWidth()) {
      Text(stringResource(if (running) R.string.drop_stop else R.string.wifi_drop))
    }
    saved.drop(if (file == null) 1 else 0).forEach { Detail("✓ " + it.name) }
  }
}
