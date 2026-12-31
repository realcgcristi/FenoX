package com.local.filemanager

import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.viewer.PdfCopy
import com.local.filemanager.ui.viewer.Viewer
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

class PdfActivity : FenoXActivity() {
  private suspend fun load(directory: File): Pair<File, String> {
    require(intent.action == Intent.ACTION_VIEW)
    val uri = requireNotNull(intent.data)
    val item = attachment(uri)
    require((intent.type ?: contentResolver.getType(uri)).equals("application/pdf", true))
    check(directory.mkdirs())
    val expired = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
    directory.parentFile?.listFiles()?.filter { it.lastModified() < expired }?.forEach { it.deleteRecursively() }

    val name = if (item.name.endsWith(".pdf", true)) item.name else "${item.name}.pdf"
    val file = File(directory, name.takeIf(FileOperations::isValidName) ?: "FenoX.pdf")
    val limit = directory.usableSpace / 2
    val digest = MessageDigest.getInstance("SHA-256")
    // mail providers can return pipes, but the renderer needs a seekable file
    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
      file.outputStream().use { output ->
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        while (true) {
          currentCoroutineContext().ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          size += n
          check(size <= limit)
          digest.update(buffer, 0, n)
          output.write(buffer, 0, n)
        }
        check(size > 0 && (item.bytes == null || item.bytes == 0L || size == item.bytes))
      }
    }
    return file to Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
  }

  private fun save(file: File, target: Uri): String {
    require(target.scheme == "content" && target != intent.data)
    val name = attachment(target).name
    file.inputStream().use { input ->
      checkNotNull(contentResolver.openOutputStream(target, "wt")).use { output ->
        check(input.copyTo(output, 64 * 1024) == file.length())
      }
    }
    return name
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val document by produceState<Pair<File, String>?>(null) {
      val directory = File(cacheDir, "attachments/${UUID.randomUUID()}")
      try {
        value = withContext(Dispatchers.IO) { load(directory) }
        awaitCancellation()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(this@PdfActivity, R.string.viewer_failed, Toast.LENGTH_LONG).show()
        finish()
      } finally {
        withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
      }
    }
    val source = document
    if (source == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      return
    }

    val (file, key) = source
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun failed() = Toast.makeText(this, R.string.provider_copy_failed, Toast.LENGTH_LONG).show()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
      if (target == null || busy) return@rememberLauncherForActivityResult
      busy = true
      scope.launch {
        val name = withContext(Dispatchers.IO) { runCatching { save(file, target) }.getOrNull() }
        busy = false
        if (name == null) failed()
        else Toast.makeText(this@PdfActivity, getString(R.string.editor_saved, name), Toast.LENGTH_SHORT).show()
      }
    }
    Viewer(file.path, ::finish, -1, PdfCopy(key) {
      runCatching { create.launch(file.name) }.onFailure { failed() }
    })
    if (busy) Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
  }
}
