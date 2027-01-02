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
import android.content.ClipData
import android.content.ClipboardManager
import android.util.AtomicFile
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.core.content.edit
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.sync.*
import org.json.JSONArray
import org.json.JSONObject

private data class Clip(val files: List<String>, val text: Boolean, val time: Long, val pinned: Boolean)

private object Copies {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
  private val lock = Mutex()

  suspend fun change(app: Context, update: (List<Clip>) -> List<Clip> = { it }): List<Clip> = lock.withLock {
    val now = System.currentTimeMillis()
    val disk = AtomicFile(File(app.noBackupFilesDir, "copies"))
    val old = try { JSONArray(disk.readFully().toString(Charsets.UTF_8)) }
      catch (_: java.io.FileNotFoundException) { JSONArray() }
    val rows = buildList {
      for (i in 0 until old.length()) {
        val row = old.getJSONObject(i)
        val time = row.getLong("time")
        val pin = row.getBoolean("pin")
        if (pin || now - time in 0L until 86400000L) {
          val paths = row.getJSONArray("files")
          add(Clip(List(paths.length()) { paths.getString(it) }, row.getBoolean("text"), time, pin))
        }
      }
    }
    val next = update(rows).sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time }).take(40)
    if (next != rows || rows.size != old.length()) {
      if (next.isEmpty()) disk.delete() else {
        val json = JSONArray()
        for (row in next) json.put(JSONObject().put("time", row.time).put("pin", row.pinned)
          .put("text", row.text).put("files", JSONArray(row.files)))
        val out = disk.startWrite()
        try {
          out.write(json.toString().toByteArray())
          disk.finishWrite(out)
        } catch (e: Exception) { disk.failWrite(out); throw e }
      }
    }
    next
  }

  fun add(context: Context, paths: List<String>, text: Boolean) {
    val app = context.applicationContext
    if (!SettingsStore.get(app).recording || paths.size !in 1..512) return
    if (paths.sumOf { it.length } > 16000 || paths.any { !it.startsWith('/') || it.contains("/.") || SettingsStore.get(app).omitted(it) }) return
    val time = System.currentTimeMillis()
    scope.launch {
      if (app.getSharedPreferences("copy_history", 0).getBoolean("enabled", true) && SettingsStore.get(app).recording)
        runCatching {
          change(app) { all ->
            val same = all.find { it.text == text && it.files == paths }
            listOf(Clip(paths, text, time, same?.pinned == true)) + (all - listOfNotNull(same).toSet())
          }
        }
    }
  }
}

internal fun rememberCopy(context: Context, files: List<String>, text: Boolean = false) =
  Copies.add(context, files, text)

@Composable
internal fun ClipHistory(close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val prefs = remember { app.getSharedPreferences("copy_history", 0) }
  val settings = SettingsStore.get(app)
  val omissions by settings.omissions.collectAsState()
  var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", true)) }
  var clips by remember { mutableStateOf(emptyList<Clip>()) }
  val date = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
  var loaded by remember { mutableStateOf(false) }
  Workshop(R.string.clips_title, close) { work ->
    fun change(edit: (List<Clip>) -> List<Clip>) {
      work.run({ Copies.change(app, edit) }) { clips = it }
    }
    if (!SettingsStore.get(app).recording) {
      Detail(stringResource(R.string.find_paused))
      return@Workshop
    }
    LaunchedEffect(loaded) {
      if (!loaded) { loaded = true; change { it } }
    }
    Choice(R.string.clips_enable, enabled) {
      enabled = it
      prefs.edit { putBoolean("enabled", enabled) }
    }
    Text(stringResource(R.string.clips_info), style = MaterialTheme.typography.bodyMedium)
    val visible = remember(clips, omissions) { clips.filter { it.files.isNotEmpty() && it.files.none(settings::omitted) } }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 374.dp)) {
      items(visible) { clip ->
        val files = clip.files
        val label = File(files.first()).name
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f).clickable {
            if (files.any(settings::omitted) || !settings.recording) return@clickable
            if (clip.text) {
              app.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                ClipData.newPlainText(app.getString(R.string.properties_path), files.first()))
              close()
            } else work.run({
              check(!TransferService.queue.value.any { it.clipboard === FileClipboard.state.value })
              check(files.all { File(it).exists() && File(it).canonicalPath == it && !FileOperations.staging(it) })
            }) { FileClipboard.copy(files); close() }
          }.padding(vertical = 10.dp)) {
            Text(if (clip.text) files.first() else label, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
              style = MaterialTheme.typography.titleSmall)
            val kind = if (clip.text) stringResource(R.string.copy_path)
              else pluralStringResource(R.plurals.items_count, files.size, files.size)
            Text(kind + " · " + date.format(Date(clip.time)), style = MaterialTheme.typography.bodySmall)
            if (!clip.text) Text(File(files.first()).parent.orEmpty(), style = MaterialTheme.typography.bodySmall,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }
          ToolButton(onClick = { change { rows -> rows.map { if (it == clip) it.copy(pinned = !it.pinned) else it } } }) {
            Icon(Icons.Rounded.PushPin, stringResource(if (clip.pinned) R.string.home_unpin else R.string.home_pin, label),
              tint = if (clip.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
          }
          ToolButton(onClick = { change { it - clip } }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.recent_remove) + " " + label)
          }
        }
      }
    }
    if (clips.isNotEmpty()) BorderButton({ change { emptyList() } }, Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.clear_history))
    }
  }
}
