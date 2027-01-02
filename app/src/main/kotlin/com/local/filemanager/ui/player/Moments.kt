package com.local.filemanager.ui.player

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.playback.Loop
import com.local.filemanager.playback.mediaRevision
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.mediaCopy
import com.local.filemanager.ui.viewer.timestamp
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.*

private data class Moment(val start: Long, val end: Long, val label: String = "") {
  fun time() = timestamp(start) + if (end > start) " → " + timestamp(end) else ""
  fun line(): String {
    fun seconds(ms: Long) = String.format(Locale.ROOT, "%d.%03d", ms / 1000, ms % 1000)
    return seconds(start) + "\t" + seconds(end) + "\t" + label + "\n"
  }
}

private fun List<Moment>.labels() = joinToString("") { it.line() }

private fun labels(text: String): List<Moment> {
  fun time(value: String): Long {
    val seconds = value.replace(',', '.').toDouble()
    require(seconds.isFinite() && seconds >= 0.0 && seconds < 1E12)
    return Math.round(seconds * 1000.0)
  }
  return text.removePrefix("\uFEFF").lineSequence().filter { it.isNotBlank() }.take(513).map {
    val parts = it.split('\t', limit = 3)
    val a = time(parts[0])
    val b = time(parts[1])
    val name = parts.getOrNull(2).orEmpty()
    require(a <= b && name.length <= 192 && name.none(Char::isISOControl))
    Moment(a, b, name)
  }.toList().also { require(it.size <= 512) }
}

private class Notebook(private val app: Context, private val uri: Uri) {
  private val prefs = app.getSharedPreferences("markers", Context.MODE_PRIVATE)
  private val key = hash(uri.toString())
  private val revision = checkNotNull(mediaRevision(app, uri))
  private val id = hash(revision.substringBefore('/'))
  private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") {
    it.toUByte().toString(16).padStart(2, '0')
  }
  private fun file(name: String) = AtomicFile(File(app.noBackupFilesDir, "moments/$name"))
  private val saved = file(id).takeIf { it.baseFile.exists() } ?: file(prefs.getString(key, null) ?: id)
  val rows: List<Moment>
  val changed: Boolean

  init {
    check(SettingsStore.get(app).recording)
    val original = runCatching { saved.openRead() }.getOrNull()
    val content = original?.bufferedReader()?.use { it.readText() }.orEmpty()
    changed = content.isNotEmpty() && content.substringBefore('\n') != revision
    rows = labels(content.substringAfter('\n', ""))
  }

  fun update(values: List<Moment>): Notebook {
    check(SettingsStore.get(app).recording && mediaRevision(app, uri) == revision)
    val target = file(id)
    require(values.size <= 512)
    val data = revision + "\n" + values.sortedBy { it.start }.labels()
    val output = target.startWrite()
    try {
      output.write(data.toByteArray())
      target.finishWrite(output)
    } catch (e: Exception) { target.failWrite(output); throw e }
    prefs.edit().putString(key, id).apply()
    return Notebook(app, uri)
  }
}

@Composable
internal fun Moments(uri: Uri, position: Long, duration: Long, loop: Loop?, seek: (Long) -> Unit, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val omissions by store.omissions.collectAsState()
  val paused by store.paused.collectAsState()
  if (paused || !store.recording || uri.scheme == "file" && remember(uri, omissions) {
      uri.path?.let { store.omitted(it) || "/." in it } != false
    }) {
    BrowserSheet(stringResource(R.string.moments_title), close) { Detail(stringResource(R.string.find_paused)) }
    return
  }
  key(uri) { Markers(uri, position, duration, loop, seek, close) }
}

@Composable
private fun Markers(uri: Uri, position: Long, duration: Long, loop: Loop?, seek: (Long) -> Unit, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = SettingsStore.get(app)
  val scope = rememberCoroutineScope()
  val work = remember(scope, uri) { Operation(scope) }
  var book by remember { mutableStateOf<Notebook?>(null) }
  var edit by remember { mutableStateOf<Moment?>(null) }
  var saved by remember { mutableStateOf<String?>(null) }
  var folder by remember { mutableStateOf(false) }
  var incoming by remember { mutableStateOf<List<Moment>?>(null) }
  var discard by remember { mutableStateOf(false) }
  val current = book
  val point = remember { Moment(position.coerceAtLeast(0L), position.coerceAtLeast(0L)) }
  LaunchedEffect(uri) { work.run({ Notebook(app, uri) }) { book = it } }
  fun save(items: List<Moment>) {
    if (current == null || work.busy) return
    saved = null
    work.run({ current.update(items) }) {
      book = it
      incoming = null
      edit = null
      discard = false
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
    if (source != null) work.run({
      val text = checkNotNull(app.contentResolver.openInputStream(source)).use { input ->
        val bytes = ByteArray(512 * 1024)
        var offset = 0
        while (true) {
          require(offset < bytes.size)
          val read = input.read(bytes, offset, bytes.size - offset)
          if (read < 0) break
          require(read > 0)
          offset += read
        }
        bytes.decodeToString(0, offset, throwOnInvalidSequence = true)
      }
      labels(text).also { require(it.isNotEmpty() && it.all { row -> duration <= 0 || row.end <= duration }) }
    }) { incoming = it }
  }
  if (folder && current != null) {
    Destination(Environment.getExternalStorageDirectory().path, { folder = false }) { path ->
      folder = false
      work.run({
        FileRepository(app).mediaCopy(File(path), "labels.txt", { store.recording }) {
          it.writeText(current.rows.labels())
        }
      }) { saved = it.path }
    }
    return
  }
  val editing = edit
  val pasted = incoming
  val list = current?.rows.orEmpty()
  BrowserSheet(stringResource(R.string.moments_title), close) {
    if (work.failed) Detail(stringResource(R.string.action_problem))
    if (work.busy) LoadingBar(Modifier.fillMaxWidth())
    else if (current != null) when {
      discard -> {
        Detail(stringResource(R.string.action_delete) + " · " + list.size)
        Run(R.string.action_delete) { save(emptyList()) }
        PearlButton({ discard = false }) { Text(stringResource(R.string.rename_cancel)) }
      }
      current.changed -> {
        Detail(stringResource(R.string.moments_remap))
        ReviewRows(list.take(6).map { it.time() + "  " + it.label })
        val valid = list.filter { duration <= 0 || it.end <= duration }
        Run(R.string.moments_keep, valid.isNotEmpty()) { save(valid) }
        PearlButton({ discard = true }) { Text(stringResource(R.string.editor_discard)) }
      }
      pasted != null -> {
        ReviewRows(pasted.map { it.time() + "  " + it.label })
        val merged = (list + pasted).distinct()
        Run(R.string.file_import, merged.size <= 512) { save(merged) }
        PearlButton({ incoming = null }) { Text(stringResource(R.string.rename_cancel)) }
      }
      editing != null -> {
        var name by remember(editing) { mutableStateOf(editing.label) }
        Detail(editing.time())
        ShortField(R.string.batch_name, name) { name = it.filterNot(Char::isISOControl).take(192) }
        Run(R.string.editor_save) {
          val row = editing.copy(label = name.trim())
          save((list - editing + row).distinct())
        }
        PearlButton({ edit = null }) { Text(stringResource(R.string.rename_cancel)) }
      }
      else -> {
        BorderButton({ save((list + point).distinct()) }, Modifier.fillMaxWidth(), enabled = list.size < 512) {
          Text(stringResource(R.string.moments_save) + " · " + point.time())
        }
        if (loop?.b != null) BorderButton({ save((list + Moment(loop.a, loop.b)).distinct()) },
          Modifier.fillMaxWidth(), enabled = list.size < 512) { Text(stringResource(R.string.moments_region)) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
          itemsIndexed(list) { index, row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f).clickable { seek(row.start); close() }.padding(10.dp)) {
                Text(row.time(), style = MaterialTheme.typography.labelLarge)
                if (row.label.isNotBlank()) Text(row.label)
              }
              ToolButton({ edit = row }) { Icon(Icons.Rounded.Edit, stringResource(R.string.luna_edit)) }
              ToolButton({ save(list.filterIndexed { i, _ -> i != index }) }) {
                Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete))
              }
            }
          }
        }
        if (list.isNotEmpty()) Option(R.string.moments_export, Icons.Rounded.SaveAlt) { folder = true }
        Option(R.string.moments_import, Icons.Rounded.FolderOpen) { picker.launch(arrayOf("text/*")) }
        saved?.let { Detail(it) }
      }
    }
    SheetDone(close)
  }
}
