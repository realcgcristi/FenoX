package com.local.filemanager.ui.browser

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.data.FileSharing
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.PreferenceSwitch
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject

private data class Handler(val app: ComponentName, val name: String, val type: String) {
  fun save() = JSONObject().put("component", app.flattenToString()).put("label", name).put("type", type).toString()
}

private fun readHandler(value: String?) = runCatching {
  val row = JSONObject(checkNotNull(value))
  Handler(checkNotNull(ComponentName.unflattenFromString(row.getString("component"))), row.getString("label"), row.getString("type"))
}.getOrNull()

private fun Context.handlers() = getSharedPreferences("file_handlers", Context.MODE_PRIVATE)

private fun Context.intent(file: File, type: String): Intent {
  val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
  return Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, type)
    clipData = ClipData.newUri(contentResolver, file.name, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
}

private fun Context.open(handler: Handler, file: File) = runCatching {
  require(file.isFile && file.canonicalFile == file && handler.app.packageName != packageName)
  val intent = intent(file, handler.type).setPackage(handler.app.packageName)
  @Suppress("DEPRECATION")
  val choices = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
  check(choices.any { it.activityInfo.exported && it.activityInfo.name == handler.app.className })
  startActivity(intent.setComponent(handler.app))
}.isSuccess

internal fun Context.preferred(path: String): Boolean {
  val file = File(path)
  val handler = readHandler(handlers().getString(file.extension.lowercase(), null)) ?: return false
  return open(handler, file)
}

@Composable
internal fun Handlers(file: File?, close: () -> Unit) {
  val context = LocalContext.current
  val store = remember { context.handlers() }
  val extension = file?.extension?.lowercase().orEmpty()
  var saved by remember { mutableStateOf(store.all.mapNotNull { (key, json) ->
    readHandler(json as? String)?.let { key to it }
  }.toMap()) }
  var type by remember { mutableStateOf(saved[extension]?.type ?: file?.let(FileSharing::mimeTypeFor).orEmpty()) }
  var always by remember { mutableStateOf(false) }
  val matches by produceState<List<Handler>?>(null, type) {
    value = null
    if (file == null) return@produceState
    val mime = type.trim().lowercase()
    if (!mime.matches(Regex("[a-z0-9!#$&^_.+*-]+/[a-z0-9!#$&^_.+*-]+"))) {
      value = emptyList()
      return@produceState
    }
    delay(180)
    value = withContext(Dispatchers.IO) {
      val pm = context.packageManager
      runCatching {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(context.intent(file, mime), PackageManager.MATCH_DEFAULT_ONLY)
          .filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
          .map { Handler(ComponentName(it.activityInfo.packageName, it.activityInfo.name),
            it.loadLabel(pm).toString().lineSequence().first().take(80), mime) }.distinctBy { it.app }
      }.getOrDefault(emptyList())
    }
  }
  BrowserSheet(stringResource(R.string.file_handlers), close) {
    Detail(stringResource(R.string.handler_help))
    for ((ext, handler) in saved) if (file == null || ext == extension) {
      Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(".$ext → " + handler.name + "\n" + handler.app.packageName, Modifier.weight(1f))
        IconButton({ store.edit().remove(ext).apply(); saved = saved - ext }) {
          Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear))
        }
      }
    }
    if (file != null) {
      Detail(file.name)
      EntryField(type, { type = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.handler_type)) })
      if (extension.isNotBlank()) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.handler_always, extension), Modifier.weight(1f))
        PreferenceSwitch(always, { always = it })
      }
      val options = matches
      if (options == null) Detail(stringResource(R.string.loading))
      else if (options.isEmpty()) Detail(stringResource(R.string.open_with_failed))
      else LazyColumn(Modifier.heightIn(max = 330.dp)) {
        items(options, key = { it.app.flattenToString() }) { handler ->
          SheetAction({
            Column {
              Text(handler.name)
              Text(handler.app.packageName, style = MaterialTheme.typography.bodySmall)
            }
          }, { Icon(Icons.Rounded.Apps, null) }) {
            if (context.open(handler, file)) {
              if (always) store.edit().putString(extension, handler.save()).apply()
              close()
            } else Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show()
          }
        }
      }
    }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
