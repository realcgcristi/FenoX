package com.local.filemanager.transfer

import android.content.Context
import android.system.Os
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.browser.folderLabel
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AeroButton
import com.local.filemanager.ui.theme.AeroDialog
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.popup
import androidx.compose.material3.MaterialTheme
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val process = UUID.randomUUID().toString()

internal fun stamp(path: String, identityOnly: Boolean = false): String? = runCatching {
  val stat = Os.lstat(path)
  val id = "${stat.st_dev}:${stat.st_ino}"
  if (identityOnly) id else "$id:${stat.st_size}:${stat.st_mtime}:${stat.st_ctime}"
}.getOrNull()

// only local copies can be safely offered again after process death
internal class Journal private constructor(private val record: File) {
  constructor(context: Context, id: Int) : this(File(context.noBackupFilesDir, "copies/$process-$id"))
  private val checkpoint = File(record.parentFile, record.name + ".cursor")

  fun save(folder: File, id: String, paths: Map<String, String?>) {
    record.parentFile?.mkdirs()
    DataOutputStream(record.outputStream().buffered()).use { out ->
      out.writeUTF(folder.path)
      out.writeUTF(id)
      out.writeInt(paths.size)
      paths.forEach { (name, value) ->
        out.writeUTF(name)
        out.writeUTF(value.orEmpty())
      }
    }
  }

  fun start(index: Int, target: File, stage: File) {
    DataOutputStream(checkpoint.outputStream().buffered()).use { out ->
      out.writeInt(index)
      out.writeUTF(target.name)
      out.writeUTF(stage.name)
      out.writeUTF(stamp(stage.path, true).orEmpty())
    }
  }

  fun clear() {
    record.delete()
    checkpoint.delete()
  }

  private fun read(): Interrupted? = DataInputStream(record.inputStream().buffered()).use { input ->
    val folder = File(input.readUTF())
    val id = input.readUTF()
    if (stamp(folder.path, true) != id) return null
    var index = 0
    var part: Pair<File, String>? = null
    if (checkpoint.exists()) DataInputStream(checkpoint.inputStream()).use {
      index = it.readInt()
      it.readUTF()
      val stage = File(folder, it.readUTF())
      val serial = it.readUTF()
      if (stage.parentFile == folder && stage.name.matches(Regex("""\.fenox-[0-9a-f-]{36}\.part""")) &&
        stamp(stage.path, true) == serial
      ) part = stage to serial
    }
    val remaining = linkedMapOf<String, String>()
    repeat(input.readInt()) { order ->
      val source = input.readUTF()
      val expected = input.readUTF()
      if (order >= index && expected == stamp(source)) remaining[source] = expected
    }
    if (remaining.isEmpty() && part == null) null else Interrupted(this, folder, id, remaining, part)
  }

  companion object {
    fun pending(context: Context): List<Interrupted> {
      val dir = File(context.noBackupFilesDir, "copies")
      return dir.listFiles().orEmpty().filter { it.extension.isEmpty() && !it.name.startsWith(process) }
        .sortedBy { it.lastModified() }.mapNotNull { file ->
          val journal = Journal(file)
          runCatching { journal.read() }.getOrNull().also { if (it == null) journal.clear() }
        }
    }
  }
}

internal data class Interrupted(
  val journal: Journal, val folder: File, val id: String,
  val paths: Map<String, String>, val part: Pair<File, String>?,
)

@Composable
internal fun Recovery() {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val hidden by SettingsStore.get(context).hidden.collectAsStateWithLifecycle()
  var jobs by remember(hidden) { mutableStateOf(emptyList<Interrupted>()) }
  var busy by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  LaunchedEffect(context, hidden) {
    jobs = withContext(Dispatchers.IO) {
      if (!FileRepository(context).hasStorageAccess()) emptyList()
      else Journal.pending(context).filter { job ->
        hidden || ("/." !in job.folder.path && job.paths.keys.none { "/." in it })
      }
    }
  }
  val job = jobs.firstOrNull() ?: return
  fun finish(retry: Boolean) {
    if (busy) return
    busy = true
    scope.launch {
      val ok = !retry || TransferService.enqueue(
        context, FileClipboardState(ClipboardMode.Copy, job.paths.keys.toList()), job.folder, job,
      )
      if (ok) {
        withContext(Dispatchers.IO) {
          job.part?.let { (file, id) ->
            if (stamp(file.path, true) == id) Trash.move(context, listOf(file.path))
          }
          job.journal.clear()
        }
        jobs = jobs.drop(1)
      }
      failed = !ok
      busy = false
    }
  }
  val title = stringResource(R.string.copy_interrupted)
  val message: @Composable () -> Unit = {
    val label = stringResource(R.string.copy_unfinished, job.paths.size, folderLabel(job.folder))
    val partial = if (job.part == null) "" else "\n" + stringResource(R.string.copy_staging)
    Text(if (failed) stringResource(R.string.paste_error_failed) else label + partial)
  }
  if (LocalAero.current) {
    AeroDialog(title, { jobs = emptyList() }, "ContentCopy", enabled = !busy, buttons = {
      if (job.paths.isNotEmpty()) AeroButton({ finish(true) }, Modifier, !busy) {
        Text(stringResource(R.string.folder_retry))
      }
      AeroButton({ finish(false) }, Modifier, !busy) { Text(stringResource(R.string.editor_discard)) }
    }) { message() }
    return
  }
  AlertDialog(
    modifier = Modifier.popup(MaterialTheme.shapes.extraLarge),
    onDismissRequest = { if (!busy) jobs = emptyList() },
    title = { Text(title) },
    text = message,
    confirmButton = {
      if (job.paths.isNotEmpty()) ActionButton(onClick = { finish(true) }, enabled = !busy) {
        Text(stringResource(R.string.folder_retry))
      }
    },
    dismissButton = {
      TextButton(onClick = { finish(false) }, enabled = !busy) { Text(stringResource(R.string.editor_discard)) }
    },
  )
}
