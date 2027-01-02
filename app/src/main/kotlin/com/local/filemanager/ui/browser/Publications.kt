package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*

private data class Publication(val tag: Tag, val source: Int, val count: Int?) {
  fun withdraw(app: Context) {
    val index = Tags.get(app)
    if (source == R.string.tags) synchronized(index) {
      val current = index.all.value.singleOrNull { it.id == tag.id } ?: return
      check(current.picker?.id == tag.picker?.id)
      index.save(current.id, current.name, current.color, current.paths, false)
      check(index.all.value.none { it.id == tag.id && it.picker != null })
    } else synchronized(Picker) {
      val current = Picker.folders(app).singleOrNull { it.id == tag.id } ?: return
      check(current.picker?.id == tag.picker?.id)
      Picker.publish(app, current.id, current.name, null)
    }
  }
}

private fun published(app: Context, tags: List<Tag>, folder: String?) =
  (tags.filter { it.picker != null } + Picker.folders(app)).filter { tag ->
    folder == null || tag.paths.any { it.startsWith("$folder/") }
  }

@Composable
internal fun Published(folder: String) {
  val app = LocalContext.current.applicationContext
  val tags by Tags.get(app).all.collectAsState()
  var open by remember(folder) { mutableStateOf(false) }
  val shared by produceState(false, folder, tags, open) {
    value = withContext(Dispatchers.IO) { runCatching { published(app, tags, folder).isNotEmpty() }.getOrDefault(false) }
  }
  if (shared) Option(R.string.workflow_picker, Icons.Rounded.PhoneAndroid) { open = true }
  if (open) Publications({ open = false }, folder)
}

private suspend fun publications(app: Context, tags: List<Tag>, folder: String?): List<Publication> {
  val job = currentCoroutineContext()
  val access = FileRepository(app).hasStorageAccess()
  val active = ConnectedPlaces.all(app).filter { it.pinned }.mapTo(hashSetOf()) { "offline:" + it.snapshot }
  return published(app, tags, folder).map { tag ->
    val source = when {
      tag.id.startsWith("offline:") -> R.string.offline_manage
      tag.id.startsWith("shelf:") -> R.string.shelf_title
      else -> R.string.tags
    }
    val available = if (source == R.string.offline_manage) tag.id in active else access
    val count = if (!available) null else tag.paths.count { path ->
      job.ensureActive()
      val stat = Picker.stat(app, tag.id, path) ?: return@count false
      source == R.string.tags || stat.stamp() == tag.picker?.files?.get(path)?.stamp
    }
    Publication(tag, source, count)
  }
}

@Composable
internal fun Publications(close: () -> Unit, folder: String? = null) {
  val app = LocalContext.current.applicationContext
  val tags by Tags.get(app).all.collectAsState()
  val places by ConnectedPlaces.revision.collectAsState()
  val shared by RemoteFolder.current.collectAsState()
  val omissions by SettingsStore.get(app).omissions.collectAsState()
  val scope = rememberCoroutineScope()
  var rows by remember { mutableStateOf<List<Publication>?>(null) }
  var revision by remember { mutableIntStateOf(0) }
  var selected by remember { mutableStateOf<Publication?>(null) }
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
  LaunchedEffect(tags, places, revision, folder, omissions) {
    rows = null
    try { rows = withContext(Dispatchers.IO) { publications(app, tags, folder) } }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  selected?.let { row ->
    WindowPrompt({ selected = null }, title = { Text(stringResource(R.string.provider_remove, row.tag.name)) },
      text = { Text(stringResource(R.string.workflow_copies)) },
      dismissButton = { PearlButton({ selected = null }) { Text(stringResource(R.string.rename_cancel)) } },
      confirmButton = {
        ActionButton({
          selected = null
          busy = true
          scope.launch {
            try {
              withContext(Dispatchers.IO) { row.withdraw(app) }
              failed = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false; revision++ }
          }
        }) { Text(stringResource(R.string.remote_disconnect)) }
      })
    return
  }
  BrowserSheet(stringResource(R.string.workflow_picker), close) {
    Detail(stringResource(R.string.workflow_copies))
    val list = rows
    if (failed) Detail(stringResource(R.string.storage_failed))
    if (busy || list == null && !failed) LoadingBar(Modifier.fillMaxWidth())
    if (list != null && !busy) {
      val remote = shared?.takeIf { folder == null && SettingsStore.get(app).recording }
      if (list.isEmpty() && remote == null) Detail(stringResource(R.string.storage_empty))
      if (remote != null) {
        Text(remote.root.item.name, style = MaterialTheme.typography.titleSmall)
        Detail(stringResource(R.string.remote_browse_hint))
        Option(R.string.remote_unpublish, Icons.Rounded.PhoneAndroid) { RemoteFolder.remove(remote.source.client) }
      }
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.tag.id }) { row ->
          Text(row.tag.name, style = MaterialTheme.typography.titleSmall)
          val count = row.count?.let { pluralStringResource(R.plurals.items_count, it, it) }
            ?: stringResource(R.string.organize_unavailable)
          Detail(stringResource(row.source) + " · " + count)
          Detail(stringResource(if (row.source == R.string.tags) R.string.update_auto else R.string.picker_snapshot))
          Choice(R.string.tag_picker, true) { if (!it) selected = row }
        }
      }
    }
    Option(R.string.refresh, Icons.Rounded.Refresh) { failed = false; revision++ }
    Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
