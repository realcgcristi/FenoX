package com.local.filemanager.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Build
import android.os.Environment
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.data.rawExtensions
import com.local.filemanager.data.tagged
import com.local.filemanager.data.StorageItem
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal val LocalPhotos = staticCompositionLocalOf<List<FileEntry>?> { null }
private val photoRoot by lazy { Environment.getExternalStorageDirectory().path + "/" }

internal fun photoImage(name: String): Boolean {
  val type = name.substringAfterLast('.', "").lowercase()
  return type != "pdf" && type !in layered && type !in rawExtensions && viewable(name)
}

internal fun photoLocal(path: String) = path.startsWith(photoRoot) && "/." !in path &&
  "//" !in path && '\\' !in path && '\u0000' !in path &&
  !path.startsWith(photoRoot + "Android/data/", true) && !path.startsWith(photoRoot + "Android/obb/", true) &&
  !Trash.reserved(path) && !FileOperations.staging(path)

internal fun photoViewed(context: Context, path: String) {
  if (photoLocal(path)) SettingsStore.get(context).visit(path)
}

internal suspend fun neighboring(context: Context, current: FileEntry, source: List<FileEntry>?): List<FileEntry> {
  val file = File(current.path)
  val single = listOf(current)
  val settings = SettingsStore.get(context)
  if (!settings.recording || !photoImage(file.name)) return single
  val original = tagged(current.path) ?: return single
  val seen = HashSet<String>()
  val directories = HashMap<String, Boolean>()
  val photos = ArrayList<FileEntry>()
  val task = currentCoroutineContext()
  val readable = OsConstants.S_IRUSR or OsConstants.S_IRGRP or OsConstants.S_IROTH
  fun include(name: String, path: String) {
    task.ensureActive()
    if (!photoImage(name) || !photoLocal(path)) return
    val target = File(path)
    val parent = target.parentFile ?: return
    if (name != target.name || path != target.path || !seen.add(path)) return
    if (!directories.getOrPut(parent.path) {
        try { parent.canonicalFile == parent } catch (_: java.io.IOException) { false }
      }) return
    val stat = try { Os.lstat(path) } catch (_: android.system.ErrnoException) { return }
    if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_mode and readable == 0 ||
      stat.st_dev != original.st_dev || stat.st_nlink != 1L) return
    val millis = if (Build.VERSION.SDK_INT >= 27) stat.st_mtim.tv_nsec / 1_000_000L else 0L
    photos.add(FileEntry(name, path, false, stat.st_size, stat.st_mtime * 1000L + millis))
  }
  if (source != null) {
    for (item in source) {
      task.ensureActive()
      if (!item.isDirectory) include(item.name, item.path)
    }
  } else {
    val directory = file.parentFile ?: return single
    for (name in directory.list() ?: return single) include(name, "${directory.path}/$name")
    photos.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
  }
  if (!settings.recording || photos.none { it.path == current.path }) return single
  return photos
}

@Composable
internal fun photoSequence(path: String): List<FileEntry> {
  val context = LocalContext.current.applicationContext
  val source = LocalPhotos.current
  val current = remember(path) { FileEntry(File(path).name, path, false, 0, 0) }
  var photos by remember(path, source) { mutableStateOf(listOf(current)) }
  LaunchedEffect(path, source) {
    try {
      photos = withContext(Dispatchers.IO) { neighboring(context, current, source) }
    } catch (e: CancellationException) { throw e }
    catch (_: java.io.IOException) {}
    catch (_: SecurityException) {}
  }
  return photos
}

internal fun File.snapshot(): StorageItem =
  StorageItem(checkNotNull(parent), name, AnalysisCategory.Others, Os.lstat(path)).also { check(it.matches()) }

internal class Photo(file: File) {
  val original = file.snapshot()
  private val bounds = BitmapFactory.Options().apply {
    inJustDecodeBounds = true
    BitmapFactory.decodeFile(file.path, this)
    check(outWidth > 0 && outHeight > 0)
  }
  internal val exif = runCatching { Exif(file) }.getOrNull()
  private val degrees = exif?.rotationDegrees ?: 0
  private val flipped = exif?.isFlipped == true
  val width = if (degrees % 180 == 0) bounds.outWidth else bounds.outHeight
  val height = if (degrees % 180 == 0) bounds.outHeight else bounds.outWidth
  val dimensions = "$width × $height"
  val type = bounds.outMimeType?.substringAfter('/')?.uppercase().orEmpty()
  val editable = type in setOf("JPEG", "PNG", "WEBP") && exif != null
  val format = when {
    type == "JPEG" && degrees == 0 && !flipped -> "JPEG"
    type in setOf("JPEG", "PNG", "HEIC", "HEIF", "AVIF", "WEBP") -> "PNG"
    else -> null
  }

  private fun tag(key: String) = exif?.getAttribute(key)?.trim()?.take(160)?.takeIf { it.isNotBlank() }
  private fun number(key: String) = exif?.getAttributeDouble(key, 0.0)?.takeIf { it.isFinite() && it > 0 }
  val date = tag(Exif.TAG_DATETIME_ORIGINAL) ?: tag(Exif.TAG_DATETIME)
  val camera = listOfNotNull(tag(Exif.TAG_MAKE), tag(Exif.TAG_MODEL)).distinct().joinToString(" ")
  val lens = tag(Exif.TAG_LENS_MODEL)
  val settings = listOfNotNull(
    number(Exif.TAG_FOCAL_LENGTH)?.let { "${it.toString().removeSuffix(".0")} mm" },
    number(Exif.TAG_F_NUMBER)?.let { "ƒ/$it" },
    number(Exif.TAG_EXPOSURE_TIME)?.let { if (it < 0.5) "1/${(1 / it).roundToInt()} s" else "$it s" },
    tag(Exif.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
  ).joinToString("  ·  ")
  val gps = exif?.latLong?.joinToString(", ") { "%.6f°".format(it) }
  val software = tag(Exif.TAG_SOFTWARE)

  suspend fun save(): StorageItem {
    check(format != null && original.matches())
    val source = File(original.path)
    val folder = checkNotNull(source.parentFile)
    val stage = File.createTempFile(".fenox-", ".part", folder)
    try {
      stage.outputStream().use { output ->
        if (format == "JPEG") jpeg(source, DataOutputStream(output.buffered())) else png(source, output)
        output.fd.sync()
      }
      val name = if (format == "JPEG" && source.extension.lowercase() in setOf("jpg", "jpeg")) source.name
        else source.nameWithoutExtension + if (format == "JPEG") ".jpg" else ".png"
      val target = FileOperations.uniqueDestination(folder, name, false)
      currentCoroutineContext().ensureActive()
      check(original.matches() && target.createNewFile())
      if (!stage.renameTo(target)) {
        target.delete()
        error("rename")
      }
      return target.snapshot()
    } finally {
      stage.delete()
    }
  }

  fun decode(source: File, w: Int, h: Int): Bitmap {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
        check(!info.isAnimated)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        if (width != w || height != h) decoder.setTargetSize(w, h)
      }
    } else {
      check(type != "WEBP" || !source.animatedWebp())
      val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(width, height) / inSampleSize / 2 >= maxOf(w, h)) inSampleSize *= 2
      }
      val raw = checkNotNull(BitmapFactory.decodeFile(source.path, options))
      val matrix = Matrix().apply {
        if (flipped) postScale(-1f, 1f)
        postRotate(degrees.toFloat())
      }
      Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, false).also { if (it !== raw) raw.recycle() }
    }
  }

  private fun png(source: File, output: OutputStream) {
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    check(width.toLong() * height <= Runtime.getRuntime().maxMemory() / if (modern) 8 else 12)
    val bitmap = decode(source, width, height)
    try {
      check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
    } finally {
      bitmap.recycle()
    }
  }
}

internal fun File.animatedWebp(): Boolean = DataInputStream(inputStream()).use {
  val header = ByteArray(21)
  it.readFully(header)
  String(header, 12, 4, Charsets.US_ASCII) == "VP8X" && (header[20].toInt() and 2) != 0
}

// preserve JPEG scans and color profiles, dropping metadata even between progressive scans
private suspend fun jpeg(file: File, output: DataOutputStream) {
  val job = currentCoroutineContext()
  DataInputStream(file.inputStream().buffered(65536)).use { input ->
    check(input.readUnsignedShort() == 0xffd8)
    output.writeShort(0xffd8)
    val data = ByteArray(65536)
    var scan = false
    var started = false
    while (true) {
      job.ensureActive()
      if (scan) {
        var count = 0
        while (true) {
          val next = input.readUnsignedByte()
          if (next == 0xff) break
          data[count++] = next.toByte()
          if (count == data.size) {
            output.write(data)
            count = 0
            job.ensureActive()
          }
        }
        output.write(data, 0, count)
      } else check(input.readUnsignedByte() == 0xff)
      var marker = input.readUnsignedByte()
      while (marker == 0xff) marker = input.readUnsignedByte()
      if (marker == 0xd9) {
        check(started)
        output.writeShort(0xffd9)
        output.flush()
        return
      }
      if (scan && (marker == 0 || marker in 0xd0..0xd7)) {
        output.writeShort(0xff00 or marker)
        continue
      }
      check(marker in 0xc0..0xfe && marker !in 0xd0..0xd9)
      val length = input.readUnsignedShort() - 2
      check(length >= 0)
      input.readFully(data, 0, length)
      if (marker < 0xe0 ||
        marker == 0xe2 && length > 14 && String(data, 0, 12, Charsets.US_ASCII) == "ICC_PROFILE\u0000" ||
        marker == 0xee && length == 12 && String(data, 0, 5, Charsets.US_ASCII) == "Adobe"
      ) {
        output.writeShort(0xff00 or marker)
        output.writeShort(length + 2)
        output.write(data, 0, length)
      }
      scan = marker == 0xda
      started = started || scan
    }
  }
}
