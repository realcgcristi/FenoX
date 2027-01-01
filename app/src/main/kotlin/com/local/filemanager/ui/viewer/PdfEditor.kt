package com.local.filemanager.ui.viewer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.PdfPage
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.exportPdf
import com.local.filemanager.data.pdfCount
import com.local.filemanager.data.splitPdf
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlinx.coroutines.*

internal data class Sheet(
  val source: PdfPage, val marks: List<Mark> = emptyList(), val forms: Boolean = false, val count: Int = 0,
) {
  fun rotate() = copy(source = source.copy(turns = (source.turns + 1) % 4), marks = turn(marks))

  fun render(edge: Int, marked: Boolean): ImageBitmap {
    val fd = ParcelFileDescriptor.open(source.file, ParcelFileDescriptor.MODE_READ_ONLY)
    val raw = ThumbnailLoader.page(fd, source.index, edge).first
    val page = if (source.turns == 0) raw else {
      val matrix = Matrix().apply { setRotate(source.turns * 90f) }
      Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also { raw.recycle() }
    }
    if (marked && marks.isNotEmpty()) ink(marks, page.width, page.height)?.let {
      Canvas(page).drawBitmap(it, 0f, 0f, null)
      it.recycle()
    }
    return page.asImageBitmap()
  }
}

internal data class Book(val pages: List<Sheet>, val index: Int) {
  fun replace(sheet: Sheet) = copy(pages = pages.toMutableList().apply { set(index, sheet) })
  fun move(to: Int) = Book(pages.toMutableList().apply { add(to, removeAt(index)) }, to)
  fun remove() = Book(pages.toMutableList().apply { removeAt(index) }, minOf(index, pages.size - 2))
}

private class Draft(private val app: Application, val file: File, private val initial: Int) : ViewModel() {
  private val journal = PdfJournal(app, file)
  private var writing: Job? = null
  private var finished = false
  private var earlier by mutableStateOf(false)
  var offered by mutableStateOf(false)
    private set
  var damaged by mutableStateOf(false)
    private set
  var replaced by mutableStateOf(false)
    private set
  var warning by mutableStateOf(false)
    private set
  var marking by mutableStateOf(false)
  var live by mutableStateOf<List<Mark>?>(null)
    private set
  private val undo = mutableStateListOf<Book>()
  private val redo = mutableStateListOf<Book>()
  var book by mutableStateOf(Book(emptyList(), 0))
    private set
  var backs by mutableStateOf(emptyList<Sheet>())
    private set
  var comparing by mutableStateOf(false)
    private set
  var dialog by mutableIntStateOf(0)
  var error by mutableIntStateOf(0)
  var task by mutableStateOf<Job?>(null)
    private set
  var progress by mutableIntStateOf(0)
    private set
  var total by mutableIntStateOf(0)
    private set
  var saved by mutableStateOf(emptyList<File>())
    private set
  var extracting = false
    private set
  fun clear() { saved = emptyList() }
  val changed get() = earlier || undo.isNotEmpty() || live != null
  val previous get() = undo.isNotEmpty()
  val forward get() = redo.isNotEmpty()

  init {
    run(R.string.editor_read) {
      val saved = try {
        journal.open()
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (error: Exception) {
        if (!journal.found) throw error
        damaged = true
        offered = true
        return@run
      }
      if (saved != null) {
        replaced = withContext(Dispatchers.IO) { journal.changed }
        book = saved
        earlier = true
        offered = true
      } else fresh()
    }
  }

  private suspend fun fresh() {
    val pages = load(null)
    book = Book(pages, initial.coerceIn(pages.indices))
  }

  fun recover(keep: Boolean) {
    if (keep && !damaged) {
      offered = false
      return
    }
    run(R.string.editor_read) {
      journal.store(null)
      offered = false
      damaged = false
      earlier = false
      book = Book(emptyList(), 0)
      fresh()
    }
  }

  private fun snapshot(): Book? {
    if (!changed || book.pages.isEmpty()) return null
    val notes = live ?: return book
    return book.replace(book.pages[book.index].copy(marks = notes))
  }

  fun checkpoint(immediate: Boolean = false) {
    if (finished || offered || book.pages.isEmpty()) return
    val state = snapshot()
    writing?.cancel()
    writing = viewModelScope.launch {
      try {
        if (!immediate) delay(180)
        journal.store(state)
        warning = false
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        warning = true
      }
    }
  }

  fun trace(notes: List<Mark>) {
    val next = notes.takeIf { it != book.pages[book.index].marks }
    if (live == next) return
    live = next
    checkpoint()
  }

  fun closeMarkup(notes: List<Mark>?) {
    marking = false
    live = null
    if (notes != null) edit(book.replace(book.pages[book.index].copy(marks = notes)))
    checkpoint(true)
  }

  fun discard(done: () -> Unit) = run(R.string.editor_write) {
    writing?.cancel()
    journal.store(null)
    finished = true
    done()
  }

  private suspend fun load(uri: Uri?): List<Sheet> = withContext(Dispatchers.IO) {
    val copy = File.createTempFile("source", ".pdf", journal.workspace)
    try {
      val before = if (uri == null) checkNotNull(stamp(file.path)) else null
      val stream = if (uri == null) file.inputStream() else {
        require(uri.scheme == "content" && uri.authority?.substringAfterLast('@') != app.packageName + ".fileprovider")
        checkNotNull(app.contentResolver.openInputStream(uri))
      }
      stream.use { input ->
        copy.outputStream().use { out ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
          }
          out.fd.sync()
        }
      }
      if (before != null) check(stamp(file.path) == before)
      if (before != null) journal.version = before
      var forms = false
      val count = pdfCount(app, copy) { forms = it }
      require(count > 0)
      List(count) { Sheet(PdfPage(copy, it), forms = forms, count = count) }
    } catch (e: Exception) {
      copy.delete()
      throw e
    }
  }

  fun merge(inputs: List<Uri>) = run(R.string.editor_read) {
    val added = inputs.flatMap { load(it) }
    if (added.isNotEmpty()) edit(Book(book.pages + added, book.pages.size))
  }

  fun stack(uri: Uri, compare: Boolean = false) = run(R.string.editor_read) {
    backs = load(uri)
    comparing = compare
  }

  fun interleave(mixed: Book?) {
    val second = backs.firstOrNull()?.source?.file ?: return
    backs = emptyList()
    if (mixed == null) viewModelScope.launch(Dispatchers.IO) { second.delete() }
    else edit(mixed)
  }

  fun select(i: Int) {
    book = book.copy(index = i)
    if (changed) checkpoint()
  }
  fun edit(next: Book) {
    if (next == book) return
    if (undo.size == 24) {
      earlier = true
      undo.removeAt(0)
    }
    undo.add(book)
    redo.clear()
    book = next
    checkpoint()
  }

  fun undo() {
    if (undo.isEmpty()) return
    redo.add(book)
    book = undo.removeAt(undo.lastIndex)
    checkpoint()
  }

  fun redo() {
    if (redo.isEmpty()) return
    undo.add(book)
    book = redo.removeAt(redo.lastIndex)
    checkpoint()
  }

  fun save(name: String, sheets: List<Sheet>, after: Int?, extract: Boolean, keep: Boolean) = run(R.string.editor_write) {
    extracting = extract
    val folder = checkNotNull(file.parentFile)
    total = sheets.size
    val pages = sheets.map { it.source }
    val draw = { index: Int, width: Int, height: Int -> ink(sheets[index].marks, width, height) }
    val count = { done: Int -> progress = done }
    saved = if (after != null) splitPdf(app, folder, name, pages, after, draw, count)
      else listOf(exportPdf(app, folder, name, pages, draw, count, keep))
    if (!extract) {
      finished = true
      writing?.cancel()
      withContext(NonCancellable) { journal.store(null) }
    }
  }

  private fun run(failure: Int, action: suspend () -> Unit) {
    if (task != null) return
    progress = 0
    total = 0
    val work = viewModelScope.launch(start = CoroutineStart.LAZY) {
      try {
        action()
      } catch (e: CancellationException) {
        throw e
      } catch (_: com.local.filemanager.data.SignedPdf) {
        error = R.string.pdf_signed
      } catch (_: UnsupportedOperationException) {
        error = R.string.pdf_unsupported
      } catch (_: Exception) {
        error = failure
      } finally {
        task = null
      }
    }
    task = work
    work.start()
  }

  override fun onCleared() {
    val keep = !finished && (offered || changed || (journal.found && book.pages.isEmpty()))
    journal.close(keep, if (keep && !offered) snapshot() else null)
  }
}

private val drawing = ThumbnailLoader.workers

@Composable
internal fun preview(sheet: Sheet, edge: Int, marked: Boolean = true): Result<ImageBitmap>? {
  var image by remember(sheet, edge, marked) { mutableStateOf<Result<ImageBitmap>?>(null) }
  LaunchedEffect(sheet, edge, marked) {
    image = withContext(drawing) { runCatching { sheet.render(edge, marked) } }
  }
  return image
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PdfEditor(path: String, initial: Int, back: () -> Unit, open: (String, Boolean) -> Unit) {
  val app = LocalContext.current.applicationContext as Application
  val draft = viewModel<Draft> { Draft(app, File(path), initial) }
  LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { draft.checkpoint(true) }
  LaunchedEffect(draft.warning) {
    if (draft.warning) android.widget.Toast.makeText(app, R.string.editor_draft_warning, android.widget.Toast.LENGTH_LONG).show()
  }
  val book = draft.book
  val pages = book.pages
  val i = book.index
  var menu by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  val marking = draft.marking
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
    if (it.isNotEmpty()) draft.merge(it)
  }
  val backs = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
    if (it != null) draft.stack(it)
  }
  val compare = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
    if (it != null) draft.stack(it, compare = true)
  }
  fun merge() {
    try {
      picker.launch(arrayOf("application/pdf"))
    } catch (_: Exception) {
      draft.error = R.string.editor_read
    }
  }
  fun close() {
    when {
      draft.task != null -> draft.task?.cancel()
      draft.offered -> back()
      draft.changed -> leaving = true
      else -> back()
    }
  }

  val active = pages.getOrNull(i)
  val image = active?.let { preview(it, 2000, !marking) }
  BackHandler(!marking) { close() }
  if (marking && active != null) {
    when {
      image == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      image.isFailure -> LaunchedEffect(Unit) { draft.closeMarkup(null); draft.error = R.string.viewer_failed }
      else -> Markup(image.getOrThrow(), active.marks, { draft.closeMarkup(null) }, draft.live, draft::trace, apply = draft::closeMarkup)
    }
    return
  }

  val busy = draft.task != null
  Scaffold(
    topBar = {
      CompactBar(
        title = {
          val title = if (pages.isEmpty()) stringResource(R.string.pdf_edit) else stringResource(R.string.viewer_page, i + 1, pages.size)
          Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          IconButton(onClick = ::close, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
          }
        },
        actions = {
          if (!busy && active != null) {
            IconButton(onClick = draft::undo, enabled = draft.previous, modifier = Modifier.crystal()) {
              Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
            }
            IconButton(onClick = draft::redo, enabled = draft.forward, modifier = Modifier.crystal()) {
              Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
            }
            Box {
              IconButton(onClick = { menu = true }, modifier = Modifier.crystal()) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options))
              }
              ActionMenu(menu, { menu = false }) {
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Rounded.LibraryAdd, null) },
                  text = { Text(stringResource(R.string.pdf_merge)) },
                  onClick = { menu = false; merge() },
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Rounded.SwapVert, null) },
                  text = { Text(stringResource(R.string.media_interleave)) },
                  onClick = {
                    menu = false
                    try { backs.launch(arrayOf("application/pdf")) }
                    catch (_: Exception) { draft.error = R.string.editor_read }
                  },
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Rounded.Compare, null) },
                  text = { Text(stringResource(R.string.compare_files)) },
                  onClick = {
                    menu = false
                    try { compare.launch(arrayOf("application/pdf")) }
                    catch (_: Exception) { draft.error = R.string.editor_read }
                  },
                )
                for ((label, icon) in listOf(
                  R.string.pdf_split to Icons.Rounded.ContentCut,
                  R.string.pdf_extract to Icons.Rounded.FileCopy,
                  R.string.pdf_move to Icons.Rounded.SwapVert,
                )) DropdownMenuItem(
                  text = { Text(stringResource(label)) },
                  leadingIcon = { Icon(icon, null) },
                  enabled = pages.size > 1 || label == R.string.pdf_extract,
                  onClick = { menu = false; draft.dialog = label },
                )
              }
            }
          }
        },
      )
    },
  ) { insets ->
    Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
      when {
        busy -> Column(
          Modifier.widthIn(max = 420.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (draft.total > 0) {
            Text(stringResource(R.string.viewer_page, (draft.progress + 1).coerceAtMost(draft.total), draft.total))
            LinearProgressIndicator({ draft.progress.toFloat() / draft.total.coerceAtLeast(1) }, Modifier.fillMaxWidth())
          } else LoadingBar(Modifier.fillMaxWidth())
          TextButton(onClick = ::close, modifier = Modifier.crystal()) { Text(stringResource(R.string.rename_cancel)) }
        }
        draft.offered -> Unit
        active == null -> LaunchedEffect(draft.error) { if (draft.error == 0) back() }
        else -> DocumentLayout(
          content = {
            when {
              image == null -> CircularProgressIndicator()
              image.isFailure -> Text(stringResource(R.string.viewer_failed))
              else -> Picture(image.getOrThrow(), stringResource(R.string.viewer_page, i + 1, pages.size), remember(active) { Zoom() })
            }
          },
          tools = {
            PageStrip(pages, i, { it.source.file.name + ":" + it.source.index }, { preview(it, 180)?.getOrNull() }, draft::select)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
              IconButton({ draft.edit(book.move(i - 1)) }, Modifier.crystal(), enabled = i > 0) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.home_up, (i + 1).toString()))
              }
              IconButton({ draft.edit(book.replace(active.rotate())) }, Modifier.crystal()) {
                Icon(Icons.Rounded.RotateRight, stringResource(R.string.scan_rotate))
              }
              IconButton(::merge, Modifier.crystal()) {
                Icon(Icons.Rounded.LibraryAdd, stringResource(R.string.pdf_merge))
              }
              IconButton({ draft.edit(book.remove()) }, Modifier.crystal(), enabled = pages.size > 1) {
                Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.scan_remove))
              }
              IconButton({ draft.edit(book.move(i + 1)) }, Modifier.crystal(), enabled = i < pages.lastIndex) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.home_down, (i + 1).toString()))
              }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                { draft.marking = true }, Modifier.weight(1f).heightIn(min = 48.dp).crystal(),
                contentPadding = PaddingValues(8.dp), enabled = image?.isSuccess == true,
              ) {
                Icon(Icons.Rounded.Draw, null, Modifier.size(19.dp))
                Text(stringResource(R.string.markup), Modifier.padding(start = 6.dp))
              }
              ActionButton({ draft.dialog = R.string.editor_copy }, Modifier.weight(1.15f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.editor_copy))
              }
            }
          },
        )
      }
    }
  }

  if (draft.offered && !busy && draft.error == 0) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = back,
    title = { Text(stringResource(R.string.editor_recovery)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(draft.file.name)
        if (draft.damaged) Text(stringResource(R.string.editor_draft_bad))
        else {
          Text(stringResource(R.string.viewer_page, i + 1, pages.size))
          if (draft.replaced) Text(stringResource(R.string.pdf_draft_changed))
        }
      }
    },
    confirmButton = {
      if (draft.damaged) ActionButton(back) { Text(stringResource(R.string.rename_cancel)) }
      else ActionButton({ draft.recover(true) }) { Text(stringResource(R.string.restore)) }
    },
    dismissButton = { TextButton({ draft.recover(false) }) { Text(stringResource(R.string.editor_discard)) } },
  )
  if (leaving) Discard({ leaving = false }) { leaving = false; draft.discard(back) }
  if (draft.backs.isNotEmpty() && !busy) {
    if (draft.comparing) PdfCompare(pages, draft.backs) { draft.interleave(null) }
    else Duplex(pages, draft.backs, draft::interleave)
  }
  if (draft.dialog != 0 && active != null) Options(draft, draft.dialog) { draft.dialog = 0 }
  if (draft.error != 0) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { draft.error = 0 }, text = { Text(stringResource(draft.error)) },
    confirmButton = { TextButton({ draft.error = 0 }) { Text(stringResource(R.string.rename_confirm)) } },
  )
  if (draft.saved.isNotEmpty()) {
    fun done() { if (draft.extracting) draft.clear() else back() }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = ::done,
      title = { Text(stringResource(R.string.pdf_saved, draft.file.parentFile?.name.orEmpty())) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          for (file in draft.saved) TextButton(
            onClick = { draft.clear(); open(file.path, draft.extracting) }, modifier = Modifier.fillMaxWidth().crystal(),
          ) {
            Icon(Icons.Rounded.PictureAsPdf, null)
            Text(file.name, Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            Text(stringResource(R.string.quick_open))
          }
        }
      },
      confirmButton = { ActionButton(::done) { Text(stringResource(R.string.review_done)) } },
    )
  }
}

@Composable
private fun Duplex(fronts: List<Sheet>, backs: List<Sheet>, finish: (Book?) -> Unit) {
  var reverse by rememberSaveable { mutableStateOf(true) }
  var turns by rememberSaveable { mutableIntStateOf(0) }
  var active by rememberSaveable { mutableIntStateOf(0) }
  val mixed = remember(fronts, backs, reverse, turns) {
    val stack = if (reverse) backs.asReversed() else backs
    buildList {
      for (i in 0 until maxOf(fronts.size, backs.size)) {
        fronts.getOrNull(i)?.let { add(it) }
        stack.getOrNull(i)?.let { page ->
          var next = page
          repeat(turns) { next = next.rotate() }
          add(next)
        }
      }
    }
  }
  val current = active.coerceIn(mixed.indices)
  val selected = mixed[current]
  val label = stringResource(R.string.viewer_page, current + 1, mixed.size)
  AlertDialog(onDismissRequest = { finish(null) }, title = { Text(stringResource(R.string.media_interleave)) },
    text = {
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pdf_pages) + " · A × ${fronts.size} + B × ${backs.size}")
        if (fronts.size != backs.size) {
          val first = minOf(fronts.size, backs.size) * 2 + 1
          val range = if (first == mixed.size) first.toString() else "$first…${mixed.size}"
          Text("⚠ " + stringResource(R.string.pdf_pages) + " $range · " +
            if (fronts.size > backs.size) "A / ∅" else "∅ / B", color = MaterialTheme.colorScheme.error)
        }
        if (backs.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ScopeButton(!reverse, { reverse = false }, { Text("B1 → B${backs.size}") })
          ScopeButton(reverse, { reverse = true }, { Text("B${backs.size} → B1") })
        }
        OutlinedButton({ turns = (turns + 1) % 4 }, Modifier.fillMaxWidth()) {
          Icon(Icons.Rounded.RotateRight, null)
          Text(stringResource(R.string.scan_rotate) + " B · ${turns * 90}°")
        }
        PageStrip(mixed, current, { it.source.file.name + ":" + it.source.index },
          { preview(it, 180)?.getOrNull() }) { active = it }
        val source = if (selected.source.file == backs.first().source.file) "B" else "A"
        Text("$label · $source${selected.source.index + 1}")
        val image = preview(selected, 960)
        Box(Modifier.fillMaxWidth().height(192.dp), contentAlignment = Alignment.Center) {
          if (image == null) CircularProgressIndicator()
          else if (image.isFailure) Text(stringResource(R.string.review_failed))
          else Image(image.getOrThrow(), label, Modifier.fillMaxSize())
        }
      }
    }, confirmButton = {
      ActionButton({ finish(Book(mixed, current)) }) { Text(stringResource(R.string.pdf_merge)) }
    }, dismissButton = { TextButton({ finish(null) }) { Text(stringResource(R.string.rename_cancel)) } })
}

private fun ranges(value: String, count: Int): List<Int>? {
  val result = linkedSetOf<Int>()
  for (part in value.replace('،', ',').split(',')) {
    val ends = part.split('-', '–').map { it.trim().toIntOrNull() ?: return null }
    if (ends.size > 2 || ends.first() !in 1..count || ends.last() !in ends.first()..count) return null
    for (number in ends.first()..ends.last()) if (!result.add(number - 1)) return null
  }
  return result.toList().takeIf { it.isNotEmpty() }
}

@Composable
private fun Options(draft: Draft, title: Int, close: () -> Unit) {
  val move = title == R.string.pdf_move
  val split = title == R.string.pdf_split
  val extract = title == R.string.pdf_extract
  val pages = draft.book.pages
  val position = draft.book.index + 1
  val limit = if (split) pages.lastIndex else pages.size
  var input by rememberSaveable { mutableStateOf(minOf(position, limit).toString()) }
  var name by rememberSaveable { mutableStateOf(draft.file.nameWithoutExtension + if (split) "" else " (1)") }
  val selected = remember(input) { if (extract) ranges(input, pages.size) else null }
  val chosen = selected?.map { pages[it] } ?: pages
  val forms = !move && chosen.any { it.forms }
  val supported = forms && !split && !extract && pages.first().count == pages.size &&
    pages.indices.all { pages[it].source.file == pages.first().source.file && pages[it].source.index == it }
  var preserve by rememberSaveable { mutableStateOf(true) }
  val keep = supported && preserve
  val flatten = (forms && !keep) || (!move && chosen.any { it.marks.isNotEmpty() })
  var accepted by rememberSaveable(input, keep) { mutableStateOf(false) }
  val number = input.trim().toIntOrNull() ?: 0
  val valid = when {
    extract -> selected != null
    move -> number in 1..limit && number != position
    split -> number in 1..limit
    else -> true
  }
  val base = name.trim().let { if (it.endsWith(".pdf", true)) it.dropLast(4) else it }
  val filename = base + ".pdf"
  val allowed = move || (FileOperations.isValidName(base) && FileOperations.isValidName(filename) && base.none { it.isISOControl() })
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(title)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!move) Text(stringResource(if (split) R.string.pdf_split_hint else R.string.pdf_original))
        if (split || move || extract) OutlinedTextField(
          input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(if (split) R.string.pdf_after else R.string.pdf_pages)) },
          keyboardOptions = KeyboardOptions(keyboardType = if (extract) KeyboardType.Text else KeyboardType.Number),
          supportingText = { Text(if (extract) stringResource(R.string.pdf_range) else "1–$limit") },
          isError = if (move) number !in 1..limit else !valid,
        )
        if (!move) OutlinedTextField(
          name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
          label = { Text(stringResource(R.string.rename_label)) },
          suffix = { if (!name.endsWith(".pdf", true)) Text(".pdf") },
          isError = !allowed, supportingText = { if (!allowed) Text(stringResource(R.string.rename_error_invalid)) },
        )
        if (supported) {
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(preserve, role = Role.Checkbox) { preserve = it },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.local.filemanager.ui.theme.AquaCheck(preserve, null)
            Text(stringResource(R.string.pdf_keep_forms))
          }
        }
        if (flatten) {
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(accepted, role = Role.Checkbox) { accepted = it },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.local.filemanager.ui.theme.AquaCheck(accepted, null)
            Text(stringResource(if (forms && !keep) R.string.pdf_flatten else R.string.pdf_flatten_marks))
          }
          if (forms && !keep) Text(stringResource(R.string.pdf_flatten_note), style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    dismissButton = { TextButton(close, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = {
      ActionButton({
        if (move) draft.edit(draft.book.move(number - 1))
        else draft.save(filename, chosen, number.takeIf { split }, extract, keep)
        close()
      }, enabled = valid && allowed && (!flatten || accepted)) {
        Text(stringResource(if (move) R.string.rename_confirm else R.string.editor_save))
      }
    },
  )
}
