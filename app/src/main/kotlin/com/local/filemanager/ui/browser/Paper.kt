package com.local.filemanager.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*

private fun lines(items: List<FileEntry>, mode: Int, order: Int): String {
  val sorted = when (order) {
    1 -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    2 -> items.sortedBy { it.path }
    else -> items
  }
  var base = File(sorted.first().path).parentFile
  if (mode == 2) for (item in sorted) {
    while (base != null && !File(item.path).startsWith(base)) base = base.parentFile
  }
  val text = StringBuilder()
  for (entry in sorted) {
    val path = when (mode) {
      0 -> entry.name
      1 -> entry.path
      2 -> base?.let { File(entry.path).relativeTo(it).path } ?: entry.path
      else -> {
        val label = entry.name.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
        "[$label](${Uri.fromFile(File(entry.path)).toString().replace("(", "%28").replace(")", "%29")})"
      }
    }
    if (text.isNotEmpty()) text.append('\n')
    text.append(path)
    require(text.length <= 180000)
  }
  return text.toString()
}

@Composable
internal fun CopyList(entries: List<FileEntry>, close: () -> Unit) {
  val app = LocalContext.current
  var mode by remember { mutableIntStateOf(0) }
  var order by remember { mutableIntStateOf(0) }
  var failed by remember { mutableStateOf(false) }
  val text by key(entries, mode, order) { produceState<String?>(null, entries, mode, order) {
    value = null
    failed = false
    val current = mode
    val sort = order
    value = withContext(Dispatchers.Default) { runCatching { lines(entries, current, sort) }.getOrNull() }
    failed = value == null
  } }
  val choices = listOf(stringResource(R.string.batch_name), stringResource(R.string.properties_path),
    stringResource(R.string.relative_paths), "Markdown")
  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    choices.forEachIndexed { index, label -> ScopeButton(mode == index, { mode = index }, { Text(label) }) }
  }
  Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for ((i, title) in listOf(R.string.list_view, R.string.batch_name, R.string.properties_path).withIndex()) {
      ScopeButton(order == i, { order = i }, { Text(stringResource(title)) })
    }
  }
  if (failed) Detail(stringResource(R.string.action_problem))
  val ready = text
  if (ready != null) {
    Text(ready.lineSequence().take(3).joinToString("\n"), style = MaterialTheme.typography.bodySmall, maxLines = 6)
    BorderButton({
      try {
        app.getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(ClipData.newPlainText(choices[mode], ready))
        close()
      } catch (_: RuntimeException) { failed = true }
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_copy) + " · " + entries.size) }
  }
}

private data class Paper(val text: String?, val uri: Uri?, val ext: String, val size: Long)

private fun paper(context: Context, item: ClipData.Item): Paper? {
  val uri = item.uri?.takeIf { it.scheme == "content" }
  if (uri != null) {
    val type = context.contentResolver.getType(uri)?.lowercase()
    if (type in listOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/heic", "image/avif", "image/bmp")) {
      val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return null
      return Paper(null, uri, ext, context.contentResolver.sizeOf(uri))
    }
  }
  val text = item.text?.toString()?.takeIf { it.isNotEmpty() } ?: return null
  return Paper(text, null, "txt", text.toByteArray().size.toLong())
}

internal suspend fun saveText(app: Context, parent: File, name: String, text: String): String =
  Paper(text, null, "", text.toByteArray().size.toLong()).save(app, parent, name)

private suspend fun Paper.save(app: Context, parent: File, name: String): String {
  val repo = FileRepository(app)
  require(parent.ordinary(repo.root) && parent.isDirectory && FileOperations.isValidName(name))
  val identity = checkNotNull(stamp(parent.path, true))
  val target = File(parent, name)
  require(target.ordinary(repo.root) && !target.exists() && !TransferService.inUse(target.path))
  val tmp = File(parent, ".fenox-${UUID.randomUUID()}.part")
  check(tmp.createNewFile())
  try {
    val source = if (uri != null) checkNotNull(app.contentResolver.openInputStream(uri)) else checkNotNull(text).byteInputStream()
    source.use { input ->
      tmp.outputStream().use { out ->
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
          currentCoroutineContext().ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          total += n
          check(n > 0 && total <= 128L * 1024 * 1024)
          out.write(buffer, 0, n)
        }
        check(total > 0 && (size < 0 || total == size))
        out.fd.sync()
      }
    }
    if (uri != null) {
      val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
      android.graphics.BitmapFactory.decodeFile(tmp.path, bounds)
      check(bounds.outWidth > 0 && bounds.outHeight > 0)
    }
    val job = currentCoroutineContext()
    Trash.transfer(tmp, target, false) { job.isActive && stamp(parent.path, true) == identity && parent.ordinary(repo.root) }
    repo.notifyFilesChanged(listOf(target.path))
    TransferService.changed()
    return target.path
  } finally { tmp.delete() }
}

@Composable
internal fun PasteFile(path: String, close: () -> Unit) {
  val context = LocalContext.current
  val reveal = LocalReveal.current
  val clip = remember { runCatching {
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount == 1 }?.getItemAt(0)
  }.getOrNull() }
  val result by produceState<Result<Paper?>?>(null, clip) {
    value = withContext(Dispatchers.IO) { runCatching { clip?.let { paper(context, it) } } }
  }
  Workshop(R.string.paste_file, close) { work ->
    val content = result?.getOrNull()
    if (result == null) LoadingBar(Modifier.fillMaxWidth())
    else if (content == null) Detail(stringResource(R.string.paste_error_not_found))
    else {
      val prefix = stringResource(R.string.clipboard)
      var name by remember(prefix, content.ext) { mutableStateOf(prefix + "." + content.ext) }
      ShortField(R.string.batch_name, name) { name = it.take(255) }
      if (content.text != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (ext in listOf("txt", "md")) ScopeButton(name.endsWith(".$ext"), {
            name = name.substringBeforeLast('.') + "." + ext
          }, { Text(ext.uppercase()) })
        }
        Text(content.text.take(500), maxLines = 5, style = MaterialTheme.typography.bodySmall)
      }
      Detail(path + " · " + if (content.size >= 0) formatSize(content.size) else stringResource(R.string.unknown))
      Run(R.string.editor_save, FileOperations.isValidName(name) &&
        (if (content.uri != null) name.endsWith("." + content.ext, true) else name.substringAfterLast('.').lowercase() in listOf("txt", "md"))) {
        work.run({ content.save(context, File(path), name) }) { close(); reveal?.invoke(it) }
      }
    }
  }
}
