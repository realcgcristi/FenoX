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
internal fun PortableProject(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val source = entries.first()
  var folder by remember { mutableStateOf(checkNotNull(File(source.path).parentFile)) }
  var picking by remember { mutableStateOf(false) }
  var plan by remember { mutableStateOf<ProjectBundle?>(null) }
  var excluded by remember { mutableStateOf(emptySet<File>()) }
  var saved by remember { mutableStateOf<File?>(null) }
  if (picking) {
    Destination(folder.path, { picking = false }) { folder = File(it); picking = false }
    return
  }
  Workshop(R.string.portable_project, close) { work ->
    saved?.let { ResultPath(it, close); return@Workshop }
    Detail(stringResource(R.string.portable_review))
    val project = plan
    if (project == null) {
      Run(R.string.sync_preview) {
        work.run({ bundle(repo.root, entries) { work.status = it } }) { plan = it }
      }
      return@Workshop
    }
    if (project.skipped > 0) Detail(stringResource(R.string.portable_skipped, project.skipped))
    if (project.parts.isEmpty()) {
      Detail(stringResource(R.string.search_no_match))
      Run(R.string.review_done, action = close)
      return@Workshop
    }
    Detail(stringResource(R.string.project_preview))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
      items(project.parts, key = { it.file.path }) { part ->
        val selected = part.file !in excluded
        Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox) {
          excluded = if (it) excluded - part.file else excluded + part.file
        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          androidx.compose.material3.Checkbox(selected, null)
          Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(part.name, style = MaterialTheme.typography.titleSmall)
            Text(part.file.relativeTo(repo.root).path, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
    Detail(stringResource(R.string.selected_count, project.parts.size - excluded.size))
    Detail(folderLabel(folder))
    Option(R.string.archive_destination, Icons.Rounded.FolderOpen) { picking = true }
    Run(R.string.portable_save, project.parts.any { it.file !in excluded && projectFile(it.name) }) {
      val base = if (source.isDirectory) source.name else source.name.substringBeforeLast('.')
      work.run({ project.save(repo, folder, "$base.zip", excluded) { work.status = it } }) { saved = it }
    }
  }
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

private class ArchiveProgress {
  val successes = mutableStateMapOf<File, File>()
  val failures = mutableStateMapOf<File, Int>()
}

@Composable
private fun Queue(files: List<File>, packing: Boolean, parent: File, repo: FileRepository,
  progress: ArchiveProgress, choose: () -> Unit, work: Operation, close: () -> Unit) {
  val reveal = LocalReveal.current
  val successes = progress.successes
  val failures = progress.failures
  val jobs = ArchiveJobs(repo, parent) { work.status = it }
  val targets by produceState<Map<File, File>?>(null, files, parent) {
    value = withContext(Dispatchers.IO) {
      val reserved = hashSetOf<String>()
      val sources = files.toHashSet()
      files.filter { file -> packing || rarLeader(file).let { it == file || it !in sources } }.associateWith { file ->
        val name = if (packing) file.name + ".zip" else file.name.dropLast(Archives.suffix(file.name).length)
          .trim().takeIf { FileOperations.isValidName(it) && !it.startsWith('.') } ?: "Archive"
        var next = name
        var n = 0
        while (File(parent, next).exists() || !reserved.add(next.lowercase())) {
          ensureActive()
          next = FileOperations.numberedName(name, !packing, ++n)
        }
        File(parent, next)
      }
    }
  }
  Detail(folderLabel(parent))
  if (successes.isEmpty()) Option(R.string.archive_destination, Icons.Rounded.FolderOpen, choose)
  val queue = targets ?: return LoadingBar(Modifier.fillMaxWidth())
  Detail(stringResource(R.string.connected_partial, successes.size, failures.size))
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
    items(queue.keys.toList(), key = { it.path }) { source ->
      val done = successes[source]
      val target = done ?: queue.getValue(source)
      Column(Modifier.fillMaxWidth().clickable(enabled = done != null && reveal != null) {
        close()
        reveal?.invoke(target.path)
      }.padding(vertical = 7.dp)) {
        Text(source.name, style = MaterialTheme.typography.titleSmall)
        Text((if (done == null) "→ " else "✓ ") + target.name, style = MaterialTheme.typography.bodyMedium)
        failures[source]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
      }
    }
  }
  if (successes.size == queue.size) return Run(R.string.review_done, action = close)
  Run(if (failures.isEmpty()) R.string.batch_start else R.string.updates_retry,
    !packing || files.none { parent.startsWith(it) }) {
    val pending = queue.filterKeys { it !in successes }
    work.run({
      for ((source, target) in pending) {
        currentCoroutineContext().ensureActive()
        val attempt = runCatching {
          if (packing) jobs.pack(listOf(source), ".zip", target.name.removeSuffix(".zip"), null)
          else jobs.unpack(source, target)
        }
        withContext(NonCancellable + Dispatchers.Main) {
          attempt.onSuccess {
            successes[source] = it
            failures.remove(source)
            repo.notifyFilesChanged(listOf(it.path))
          }.onFailure {
            if (it is CancellationException) throw it
            failures[source] = when (it) {
              is ArchiveSpace -> R.string.archive_space
              is ArchiveConflict -> R.string.archive_conflict
              is ArchiveLocked -> R.string.archive_protect
              is ArchiveParts -> R.string.archive_parts
              else -> R.string.action_problem
            }
          }
        }
      }
    }) {}
  }
}

@Composable
internal fun ArchiveTools(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  var source by remember { mutableStateOf<FileEntry?>(null) }
  var choosing by remember { mutableStateOf(false) }
  if (choosing) {
    Destination(repo.root.path, { choosing = false }, source = true) {
      source = FileEntry(File(it).name, it, true, 0, 0)
      choosing = false
    }
    return
  }
  val selection = entries.ifEmpty { listOfNotNull(source) }
  val files = remember(selection) { selection.map { File(it.path) }.distinct() }
  val single = selection.singleOrNull()?.takeUnless { it.isDirectory }
  val first = files.firstOrNull { it.extension == "001" }?.takeIf { piece ->
    files.all { it.parent == piece.parent && it.nameWithoutExtension == piece.nameWithoutExtension &&
      it.extension.length == 3 && it.extension.all(Char::isDigit) }
  }
  var parent by remember(files) { mutableStateOf(files.firstOrNull()?.parentFile?.takeIf { it.startsWith(repo.root) } ?: repo.root) }
  var picking by remember { mutableStateOf(false) }
  var mode by remember { mutableIntStateOf(0) }
  val progress = remember(files, parent, mode) { ArchiveProgress() }
  var saved by remember { mutableStateOf<File?>(null) }
  var count by remember { mutableIntStateOf(0) }
  var name by remember(files) { mutableStateOf(files.singleOrNull()?.name ?: "Archive") }
  var vault by remember { mutableStateOf("Vault") }
  var unchecked by remember(first, mode) { mutableStateOf(false) }
  var challenge by remember { mutableStateOf(false) }
  var split by remember { mutableStateOf(false) }
  var block by remember { mutableStateOf("64") }
  var format by remember { mutableStateOf(".7z") }
  var level by remember { mutableIntStateOf(5) }
  fun back() {
    if (mode == 0 || saved != null) close() else mode = 0
  }
  if (picking) {
    Destination(parent.path, { picking = false }) { parent = File(it); picking = false }
    return
  }
  if (mode == R.string.package_export) return Apps(::back, close)
  if (mode == R.string.package_install) return Installer(files, ::back, close)
  Workshop(if (mode == 0) R.string.archive_tools else mode, ::back) { work ->
    fun finish(file: File) {
      repo.notifyFilesChanged(listOf(file.path))
      saved = file
    }
    saved?.let {
      if (count > 0) Detail(stringResource(R.string.review_restored, count))
      if (unchecked) Detail(stringResource(R.string.join_unverified))
      ResultPath(it, close)
      return@Workshop
    }
    if (mode == 0) {
      if (entries.isEmpty()) Option(R.string.automation_source, Icons.Rounded.FolderOpen) { choosing = true }
      if (files.isNotEmpty()) {
        Detail(files.joinToString(limit = 3) { it.name })
        Option(R.string.action_compress, Icons.Rounded.FolderZip) { mode = R.string.action_compress }
        if (files.size > 1 && selection.all { it.isDirectory })
          Option(R.string.archive_per_folder, Icons.Rounded.FolderZip) { mode = R.string.archive_per_folder }
        if (files.size > 1 && selection.all { !it.isDirectory && Archives.suffix(it.name).isNotBlank() })
          Option(R.string.archive_all, Icons.Rounded.FolderOpen) { mode = R.string.archive_all }
        Option(R.string.archive_portable, Icons.Rounded.Lock) { mode = R.string.archive_portable }
        if (single != null) Option(R.string.archive_split, Icons.Rounded.ContentCut) { mode = R.string.archive_split }
        if (first != null) Option(R.string.archive_join, Icons.Rounded.JoinFull) { mode = R.string.archive_join }
        if (single?.name?.endsWith(".zip", true) == true)
          Option(R.string.archive_repair, Icons.Rounded.Build) { mode = R.string.archive_repair }
        if (files.all { it.extension.equals("apk", true) } || single != null &&
          files.single().extension.lowercase() in listOf("apks", "apkm", "xapk"))
          Option(R.string.package_install, Icons.Rounded.InstallMobile) { mode = R.string.package_install }
      }
      if (files.isEmpty()) Option(R.string.package_export, Icons.Rounded.Apps) { mode = R.string.package_export }
      return@Workshop
    }
    if (mode == R.string.archive_per_folder || mode == R.string.archive_all) {
      Queue(files, mode == R.string.archive_per_folder, parent, repo, progress, { picking = true }, work, close)
      return@Workshop
    }
    val jobs = ArchiveJobs(repo, parent) { work.status = it }
    val verified by produceState<Boolean?>(null, mode, first) {
      value = if (mode == R.string.archive_join && first != null) withContext(Dispatchers.IO) { jobs.verifiable(first) } else true
    }
    if (verified == false) {
      Detail(stringResource(R.string.join_unverified))
      Choice(R.string.join_anyway, unchecked) { unchecked = it }
    }
    val packing = mode == R.string.action_compress
    val portable = mode == R.string.archive_portable
    val divisible = format == ".7z" || format == ".zip"
    val pieces = mode == R.string.archive_split || packing && divisible && split
    val bytes = (block.toLongOrNull()?.takeIf { it in 1..8192 } ?: 0) * 1024 * 1024
    if (packing) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (choice in listOf(".7z", ".zip", ".tar", ".tar.gz", ".tar.zst", ".tar.lz4")) {
          ScopeButton(choice == format, { format = choice }, { Text(choice.removePrefix(".")) })
        }
      }
      ShortField(R.string.rename_label, name) { name = it }
      if (format == ".zip") FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (value in listOf(1, 5, 9)) ScopeButton(value == level, { level = value }, { Text("Deflate $value") })
      }
      if (divisible) Choice(R.string.archive_split, split) { split = it }
    }
    if (portable) ShortField(R.string.rename_label, vault) { vault = it }
    if (pieces) {
      EntryField(block, { block = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(stringResource(R.string.properties_size) + " · MiB (1–8192)") })
    }
    val output = when {
      portable -> "$vault.fxv"
      packing -> name + format
      first != null && mode == R.string.archive_join -> first.nameWithoutExtension
      mode == R.string.archive_repair -> files.single().nameWithoutExtension + ".recovered.zip"
      else -> files.single().name + ".parts"
    }
    val blocked = selection.any { it.isDirectory && parent.startsWith(File(it.path)) }
    val valid = FileOperations.isValidName(output) && (!portable || vault.isNotBlank()) && (!packing || name.isNotBlank())
    if (!valid) Detail(stringResource(R.string.rename_error_invalid))
    if (blocked) Detail(stringResource(R.string.paste_error_into_itself))
    val target = if (packing && pieces) File(File(parent, name), "$output.001") else File(parent, output)
    Detail(folderLabel(target))
    Option(R.string.archive_destination, Icons.Rounded.FolderOpen) { picking = true }
    Run(if (portable) R.string.archive_protect else R.string.batch_start, valid && !blocked && (verified == true || unchecked) && (!pieces || bytes > 0)) {
      when (mode) {
        R.string.archive_split -> work.run({ jobs.split(files.single(), bytes) }, ::finish)
        R.string.archive_join -> work.run({ jobs.join(requireNotNull(first), unchecked) }, ::finish)
        R.string.archive_repair -> work.run({ jobs.recover(files.single()) }) { (file, n) -> count = n; finish(file) }
        R.string.action_compress -> if (format == ".zip") challenge = true
          else work.run({ jobs.pack(files, format, name, null, if (pieces) bytes else 0L) }, ::finish)
        R.string.archive_portable -> challenge = true
      }
    }
    PearlButton(::back, Modifier.fillMaxWidth()) { Text(stringResource(R.string.player_back)) }
    if (challenge) ZipDialog(output, creating = true, portable = portable, dismiss = { challenge = false }) { password ->
      challenge = false
      work.run({
        try {
          if (portable) jobs.pack(files, ".fxv", vault, requireNotNull(password))
          else jobs.pack(files, ".zip", name, password, if (pieces) bytes else 0L, level)
        } finally { password?.fill('\u0000') }
      }, ::finish)
    }
  }
}
