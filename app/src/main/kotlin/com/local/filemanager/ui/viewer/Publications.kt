package com.local.filemanager.ui.viewer

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Xml
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.local.filemanager.data.Volumes
import com.local.filemanager.transfer.stamp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlin.math.max
import kotlinx.coroutines.*
import org.xmlpull.v1.XmlPullParser

private val supported = storyFormats + specimens + markupPages + setOf("epub", "cbz", "cbr", "docx", "xlsx", "pptx", "odt", "ods", "odp", "csv", "tsv")
private val images = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "avif", "heic", "heif")
internal fun readableDocument(name: String) = name.substringAfterLast('.', "").lowercase() in supported
internal class DocumentLimit : IOException()
internal fun bound(value: Boolean) { if (!value) throw DocumentLimit() }

internal class Folio(val path: String, val title: String, val index: Int = 0)
internal class Paragraph(val text: String = "", val heading: Boolean = false, val image: String? = null)
internal class DocumentPage(val text: List<Paragraph> = emptyList(), val rows: List<List<String>>? = null,
  val pending: Boolean = false)

private fun expand(size: Long, limit: Int, job: Job, read: (ByteArray) -> Int): ByteArray {
  bound(size in 0..limit.toLong())
  val stream = ByteArrayOutputStream(minOf(size.toInt(), 128 * 1024))
  val buffer = ByteArray(32 * 1024)
  while (true) {
    job.ensureActive()
    val count = read(buffer)
    if (count < 0) break
    bound(count > 0 && stream.size() + count <= size)
    stream.write(buffer, 0, count)
  }
  check(stream.size().toLong() == size)
  return stream.toByteArray()
}

internal fun XmlPullParser.attribute(key: String): String? {
  for (i in 0 until attributeCount) if (getAttributeName(i) == key) return getAttributeValue(i)
  return null
}

private fun resolve(source: String, link: String?): String? {
  if (link.isNullOrBlank() || link.length > 2048) return null
  val raw = Uri.decode(link.substringBefore('#').substringBefore('?'))
  if (raw.startsWith("//") || ':' in raw || '\\' in raw || raw.any(Char::isISOControl)) return null
  val pieces = mutableListOf<String>()
  if (!raw.startsWith('/')) pieces.addAll(source.split('/').dropLast(1))
  for (part in raw.split('/')) when (part) {
    "", "." -> Unit
    ".." -> if (pieces.isEmpty()) return null else pieces.removeAt(pieces.lastIndex)
    else -> pieces.add(part)
  }
  return pieces.joinToString("/").takeIf { it.isNotBlank() }
}

internal class DocumentInput(private val zip: ZipFile, private val job: Job) {
  private var size = 0L
  var pending = false
  fun exists(path: String) = zip.getEntry(path)?.isDirectory == false
  fun bytes(path: String, limit: Int = 12 * 1024 * 1024): ByteArray {
    val item = checkNotNull(zip.getEntry(path))
    size += item.size
    bound(size in 0..48L * 1024 * 1024)
    return zip.getInputStream(item).use { expand(item.size, limit, job, it::read) }
  }

  fun xml(path: String, visit: XmlPullParser.(Int) -> Unit) {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(bytes(path).inputStream(), null)
    var events = 0
    while (true) {
      val type = parser.nextToken()
      if (type == XmlPullParser.END_DOCUMENT) break
      if (++events % 1024 == 0) job.ensureActive()
      bound(parser.depth < 130 && events < 1500000 && parser.attributeCount < 256)
      if (type == XmlPullParser.DOCDECL) {
        require('[' !in parser.text.orEmpty())
        continue
      }
      parser.visit(type)
    }
  }

  fun worksheets() = relations("xl/workbook.xml", "worksheet").values.toSet()

  private fun relations(path: String, kind: String? = null): Map<String, String> {
    val table = mutableMapOf<String, String>()
    val rels = path.substringBeforeLast('/') + "/_rels/" + path.substringAfterLast('/') + ".rels"
    if (!exists(rels)) return table
    xml(rels) { type ->
      if (type == XmlPullParser.START_TAG && name == "Relationship" && attribute("TargetMode") != "External") {
        if (kind != null && attribute("Type")?.substringAfterLast('/') != kind) return@xml
        val target = resolve(path, attribute("Target")) ?: return@xml
        val id = attribute("Id") ?: return@xml
        bound(table.size < 10000)
        if (exists(target)) table[id] = target
      }
    }
    return table
  }

  private fun epub(): List<Folio> {
    var path: String? = null
    xml("META-INF/container.xml") { type ->
      if (type == XmlPullParser.START_TAG && name == "rootfile" && path == null) path = resolve("", attribute("full-path"))
    }
    val opf = checkNotNull(path)
    val ids = mutableMapOf<String, String>()
    val order = mutableListOf<String>()
    var navigation: String? = null
    var toc: String? = null
    xml(opf) { type ->
      if (type != XmlPullParser.START_TAG) return@xml
      when (name) {
        "item" -> {
          val id = attribute("id") ?: return@xml
          val href = resolve(opf, attribute("href")) ?: return@xml
          bound(ids.size < 12000 && href.length < 2048)
          ids[id] = href
          if ("nav" in attribute("properties").orEmpty().split(' ')) navigation = href
        }
        "spine" -> toc = attribute("toc")
        "itemref" -> {
          bound(order.size < 5000)
          attribute("idref")?.let(order::add)
        }
      }
    }
    val names = mutableMapOf<String, String>()
    val contents = navigation ?: ids[toc]
    if (contents != null && exists(contents)) {
      var title = StringBuilder()
      var reading = false
      var link: String? = null
      xml(contents) { type ->
        when (type) {
          XmlPullParser.START_TAG -> when (name) {
            "a", "navLabel" -> {
              title = StringBuilder()
              link = resolve(contents, attribute("href"))
              reading = true
            }
            "content" -> if (title.isNotBlank()) resolve(contents, attribute("src"))?.let { names.putIfAbsent(it, title.toString().trim()) }
          }
          XmlPullParser.TEXT -> if (reading && title.length < 512) title.append(text.take(512))
          XmlPullParser.END_TAG -> if (name == "a" || name == "navLabel") {
            if (title.isNotBlank()) link?.let { names.putIfAbsent(it, title.toString().trim()) }
            reading = false
          }
        }
      }
    }
    return order.map { id ->
      val page = checkNotNull(ids[id])
      require(exists(page))
      Folio(page, names[page].orEmpty())
    }
  }

  fun index(ext: String): List<Folio> = when (ext) {
    "epub" -> epub()
    "cbz" -> {
      val names = mutableListOf<String>()
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        if (!entry.isDirectory && isPicture(entry.name)) names.add(entry.name)
      }
      comicPages(names)
    }
    "docx" -> listOf(Folio("word/document.xml", ""))
    "odt" -> listOf(Folio("content.xml", ""))
    "ods", "odp" -> {
      val pages = mutableListOf<Folio>()
      xml("content.xml") { type ->
        if (type == XmlPullParser.START_TAG && name == (if (ext == "ods") "table" else "page")) {
          bound(pages.size < 2048)
          pages.add(Folio("content.xml", attribute("name").orEmpty().take(256), pages.size))
        }
      }
      pages
    }
    else -> {
      val path = if (ext == "xlsx") "xl/workbook.xml" else "ppt/presentation.xml"
      val ids = relations(path)
      val pages = mutableListOf<Folio>()
      xml(path) { type ->
        if (type == XmlPullParser.START_TAG && name == (if (ext == "xlsx") "sheet" else "sldId")) {
          val id = (0 until attributeCount).firstOrNull {
            getAttributeName(it) == "id" && getAttributeNamespace(it).contains("relationships")
          }?.let(::getAttributeValue) ?: return@xml
          if (attribute("state") in setOf("hidden", "veryHidden")) return@xml
          bound(pages.size < 2048)
          ids[id]?.let { pages.add(Folio(it, attribute("name").orEmpty().take(256))) }
        }
      }
      pages
    }
  }

  fun prose(page: Folio, ext: String): List<Paragraph> {
    val pages = mutableListOf<Paragraph>()
    val opendocument = ext == "odt" || ext == "odp"
    val epub = ext == "epub"
    val office = ext == "docx" || ext == "pptx"
    val media = if (office) relations(page.path) else emptyMap()
    var inPage = ext != "odp"
    var number = -1
    var inWord = false
    var inText = false
    var ignore = 0
    var heading = false
    val space = Regex("\\s+")
    val line = StringBuilder()
    var amount = 0
    fun flush() {
      val value = line.toString().trim()
      if (value.isNotEmpty()) pages.add(Paragraph(if (epub) value.replace(space, " ") else value, heading))
      line.setLength(0)
    }
    fun picture(source: String?) {
      if (source != null && exists(source) && isPicture(source)) {
        flush()
        pages.add(Paragraph(image = source))
      }
    }
    xml(page.path) { type ->
      if (ext == "odp" && name == "page") {
        if (type == XmlPullParser.START_TAG) inPage = ++number == page.index
        if (type == XmlPullParser.END_TAG) { flush(); inPage = false }
      }
      if (!inPage) return@xml
      if (ignore > 0) {
        if (type == XmlPullParser.END_TAG && depth == ignore) ignore = 0
        return@xml
      }
      bound(pages.size < 45000 && amount < 5000000 && line.length <= 512000)
      when (type) {
        XmlPullParser.START_TAG -> when (name) {
          "head", "script", "style", "del", "delText", "notes", "annotation", "binary-data" -> ignore = depth
          "p", "h", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "section", "div", "blockquote" -> {
            flush()
            heading = name.startsWith('h')
            inText = true
            if (name == "li") line.append("• ")
          }
          "pStyle" -> if (attribute("val")?.startsWith("Heading", ignoreCase = true) == true) heading = true
          "t" -> inWord = true
          "tab", "td" -> line.append("    ")
          "s" -> if (opendocument) line.append(" ".repeat((attribute("c")?.toIntOrNull() ?: 1).coerceIn(1, 64)))
          "br", "line-break" -> flush()
          "img", "image" -> picture(resolve(page.path, attribute("src") ?: attribute("href")))
          "blip", "imagedata" -> picture(media[attribute("embed") ?: attribute("id")])
        }
        XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> if (epub || inText && (opendocument || inWord)) {
          val chunk = text ?: if (name == "nbsp") " " else ""
          line.append(chunk)
          amount += chunk.length
          if (line.length >= 16000) flush()
        }
        XmlPullParser.END_TAG -> when (name) {
          "p", "h", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "section", "div", "blockquote" -> {
            flush()
            inText = false
            heading = false
          }
          "t" -> inWord = false
        }
      }
    }
    flush()
    return pages
  }
}
private fun isPicture(path: String) = path.substringAfterLast('.', "").lowercase() in images &&
  !path.startsWith("__MACOSX/") && !path.substringAfterLast('/').startsWith('.')

private fun order(a: String, b: String): Int {
  var i = 0
  var j = 0
  while (i < a.length && j < b.length) {
    val left = a[i].lowercaseChar()
    val right = b[j].lowercaseChar()
    if (left in '0'..'9' && right in '0'..'9') {
      val start = i
      val other = j
      while (i < a.length && a[i] in '0'..'9') i++
      while (j < b.length && b[j] in '0'..'9') j++
      val x = a.substring(start, i).trimStart('0')
      val y = b.substring(other, j).trimStart('0')
      if (x.length != y.length) return x.length - y.length
      if (x != y) return x.compareTo(y)
    } else {
      if (left != right) return left.compareTo(right)
      i++
      j++
    }
  }
  return (a.length - i) - (b.length - j)
}

private fun comicPages(names: List<String>): List<Folio> {
  bound(names.size <= 10000 && names.all { it.length <= 2048 })
  require(names.distinct().size == names.size)
  return names.sortedWith(::order).map { Folio(it, it.substringAfterLast('/')) }
}

private fun comic(archive: Volumes, job: Job, select: (String) -> Boolean): ByteArray? {
  var image: ByteArray? = null
  var files = 0
  archive.rar(null, 32L * 1024 * 1024, { job.ensureActive() }, { name, folder, _ ->
    bound(++files <= 12000 && name.length <= 2048)
    if (!folder && isPicture(name) && select(name)) name else null
  }) { _, length, _, read ->
    check(image == null)
    image = expand(length, 24 * 1024 * 1024, job, read)
  }
  archive.unchanged()
  return image
}

private fun File.checkVersion(version: String) {
  check(stamp(path) == version && canonicalFile == this && isFile)
}

private fun <T> File.openZip(job: Job, read: DocumentInput.() -> T) = ZipFile(this).use { archive ->
  bound(archive.size() <= 20000)
  DocumentInput(archive, job).read()
}

internal val documentWork = Dispatchers.IO.limitedParallelism(2)

internal class Publication(val file: File, val version: String, val pages: List<Folio>, private val rar: Volumes?,
  private val stories: List<DocumentPage>? = null) {
  val type = file.extension.lowercase()
  val comic = type == "cbr" || type == "cbz"
  val table = type in setOf("csv", "tsv", "xlsx", "ods")

  suspend fun read(index: Int, options: Delimited = Delimited(), preview: Boolean = false): DocumentPage = withContext(documentWork) {
    file.checkVersion(version)
    val part = pages[index]
    val job = currentCoroutineContext().job
    val result = when {
      stories != null -> stories[index]
      comic || isPicture(part.path) -> DocumentPage(listOf(Paragraph(image = part.path)))
      type == "csv" || type == "tsv" -> DocumentPage(rows = separated(file, type == "tsv", job, options, preview))
      else -> file.openZip(job) {
        when (type) {
          "xlsx" -> DocumentPage(rows = workbook(part.path), pending = pending)
          "ods" -> DocumentPage(rows = opendocument(part.index), pending = pending)
          else -> DocumentPage(prose(part, type))
        }
      }
    }
    file.checkVersion(version)
    result
  }

  suspend fun image(name: String): ImageBitmap = withContext(documentWork) {
    file.checkVersion(version)
    val job = currentCoroutineContext().job
    val data = if (rar != null) checkNotNull(comic(rar, job) { it == name }) else file.openZip(job) {
      bytes(name, 24 * 1024 * 1024)
    }
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, info)
    val edge = max(info.outWidth, info.outHeight)
    bound(info.outWidth > 0 && info.outHeight > 0 && edge <= 40000)
    val options = BitmapFactory.Options()
    val target = if (comic) 2304 else 1200
    while (edge / options.inSampleSize > target) options.inSampleSize *= 2
    job.ensureActive()
    checkNotNull(BitmapFactory.decodeByteArray(data, 0, data.size, options)).asImageBitmap()
  }
}

internal suspend fun publication(file: File) = withContext(documentWork) {
  require(readableDocument(file.name))
  val version = checkNotNull(stamp(file.path))
  file.checkVersion(version)
  val job = currentCoroutineContext().job
  val ext = file.extension.lowercase()
  val parts = if (ext == "cbr") Volumes(file) else null
  val stories = if (ext in storyFormats) file.stories(job) else null
  val pages = when {
    stories != null -> stories.map { Folio(file.name, it.text.firstOrNull { line -> line.heading }?.text.orEmpty().take(80)) }
    parts != null -> {
      val names = mutableListOf<String>()
      comic(parts, job) { names += it; false }
      comicPages(names)
    }
    ext == "csv" || ext == "tsv" -> listOf(Folio(file.name, ""))
    else -> file.openZip(job) { index(ext) }
  }
  check(pages.isNotEmpty())
  file.checkVersion(version)
  Publication(file, version, pages, parts, stories)
}
