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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.Presets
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

private fun glob(input: String) = input.split(';').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("|") { pattern ->
  pattern.split('*').joinToString(".*") { part -> part.split('?').joinToString(".") { Pattern.quote(it) } }
}

private val magnitude = Regex("""([0-9]+(?:[.,][0-9]+)?)\s*([kmgt]?i?b)?""", RegexOption.IGNORE_CASE)

private fun quantity(value: String): Long {
  val (number, unit) = requireNotNull(magnitude.matchEntire(value.trim())).destructured
  val power = when (unit.lowercase().removeSuffix("b").removeSuffix("i")) {
    "k" -> 1
    "m" -> 2
    "g" -> 3
    "t" -> 4
    else -> 0
  }
  val scale = if (unit.contains('i', true)) 1024L else 1000L
  return number.replace(',', '.').toBigDecimal().multiply(scale.toBigDecimal().pow(power)).longValueExact()
}

internal data class SelectionRule(
  val name: String = "", val regex: Boolean = false, val folders: Boolean = false,
  val larger: String = "", val smaller: String = "", val after: String = "", val before: String = "",
) {
  fun json() = JSONObject().put("name", name).put("regex", regex).put("folders", folders)
    .put("larger", larger).put("smaller", smaller).put("after", after).put("before", before)

  companion object {
    fun read(o: JSONObject) = SelectionRule(o.getString("name"), o.getBoolean("regex"), o.getBoolean("folders"),
      o.getString("larger"), o.getString("smaller"), o.getString("after"), o.getString("before"))
  }

  suspend fun matches(entries: List<FileEntry>): Set<String> {
    val rule = if (name.isBlank()) null else Pattern.compile(if (regex) name else glob(name), Pattern.CASE_INSENSITIVE)
    val min = if (folders || larger.isBlank()) 0L else quantity(larger)
    val max = if (folders || smaller.isBlank()) Long.MAX_VALUE else quantity(smaller)
    require(min in 0..max)
    val zone = ZoneId.systemDefault()
    fun day(d: String, next: Long) = LocalDate.parse(d.trim()).plusDays(next).atStartOfDay(zone).toInstant().toEpochMilli()
    val since = if (after.isBlank()) Long.MIN_VALUE else day(after, 0)
    val end = if (before.isBlank()) Long.MAX_VALUE else day(before, 1)
    if (since >= end) throw java.time.DateTimeException("date range")
    val task = currentCoroutineContext()
    return buildSet {
      for (entry in entries) {
        task.ensureActive()
        if (entry.isDirectory != folders || entry.lastModified !in since until end) continue
        if (!folders && entry.sizeBytes !in min..max) continue
        if (rule == null || rule.matcher(entry.name).let { if (regex) it.find() else it.matches() }) add(entry.path)
      }
    }
  }
}

@Composable
internal fun SelectPattern(entries: List<FileEntry>, select: (Set<String>) -> Unit, close: () -> Unit) {
  val context = LocalContext.current
  var input by remember { mutableStateOf(SelectionRule()) }
  val rule = input
  var result by remember(rule, entries) { mutableStateOf<Result<Set<String>>?>(null) }
  LaunchedEffect(rule, entries) {
    delay(90)
    result = withContext(Dispatchers.Default) {
      try { Result.success(rule.matches(entries)) }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { Result.failure(e) }
    }
  }
  val paths = result?.getOrNull()
  val ready = paths != null && rule != SelectionRule()
  val recording = SettingsStore.get(context).recording
  val prefs = remember(context) { context.getSharedPreferences("selection_presets", Context.MODE_PRIVATE) }
  var presets by remember { mutableStateOf(false) }
  if (presets && recording) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    Presets(prefs, rule, { presets = false }, { input = it; presets = false },
      read = SelectionRule::read, write = rule::json, ready = ready, summary = { preset ->
        listOfNotNull(resources.getString(if (preset.folders) R.string.search_folders else R.string.search_files),
          preset.name.takeIf { it.isNotBlank() }, preset.larger.takeIf { !preset.folders && it.isNotBlank() }?.let { "≥ $it" },
          preset.smaller.takeIf { !preset.folders && it.isNotBlank() }?.let { "≤ $it" },
          preset.after.takeIf { it.isNotBlank() }?.let { "≥ $it" }, preset.before.takeIf { it.isNotBlank() }?.let { "≤ $it" }
        ).joinToString(" · ")
      })
    return
  }
  BrowserSheet(stringResource(R.string.select_pattern), close) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      if (recording) {
        val saved = remember(prefs) { prefs.all.isNotEmpty() }
        PearlButton({ presets = true }, enabled = saved || ready) {
          Text(stringResource(if (saved) R.string.images_presets else R.string.images_save_preset))
        }
      }
      if (rule != SelectionRule()) PearlButton({ input = SelectionRule() }) { Text(stringResource(R.string.archive_clear)) }
    }
    ShortField(R.string.batch_name, rule.name) { input = input.copy(name = it) }
    if (!rule.regex) Detail("*.jpg; *.png; IMG_????.webp")
    Choice(R.string.search_pattern, rule.regex) { input = input.copy(regex = it) }
    Choice(R.string.search_folders, rule.folders) { input = input.copy(folders = it) }
    if (!rule.folders) Bounds(stringResource(R.string.properties_size) + " · 20 MB, 2 GB", rule.larger, rule.smaller,
      { input = input.copy(larger = it) }, { input = input.copy(smaller = it) })
    Bounds(stringResource(R.string.properties_modified), rule.after, rule.before,
      { input = input.copy(after = it) }, { input = input.copy(before = it) }, calendar = true)
    if (result?.isFailure == true) Detail(when (result?.exceptionOrNull()) {
      is com.google.re2j.PatternSyntaxException -> stringResource(R.string.search_invalid)
      is java.time.DateTimeException -> stringResource(R.string.query_dates)
      else -> "0 ≤ min ≤ max"
    })
    ActionButton({ if (paths != null) { select(paths); close() } }, Modifier.fillMaxWidth(), enabled = !paths.isNullOrEmpty()) {
      Text(if (result == null) stringResource(R.string.loading) else stringResource(R.string.select_item) + " (" + (paths?.size ?: 0) + ")")
    }
  }
}

@Composable
private fun Bounds(
  title: String, from: String, to: String, lower: (String) -> Unit, upper: (String) -> Unit, calendar: Boolean = false,
) {
  val context = LocalContext.current
  val clear = stringResource(R.string.archive_clear)
  Detail(title)
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    @Composable
    fun RowScope.bound(label: String, value: String, apply: (String) -> Unit) {
      if (!calendar) EntryField(value, apply, Modifier.weight(1f), singleLine = true, label = { Text(label) })
      else {
        val date = runCatching { LocalDate.parse(value) }.getOrNull() ?: LocalDate.now()
        BorderButton({
          android.app.DatePickerDialog(context, { _, y, m, d -> apply(LocalDate.of(y, m + 1, d).toString()) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            setButton(android.content.DialogInterface.BUTTON_NEUTRAL, clear) { _, _ -> apply("") }
            show()
          }
        }, Modifier.weight(1f)) {
          Text(if (value.isBlank()) label else label + "\n" + date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT)))
        }
      }
    }
    bound(stringResource(if (calendar) R.string.date_from else R.string.minimum_size), from, lower)
    bound(stringResource(if (calendar) R.string.date_until else R.string.maximum_size), to, upper)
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
  var type by rememberSaveable { mutableStateOf("csv") }
  var nested by rememberSaveable { mutableStateOf(false) }
  var hashes by rememberSaveable { mutableStateOf(false) }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
    if (uri != null) scope.launch {
      busy = true
      try {
        withContext(Dispatchers.IO) {
          if (type == "html") inventory(app, uri, entries, nested, hashes)
          else requireNotNull(app.contentResolver.openOutputStream(uri)).bufferedWriter().use { out ->
            when (type) {
              "csv" -> out.appendLine("name,path,type,bytes,modified")
              "json" -> out.append("[")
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
                else -> out.appendLine(item.path)
              }
            }
            if (type == "json") out.append("]")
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
    else {
      if (entries.isNotEmpty()) CopyList(entries, close)
      Text(stringResource(R.string.inventory), style = MaterialTheme.typography.titleMedium)
      if (entries.any { it.isDirectory }) Choice(R.string.inspect_files_hint, nested) { nested = it }
      Choice(R.string.report_hashes, hashes) { hashes = it }
      ActionButton({ type = "html"; save.launch("FenoX.html") }, Modifier.fillMaxWidth(), enabled = entries.isNotEmpty()) { Text("HTML") }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (ext in listOf("csv", "json", "txt")) {
          BorderButton({ type = ext; save.launch("FenoX.$ext") }, Modifier.weight(1f), enabled = entries.isNotEmpty()) { Text(ext.uppercase()) }
        }
      }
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
      SheetDone(close)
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
