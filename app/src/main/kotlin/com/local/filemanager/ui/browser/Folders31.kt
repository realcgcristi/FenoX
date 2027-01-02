package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun Templates(path: String, close: () -> Unit) {
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("folder_templates", Context.MODE_PRIVATE) }
  val reveal = LocalReveal.current
  var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
  var name by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  var target by remember { mutableStateOf("") }
  val starters = remember { context.getSharedPreferences("template_content", Context.MODE_PRIVATE) }
  var files by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
  var chosen by remember { mutableStateOf<String?>(null) }
  var failed by remember { mutableStateOf(false) }
  val pick = androidx.activity.compose.rememberLauncherForActivityResult(
    androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
  ) { uri ->
    val key = chosen
    if (uri != null && key != null) {
      failed = runCatching {
        require(uri.scheme == "content")
        context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        files = files + (key to "uri:$uri")
      }.isFailure
    }
  }
  val destinations = remember(body) { runCatching { templatePaths(body).filterNot { it.endsWith('/') } }.getOrDefault(emptyList()) }
  val valid = remember(body) { runCatching { templatePaths(body) }.isSuccess }
  Workshop(R.string.templates, close) { work ->
    Detail(stringResource(R.string.template_paths))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      names.forEach { id ->
        ScopeButton(name == id, {
          name = id
          body = prefs.getString(id, "").orEmpty()
          val row = org.json.JSONObject(starters.getString(id, null) ?: "{}")
          files = row.keys().asSequence().associateWith { row.getString(it) }
          chosen = null
        }, { Text(id) })
      }
    }
    ShortField(R.string.template_name, name) { name = it.take(80) }
    EntryField(body, { body = it.take(16000) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
      isError = body.isNotBlank() && !valid, label = { Text(stringResource(R.string.template_tree)) })
    val active = files.filterKeys { it in destinations }
    if (destinations.isNotEmpty()) {
      Detail(stringResource(R.string.template_note) + " · {name} · {date}")
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        destinations.forEach { path ->
          ScopeButton(path == chosen, { chosen = path }, { Text((if (path in files) "✓ " else "") + path) })
        }
      }
      chosen?.takeIf { it in destinations }?.let { key ->
        val value = files[key].orEmpty()
        if (value.startsWith("uri:")) Detail(android.net.Uri.parse(value.drop(4)).lastPathSegment.orEmpty())
        else EntryField(value.removePrefix("text:"), { text ->
          files = if (text.isEmpty()) files - key else files + (key to ("text:" + text.take(8192)))
        }, Modifier.fillMaxWidth(), maxLines = 5, label = { Text(stringResource(R.string.template_note)) })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          BorderButton({ pick.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.editor_copy)) }
          if (value.isNotEmpty()) BorderButton({ files = files - key }) { Text(stringResource(R.string.archive_clear)) }
        }
        if (failed) Detail(stringResource(R.string.action_problem))
      }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      BorderButton({
        starters.edit().putString(name, org.json.JSONObject(active).toString()).apply()
        prefs.edit().putString(name, body).apply()
        names = prefs.all.keys.sorted()
      }, Modifier.weight(1f), enabled = valid && name.isNotBlank() && name == name.trim()) { Text(stringResource(R.string.template_save)) }
      if (name in names) BorderButton({
        prefs.edit().remove(name).apply()
        starters.edit().remove(name).apply()
        names = prefs.all.keys.sorted()
      }) { Text(stringResource(R.string.action_delete)) }
    }
    ShortField(R.string.template_title, target) { target = it.take(255) }
    Detail(File(path, target).path)
    Run(R.string.create, valid && FileOperations.isValidName(target)) {
      work.run({ makeTemplate(context, File(path), target, body, active) }) { close(); reveal?.invoke(it.path) }
    }
  }
}

@Composable
internal fun DuplicateFolders(path: String, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val reveal = LocalReveal.current
  var groups by remember { mutableStateOf<List<List<File>>?>(null) }
  Workshop(R.string.folder_twins, close) { work ->
    Detail(stringResource(R.string.twins_hint))
    Detail(path)
    val list = groups
    if (list != null) {
      if (list.isEmpty()) Detail(stringResource(R.string.search_no_match))
      else {
        val rows = remember(list) { list.flatMapIndexed { i, group -> group.map { i + 1 to it.path } } }
        ReviewRows(rows.map { (id, name) -> "#$id   $name" }) { index ->
          close()
          reveal?.invoke(rows[index].second)
        }
      }
    }
    Run(if (groups == null) R.string.search else R.string.rescan) {
      work.run({ twins(FileRepository(context).root, File(path)) { work.status = it } }) { groups = it }
    }
  }
}

@Composable
internal fun Flatten(paths: List<String>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val root = remember { FileRepository(context).root }
  var output by remember { mutableStateOf<File?>(null) }
  var picking by remember { mutableStateOf(false) }
  var inputs by remember { mutableStateOf<List<File>?>(null) }
  val folder = output
  if (picking) {
    Destination(folder?.path ?: root.path, { picking = false }) {
      output = File(it)
      picking = false
    }
    return
  }
  Workshop(R.string.flatten_here, close) { work ->
    Detail(stringResource(R.string.flatten_hint))
    val files = inputs
    if (files == null) {
      Detail(paths.joinToString("\n", limit = 5))
      Run(R.string.search) {
        work.run({
          paths.flatMap { visibleFiles(root, File(it)) { name -> work.status = name } }.distinct()
        }) { inputs = it }
      }
    } else if (files.isEmpty()) Detail(stringResource(R.string.empty_folder))
    else {
      Detail(pluralStringResource(R.plurals.items_count, files.size, files.size))
      val counts = remember(files) { files.groupingBy { it.name.lowercase() }.eachCount() }
      val rows = remember(files) { files.sortedByDescending { counts.getValue(it.name.lowercase()) }.map {
        (if (counts.getValue(it.name.lowercase()) > 1) "×" + counts[it.name.lowercase()] + "   " else "") + it.path
      } }
      ReviewRows(rows)
      BorderButton({ picking = true }, Modifier.fillMaxWidth()) { Text(folder?.path ?: stringResource(R.string.use_folder)) }
      val blocked = folder != null && paths.any { folder.startsWith(File(it)) }
      if (blocked) Detail(stringResource(R.string.paste_error_into_itself))
      Run(R.string.copy_here, folder != null && !blocked) {
        val sources = FileClipboardState(ClipboardMode.Copy, files.map { it.path })
        if (TransferService.enqueue(context, sources, checkNotNull(folder))) close() else work.failed = true
      }
    }
  }
}
