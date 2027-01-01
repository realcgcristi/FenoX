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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date

private data class CatalogHit(val drive: IndexedDrive, val row: IndexRow, val label: String)

@Composable
internal fun Catalog(active: List<Location>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val settings = remember { SettingsStore.get(context) }
  val paused by settings.paused.collectAsStateWithLifecycle()
  val allowed = !paused && settings.recording
  var excluded by remember { mutableStateOf(emptyList<String>()) }
  var revision by remember { mutableIntStateOf(0) }
  var drives by remember(allowed) { mutableStateOf<List<SearchDrive>>(emptyList()) }
  var saved by remember(allowed) { mutableStateOf<List<IndexedDrive>>(emptyList()) }
  var chosen by remember { mutableStateOf<String?>(null) }
  var query by remember { mutableStateOf("") }
  var request by remember { mutableStateOf<Fetch?>(null) }
  var queue by remember { mutableStateOf(false) }
  request?.let { RequestFile(it) { request = null } }
  if (queue) { FetchRequests(true) { queue = false }; return }
  var forgetting by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(allowed, revision) {
    if (!allowed) return@LaunchedEffect
    val data = withContext(Dispatchers.IO) {
      val plan = IndexPlan.read(context)
      val available = DriveScanner.locations(context, active).mapNotNull { drive ->
        val location = drive.root
        when {
          !drive.available -> null
          location is Location.Server -> {
            val account = android.util.Base64.encodeToString(location.client.account, android.util.Base64.NO_WRAP)
            drive.copy(key = "catalog/$account/" + drive.label)
          }
          location is Location.Device || drive.key == FindIndex.local -> drive
          else -> null
        }
      }
      val catalog = FindIndex.drives(context).map {
        if (it.key == FindIndex.local) it.copy(title = context.getString(R.string.internal_storage)) else it
      }
      available.filter { plan.allows(it.key) } to catalog
    }
    drives = data.first
    saved = data.second
  }
  val ui = LocalContext.current
  val parsed = remember(query, ui) { natural(ui, query) }
  var interpret by remember(query) { mutableStateOf(true) }
  var target by remember { mutableStateOf<Pair<Location, String>?>(null) }
  val reveal = LocalReveal.current
  var matches by remember(query, saved, chosen, interpret) { mutableStateOf<List<CatalogHit>?>(null) }
  LaunchedEffect(query, saved, chosen, interpret) {
    if (query.isBlank() || !allowed) return@LaunchedEffect
    delay(180)
    val filters = parsed.takeIf { interpret }
    val term = filters?.term ?: query.trim()
    val key = chosen
    val index = saved
    matches = withContext(Dispatchers.IO) {
      buildList {
        for (drive in index) {
          if (key != null && key != drive.key) continue
          val date = DateFormat.getDateInstance().format(Date(drive.scanned))
          for (row in FindIndex.find(context, drive.key, term, filters = filters, limit = 256)) {
            val suffix = if (!row.folder && row.size >= 0) " · " + formatSize(row.size) else ""
            add(CatalogHit(drive, row, drive.title + " · " + date + suffix + "\n" + row.path))
            if (size >= 1000) return@buildList
          }
        }
      }
    }
  }
  Workshop(R.string.drive_catalog, close) { work ->
    if (!allowed) { Detail(stringResource(R.string.find_paused)); return@Workshop }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(R.string.catalog_help), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
      com.local.filemanager.ui.analysis.IndexButton(true) { chosen = null; forgetting = null; revision++ }
    }
    if (excluded.isNotEmpty()) Detail(stringResource(R.string.skip_android) + " · " + excluded.joinToString())
    if (saved.isNotEmpty()) {
      ShortField(R.string.search, query) { query = it.take(160) }
      if (parsed != null) ScopeButton(interpret, { interpret = !interpret }, { Text(parsed.label) })
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        saved.forEach { drive ->
          ScopeButton(chosen == drive.key, { chosen = drive.key.takeIf { chosen != it }; forgetting = null }, { Text(drive.title) })
        }
      }
      if (query.isNotBlank()) {
        val lines = matches
        if (lines == null) LoadingBar(Modifier.fillMaxWidth())
        else if (lines.isEmpty()) Detail(stringResource(R.string.search_no_match))
        else ReviewRows(lines.map { it.label }) { i ->
          val hit = lines[i]
          val drive = drives.firstOrNull { it.key == hit.drive.key }
          val fetch = Fetch(hit.drive.key, hit.drive.title, hit.row.path, hit.row.size, hit.row.modified)
          if (drive == null && !hit.row.folder && fetch.valid()) request = fetch
          else if (drive == null) android.widget.Toast.makeText(context,
            context.getString(R.string.find_unavailable, hit.drive.title), android.widget.Toast.LENGTH_LONG).show()
          else work.run({ DriveScanner.resolve(context, drive, hit.row.path) }) { location ->
            if (drive.key == FindIndex.local && reveal != null) {
              close()
              reveal(hit.row.path)
            } else target = location
          }
        }
      }
    }
    if (query.isBlank()) {
      if (Fetch.all(context).isNotEmpty()) BorderButton({ queue = true }) { Text(stringResource(R.string.fetch_on_return)) }
      val stamp = remember { DateFormat.getDateTimeInstance() }
      for (item in saved.filter { chosen == null || it.key == chosen }) {
        Detail(item.title + " · " + stamp.format(Date(item.scanned)))
        BorderButton({
          if (forgetting == item.key) work.run({ FindIndex.clear(context, item.key) }) {
            chosen = null; forgetting = null; revision++
          } else forgetting = item.key
        }, Modifier.fillMaxWidth()) { Text(stringResource(if (forgetting == item.key) R.string.action_delete else R.string.catalog_forget)) }
      }
      for (drive in drives) {
        BorderButton({
          work.run({
            val result = DriveScanner.scan(context, listOf(drive), "", false, catalog = true) { work.status = it.checked.toString() }
            check(result.skipped.values.all { it == R.string.skip_android } && result.offline.isEmpty() &&
              FindIndex.drives(context).any { it.key == drive.key })
            result.skipped.keys.map { it.substringAfterLast("/Android/") }
          }) { skipped ->
            excluded = skipped.map { "Android/$it" }
            chosen = drive.key
            revision++
          }
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.catalog_update) + " · " + drive.label) }
      }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
  target?.let { (folder, focus) ->
    com.local.filemanager.ui.home.ConnectedFiles(folder, false, focus) { target = null }
  }
}
