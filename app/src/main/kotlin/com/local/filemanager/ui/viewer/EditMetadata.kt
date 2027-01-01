package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Trash
import com.local.filemanager.data.visibleFiles
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.Run
import com.local.filemanager.ui.browser.ShortField
import com.local.filemanager.ui.browser.Workshop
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

internal suspend fun Photo.write(
  changes: Map<String, String>, clear: Boolean, modified: Long? = null, gps: TrackPoint? = null,
): StorageItem {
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
    if (gps != null) {
      location.filterNot { it == Exif.TAG_XMP }.forEach { editor.setAttribute(it, null) }
      editor.setLatLong(gps.latitude, gps.longitude)
    }
    changes.forEach { (key, value) -> editor.setAttribute(key, value.ifBlank { null }) }
    editor.saveAttributes()
    if (modified != null) check(stage.setLastModified(modified) && stage.lastModified() == modified)
    val copy = Photo(stage)
    check(copy.type == type && copy.width == width && copy.height == height)
    val verified = checkNotNull(copy.exif)
    if (gps != null) {
      val actual = checkNotNull(verified.latLong)
      check(kotlin.math.abs(actual[0] - gps.latitude) < 0.00001 && kotlin.math.abs(actual[1] - gps.longitude) < 0.00001)
    }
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

private val cameraDates = listOf(Exif.TAG_DATETIME_ORIGINAL, Exif.TAG_DATETIME_DIGITIZED, Exif.TAG_DATETIME)
private val clock = Regex("""([+−-]?)(\d{1,6}):([0-5]\d):([0-5]\d)""")

private suspend fun FileRepository.correct(entry: FileEntry, seconds: Long, match: GeoMatch?): File {
  val source = File(entry.path)
  val before = mediaInput(entry)
  val modified = Math.addExact(source.lastModified(), seconds * 1000)
  require(modified >= 0)
  if (source.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp")) {
    val photo = Photo(source)
    val tags = cameraDates.mapNotNull { key ->
      val value = photo.exif?.getAttribute(key)?.trim() ?: return@mapNotNull null
      val shifted = LocalDateTime.parse(value, date).plusSeconds(seconds)
      require(shifted.year in 1..9999)
      key to shifted.format(date)
    }.toMap()
    if (tags.isNotEmpty()) {
      check(before.matches() && !TransferService.inUse(entry.path))
      check(match == null || match.source.matches())
      val saved = photo.write(tags, false, modified, match?.point)
      notifyFilesChanged(listOf(saved.path))
      TransferService.changed()
      return File(saved.path)
    }
  }
  check(match == null)
  return mediaCopy(checkNotNull(source.parentFile), source.name, { before.matches() && !TransferService.inUse(entry.path) }) { stage ->
    source.inputStream().use { input ->
      stage.outputStream().use { output ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
          currentCoroutineContext().ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          output.write(buffer, 0, n)
        }
      }
    }
    check(stage.length() == before.bytes && stage.setLastModified(modified) && stage.lastModified() == modified)
  }
}

@Composable
internal fun CameraClock(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val reveal = com.local.filemanager.ui.browser.LocalReveal.current
  var input by remember { mutableStateOf("+00:00:00") }
  var track by remember { mutableStateOf<Uri?>(null) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) track = it }
  var gap by remember { mutableStateOf("60") }
  var meters by remember { mutableStateOf("100") }
  var files by remember(input, track, gap, meters) { mutableStateOf<List<FileEntry>?>(null) }
  var matches by remember(input, track, gap, meters) { mutableStateOf<Map<String, GeoMatch>>(emptyMap()) }
  var consent by remember(files, matches) { mutableStateOf(false) }
  var result by remember { mutableStateOf<Pair<File?, List<String>>?>(null) }
  val valid = clock.matchEntire(input)
  val seconds = valid?.destructured?.let { (sign, hours, minutes, seconds) ->
    (hours.toLong() * 3600 + minutes.toLong() * 60 + seconds.toLong()) * if (sign == "-" || sign == "−") -1 else 1
  } ?: 0L
  Workshop(R.string.camera_clock, close) { work ->
    val done = result
    val photos = files
    val uri = track
    if (done != null && photos != null) {
      val attempted = if (uri == null) photos.size else matches.size
      Detail(stringResource(R.string.connected_partial, attempted - done.second.size, done.second.size))
      if (attempted < photos.size) Detail(stringResource(R.string.paste_skipped, photos.size - attempted))
      done.second.take(12).forEach { Detail(it) }
      val first = done.first
      if (first != null && reveal != null) Run(R.string.open_location) { close(); reveal(first.path) }
      Run(R.string.review_done, action = close)
      return@Workshop
    }
    Detail(stringResource(R.string.camera_help))
    ShortField(R.string.camera_offset, input) { input = it.take(13) }
    Detail(stringResource(R.string.camera_copies))
    PearlButton({ runCatching { picker.launch(arrayOf("*/*")) }.onFailure { work.failed = true } },
      Modifier.fillMaxWidth()) { Text("GPX · " + stringResource(R.string.file_import)) }
    val duration = gap.toLongOrNull() ?: 0L
    val distance = meters.toIntOrNull() ?: 0
    if (uri != null) {
      Detail(uri.lastPathSegment.orEmpty().substringAfterLast('/'))
      Detail(stringResource(R.string.media_gap))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EntryField(gap, { gap = it.take(5) }, Modifier.weight(1f), singleLine = true, label = { Text("Δt (s)") })
        EntryField(meters, { meters = it.take(5) }, Modifier.weight(1f), singleLine = true, label = { Text("Δd (m)") })
      }
      PearlButton({ track = null }) { Text(stringResource(R.string.rename_cancel) + " · GPX") }
    }
    val allowed = if (uri == null) seconds != 0L else duration in 1..86400 && distance in 1..99999
    if (photos == null) Run(R.string.sync_preview, valid != null && allowed) {
      work.run({
        val selected = entries.flatMap { entry ->
          if (!entry.isDirectory) listOf(entry) else visibleFiles(repo.root, File(entry.path)) { work.status = it }
            .filter { photoImage(it.name) || it.extension.lowercase() in com.local.filemanager.data.rawExtensions }
            .map { FileEntry(it.name, it.path, false, it.length(), it.lastModified()) }
        }.distinctBy { it.path }
        val points = uri?.let { checkNotNull(context.contentResolver.openInputStream(it)).use { stream -> stream.track() } }
        val found: Map<String, GeoMatch> = if (points == null) emptyMap() else buildMap {
          for (entry in selected) {
            currentCoroutineContext().ensureActive()
            work.status = entry.name
            val match = runCatching {
              repo.mediaInput(entry)
              Photo(File(entry.path)).match(points, seconds, duration, distance, date)
            }.getOrNull()
            if (match != null) put(entry.path, match)
          }
        }
        selected to found
      }) { files = it.first; matches = it.second }
    } else {
      Detail(stringResource(R.string.selected_count, if (uri == null) photos.size else matches.size))
      val format = java.text.DateFormat.getDateTimeInstance()
      photos.asSequence().filter { uri == null || it.path in matches }.take(3).forEach { photo ->
        Detail(photo.name + "\n" + format.format(java.util.Date(photo.lastModified)) + " → " +
          format.format(java.util.Date(photo.lastModified + seconds * 1000)))
      }
      if (uri != null) {
        Detail(stringResource(R.string.paste_skipped, photos.size - matches.size))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
          items(matches.values.toList()) { match ->
            val point = match.point
            Text(match.source.name + " · UTC" + match.zone + "\n" +
              String.format(LocalConfiguration.current.locales[0], "%.5f, %.5f · %+.1f s · %d m", point.latitude, point.longitude,
                match.seconds, match.distance), Modifier.padding(vertical = 5.dp))
          }
        }
        if (matches.isNotEmpty()) MediaSetting(R.string.media_gps, consent, { consent = it })
      }
      Run(R.string.editor_copy, photos.isNotEmpty() && (uri == null || consent && matches.isNotEmpty())) {
        work.run({
          val failed = mutableListOf<String>()
          var first: File? = null
          for (photo in photos) {
            currentCoroutineContext().ensureActive()
            work.status = photo.name
            try {
              val match = matches[photo.path]
              if (uri != null && match == null) continue
              val copy = repo.correct(photo, seconds, match)
              if (first == null) first = copy
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed.add(photo.name) }
          }
          first to failed
        }) { result = it }
      }
    }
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
