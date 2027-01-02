package com.local.filemanager.ui.browser

import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val camera = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss", Locale.ROOT)

internal fun taken(tags: Exif): Long? {
  val text = tags.getAttribute(Exif.TAG_DATETIME_ORIGINAL)?.trim() ?: return null
  val time = LocalDateTime.parse(text, camera)
  val offset = tags.getAttribute(Exif.TAG_OFFSET_TIME_ORIGINAL)?.trim()?.let { ZoneOffset.of(it) }
    ?: ZoneId.systemDefault().rules.getOffset(time)
  val millis = tags.getAttribute(Exif.TAG_SUBSEC_TIME_ORIGINAL)?.take(3)?.padEnd(3, '0')?.toIntOrNull() ?: 0
  return time.toInstant(offset).toEpochMilli() + millis
}

internal suspend fun measureRows(rows: List<FileEntry>, date: Boolean, hidden: Boolean, settings: SettingsStore): Map<String, Long> {
  val context = currentCoroutineContext()
  val values = mutableMapOf<String, Long>()
  for (row in rows) {
    context.ensureActive()
    if (date && (row.isDirectory || fileKindFor(row.name) != FileKind.Image) || !date && !row.isDirectory) continue
    try {
      val file = File(row.path)
      if (settings.omitted(row.path) || file.canonicalFile != file) continue
      if (date) {
        taken(Exif(file))?.let { values[row.path] = it }
        continue
      }
      val queue = ArrayDeque<File>()
      queue.add(file)
      var total = 0L
      while (queue.isNotEmpty()) {
        context.ensureActive()
        val children = queue.removeLast().listFiles() ?: throw java.io.IOException()
        for (child in children) {
          context.ensureActive()
          if (!hidden && child.name.startsWith('.') || settings.omitted(child.path) || FileOperations.staging(child.path)) continue
          val stat = android.system.Os.lstat(child.path)
          if (android.system.OsConstants.S_ISDIR(stat.st_mode)) queue.add(child)
          else if (android.system.OsConstants.S_ISREG(stat.st_mode)) total += stat.st_size
        }
      }
      values[row.path] = total
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) { continue }
  }
  return values
}
