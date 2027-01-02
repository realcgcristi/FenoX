package com.local.filemanager.ui.viewer

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.SignedPdf
import com.local.filemanager.data.Recognition
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun PdfForms(file: File, reveal: ((String) -> Unit)?, close: () -> Unit) {
  PdfTools(file, true, 0, reveal, close)
}

@Composable
internal fun PdfRedaction(file: File, reveal: ((String) -> Unit)?, close: () -> Unit, initial: Int = 0) {
  PdfTools(file, false, initial, reveal, close)
}

private fun problem(error: Exception, saving: Boolean): Int = when (error) {
  is CancellationException -> throw error
  is SignedPdf -> R.string.pdf_signed
  is UnsupportedOperationException -> R.string.pdf_unsupported
  is DocumentLimit -> R.string.document_limit
  else -> if (saving) R.string.editor_failed else R.string.viewer_failed
}

@Composable
private fun PdfTools(file: File, forms: Boolean, initial: Int, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var origin by remember(file) { mutableStateOf<PdfOrigin?>(null) }
  var error by remember(file) { mutableIntStateOf(0) }
  val changes = remember(file) { mutableStateMapOf<String, List<String>>() }
  val masks = remember(file) { mutableStateListOf<Concealed>() }
  var finding by remember(file) { mutableStateOf(false) }
  var saved by remember(file) { mutableStateOf<File?>(null) }
  var sharing by remember(file) { mutableStateOf(false) }
  var job by remember(file) { mutableStateOf<Job?>(null) }
  var progress by remember(file) { mutableIntStateOf(0) }
  var discard by remember { mutableStateOf(false) }
  val modified = saved == null && (changes.isNotEmpty() || masks.isNotEmpty())
  fun dismiss() {
    when {
      job != null -> job?.cancel()
      finding -> finding = false
      modified -> discard = true
      else -> close()
    }
  }
  LaunchedEffect(file) {
    try {
      origin = PdfOrigin.open(context, file, forms)
    } catch (e: Exception) {
      error = problem(e, false)
    }
  }
  val exported = saved
  if (sharing && exported != null) {
    val entry = remember(exported) { com.local.filemanager.data.FileEntry(exported.name, exported.path, false,
      exported.length(), exported.lastModified()) }
    ReviewCopies(listOf(entry), close = { sharing = false })
    return
  }
  DocumentDialog(::dismiss) {
    val source = origin
    val output = saved
    Column(Modifier.fillMaxSize().imePadding()) {
      DocumentHeader(stringResource(if (forms) R.string.pdf_forms else R.string.pdf_redaction), ::dismiss) {
        if (!forms && source != null && job == null && output == null) {
          ToolButton({ finding = !finding }) {
            if (finding) Icon(Icons.Rounded.Done, stringResource(R.string.review_done))
            else Icon(Icons.Rounded.Search, stringResource(R.string.reader_find))
          }
        }
        if (modified && job == null) {
          if (!forms) ToolButton({ masks.removeAt(masks.lastIndex) }) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
          }
          ToolButton({ changes.clear(); masks.clear() }) {
            Icon(Icons.Rounded.ClearAll, stringResource(R.string.archive_clear))
          }
        }
      }
      Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        when {
          output != null -> Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.pdf_saved, output.parentFile?.name.orEmpty()), style = MaterialTheme.typography.titleLarge)
            Text(output.name, style = MaterialTheme.typography.bodyLarge)
            ActionButton({ sharing = true }) { Text(stringResource(R.string.review_outputs)) }
            if (reveal != null) ActionButton({ close(); reveal(output.path) }) { Text(stringResource(R.string.open_location)) }
            PearlButton(close) { Text(stringResource(R.string.review_done)) }
          }
          source == null && error != 0 -> Text(stringResource(error), Modifier.padding(22.dp))
          source == null -> Spinner()
          job != null -> Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (forms) LoadingBar(Modifier.fillMaxWidth())
            else {
              Text(stringResource(R.string.viewer_page, progress + 1, source.count))
              LoadingBar(Modifier.fillMaxWidth()) { progress.toFloat() / source.count }
            }
            PearlButton({ job?.cancel() }) { Text(stringResource(R.string.rename_cancel)) }
          }
          forms && source.inputs.isEmpty() -> Text(stringResource(R.string.pdf_no_forms), Modifier.padding(22.dp))
          forms -> LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxHeight().fillMaxWidth(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            items(source.inputs, key = { it.id }) { input ->
              Field(input, changes[input.id] ?: input.values) { values ->
                if (values == input.values) changes.remove(input.id) else changes[input.id] = values
              }
            }
          }
          else -> Blackout(source, initial, masks, finding)
        }
      }
      if (!finding && output == null && source != null && job == null && (!forms || source.inputs.isNotEmpty())) {
        if (error != 0) Text(stringResource(error), Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
          Text(stringResource(R.string.pdf_original), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
          ActionButton({
            val updates = changes.toMap()
            val marks = masks.toList()
            error = 0
            progress = 0
            job = scope.launch {
              try {
                saved = source.save(context, updates, marks) { progress = it }
              } catch (e: Exception) {
                error = problem(e, true)
              } finally {
                job = null
              }
            }
          }, enabled = modified) { Text(stringResource(R.string.editor_copy)) }
        }
      }
    }
    if (discard) WindowPrompt(onDismissRequest = { discard = false },
      title = { Text(stringResource(R.string.editor_unsaved)) },
      confirmButton = { ActionButton(close) { Text(stringResource(R.string.editor_discard)) } },
      dismissButton = { PearlButton({ discard = false }) { Text(stringResource(R.string.rename_cancel)) } })
  }
}

@Composable
private fun Field(input: PdfInput, values: List<String>, change: (List<String>) -> Unit) {
  when (input.type) {
    InputKind.Text -> EntryField(values.firstOrNull().orEmpty(), {
      if (it.length <= 64000 && (input.limit <= 0 || it.length <= input.limit)) change(listOf(it))
    }, Modifier.fillMaxWidth(), singleLine = !input.lines, maxLines = if (input.lines) 8 else 1,
      label = { Text(input.label, maxLines = 2, overflow = TextOverflow.Ellipsis) })
    InputKind.Check -> Row(Modifier.fillMaxWidth().clickable(role = Role.Checkbox) {
      change(if (values.isEmpty()) input.options else emptyList())
    }, verticalAlignment = Alignment.CenterVertically) {
      AquaCheck(values.isNotEmpty(), null)
      Text(input.label, Modifier.padding(start = 8.dp))
    }
    else -> {
      var picker by remember { mutableStateOf(false) }
      fun title(value: String) = input.titles.getOrNull(input.options.indexOf(value)) ?: value
      Column(Modifier.fillMaxWidth()) {
        Text(input.label, style = MaterialTheme.typography.labelLarge)
        BorderButton({ picker = true }, Modifier.fillMaxWidth()) {
          Text(values.joinToString { title(it) }.ifBlank { input.label }, Modifier.weight(1f), maxLines = 3,
            overflow = TextOverflow.Ellipsis)
          Icon(Icons.Rounded.ArrowDropDown, null)
        }
      }
      if (picker) WindowPrompt(onDismissRequest = { picker = false }, title = { Text(input.label) },
        text = {
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp)) {
            items(input.options.size) { i ->
              val value = input.options[i]
              val active = value in values
              val multiple = input.type == InputKind.Multiple
              Row(Modifier.fillMaxWidth().clickable {
                if (multiple) change(if (active) values - value else values + value)
                else { change(listOf(value)); picker = false }
              }.heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically) {
                if (multiple) AquaCheck(active, null) else AquaRadio(active, null)
                Text(input.titles.getOrNull(i) ?: value, Modifier.weight(1f).padding(start = 8.dp))
              }
            }
          }
        }, confirmButton = { PearlButton({ picker = false }) { Text(stringResource(R.string.review_done)) } })
    }
  }
}

private fun PdfMatch.mask(): Concealed? {
  if (boxes.isEmpty()) return null
  val lines = mutableListOf<Rect>()
  for (glyph in boxes) {
    val box = glyph.inflate(.0025f).intersect(Rect(0f, 0f, 1f, 1f))
    val last = lines.lastOrNull()
    if (last == null || !last.overlaps(box)) lines.add(box)
    else lines[lines.lastIndex] = Rect(minOf(last.left, box.left), minOf(last.top, box.top),
      maxOf(last.right, box.right), maxOf(last.bottom, box.bottom))
  }
  return Concealed(page, lines.first(), lines.drop(1))
}

@Composable
private fun Blackout(source: PdfOrigin, initial: Int, masks: MutableList<Concealed>, finding: Boolean) {
  val context = LocalContext.current.applicationContext
  val keyboard = LocalFocusManager.current
  var query by remember(finding) { mutableStateOf("") }
  val needle = remember(query) { query.trim().replace(Regex("\\s+"), " ") }
  val pack = if (finding) currentOcr() else null
  var rotation by remember { mutableIntStateOf(0) }
  var scanning by remember(needle, pack, rotation) { mutableStateOf(false) }
  val mode = if (scanning) pack?.code else null
  var result by remember(needle, mode) { mutableStateOf<List<PdfMatch>?>(null) }
  var unread by remember(needle, mode) { mutableStateOf<List<Int>>(emptyList()) }
  var progress by remember(needle, mode) { mutableIntStateOf(0) }
  var issue by remember(needle, mode) { mutableIntStateOf(0) }
  var index by remember(needle, mode) { mutableIntStateOf(0) }
  val hits = result.orEmpty()
  val current = hits.getOrNull(index)
  val mark = remember(current) { current?.mask() }
  var page by remember(source) { mutableIntStateOf(initial.coerceIn(0, source.count - 1)) }
  var image by remember(source, page) { mutableStateOf<ImageBitmap?>(null) }
  var error by remember(source, page) { mutableIntStateOf(0) }
  var box by remember(source, page) { mutableStateOf<Rect?>(null) }
  LaunchedEffect(needle, mode) {
    if (needle.isBlank()) return@LaunchedEffect
    try {
      if (mode == null) {
        delay(280)
        val (found, readable) = source.locate(context, needle) { progress = it }
        if (!readable) issue = R.string.ocr_none
        result = found
      } else {
        val (found, missing) = source.scanned(Recognition(context, mode), needle, rotation) { progress = it }
        result = found
        unread = missing
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { issue = R.string.viewer_failed }
  }
  LaunchedEffect(current) { current?.let { page = it.page } }
  LaunchedEffect(source, page) {
    try {
      image = source.preview(page).asImageBitmap()
    } catch (e: Exception) {
      error = problem(e, false)
    }
  }
  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    if (finding) {
      EntryField(query, { query = it.take(256) }, Modifier.fillMaxWidth().padding(horizontal = 10.dp), singleLine = true,
        label = { Text(stringResource(R.string.reader_find)) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }))
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OcrButton(pack, Modifier.weight(1f))
        PearlButton({ rotation = (rotation + 90) % 360 }) {
          Icon(Icons.Rounded.RotateRight, null)
          Text("$rotation°")
        }
        ScopeButton(scanning, { keyboard.clearFocus(); scanning = !scanning }, {
          Text(stringResource(R.string.scan_find))
        }, enabled = pack != null && needle.isNotEmpty())
      }
      Text(stringResource(if (scanning) R.string.scan_check else R.string.media_masks),
        Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
      if (hits.size == pdfLimit) Text(stringResource(R.string.scan_limit), color = MaterialTheme.colorScheme.error)
      if (unread.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.scan_issues), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
        unread.forEach { index -> PearlButton({ page = index }) { Text("#" + (index + 1)) } }
      }
      when {
        issue != 0 -> Text(stringResource(issue))
        needle.isBlank() -> Unit
        result == null -> LoadingBar(Modifier.fillMaxWidth()) { progress.toFloat() / source.count }
        current == null -> Text(stringResource(R.string.no_search_results, needle), maxLines = 1, overflow = TextOverflow.Ellipsis)
        else -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          fun move(step: Int) {
            keyboard.clearFocus()
            index = (index + step + hits.size) % hits.size
          }
          ToolButton({ move(-1) }, enabled = hits.size > 1) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.editor_previous))
          }
          Text("${index + 1} / ${hits.size}" + if (hits.size == pdfLimit) "+" else "")
          ToolButton({ move(1) }, enabled = hits.size > 1) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.editor_next))
          }
          val active = mark != null && mark in masks
          val ready = mark != null && image != null && current.page == page
          Row(Modifier.weight(1f).heightIn(min = 48.dp).toggleable(active, enabled = ready, role = Role.Checkbox) {
            if (mark != null) {
              if (it) masks.add(mark) else masks.remove(mark)
            }
          }, verticalAlignment = Alignment.CenterVertically) {
            AquaCheck(active, null, enabled = ready)
            Column(Modifier.padding(start = 4.dp)) {
              Text(stringResource(R.string.viewer_page, current.page + 1, source.count) +
                if (current.uncertain) " · " + stringResource(R.string.scan_uncertain) else "",
                color = if (current.uncertain) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelMedium)
              Text(if (mark == null) stringResource(R.string.documents_manual) else current.excerpt,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    } else Text(stringResource(R.string.pdf_redact_hint), Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
      style = MaterialTheme.typography.bodySmall)
    Box(Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surfaceContainerHighest)
      .padding(6.dp), contentAlignment = Alignment.Center) {
      val bitmap = image
      if (error != 0) Text(stringResource(error))
      else if (bitmap == null) Spinner()
      else Box(Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height).pointerInput(bitmap, page) {
        var anchor = Offset.Zero
        fun point(raw: Offset) = Offset((raw.x / size.width).coerceIn(0f, 1f), (raw.y / size.height).coerceIn(0f, 1f))
        detectDragGestures(
          onDragStart = { anchor = point(it); box = null },
          onDragCancel = { box = null },
          onDragEnd = {
            box?.takeIf { it.width > 0f && it.height > 0f }?.let { masks.add(Concealed(page, it)) }
            box = null
          },
        ) { change, _ ->
          change.consume()
          val end = point(change.position)
          box = Rect(minOf(anchor.x, end.x), minOf(anchor.y, end.y), maxOf(anchor.x, end.x), maxOf(anchor.y, end.y))
        }
      }) {
        Image(bitmap, stringResource(R.string.viewer_page, page + 1, source.count), Modifier.fillMaxSize())
        Canvas(Modifier.matchParentSize()) {
          fun mask(area: Rect, color: Color) {
            drawRect(color, Offset(size.width * area.left, size.height * area.top),
              androidx.compose.ui.geometry.Size(size.width * area.width, size.height * area.height))
          }
          if (mark?.page == page) for (area in mark.boxes) mask(area, Color(0x99ffbf00))
          for (hidden in masks) if (hidden.page == page) for (area in hidden.boxes) mask(area, Color.Black)
          box?.let { mask(it, Color.Black.copy(.78f)) }
        }
      }
    }
    if (!finding && source.count > 1) Pages(page, source.count, Modifier.fillMaxWidth(), compact = true) { page = it }
  }
}
