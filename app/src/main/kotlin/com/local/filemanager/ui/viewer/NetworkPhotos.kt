package com.local.filemanager.ui.viewer

import android.content.Context
import android.net.ConnectivityManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.LinkedItem
import com.local.filemanager.data.Location
import com.local.filemanager.data.RemoteEntry
import com.local.filemanager.data.read
import com.local.filemanager.transfer.ServerCopy
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.Spinner
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

private const val limit = 128L * 1024 * 1024
private val started = System.currentTimeMillis()

internal class NetworkPhotos(
  private val context: Context, private val folder: Location.Server, items: List<RemoteEntry>, selected: RemoteEntry,
) {
  private val root = File(context.cacheDir, "nas-albums").canonicalFile
  private val directory = File(root, UUID.randomUUID().toString())
  private val entries = items.filter { !it.directory && photoImage(it.name) }.let {
    if (selected in it) it else listOf(selected)
  }
  val start = entries.indexOf(selected)
  val files = object : AbstractList<FileEntry>() {
    override val size get() = entries.size
    override fun get(index: Int): FileEntry {
      val item = entries[index]
      val name = item.name.takeIf(FileOperations::isValidName) ?: "FenoX." + item.name.substringAfterLast('.')
      return FileEntry(item.name, File(directory, "$index/$name").path, false, item.size, item.modified)
    }
  }
  val status = mutableStateMapOf<Int, Int>()
  var retry by mutableIntStateOf(0)

  private fun item(index: Int) = entries[index].let { LinkedItem(it.name, false, it.size, it.modified, remote = it) }

  fun download(index: Int, path: String) {
    val queued = ServerCopy(folder, Location.Local(File(path)), listOf(item(index)), path).enqueue(context)
    Toast.makeText(context, if (queued) R.string.connected_progress else R.string.clipboard_busy, Toast.LENGTH_SHORT).show()
  }

  private suspend fun fetch(index: Int) {
    val file = File(files[index].path)
    val entry = item(index)
    if (status[index] == 0 && file.isFile) return
    status.remove(index)
    if (entry.bytes > limit) {
      status[index] = R.string.document_limit
      return
    }
    val task = currentCoroutineContext()
    try {
      val parent = checkNotNull(file.parentFile)
      check(parent.isDirectory || parent.mkdirs())
      val remaining = (parent.usableSpace - 16L * 1024 * 1024).coerceAtLeast(0)
      if (entry.bytes > remaining) {
        status[index] = R.string.archive_space
        return
      }
      var total = 0L
      runInterruptible {
        folder.read(context, entry) { input ->
          file.outputStream().use { out ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
              task.ensureActive()
              val n = input.read(buffer)
              if (n < 0) break
              total += n
              if (total > limit || total > remaining) break
              out.write(buffer, 0, n)
            }
          }
        }
      }
      task.ensureActive()
      status[index] = when {
        total > limit -> R.string.document_limit
        total > remaining -> R.string.archive_space
        total == 0L || entry.bytes >= 0 && entry.bytes != total -> R.string.transfer_changed
        else -> 0
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      status[index] = R.string.remote_failed
    } finally {
      if (status[index] != 0) file.delete()
    }
  }

  suspend fun watch(position: () -> Int) = withContext(Dispatchers.IO) {
    try {
      root.listFiles()?.filter { it.lastModified() < started }?.forEach { it.deleteRecursively() }
      val manager = context.getSystemService(ConnectivityManager::class.java)
      snapshotFlow { position() to retry }.collectLatest { (index, _) ->
        for (old in status.keys.toList()) {
          if (old in index - 1..index + 1) continue
          status.remove(old)
          File(directory, old.toString()).deleteRecursively()
        }
        fetch(index)
        if (status[index] != 0) return@collectLatest
        delay(400)
        for (near in listOf(index + 1, index - 1)) {
          if ((entries.getOrNull(near)?.size ?: 0L) !in 1L..16L * 1024 * 1024) continue
          if (!runCatching { manager?.isActiveNetworkMetered == false }.getOrDefault(false)) break
          fetch(near)
        }
      }
    } finally {
      directory.deleteRecursively()
    }
  }
}

@Composable
internal fun NetworkGallery(
  folder: Location.Server, entries: List<RemoteEntry>, selected: RemoteEntry, close: () -> Unit,
) {
  val app = LocalContext.current.applicationContext
  val photos by produceState<NetworkPhotos?>(null, folder, entries, selected) {
    value = withContext(Dispatchers.IO) { NetworkPhotos(app, folder, entries, selected) }
  }
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false)) {
    DialogBars()
    BackHandler { close() }
    val album = photos
    if (album != null) Album(album.files, album.start, {}, close, album) { _, _ -> }
    else Surface { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() } }
  }
}
