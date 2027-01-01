package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import android.os.Environment
import android.system.Os
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.google.re2j.Pattern
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONObject

@Composable
internal fun Address(start: String, open: (String) -> Unit, close: () -> Unit) {
  val root = remember { Environment.getExternalStorageDirectory() }
  var path by remember { mutableStateOf(start.trimEnd('/') + "/") }
  var completions by remember { mutableStateOf(emptyList<File>()) }
  val reveal = LocalReveal.current
  val raw = path.removePrefix("file://")
  val target = File(when {
    raw == "~" || raw == "/sdcard" -> root.path
    raw.startsWith("~/") -> root.resolve(raw.drop(2)).path
    raw.startsWith("/sdcard/") -> root.resolve(raw.drop(8)).path
    raw.startsWith("/") -> raw
    else -> File(start, raw).path
  })
  fun allowed(file: File) = file.startsWith(root) && !Trash.reserved(file.path) && !FileOperations.staging(file.path)
  LaunchedEffect(path) {
    completions = emptyList()
    delay(100)
    completions = withContext(Dispatchers.IO) {
      runCatching {
        val base = if (raw.endsWith('/')) target else target.parentFile ?: return@runCatching emptyList<File>()
        val stem = if (raw.endsWith('/')) "" else target.name
        if (!allowed(base.canonicalFile)) return@runCatching emptyList()
        base.listFiles().orEmpty().asSequence().filter { it.name.startsWith(stem, true) &&
          (!it.isHidden || stem.startsWith('.')) && allowed(it) }.take(40).filter { it.isDirectory }
          .sortedBy { it.name.lowercase() }.take(12).toList()
      }.getOrDefault(emptyList())
    }
  }
  Workshop(R.string.go_path, close) { work ->
    ShortField(R.string.properties_path, path) { path = it }
    Run(R.string.quick_open, path.isNotBlank()) {
      work.run({
        val file = target.canonicalFile
        check(allowed(file) && file.canRead())
        file.path to file.isDirectory
      }) { (location, folder) ->
        close()
        if (folder) open(location) else reveal?.invoke(location) ?: open(File(location).parent ?: start)
      }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 288.dp)) {
      items(completions) { file ->
        Text(file.name + "/", Modifier.fillMaxWidth().clickable { path = file.path + "/" }.padding(14.dp))
      }
    }
  }
}
