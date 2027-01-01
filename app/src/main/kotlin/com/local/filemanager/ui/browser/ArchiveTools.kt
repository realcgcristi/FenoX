package com.local.filemanager.ui.browser

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.home.AppIcon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
private fun ResultPath(file: File, close: () -> Unit) {
  val reveal = LocalReveal.current
  Detail(file.path)
  if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) {
    close()
    reveal(file.path)
  }
  Run(R.string.review_done, action = close)
}

@Composable
internal fun ExportApk(packageName: String, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  var folder by remember { mutableStateOf(File(repo.root, Environment.DIRECTORY_DOWNLOADS)) }
  var picking by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  if (picking) {
    Destination(folder.path, { picking = false }) { folder = File(it); picking = false }
    return
  }
  Workshop(R.string.package_export, close) { work ->
    saved?.let { ResultPath(it, close); return@Workshop }
    Detail(packageName)
    Detail(folderLabel(folder))
    Option(R.string.archive_destination, Icons.Rounded.FolderOpen) { picking = true }
    Run(R.string.package_export) {
      work.run({ repo.exportPackage(packageName, folder) }) { saved = it }
    }
  }
}

@Composable
private fun Apps(back: () -> Unit, close: () -> Unit) {
  val manager = LocalContext.current.packageManager
  var query by remember { mutableStateOf("") }
  var chosen by remember { mutableStateOf<String?>(null) }
  chosen?.let { ExportApk(it, close); return }
  val apps by produceState<List<Pair<String, String>>?>(null, manager) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        manager.getInstalledApplications(0).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
          .map { it.packageName to it.loadLabel(manager).toString() }.sortedBy { it.second.lowercase() }
      }.getOrDefault(emptyList())
    }
  }
  BrowserSheet(stringResource(R.string.installed_apps), back) {
    ShortField(R.string.search, query) { query = it }
    val list = apps
    if (list == null) LoadingBar(Modifier.fillMaxWidth())
    else {
      val visible = list.filter { it.first.contains(query.trim(), true) || it.second.contains(query.trim(), true) }
      if (visible.isEmpty()) Detail(stringResource(R.string.search_no_match))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
        items(visible, key = { it.first }) { (id, label) ->
          Row(Modifier.fillMaxWidth().clickable { chosen = id }.padding(9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(id)
            Column(Modifier.weight(1f)) {
              Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(id, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Installer(files: List<File>, back: () -> Unit, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val parts by produceState<List<PackagePart>?>(null, files) {
    value = withContext(Dispatchers.IO) {
      runCatching { FileRepository(context).packages(files) }.getOrDefault(emptyList())
    }
  }
  val excluded = remember { mutableStateListOf<PackagePart>() }
  var blocked by remember { mutableStateOf(false) }
  val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    blocked = Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()
  }
  Workshop(R.string.package_install, back) { work ->
    val available = parts
    when {
      available == null -> LoadingBar(Modifier.fillMaxWidth())
      available.isEmpty() -> Detail(stringResource(R.string.apk_error))
      else -> {
        val selected = available - excluded.toSet()
        Detail(stringResource(R.string.selected_count, selected.size) + " · " + formatSize(selected.sumOf { it.bytes }))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
          items(available) { part ->
            Row(Modifier.fillMaxWidth().toggleable(part !in excluded, role = Role.Checkbox) {
              if (it) excluded.remove(part) else excluded.add(part)
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
              AquaCheck(part !in excluded, null)
              Text(part.name, Modifier.padding(8.dp))
            }
          }
        }
        if (blocked) Detail(stringResource(R.string.open_with_failed))
        Run(R.string.package_install, selected.isNotEmpty()) {
          if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            blocked = runCatching {
              settings.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
            }.isFailure
          } else work.run({ context.install(selected) { work.status = it } }) { close() }
        }
      }
    }
    PearlButton(back, Modifier.fillMaxWidth()) { Text(stringResource(R.string.player_back)) }
  }
}
