package com.local.filemanager.data

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.R
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.viewer.DocumentInput
import com.local.filemanager.ui.viewer.styles
import com.local.filemanager.ui.viewer.viewable
import com.local.filemanager.ui.viewer.workbook
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageTree
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job

private class SearchPages(private val task: kotlinx.coroutines.Job) : PDFTextStripper() {
  private lateinit var current: PDPage

  fun text(source: PDDocument, page: PDPage): String {
    if (!page.hasContents()) return ""
    current = page
    // processPage uses zero until the default tree walker increments its counter
    startPage = 0
    return getText(source)
  }

  override fun processPages(pages: PDPageTree) {
    processPage(current)
  }

  override fun writeString(word: String, positions: MutableList<TextPosition>) {
    task.ensureActive()
    super.writeString(word, positions)
  }
}

internal fun String.folded() = buildString(length) {
    for (letter in this@folded) append(when (letter.lowercaseChar()) {
      'ă', 'â' -> 'a'
      'î' -> 'i'
      'ș', 'ş' -> 's'
      'ț', 'ţ' -> 't'
      else -> letter
    })
  }

internal class Universal(
  private val context: Context,
  private val term: String,
  private val language: String?,
  private val remote: Boolean,
  val names: Boolean = true,
  private val documents: Boolean = true,
  private val transcripts: Boolean = true,
) {
  private val media = setOf("mp3", "m4a", "aac", "mp4", "m4v", "mkv", "webm", "ogg", "opus", "flac", "wav", "mov", "3gp")
  private val captions = setOf("srt", "vtt")
  private val office = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
  private val tags = if (documents) Tags.get(context).all.value.filter { it.name.contains(term, true) } else emptyList()
  private val ticket = FindIndex.token(context)
  private val plan = IndexPlan.read(context)
  private val included = plan.filter(FindIndex.local)
  private val pending = ArrayList<Candidate>()
  private var exhausted = false
  private var budget = 128L * 1024 * 1024
  private class Candidate(val hit: DriveHit, val local: StorageItem?, val other: LinkedItem?, val tag: String?)

  private fun accepts(name: String, local: Boolean): Boolean {
    val type = name.substringAfterLast('.', "").lowercase()
    if (type in captions && local && transcripts) return true
    if (type in media) return documents || transcripts && local
    if (type == "pdf" || viewable(name)) return documents || language != null
    return documents && (type in office || type in setOf("vtt", "srt", "lrc") ||
      editable(name) || Archives.suffix(name).isNotBlank())
  }

  fun collect(drive: String, file: StorageItem) {
    val tag = tags.firstOrNull { file.path in it.paths }?.name
    if (tag == null && (file.folder || !accepts(file.name, true))) return
    if (pending.size >= 30000) { exhausted = true; return }
    val hit = DriveHit(drive, file.path, Location.Local(File(file.parent)), file.name, file.folder, file.bytes, modified = file.modified)
    pending.add(Candidate(hit, file, null, tag))
  }

  fun collect(drive: String, path: String, folder: Location, item: LinkedItem) {
    if (item.folder || !remote && folder !is Location.Local || !accepts(item.name, false)) return
    if (pending.size >= 30000) { exhausted = true; return }
    pending.add(Candidate(DriveHit(drive, path, folder, item.id, false, item.bytes, modified = item.modified), null, item, null))
  }

  suspend fun search(add: (DriveHit) -> Unit, skip: (String, Int) -> Unit, report: () -> Unit) {
    if (exhausted) skip(context.getString(R.string.universal), R.string.search_truncated)
    val job = currentCoroutineContext()
    val reader = Recognition(context, language.orEmpty())
    val priority = if (ticket != null && plan.local && plan.folders.isNotEmpty())
      FindIndex.priority(context, term) else emptySet()
    fun Candidate.stem() = hit.path.substringBeforeLast('/') to hit.path.substringAfterLast('/').substringBeforeLast('.').lowercase()
    val playable = if (transcripts) pending.filter { it.local != null && it.hit.path.substringAfterLast('.').lowercase() in media }
      .groupBy { it.stem() } else emptyMap()
    pending.sortBy { entry ->
      when {
        entry.hit.path in priority -> -1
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
          if (entry.tag != null && (hit.folder || !accepts(hit.path.substringAfterLast('/'), true))) {
            add(hit.copy(excerpt = entry.tag, reason = R.string.tags))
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
          val revision = if (other == null) checkNotNull(version(file)) else null
          val candidate = hit.copy(version = revision, linked = other)
          if (transcripts && other == null) {
            val sidecar = file.extension.lowercase() in captions
            val video = if (!sidecar) null else {
              val (parent, stem) = entry.stem()
              generateSequence(stem) { it.substringBeforeLast('.', "").ifEmpty { null } }.take(3)
                .filter { com.local.filemanager.data.sidecar(it, file.name) }
                .mapNotNull { playable[parent to it] }.firstOrNull()?.singleOrNull()
            }
            val target = video?.let { File(it.hit.path) } ?: file
            val source = if (video != null) video.hit.copy(version = version(target)) else candidate
            val cues = when {
              video != null && video.local?.matches() == true && source.version != null && !TransferService.inUse(target.path) ->
                try { subtitles(file).filter { it.text.contains(term, true) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { emptyList() }
              file.extension.lowercase() in media -> FindIndex.speech(context, file, term)
              else -> emptyList()
            }
            if (cues.isNotEmpty()) {
              check(version(file) == revision && version(target) == source.version)
              val subtitle = file.name.takeIf { video != null }
              val track = subtitle ?: cues.first().track?.let { context.getString(R.string.video_track, it.number + 1) }
              val prefix = track?.plus(" · ").orEmpty()
              for (cue in cues) {
                job.ensureActive()
                val line = if (subtitle == null) cue else cue.copy(sidecar = subtitle)
                add(source.copy(excerpt = prefix + cue.time(cue.start, true) + " · " + cue.text,
                  cue = line, reason = R.string.search_transcripts))
              }
              continue
            }
            if (sidecar && !documents) continue
          }
          val match = inspect(file, candidate) { count ->
            skip(hit.drive + " · " + hit.path + " · " + count, R.string.search_truncated)
          } ?: entry.tag?.let { candidate.copy(excerpt = it, reason = R.string.tags) }
          if (match != null && entry.local?.matches() != false && (revision == null || version(file) == revision)) add(match)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          if (entry.tag != null && entry.local?.matches() == true)
            add(hit.copy(excerpt = entry.tag, reason = R.string.tags))
          skip(hit.drive + " · " + hit.path, R.string.skip_unreadable)
        } finally {
          releasePdf()
          temporary?.delete()
          report()
        }
      }
    }
  }

  private fun match(value: String?, ocr: Boolean = false): String? {
    if (value == null) return null
    val start = if (ocr) value.folded().indexOf(term.folded(), ignoreCase = true) else value.indexOf(term, ignoreCase = true)
    if (start < 0) return null
    return value.substring(maxOf(0, start - 34), minOf(value.length, start + term.length + 82))
      .replace('\n', ' ').replace('\r', ' ').trim()
  }

  private suspend fun Recognition.Reader.inspect(file: File, hit: DriveHit, partial: (Int) -> Unit): DriveHit? {
    val type = file.extension.lowercase()
    val job = currentCoroutineContext()
    val keep = ticket?.takeIf {
      hit.version != null && plan.local && plan.folders.any { root -> file.path.startsWith("$root/") } && included(file.path)
    }
    suspend fun extract(kind: String, page: Int, block: suspend () -> String) =
      FindIndex.extract(context, keep, file, hit.version, kind, page, block)
    when {
      type in media -> {
        if (!documents) return null
        val reader = MediaMetadataRetriever()
        try {
          reader.setDataSource(file.path)
          for (key in listOf(MediaMetadataRetriever.METADATA_KEY_TITLE, MediaMetadataRetriever.METADATA_KEY_ARTIST,
              MediaMetadataRetriever.METADATA_KEY_ALBUM, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
              MediaMetadataRetriever.METADATA_KEY_GENRE, MediaMetadataRetriever.METADATA_KEY_COMPOSER,
              MediaMetadataRetriever.METADATA_KEY_YEAR)) match(reader.extractMetadata(key))?.let {
            return hit.copy(excerpt = it, reason = R.string.metadata_inspector)
          }
        } finally { reader.release() }
      }
      type == "pdf" -> {
        PDFBoxResourceLoader.init(context)
        val memory = MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 128L * 1024 * 1024).setTempDir(context.cacheDir)
        PDDocument.load(file, memory).use { document ->
          if (!document.currentAccessPermission.canExtractContent()) return null
          val strip = if (documents) SearchPages(job.job) else null
          for ((index, item) in document.pages.withIndex()) {
            job.ensureActive()
            val page = index + 1
            val text = if (strip != null) extract("pdf", page) { strip.text(document, item) } else ""
            if (documents) match(text)?.let {
              return hit.copy(excerpt = it, reason = R.string.search_contents, page = page - 1, pages = document.numberOfPages)
            }
            if (language != null) match(extract("ocr:$language", page) { read(file, page - 1).text }, ocr = true)?.let {
              return hit.copy(excerpt = it, reason = R.string.ocr_search, page = page - 1, pages = document.numberOfPages)
            }
          }
        }
      }
      viewable(file.name) -> {
        if (language != null) match(extract("ocr:$language", 0) { read(file, 0).text }, ocr = true)?.let {
          return hit.copy(excerpt = it, reason = R.string.ocr_search, page = 0)
        }
        val exif = if (documents) runCatching { Exif(file) }.getOrNull() else null
        if (exif != null) for (key in listOf(Exif.TAG_ARTIST, Exif.TAG_COPYRIGHT, Exif.TAG_IMAGE_DESCRIPTION,
            Exif.TAG_DATETIME_ORIGINAL, Exif.TAG_MAKE, Exif.TAG_MODEL, Exif.TAG_LENS_MODEL, Exif.TAG_SOFTWARE)) {
          match(exif.getAttribute(key))?.let { return hit.copy(excerpt = it, reason = R.string.image_metadata) }
        }
      }
      type == "xlsx" -> ZipFile(file).use { archive ->
        val input = DocumentInput(archive, job.job)
        val data = input.styles()
        val sheets = input.worksheets()
        check(sheets.isNotEmpty())
        for (sheet in sheets) {
          job.ensureActive()
          var found: String? = null
          input.workbook(sheet, data) { cell ->
            if (found == null) found = match(cell)
          }
          found?.let { return hit.copy(excerpt = it, reason = R.string.cat_documents) }
        }
      }
      type in office -> ZipFile(file).use { archive ->
        var remaining = 8 * 1024 * 1024
        for (entry in archive.entries()) {
          job.ensureActive()
          val path = entry.name
          if (path !in setOf("content.xml", "word/document.xml") &&
              !(path.startsWith("ppt/slides/slide") && path.endsWith(".xml"))) continue
          check(entry.size in 0L..remaining.toLong())
          val bytes = ByteArray(entry.size.toInt())
          archive.getInputStream(entry).use { java.io.DataInputStream(it).readFully(bytes) }
          remaining -= bytes.size
          val xml = android.util.Xml.newPullParser()
          xml.setInput(bytes.inputStream(), null)
          val paragraph = StringBuilder()
          while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            job.ensureActive()
            when (xml.eventType) {
              org.xmlpull.v1.XmlPullParser.TEXT -> if (!xml.isWhitespace || xml.text == " ") paragraph.append(xml.text)
              org.xmlpull.v1.XmlPullParser.START_TAG -> if (xml.name == "tab" || xml.name == "br") paragraph.append(' ')
              org.xmlpull.v1.XmlPullParser.END_TAG -> when (xml.name) {
                "p", "si", "c", "table-cell", "h", "v" -> {
                  match(paragraph.toString())?.let { return hit.copy(excerpt = it, reason = R.string.cat_documents) }
                  paragraph.clear()
                }
              }
            }
          }
          match(paragraph.toString())?.let { return hit.copy(excerpt = it, reason = R.string.cat_documents) }
        }
      }
      Archives.suffix(file.name).isNotEmpty() -> {
        val archive = Archives.read(file) { job.ensureActive() }
        val name = archive.items.keys.firstOrNull { it.contains(term, true) }
        val found = Archives.search(archive, term, partial) { job.ensureActive() }
        val member = found?.first ?: name ?: return null
        return hit.copy(excerpt = found?.second ?: member, reason = R.string.cat_archives,
          member = member.takeIf { hit.linked == null })
      }
      else -> {
        val text = extract("text", 0) { sourceText(file) }
        val excerpt = match(text) ?: return null
        val at = text.indexOf(term, ignoreCase = true)
        var line = 1
        for (i in 0 until at) if (text[i] == '\n') line++
        return hit.copy(excerpt = excerpt, reason = R.string.search_contents, line = line)
      }
    }
    return null
  }
}
