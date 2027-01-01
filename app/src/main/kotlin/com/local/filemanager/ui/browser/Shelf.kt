package com.local.filemanager.ui.browser

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Receipt
import com.local.filemanager.transfer.Receipts
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun Shelf(add: List<String>, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val store = remember { app.getSharedPreferences("shelf", Context.MODE_PRIVATE) }
  val scope = rememberCoroutineScope()
  var paths by remember { mutableStateOf(emptyList<String>()) }
  var selected by remember { mutableStateOf(emptySet<String>()) }
  var loaded by remember { mutableStateOf(false) }
  var checking by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  fun change(next: List<String>) {
    store.edit().putString("items", JSONArray(next).toString()).apply()
    paths = next
    selected = selected.intersect(next.toSet())
  }
  LaunchedEffect(Unit) {
    val saved = JSONArray(store.getString("items", "[]"))
    val all = (List(saved.length()) { saved.getString(it) } + add).distinct()
    change(all)
    selected = add.toSet()
    loaded = true
  }
  val picks = remember(paths, selected) { paths.filter { it in selected } }
  fun use(cut: Boolean) {
    if (checking || picks.isEmpty()) return
    val chosen = selected
    checking = true
    failed = false
    scope.launch {
      val valid = withContext(Dispatchers.IO) {
        try {
          picks.all { path ->
            ensureActive()
            val file = File(path)
            file.exists() && file.canonicalFile == file && !Trash.reserved(path) && !FileOperations.staging(path)
          }
        } catch (_: java.io.IOException) { false }
        catch (_: SecurityException) { false }
      }
      checking = false
      if (chosen != selected) return@launch
      if (!valid) failed = true else {
        rememberCopy(app, picks)
        if (cut) FileClipboard.cut(picks) else FileClipboard.copy(picks)
        close()
      }
    }
  }
  BrowserSheet(stringResource(R.string.shelf_title), close) {
    Detail(stringResource(R.string.shelf_hint))
    if (failed) Detail(stringResource(R.string.storage_failed))
    if (loaded && paths.isNotEmpty()) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(picks.size.toString(), Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium)
        TextButton({ use(false) }, enabled = picks.isNotEmpty() && !checking) { Text(stringResource(R.string.action_copy)) }
        TextButton({ use(true) }, enabled = picks.isNotEmpty() && !checking) { Text(stringResource(R.string.action_cut)) }
        Spacer(Modifier.weight(1f))
        IconButton({ selected = if (selected.isNotEmpty()) emptySet() else paths.toSet() }) {
          Icon(Icons.Rounded.SelectAll, stringResource(if (selected.isNotEmpty()) R.string.archive_none else R.string.select_all))
        }
      }
      LazyColumn(Modifier.heightIn(max = 370.dp)) {
        items(paths, key = { it }) { path ->
          val file = File(path)
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(path in selected, { selected = if (it) selected + path else selected - path },
              Modifier.semantics { contentDescription = path })
            Column(Modifier.weight(1f).clickable(enabled = reveal != null) { close(); reveal?.invoke(path) }.padding(vertical = 8.dp)) {
              Text(file.name)
              Text(file.parent.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
            IconButton({ change(paths - path) }) { Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " " + file.name) }
          }
        }
      }
    }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}

@Composable
internal fun ExportHistory(jobs: List<Receipt>, hidden: Boolean) {
  val app = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var failed by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) scope.launch {
      busy = true
      failed = false
      try {
        withContext(Dispatchers.IO) {
          val history = Receipts.get(app)
          checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
            out.write("[")
            var first = true
            for (job in jobs) for (row in history.rows(job.id)) {
              ensureActive()
              if (!hidden && ("/." in row.source || "/." in row.target)) continue
              if (!first) out.write(",\n")
              val record = JSONObject().put("time", job.time).put("action", if (job.moving) "move" else "copy")
                .put("source", row.source).put("target", row.target).put("state", row.state).put("reason", row.reason)
                .put("replacement", row.replacement).put("verificationRequested", job.verify)
              out.write(record.toString())
              first = false
            }
            out.write("]\n")
          }
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { busy = false }
    }
  }
  if (failed) Detail(stringResource(R.string.file_failed))
  if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
  else Option(R.string.receipts_export, Icons.Rounded.FileDownload) { output.launch("FenoX-transfers.json") }
}
