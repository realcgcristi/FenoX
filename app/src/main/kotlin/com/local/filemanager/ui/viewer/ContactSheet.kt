package com.local.filemanager.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AtomicFile
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONArray

private fun number(index: Int) = (index + 1).toString().padStart(2, '0')

private suspend fun grid(
  items: List<StorageItem>, start: Int, pdf: Boolean, progress: (Int) -> Unit,
): Bitmap {
  val columns = if (pdf) 4 else ceil(sqrt(items.size * .8)).toInt().coerceIn(2, 8)
  val rows = if (pdf) 4 else (items.size + columns - 1) / columns
  val size = if (pdf) 416 else minOf(560, 2240 / columns)
  val inset = size / 8
  val strip = size / 8
  val step = size + strip
  val out = Bitmap.createBitmap(columns * size + 2 * inset, rows * step + 2 * inset, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(out)
  canvas.drawColor(android.graphics.Color.WHITE)
  val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.rgb(32, 36, 44)
    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    textSize = strip * .62f
    textAlign = Paint.Align.CENTER
  }
  val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  try {
    items.forEachIndexed { index, item ->
      currentCoroutineContext().ensureActive()
      progress(start + index)
      check(item.matches())
      val photo = checkNotNull(render(File(item.path), 0, size)).first.asAndroidBitmap()
      try {
        val x = inset + size * (index % columns + .5f)
        val y = inset + step * (index / columns) + size * .5f
        val scale = size * .468f / maxOf(photo.width, photo.height)
        val w = photo.width * scale
        val h = photo.height * scale
        canvas.drawBitmap(photo, null, RectF(x - w, y - h, x + w, y + h), paint)
        canvas.drawText(number(start + index), x, y + size * .5f + strip * .64f, label)
      } finally { photo.recycle() }
    }
    out.setHasAlpha(false)
    return out
  } catch (e: Throwable) {
    out.recycle()
    throw e
  }
}

private data class Proof(val item: StorageItem, val digest: String, val key: AtomicFile?)

private fun Context.keyFile(digest: String) = AtomicFile(
  File(noBackupFilesDir, "photo-sheets/" + digest.replace('/', '_').replace('+', '-'))
)

private fun SettingsStore.recordable(paths: Collection<String>) =
  recording && paths.none { "/." in it || omitted(it) }

private suspend fun FileRepository.printSheet(
  entries: List<FileEntry>, folder: File, pdf: Boolean, retain: Boolean, progress: (Int) -> Unit,
): Proof {
  require(entries.size in 2..96)
  val settings = SettingsStore.get(context)
  val before = settings.cleared
  val inputs = entries.map { mediaInput(it) }
  val keys = inputs.associate { it.path to checkNotNull(version(File(it.path))) }
  fun valid() = inputs.all { it.matches() && version(File(it.path)) == keys[it.path] }
  val target = mediaCopy(folder, "FenoX " + if (pdf) "Photos.pdf" else "Photos.jpg", ::valid) { draft ->
    if (pdf) {
      PDFBoxResourceLoader.init(context.applicationContext)
      PDDocument().use { document ->
        inputs.chunked(16).forEachIndexed { i, part ->
          val image = grid(part, i * 16, true, progress)
          try {
            val width = image.width / 3f
            val height = image.height / 3f
            val page = PDPage(PDRectangle(width, height))
            document.addPage(page)
            PDPageContentStream(document, page).use { stream ->
              stream.drawImage(JPEGFactory.createFromImage(document, image, .87f), 0f, 0f, width, height)
            }
          } finally { image.recycle() }
        }
        document.save(draft)
      }
      draft.document(context).use { check(it.numberOfPages == (inputs.size + 15) / 16) }
    } else {
      val image = grid(inputs, 0, false, progress)
      try {
        draft.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 89, it)) }
      } finally { image.recycle() }
    }
  }
  val snapshot = target.snapshot()
  val digest = target.fingerprint()
  check(snapshot.matches())
  if (!retain || settings.cleared != before || !settings.recordable(keys.keys)) return Proof(snapshot, digest, null)
  val key = context.keyFile(digest)
  val rows = JSONArray(inputs.map { JSONArray(listOf(it.path, keys.getValue(it.path))) })
  val stored = runCatching {
    if (key.baseFile.exists()) {
      check(key.readFully().toString(Charsets.UTF_8) == rows.toString())
      return@runCatching key
    }
    val stream = key.startWrite()
    try {
      stream.write(rows.toString().toByteArray())
      check(settings.cleared == before && settings.recordable(keys.keys))
      key.finishWrite(stream)
    } catch (e: Exception) {
      key.failWrite(stream)
      throw e
    }
    key
  }.getOrNull()
  return Proof(snapshot, digest, stored)
}

private data class PrintRef(val entry: FileEntry, val revision: String)

private fun PrintRef.available(store: SettingsStore): Boolean = store.recording && !store.omitted(entry.path) &&
  "/." !in entry.path && version(File(entry.path)) == revision

private suspend fun FileRepository.indexSheet(entry: FileEntry): Pair<AtomicFile, List<PrintRef?>> {
  val settings = SettingsStore.get(context)
  require(settings.recordable(listOf(entry.path)))
  val sheet = mediaInput(entry)
  require(sheet.bytes in 1..64L * 1024 * 1024)
  val key = context.keyFile(File(entry.path).fingerprint())
  require(sheet.matches())
  val index = JSONArray(key.readFully().toString(Charsets.UTF_8))
  require(index.length() in 2..96)
  return key to List(index.length()) { i ->
    val item = index.getJSONArray(i)
    val path = item.getString(0)
    if (!settings.recordable(listOf(path))) null else Shelves.inspect(path)?.let {
      PrintRef(it, item.getString(1)).takeIf { ref -> ref.available(settings) }
    }
  }
}

@Composable
internal fun ContactSheet(entries: List<FileEntry>, lookup: Boolean, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val settings = SettingsStore.get(context)
  val repo = remember { FileRepository(context) }
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  val paused by settings.paused.collectAsState()
  val omissions by settings.omissions.collectAsState()
  val allowed = remember(paused, omissions, entries) { settings.recordable(entries.map { it.path }) }
  var folder by remember { mutableStateOf(checkNotNull(File(entries.first().path).parentFile)) }
  var index by remember { mutableStateOf<List<PrintRef?>?>(null) }
  var key by remember { mutableStateOf<AtomicFile?>(null) }
  var pdf by remember { mutableStateOf(true) }
  var record by remember { mutableStateOf(true) }
  var proof by remember { mutableStateOf<Proof?>(null) }
  var choose by remember { mutableStateOf(false) }
  var sharing by remember { mutableStateOf(false) }
  val selected = remember { mutableStateListOf<Int>() }
  var shelf by remember { mutableStateOf<List<String>?>(null) }
  var forget by remember { mutableStateOf(false) }
  val result = proof
  fun dismiss() { if (work.busy) work.cancel() else close() }
  LaunchedEffect(lookup, allowed, omissions) {
    if (lookup) {
      index = null
      selected.clear()
      if (allowed) work.run({ repo.indexSheet(entries.single()) }) { (map, files) ->
        key = map
        index = files
      }
    }
  }
  val send = shelf
  when {
    send != null -> Shelf(send, null, { shelf = null })
    result != null && sharing -> ReviewCopies(proof = File(result.item.path) to result.digest, close = { sharing = false })
    choose -> Destination(folder.path, { choose = false }) { folder = File(it); choose = false }
    else -> DocumentDialog(::dismiss) {
      Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        DocumentHeader(stringResource(if (lookup) R.string.contact_lookup else R.string.contact_title), ::dismiss)
        Column(Modifier.weight(1f).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val original = index
          when {
            work.busy -> {
              LoadingBar(Modifier.fillMaxWidth())
              Text(work.status)
              BorderButton(work::cancel) { Text(stringResource(R.string.rename_cancel)) }
            }
            result != null -> {
              Text(result.item.path + "  ·  " + formatSize(result.item.bytes))
              if (result.key == null) Text(stringResource(R.string.contact_off))
              Box(Modifier.fillMaxWidth().weight(1f)) {
                Preview(remember(result) { result.item.entry() }, null)
              }
              ActionButton({ sharing = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_outputs)) }
              BorderButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
            }
            lookup && original == null -> {
              if (!allowed || work.failed) Text(stringResource(R.string.contact_none))
              else LoadingBar(Modifier.fillMaxWidth())
            }
            !lookup && entries.size !in 2..96 -> Text(stringResource(R.string.contact_limit))
            else -> {
              if (work.failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
              if (lookup) Text(stringResource(R.string.selected_count, selected.size))
              else Text(stringResource(R.string.contact_private), style = MaterialTheme.typography.bodyMedium)
              val count = original?.size ?: entries.size
              LazyVerticalGrid(GridCells.Adaptive(86.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(count) { i ->
                  val item = if (original != null) original[i]?.entry else entries[i]
                  val marked = i in selected
                  val colors = MaterialTheme.colorScheme
                  Column(Modifier.fillMaxWidth().background(
                    if (marked) colors.primaryContainer else colors.surfaceContainer, MaterialTheme.shapes.small)
                    .toggleable(value = marked, enabled = lookup && item != null) {
                      if (it) selected.add(i) else selected.remove(i)
                    }.padding(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (item != null) Thumbnail(item, Modifier.fillMaxWidth().aspectRatio(1f))
                    else Text(stringResource(R.string.transfer_changed), Modifier.heightIn(min = 70.dp),
                      style = MaterialTheme.typography.bodySmall)
                    Text((if (marked) "✓ " else "") + number(i), style = MaterialTheme.typography.titleSmall)
                    if (lookup && item != null) Text(item.name, style = MaterialTheme.typography.bodySmall,
                      maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  }
                }
              }
              if (original != null) {
                ActionButton({
                  val picks = selected.map { checkNotNull(original[it]) }
                  work.run({
                    require(picks.all { it.available(settings) })
                    picks.map { it.entry.path }
                  }) { shelf = it }
                }, Modifier.fillMaxWidth(), enabled = selected.isNotEmpty()) { Text(stringResource(R.string.shelf_add)) }
                PearlButton({ forget = true }) { Text(stringResource(R.string.contact_forget)) }
              } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  ScopeButton(pdf, { pdf = true }, { Text("PDF") })
                  ScopeButton(!pdf, { pdf = false }, { Text("JPEG") })
                  BorderButton({ choose = true }) { Text(folder.name) }
                }
                if (allowed) Choice(R.string.contact_remember, record) { record = it }
                ActionButton({
                  work.run({
                    repo.printSheet(entries, folder, pdf, allowed && record) {
                      work.status = (it + 1).toString() + "/" + entries.size
                    }
                  }) { proof = it }
                }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.editor_copy)) }
              }
            }
          }
        }
      }
    }
  }
  if (forget) WindowPrompt({ forget = false }, title = { Text(stringResource(R.string.contact_forget)) },
    dismissButton = { PearlButton({ forget = false }) { Text(stringResource(R.string.rename_cancel)) } },
    confirmButton = { ActionButton({ forget = false; work.run({ key?.delete() }) { close() } }) {
      Text(stringResource(R.string.contact_forget))
    } })
}
