package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.transfer.version
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import org.eclipse.jgit.merge.MergeAlgorithm
import org.eclipse.jgit.merge.MergeFormatter

internal suspend fun hexCopy(repo: FileRepository, file: File, id: String, offset: Long, bytes: ByteArray, insert: Boolean): File {
  require(file.ordinary(repo.root) && bytes.isNotEmpty() && offset in 0..file.length())
  require(insert || bytes.size <= file.length() - offset)
  return repo.mediaCopy(file.parentFile!!, file.name, { version(file) == id }) { stage ->
    file.inputStream().use { input ->
      stage.outputStream().use { output ->
        val buffer = ByteArray(128 * 1024)
        suspend fun copy(length: Long) {
          var left = length
          while (left > 0) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            check(n > 0)
            output.write(buffer, 0, n)
            left -= n
          }
        }
        copy(offset)
        output.write(bytes)
        if (!insert) input.channel.position(offset + bytes.size)
        copy(input.channel.size() - input.channel.position())
        output.fd.sync()
      }
    }
  }
}

@Composable
internal fun HexEdit(file: File, first: Long, close: () -> Unit) {
  val context = LocalContext.current
  var offset by remember { mutableStateOf("0x" + first.toString(16)) }
  var values by remember { mutableStateOf("") }
  var insert by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  val at = offset.trim().lowercase().removePrefix("0x").toLongOrNull(16)
  val data = values.filterNot(Char::isWhitespace)
  val valid = data.length in 2..8192 && data.length % 2 == 0 && data.all { it.digitToIntOrNull(16) != null }
  val preview by produceState<Pair<String, String>?>(null, at) {
    value = null
    if (at == null || at !in 0..file.length()) return@produceState
    value = withContext(Dispatchers.IO) {
      runCatching {
        val token = requireNotNull(version(file))
        val row = RandomAccessFile(file, "r").use { input ->
          input.seek(at)
          ByteArray(minOf(16L, input.length() - at).toInt()).also { input.readFully(it) }
        }
        token to row.joinToString(" ") { (it.toInt() and 255).toString(16).padStart(2, '0') }
      }.getOrNull()
    }
  }
  Workshop(R.string.hex_viewer, close) { work ->
    val result = saved
    if (result == null) {
      Detail(file.name)
      ShortField(R.string.hex_offset, offset) { offset = it.take(18) }
      Detail(preview?.second ?: "…")
      EntryField(values, { values = it.take(12288) }, Modifier.fillMaxWidth().heightIn(max = 160.dp),
        label = { Text("Hex") })
      Choice(R.string.hex_insert, insert) { insert = it }
      val id = preview?.first
      Run(R.string.editor_copy, at != null && id != null && valid && (insert || data.length / 2 <= file.length() - at)) {
        val bytes = data.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        work.run({ hexCopy(FileRepository(context), file, requireNotNull(id), requireNotNull(at), bytes, insert) }) { saved = it }
      }
    } else {
      Detail(result.path)
      com.local.filemanager.ui.browser.SheetDone(close)
    }
  }
}

internal fun mergeText(files: List<File>): Pair<String, Boolean> {
  require(files.size == 3 && files.distinct().size == 3)
  val input = files.map {
    require(it.isFile && it.canonicalFile == it && it.length() <= 512 * 1024)
    val raw = it.readBytes()
    raw.decodeToString(throwOnInvalidSequence = true)
    require(!RawText.isBinary(raw))
    RawText(raw)
  }
  val merged = MergeAlgorithm().merge(RawTextComparator.DEFAULT, input[0], input[1], input[2])
  val stream = ByteArrayOutputStream()
  MergeFormatter().formatMergeDiff3(stream, merged, files.map { it.name }, Charsets.UTF_8)
  return stream.toString("UTF-8") to merged.containsConflicts()
}

@Composable
internal fun MergeThree(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current
  var files by remember { mutableStateOf(entries.map { File(it.path) }) }
  var result by remember(files) { mutableStateOf<String?>(null) }
  var stamps by remember(files) { mutableStateOf(emptyList<String>()) }
  var conflict by remember(files) { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  Workshop(R.string.merge_three, close) { work ->
    if (saved != null) {
      Detail(saved!!.path)
      com.local.filemanager.ui.browser.SheetDone(close)
    } else {
      val text = result
      if (text == null) {
        files.forEachIndexed { index, file ->
          Detail(stringResource(listOf(R.string.base_copy, R.string.paste_existing, R.string.paste_incoming)[index]))
          Text(file.name, Modifier.fillMaxWidth().clickable {
            files = listOf(file) + (files - file)
          }.padding(vertical = 14.dp))
        }
        Option(R.string.compare_swap, Icons.Rounded.SwapVert) { files = listOf(files[0], files[2], files[1]) }
        Run(R.string.sync_preview) {
          work.run({
            val ids = files.map { requireNotNull(version(it)) }
            ids to mergeText(files)
          }) { (ids, row) -> stamps = ids; result = row.first; conflict = row.second }
        }
      } else {
        val markers = conflict && text.lineSequence().any { it.startsWith("<<<<<<<") || it.startsWith(">>>>>>>") || it.startsWith("|||||||") }
        if (markers) Detail(stringResource(R.string.sync_conflicts))
        EntryField(text, { result = it }, Modifier.fillMaxWidth().heightIn(min = 142.dp, max = 310.dp),
          label = { Text(stringResource(R.string.merge_three)) })
        Run(R.string.editor_copy, !markers && text.isNotEmpty()) {
          work.run({
            FileRepository(context).mediaCopy(files.first().parentFile!!, files.first().name,
              { files.map(::version) == stamps }) { it.writeText(text) }
          }) { saved = it }
        }
        Option(R.string.navigate_up, Icons.Rounded.ArrowUpward) { result = null }
      }
    }
  }
}
