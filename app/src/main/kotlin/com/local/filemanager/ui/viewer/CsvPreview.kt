package com.local.filemanager.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import java.nio.charset.Charset
import kotlinx.coroutines.delay

@Composable
internal fun CsvPreview(book: Publication, current: Delimited, close: () -> Unit, apply: (Delimited) -> Unit) {
  val encodings = remember {
    listOf("UTF-8", "UTF-16LE", "UTF-16BE", "windows-1252", "windows-1250", "windows-1251", "ISO-8859-1", "Shift_JIS", "GB18030")
      .filter { Charset.isSupported(it) }
  }
  var selected by rememberSaveable { mutableStateOf(current) }
  var start by rememberSaveable { mutableStateOf(current.first.toString()) }
  val row = start.toIntOrNull()?.takeIf { it in 1..40000 }
  val options = selected.copy(first = row ?: 1)
  val input = options.copy(header = false)
  var sample by remember(input) { mutableStateOf<List<List<String>>?>(null) }
  var failure by remember(input) { mutableIntStateOf(0) }
  LaunchedEffect(input) {
    delay(180)
    try {
      sample = book.read(0, input, preview = true).rows.orEmpty()
    } catch (e: Exception) {
      failure = documentFailure(e)
    }
  }

  Workshop(R.string.documents_csv, close) {
    val auto = stringResource(R.string.documents_auto)
    Detail(stringResource(R.string.documents_charset))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (name in listOf("") + encodings) {
        FilterChip(selected.encoding == name, { selected = selected.copy(encoding = name) }, { Text(name.ifBlank { auto }) })
      }
    }
    Detail(stringResource(R.string.documents_separator))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (separator in listOf(null, ',', ';', '\t', '|')) {
        val label = when (separator) {
          null -> auto
          '\t' -> stringResource(R.string.documents_tab)
          else -> separator.toString()
        }
        FilterChip(selected.separator == separator, { selected = selected.copy(separator = separator) }, { Text(label) })
      }
    }
    EntryField(start, { start = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
      label = { Text(stringResource(R.string.documents_first)) }, singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = row == null)
    Choice(R.string.documents_quotes, selected.quotes) { selected = selected.copy(quotes = it) }
    Choice(R.string.document_header, selected.header) { selected = selected.copy(header = it) }
    Detail(stringResource(R.string.sync_preview))
    val rows = sample
    when {
      failure != 0 -> Detail(stringResource(failure))
      rows == null -> LoadingBar(Modifier.fillMaxWidth())
      rows.isEmpty() -> Detail(stringResource(R.string.quick_empty))
      else -> Column(Modifier.horizontalScroll(rememberScrollState())) {
        val count = minOf(rows.maxOf { it.size }, 24)
        val colors = MaterialTheme.colorScheme
        for ((i, fields) in rows.withIndex()) {
          val background = when {
            i == 0 && selected.header -> colors.primaryContainer
            i % 2 == 0 -> colors.surfaceContainer
            else -> colors.surface
          }
          Row(Modifier.background(background)) {
            for (column in 0 until count) {
              Text(fields.getOrNull(column).orEmpty().take(128), Modifier.width(128.dp).padding(6.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }
    }
    Run(R.string.review_done, row != null && !rows.isNullOrEmpty()) { apply(options) }
  }
}
