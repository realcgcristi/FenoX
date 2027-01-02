package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Companions
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

private val lyrics = setOf("lrc", "ttml")
private val subtitles = setOf("srt", "vtt", "ass", "ssa", "sub", "idx", "sup", "smi")
private val jpeg = setOf("jpeg", "jpg", "jpe")
private val photos = setOf("xmp", "aae")
private val artwork = Regex("""[. _-](poster|thumb|fanart|banner|clearlogo|landscape|cover|backdrop|discart|folder)\.(jpg|jpeg|png|tbn|webp|avif|bmp)$""")

private fun expected(value: String): FileKind? = when {
  value in lyrics -> FileKind.Audio
  value in photos || '.' !in value && Companions.photo(value) -> FileKind.Image
  value.substringAfterLast('.') in subtitles && (FileKind.Video to "clip") in Companions.stems("clip.$value") -> FileKind.Video
  else -> null
}

private fun kind(name: String) = if (artwork.containsMatchIn(name)) null else
  Companions.media(name) ?: fileKindFor(name).takeIf { it == FileKind.Image }

private data class Issue(val file: File, val label: Int, val detail: String)
private data class Audit(val count: Int, val issues: List<Issue>, val skipped: Int)

private suspend fun audit(
  repo: FileRepository, settings: SettingsStore, folder: String?, entries: List<FileEntry>?,
  hidden: Boolean, required: List<String>,
): Audit {
  val job = currentCoroutineContext()
  check(repo.hasStorageAccess())
  val files = linkedSetOf<File>()
  var skipped = 0
  fun visible(file: File) = !settings.omitted(file.path) && (hidden || "/." !in file.path)
  fun add(file: File) {
    job.ensureActive()
    if (!visible(file)) return
    if (runCatching { file.ordinary(repo.root) && file.isFile && file.canRead() }.getOrDefault(false)) files += file
    else skipped++
  }
  suspend fun directory(dir: File) {
    if (!visible(dir) || !dir.ordinary(repo.root)) { skipped++; return }
    for (item in repo.listDirectory(dir.path, hidden)) if (!item.isDirectory) add(File(item.path))
  }
  if (folder != null) directory(File(folder))
  for (entry in entries.orEmpty()) {
    job.ensureActive()
    val file = File(entry.path)
    val current = file.localEntry()
    if (current == null || current.inode != entry.inode || current.changed != entry.changed ||
      current.isDirectory != entry.isDirectory || !visible(file)) { skipped++; continue }
    if (!entry.isDirectory) add(file)
    else try { directory(file) }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped++ }
  }
  val issues = mutableListOf<Issue>()
  val expectations = required.groupBy(::expected)
  for ((_, group) in files.groupBy { it.parent }) {
    job.ensureActive()
    val names = group.groupBy { it.name.lowercase() }
    val media = group.mapNotNull { file -> kind(file.name.lowercase())?.let { it to file } }
    val index = media.groupBy({ (type, file) -> type to file.nameWithoutExtension.lowercase() }, { it.second })
    for (file in group) {
      job.ensureActive()
      val name = file.name.lowercase()
      val ext = file.extension.lowercase()
      val stem = file.nameWithoutExtension.lowercase()
      val dedicated = ext in lyrics || ext in subtitles || ext in photos || ext == "tbn" || artwork.containsMatchIn(name)
      if (!dedicated && !Companions.photo(name)) continue
      val qualified = ext in photos && '.' in stem && kind(stem) == FileKind.Image
      val keys = when {
        ext !in photos -> Companions.stems(name)
        qualified -> listOf(FileKind.Image to stem.substringBeforeLast('.'))
        else -> listOf(FileKind.Image to stem)
      }
      val owners = keys.flatMap { index[it].orEmpty() }.distinct().filter {
        it != file && (dedicated || kind(it.name.lowercase()) == FileKind.Image &&
          Companions.photo(it.name) && (it.extension.lowercase() in jpeg) != (ext in jpeg))
      }
      val matches = if (qualified) owners.filter { it.name.equals(stem, true) } else owners
      when {
        matches.isEmpty() && (ext in lyrics || ext in subtitles || ext in photos || ext == "tbn") ->
          issues += Issue(file, R.string.paste_unmatched, "")
        matches.size > 1 -> issues += Issue(file, R.string.companions_shared, matches.joinToString("\n") { it.name })
      }
    }
    for ((type, file) in media) {
      job.ensureActive()
      val stem = file.nameWithoutExtension.lowercase()
      val ext = file.extension.lowercase()
      val isPhoto = Companions.photo(file.name)
      val missing = expectations[type].orEmpty().filter { suffix ->
        when {
          suffix == ext -> false
          suffix in jpeg -> isPhoto && ext !in jpeg && jpeg.none { "$stem.$it" in names }
          suffix == "raw" -> ext in jpeg && index[FileKind.Image to stem].orEmpty().none {
            Companions.photo(it.name) && it.extension.lowercase() !in jpeg
          }
          suffix in photos -> "$stem.$suffix" !in names && "$stem.$ext.$suffix" !in names
          type == FileKind.Image -> ext in jpeg && "$stem.$suffix" !in names
          else -> "$stem.$suffix" !in names
        }
      }
      if (missing.isNotEmpty()) issues += Issue(file, R.string.folder_lost, missing.joinToString(", ") { ".$it" })
    }
  }
  return Audit(files.size, issues, skipped)
}

@Composable
internal fun CompanionAudit(close: () -> Unit, reveal: ((String) -> Unit)?, entries: List<FileEntry>? = null) {
  val app = LocalContext.current.applicationContext
  val repo = remember { FileRepository(app) }
  val settings = SettingsStore.get(app)
  val hidden by settings.hidden.collectAsState()
  val omissions by settings.omissions.collectAsState()
  var folder by rememberSaveable { mutableStateOf<String?>(null) }
  var picker by rememberSaveable { mutableStateOf(entries == null) }
  var text by rememberSaveable { mutableStateOf("") }
  var revision by remember { mutableIntStateOf(0) }
  if (folder?.let { settings.omitted(it) || !hidden && "/." in it } == true) {
    LaunchedEffect(Unit) { close() }
    return
  }
  if (picker) {
    Destination(folder ?: repo.root.path, { if (folder == null) close() else picker = false }, source = true) {
      folder = it
      picker = false
    }
    return
  }
  val required = remember(text) { text.split(',', ' ', '\n').map { it.trim().lowercase().removePrefix(".") }
    .filter { it.isNotBlank() }.distinct() }
  val valid = required.size <= 16 && required.all { expected(it) != null }
  var result by remember(folder, required, entries, hidden, omissions, revision) { mutableStateOf<Audit?>(null) }
  var failed by remember { mutableStateOf(false) }
  LaunchedEffect(folder, required, entries, hidden, omissions, revision) {
    failed = false
    if (!valid) return@LaunchedEffect
    if (text.isNotBlank()) delay(250)
    try { result = withContext(Dispatchers.IO) { audit(repo, settings, folder, entries, hidden, required) } }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  BrowserSheet(stringResource(R.string.workflow_companions), close) {
    if (entries == null) {
      Detail(folder.orEmpty())
      Option(R.string.use_folder, Icons.Rounded.FolderOpen) { picker = true }
    } else Detail(stringResource(R.string.selected_count, entries.size))
    EntryField(text, { if (it.length <= 160) text = it }, Modifier.fillMaxWidth(), singleLine = true,
      label = { Text(stringResource(R.string.workflow_required)) }, isError = !valid,
      supportingText = { Text("en.srt, lrc, xmp, jpg, raw") })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (suffix in listOf("srt", "lrc", "xmp", "jpg", "raw")) ScopeButton(suffix in required, {
        text = (if (suffix in required) required - suffix else required + suffix).joinToString(", ")
      }, { Text(".$suffix") })
    }
    val report = result
    if (failed) Detail(stringResource(R.string.storage_failed))
    else if (valid && report == null) LoadingBar(Modifier.fillMaxWidth())
    else if (report != null) {
      Detail(stringResource(R.string.inspect_count, report.count, report.issues.size))
      if (report.skipped > 0) Detail(stringResource(R.string.storage_skipped, report.skipped))
      if (report.count == 0) Detail(stringResource(R.string.storage_empty))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(report.issues) { issue ->
          Text(issue.file.name, style = MaterialTheme.typography.titleSmall)
          if (entries != null) Detail(issue.file.parent.orEmpty())
          Detail(stringResource(issue.label))
          if (issue.detail.isNotEmpty()) Text(issue.detail, style = MaterialTheme.typography.bodySmall)
          if (reveal != null) BorderButton({ close(); reveal(issue.file.path) }) { Text(stringResource(R.string.open_location)) }
        }
      }
    }
    Option(R.string.refresh, Icons.Rounded.Refresh) { revision++ }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
