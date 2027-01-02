package com.local.filemanager.ui.browser

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.playback.playlist
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import kotlinx.coroutines.*

private data class Need(val path: String, val state: Int, val size: Long = -1)
private class Access(val ready: Int, val bytes: Long, val issues: List<Need>, val limited: Boolean)

private fun readable(file: File): Boolean = file.isFile && file.canRead() && !FileOperations.staging(file.path) &&
  file.length() > 0 && runCatching { file.inputStream().use { it.read() >= 0 } }.getOrDefault(false)

private suspend fun inspectOffline(app: Context, paths: Map<String, String?>, drives: Boolean): Access {
  val config = SettingsStore.get(app)
  val root = FileRepository(app).root
  val job = currentCoroutineContext()
  val issues = ArrayList<Need>()
  val pending = ArrayDeque<File>()
  val known = hashSetOf<String>()
  var ready = 0
  var bytes = 0L
  var limited = false
  fun unavailable(name: String, length: Long = -1) {
    issues.add(Need(name, R.string.not_available, length))
  }
  suspend fun visit(base: File, local: File) {
    pending.add(base)
    while (pending.isNotEmpty()) {
      job.ensureActive()
      if (known.size >= 50000 || issues.size >= 4096) { limited = true; pending.clear(); return }
      val file = pending.removeFirst()
      if (!known.add(file.path) || config.omitted(file.path) || "/." in file.path) continue
      val title = if (local == root) file.path.removePrefix(root.path + "/") else file.relativeTo(local).path
      if (!runCatching { file.ordinary(local) }.getOrDefault(false)) { unavailable(title); continue }
      if (file.isDirectory) {
        val children = file.listFiles()
        if (children == null) unavailable(title)
        else for (item in children) {
          if (file.parentFile == root && file.name == "Android" && item.name in setOf("data", "obb")) continue
          if (!item.isHidden && !FileOperations.staging(item.path)) pending.addLast(item)
        }
        continue
      }
      if (!readable(file)) { unavailable(title); continue }
      if (paths[file.path]?.let { it != version(file) } == true) issues.add(Need(title, R.string.folder_changed))
      ready++
      bytes += file.length()
      if (playlist(file.name)) {
        if (file.length() > 2L * 1024 * 1024) { limited = true; continue }
        try {
          file.bufferedReader().useLines { lines ->
            for (raw in lines) {
              job.ensureActive()
              val item = raw.trim().removePrefix("\ufeff")
              if (item.isEmpty() || item.startsWith('#')) continue
              if (issues.size >= 4096 || pending.size >= 50000) { limited = true; break }
              val uri = Uri.parse(item)
              if (uri.scheme != null && uri.scheme != "file") {
                unavailable(listOfNotNull(title, uri.lastPathSegment?.take(160)).joinToString(" · "))
              } else {
                val path = if (uri.scheme == null) item else uri.path.orEmpty()
                val track = file.parentFile!!.resolve(path).normalize()
                if (track.startsWith(local) && !track.isDirectory) pending.addLast(track) else unavailable(title + " · " + track.name)
              }
            }
          }
        } catch (_: java.io.IOException) { unavailable(title) }
      } else if (fileKindFor(file.name) == FileKind.Video && file.path in paths) {
        val stem = file.nameWithoutExtension + "."
        val subtitle = file.parentFile?.listFiles()?.any { it.name.startsWith(stem, true) &&
          it.extension.lowercase() in setOf("srt", "vtt", "ass", "ssa", "sub") && readable(it) }
        if (subtitle != true) issues.add(Need(title, R.string.no_sidecar, 0))
      }
    }
  }
  for (path in paths.keys) visit(File(path), root)
  if (drives && config.recording) {
    for (place in ConnectedPlaces.all(app)) {
      job.ensureActive()
      if (!place.pinned) { unavailable(place.name, place.bytes.takeIf { it > 0 } ?: -1); continue }
      val folder = runCatching { ConnectedPlaces.local(app, place).directory }.getOrNull()
      if (folder == null || !folder.isDirectory) { unavailable(place.name, place.bytes); continue }
      if (place.failed || place.review != null || System.currentTimeMillis() - place.updated > 86_400_000L)
        issues.add(Need(place.name, R.string.offline_stale, 0))
      val start = bytes
      visit(folder, folder)
      if (bytes - start < place.bytes && !limited) unavailable(place.name, place.bytes - (bytes - start))
    }
    for (request in Fetch.all(app)) unavailable(request.label + " · " + request.path.substringAfterLast('/'), request.bytes)
  }
  return Access(ready, bytes, issues, limited)
}

@Composable
internal fun Offline(paths: Map<String, String?>, drives: Boolean = false, close: () -> Unit) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  val omitted by settings.omissions.collectAsState()
  val paused by settings.paused.collectAsState()
  var reload by remember { mutableIntStateOf(0) }
  val report by produceState<Result<Access>?>(null, paths, drives, omitted, paused, reload) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { inspectOffline(context, paths, drives) }.also { ensureActive() } }
  }
  BrowserSheet(stringResource(R.string.offline_check), close) {
    val result = report?.getOrNull()
    if (result == null) {
      if (report == null) LoadingBar(Modifier.fillMaxWidth()) else Detail(stringResource(R.string.action_problem))
    } else {
      Detail(stringResource(R.string.internal_storage) + " · " + result.ready + " · " + formatSize(result.bytes))
      val missing = result.issues.filter { it.state == R.string.not_available }
      if (missing.isNotEmpty()) Detail(stringResource(R.string.not_available) + " · " + missing.size + " · " +
        formatSize(missing.sumOf { it.size.coerceAtLeast(0) }) + if (missing.any { it.size < 0 }) " + ?" else "")
      if (result.limited) Text(stringResource(R.string.offline_limited), color = MaterialTheme.colorScheme.error)
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 330.dp)) {
        items(result.issues) { issue ->
          Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(issue.path, style = MaterialTheme.typography.titleSmall)
            Detail(stringResource(issue.state) + if (issue.size > 0) " · " + formatSize(issue.size) else "")
          }
        }
      }
      PearlButton({ reload++ }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rescan)) }
      SheetDone(close)
    }
  }
}
