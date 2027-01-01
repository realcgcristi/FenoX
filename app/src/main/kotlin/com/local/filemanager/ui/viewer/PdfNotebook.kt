package com.local.filemanager.ui.viewer

import android.content.Context
import android.os.Environment
import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Run
import com.local.filemanager.ui.browser.Workshop
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal fun PdfInfo.canNote(context: Context) = version != null && password == null &&
  file.startsWith(Environment.getExternalStorageDirectory()) && "/." !in file.path &&
  SettingsStore.get(context).let { it.recording && !it.omitted(file.path) }

private data class Quote(val page: Int, val text: String, val comment: String)

private class Notes(private val context: Context, private val info: PdfInfo) {
  private val file = info.file
  private val key = UUID.nameUUIDFromBytes((file.path + ":" + info.version).toByteArray())
  private val record = AtomicFile(File(context.noBackupFilesDir, "quotes/$key.json"))

  private fun current() = info.canNote(context) && stamp(file.path) == info.version

  private fun read(): List<Quote> {
    val bytes = try { record.readFully() } catch (_: java.io.FileNotFoundException) { return emptyList() }
    val rows = JSONArray(String(bytes, Charsets.UTF_8))
    return List(rows.length()) {
      val row = rows.getJSONObject(it)
      Quote(row.getInt("page"), row.getString("text"), row.getString("comment"))
    }
  }

  suspend fun load(): List<Quote> = withContext(Dispatchers.IO) {
    check(current() && info.extractable())
    synchronized(Notes::class.java) { read() }
  }

  suspend fun save(before: List<Quote>, after: List<Quote>): List<Quote> {
    check(current() && info.extractable())
    val rows = JSONArray()
    for (item in after) rows.put(JSONObject().put("page", item.page).put("text", item.text).put("comment", item.comment))
    val data = rows.toString().toByteArray()
    require(data.size <= 4 * 1024 * 1024)
    synchronized(Notes::class.java) {
      check(current() && read() == before)
      if (after.isEmpty()) record.delete() else {
        val output = record.startWrite()
        try {
          output.write(data)
          record.finishWrite(output)
        } catch (error: Throwable) {
          record.failWrite(output)
          throw error
        }
      }
    }
    return after
  }

  suspend fun export(quotes: List<Quote>): File {
    check(current() && info.extractable())
    val snapshot = file.snapshot()
    return FileRepository(context).mediaCopy(checkNotNull(file.parentFile), file.nameWithoutExtension.take(80) + ".zip",
      { current() && snapshot.matches() }) { target ->
      val sha = MessageDigest.getInstance("SHA-256")
      ZipOutputStream(target.outputStream().buffered()).use { zip ->
        zip.putNextEntry(ZipEntry("source.pdf"))
        file.inputStream().use { input ->
          val buffer = ByteArray(128 * 1024)
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            sha.update(buffer, 0, n)
            zip.write(buffer, 0, n)
          }
        }
        zip.closeEntry()
        zip.putNextEntry(ZipEntry("notes.md"))
        fun line(text: String) = zip.write((text + "\n").toByteArray())
        line("# " + context.getString(R.string.media_notes) + "\n")
        file.name.lineSequence().forEach { line("    " + it) }
        line("    " + Instant.ofEpochMilli(snapshot.modified))
        line("    SHA-256 " + sha.digest().toHexString())
        for (quote in quotes) {
          currentCoroutineContext().ensureActive()
          val page = quote.page + 1
          line("\n## [PDF · $page](source.pdf#page=$page)\n")
          quote.text.lineSequence().forEach { line(">     " + it) }
          line("")
          quote.comment.lineSequence().forEach { line("    " + it) }
        }
        zip.closeEntry()
      }
    }
  }
}

@Composable
internal fun PdfNotebook(reader: Reader, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val notes = remember(reader) { Notes(context, reader.info) }
  val selection = reader.selection
  var rows by remember(reader) { mutableStateOf<List<Quote>?>(null) }
  var failed by remember(reader) { mutableStateOf(false) }
  var text by remember(selection) { mutableStateOf("") }
  var removing by remember { mutableIntStateOf(-1) }
  var saved by remember { mutableStateOf<File?>(null) }
  LaunchedEffect(notes) {
    try { rows = notes.load() }
    catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { failed = true }
  }
  Workshop(R.string.media_notes, close) { work ->
    val list = rows
    if (failed || !reader.info.canNote(context)) {
      Detail(stringResource(R.string.pdf_unsupported))
      return@Workshop
    }
    if (list == null) {
      LoadingBar(Modifier.fillMaxWidth())
      return@Workshop
    }
    if (selection != null) {
      Detail(stringResource(R.string.viewer_page, selection.page + 1, reader.count))
      Detail(selection.selected)
      EntryField(text, { text = it.take(4096) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.media_notes)) })
      Run(R.string.editor_save, selection.selected.isNotBlank()) {
        val next = Quote(selection.page, selection.selected, text.trim())
        work.run({ notes.save(list, list + next) }) {
          rows = it
          reader.selection = null
          saved = null
        }
      }
    } else if (list.isEmpty()) {
      Run(R.string.pdf_select) {
        close()
        reader.request = PdfRequest(reader.page, PdfTool.Select)
      }
    }
    if (list.isNotEmpty()) {
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
        itemsIndexed(list) { index, quote ->
          PearlButton({ reader.selection = null; close(); reader.jump(quote.page) }, Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
              Text(stringResource(R.string.viewer_page, quote.page + 1, reader.count))
              Text(quote.text, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
              if (quote.comment.isNotBlank()) Text(quote.comment, style = MaterialTheme.typography.bodySmall)
            }
          }
          if (removing == index) Row {
            PearlButton({
              work.run({ notes.save(list, list.toMutableList().apply { removeAt(index) }) }) {
                rows = it
                removing = -1
                saved = null
              }
            }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            PearlButton({ removing = -1 }) { Text(stringResource(R.string.rename_cancel)) }
          } else PearlButton({ removing = index }) { Text(stringResource(R.string.action_delete)) }
        }
      }
      Detail(stringResource(R.string.pdf_original))
      PearlButton({ work.run({ notes.export(list) }) { saved = it } }, Modifier.fillMaxWidth()) {
        Text("ZIP · Markdown + PDF (" + stringResource(R.string.base_copy) + ")")
      }
      saved?.let { Detail(stringResource(R.string.editor_saved, it.path)) }
    }
  }
}
