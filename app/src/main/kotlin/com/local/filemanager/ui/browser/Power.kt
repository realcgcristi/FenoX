package com.local.filemanager.ui.browser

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
import android.os.Environment
import android.system.Os
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.google.re2j.Pattern
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONObject

@Composable
internal fun Address(start: String, open: (String) -> Unit, close: () -> Unit) {
  val root = remember { Environment.getExternalStorageDirectory() }
  var path by remember { mutableStateOf(start.trimEnd('/') + "/") }
  var completions by remember { mutableStateOf(emptyList<File>()) }
  val reveal = LocalReveal.current
  val raw = path.removePrefix("file://")
  val target = File(when {
    raw == "~" || raw == "/sdcard" -> root.path
    raw.startsWith("~/") -> root.resolve(raw.drop(2)).path
    raw.startsWith("/sdcard/") -> root.resolve(raw.drop(8)).path
    raw.startsWith("/") -> raw
    else -> File(start, raw).path
  })
  fun allowed(file: File) = file.startsWith(root) && !Trash.reserved(file.path) && !FileOperations.staging(file.path)
  LaunchedEffect(path) {
    completions = emptyList()
    delay(100)
    completions = withContext(Dispatchers.IO) {
      runCatching {
        val base = if (raw.endsWith('/')) target else target.parentFile ?: return@runCatching emptyList<File>()
        val stem = if (raw.endsWith('/')) "" else target.name
        if (!allowed(base.canonicalFile)) return@runCatching emptyList()
        base.listFiles().orEmpty().asSequence().filter {
          ensureActive()
          it.name.startsWith(stem, true) && (!it.isHidden || stem.startsWith('.')) && allowed(it) && it.isDirectory
        }.take(40).sortedBy { it.name.lowercase() }.take(12).toList()
      }.getOrDefault(emptyList())
    }
  }
  Workshop(R.string.go_path, close) { work ->
    ShortField(R.string.properties_path, path) { path = it }
    Run(R.string.quick_open, path.isNotBlank()) {
      work.run({
        val file = target.canonicalFile
        check(allowed(file) && file.canRead())
        file.path to file.isDirectory
      }) { (location, folder) ->
        close()
        if (folder) open(location) else reveal?.invoke(location) ?: open(File(location).parent ?: start)
      }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 288.dp)) {
      items(completions) { file ->
        Text(file.name + "/", Modifier.fillMaxWidth().clickable { path = file.path + "/" }.padding(14.dp))
      }
    }
  }
}

private fun glob(input: String) = input.split(';').joinToString("|") { value ->
  val pattern = value.trim().ifEmpty { "*" }
  pattern.split('*').joinToString(".*") { part -> part.split('?').joinToString(".") { Pattern.quote(it) } }
}

@Composable
internal fun SelectPattern(entries: List<FileEntry>, select: (Set<String>) -> Unit, close: () -> Unit) {
  var name by remember { mutableStateOf("") }
  var regex by remember { mutableStateOf(false) }
  var larger by remember { mutableStateOf("") }
  var smaller by remember { mutableStateOf("") }
  var after by remember { mutableStateOf("") }
  var before by remember { mutableStateOf("") }
  var folders by remember { mutableStateOf(false) }
  val input = listOf(name, regex, larger, smaller, after, before, folders, entries)
  val result by produceState<Result<Set<String>>?>(null, input) {
    value = null
    delay(90)
    value = withContext(Dispatchers.Default) {
      runCatching {
        val rule = Pattern.compile(if (regex) name else glob(name), Pattern.CASE_INSENSITIVE)
        val min = larger.takeIf { it.isNotBlank() }?.toLong() ?: 0L
        val max = smaller.takeIf { it.isNotBlank() }?.toLong() ?: Long.MAX_VALUE
        fun day(d: String, next: Long) = LocalDate.parse(d).plusDays(next).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val since = if (after.isBlank()) 0 else day(after, 0)
        val end = if (before.isBlank()) Long.MAX_VALUE else day(before, 1)
        require(min in 0..max && since < end)
        entries.asSequence().filter {
          it.isDirectory == folders && it.lastModified in since until end && (folders || it.sizeBytes in min..max) &&
            (name.isBlank() || rule.matcher(it.name).let { m -> if (regex) m.find() else m.matches() })
        }.map { it.path }.toSet()
      }
    }
  }
  BrowserSheet(stringResource(R.string.select_pattern), close) {
    ShortField(R.string.batch_name, name) { name = it }
    if (!regex) Detail("*.jpg; *.png; IMG_????.webp")
    Choice(R.string.search_pattern, regex) { regex = it }
    Choice(R.string.search_folders, folders) { folders = it }
    if (!folders) Bounds(stringResource(R.string.properties_size) + " (B)", larger, smaller, { larger = it }, { smaller = it })
    Bounds(stringResource(R.string.properties_modified) + " (YYYY-MM-DD)", after, before, { after = it }, { before = it })
    val paths = result?.getOrNull()
    if (result?.isFailure == true) Detail(when (result?.exceptionOrNull()) {
      is com.google.re2j.PatternSyntaxException -> stringResource(R.string.search_invalid)
      is java.time.format.DateTimeParseException -> stringResource(R.string.properties_modified) + " · YYYY-MM-DD"
      else -> "0 ≤ min ≤ max"
    })
    ActionButton({ if (paths != null) { select(paths); close() } }, Modifier.fillMaxWidth(), enabled = !paths.isNullOrEmpty()) {
      Text(stringResource(R.string.selected_count, paths?.size ?: 0))
    }
  }
}

@Composable
private fun Bounds(title: String, from: String, to: String, lower: (String) -> Unit, upper: (String) -> Unit) {
  Detail(title)
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    EntryField(from, lower, Modifier.weight(1f), singleLine = true, label = { Text("≥") })
    EntryField(to, upper, Modifier.weight(1f), singleLine = true, label = { Text("≤") })
  }
}

internal fun csv(cell: String): String {
  val prefix = if (cell.trimStart().firstOrNull() in listOf('=', '+', '-', '@') || cell.startsWith('\t')) "'" else ""
  return "\"" + prefix + cell.replace("\"", "\"\"") + "\""
}

@Composable
internal fun FileList(entries: List<FileEntry>, close: () -> Unit) {
  val app = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var failure by remember { mutableStateOf(false) }
  var type by remember { mutableStateOf("csv") }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    if (uri != null) scope.launch {
      busy = true
      try {
        withContext(Dispatchers.IO) {
          requireNotNull(app.contentResolver.openOutputStream(uri)).bufferedWriter().use { out ->
            when (type) {
              "csv" -> out.appendLine("name,path,type,bytes,modified")
              "json" -> out.append("[")
              "html" -> out.appendLine("<!doctype html><meta charset=utf-8><title>FenoX</title><table><thead><tr><th>Path<th>Bytes<th>Modified</thead><tbody>")
            }
            entries.forEachIndexed { index, item ->
              ensureActive()
              val date = Instant.ofEpochMilli(item.lastModified).toString()
              val kind = if (item.isDirectory) "folder" else "file"
              when (type) {
                "csv" -> out.appendLine(listOf(csv(item.name), csv(item.path), kind, item.sizeBytes.toString(), date).joinToString(","))
                "json" -> {
                  if (index > 0) out.append(',')
                  out.appendLine(JSONObject().put("name", item.name).put("path", item.path).put("type", kind)
                    .put("bytes", item.sizeBytes).put("modified", date).toString())
                }
                "html" -> out.appendLine("<tr><td>" + android.text.TextUtils.htmlEncode(item.path) + "<td>" + item.sizeBytes + "<td>" + date)
                else -> out.appendLine(item.path)
              }
            }
            if (type == "json") out.append("]")
            if (type == "html") out.appendLine("</tbody></table>")
          }
        }
        close()
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failure = true }
      finally { busy = false }
    }
  }
  BrowserSheet(stringResource(R.string.list_export), close) {
    Detail(stringResource(R.string.selected_count, entries.size))
    if (failure) Detail(stringResource(R.string.action_problem))
    if (busy) LoadingBar(Modifier.fillMaxWidth())
    else for (ext in listOf("csv", "html", "json", "txt")) {
      BorderButton({ type = ext; save.launch("FenoX.$ext") }, Modifier.fillMaxWidth(), enabled = entries.isNotEmpty()) { Text(ext.uppercase()) }
    }
  }
}

@Composable
internal fun Attributes(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  val formatter = remember { DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", java.util.Locale.ROOT)
    .withResolverStyle(java.time.format.ResolverStyle.STRICT) }
  val zone = remember { ZoneId.systemDefault() }
  var time by remember { mutableStateOf(Instant.ofEpochMilli(entries.first().lastModified).atZone(zone).format(formatter)) }
  var done by remember { mutableStateOf<Int?>(null) }
  val target = runCatching { LocalDateTime.parse(time, formatter).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
  Workshop(R.string.time_edit, close) { work ->
    Text(stringResource(R.string.selected_count, entries.size))
    if (done == null) {
      ShortField(R.string.properties_modified, time) { time = it }
      Detail("YYYY-MM-DD HH:mm:ss · " + zone.id)
      Run(R.string.editor_save, target != null && target >= 0L) {
        work.run({
          val changed = mutableListOf<String>()
          try {
            for (entry in entries) {
              currentCoroutineContext().ensureActive()
              val file = File(entry.path)
              val ok = runCatching {
                file.ordinary(repo.root) && file.lastModified() == entry.lastModified && file.isDirectory == entry.isDirectory &&
                  !com.local.filemanager.transfer.TransferService.inUse(file.path) && file.setLastModified(requireNotNull(target))
              }.getOrDefault(false)
              if (ok) changed.add(entry.path)
            }
            changed.size
          } finally {
            if (changed.isNotEmpty()) {
              changed.chunked(256).forEach(repo::notifyFilesChanged)
              com.local.filemanager.transfer.TransferService.changed()
            }
          }
        }) { done = it }
      }
    } else {
      Detail(stringResource(R.string.connected_partial, done ?: 0, entries.size - (done ?: 0)))
      Run(R.string.review_done, action = close)
    }
  }
}

@Composable
internal fun Links(entry: FileEntry, close: () -> Unit) {
  val source = File(entry.path)
  var name by remember { mutableStateOf(entry.name + ".link") }
  var hard by remember { mutableStateOf(false) }
  val detail by produceState<String?>(null, entry.path) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        val stat = Os.lstat(entry.path)
        "inode " + stat.st_ino + " · nlink " + stat.st_nlink +
          (if (android.system.OsConstants.S_ISLNK(stat.st_mode)) "\n" + Os.readlink(entry.path) else "")
      }.getOrNull()
    }
  }
  Workshop(R.string.file_links, close) { work ->
    Detail(entry.path)
    detail?.let { Detail(it) }
    ShortField(R.string.rename_label, name) { name = it }
    if (!entry.isDirectory) Choice(R.string.hardlink, hard) { hard = it }
    Run(R.string.file_links, FileOperations.isValidName(name)) {
      work.run({
        val target = File(requireNotNull(source.parentFile), name)
        check(source.canonicalFile == source && source.exists() && !Trash.reserved(target.path))
        if (hard) Os.link(source.path, target.path) else Os.symlink(source.path, target.path)
        com.local.filemanager.transfer.TransferService.changed()
      }) { close() }
    }
  }
}
