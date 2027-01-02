package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.Encoding
import com.local.filemanager.ui.viewer.Recipe
import com.local.filemanager.ui.viewer.Resize
import com.local.filemanager.ui.viewer.attach
import com.local.filemanager.ui.viewer.encoder
import com.local.filemanager.ui.viewer.problem
import com.local.filemanager.ui.viewer.shareFolder
import java.text.NumberFormat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*

internal class ShareBundle(
  val entries: List<ArchiveSource>, val missing: List<String>, val omitted: Set<String>, val concealed: Int,
) {
  suspend fun verify(context: Context, chosen: List<ArchiveSource>) {
    val job = currentCoroutineContext()
    val settings = SettingsStore.get(context)
    check(FileRepository(context).hasStorageAccess() && settings.omissions.value == omitted)
    for (item in chosen) {
      job.ensureActive()
      check(!settings.omitted(item.file.path))
      item.unchanged()
    }
  }

  suspend fun write(
    context: Context, folder: File, name: String, contents: List<ArchiveSource>, status: (String) -> Unit,
  ): ArchiveSource {
    val job = currentCoroutineContext()
    val settings = SettingsStore.get(context)
    check(settings.omissions.value == omitted)
    val destination = File(folder, name)
    check(folder.usableSpace > 16_777_216L + contents.sumOf { it.size } && FileOperations.isValidName(name))
    ZipOutputStream(destination.outputStream().buffered()).use { zip ->
      val buffer = ByteArray(65536)
      for (item in contents) {
        job.ensureActive()
        check(settings.omissions.value == omitted)
        status(item.name)
        val entry = ZipEntry(if (item.folder) item.name + "/" else item.name)
        entry.time = item.file.lastModified()
        zip.putNextEntry(entry)
        item.read(buffer, { job.ensureActive() }) { n -> zip.write(buffer, 0, n) }
        zip.closeEntry()
      }
    }
    return ArchiveSource(destination, name)
  }
}

internal suspend fun prepareShare(context: Context, selected: List<FileEntry>, hidden: Boolean): ShareBundle {
  val repo = FileRepository(context)
  val settings = SettingsStore.get(context)
  val omissions = settings.omissions.value
  check(repo.hasStorageAccess())
  val job = currentCoroutineContext()
  val entries = mutableListOf<ArchiveSource>()
  val missing = mutableListOf<String>()
  var concealed = 0
  val known = hashSetOf<String>()
  val roots = FileOperations.Names()
  var budget = 8 * 1024 * 1024
  fun visit(file: File, name: String, depth: Int, expected: FileEntry? = null) {
    job.ensureActive()
    if (!known.add(file.path)) return
    budget -= name.length
    require(known.size <= 50000 && depth <= 64 && name.length <= 4096 && budget >= 0)
    if (settings.omitted(file.path) || !hidden && "/." in file.path) {
      concealed++
      return
    }
    val source = runCatching {
      check(file.startsWith(repo.root) && file != repo.root && FileOperations.isValidName(file.name))
      check(!file.name.any(Char::isISOControl) && file.canRead())
      if (expected != null) {
        val current = checkNotNull(file.localEntry())
        check(current.isDirectory == expected.isDirectory && (expected.inode == 0L ||
          current.inode == expected.inode && current.changed == expected.changed))
      }
      ArchiveSource(file, name)
    }.getOrNull()
    if (source == null) {
      missing += name
      return
    }
    if (source.folder) {
      val children = file.listFiles()
      if (children == null) {
        missing += name
        return
      }
      entries += source
      for (child in children) visit(child, name + "/" + child.name, depth + 1)
    } else entries += source
  }
  val ordered = if (selected.any { it.isDirectory }) selected.sortedBy { it.path.length } else selected
  for (item in ordered) {
    val name = roots.reserve(item.name, item.isDirectory)
    visit(File(item.path), name, 1, item)
  }
  check(omissions == settings.omissions.value)
  return ShareBundle(entries, missing, omissions, concealed)
}

private class ShareOutput(val files: List<ArchiveSource>, val rows: List<String>) {
  val total = files.sumOf { it.size }
}

private val resizable = setOf("jpg", "jpeg", "webp", "png", "bmp")

private suspend fun ShareBundle.render(
  context: Context, chosen: List<ArchiveSource>, resized: Map<String, Int>, gps: Boolean, limit: Long?,
  zip: String?, folder: File?, status: (String) -> Unit,
): ShareOutput {
  verify(context, chosen)
  val repo = FileRepository(context)
  val rows = mutableListOf<String>()
  val contents = mutableListOf<ArchiveSource>()
  val used = chosen.mapTo(hashSetOf()) { it.name.lowercase() }
  var photos = chosen.count { it.file.path in resized }
  var allowance = limit?.minus(chosen.sumOf { if (it.file.path in resized) 0L else it.size }) ?: 0L
  for ((index, item) in chosen.withIndex()) {
    currentCoroutineContext().ensureActive()
    val edge = resized[item.file.path]
    if (edge == null) {
      contents += item
      val name = if (zip == null) item.file.name else item.name
      rows += if (item.folder) "$name/" else name + " · " + formatSize(item.size)
      continue
    }
    status(item.name)
    check(!item.folder && item.file.extension.lowercase() in resizable)
    check(SettingsStore.get(context).omissions.value == omitted)
    item.unchanged()
    val format = if (item.file.extension.lowercase() in setOf("webp", "png")) Encoding.WebP else Encoding.JPEG
    val target = File(checkNotNull(folder), index.toString())
    check(target.mkdir())
    val prefix = item.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
    val stem = item.name.substringAfterLast('/').substringBeforeLast('.').trim().ifBlank { "FenoX" }
    val base = (stem + "." + format.extension).takeIf(FileOperations::isValidName) ?: "FenoX." + format.extension
    used.remove(item.name.lowercase())
    var leaf = base
    var i = 0
    while (!used.add((prefix + leaf).lowercase())) leaf = FileOperations.numberedName(base, false, ++i)
    val entry = checkNotNull(item.file.localEntry()).copy(name = leaf)
    val budget = if (allowance > 0) (allowance / photos).coerceIn(1024L, 500_000_000L) else 500_000_000L
    val copy = withContext(encoder) {
      Recipe(format, Resize(edge)).attach(repo, listOf(entry), target, budget, gps) {}.single()
    }
    photos--
    allowance -= copy.copy.bytes
    item.unchanged()
    val output = ArchiveSource(File(copy.copy.path), prefix + copy.copy.name)
    contents += output
    rows += output.name + " · " + copy.dimensions + " · " + formatSize(output.size) + if (copy.gps) " · GPS" else ""
  }
  val files = if (zip == null) contents else listOf(write(context, checkNotNull(folder), zip, contents, status))
  verify(context, chosen)
  return ShareOutput(files, rows)
}

@Composable
private fun Attachments(
  bundle: ShareBundle, chosen: List<ArchiveSource>, resized: Map<String, Int>, gps: Boolean,
  limit: Long?, zip: String?, back: () -> Unit, shared: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var sent by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf("") }
  var error by remember { mutableIntStateOf(0) }
  var output by remember { mutableStateOf<ShareOutput?>(null) }
  LaunchedEffect(Unit) {
    var pending: File? = null
    try {
      output = withContext(Dispatchers.IO) {
        if (zip != null || resized.isNotEmpty()) pending = shareFolder(context).canonicalFile
        bundle.render(context, chosen, resized, gps, limit, zip, pending) { status = it }
      }
      awaitCancellation()
    } catch (e: Throwable) { error = e.problem() }
    finally {
      if (!sent) withContext(Dispatchers.IO + NonCancellable) { pending?.deleteRecursively() }
    }
  }
  BrowserSheet(stringResource(R.string.sync_preview), back) {
    val result = output
    if (result == null && error == 0) {
      LoadingBar(Modifier.fillMaxWidth())
      if (status.isNotEmpty()) Detail(status)
    }
    if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
    if (result != null) {
      val fits = limit == null || result.total <= limit
      val number = NumberFormat.getIntegerInstance()
      Text((zip ?: stringResource(R.string.action_share)) + " · " + formatSize(result.total),
        style = MaterialTheme.typography.titleMedium)
      val measured = number.format(result.total) + (limit?.let { " / " + number.format(it) } ?: "") + " B"
      if (fits) Detail(measured) else Text(stringResource(R.string.share_limit) + " · " + measured,
        color = MaterialTheme.colorScheme.error)
      ReviewRows(result.rows)
      if (zip != null) Detail(stringResource(R.string.share_zip_note))
      Run(R.string.action_share, fits && !sending) {
        sending = true
        error = 0
        scope.launch {
          try {
            val intent = withContext(Dispatchers.IO) {
              bundle.verify(context, chosen)
              for (file in result.files) { ensureActive(); file.unchanged() }
              checkNotNull(FileSharing.buildShareIntent(context, result.files.map { it.file }))
            }
            ensureActive()
            check(bundle.omitted == SettingsStore.get(context).omissions.value)
            context.startActivity(intent)
            sent = true
            shared()
          } catch (e: CancellationException) { throw e }
          catch (_: Exception) { error = R.string.share_failed }
          finally { sending = false }
        }
      }
    }
    Run(R.string.player_back, action = back)
  }
}

@Composable
internal fun ZipShare(entries: List<FileEntry>, close: () -> Unit, shared: () -> Unit) {
  val context = LocalContext.current
  val folders = remember(entries) { entries.any { it.isDirectory } }
  var hidden by remember { mutableStateOf(false) }
  var zip by rememberSaveable(folders) { mutableStateOf(folders) }
  var number by rememberSaveable { mutableStateOf("") }
  var mb by rememberSaveable { mutableStateOf(true) }
  var gps by remember { mutableStateOf(false) }
  val limit = number.toLongOrNull()?.times(if (mb) 1_000_000L else 1_000L)
  val valid = number.isBlank() || limit != null && limit > 0
  val name = entries.singleOrNull()?.name?.plus(".zip")?.takeIf(FileOperations::isValidName) ?: "FenoX.zip"
  val settings = SettingsStore.get(context)
  val omissions by settings.omissions.collectAsState()
  var bundle by remember(entries, hidden, omissions) { mutableStateOf<ShareBundle?>(null) }
  var failed by remember(entries, hidden, omissions) { mutableStateOf(false) }
  var excluded by remember(entries) { mutableStateOf(emptySet<String>()) }
  var resized by remember(entries) { mutableStateOf(emptyMap<String, Int>()) }
  var preview by remember(bundle) { mutableStateOf(false) }
  LaunchedEffect(entries, hidden, omissions) {
    try { bundle = withContext(Dispatchers.IO) { prepareShare(context, entries, hidden) } }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  val review = bundle
  val blocked = remember(review, excluded) {
    val result = excluded.toMutableSet()
    if (result.isNotEmpty()) for (item in review?.entries.orEmpty()) {
      if (item.file.parent.orEmpty() in result) result.add(item.file.path)
    }
    result
  }
  val chosen = remember(review, blocked) { review?.entries.orEmpty().filter { it.file.path !in blocked } }
  val edits = remember(chosen, resized) { chosen.mapNotNull { item ->
    resized[item.file.path]?.let { item.file.path to it }
  }.toMap() }
  if (preview && review != null) {
    Attachments(review, chosen, edits, gps, limit, name.takeIf { zip }, { preview = false }) { shared(); close() }
    return
  }
  BrowserSheet(stringResource(if (folders) R.string.share_zip else R.string.action_share), close) {
    if (!folders) Choice(R.string.share_zip, zip) { zip = it }
    if (folders || (review?.concealed ?: 0) > 0 || hidden) Choice(R.string.show_hidden, hidden) { hidden = it }
    if (failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
    else if (review == null) LoadingBar(Modifier.fillMaxWidth()) else {
      if (review.concealed > 0) Detail(stringResource(R.string.home_hidden) + " · " +
        stringResource(R.string.paste_skipped, review.concealed))
      if (review.missing.isNotEmpty()) {
        Detail(stringResource(R.string.setup_skipped, review.missing.size))
        ReviewRows(review.missing)
      }
      Text((if (zip) "$name · " else "") + pluralStringResource(R.plurals.items_count, chosen.size, chosen.size) +
        " · " + formatSize(chosen.sumOf { it.size }))
      if (review.entries.isNotEmpty()) {
        EntryField(number, { if (it.length <= 8 && it.all(Char::isDigit)) number = it }, Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.share_limit)) }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !valid,
          suffix = { Text(if (mb) "MB" else "KB") },
          supportingText = { if (number.isEmpty()) Text(stringResource(R.string.transfer_unlimited)) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ScopeButton(mb, { mb = true }, { Text("MB") })
          ScopeButton(!mb, { mb = false }, { Text("KB") })
          PearlButton({ excluded = if (chosen.isEmpty()) emptySet() else review.entries.mapTo(hashSetOf()) { it.file.path } }) {
            Text(stringResource(if (chosen.isEmpty()) R.string.select_all else R.string.archive_none))
          }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
          items(review.entries, key = { it.file.path }) { item ->
            val path = item.file.path
            val included = path !in blocked
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
              .toggleable(included, role = Role.Checkbox) { checked ->
                val paths = if (item.folder) review.entries.asSequence().map { it.file.path }
                  .filter { it == path || it.startsWith("$path/") }.toSet() else setOf(path)
                excluded = if (!checked) blocked + paths else {
                  val parents = generateSequence(item.file.parentFile) { it.parentFile }.map { it.path }.toSet()
                  blocked - paths - parents
                }
              }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              AquaCheck(included, null)
              val label = if (zip) item.name else item.file.name
              Text(if (item.folder) "$label/" else label + " · " + formatSize(item.size),
                Modifier.weight(1f).padding(start = 8.dp))
            }
            if (included && !item.folder && item.file.extension.lowercase() in resizable) {
              val edge = resized[path]
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ScopeButton(edge == null, { resized = resized - path }, { Text(stringResource(R.string.images_original)) })
                for (pixels in listOf(2048, 1280, 640)) ScopeButton(edge == pixels, {
                  resized = resized + (path to pixels)
                }, { Text("$pixels px") })
              }
            }
          }
        }
        if (edits.isNotEmpty()) {
          Choice(R.string.share_gps, gps) { gps = it }
          if (!gps) Detail(stringResource(R.string.images_private))
          Detail(stringResource(R.string.media_motion_hint))
          if (limit != null) Detail(stringResource(R.string.images_limit_hint))
        }
        Run(R.string.sync_preview, valid && chosen.isNotEmpty()) { preview = true }
      }
    }
    Run(R.string.rename_cancel, action = close)
  }
}
