package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Companions
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.*

private val dateMark = Regex("""(?<!\d)(\d{4}|\d{1,2})[./-](\d{1,2})[./-](\d{4}|\d{1,2})(?!\d)""")
private val invoice = Regex("""(?i)\b(?:invoice|receipt|bill|factur[aeă]|fatura|rechnung|fattura|faktura|bon\s+fiscal|chitanță|comandă|order|inv|сч[её]т|заказ|фактура|فاتورة|請求書|发票|發票)\s*(?:(?:number|nr|num|no|id|nº|n°|serie|nummer)\.?)?[\s:#№-]*([-\p{L}\d_./]{2,36})""")
private val unsafe = Regex("""[<>:"/\\|?*\p{Cc}\p{Cf}]+""")
private val gaps = Regex("""\s+""")

private fun foundDate(text: String): String? {
  for (match in dateMark.findAll(text)) {
    val (a, b, c) = match.destructured
    val date = runCatching {
      when {
        a.length == 4 -> LocalDate.of(a.toInt(), b.toInt(), c.toInt())
        c.length != 4 -> null
        a.toInt() <= 12 && (b.toInt() > 12 || Locale.getDefault().country == "US") ->
          LocalDate.of(c.toInt(), a.toInt(), b.toInt())
        else -> LocalDate.of(c.toInt(), b.toInt(), a.toInt())
      }
    }.getOrNull()
    if (date != null && date.year in 1900..2199) return date.toString()
  }
  return null
}

private fun suggest(text: String): String {
  val day = foundDate(text)
  val bill = invoice.findAll(text).firstOrNull {
    val number = it.groupValues[1]
    number.any(Char::isDigit) && !dateMark.containsMatchIn(number)
  }
  val id = bill?.groupValues?.get(1)?.trim('.', '-', '/')
  val heading = text.lineSequence().map { it.trim() }.firstOrNull { line ->
    line.length in 3..85 && line.count(Char::isLetter) >= 3 && !line.contains('@') &&
      !line.contains("://") && !invoice.containsMatchIn(line) && !dateMark.containsMatchIn(line)
  }?.take(48)
  val parts = listOfNotNull(day, heading, id)
  var stem = parts.joinToString(" ").replace(unsafe, "-").replace(gaps, " ").trim(' ', '.', '-')
  while (stem.toByteArray().size > 215) stem = stem.dropLast(1).trimEnd()
  return stem
}

private fun firstPage(context: Context, file: File): String {
  PDFBoxResourceLoader.init(context)
  val memory = MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 128L * 1024 * 1024).setTempDir(context.cacheDir)
  return PDDocument.load(file, memory).use { doc ->
    check(!doc.isEncrypted && doc.currentAccessPermission.canExtractContent())
    PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(doc).take(12000)
  }
}

private data class ScanTitle(
  val entry: FileEntry, val rename: Rename, val stem: String, val hint: String, val included: Boolean,
) {
  val suffix = entry.name.lastIndexOf('.').takeIf { it > 0 }?.let { entry.name.substring(it) }.orEmpty()
  fun change() = rename.copy(name = stem.trim() + suffix)
}

private suspend fun FileRepository.propose(
  files: List<FileEntry>, language: String, report: (Int) -> Unit,
): List<ScanTitle> = Recognition(context, language).scan {
  files.mapIndexed { i, entry ->
    currentCoroutineContext().ensureActive()
    val file = File(entry.path)
    val version = Rename(file, file.name)
    val row = try {
      val source = mediaInput(entry)
      var text = if (file.extension.equals("pdf", true)) firstPage(context, file) else ""
      if (text.isBlank()) text = read(file, 0).text.take(12000)
      check(source.matches())
      val stem = suggest(text)
      ScanTitle(entry, version, stem.ifBlank { file.nameWithoutExtension }, text.trim().take(240),
        stem.isNotBlank() && stem != file.nameWithoutExtension)
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { ScanTitle(entry, version, file.nameWithoutExtension, "", false) }
    report(i + 1)
    row
  }
}

private suspend fun List<ScanTitle>.problems(): Map<Int, NameProblem> {
  val changes = mapIndexedNotNull { i, item -> if (item.included) i to item.change() else null }
  val counts = changes.groupingBy { it.second.target.path.lowercase(Locale.ROOT) }.eachCount()
  val issues = mutableMapOf<Int, NameProblem>()
  for ((index, change) in changes) {
    currentCoroutineContext().ensureActive()
    val problem = when {
      this[index].stem.isBlank() || change.name.contains(unsafe) || change.name.startsWith('.') -> NameProblem.Invalid
      counts.getValue(change.target.path.lowercase(Locale.ROOT)) > 1 -> NameProblem.Conflict
      else -> change.check(TransferService::inUse)
    }
    if (problem != null) issues[index] = problem
  }
  return issues
}

private suspend fun FileRepository.renameRead(changes: List<Rename>): RenameResultSet? {
  val reviewed = withContext(Dispatchers.IO) { Companions.rename(changes, changes.map { it.source.path }) }
    ?: return null
  return withContext(Dispatchers.IO + NonCancellable) {
    check(hasStorageAccess() && reviewed.all {
      it.source.startsWith(root) && it.source.canonicalFile == it.source && !Trash.reserved(it.source.path)
    })
    check(reviewed.distinctBy { it.target.path.lowercase(Locale.ROOT) }.size == reviewed.size)
    val history = Undo.Recorder(Undo.Kind.Rename)
    val result = Batch.apply(reviewed, TransferService::inUse, history)
    val action = history.save(context)
    val paths = result.undo.associate { it.target.path to it.source.path }
    Tags.get(context).moved(paths)
    SettingsStore.get(context).renamed(paths)
    (paths.keys + paths.values).toList().chunked(256).forEach(::notifyFilesChanged)
    TransferService.changed()
    result.copy(action = action)
  }
}

@Composable
internal fun ScanNames(files: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val scope = rememberCoroutineScope()
  val pack = currentOcr()
  var rows by remember { mutableStateOf<List<ScanTitle>?>(null) }
  var result by remember { mutableStateOf<RenameResultSet?>(null) }
  var undone by remember { mutableIntStateOf(-1) }
  var failure by remember { mutableIntStateOf(0) }
  var progress by remember { mutableIntStateOf(0) }
  var reading by remember { mutableStateOf<Job?>(null) }
  var applying by remember { mutableStateOf(false) }
  val plan = rows
  var issues by remember(plan) { mutableStateOf<Map<Int, NameProblem>?>(null) }
  LaunchedEffect(plan) {
    if (plan != null) {
      delay(150)
      issues = withContext(Dispatchers.IO) { plan.problems() }
    }
  }
  fun extract() {
    val language = pack?.code ?: return
    failure = 0
    progress = 0
    reading = scope.launch {
      try { rows = repo.propose(files, language) { progress = it } }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { failure = R.string.ocr_error }
      finally { reading = null }
    }
  }
  fun apply(changes: List<Rename>) {
    if (applying || changes.isEmpty() || issues?.isEmpty() != true) return
    failure = 0
    applying = true
    scope.launch {
      try { result = repo.renameRead(changes) }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { failure = R.string.rename_error_failed }
      finally { applying = false }
    }
  }
  fun dismiss() {
    if (applying) return
    if (reading != null) reading?.cancel() else close()
  }
  BrowserSheet(stringResource(R.string.scan_rename), ::dismiss) {
    val done = result
    if (failure != 0) Text(stringResource(failure), color = MaterialTheme.colorScheme.error)
    when {
      applying -> LoadingBar(Modifier.fillMaxWidth())
      done != null -> {
        if (undone >= 0) Detail(stringResource(R.string.batch_undone, undone)) else {
          Detail(stringResource(R.string.batch_failed, done.undo.size, done.failed.size))
          done.action?.let { action ->
            ActionButton({
              applying = true
              scope.launch {
                try {
                  undone = Undo.restore(context, action)
                  if (undone != done.undo.size) failure = R.string.undo_changed
                } finally { applying = false }
              }
            }) { Text(stringResource(R.string.editor_undo)) }
          }
        }
      }
      reading != null -> {
        LoadingBar(Modifier.fillMaxWidth(), progress = { progress.toFloat() / files.size })
        Detail("$progress / " + files.size)
      }
      plan == null -> {
        Detail(stringResource(R.string.selected_count, files.size))
        OcrButton(pack)
        ActionButton(::extract, Modifier.fillMaxWidth(), enabled = pack != null) { Text(stringResource(R.string.ocr_read)) }
      }
      else -> {
        val changes = plan.mapNotNull { if (it.included) it.change().takeIf(Rename::changed) else null }
        val errors = issues
        if (!errors.isNullOrEmpty()) Text(stringResource(R.string.batch_blocked, errors.size), color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp)) {
          itemsIndexed(plan, key = { _, row -> row.entry.path }) { i, row ->
            fun update(next: ScanTitle) { rows = plan.toMutableList().apply { set(i, next) } }
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Thumbnail(row.entry, Modifier.size(51.dp))
                ToolButton({ update(row.copy(included = !row.included)) }) {
                  Icon(if (row.included) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    stringResource(R.string.select_item))
                }
              }
              Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Text(row.entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(row.hint.ifBlank { stringResource(R.string.ocr_none) }, maxLines = 2,
                  style = MaterialTheme.typography.bodySmall, overflow = TextOverflow.Ellipsis)
                EntryField(row.stem, { update(row.copy(stem = it.take(250), included = true)) },
                  Modifier.fillMaxWidth(), singleLine = true, suffix = { Text(row.suffix) }, isError = errors?.containsKey(i) == true)
                errors?.get(i)?.let {
                  val label = when (it) {
                    NameProblem.Conflict -> R.string.batch_conflict
                    NameProblem.Invalid -> R.string.rename_error_invalid
                    NameProblem.Busy -> R.string.clipboard_busy
                    else -> R.string.transfer_changed
                  }
                  Text(stringResource(label), color = MaterialTheme.colorScheme.error)
                }
              }
            }
          }
        }
        ActionButton({ apply(changes) }, Modifier.fillMaxWidth(), enabled = changes.isNotEmpty() && errors?.isEmpty() == true) {
          Text(stringResource(R.string.batch_apply, changes.size))
        }
        PearlButton({ rows = null }) { Text(stringResource(R.string.player_back)) }
      }
    }
    if (!applying) PearlButton(::dismiss, Modifier.fillMaxWidth()) {
      Text(stringResource(if (done == null) R.string.rename_cancel else R.string.review_done))
    }
  }
}
