package com.local.filemanager.ui.viewer

import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.EntryProperties
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.ui.theme.*
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile
import kotlinx.coroutines.*

private class Guess(val source: StorageItem, val type: String, val partial: Boolean = false) {
  val name = File(source.path).nameWithoutExtension + "." + type
  val archive get() = type in setOf("zip", "docx", "xlsx", "pptx", "epub")
}

private fun File.guess(): Guess? {
  val item = snapshot()
  val suffix = extension.lowercase()
  val kind = RandomAccessFile(this, "r").use { input ->
    val size = input.length()
    if (size < 8) return null
    val start = ByteArray(minOf(16L, size).toInt()).also { input.readFully(it) }
    val header = String(start, Charsets.ISO_8859_1)
    fun tail(count: Int): String {
      val end = ByteArray(minOf(size, count.toLong()).toInt())
      input.seek(size - end.size)
      input.readFully(end)
      return String(end, Charsets.ISO_8859_1)
    }
    when {
      header.startsWith("%PDF-") -> Guess(item, "pdf", "%%EOF" !in tail(1024))
      header.startsWith("PK\u0003\u0004") || header.startsWith("PK\u0005\u0006") -> {
        if (suffix in setOf("zip", "jar", "cbz", "apk", "aab", "xapk", "apks", "odt", "ods", "odp", "kmz")) return null
        if ("PK\u0005\u0006" !in tail(65558)) return Guess(item, "zip", true)
        val type = if (size > 64L * 1024 * 1024) "zip" else ZipFile(this).use { zip ->
          when {
            zip.getEntry("AndroidManifest.xml") != null -> "zip"
            zip.getEntry("META-INF/container.xml") != null && zip.getEntry("mimetype") != null -> "epub"
            zip.getEntry("[Content_Types].xml") == null -> "zip"
            zip.getEntry("word/document.xml") != null -> "docx"
            zip.getEntry("xl/workbook.xml") != null -> "xlsx"
            zip.getEntry("ppt/presentation.xml") != null -> "pptx"
            else -> "zip"
          }
        }
        Guess(item, type)
      }
      else -> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        if (options.outWidth < 1 || options.outHeight < 1) return null
        val type = when (options.outMimeType) {
          "image/jpeg" -> if (suffix in setOf("jpg", "jpeg", "jfif")) return null else "jpg"
          "image/webp" -> "webp"
          "image/png" -> "png"
          "image/gif" -> "gif"
          "image/bmp" -> "bmp"
          else -> return null
        }
        Guess(item, type)
      }
    }
  }
  return kind.takeIf { suffix != it.type && item.matches() }
}

@Composable
internal fun Identify(entry: EntryProperties) = key(entry) { Detection(entry) }

@Composable
private fun Detection(entry: EntryProperties) {
  val app = LocalContext.current.applicationContext
  val file = remember { File(entry.path) }
  val detected by produceState<Guess?>(null) {
    value = withContext(Dispatchers.IO) { runCatching { file.guess() }.getOrNull() }
  }
  val guess = detected ?: return
  val scope = rememberCoroutineScope()
  var preview by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  var result by remember { mutableStateOf<Result<File>?>(null) }
  val title = stringResource(R.string.detect_kind, guess.type.uppercase())
  Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
  if (guess.partial) {
    Text(stringResource(R.string.detect_partial))
    return
  }
  if (guess.type == "zip") Text(stringResource(R.string.detect_package), style = MaterialTheme.typography.bodySmall)
  if (!guess.archive || file.length() <= 64L * 1024 * 1024) {
    PearlButton({ preview = true }) { Text(stringResource(R.string.sync_preview)) }
  }
  val output = result
  when {
    job != null -> BorderButton({ job?.cancel() }) { Text(stringResource(R.string.rename_cancel)) }
    output?.isSuccess == true -> Text(output.getOrThrow().name)
    else -> {
      if (output != null) Text(stringResource(R.string.editor_write))
      BorderButton({
        job = scope.launch {
          try {
            result = withContext(Dispatchers.IO) {
              runCatching {
                FileRepository(app).mediaCopy(checkNotNull(file.parentFile), guess.name, guess.source::matches) { stage ->
                  file.inputStream().use { input ->
                    stage.outputStream().use { out ->
                      val block = ByteArray(128 * 1024)
                      while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(block)
                        if (size < 0) break
                        out.write(block, 0, size)
                      }
                      out.fd.sync()
                    }
                  }
                  check(stage.length() == guess.source.bytes)
                }
              }
            }
          } finally { job = null }
        }
      }) { Text(stringResource(R.string.editor_copy) + " · " + guess.name) }
    }
  }
  if (preview) GuessPreview(file, guess, title) { preview = false }
}

@Composable
private fun GuessPreview(file: File, guess: Guess, title: String, close: () -> Unit) {
  var image by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
  var names by remember { mutableStateOf<String?>(null) }
  var page by remember { mutableIntStateOf(0) }
  var count by remember { mutableIntStateOf(1) }
  var failed by remember { mutableStateOf(false) }
  LaunchedEffect(page) {
    image = null
    failed = false
    try {
      withContext(Dispatchers.IO) {
        check(guess.source.matches())
        when {
          guess.archive -> names = ZipFile(file).use { zip ->
            zip.entries().asSequence().take(100).joinToString("\n") { it.name.take(180) }
          }
          guess.type == "pdf" -> {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val (frame, pages) = ThumbnailLoader.page(fd, page, 1536)
            count = pages
            image = frame
          }
          else -> image = ThumbnailLoader.image(file, 1536)
        }
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  WindowPrompt(close, title = { Text(title) }, text = {
    Column(Modifier.fillMaxWidth()) {
      val frame = image
      when {
        failed -> Text(stringResource(R.string.viewer_failed))
        names != null -> Text(names.orEmpty(), Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState()))
        frame != null -> Image(frame.asImageBitmap(), file.name, Modifier.fillMaxWidth().heightIn(max = 360.dp))
        else -> LoadingBar(Modifier.fillMaxWidth())
      }
      if (count > 1) Pages(page, count, Modifier, compact = true) { page = it }
    }
  }, confirmButton = { PearlButton(close) { Text(stringResource(R.string.properties_close)) } })
}
