package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

import androidx.compose.foundation.selection.toggleable

internal class Operation(private val scope: CoroutineScope) {
  private var job by mutableStateOf<Job?>(null)
  var failed by mutableStateOf(false)
  var status by mutableStateOf("")
  val busy get() = job != null
  fun cancel() { job?.cancel() }

  fun <T> run(block: suspend () -> T, done: (T) -> Unit) {
    if (busy) return
    failed = false
    status = ""
    val next = scope.launch(start = CoroutineStart.LAZY) {
      try {
        done(withContext(Dispatchers.IO) { block() })
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { status = ""; job = null }
    }
    job = next
    next.start()
  }
}

@Composable
internal fun Workshop(title: Int, close: () -> Unit, content: @Composable ColumnScope.(Operation) -> Unit) {
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  BrowserSheet(stringResource(title), { if (work.busy) work.cancel() else close() }) {
    if (work.busy) {
      LoadingBar(Modifier.fillMaxWidth())
      if (work.status.isNotBlank()) Detail(work.status)
      BorderButton(work::cancel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
    } else {
      if (work.failed) Text(stringResource(R.string.action_problem), color = MaterialTheme.colorScheme.error)
      content(work)
    }
  }
}

@Composable
internal fun ShortField(label: Int, text: String, edit: (String) -> Unit) {
  EntryField(text, edit, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(label)) })
}

@Composable
internal fun SheetDone(close: () -> Unit, cancel: Boolean = false) {
  if (cancel || !sheetClose) PearlButton(close, Modifier.fillMaxWidth()) {
    Text(stringResource(if (cancel) R.string.rename_cancel else R.string.review_done))
  }
}

@Composable
internal fun Run(label: Int, enabled: Boolean = true, action: () -> Unit) {
  ActionButton(action, Modifier.fillMaxWidth(), enabled = enabled) { Text(stringResource(label)) }
}

@Composable
internal fun Choice(label: Int, selected: Boolean, set: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
    .toggleable(value = selected, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = set)
    .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    androidx.compose.material3.Checkbox(selected, null)
    Text(stringResource(label), Modifier.padding(start = 10.dp).weight(1f))
  }
}

@Composable
internal fun ReviewRows(lines: List<String>, onClick: ((Int) -> Unit)? = null) {
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
    items(lines.size) { i ->
      Text(lines[i], Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(i) } else Modifier)
        .padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
  }
}
