package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.*
import com.local.filemanager.ui.viewer.Encoding
import com.local.filemanager.ui.viewer.Photo
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
private fun MediaActions(entries: List<FileEntry>, dismiss: () -> Unit) {
  val show = LocalPanel.current
  val item = entries.singleOrNull()
  if (entries.all { it.isDirectory || projectFile(it.name) }) {
    Option(R.string.portable_project, Icons.Rounded.FolderZip) {
      dismiss()
      show { close -> PortableProject(entries, close) }
    }
  }
  if (item != null && !item.isDirectory && (photoImage(item.name) || item.name.endsWith(".pdf", true))) {
    Option(R.string.ticket_mode, Icons.Rounded.QrCode) {
      dismiss()
      show { close -> Ticket(File(item.path), close) }
    }
  }
  if (entries.all { it.isDirectory || photoImage(it.name) || it.name.substringAfterLast('.').lowercase() in rawExtensions }) {
    Option(R.string.camera_clock, Icons.Rounded.Schedule) {
      dismiss()
      show { close -> CameraClock(entries, close) }
    }
  }
}

@Composable
internal fun Tools(entries: List<FileEntry>, dismiss: () -> Unit) {
  if (entries.isEmpty()) return
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  FileActivity(entries, dismiss)
  SelectionActions(entries, dismiss)
  MediaActions(entries, dismiss)
  if (entries.any { it.isDirectory }) return
  val item = entries.singleOrNull()
  if (entries.size > 1) {
    if (comparableFiles(entries)) Option(R.string.compare_files, Icons.Rounded.Compare) {
      dismiss()
      show { close -> CompareFiles(entries, close) }
    }
    Option(R.string.metadata_inspector, Icons.Rounded.Info) {
      dismiss()
      show { close -> MetadataInspector(entries, close) }
    }
  }
  if (item != null && item.name.endsWith(".apk", true)) Option(R.string.apk_inspector, Icons.Rounded.Apps) {
    dismiss()
    show { close -> ApkInspector(item.path, close) }
  }
  if (item != null && item.name.endsWith(".pdf", true)) {
    Option(R.string.pdf_forms, Icons.Rounded.EditNote) {
      dismiss()
      show { close -> PdfForms(File(item.path), reveal, close) }
    }
    Option(R.string.pdf_redaction, Icons.Rounded.VisibilityOff) {
      dismiss()
      show { close -> PdfRedaction(File(item.path), reveal, close) }
    }
  }
  if (entries.size in 2..8 && entries.all { com.local.filemanager.ui.editor.editable(it.name) }) {
    Option(R.string.editor_tabs, Icons.Rounded.Tab) {
      dismiss()
      show { close -> com.local.filemanager.ui.editor.Editor(entries.map { it.path }, close) }
    }
  }
  if (item != null && Archives.suffix(item.name).isNotEmpty()) {
    Option(R.string.mount_archive, Icons.Rounded.FolderOpen) {
      dismiss()
      show { close -> Mounted(File(item.path), null, close) }
    }
  }
  if (item != null && readableDocument(item.name)) {
    Option(R.string.document_reader, Icons.Rounded.MenuBook) {
      dismiss()
      show { close -> DocumentTool(File(item.path), reveal, close) }
    }
  }
  if (item != null && database(item.name)) {
    Option(R.string.sqlite_open, Icons.Rounded.Storage) {
      dismiss()
      show { close -> Database(File(item.path), close) }
    }
  }
  val kind = item?.let { com.local.filemanager.ui.icons.fileKindFor(it.name) }
  if (item != null && kind == com.local.filemanager.ui.icons.FileKind.Video) {
    Option(R.string.video_tools, Icons.Rounded.VideoSettings) {
      dismiss()
      show { close -> VideoTools(File(item.path), reveal, close) }
    }
  }
  if (entries.all { it.name.substringAfterLast('.').lowercase() in audioTags }) {
    Option(R.string.audio_tags, Icons.Rounded.LibraryMusic) {
      dismiss()
      show { close -> AudioTags(entries, reveal, close) }
    }
  }
  if (item != null && kind in listOf(com.local.filemanager.ui.icons.FileKind.Audio, com.local.filemanager.ui.icons.FileKind.Video)) {
    Option(R.string.transcribe, Icons.Rounded.Subtitles) {
      dismiss()
      show { close -> Transcribe(File(item.path), reveal, close) }
    }
  }
  Option(R.string.vault_copy, Icons.Rounded.Lock) {
    dismiss()
    show { close -> Safe(entries.map { it.path }, close) }
  }
  if (item != null) Option(R.string.file_handlers, Icons.Rounded.Apps) {
    dismiss()
    show { close -> Handlers(File(item.path), close) }
  }
  Option(R.string.custom_actions, Icons.Rounded.PlaylistPlay) {
    dismiss()
    show { close -> Actions(entries, reveal, close) }
  }
}

internal data class Action(
  val path: String, val move: Boolean = false, val base: String = "", val format: Encoding? = null,
  val edge: Int = 2048, val mark: String = "", val tag: String? = null,
) {
  fun json() = JSONObject().put("path", path).put("move", move).put("base", base).put("format", format?.name)
    .put("edge", edge).put("mark", mark).put("tag", tag)

  companion object {
    fun read(row: JSONObject) = Action(row.getString("path"), row.getBoolean("move"), row.getString("base"),
      row.optString("format").takeIf { it.isNotBlank() }?.let(Encoding::valueOf),
      row.getInt("edge"), row.optString("mark"), row.optString("tag").takeIf { it.isNotEmpty() })
  }

  fun name(item: FileEntry, index: Int): String {
    val name = if (base.isBlank()) item.name else Pattern(base = base, start = "001").name(item, index)
    return if (format == null) name else name.substringBeforeLast('.') + "." + format.extension
  }

  suspend fun run(context: Context, entries: List<FileEntry>, progress: (Int, File?) -> Unit) {
    val repo = FileRepository(context)
    val folder = File(path)
    val visibility = SettingsStore.get(context)
    check(folder.available(repo.root) && !visibility.omitted(path))
    val parent = checkNotNull(stamp(path, true))
    val job = currentCoroutineContext()
    val recipe = format?.let { Recipe(it, Resize(edge), watermark = Watermark(mark)) }
    val undo = when {
      !move -> Undo.Recorder(Undo.Kind.Copy)
      recipe == null -> Undo.Recorder(Undo.Kind.Move)
      else -> null
    }
    val moved = mutableMapOf<String, String>()
    val affected = mutableListOf<String>()
    val tags = Tags.get(context)
    try {
      entries.forEachIndexed { index, item ->
        job.ensureActive()
        val source = File(item.path)
        val output = runCatching {
          check(!visibility.omitted(item.path) && !visibility.omitted(path))
          require(source.startsWith(repo.root) && source.canonicalFile == source && !Trash.reserved(item.path))
          check(!TransferService.inUse(item.path) && !FileOperations.staging(item.path))
          val previous = source.snapshot()
          check(previous.bytes == item.sizeBytes && previous.modified / 1000 == item.lastModified / 1000)
          val name = name(item, index)
          require(FileOperations.isValidName(name))
          val target = FileOperations.uniqueDestination(folder, name, false)
          fun valid(): Boolean = job.isActive && !visibility.omitted(item.path) && !visibility.omitted(path) && stamp(path, true) == parent && folder.available(repo.root) &&
            previous.matches() && !TransferService.inUse(item.path)
          val result = when {
            recipe != null -> {
              val saved = checkNotNull(recipe.save(repo, item, folder, parent, name).copy)
              val converted = File(saved.path)
              if (move) {
                val image = Photo(converted)
                check(image.width > 0 && image.height > 0 && saved.matches())
                check(Trash.move(context, listOf(item.path)) { valid() && saved.matches() }.size == 1)
                affected.add(item.path)
              }
              converted
            }
            move -> {
              check(source != File(folder, name))
              Trash.transfer(source, target, false, ::valid)
              moved[source.path] = target.path
              affected.add(item.path)
              target
            }
            else -> {
              val stage = File.createTempFile(".fenox-", ".part", folder)
              try {
                source.inputStream().use { input ->
                  stage.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                      job.ensureActive()
                      val read = input.read(buffer)
                      if (read < 0) break
                      output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                  }
                }
                check(stage.length() == previous.bytes)
                Trash.transfer(stage, target, false, ::valid)
              } finally { stage.delete() }
              target
            }
          }
          undo?.add(source, result)
          affected.add(result.path)
          if (tag != null) tags.assign(tag, setOf(result.path), true)
          result
        }.getOrNull()
        job.ensureActive()
        progress(index + 1, output)
      }
    } finally {
      withContext(NonCancellable) {
        undo?.save(context)
        if (moved.isNotEmpty()) {
          tags.moved(moved)
          SettingsStore.get(context).renamed(moved)
        }
        if (affected.isNotEmpty()) repo.notifyFilesChanged(affected)
      }
    }
  }
}

@Composable
private fun Actions(entries: List<FileEntry>, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val prefs = remember { context.getSharedPreferences("custom_actions", Context.MODE_PRIVATE) }
  val settings = SettingsStore.get(context)
  val tags by Tags.get(context).all.collectAsStateWithLifecycle()
  val images = remember(entries) { entries.all { viewable(it.name) && !it.name.endsWith(".pdf", true) } }
  var action by remember { mutableStateOf(Action(File(entries.first().path).parent!!)) }
  var folder by remember { mutableStateOf(false) }
  var presets by remember { mutableStateOf(false) }
  var task by remember { mutableStateOf<Job?>(null) }
  var completed by remember { mutableIntStateOf(0) }
  var failed by remember { mutableIntStateOf(0) }
  var result by remember { mutableStateOf<File?>(null) }
  var finished by remember { mutableStateOf(false) }
  var confirm by remember { mutableStateOf(false) }
  val ready = (action.format == null || images) && (action.tag == null || tags.any { it.id == action.tag }) &&
    FileOperations.isValidName(action.name(entries.first(), 0)) &&
    !(action.move && action.format == null && action.base.isBlank() && entries.any { File(it.path).parent == action.path })
  if (presets) {
    Presets(prefs, action, { presets = false }, { action = it; presets = false },
      read = Action::read, write = { action.json() }, ready = ready, summary = { it.path })
    return
  }
  if (folder) {
    Destination(action.path, { folder = false }) { action = action.copy(path = it); folder = false }
    return
  }
  fun run() {
    confirm = false
    val plan = action
    task = scope.launch {
      try {
        withContext(encoder) {
          plan.run(context, entries) { n, file ->
            if (file != null) result = file else failed++
            completed = n
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failed += entries.size - completed
      } finally {
        task = null
        finished = true
      }
    }
  }
  fun dismiss() {
    val active = task
    if (active == null) close() else active.cancel()
  }
  BrowserSheet(stringResource(R.string.custom_actions), ::dismiss) {
    if (finished || task != null) {
      if (!finished) LoadingBar(Modifier.fillMaxWidth())
      Detail("$completed / " + entries.size)
      Detail(stringResource(R.string.connected_partial, completed - failed.coerceAtMost(completed), failed))
      result?.let { file ->
        if (finished && reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(file.path) }
      }
      PearlButton(::dismiss) { Text(stringResource(if (finished) R.string.review_done else R.string.rename_cancel)) }
      return@BrowserSheet
    }
    if (settings.recording) Option(R.string.images_presets, Icons.Rounded.Bookmarks) { presets = true }
    Option(R.string.choose_destination, Icons.Rounded.FolderOpen) { folder = true }
    Detail(folderLabel(File(action.path)))
    if (images || action.format != null) {
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ScopeButton(action.format == null, { action = action.copy(format = null) }, { Text(stringResource(R.string.images_original)) })
        Encoding.entries.forEach { format ->
          ScopeButton(action.format == format, { action = action.copy(format = format) }, { Text(format.name) }, enabled = images)
        }
      }
      if (action.format != null) {
        if (!action.move) Detail(stringResource(R.string.images_private))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(0, 1024, 1600, 2048, 4096).forEach { size ->
            ScopeButton(action.edge == size, { action = action.copy(edge = size) }, {
              Text(if (size == 0) stringResource(R.string.images_original) else "$size px")
            })
          }
        }
        EntryField(action.mark, { action = action.copy(mark = it.take(100)) }, Modifier.fillMaxWidth().padding(8.dp),
          label = { Text(stringResource(R.string.photo_watermark)) }, singleLine = true)
      }
    }
    EntryField(action.base, { action = action.copy(base = it.take(160)) }, Modifier.fillMaxWidth().padding(8.dp),
      label = { Text(stringResource(R.string.batch_name)) }, singleLine = true)
    if (tags.isNotEmpty() || action.tag != null) {
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ScopeButton(action.tag == null, { action = action.copy(tag = null) }, { Text(stringResource(R.string.archive_clear)) })
        tags.forEach { tag ->
          ScopeButton(action.tag == tag.id, { action = action.copy(tag = tag.id) }, { Text(tag.name) })
        }
      }
    }
    MediaSetting(if (action.format == null) R.string.transfer_move_to else R.string.custom_trash, action.move,
      { action = action.copy(move = it) })
    Detail(stringResource(R.string.sync_preview) + " · " + stringResource(R.string.paste_keep))
    entries.take(3).forEachIndexed { i, file -> Detail(file.name + " → " + action.name(file, i)) }
    if (!ready) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
    ActionButton({ if (action.move) confirm = true else run() }, Modifier.fillMaxWidth(), enabled = ready) {
      Text(stringResource(R.string.custom_start) + " (" + entries.size + ")")
    }
  }
  if (confirm) WindowPrompt({ confirm = false }, title = {
    Text(stringResource(if (action.format == null) R.string.transfer_move_to else R.string.custom_trash))
  }, text = { Text(action.path) }, confirmButton = {
    ActionButton(::run) { Text(stringResource(R.string.review_continue)) }
  }, dismissButton = { PearlButton({ confirm = false }) { Text(stringResource(R.string.rename_cancel)) } })
}
