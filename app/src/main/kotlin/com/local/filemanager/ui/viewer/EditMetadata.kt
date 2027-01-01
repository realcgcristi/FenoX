package com.local.filemanager.ui.viewer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.player.MediaSetting
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.coroutines.*

private val tags = mapOf(
  Exif.TAG_IMAGE_DESCRIPTION to R.string.meta_title,
  Exif.TAG_ARTIST to R.string.meta_artist,
  Exif.TAG_COPYRIGHT to R.string.meta_rights,
  Exif.TAG_MODEL to R.string.meta_camera,
  Exif.TAG_DATETIME_ORIGINAL to R.string.meta_taken,
)
private val date = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
private val location = listOf(
  Exif.TAG_GPS_LATITUDE, Exif.TAG_GPS_LATITUDE_REF, Exif.TAG_GPS_LONGITUDE, Exif.TAG_GPS_LONGITUDE_REF,
  Exif.TAG_GPS_ALTITUDE, Exif.TAG_GPS_ALTITUDE_REF, Exif.TAG_GPS_DATESTAMP, Exif.TAG_GPS_TIMESTAMP,
  Exif.TAG_GPS_PROCESSING_METHOD, Exif.TAG_GPS_AREA_INFORMATION, Exif.TAG_GPS_DEST_LATITUDE,
  Exif.TAG_GPS_DEST_LATITUDE_REF, Exif.TAG_GPS_DEST_LONGITUDE, Exif.TAG_GPS_DEST_LONGITUDE_REF,
  Exif.TAG_GPS_IMG_DIRECTION, Exif.TAG_GPS_IMG_DIRECTION_REF,
  Exif.TAG_GPS_VERSION_ID, Exif.TAG_GPS_SATELLITES, Exif.TAG_GPS_STATUS, Exif.TAG_GPS_MEASURE_MODE,
  Exif.TAG_GPS_DOP, Exif.TAG_GPS_SPEED, Exif.TAG_GPS_SPEED_REF, Exif.TAG_GPS_TRACK, Exif.TAG_GPS_TRACK_REF,
  Exif.TAG_GPS_MAP_DATUM, Exif.TAG_GPS_DEST_BEARING, Exif.TAG_GPS_DEST_BEARING_REF,
  Exif.TAG_GPS_DEST_DISTANCE, Exif.TAG_GPS_DEST_DISTANCE_REF, Exif.TAG_GPS_DIFFERENTIAL,
  "GPSHPositioningError", Exif.TAG_XMP,
)

// an image can have separate and extended xmp packets in addition to the one exposed by exif
private val packets = listOf("http://ns.adobe.com/xap/1.0/", "http://ns.adobe.com/xmp/extension/",
  "XML:com.adobe.xmp", "Raw profile type xmp", "<?xpacket", "<x:xmpmeta")

private suspend fun File.verifyLocation() {
  val overlap = packets.maxOf { it.length } - 1
  val bytes = ByteArray(128 * 1024)
  inputStream().use { input ->
    var carried = 0
    while (true) {
      currentCoroutineContext().ensureActive()
      val read = input.read(bytes, carried, bytes.size - carried)
      if (read < 0) break
      val size = carried + read
      val block = String(bytes, 0, size, Charsets.ISO_8859_1)
      check(packets.none { block.contains(it) })
      carried = minOf(overlap, size)
      bytes.copyInto(bytes, 0, size - carried, size)
    }
  }
}

internal suspend fun Photo.write(changes: Map<String, String>, clear: Boolean): StorageItem {
  check(original.matches() && editable)
  val source = File(original.path)
  val folder = checkNotNull(source.parentFile)
  val stage = File.createTempFile(".fenox-", ".part", folder)
  try {
    source.inputStream().use { input ->
      stage.outputStream().use { output ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
          currentCoroutineContext().ensureActive()
          val read = input.read(buffer)
          if (read < 0) break
          output.write(buffer, 0, read)
        }
        output.fd.sync()
      }
    }
    val editor = Exif(stage)
    if (clear) location.forEach { editor.setAttribute(it, null) }
    changes.forEach { (key, value) -> editor.setAttribute(key, value.ifBlank { null }) }
    editor.saveAttributes()
    val copy = Photo(stage)
    check(copy.type == type && copy.width == width && copy.height == height)
    val verified = checkNotNull(copy.exif)
    if (clear) {
      check(verified.latLong == null && location.none(verified::hasAttribute))
      stage.verifyLocation()
    }
    changes.forEach { (key, value) -> check(verified.getAttribute(key).orEmpty().trim() == value.trim()) }
    currentCoroutineContext().ensureActive()
    val target = FileOperations.uniqueDestination(folder, source.name, false)
    Trash.transfer(stage, target, false) { original.matches() && copy.original.matches() }
    return target.snapshot()
  } finally {
    stage.delete()
  }
}

@Composable
internal fun EditMetadata(photo: Photo, close: () -> Unit, saved: (StorageItem) -> Unit) {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val original = remember(photo) { tags.keys.associateWith { photo.exif?.getAttribute(it).orEmpty() } }
  val values = remember(photo) { mutableStateMapOf<String, String>().apply { putAll(original) } }
  var clear by remember { mutableStateOf(false) }
  var failure by remember { mutableStateOf(false) }
  var task by remember { mutableStateOf<Job?>(null) }
  val changes = values.filter { (key, value) -> original[key] != value }
  val ascii = changes.values.all { text -> text.all { it.code in 32..126 } }
  val valid = changes[Exif.TAG_DATETIME_ORIGINAL]?.takeIf { it.isNotBlank() }?.let {
    runCatching { LocalDateTime.parse(it, date) }.isSuccess
  } != false
  fun dismiss() {
    val job = task
    if (job != null) job.cancel() else close()
  }
  BrowserSheet(stringResource(R.string.meta_edit), ::dismiss) {
    Detail(photo.original.name)
    Detail(stringResource(R.string.pdf_original))
    tags.forEach { (tag, label) ->
      val taken = tag == Exif.TAG_DATETIME_ORIGINAL
      EntryField(values.getValue(tag), { if (it.length <= 1024) values[tag] = it },
        Modifier.fillMaxWidth().padding(6.dp), enabled = task == null,
        label = { Text(stringResource(label)) }, singleLine = true,
        supportingText = if (taken) ({ Text("YYYY:MM:DD HH:mm:ss") }) else null,
        isError = taken && !valid || tag in changes && values.getValue(tag).any { it.code !in 32..126 })
    }
    if (!ascii) Detail(stringResource(R.string.meta_invalid))
    if (task == null) MediaSetting(R.string.meta_clear, clear, { clear = it })
    if (failure) Detail(stringResource(R.string.editor_write))
    if (task != null) LoadingBar(Modifier.fillMaxWidth())
    else ActionButton({
      failure = false
      val remove = clear
      task = scope.launch {
        try {
          saved(withContext(Dispatchers.IO) {
            photo.write(changes, remove).also { FileRepository(context).notifyFilesChanged(listOf(it.path)) }
          })
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          failure = true
        } finally {
          task = null
        }
      }
    }, Modifier.fillMaxWidth(), enabled = valid && ascii && (changes.isNotEmpty() || clear)) {
      Text(stringResource(R.string.editor_copy))
    }
    PearlButton(::dismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
  }
}

@Composable
internal fun BatchMetadata(entries: List<com.local.filemanager.data.FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val keys = tags.filterKeys { it == Exif.TAG_IMAGE_DESCRIPTION || it == Exif.TAG_ARTIST ||
    entries.none { file -> file.name.endsWith(".pdf", true) } }
  val photos = entries.any { !it.name.endsWith(".pdf", true) }
  val values = remember { mutableStateMapOf<String, String>() }
  var clear by remember { mutableStateOf(false) }
  var done by remember { mutableStateOf<Pair<Int, List<String>>?>(null) }
  val changes = values.filterValues { it.isNotBlank() }
  val ascii = !photos || changes.values.all { text -> text.all { it.code in 32..126 } }
  val valid = changes[Exif.TAG_DATETIME_ORIGINAL]?.let { runCatching { LocalDateTime.parse(it, date) }.isSuccess } != false
  com.local.filemanager.ui.browser.Workshop(R.string.meta_edit, close) { work ->
    val result = done
    if (result != null) {
      val (completed, failed) = result
      Detail(stringResource(R.string.connected_partial, completed, failed.size))
      failed.take(12).forEach { Detail(it) }
    } else {
      Detail(stringResource(R.string.selected_count, entries.size))
      Detail(stringResource(R.string.pdf_original))
      for ((key, label) in keys) {
        EntryField(values[key].orEmpty(), { if (it.length <= 512) values[key] = it }, Modifier.fillMaxWidth().padding(4.dp),
          label = { Text(stringResource(label)) }, singleLine = true,
          supportingText = if (key == Exif.TAG_DATETIME_ORIGINAL) ({ Text("YYYY:MM:DD HH:mm:ss") }) else null,
          isError = key == Exif.TAG_DATETIME_ORIGINAL && !valid)
      }
      if (!ascii) Detail(stringResource(R.string.meta_invalid))
      if (photos) MediaSetting(R.string.meta_clear, clear, { clear = it })
      com.local.filemanager.ui.browser.Run(R.string.editor_copy, ascii && valid && (changes.isNotEmpty() || clear)) {
        val remove = clear
        work.run({
          var completed = 0
          val errors = mutableListOf<String>()
          for (entry in entries) {
            currentCoroutineContext().ensureActive()
            work.status = entry.name
            try {
              if (entry.name.endsWith(".pdf", true)) {
                if (changes.isEmpty()) continue
                repo.rewritePdf(entry) { doc ->
                  changes[Exif.TAG_IMAGE_DESCRIPTION]?.let { doc.documentInformation.title = it }
                  changes[Exif.TAG_ARTIST]?.let { doc.documentInformation.author = it }
                }
              } else {
                val photo = Photo(File(entry.path))
                check(repo.mediaInput(entry).matches())
                val target = photo.write(changes, remove)
                repo.notifyFilesChanged(listOf(target.path))
                com.local.filemanager.transfer.TransferService.changed()
              }
              completed++
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { errors.add(entry.name) }
          }
          completed to errors
        }) { done = it }
      }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
