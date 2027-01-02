package com.local.filemanager.ui.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.MenuEntry
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.Spinner
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import kotlinx.coroutines.CancellationException

internal enum class PdfTool { Select, Links, Open, Print, Forms, Redact }
internal class PdfRequest(val page: Int, val tool: PdfTool, val point: Offset? = null)

@Composable
internal fun PdfActions(reader: Reader, close: () -> Unit) {
  fun choose(tool: PdfTool) {
    close()
    reader.request = PdfRequest(reader.page, tool)
  }
  MenuEntry({ Text(stringResource(R.string.pdf_contents)) },
    { close(); reader.picker = Reader.Picker.Contents }, leadingIcon = { Icon(Icons.Rounded.MenuBook, null) })
  MenuEntry({ Text(stringResource(R.string.pdf_select)) },
    { choose(PdfTool.Select) }, leadingIcon = { Icon(Icons.Rounded.TextFields, null) })
  val notes = if (reader.info.canNote(LocalContext.current)) R.string.media_notes else R.string.documents_annotations
  MenuEntry({ Text(stringResource(notes)) },
    { close(); reader.notes = true }, leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) })
  MenuEntry({ Text(stringResource(R.string.pdf_links)) },
    { choose(PdfTool.Links) }, leadingIcon = { Icon(Icons.Rounded.Link, null) })
  if (reader.info.password == null && reader.info.file.startsWith(android.os.Environment.getExternalStorageDirectory())) {
    MenuEntry({ Text(stringResource(R.string.pdf_forms)) },
      { choose(PdfTool.Forms) }, leadingIcon = { Icon(Icons.Rounded.EditNote, null) })
    MenuEntry({ Text(stringResource(R.string.pdf_redaction)) },
      { choose(PdfTool.Redact) }, leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) })
  }
  MenuEntry({ Text(stringResource(R.string.pdf_print)) },
    { choose(PdfTool.Print) }, leadingIcon = { Icon(Icons.Rounded.Print, null) })
}

@Composable
internal fun Chapters(reader: Reader, select: (Int) -> Unit, modifier: Modifier) {
  var rows by remember(reader) { mutableStateOf<List<Chapter>?>(null) }
  var failed by remember(reader) { mutableStateOf(false) }
  LaunchedEffect(reader) {
    try {
      rows = reader.info.contents()
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (_: Exception) {
      failed = true
    }
  }
  val chapters = rows
  when {
    failed -> Text(stringResource(R.string.viewer_failed))
    chapters == null -> Spinner()
    chapters.isEmpty() -> Text(stringResource(R.string.pdf_no_contents))
    else -> LazyColumn(modifier) {
      items(chapters) { item ->
        PearlButton({ select(item.page) }, Modifier.fillMaxWidth().padding(start = (item.depth.coerceAtMost(5) * 9).dp)) {
          Text(item.title, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
          Text((item.page + 1).toString(), Modifier.padding(start = 12.dp))
        }
      }
    }
  }
}

private fun Context.copyText(value: String) {
  getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(R.string.pdf_select), value))
}

@Composable
internal fun BoxScope.PageTools(reader: Reader) {
  val context = LocalContext.current
  val activity = LocalActivity.current
  val request = reader.request
  val selection = reader.selection
  if (reader.notes) PdfNotebook(reader) { reader.notes = false }
  var links by remember(reader) { mutableStateOf<List<PageLink>?>(null) }
  var website by remember(reader) { mutableStateOf<Uri?>(null) }
  fun visit(link: PageLink) {
    links = null
    if (link.page != null) reader.jump(link.page) else website = link.url
  }
  if (request != null && request.tool in listOf(PdfTool.Forms, PdfTool.Redact)) {
    val dismiss = { reader.request = null }
    if (request.tool == PdfTool.Forms) PdfForms(reader.info.file, null, dismiss)
    else PdfRedaction(reader.info.file, null, dismiss, request.page)
    return
  }
  LaunchedEffect(request) {
    if (request == null) return@LaunchedEffect
    reader.selection = null
    try {
      when (request.tool) {
        PdfTool.Forms, PdfTool.Redact -> Unit
        PdfTool.Select -> {
          val area = reader.info.select(request.page)
          if (area == null) Toast.makeText(context, R.string.ocr_none, Toast.LENGTH_SHORT).show()
          else {
            request.point?.let { area.word(it) }
            reader.selection = area
          }
        }
        PdfTool.Open -> {
          val point = requireNotNull(request.point)
          reader.info.links(request.page).firstOrNull { it.area.contains(point) }?.let(::visit)
        }
        PdfTool.Links -> links = reader.info.links(request.page)
        PdfTool.Print -> {
          check(reader.info.printable())
          printPdf(checkNotNull(activity), reader.info, reader.count)
        }
      }
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (_: Exception) {
      if (request.tool != PdfTool.Open) Toast.makeText(context,
        if (request.tool == PdfTool.Print) R.string.pdf_print_failed else R.string.viewer_failed, Toast.LENGTH_SHORT).show()
    } finally {
      if (reader.request === request) reader.request = null
    }
  }
  if (request != null && request.tool != PdfTool.Open) Spinner(Modifier.align(Alignment.Center))
  if (selection != null) {
    BackHandler { reader.selection = null }
    Surface(Modifier.align(Alignment.BottomCenter).widthIn(max = 510.dp),
      shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 5.dp) {
      Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton({ reader.selection = null }) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
        Text(selection.selected, Modifier.weight(1f).padding(horizontal = 4.dp),
          style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        ToolButton(selection::all) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
        if (reader.info.canNote(context)) ToolButton({ reader.notes = true }) {
          Icon(Icons.Rounded.NoteAdd, stringResource(R.string.media_notes))
        }
        ActionButton({
          context.copyText(selection.selected)
          reader.selection = null
        }) { Text(stringResource(R.string.action_copy)) }
      }
    }
  }
  links?.let { targets ->
    WindowPrompt({ links = null }, { PearlButton({ links = null }) { Text(stringResource(R.string.properties_close)) } },
      modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      title = { Text(stringResource(R.string.pdf_links)) }, text = {
        if (targets.isEmpty()) Text(stringResource(R.string.pdf_no_links))
        else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
          items(targets) { target ->
            val label = target.page?.let { stringResource(R.string.viewer_page, it + 1, reader.count) }
              ?: target.url.toString()
            PearlButton({ visit(target) }, Modifier.fillMaxWidth()) {
              Text(label, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
            }
          }
        }
      })
  }
  website?.let { url ->
    WindowPrompt({ website = null }, {
      ActionButton({
        website = null
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)) }
          .onFailure { Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show() }
      }) { Text(stringResource(R.string.quick_open)) }
    }, modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      title = { Text(stringResource(R.string.pdf_open_link)) }, text = {
        SelectionContainer { Text(url.toString(), maxLines = 6, overflow = TextOverflow.Ellipsis) }
      }, dismissButton = {
        PearlButton({ website = null }) { Text(stringResource(R.string.rename_cancel)) }
        PearlButton({ context.copyText(url.toString()); website = null }) { Text(stringResource(R.string.action_copy)) }
      })
  }
}
