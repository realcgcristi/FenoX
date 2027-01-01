package com.local.filemanager.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.mediaCopy
import com.local.filemanager.ui.viewer.snapshot
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*

internal suspend fun FileRepository.patch(file: File, page: LogPage, original: String, replacement: String): File {
  val before = file.snapshot()
  require(before.bytes == page.bytes && file.lastModified() == page.modified)
  val job = currentCoroutineContext()
  return mediaCopy(checkNotNull(file.parentFile), file.name, { before.matches() && file.lastModified() == page.modified }) { target ->
    RandomAccessFile(file, "r").use { input ->
      val log = Log(input, page.modified, page.codec)
      val first = log.boundary(page.number)
      val end = log.boundary(page.number + 1)
      input.seek(first)
      val bytes = ByteArray((end - first).toInt()).also { input.readFully(it) }
      val source = Document(file, page.codec.prefix + bytes, page.codec)
      check(source.text == original)
      val updated = source.encode(replacement, source.format)
      input.seek(0)
      target.outputStream().use { output ->
        val buffer = ByteArray(128 * 1024)
        fun until(position: Long) {
          while (input.filePointer < position) {
            job.ensureActive()
            val n = input.read(buffer, 0, minOf(position - input.filePointer, buffer.size.toLong()).toInt())
            check(n > 0)
            output.write(buffer, 0, n)
          }
        }
        until(first)
        output.write(updated, page.codec.prefix.size, updated.size - page.codec.prefix.size)
        input.seek(end)
        until(page.bytes)
        output.fd.sync()
      }
    }
  }
}

@Composable
internal fun PageEditor(repo: FileRepository, file: File, page: LogPage, close: () -> Unit) {
  val scope = rememberCoroutineScope()
  var field by remember { mutableStateOf<CodeField?>(null) }
  var original by remember { mutableStateOf("") }
  var input by remember { mutableStateOf<Draft?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var job by remember { mutableStateOf<Job?>(null) }
  var saved by remember { mutableStateOf<File?>(null) }
  var discard by remember { mutableStateOf(false) }
  LaunchedEffect(file, page) {
    try {
      val draft = withContext(Dispatchers.IO) {
        RandomAccessFile(file, "r").use {
          check(it.length() == page.bytes && file.lastModified() == page.modified)
          Log(it, page.modified, page.codec).at(page.number, page).draft
        }
      }
      draft.locate(page.draft.caret.coerceIn(0, draft.length))
      original = draft.text()
      input = draft
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = R.string.editor_read }
  }
  val draft = input
  fun leave() {
    when {
      job != null -> job?.cancel()
      draft?.dirty == true && saved == null -> discard = true
      else -> close()
    }
  }
  BackHandler { leave() }
  Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
    CompactBar(title = { Text(stringResource(R.string.viewer_page, page.number + 1, page.pages)) },
      navigationIcon = { ToolButton(::leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up)) } },
      actions = {
        ToolButton({ field?.replay(false) }, enabled = draft?.canUndo == true && job == null && saved == null) {
          Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
        }
        ToolButton({ field?.replay(true) }, enabled = draft?.canRedo == true && job == null && saved == null) {
          Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
        }
      })
    if (error != 0) Text(stringResource(error), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
    if (job != null || draft == null && error == 0) Meter(Modifier.fillMaxWidth())
    if (draft != null) {
      Box(Modifier.fillMaxWidth().weight(1f)) {
        Source(draft, languages[file.extension.lowercase()], null, job != null || saved != null, true, true, page.first) { field = it }
      }
      Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val result = saved
        if (result != null) {
          Text(stringResource(R.string.editor_saved, result.name), Modifier.weight(1f))
          PearlButton(close) { Text(stringResource(R.string.review_done)) }
        } else {
          Text(formatSize(page.bytes) + " · " + page.codec.label, Modifier.weight(1f))
          ActionButton({
            val text = draft.text()
            error = 0
            job = scope.launch {
              try {
                saved = withContext(Dispatchers.IO) { repo.patch(file, page, original, text) }
              } catch (e: CancellationException) { throw e }
              catch (_: Exception) { error = R.string.editor_write }
              finally { job = null }
            }
          }, enabled = draft.dirty && job == null) { Text(stringResource(R.string.editor_copy)) }
        }
      }
    }
  }
  if (discard) WindowPrompt({ discard = false }, title = { Text(stringResource(R.string.editor_unsaved)) },
    confirmButton = { ActionButton(close) { Text(stringResource(R.string.editor_discard)) } },
    dismissButton = { PearlButton({ discard = false }) { Text(stringResource(R.string.rename_cancel)) } })
}
