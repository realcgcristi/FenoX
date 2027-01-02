package com.local.filemanager.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Base64
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.Operation
import com.local.filemanager.ui.theme.*
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*

internal suspend fun File.fingerprint(): String {
  val digest = MessageDigest.getInstance("SHA-256")
  val buffer = ByteArray(128 * 1024)
  inputStream().use { input ->
    while (true) {
      currentCoroutineContext().ensureActive()
      val size = input.read(buffer)
      if (size < 0) break
      digest.update(buffer, 0, size)
    }
  }
  return Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
}

private class Outgoing(
  val file: File,
  val snapshot: StorageItem,
  val hash: String,
  val pages: Int,
  val gps: Int,
  val metadata: Int,
) {
  val approved = mutableStateMapOf<Int, Boolean>()
  var page by mutableIntStateOf(0)
  var include by mutableStateOf(false)
  val complete get() = approved.size == pages
}

private suspend fun StorageItem.outgoing(context: Context): Outgoing {
  val file = File(path)
  check(matches() && bytes > 0 && file.parentFile?.parentFile == File(context.cacheDir, "photo-shares").canonicalFile)
  var count = 1
  var gps = R.string.review_unchecked
  var metadata = R.string.review_unchecked
  if (file.extension.equals("pdf", true)) {
    file.document(context).use { pdf ->
      count = pdf.numberOfPages
      val info = pdf.documentInformation
      metadata = if (pdf.documentCatalog.metadata != null || listOf(info.title, info.author, info.creator,
          info.producer, info.keywords, info.subject).any { !it.isNullOrBlank() }) R.string.review_possible
        else R.string.review_clear
    }
  } else {
    runCatching {
      val tags = ExifInterface(file)
      gps = if (tags.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null ||
        tags.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) != null ||
        tags.getAttribute(ExifInterface.TAG_GPS_ALTITUDE) != null) R.string.review_possible else R.string.review_clear
      metadata = if (listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_ARTIST,
          ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_IMAGE_DESCRIPTION,
          ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_XMP).any { !tags.getAttribute(it).isNullOrBlank() })
        R.string.review_possible else R.string.review_clear
    }
  }
  val digest = file.fingerprint()
  check(matches())
  return Outgoing(file, this, digest, count, gps, metadata)
}

private fun Bitmap.shareable(folder: File, number: String, lossless: Boolean): File {
  val png = hasAlpha() || lossless
  val output = File(folder, number + if (png) ".png" else ".jpg")
  check(output.createNewFile())
  output.outputStream().use {
    check(compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it))
  }
  return output
}

private suspend fun FileRepository.stageCopy(
  folder: File, entry: FileEntry, n: Int, progress: (String) -> Unit,
): StorageItem {
  val original = mediaInput(entry)
  val file = File(entry.path)
  val number = (n + 1).toString().padStart(2, '0')
  val copy = if (file.extension.equals("pdf", true)) {
    val source = PdfOrigin.open(context, file, false)
    val target = File(folder, "$number.pdf")
    source.flatten(context, target) { progress(number + "   ·   " + (it + 1) + "/" + source.count) }
    target
  } else {
    val bitmap = checkNotNull(render(file, 0, 2560)).first.asAndroidBitmap()
    try { bitmap.shareable(folder, number, false) } finally { bitmap.recycle() }
  }
  check(original.matches())
  return copy.snapshot()
}

@Composable
internal fun ReviewCopies(
  entries: List<FileEntry> = emptyList(),
  existing: List<StorageItem> = emptyList(),
  proof: Pair<File, String>? = null,
  painted: Bitmap? = null,
  cap: Long = Long.MAX_VALUE,
  close: () -> Unit,
  sent: () -> Unit = close,
) {
  val context = LocalContext.current
  val app = context.applicationContext
  val repo = remember { FileRepository(app) }
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  var files by remember { mutableStateOf<List<Outgoing>?>(null) }
  var index by remember { mutableIntStateOf(0) }
  var failed by remember { mutableStateOf(false) }
  var shared by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf("") }
  LaunchedEffect(Unit) {
    var pending: File? = null
    try {
      files = withContext(Dispatchers.IO) {
        val batch = if (existing.isNotEmpty()) existing else {
          val folder = shareFolder(app).canonicalFile
          pending = folder
          if (proof != null) {
            val sheet = proof.first
            check(sheet.canonicalFile == sheet && sheet.isFile && sheet.startsWith(repo.root))
            val copy = sheet.copyTo(File(folder, sheet.name))
            check(copy.fingerprint() == proof.second)
            listOf(copy.snapshot())
          } else if (painted != null) listOf(painted.shareable(folder, "01", true).snapshot())
          else entries.mapIndexed { i, entry ->
            progress = (i + 1).toString() + "/" + entries.size
            repo.stageCopy(folder, entry, i) { progress = it }
          }
        }
        check(batch.isNotEmpty() && batch.sumOf { it.bytes } <= cap)
        batch.map { it.outgoing(app) }
      }
      awaitCancellation()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
    catch (_: OutOfMemoryError) { failed = true }
    finally { if (!shared) withContext(Dispatchers.IO + NonCancellable) { pending?.deleteRecursively() } }
  }
  fun back() { if (work.busy) work.cancel() else close() }
  DocumentDialog(::back) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.review_outputs), ::back)
      val batch = files
      when {
        failed -> Text(stringResource(R.string.review_failed), Modifier.padding(14.dp))
        batch == null || work.busy -> {
          LoadingBar(Modifier.fillMaxWidth())
          Text(progress, Modifier.padding(14.dp))
        }
        else -> {
          val outgoing = batch[index]
          val selected = batch.filter { it.include && it.complete }
          if (batch.size > 1) LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(batch) { i, file ->
              ScopeButton(index == i, { index = i }, { Text((if (file.include) "✓ " else "") + file.file.name) })
            }
          }
          key(outgoing) {
            ReviewPage(outgoing, entries.isNotEmpty(), Modifier.weight(1f)) {
              if (index < batch.lastIndex) index++
            }
          }
          if (work.failed) Text(stringResource(R.string.share_failed), color = MaterialTheme.colorScheme.error)
          ActionButton({
            work.run({
              check(selected.isNotEmpty() && selected.sumOf { it.snapshot.bytes } <= cap)
              val approved = selected.mapIndexed { i, item ->
                progress = (i + 1).toString() + "/" + selected.size
                check(item.snapshot.matches() && item.file.fingerprint() == item.hash && item.snapshot.matches())
                item.file
              }
              checkNotNull(FileSharing.buildShareIntent(context, approved))
            }) { intent ->
              if (runCatching { context.startActivity(intent) }.isSuccess) {
                shared = true
                sent()
              } else work.failed = true
            }
          }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), enabled = selected.isNotEmpty()) {
            Text(stringResource(R.string.action_share) + " · " + stringResource(R.string.selected_count, selected.size) +
              " · " + formatSize(selected.sumOf { it.snapshot.bytes }))
          }
        }
      }
    }
  }
}

@Composable
private fun ReviewPage(item: Outgoing, flattened: Boolean, modifier: Modifier, next: () -> Unit) {
  val page = item.page
  var image by remember(page) { mutableStateOf<Bitmap?>(null) }
  var codes by remember(page) { mutableStateOf<List<Rect>?>(null) }
  var failed by remember(page) { mutableStateOf(false) }
  var code by remember(page) { mutableIntStateOf(-1) }
  val zoom = remember(page, code) { Zoom() }
  LaunchedEffect(page) {
    val result = render(item.file, page, 1940)
    if (result == null || maxOf(1, result.second) != item.pages) {
      failed = true
      return@LaunchedEffect
    }
    val bitmap = result.first.asAndroidBitmap()
    codes = withContext(Dispatchers.Default) { runCatching { bitmap.codes() }.getOrNull() }
    image = bitmap
  }
  val found = codes
  val bitmap = image
  Column(modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
    Text(item.file.name + "   ·   " + formatSize(item.snapshot.bytes), style = MaterialTheme.typography.titleSmall)
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      when {
        failed -> Text(stringResource(R.string.review_failed))
        bitmap == null -> LoadingBar(Modifier.fillMaxWidth())
        else -> {
          val focus = remember(page, code, bitmap) {
            val rect = found?.getOrNull(code)
            if (rect == null) bitmap else Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width(), rect.height())
          }
          Picture(focus.asImageBitmap(), item.file.name, zoom)
        }
      }
    }
    if (item.pages > 1) Pages(page, item.pages, Modifier, compact = true) { item.page = it }
    Column(Modifier.fillMaxWidth().heightIn(max = 132.dp).verticalScroll(rememberScrollState())) {
      Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        Text("GPS · " + stringResource(item.gps) + "   /   " + stringResource(R.string.action_properties) + " · " +
          stringResource(item.metadata), style = MaterialTheme.typography.labelMedium)
        PearlButton({ code = if (code + 1 == found?.size) -1 else code + 1 }, enabled = !found.isNullOrEmpty()) {
          Text(stringResource(R.string.review_detect) + " · " +
            (found?.size?.toString() ?: stringResource(R.string.review_unchecked)))
        }
      }
      Text(stringResource(R.string.review_files), style = MaterialTheme.typography.bodySmall)
      if (flattened) Text(stringResource(R.string.review_flat), style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(R.string.review_pages, item.approved.size, item.pages), Modifier.weight(1f),
        style = MaterialTheme.typography.labelMedium)
      BorderButton({
        if (item.include) item.include = false
        else {
          item.approved[page] = true
          if (item.complete) {
            item.include = true
            next()
          } else item.page = (0 until item.pages).first { it !in item.approved }
        }
      }, enabled = bitmap != null && code == -1) {
        Text(stringResource(when {
          item.include -> R.string.review_omit
          item.pages == 1 || item.complete -> R.string.review_include
          else -> R.string.review_page
        }))
      }
    }
  }
}
