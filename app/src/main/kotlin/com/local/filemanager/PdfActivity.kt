package com.local.filemanager

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.local.filemanager.ui.home.WindowDialog as Dialog
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.export
import com.local.filemanager.transfer.Attachment
import com.local.filemanager.ui.viewer.Gallery
import com.local.filemanager.ui.viewer.photoImage
import com.local.filemanager.ui.viewer.PdfCopy
import com.local.filemanager.ui.viewer.Viewer
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

private suspend fun FenoXActivity.cache(
  directory: File, item: Attachment, name: String, cap: Long = Long.MAX_VALUE, digest: MessageDigest? = null,
): File {
  check(directory.mkdirs())
  val expired = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
  directory.parentFile?.listFiles()?.filter { it.lastModified() < expired }?.forEach { it.deleteRecursively() }
  val file = File(directory, name)
  val limit = minOf(cap, directory.usableSpace / 2)
  check(item.bytes == null || item.bytes <= limit)
  val task = currentCoroutineContext()
  runInterruptible {
    checkNotNull(contentResolver.openInputStream(checkNotNull(item.uri))).use { input ->
      file.outputStream().use { output ->
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        while (true) {
          task.ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          size += n
          check(n > 0 && size <= limit)
          digest?.update(buffer, 0, n)
          output.write(buffer, 0, n)
        }
        check(size > 0 && (item.bytes == null || item.bytes == 0L || size == item.bytes))
      }
    }
  }
  return file
}

@Composable
private fun <T : Any> FenoXActivity.temporary(load: suspend (File) -> T): T? {
  val source by produceState<T?>(null) {
    val directory = File(cacheDir, "attachments/${UUID.randomUUID()}")
    try {
      value = withContext(Dispatchers.IO) { load(directory) }
      awaitCancellation()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      Toast.makeText(this@temporary, R.string.viewer_failed, Toast.LENGTH_LONG).show()
      finish()
    } finally {
      withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
    }
  }
  if (source == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
  return source
}

class PhotoActivity : FenoXActivity() {
  private suspend fun load(directory: File): File {
    val uri = granted()
    val mime = (contentResolver.getType(uri)?.takeUnless { it == "application/octet-stream" } ?: intent.type)
      ?.substringBefore(';')?.trim()?.lowercase() ?: error("missing type")
    val extension = when (mime) {
      "image/jpeg" -> "jpg"
      "image/png", "image/gif", "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif" -> mime.substringAfter('/')
      else -> error("unsupported image")
    }
    require(photoImage(".$extension"))
    val item = attachment(uri)
    val name = if (item.name.endsWith(".$extension", true) || extension == "jpg" && item.name.endsWith(".jpeg", true))
      item.name else "${item.name.substringBeforeLast('.')}.$extension"
    val file = cache(directory, item, name.takeIf(FileOperations::isValidName) ?: "FenoX.$extension", cap = 256L * 1024 * 1024)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 512_000_000L)
    return file
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val file = temporary(::load) ?: return
    Gallery(file.path, ::finish)
  }
}

class PdfActivity : FenoXActivity() {
  private suspend fun load(directory: File): Pair<File, String> {
    require(intent.action == Intent.ACTION_VIEW)
    val uri = requireNotNull(intent.data)
    val item = attachment(uri)
    require((intent.type ?: contentResolver.getType(uri)).equals("application/pdf", true))
    val name = if (item.name.endsWith(".pdf", true)) item.name else "${item.name}.pdf"
    val digest = MessageDigest.getInstance("SHA-256")
    val file = cache(directory, item, name.takeIf(FileOperations::isValidName) ?: "FenoX.pdf", digest = digest)
    return file to Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
  }

  private suspend fun save(file: File, target: Uri): String {
    require(target.scheme == "content" && target != intent.data)
    val name = attachment(target).name
    file.inputStream().use { input ->
      contentResolver.export(target, input, file.length(), currentCoroutineContext())
    }
    return name
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val (file, key) = temporary(::load) ?: return
    var busy by remember { mutableStateOf(false) }
    var expected by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun failed() = Toast.makeText(this, R.string.provider_copy_failed, Toast.LENGTH_LONG).show()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
      val requested = expected
      expected = null
      if (target == null || busy) return@rememberLauncherForActivityResult
      if (requested != key) {
        failed()
        return@rememberLauncherForActivityResult
      }
      busy = true
      scope.launch {
        val name = withContext(Dispatchers.IO) { runCatching { save(file, target) }.getOrNull() }
        busy = false
        if (name == null) failed()
        else Toast.makeText(this@PdfActivity, getString(R.string.editor_saved, name), Toast.LENGTH_SHORT).show()
      }
    }
    Viewer(file.path, ::finish, -1, PdfCopy(key) {
      expected = key
      runCatching { create.launch(file.name) }.onFailure { expected = null; failed() }
    })
    if (busy) Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
  }
}
