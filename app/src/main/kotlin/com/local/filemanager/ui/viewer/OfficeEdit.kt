package com.local.filemanager.ui.viewer

import android.util.Xml
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlinx.coroutines.*
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xmlpull.v1.XmlPullParser

internal val officeTypes = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
private const val tableNs = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
private const val office = "urn:oasis:names:tc:opendocument:xmlns:office:1.0"
private const val space = "http://www.w3.org/XML/1998/namespace"

private fun ZipFile.xmlPart(name: String): Document {
  val entry = checkNotNull(getEntry(name))
  bound(entry.size in 1..3145728L)
  val data = ByteArray(entry.size.toInt())
  getInputStream(entry).use { stream ->
    java.io.DataInputStream(stream).readFully(data)
    require(stream.read() == -1)
  }
  val xml = data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
  require(!xml.contains("<!DOCTYPE", true))
  val reader = Xml.newPullParser()
  reader.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  reader.setInput(StringReader(xml))
  var nodes = 0
  while (reader.nextToken() != XmlPullParser.END_DOCUMENT) {
    nodes += 1 + maxOf(0, reader.attributeCount)
    bound(reader.depth <= 96 && nodes <= 100000)
  }
  val parser = DocumentBuilderFactory.newInstance().apply {
    isNamespaceAware = true
    isExpandEntityReferences = false
  }.newDocumentBuilder()
  parser.setEntityResolver { _, _ -> error("external entity") }
  return parser.parse(InputSource(StringReader(xml)))
}

private fun Element.elements(tag: String): List<Element> {
  val nodes = getElementsByTagNameNS("*", tag)
  return List(nodes.length) { nodes.item(it) as Element }
}

private data class RunEdit(val label: String, val text: String, val apply: (String) -> Unit)
private class OfficeDraft(val xml: Document, val edits: List<RunEdit>)

private fun Publication.draft(page: Folio): OfficeDraft = ZipFile(file).use { zip ->
  require(stamp(file.path) == version)
  bound(zip.size() <= 8192)
  var total = 0L
  for (entry in zip.entries()) {
    val part = entry.name.lowercase()
    require(!part.startsWith("_xmlsignatures/") && !(part.startsWith("meta-inf/") && part.endsWith("signatures.xml")))
    bound(entry.size in 0..(96L shl 20))
    total += entry.size
    bound(total <= (96L shl 20))
  }
  val xml = zip.xmlPart(page.path)
  val root = xml.documentElement
  val edits = mutableListOf<RunEdit>()
  fun add(value: String, label: String = "", change: (String) -> Unit) {
    if (value.isBlank() || value.length > 32767) return
    bound(edits.size < 12000)
    edits.add(RunEdit(label.ifEmpty { (edits.size + 1).toString() }, value, change))
  }
  when (type) {
    "xlsx" -> {
      val shared by lazy { zip.xmlPart("xl/sharedStrings.xml").documentElement.elements("si").map { it.textContent } }
      for (cell in root.elements("c")) {
        if (cell.elements("f").isNotEmpty()) continue
        val label = cell.getAttribute("r")
        val tag = cell.getAttribute("t")
        val content = cell.elements("v").firstOrNull()
        val value = when (tag) {
          "s" -> shared[content?.textContent?.toIntOrNull() ?: continue]
          "inlineStr" -> cell.elements("is").firstOrNull()?.textContent ?: continue
          "str", "n", "" -> content?.textContent ?: continue
          else -> continue
        }
        add(value, label) { replacement ->
          if ((tag == "" || tag == "n") && replacement.toDoubleOrNull()?.isFinite() == true) {
            checkNotNull(content).textContent = replacement
          } else {
            val prefix = cell.prefix?.let { it + ":" }.orEmpty()
            val inline = xml.createElementNS(cell.namespaceURI, prefix + "is")
            val text = xml.createElementNS(cell.namespaceURI, prefix + "t")
            text.setAttributeNS(space, "xml:space", "preserve")
            text.textContent = replacement
            inline.appendChild(text)
            val old = if (tag == "inlineStr") cell.elements("is").first() else checkNotNull(content)
            cell.replaceChild(inline, old)
            cell.setAttribute("t", "inlineStr")
          }
        }
      }
    }
    "docx", "pptx" -> for (text in root.elements("t")) {
      if (text.namespaceURI?.let { "wordprocessingml" in it || "drawingml" in it } != true) continue
      add(text.textContent) {
        text.setAttributeNS(space, "xml:space", "preserve")
        text.textContent = it
      }
    }
    else -> {
      val part = when (type) {
        "ods" -> root.elements("table")[page.index]
        "odp" -> root.elements("page")[page.index]
        else -> root
      }
      fun scan(node: Node, inside: Boolean) {
        val paragraph = inside || node.localName == "p" || node.localName == "h"
        if (node is Element && node.localName == "table-cell" &&
          (node.hasAttributeNS(tableNs, "formula") || node.hasAttributeNS(office, "string-value") ||
            node.getAttributeNS(office, "value-type").orEmpty() !in setOf("", "string"))) return
        if (paragraph && node.nodeType == Node.TEXT_NODE) add(node.nodeValue) { node.nodeValue = it }
        var child = node.firstChild
        while (child != null) {
          scan(child, paragraph)
          child = child.nextSibling
        }
      }
      scan(part, false)
    }
  }
  OfficeDraft(xml, edits)
}

private fun Document.invalidate(): Boolean {
  val root = documentElement
  val formulas = root.elements("f").filter { it.parentNode.localName == "c" && it.namespaceURI == root.namespaceURI }
  for (formula in formulas) {
    val cell = formula.parentNode as Element
    // a spilled range can contain cached values in cells without a formula
    require(formula.getAttribute("t") !in setOf("array", "dataTable") || ':' !in formula.getAttribute("ref").orEmpty())
    cell.elements("v").filter { it.parentNode == cell }.forEach { cell.removeChild(it) }
  }
  return formulas.isNotEmpty()
}

private fun Document.recalculate() {
  val root = documentElement
  val calc = root.elements("calcPr").firstOrNull { it.parentNode == root } ?: run {
    val prefix = root.prefix?.let { it + ":" }.orEmpty()
    val node = createElementNS(root.namespaceURI, prefix + "calcPr")
    val before = setOf("fileVersion", "fileSharing", "workbookPr", "workbookProtection", "bookViews", "sheets",
      "functionGroups", "externalReferences", "definedNames")
    val next = generateSequence(root.firstChild) { it.nextSibling }
      .firstOrNull { it is Element && it.localName !in before }
    root.insertBefore(node, next)
    node
  }
  calc.setAttribute("fullCalcOnLoad", "1")
  calc.setAttribute("forceFullCalc", "1")
  calc.setAttribute("calcCompleted", "0")
}

private fun Document.invalidateOds() {
  for (cell in documentElement.elements("table-cell")) {
    if (!cell.hasAttributeNS(tableNs, "formula")) continue
    for (name in listOf("number-matrix-columns-spanned", "number-matrix-rows-spanned")) {
      require((cell.getAttributeNS(tableNs, name)?.toIntOrNull() ?: 1) == 1)
    }
    for (name in listOf("value", "value-type", "string-value", "boolean-value", "date-value", "time-value", "currency")) {
      if (cell.hasAttributeNS(office, name)) cell.removeAttributeNS(office, name)
    }
    val extension = "urn:org:documentfoundation:names:experimental:calc:xmlns:calcext:1.0"
    if (cell.hasAttributeNS(extension, "value-type")) cell.removeAttributeNS(extension, "value-type")
    cell.elements("p").filter { it.parentNode == cell }.forEach { cell.removeChild(it) }
  }
}

private fun Document.writeTo(writer: ZipOutputStream) {
  val stream = ByteArrayOutputStream()
  TransformerFactory.newInstance().newTransformer().transform(DOMSource(this), StreamResult(stream))
  bound(stream.size() <= 3145728)
  stream.writeTo(writer)
}

internal suspend fun Publication.update(
  repo: FileRepository, page: Folio, changes: Map<Int, String>,
): File {
  val input = file.snapshot()
  val draft = draft(page)
  val job = currentCoroutineContext()
  for ((index, text) in changes) draft.edits[index].apply(text)
  if (type == "ods") draft.xml.invalidateOds()
  return repo.mediaCopy(checkNotNull(file.parentFile), file.name, { input.matches() && stamp(file.path) == version }) { target ->
    ZipFile(file).use { archive ->
      val sheets = if (type == "xlsx") DocumentInput(archive, job.job).worksheets() + page.path else emptySet()
      ZipOutputStream(target.outputStream().buffered()).use { writer ->
        val buffer = ByteArray(65536)
        for (entry in archive.entries()) {
          job.ensureActive()
          val replacement = when {
            entry.name in sheets -> {
              val edited = entry.name == page.path
              val sheet = if (edited) draft.xml else archive.xmlPart(entry.name)
              if (sheet.invalidate() || edited) sheet else null
            }
            type == "xlsx" && entry.name == "xl/workbook.xml" -> archive.xmlPart(entry.name).apply { recalculate() }
            entry.name == page.path -> draft.xml
            else -> null
          }
          val copy = if (replacement == null && entry.method == ZipEntry.STORED) ZipEntry(entry)
            else ZipEntry(entry.name).apply { time = entry.time }
          writer.putNextEntry(copy)
          if (replacement != null) replacement.writeTo(writer)
          else archive.getInputStream(entry).use { source ->
            var remaining = entry.size
            while (true) {
              job.ensureActive()
              val count = source.read(buffer)
              if (count < 0) break
              remaining -= count
              bound(remaining >= 0)
              writer.write(buffer, 0, count)
            }
            require(remaining == 0L)
          }
          writer.closeEntry()
        }
      }
    }
    ZipFile(target).use { it.xmlPart(page.path) }
  }
}

@Composable
internal fun OfficeEdit(book: Publication, page: Folio, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  var fields by remember(page) { mutableStateOf<List<Pair<String, String>>?>(null) }
  var failure by remember { mutableIntStateOf(0) }
  val changes = remember(page) { mutableStateMapOf<Int, String>() }
  var filter by remember { mutableStateOf("") }
  var confirm by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  LaunchedEffect(page) {
    try {
      fields = withContext(documentWork) { book.draft(page).edits.map { it.label to it.text } }
    } catch (e: CancellationException) { throw e }
    catch (_: DocumentLimit) { failure = R.string.document_limit }
    catch (_: Exception) { failure = R.string.editor_read }
  }
  fun leave() { if (changes.isEmpty()) close() else confirm = true }
  Workshop(R.string.luna_edit, ::leave) { work ->
    val available = fields
    val result = saved
    when {
      result != null -> Detail(stringResource(R.string.editor_saved, result.name))
      failure != 0 -> Detail(stringResource(failure))
      available == null -> LoadingBar(Modifier.fillMaxWidth())
      available.isEmpty() -> Detail(stringResource(R.string.editor_read))
      else -> {
        Detail(page.title.ifBlank { book.file.name })
        if (book.table) Detail(stringResource(R.string.media_recalculate))
        ShortField(R.string.search, filter) { filter = it }
        val visible = remember(available, filter) {
          available.indices.filter { available[it].second.contains(filter, true) || available[it].first.contains(filter, true) }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
          items(visible, key = { it }) { index ->
            val (name, original) = available[index]
            EntryField(changes[index] ?: original, { text ->
              if (text == original) changes.remove(index)
              else if (text.length <= 32767) changes[index] = text
            }, Modifier.fillMaxWidth().padding(vertical = 3.dp), label = { Text(name) })
          }
        }
        Run(R.string.editor_copy, changes.isNotEmpty()) {
          val snapshot = changes.toMap()
          work.run({ book.update(FileRepository(app), page, snapshot) }) {
            changes.clear()
            saved = it
          }
        }
      }
    }
    PearlButton(::leave, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
  if (confirm) WindowPrompt({ confirm = false }, title = { Text(stringResource(R.string.editor_unsaved)) },
    confirmButton = { ActionButton(close) { Text(stringResource(R.string.editor_discard)) } },
    dismissButton = { PearlButton({ confirm = false }) { Text(stringResource(R.string.rename_cancel)) } })
}
