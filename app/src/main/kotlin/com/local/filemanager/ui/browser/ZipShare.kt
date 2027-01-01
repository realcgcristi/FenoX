package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.viewer.shareFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*

private class ShareBundle(val entries: List<ArchiveSource>, val missing: List<String>) {
  val bytes = entries.sumOf { it.size }
  val rows = entries.map { if (it.folder) it.name + "/" else it.name + " · " + formatSize(it.size) }

  suspend fun write(context: Context, folder: File, name: String, status: (String) -> Unit): File {
    val job = currentCoroutineContext()
    val destination = File(folder, name)
    check(folder.usableSpace > 16_777_216L + bytes && FileOperations.isValidName(name))
    ZipOutputStream(destination.outputStream().buffered()).use { zip ->
      val buffer = ByteArray(65536)
      for (item in entries) {
        job.ensureActive()
        status(item.name)
        val entry = ZipEntry(if (item.folder) item.name + "/" else item.name)
        entry.time = item.file.lastModified()
        zip.putNextEntry(entry)
        item.read(buffer, { job.ensureActive() }) { n -> zip.write(buffer, 0, n) }
        zip.closeEntry()
      }
    }
    for (item in entries) { job.ensureActive(); item.unchanged() }
    check(FileRepository(context).hasStorageAccess())
    return destination
  }
}

private suspend fun prepare(context: Context, selected: List<FileEntry>, hidden: Boolean): ShareBundle {
  val repo = FileRepository(context)
  check(repo.hasStorageAccess())
  val job = currentCoroutineContext()
  val entries = mutableListOf<ArchiveSource>()
  val missing = mutableListOf<String>()
  val known = hashSetOf<String>()
  val roots = hashSetOf<String>()
  var budget = 8 * 1024 * 1024
  fun visit(file: File, name: String, depth: Int, expected: FileEntry? = null) {
    job.ensureActive()
    if (!known.add(file.path)) return
    budget -= name.length
    require(known.size <= 50000 && depth <= 64 && name.length <= 4096 && budget >= 0)
    val source = runCatching {
      check(file.startsWith(repo.root) && file != repo.root && FileOperations.isValidName(file.name))
      check(!file.name.any(Char::isISOControl) && file.canRead())
      if (expected != null) {
        val current = checkNotNull(file.localEntry())
        check(current.isDirectory == expected.isDirectory && (expected.inode == 0L ||
          current.inode == expected.inode && current.changed == expected.changed))
      }
      ArchiveSource(file, name)
    }.getOrNull()
    if (source == null || !hidden && depth > 1 && file.isHidden) {
      missing += name
      return
    }
    if (source.folder) {
      val children = file.listFiles()
      if (children == null) {
        missing += name
        return
      }
      entries += source
      for (child in children) visit(child, name + "/" + child.name, depth + 1)
    } else entries += source
  }
  for (item in selected.sortedBy { it.path.length }) {
    var name = item.name
    var i = 0
    while (!roots.add(name.lowercase())) name = FileOperations.numberedName(item.name, item.isDirectory, ++i)
    visit(File(item.path), name, 1, item)
  }
  return ShareBundle(entries, missing)
}

@Composable
internal fun ZipShare(entries: List<FileEntry>, close: () -> Unit, shared: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var hidden by rememberSaveable { mutableStateOf(false) }
  var bundle by remember { mutableStateOf<ShareBundle?>(null) }
  var status by remember { mutableStateOf("") }
  var failed by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf<Job?>(null) }
  val name = entries.singleOrNull()?.name?.plus(".zip")?.takeIf(FileOperations::isValidName) ?: "FenoX.zip"
  LaunchedEffect(entries, hidden) {
    failed = false
    bundle = null
    try { bundle = withContext(Dispatchers.IO) { prepare(context, entries, hidden) } }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  fun dismiss() {
    sending?.cancel()
    close()
  }
  BrowserSheet(stringResource(R.string.share_zip), ::dismiss) {
    Detail(stringResource(R.string.share_zip_note))
    if (failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
    val review = bundle
    if (sending != null || review == null && !failed) {
      androidx.compose.material3.LinearProgressIndicator()
      if (status.isNotEmpty()) Detail(status)
    } else {
      Choice(R.string.show_hidden, hidden) { bundle = null; hidden = it }
      if (review != null) {
        Text(name + " · " + pluralStringResource(R.plurals.items_count, review.entries.size, review.entries.size) +
          " · " + formatSize(review.bytes))
        if (review.missing.isNotEmpty()) {
          Detail(stringResource(R.string.setup_skipped, review.missing.size))
          ReviewRows(review.missing)
        }
        ReviewRows(review.rows)
        Run(R.string.share_zip, review.entries.isNotEmpty()) {
          failed = false
          sending = scope.launch {
            var pending: File? = null
            try {
              val intent = withContext(Dispatchers.IO) {
                val folder = shareFolder(context)
                pending = folder
                val file = review.write(context, folder, name) { status = it }
                checkNotNull(FileSharing.buildShareIntent(context, listOf(file)))
              }
              context.startActivity(intent)
              pending = null
              shared()
              close()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally {
              withContext(NonCancellable + Dispatchers.IO) { pending?.deleteRecursively() }
              sending = null
            }
          }
        }
      }
    }
    Run(R.string.rename_cancel, action = ::dismiss)
  }
}
