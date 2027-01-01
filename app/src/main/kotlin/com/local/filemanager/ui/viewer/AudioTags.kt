package com.local.filemanager.ui.viewer

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*

internal val audioTags = setOf("mp3", "m4a", "m4b", "flac", "ogg", "opus", "wav", "aiff", "aif", "wv", "ape")
private val fields = linkedMapOf(
  "TITLE" to R.string.meta_title, "ARTIST" to R.string.meta_artist, "ALBUM" to R.string.audio_album,
  "TRACKNUMBER" to R.string.audio_track_number, "DATE" to R.string.audio_year, "GENRE" to R.string.audio_genre,
  "LYRICS" to R.string.lyrics,
)

private fun File.descriptor(write: Boolean = false): Int = ParcelFileDescriptor.open(this,
  if (write) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY).detachFd()

internal fun File.metadata() = checkNotNull(TagLib.getMetadata(descriptor()))

private fun cover(context: Context, uri: Uri): Picture {
  val out = ByteArrayOutputStream()
  checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
    val buffer = ByteArray(16384)
    while (true) {
      val n = input.read(buffer)
      if (n < 0) break
      check(out.size() + n <= 8 * 1024 * 1024)
      out.write(buffer, 0, n)
    }
  }
  val bytes = out.toByteArray()
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
  require(options.outMimeType in setOf("image/jpeg", "image/png") && options.outHeight > 0 && options.outWidth > 0)
  return Picture(bytes, "", "Front Cover", options.outMimeType)
}

internal suspend fun FileEntry.tag(
  repo: FileRepository, changes: Map<String, String>, artwork: Picture?, update: Boolean,
): File {
  val job = currentCoroutineContext()
  val source = File(path)
  val parent = checkNotNull(source.parentFile)
  require(parent.available(repo.root) && source.canonicalFile == source && !FileOperations.staging(path))
  val initial = source.snapshot()
  check(initial.bytes == sizeBytes && initial.modified / 1000 == lastModified / 1000 && !TransferService.inUse(path))
  val stage = File.createTempFile(".fenox-", "." + source.extension, parent)
  try {
    source.inputStream().use { input ->
      stage.outputStream().use { output ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
          job.ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          output.write(buffer, 0, n)
        }
        output.fd.sync()
      }
    }
    check(stage.length() == initial.bytes)
    val existing = stage.metadata()
    val properties = existing.propertyMap
    if (changes.isNotEmpty()) {
      changes.forEach { (key, value) ->
        if (value.isBlank()) properties.remove(key) else properties[key] = arrayOf(value)
      }
      check(TagLib.savePropertyMap(stage.descriptor(true), properties))
    }
    if (update) {
      val others = existing.pictures.filterIndexed { i, picture ->
        picture.pictureType != "Front Cover" && (artwork != null || i > 0 || existing.pictures.any { it.pictureType == "Front Cover" })
      }
      check(TagLib.savePictures(stage.descriptor(true), (listOfNotNull(artwork) + others).toTypedArray()))
    }
    job.ensureActive()
    val verified = stage.metadata()
    for ((key, value) in changes) {
      val result = verified.propertyMap[key]?.firstOrNull().orEmpty()
      check(result.trim().replace("\r\n", "\n") == value.trim().replace("\r\n", "\n"))
    }
    if (update && artwork != null) check(verified.pictures.any { it.data.contentEquals(artwork.data) })
    val target = FileOperations.uniqueDestination(parent, source.name, false)
    Trash.transfer(stage, target, false) { job.isActive && initial.matches() && !TransferService.inUse(path) }
    return target
  } finally { stage.delete() }
}

@Composable
internal fun AudioTags(entries: List<FileEntry>, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val batch = entries.size > 1
  val changes = remember { mutableStateMapOf<String, String>() }
  var artwork by remember { mutableStateOf<Picture?>(null) }
  var update by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf<Job?>(null) }
  var failed by remember { mutableStateOf(false) }
  var loaded by remember { mutableStateOf(false) }
  var original by remember { mutableStateOf(emptyMap<String, String>()) }
  var count by remember { mutableIntStateOf(0) }
  var complete by remember { mutableStateOf<List<File>?>(null) }
  var organize by remember { mutableStateOf(false) }
  LaunchedEffect(entries) {
    try {
      if (!batch) {
        val tags = withContext(Dispatchers.IO) { File(entries.single().path).metadata() }
        original = tags.propertyMap.mapValues { it.value.firstOrNull().orEmpty() }
        artwork = tags.pictures.firstOrNull { it.pictureType == "Front Cover" } ?: tags.pictures.firstOrNull()
      }
      loaded = true
    } catch (_: Exception) { failed = true }
    catch (_: LinkageError) { failed = true }
  }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      busy = scope.launch {
        try {
          artwork = withContext(Dispatchers.IO) { cover(context, uri) }
          update = true
          failed = false
        } catch (_: Exception) { failed = true } finally { busy = null }
      }
    }
  }
  val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, artwork) {
    val bytes = artwork?.data
    value = if (bytes == null) null else withContext(Dispatchers.IO) {
      val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
      options.inSampleSize = (maxOf(options.outWidth, options.outHeight) / 180).coerceAtLeast(1)
      options.inJustDecodeBounds = false
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }
  }
  fun save() {
    val updates = changes.toMap()
    val art = artwork
    val changeArt = update
    busy = scope.launch {
      val saved = mutableListOf<File>()
      try {
        withContext(Dispatchers.IO) {
          val history = Undo.Recorder(Undo.Kind.Copy)
          try {
            for (file in entries) {
              ensureActive()
              try {
                val target = file.tag(repo, updates, art, changeArt)
                saved.add(target)
                history.add(File(file.path), target)
              } catch (cancelled: CancellationException) {
                throw cancelled
              } catch (_: Exception) {
                failed = true
              } catch (_: LinkageError) {
                failed = true
                break
              }
              count++
            }
          } finally {
            history.save(context)
            repo.notifyFilesChanged(saved.map { it.path })
          }
        }
      } finally {
        complete = saved.toList()
        busy = null
      }
    }
  }
  fun dismiss() {
    val task = busy
    if (task == null) close() else task.cancel()
  }
  if (organize) {
    AudioNames(entries, { organize = false }, close)
    return
  }
  BrowserSheet(stringResource(R.string.audio_tags), ::dismiss) {
    val saved = complete
    when {
      saved != null -> {
        Detail(stringResource(R.string.connected_partial, saved.size, entries.size - saved.size))
        saved.firstOrNull()?.let { file ->
          Detail(file.name)
          if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(file.path) }
        }
      }
      busy != null || !loaded && !failed -> {
        LoadingBar(Modifier.fillMaxWidth())
        Detail("$count / " + entries.size)
      }
      loaded -> {
        if (batch) Detail(stringResource(R.string.audio_batch_hint)) else Detail(entries.single().name)
        if (changes.isEmpty() && !update) Option(R.string.batch_title, Icons.Rounded.DriveFileRenameOutline) { organize = true }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
          image?.let { Image(it, null, Modifier.size(66.dp).padding(5.dp)) }
          PearlButton({ runCatching { pick.launch(arrayOf("image/png", "image/jpeg")) }.onFailure { failed = true } }) {
            Text(stringResource(R.string.audio_cover))
          }
          if (artwork != null || batch) PearlButton({ artwork = null; update = true }) { Text(stringResource(R.string.archive_clear)) }
        }
        fields.forEach { (key, label) ->
          Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            EntryField(changes[key] ?: original[key].orEmpty(), {
              if (it.length <= 200000) {
                if (it == original[key]) changes.remove(key) else changes[key] = it
              }
            }, Modifier.weight(1f).padding(6.dp), label = { Text(stringResource(label)) },
              minLines = if (key == "LYRICS") 3 else 1, maxLines = if (key == "LYRICS") 8 else 1,
              singleLine = key != "LYRICS")
            if (key in changes) ToolButton({ changes.remove(key) }) {
              Icon(Icons.Rounded.Undo, stringResource(R.string.rename_cancel))
            }
          }
        }
        Detail(stringResource(R.string.pdf_original))
        ActionButton(::save, Modifier.fillMaxWidth(), enabled = changes.isNotEmpty() || update) {
          Text(stringResource(R.string.images_save, entries.size))
        }
      }
    }
    if (failed) Text(stringResource(R.string.storage_failed), color = MaterialTheme.colorScheme.error)
    PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(if (busy != null) R.string.rename_cancel else R.string.review_done)) }
  }
}
