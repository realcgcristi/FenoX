package com.local.filemanager.data

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.R
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.viewer.viewable
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class Universal(
  private val context: Context,
  private val term: String,
  private val language: String?,
  private val remote: Boolean,
) {
  private val media = setOf("mp3", "m4a", "aac", "mp4", "m4v", "mkv", "webm", "ogg", "opus", "flac", "wav", "mov", "3gp")
  private val office = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
  private val tags = Tags.get(context).all.value.filter { it.name.contains(term, true) }
  private val pending = ArrayList<Candidate>()
  private var exhausted = false
  private var budget = 128L * 1024 * 1024
  private class Candidate(val hit: DriveHit, val local: StorageItem?, val other: LinkedItem?, val tag: String?)

  private fun accepts(name: String): Boolean {
    val type = name.substringAfterLast('.', "").lowercase()
    return type in media || type in office || type in setOf("vtt", "srt", "lrc") ||
      editable(name) || viewable(name) || Archives.suffix(name).isNotBlank()
  }

  fun collect(drive: String, file: StorageItem) {
    val tag = tags.firstOrNull { file.path in it.paths }?.name
    if (tag == null && (file.folder || !accepts(file.name))) return
    if (pending.size >= 30000) { exhausted = true; return }
    val hit = DriveHit(drive, file.path, Location.Local(File(file.parent)), file.name, file.folder, file.bytes, modified = file.modified)
    pending.add(Candidate(hit, file, null, tag))
  }

  fun collect(drive: String, path: String, folder: Location, item: LinkedItem) {
    if (item.folder || !remote && folder !is Location.Local || !accepts(item.name)) return
    if (pending.size >= 30000) { exhausted = true; return }
    pending.add(Candidate(DriveHit(drive, path, folder, item.id, false, item.bytes, modified = item.modified), null, item, null))
  }

  suspend fun search(add: (DriveHit) -> Unit, skip: (String, Int) -> Unit, report: () -> Unit) {
    if (exhausted) skip(context.getString(R.string.universal), R.string.search_truncated)
    val job = currentCoroutineContext()
    val reader = Recognition(context, language.orEmpty())
    pending.sortBy { entry ->
      when {
        entry.tag != null -> 0
        editable(entry.hit.path.substringAfterLast('/')) -> 1
        viewable(entry.hit.path) -> 3
        else -> 2
      }
    }
    reader.scan {
      for (entry in pending) {
        job.ensureActive()
        val hit = entry.hit
        var temporary: File? = null
        try {
          if (entry.tag != null) {
            add(hit.copy(excerpt = entry.tag))
            continue
          }
          val other = entry.other
          val file = when {
            other == null -> {
              check(entry.local?.matches() == true && !TransferService.inUse(hit.path))
              File(hit.path)
            }
            hit.location is Location.Local -> {
              hit.location.current(context, other)
              File(hit.location.directory, other.name)
            }
            else -> {
              val limit = minOf(16L * 1024 * 1024, budget)
              check(limit > 0 && other.bytes <= limit)
              val suffix = Archives.suffix(other.name).ifEmpty { "." + other.name.substringAfterLast('.').takeLast(12) }
              val scratch = File.createTempFile("search", suffix, context.cacheDir)
              temporary = scratch
              checkNotNull(hit.location).read(context, other) { input ->
                scratch.outputStream().use { output ->
                  val buffer = ByteArray(64 * 1024)
                  var size = 0L
                  while (true) {
                    job.ensureActive()
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - size + 1).toInt())
                    if (n < 0) break
                    budget -= n
                    size += n
                    check(n > 0 && size <= limit && (other.bytes < 0 || size <= other.bytes))
                    output.write(buffer, 0, n)
                  }
                  check(other.bytes < 0 || size == other.bytes)
                }
              }
              scratch
            }
          }
          if (other == null && file.extension.lowercase() in media) {
            val cue = FindIndex.speech(context, file, term).firstOrNull()
            if (cue != null) {
              add(hit.copy(excerpt = cue.time(cue.start, true) + " · " + cue.text, cue = cue))
              continue
            }
          }
          val match = inspect(file)
          if (match != null && entry.local?.matches() != false) add(hit.copy(excerpt = match))
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          skip(hit.drive + " · " + hit.path, R.string.skip_unreadable)
        } finally {
          temporary?.delete()
          report()
        }
      }
    }
  }

  private fun match(value: String?): String? {
    if (value == null) return null
    val start = value.indexOf(term, ignoreCase = true)
    if (start < 0) return null
    return value.substring(maxOf(0, start - 34), minOf(value.length, start + term.length + 82))
      .replace('\n', ' ').replace('\r', ' ').trim()
  }

  private suspend fun Recognition.Reader.inspect(file: File): String? {
    val type = file.extension.lowercase()
    val job = currentCoroutineContext()
    when {
      type in media -> {
        val reader = MediaMetadataRetriever()
        try {
          reader.setDataSource(file.path)
          for (key in listOf(MediaMetadataRetriever.METADATA_KEY_TITLE, MediaMetadataRetriever.METADATA_KEY_ARTIST,
              MediaMetadataRetriever.METADATA_KEY_ALBUM, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
              MediaMetadataRetriever.METADATA_KEY_GENRE, MediaMetadataRetriever.METADATA_KEY_COMPOSER,
              MediaMetadataRetriever.METADATA_KEY_YEAR)) match(reader.extractMetadata(key))?.let { return it }
        } finally { reader.release() }
      }
      type == "pdf" -> {
        PDFBoxResourceLoader.init(context)
        val memory = MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 128L * 1024 * 1024).setTempDir(context.cacheDir)
        PDDocument.load(file, memory).use { document ->
          if (!document.currentAccessPermission.canExtractContent()) return null
          val strip = PDFTextStripper()
          for (page in 1..document.numberOfPages) {
            job.ensureActive()
            strip.startPage = page
            strip.endPage = page
            val text = strip.getText(document)
            match(text)?.let { return "$page · $it" }
            if (language != null && text.isBlank()) match(read(file, page - 1).text)?.let { return "$page · $it" }
          }
        }
      }
      viewable(file.name) -> {
        val exif = runCatching { Exif(file) }.getOrNull()
        if (exif != null) for (key in listOf(Exif.TAG_ARTIST, Exif.TAG_COPYRIGHT, Exif.TAG_IMAGE_DESCRIPTION,
            Exif.TAG_DATETIME_ORIGINAL, Exif.TAG_MAKE, Exif.TAG_MODEL, Exif.TAG_LENS_MODEL, Exif.TAG_SOFTWARE)) {
          match(exif.getAttribute(key))?.let { return it }
        }
        if (language != null) return match(read(file, 0).text)
      }
      type in office -> ZipFile(file).use { archive ->
        var remaining = 8 * 1024 * 1024
        for (entry in archive.entries()) {
          job.ensureActive()
          val path = entry.name
          if (path !in setOf("content.xml", "word/document.xml", "xl/sharedStrings.xml") &&
              !((path.startsWith("ppt/slides/slide") || path.startsWith("xl/worksheets/sheet")) &&
                path.endsWith(".xml"))) continue
          check(entry.size in 0L..remaining.toLong())
          val bytes = ByteArray(entry.size.toInt())
          archive.getInputStream(entry).use { java.io.DataInputStream(it).readFully(bytes) }
          remaining -= bytes.size
          val xml = android.util.Xml.newPullParser()
          xml.setInput(bytes.inputStream(), null)
          while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (xml.eventType == org.xmlpull.v1.XmlPullParser.TEXT) match(xml.text)?.let { return it }
          }
        }
      }
      Archives.suffix(file.name).isNotEmpty() -> {
        val archive = Archives.read(file) { job.ensureActive() }
        archive.items.keys.firstOrNull { it.contains(term, true) }?.let { return it }
      }
      else -> return match(sourceText(file))
    }
    return null
  }
}
