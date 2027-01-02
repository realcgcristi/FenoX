package com.local.filemanager.ui.viewer

import android.content.Context
import android.os.Environment
import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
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
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.theme.ActionButton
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

internal data class NotebookRevision(val source: File, val rows: List<Quote>, val anonymous: Boolean) {
  fun merge(current: List<Quote>, pages: Int): List<Quote>? {
    if (rows.any { it.page !in 0 until pages }) return null
    val known = current.toHashSet()
    val extra = rows.filter { known.add(it) }
    return if (extra.isEmpty()) null else current + extra
  }
}

internal class Notes(private val context: Context, private val info: PdfInfo) {
  private val file = info.file
  private val folder = File(context.noBackupFilesDir, "quotes")
  private val key = UUID.nameUUIDFromBytes((file.path + ":" + info.version).toByteArray())
  private val legacy = AtomicFile(File(folder, "$key.json"))
  private val history = File(folder, "paths/" +
    MessageDigest.getInstance("SHA-256").digest(file.path.toByteArray()).toHexString())
  private lateinit var record: AtomicFile

  private fun current() = info.canNote(context) && file.canonicalFile == file && stamp(file.path) == info.version

  private fun link() {
    val marker = File(history, record.baseFile.nameWithoutExtension)
    if (marker.isFile) return
    check(history.mkdirs() || history.isDirectory)
    check(marker.createNewFile())
  }

  private fun read(source: AtomicFile = record): List<Quote> {
    val bytes = try { source.readFully() } catch (missing: java.io.FileNotFoundException) {
      if (source.baseFile.exists()) throw missing
      return emptyList()
    }
    val rows = JSONArray(String(bytes, Charsets.UTF_8))
    return List(rows.length()) {
      val row = rows.getJSONObject(it)
      val points = row.optJSONArray("areas")
      val areas = if (points == null) emptyList() else List(points.length() / 4) { i ->
        val at = i * 4
        Rect(points.getDouble(at).toFloat(), points.getDouble(at + 1).toFloat(),
          points.getDouble(at + 2).toFloat(), points.getDouble(at + 3).toFloat()).also { box ->
          require(!box.isEmpty && box.left >= 0f && box.right <= 1f && box.top >= 0f && box.bottom <= 1f)
        }
      }
      Quote(row.getInt("page"), row.getString("text"), row.getString("comment"), areas,
        row.optString("origin", ""), row.optString("author", ""))
    }
  }

  private fun write(after: List<Quote>) {
    if (after.isEmpty()) {
      record.delete()
      File(history, record.baseFile.nameWithoutExtension).delete()
      return
    }
    val rows = JSONArray()
    for (item in after) {
      val row = JSONObject().put("page", item.page).put("text", item.text).put("comment", item.comment)
      if (item.regions.isNotEmpty()) {
        val points = JSONArray()
        for (box in item.regions) {
          points.put(box.left.toDouble()).put(box.top.toDouble()).put(box.right.toDouble()).put(box.bottom.toDouble())
        }
        row.put("areas", points)
      }
      if (item.origin.isNotEmpty()) row.put("origin", item.origin)
      if (item.author.isNotEmpty()) row.put("author", item.author)
      rows.put(row)
    }
    val data = rows.toString().toByteArray()
    require(data.size <= 4 * 1024 * 1024)
    link()
    val output = record.startWrite()
    try {
      output.write(data)
      record.finishWrite(output)
    } catch (error: Throwable) {
      record.failWrite(output)
      throw error
    }
    check(read() == after)
  }

  suspend fun load(): List<Quote> = withContext(Dispatchers.IO) {
    check(current() && info.extractable())
    val sha = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(128 * 1024)
      while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        sha.update(buffer, 0, n)
      }
    }
    record = AtomicFile(File(folder, sha.digest().toHexString() + ".json"))
    synchronized(Notes::class.java) {
      check(current())
      val existing = read()
      val old = read(legacy)
      if (old.isEmpty()) {
        if (existing.isNotEmpty()) runCatching { link() }
        existing
      } else {
        val all = existing + old.filterNot { it in existing }
        write(all)
        legacy.delete()
        all
      }
    }
  }

  fun older(anonymous: Boolean = false): List<File> = synchronized(Notes::class.java) {
    check(current())
    val candidates = if (anonymous) {
      folder.listFiles().orEmpty().map { File(folder, it.name.removeSuffix(".bak")) }
        .filter { it != legacy.baseFile && it.extension == "json" && it.nameWithoutExtension.length == 36 }
    } else {
      val digest = Regex("[0-9a-f]{64}")
      history.listFiles().orEmpty().filter { it.isFile && digest.matches(it.name) }
        .map { File(folder, it.name + ".json") }
    }
    candidates.filter { it != record.baseFile && (it.isFile || File(folder, it.name + ".bak").isFile) }
      .distinct().sortedByDescending { it.lastModified() }
  }

  fun recover(source: File, anonymous: Boolean = false): NotebookRevision = synchronized(Notes::class.java) {
    check(source in older(anonymous) && source.canonicalFile == File(folder.canonicalFile, source.name))
    NotebookRevision(source, read(AtomicFile(source)), anonymous)
  }

  suspend fun save(before: List<Quote>, after: List<Quote>, prior: NotebookRevision? = null): List<Quote> {
    check(current() && info.extractable())
    synchronized(Notes::class.java) {
      if (prior != null) check(recover(prior.source, prior.anonymous) == prior)
      check(current() && read() == before)
      write(after)
    }
    return after
  }

  suspend fun annotate(quotes: List<Quote>): File {
    check(current() && info.extractable())
    val snapshot = file.snapshot()
    return FileRepository(context).mediaCopy(checkNotNull(file.parentFile), file.name,
      { current() && snapshot.matches() }) { target ->
      file.annotate(context, target, quotes)
    }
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
          if (quote.author.isNotBlank()) quote.author.lineSequence().forEach { line("    " + it) }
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
private fun Quote.Summary(count: Int) {
  Text(stringResource(R.string.viewer_page, page + 1, count))
  if (author.isNotBlank()) Text(author, style = MaterialTheme.typography.labelMedium, maxLines = 1)
  if (text.isNotBlank() || regions.isNotEmpty()) {
    Text(text.ifBlank { stringResource(R.string.markup_highlight) },
      style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
  }
  if (comment.isNotBlank() && comment != text) {
    Text(comment, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun PdfNotebook(reader: Reader, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val notes = remember(reader) { Notes(context, reader.info) }
  val privateNotes = remember(reader) { reader.info.canNote(context) } && reader.info.canNote(context)
  val selection = reader.selection.takeIf { privateNotes }
  var rows by remember(reader) { mutableStateOf<List<Quote>?>(null) }
  var previous by remember(reader) { mutableStateOf<List<File>>(emptyList()) }
  var legacy by remember(reader) { mutableStateOf<List<File>>(emptyList()) }
  var recovery by remember(reader) { mutableStateOf<NotebookRevision?>(null) }
  var older by remember(reader) { mutableStateOf(false) }
  var anonymous by remember(reader) { mutableStateOf(false) }
  var margins by remember(reader) { mutableStateOf<Margins?>(null) }
  var failed by remember(reader) { mutableStateOf(false) }
  var unreadable by remember(reader) { mutableStateOf(false) }
  var text by remember(selection) { mutableStateOf("") }
  var query by remember { mutableStateOf("") }
  var removing by remember { mutableIntStateOf(-1) }
  var saved by remember { mutableStateOf<File?>(null) }
  LaunchedEffect(notes, privateNotes) {
    if (privateNotes) try {
      rows = notes.load()
      previous = withContext(Dispatchers.IO) { notes.older() }
      legacy = withContext(Dispatchers.IO) { notes.older(anonymous = true) }
    } catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { failed = true }
  }
  LaunchedEffect(reader) {
    try { margins = reader.info.annotations() }
    catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { unreadable = true }
  }
  Workshop(if (privateNotes) R.string.media_notes else R.string.documents_annotations, close) { work ->
    val embedded = margins
    val list = if (privateNotes && !failed) rows else emptyList()
    if (failed || unreadable) Detail(stringResource(R.string.pdf_unsupported))
    if (list == null) {
      LoadingBar(Modifier.fillMaxWidth())
      return@Workshop
    }
    val writable = privateNotes && !failed
    val incoming = remember(list, embedded) {
      val known = list.mapTo(hashSetOf()) { it.origin }
      embedded?.items.orEmpty().filterNot { it.origin in known }
    }
    if (writable && selection != null) {
      Detail(stringResource(R.string.viewer_page, selection.page + 1, reader.count))
      Detail(selection.selected)
      EntryField(text, { text = it.take(4096) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.media_notes)) })
      Run(R.string.editor_save, selection.selected.isNotBlank()) {
        val next = Quote(selection.page, selection.selected, text.trim(), selection.regions())
        work.run({ notes.save(list, list + next) }) {
          rows = it
          reader.selection = null
          saved = null
          query = ""
        }
      }
    } else if (writable && list.isEmpty()) {
      Run(R.string.pdf_select) {
        close()
        reader.request = PdfRequest(reader.page, PdfTool.Select)
      }
    }
    if (embedded == null && !unreadable) LoadingBar(Modifier.fillMaxWidth())
    if (embedded?.incomplete == true) Detail(stringResource(R.string.documents_partial))
    if (incoming.isNotEmpty() || list.isNotEmpty()) {
      EntryField(query, { query = it.take(256); removing = -1 }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.search)) }, singleLine = true)
      val visible = remember(list, incoming, query) {
        val filter = query.trim()
        (list + incoming).withIndex().filter { (_, quote) ->
          filter.isEmpty() || quote.text.contains(filter, true) || quote.comment.contains(filter, true) ||
            quote.author.contains(filter, true) || (quote.page + 1).toString() == filter
        }
      }
      if (visible.isEmpty()) Detail(stringResource(R.string.quick_empty))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
        items(visible) { (index, quote) ->
          PearlButton({ reader.selection = null; close(); reader.jump(quote.page) }, Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
              if (index >= list.size) Text(stringResource(R.string.documents_annotations), style = MaterialTheme.typography.labelSmall)
              quote.Summary(reader.count)
            }
          }
          if (index < list.size && removing == index) Row {
            PearlButton({
              work.run({ notes.save(list, list.toMutableList().apply { removeAt(index) }) }) {
                rows = it
                removing = -1
                saved = null
              }
            }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            PearlButton({ removing = -1 }) { Text(stringResource(R.string.rename_cancel)) }
          } else if (index < list.size) PearlButton({ removing = index }) { Text(stringResource(R.string.action_delete)) }
        }
      }
      if (writable && incoming.isNotEmpty()) {
        Run(R.string.documents_import) {
          work.run({ notes.save(list, list + incoming) }) {
            rows = it
            removing = -1
            saved = null
          }
        }
      }
    } else if (embedded != null) Detail(stringResource(R.string.quick_empty))
    if (list.isNotEmpty()) {
      Detail(stringResource(R.string.pdf_original))
      if (embedded?.signed == true) Detail(stringResource(R.string.pdf_signed))
      if (embedded?.editable == true && list.any { it.origin.isEmpty() }) {
        Run(R.string.documents_annotate) { work.run({ notes.annotate(list) }) { saved = it } }
      }
      PearlButton({ work.run({ notes.export(list) }) { saved = it } }, Modifier.fillMaxWidth()) {
        Text("ZIP · Markdown + PDF (" + stringResource(R.string.base_copy) + ")")
      }
      saved?.let { Detail(stringResource(R.string.editor_saved, it.path)) }
    }
    if (writable && (previous.isNotEmpty() || legacy.isNotEmpty())) {
      PearlButton({ older = !older }) { Text(stringResource(R.string.documents_older)) }
      if (older) {
        if (legacy.isNotEmpty()) ScopeButton(anonymous, { anonymous = !anonymous },
          { Text(stringResource(R.string.unknown) + " · " + legacy.size) })
        val choices = if (anonymous) legacy else previous
        if (choices.isNotEmpty()) {
          Detail(if (anonymous) stringResource(R.string.documents_identify) else reader.info.file.path)
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
            items(choices) { source ->
              PearlButton({ work.run({ notes.recover(source, anonymous) }) { recovery = it } }) {
                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(source.lastModified())))
              }
            }
          }
        }
      }
      recovery?.let { prior ->
        val combined = remember(prior, list) { prior.merge(list, reader.count) }
        WindowPrompt({ recovery = null },
          title = { Text(stringResource(R.string.documents_older)) },
          text = {
            Column {
              Detail(if (prior.anonymous) stringResource(R.string.documents_identify) else reader.info.file.path)
              if (combined == null) Detail(stringResource(R.string.documents_unmatched))
              LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(prior.rows) { item -> Column(Modifier.padding(vertical = 6.dp)) { item.Summary(reader.count) } }
              }
            }
          },
          confirmButton = {
            ActionButton({
              recovery = null
              work.run({ notes.save(list, checkNotNull(combined), prior) }) {
                rows = it
                older = false
                query = ""
                saved = null
              }
            }, enabled = combined != null) { Text(stringResource(R.string.restore)) }
          },
          dismissButton = { PearlButton({ recovery = null }) { Text(stringResource(R.string.rename_cancel)) } },
        )
      }
    }
  }
}
