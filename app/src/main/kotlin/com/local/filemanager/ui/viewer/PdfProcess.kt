package com.local.filemanager.ui.viewer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaRadio as RadioButton
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.PdfCopy
import com.local.filemanager.data.OcrCounts
import com.local.filemanager.ui.browser.Choice
import com.local.filemanager.data.PdfQuality
import com.local.filemanager.data.formatSize
import com.local.filemanager.data.preparePdf
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

@Composable
private fun Presets(chosen: PdfQuality, choose: (PdfQuality) -> Unit) {
  Column(Modifier.selectableGroup()) {
    for (quality in PdfQuality.entries) {
      val label = when (quality) {
        PdfQuality.Detail -> R.string.pdf_detail
        PdfQuality.Balanced -> R.string.pdf_balanced
        PdfQuality.Small -> R.string.pdf_small
      }
      Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
          .selectable(quality == chosen, role = Role.RadioButton) { choose(quality) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        RadioButton(quality == chosen, null)
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(quality.edge.toString() + " px", style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}

@Composable
internal fun PdfProcess(file: File, searchable: Boolean, close: () -> Unit, open: (File) -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  var quality by remember { mutableStateOf(PdfQuality.Balanced) }
  val pack = if (searchable) currentOcr() else null
  var mixed by remember(file) { mutableStateOf(false) }
  var request by remember(pack?.code, mixed) { mutableStateOf<File?>(null) }
  var report by remember(request) { mutableStateOf<OcrCounts?>(null) }
  var copy by remember(request) { mutableStateOf<PdfCopy?>(null) }
  var progress by remember(request) { mutableStateOf(0 to 0) }
  var error by remember(request) { mutableIntStateOf(0) }
  var saving by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  var name by remember { mutableStateOf(file.nameWithoutExtension + " (1)") }

  LaunchedEffect(request) {
    val draft = request ?: return@LaunchedEffect
    try {
      val language = if (searchable) checkNotNull(pack).code else null
      val output = preparePdf(context, file, draft, quality, language, mixed) { index, count -> progress = index to count }
      val stats = output.report
      report = stats
      if (stats != null && stats.added == 0) {
        if (stats.empty == 0 && stats.overlap == 0) error = R.string.pdf_already
      } else if (!searchable && output.bytes >= output.original) error = R.string.pdf_smaller
      else {
        copy = output
        awaitCancellation()
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: com.local.filemanager.data.SignedPdf) {
      error = R.string.pdf_signed
    } catch (_: UnsupportedOperationException) {
      error = R.string.pdf_unsupported
    } catch (_: Exception) {
      error = if (searchable) R.string.storage_failed else R.string.compress_failed
    } finally {
      draft.delete()
    }
  }

  val done = saved
  val output = copy
  val working = request != null && output == null && report == null && error == 0
  val base = name.trim().let { if (it.endsWith(".pdf", true)) it.dropLast(4) else it }
  val filename = base + ".pdf"
  val allowed = FileOperations.isValidName(base) && FileOperations.isValidName(filename) && base.none { it.isISOControl() }
  val colors = MaterialTheme.colorScheme
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(if (done != null) stringResource(R.string.pdf_saved, done.parentFile?.name.orEmpty())
      else stringResource(if (searchable) R.string.pdf_searchable else R.string.pdf_compress)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(done?.name ?: file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2,
          overflow = TextOverflow.MiddleEllipsis)
        if (working || saving) {
          val (page, count) = progress
          if (!saving && count > 0) {
            Text(stringResource(R.string.viewer_page, page + 1, count))
            LinearProgressIndicator({ page.toFloat() / count }, Modifier.fillMaxWidth())
          } else LoadingBar(Modifier.fillMaxWidth())
        } else {
          if (done == null && searchable) {
            if (!mixed) Text(stringResource(R.string.pdf_recognize))
            Choice(R.string.ocr_mixed, mixed) { mixed = it }
            OcrButton(pack)
          } else if (done == null) {
            Text(stringResource(R.string.pdf_reduce))
            Presets(quality) {
              if (it != quality) {
                quality = it
                request = null
              }
            }
          }
          report?.let { stats ->
            Text(stringResource(R.string.pdf_recognized, stats.added, stats.total))
            val skipped = stats.total - stats.added
            if (skipped > 0) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(stringResource(R.string.paste_skipped, skipped), style = MaterialTheme.typography.titleSmall)
              fun label(count: Int) = " · " + count
              if (stats.existing > 0) Text(stringResource(R.string.ocr_existing) + label(stats.existing))
              if (stats.overlap > 0) Text(stringResource(R.string.ocr_overlap) + label(stats.overlap))
              if (stats.empty > 0) Text(stringResource(R.string.ocr_none) + label(stats.empty))
            }
          }
          if (output != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(formatSize(output.original), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
              Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
              Text(formatSize(output.bytes), style = MaterialTheme.typography.titleLarge)
            }
            if (done == null) {
              OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.batch_name)) },
                suffix = { if (!name.endsWith(".pdf", true)) Text(".pdf") },
                isError = !allowed, supportingText = { if (!allowed) Text(stringResource(R.string.rename_error_invalid)) },
              )
              Text(stringResource(R.string.pdf_original), style = MaterialTheme.typography.bodySmall)
            }
          }
          if (error != 0) Text(stringResource(error), color = colors.error)
        }
      }
    },
    confirmButton = {
      when {
        done != null -> ActionButton({ close(); open(done) }) { Text(stringResource(R.string.quick_open)) }
        working || saving -> Unit
        output == null -> ActionButton(
          { request = File(context.cacheDir, "copy-" + UUID.randomUUID() + ".pdf") },
          enabled = !searchable || pack != null,
        ) {
          Text(stringResource(R.string.pdf_prepare))
        }
        else -> ActionButton({
          saving = true
          error = 0
          scope.launch {
            try {
              saved = output.save(context, filename)
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              error = R.string.editor_failed
            } finally {
              saving = false
            }
          }
        }, enabled = allowed) { Text(stringResource(R.string.editor_copy)) }
      }
    },
    dismissButton = {
      TextButton(close, modifier = Modifier.crystal()) {
        Text(stringResource(if (done != null) R.string.review_done else R.string.delete_cancel))
      }
    },
  )
}
