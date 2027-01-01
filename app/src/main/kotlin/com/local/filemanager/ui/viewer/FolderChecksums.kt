package com.local.filemanager.ui.viewer

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.available
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.PreferenceSwitch
import java.io.File
import java.io.InputStreamReader
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val limit = 100_000
private class Stopped : Exception()
private data class Finding(val name: String, val state: Int)
private data class Reading(val name: String, val files: Int, val fraction: Float?)

private fun escape(name: String): String = name.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")

private fun decode(name: String): String = buildString {
  val chars = name.iterator()
  while (chars.hasNext()) {
    val char = chars.nextChar()
    if (char != '\\') append(char) else append(when (chars.nextChar()) {
      '\\' -> '\\'
      'n' -> '\n'
      'r' -> '\r'
      else -> error("invalid escape")
    })
  }
}

private class DigestReport(val folder: File, val comparing: Boolean) {
  val manifest = linkedMapOf<String, String>()
  val issues = mutableListOf<Finding>()
  var matched = 0
  var partial = false
  var invalid = false
  var mhl = false

  suspend fun save(context: Context, parent: File): String {
    check(!partial && !invalid && manifest.isNotEmpty())
    check(parent.available(Environment.getExternalStorageDirectory()))
    val location = checkNotNull(stamp(parent.path, true))
    val proposed = folder.name + ".sha256"
    val name = if (FileOperations.isValidName(proposed) && proposed.toByteArray().size < 230) proposed else "SHA256SUMS"
    val target = FileOperations.uniqueDestination(parent, name, false)
    val temporary = File(parent, ".fenox-" + UUID.randomUUID() + ".part")
    check(temporary.createNewFile())
    val owned = checkNotNull(stamp(temporary.path, true))
    val task = currentCoroutineContext()
    try {
      temporary.outputStream().use { output ->
        val writer = output.bufferedWriter()
        for ((path, hash) in manifest) {
          task.ensureActive()
          val text = escape(path)
          if (text != path) writer.write("\\")
          writer.write(hash + "  " + text + "\n")
        }
        writer.flush()
        output.fd.sync()
      }
      task.ensureActive()
      Trash.transfer(temporary, target, false) {
        location == stamp(parent.path, true) && owned == stamp(temporary.path, true) && !TransferService.inUse(target.path)
      }
    } finally {
      if (owned == stamp(temporary.path, true)) temporary.delete()
    }
    FileRepository(context).notifyFilesChanged(listOf(target.path))
    TransferService.changed()
    return target.path
  }
}

private suspend fun scan(
  context: Context, folder: File, hidden: Boolean, source: Uri?, stop: AtomicBoolean, update: (Reading) -> Unit,
): DigestReport {
  val report = DigestReport(folder, source != null)
  val task = currentCoroutineContext()
  val digest = MessageDigest.getInstance("SHA-256")
  val expected = linkedMapOf<String, Map<String, String>>()
  var manifestName: String? = null
  var manifestHash: String? = null
  var scanned = 0
  var next = 0L
  fun checkpoint() {
    task.ensureActive()
    if (stop.get()) throw Stopped()
  }
  fun progress(name: String, part: Float? = null) {
    val now = SystemClock.elapsedRealtime()
    if (now < next) return
    update(Reading(name, scanned, part))
    next = now + 120L
  }
  fun register(path: String, hashes: Map<String, String>) {
    val name = path.removePrefix("./")
    val parts = name.split('/')
    require('\u0000' !in name && parts.none { it.isEmpty() || it == "." || it == ".." })
    if (!hidden && parts.any { it.startsWith('.') }) return
    require(expected.size < limit && expected.put(name, hashes) == null)
  }
  fun accept(line: String) {
    if (line.isBlank() || line.startsWith('#')) return
    val escaped = line.startsWith('\\')
    val text = line.removePrefix("\\")
    require(text.length > 66 && text[64] == ' ' && text[65] in " *")
    val hash = text.substring(0, 64).lowercase()
    require(hash.all { it in "0123456789abcdef" })
    val path = text.substring(66)
    register(if (escaped) decode(path) else path, mapOf("SHA-256" to hash))
  }
  fun read(uri: Uri) {
    val resolver = context.contentResolver
    manifestName = runCatching {
      resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
      }
    }.getOrNull()
    val input = DigestInputStream(checkNotNull(resolver.openInputStream(uri)), digest)
    report.mhl = (manifestName ?: uri.lastPathSegment).orEmpty().endsWith(".mhl", true)
    if (report.mhl) input.use { it.manifest(::checkpoint, ::register) }
    else InputStreamReader(input, Charsets.UTF_8.newDecoder()).buffered().use { reader ->
      val line = StringBuilder()
      var length = 0
      while (true) {
        if (length % 4096 == 0) checkpoint()
        val c = reader.read()
        if (c == -1) break
        require(++length <= 16 * 1024 * 1024 && line.length <= 8192)
        when {
          c == '\n'.code -> { accept(line.toString().removeSuffix("\r")); line.clear() }
          length != 1 || c != 0xfeff -> line.append(c.toChar())
        }
      }
      if (line.isNotEmpty()) accept(line.toString().removeSuffix("\r"))
    }
    require(expected.isNotEmpty())
    manifestHash = digest.digest().toHexString()
  }
  val buffer = ByteArray(128 * 1024)
  fun hash(file: File, name: String, wanted: Map<String, String>?): Map<String, String> {
    val before = checkNotNull(version(file))
    val original = file.snapshot()
    val digests = (wanted?.keys ?: setOf("SHA-256")).associateWith { MessageDigest.getInstance(it) }
    file.inputStream().use { stream ->
      var done = 0L
      while (true) {
        checkpoint()
        val count = stream.read(buffer)
        if (count < 0) break
        done += count
        check(done <= original.bytes)
        for (hash in digests.values) hash.update(buffer, 0, count)
        progress(name, done.toFloat() / original.bytes.coerceAtLeast(1L))
      }
      check(done == original.bytes && original.matches() && before == version(file))
    }
    return digests.mapValues { it.value.digest().toHexString() }
  }
  try {
    if (source != null) {
      try {
        read(source)
      } catch (stop: Stopped) {
        throw stop
      } catch (_: Exception) {
        task.ensureActive()
        report.invalid = true
        return report
      }
    }
    val pending = ArrayDeque<File>()
    pending.addLast(folder)
    var visited = 0
    while (pending.isNotEmpty()) {
      checkpoint()
      val current = pending.removeLast()
      val name = current.relativeTo(folder).path
      if (++visited > limit + 1) throw Stopped()
      progress(name)
      try {
        check(current.canonicalFile == current && !Trash.reserved(current.path) && !FileOperations.staging(current.path))
        if (OsConstants.S_ISDIR(Os.lstat(current.path).st_mode)) {
          val before = checkNotNull(version(current))
          val files = checkNotNull(current.listFiles())
          check(before == version(current))
          for (file in files.sortedByDescending { it.name }) {
            if ((!hidden && file.name.startsWith('.')) || Trash.reserved(file.path)) continue
            if (pending.size >= limit) throw Stopped()
            pending.addLast(file)
          }
          continue
        }
        val wanted = expected.remove(name)
        if (wanted != null && wanted.isEmpty()) {
          report.issues.add(Finding(name, R.string.media_unsupported))
          scanned++
          continue
        }
        val value = hash(current, name, wanted)
        if (source == null) report.manifest[name] = value.getValue("SHA-256")
        else {
          when {
            wanted == value -> report.matched++
            wanted != null -> report.issues.add(Finding(name, R.string.folder_changed))
            current.name == manifestName && value["SHA-256"] == manifestHash -> continue
            else -> report.issues.add(Finding(name, R.string.folder_added))
          }
        }
        scanned++
      } catch (stop: Stopped) {
        throw stop
      } catch (_: Exception) {
        task.ensureActive()
        report.partial = true
        report.issues.add(Finding(name.ifEmpty { folder.name }, R.string.folder_unchecked))
      }
    }
    if (!report.partial) for (name in expected.keys) report.issues.add(Finding(name, R.string.folder_lost))
  } catch (_: Stopped) {
    report.partial = true
  }
  return report
}

@Composable
internal fun FolderChecksums(folder: File, dismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val preference by SettingsStore.get(context).hidden.collectAsStateWithLifecycle()
  var hidden by remember(folder) { mutableStateOf(preference) }
  var stop by remember { mutableStateOf<AtomicBoolean?>(null) }
  var reading by remember { mutableStateOf<Reading?>(null) }
  var result by remember { mutableStateOf<DigestReport?>(null) }
  var saving by remember { mutableStateOf(false) }
  var destination by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<String?>(null) }
  var failed by remember { mutableStateOf(false) }
  fun start(source: Uri?) {
    val cancel = AtomicBoolean()
    stop = cancel
    result = null
    failed = false
    saved = null
    reading = null
    scope.launch {
      try {
        result = withContext(Dispatchers.IO) { scan(context, folder, hidden, source, cancel) { reading = it } }
      } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        failed = true
      } finally {
        stop = null
      }
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) start(uri)
  }
  val report = result
  if (destination && report != null) {
    Destination(folder.parent ?: folder.path, { destination = false }) { path ->
      destination = false
      failed = false
      saving = true
      scope.launch {
        try {
          saved = withContext(Dispatchers.IO) { report.save(context, File(path)) }
        } catch (_: Exception) {
          currentCoroutineContext().ensureActive()
          failed = true
        } finally {
          saving = false
        }
      }
    }
    return
  }
  BrowserSheet(stringResource(R.string.checksums), { stop?.set(true); dismiss() }) {
    Detail(folder.path)
    if (failed) Detail(stringResource(R.string.storage_failed))
    when {
      stop != null -> {
        val progress = reading
        val fraction = progress?.fraction
        if (fraction == null) LoadingBar(Modifier.fillMaxWidth()) else LoadingBar(Modifier.fillMaxWidth()) { fraction }
        if (progress != null) Detail(progress.files.toString() + " · " + progress.name)
        PearlButton(onClick = { stop?.set(true) }) { Text(stringResource(R.string.rename_cancel)) }
      }
      saving -> LoadingBar(Modifier.fillMaxWidth())
      else -> {
        if (report != null) Findings(report) else {
          Detail(stringResource(R.string.folder_digest_hint))
          Detail("ASC MHL · C4 / MD5 / SHA-1 / SHA-256")
        }
        saved?.let { Detail(stringResource(R.string.editor_saved, it)) }
        if (report != null && !report.comparing && !report.partial && report.manifest.isNotEmpty()) {
          ActionButton(onClick = { destination = true }) { Text(stringResource(R.string.editor_save)) }
        }
        Row(Modifier.fillMaxWidth().toggleable(hidden, role = Role.Switch) {
          hidden = it
          result = null
          saved = null
        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.show_hidden), Modifier.weight(1f))
          PreferenceSwitch(hidden, onCheckedChange = null)
        }
        PearlButton(onClick = { start(null) }) { Text(stringResource(R.string.folder_export)) }
        PearlButton(onClick = {
          runCatching { picker.launch(arrayOf("*/*")) }.onFailure { failed = true }
        }) { Text(stringResource(R.string.folder_verify)) }
      }
    }
  }
}

@Composable
private fun Findings(report: DigestReport) {
  if (report.invalid) {
    Detail(stringResource(if (report.mhl) R.string.setup_invalid else R.string.folder_bad_digest))
    return
  }
  val groups = remember(report) { report.issues.groupingBy { it.state }.eachCount() }
  if (report.partial) Text(stringResource(R.string.folder_partial), color = MaterialTheme.colorScheme.error)
  when {
    report.comparing -> {
      Text(stringResource(R.string.verify_passed) + " · " + report.matched,
        style = MaterialTheme.typography.titleMedium)
      if (!report.partial && groups.isEmpty()) Detail(stringResource(R.string.checksum_match))
    }
    report.manifest.isEmpty() && !report.partial -> Detail(stringResource(R.string.empty_folder))
    else -> Text("SHA-256 · " + report.manifest.size, style = MaterialTheme.typography.titleMedium)
  }
  if (groups.isEmpty()) return
  for ((label, count) in groups) {
    Text(stringResource(label) + " · " + count, style = MaterialTheme.typography.titleSmall)
  }
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
    items(report.issues) { item ->
      Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(stringResource(item.state), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
      }
    }
  }
}
