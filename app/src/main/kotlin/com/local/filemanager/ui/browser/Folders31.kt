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

@Composable
internal fun Templates(path: String, close: () -> Unit) {
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("folder_templates", Context.MODE_PRIVATE) }
  val reveal = LocalReveal.current
  var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
  var name by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  var target by remember { mutableStateOf("") }
  val valid = remember(body) { runCatching { templatePaths(body) }.isSuccess }
  Workshop(R.string.templates, close) { work ->
    Detail(stringResource(R.string.template_paths))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      names.forEach { id ->
        ScopeButton(name == id, { name = id; body = prefs.getString(id, "").orEmpty() }, { Text(id) })
      }
    }
    ShortField(R.string.template_name, name) { name = it.take(80) }
    EntryField(body, { body = it.take(16000) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
      isError = body.isNotBlank() && !valid, label = { Text(stringResource(R.string.template_tree)) })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      BorderButton({
        prefs.edit().putString(name, body).apply()
        names = prefs.all.keys.sorted()
      }, Modifier.weight(1f), enabled = valid && name.isNotBlank() && name == name.trim()) { Text(stringResource(R.string.template_save)) }
      if (name in names) BorderButton({
        prefs.edit().remove(name).apply()
        names = prefs.all.keys.sorted()
      }) { Text(stringResource(R.string.action_delete)) }
    }
    ShortField(R.string.template_title, target) { target = it.take(255) }
    Detail(File(path, target).path)
    Run(R.string.create, valid && FileOperations.isValidName(target)) {
      work.run({ makeTemplate(context, File(path), target, body) }) { close(); reveal?.invoke(it.path) }
    }
  }
}
