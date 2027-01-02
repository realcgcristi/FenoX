package com.local.filemanager.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.InputName
import com.local.filemanager.transfer.OutputNames
import com.local.filemanager.transfer.outputs
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.BitSet
import kotlinx.coroutines.*

internal class Extraction(val selected: BitSet, val output: File, val names: Map<String, String>)

@Composable
internal fun OutputNames.extract(book: ArchiveIndex, output: File, close: () -> Unit, pick: () -> Unit, run: (Extraction) -> Unit) {
  val leaves = remember(this) { book.leaves.associateBy { it.path } }
  OutputReview(this, R.string.archive_selected, close, pick, { it.item.path in leaves }) { keep ->
    val bits = BitSet()
    val names = keep.associate { it.item.path to it.path }
    for (row in keep) leaves[row.item.path]?.let { bits.set(it.start) }
    if (!bits.isEmpty) {
      val first = book.single
      val renamed = first?.let { names[it.path] }?.takeIf { it != first.path }
      val file = if (renamed == null) output else File(output.parentFile, renamed)
      run(Extraction(bits, file, names))
    }
  }
}

internal fun ArchiveIndex.plan(selected: BitSet, to: File): OutputNames {
  val chosen = items.values.filter { item ->
    item.path.isNotEmpty() && (selected.isEmpty || selected.nextSetBit(item.start) in item.start until item.end)
  }.map { InputName(it.path, if (it.folder) 0 else it.size, it.folder) }
  val disk = checkNotNull(to.parentFile)
  return outputs(chosen, disk, strict = true, limited = false, unknown = false)
}

private data class ZipDifference(val path: String, val state: Int, val left: ArchiveItem?, val other: File?, val revision: String?)

private suspend fun compareZip(
  folder: File, book: ArchiveIndex, secret: CharArray?, other: File, full: Boolean, status: (String) -> Unit,
): List<ZipDifference> {
  val job = currentCoroutineContext()
  val checkpoint = { job.ensureActive() }
  val second = if (other.isFile) Archives.read(other, null, checkpoint) else null
  val first = book.leaves.filterNot { it.folder }
  val prefix = book.single?.takeIf { it.folder && it.name == other.name && second == null }?.let { it.path + "/" }.orEmpty()
  val left = first.associateBy { it.path.removePrefix(prefix) }
  val right = second?.leaves?.filterNot { it.folder }?.associateBy { it.path }.orEmpty()
  val files = if (second != null) emptyMap() else visibleFiles(folder, other, status).filterNot { it == book.file }.associateBy { it.relativeTo(other).path }
  val rows = (left.keys + right.keys + files.keys).sorted()
  val equal = linkedSetOf<String>()
  var remaining = 1024L * 1024 * 1024
  val outline = rows.map { path ->
    checkpoint()
    val member = left[path]
    val file = files[path]
    val size = file?.length() ?: right[path]?.size
    val known = when {
      member == null -> R.string.folder_added
      size == null -> R.string.folder_lost
      member.size < 0 || size < 0 -> R.string.folder_unchecked
      size != member.size -> R.string.folder_changed
      !full -> R.string.same_length
      size > minOf(remaining, Archives.previewLimit) -> R.string.folder_unchecked
      else -> {
        equal.add(path)
        remaining -= size
        R.string.folder_unchecked
      }
    }
    ZipDifference(path, known, member, file, file?.let(::version))
  }
  if (equal.isEmpty()) return outline
  val a = Archives.hashes(book, equal.mapTo(hashSetOf()) { left.getValue(it).path }, secret, checkpoint)
  val b = second?.let { Archives.hashes(it, equal, null, checkpoint) }
  val hash = java.security.MessageDigest.getInstance("SHA-256")
  val buffer = ByteArray(65536)
  return outline.map { row ->
    checkpoint()
    if (row.path !in equal) return@map row
    status(row.path)
    val digest = a[row.left?.path] ?: return@map row
    val otherDigest = if (row.other == null) b?.get(row.path) else try {
      val file = row.other
      check(row.revision != null && version(file) == row.revision && file.ordinary(other))
      hash.reset()
      file.inputStream().use { input ->
        var total = 0L
        while (true) {
          checkpoint()
          val n = input.read(buffer)
          if (n < 0) break
          total += n
          check(total <= Archives.previewLimit)
          hash.update(buffer, 0, n)
        }
      }
      check(version(file) == row.revision)
      hash.digest()
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { null }
    row.copy(state = when {
      otherDigest == null -> R.string.folder_unchecked
      digest.contentEquals(otherDigest) -> R.string.batch_unchanged
      else -> R.string.folder_changed
    })
  }
}

@Composable
internal fun ZipCheck(
  file: File,
  close: () -> Unit,
  index: ArchiveIndex? = null,
  password: CharArray? = null,
  second: File? = null,
  select: ((BitSet) -> Unit)? = null,
) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  var target by remember { mutableStateOf(second) }
  var picking by remember { mutableStateOf(false) }
  var full by remember { mutableStateOf(true) }
  var results by remember(target, full) { mutableStateOf<List<ZipDifference>?>(null) }
  var chosen by remember(results) { mutableStateOf(emptySet<String>()) }
  var filter by remember(results) { mutableStateOf<Int?>(null) }
  var locked by remember(target) { mutableStateOf(false) }
  var shelf by remember { mutableStateOf<List<String>?>(null) }
  shelf?.let { paths ->
    Shelf(paths, null, { shelf = null })
    return
  }
  if (picking) {
    Destination(file.parent ?: repo.root.path, { picking = false }, source = true) { path ->
      target = File(path)
      picking = false
    }
    return
  }
  Workshop(if (second == null) R.string.compare_zip else R.string.compare_files, close) { work ->
    Detail(file.name)
    val other = target
    if (second == null) PearlButton({ picking = true }, Modifier.fillMaxWidth()) {
      Text(other?.path ?: stringResource(R.string.compare_zip))
    } else Detail(second.name)
    Choice(R.string.compare_bytes, full) { full = it }
    val rows = results
    if (rows == null) {
      if (locked) Detail(stringResource(R.string.zip_locked))
      Run(R.string.compare_files, other != null) {
        work.run({
          val active = currentCoroutineContext()
          try {
            val book = index ?: Archives.read(file, password) { active.ensureActive() }
            compareZip(repo.root, book, password, checkNotNull(other), full) { work.status = it }
          } catch (failure: ArchiveLocked) { locked = true; throw failure }
        }) { results = it }
      }
    } else {
      val counts = remember(rows) { rows.groupingBy { it.state }.eachCount() }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((key, count) in counts) ScopeButton(filter == key, { filter = key.takeIf { filter != it } },
          { Text(stringResource(key) + " · " + count) })
      }
      val visible = remember(rows, filter) { rows.filter { if (filter != null) it.state == filter else
        it.state != R.string.batch_unchanged && it.state != R.string.same_length } }
      if (R.string.folder_unchecked in counts) Detail(stringResource(R.string.zip_limits))
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
        items(visible, key = { it.path }) { row ->
          Row(Modifier.fillMaxWidth().clickable {
            chosen = if (row.path in chosen) chosen - row.path else chosen + row.path
          }.padding(vertical = 8.dp)) {
            androidx.compose.material3.Checkbox(row.path in chosen, null)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
              Text(row.path, style = MaterialTheme.typography.titleSmall)
              Detail(stringResource(row.state))
            }
          }
        }
      }
      val selected = remember(rows, chosen) { rows.filter { it.path in chosen } }
      if (selected.isNotEmpty()) {
        Detail(stringResource(R.string.selected_count, selected.size))
        if (select != null && selected.any { it.left != null }) Run(R.string.select_item) {
          val bits = BitSet()
          for (row in selected) row.left?.let { bits.set(it.start) }
          select(bits)
        }
        if (selected.any { it.other != null } && SettingsStore.get(context).recording) Run(R.string.shelf_add) {
          work.run({
            selected.mapNotNull { row -> row.other?.let {
              check(row.revision != null && version(it) == row.revision && it.ordinary(repo.root))
              it.path
            } }
          }) { shelf = it }
        }
        PearlButton({
          context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(
            android.content.ClipData.newPlainText(file.name, selected.joinToString("\n") { it.path }))
        }) { Text(stringResource(R.string.list_export)) }
      }
      SheetDone(close)
    }
  }
}
