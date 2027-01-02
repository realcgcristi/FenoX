package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFCloneUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.RandomAccessFile
import java.io.Serializable
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class PdfPage(val file: File, val index: Int, val turns: Int = 0) : Serializable
internal class SignedPdf : UnsupportedOperationException()

private typealias Overlay = (index: Int, width: Int, height: Int) -> Bitmap?

private fun scratch(context: Context): MemoryUsageSetting {
  PDFBoxResourceLoader.init(context.applicationContext)
  return MemoryUsageSetting.setupMixed(4L * 1024 * 1024).setTempDir(context.cacheDir)
}

private inline fun <T> read(file: File, memory: MemoryUsageSetting, block: (PDDocument) -> T): T {
  val source = try {
    PDDocument.load(file, memory)
  } catch (error: InvalidPasswordException) {
    throw UnsupportedOperationException(error)
  }
  return source.use {
    val form = it.documentCatalog.getAcroForm(null)
    if (it.signatureDictionaries.isNotEmpty()) throw SignedPdf()
    if (it.isEncrypted) throw UnsupportedOperationException()
    if (form != null) {
      if (form.hasXFA() || form.needAppearances) throw UnsupportedOperationException()
      for (field in form.fieldTree) {
        if (field.valueAsString.isNullOrEmpty()) continue
        for (widget in field.widgets) {
          if (widget.isHidden || widget.isInvisible || widget.isNoView) continue
          if (widget.normalAppearanceStream == null) throw UnsupportedOperationException()
        }
      }
    }
    check(it.numberOfPages > 0)
    block(it)
  }
}

internal suspend fun pdfCount(context: Context, file: File, forms: ((Boolean) -> Unit)? = null): Int = withContext(Dispatchers.IO) {
  read(file, scratch(context)) {
    forms?.invoke(!it.documentCatalog.getAcroForm(null)?.fields.isNullOrEmpty())
    it.numberOfPages
  }
}

private val pageKeys = listOf(
  COSName.CONTENTS, COSName.GROUP, COSName.USER_UNIT, COSName.BLEED_BOX, COSName.TRIM_BOX, COSName.ART_BOX,
)
private val links = listOf("P", "Parent", "Popup", "IRT", "Dest", "AA", "Kids").map(COSName::getPDFName)

private fun PDPage.copy(cloner: PDFCloneUtility, turns: Int): PDPage {
  val page = PDPage(mediaBox)
  page.cropBox = cropBox
  page.rotation = (rotation + turns * 90) % 360
  page.resources = resources
  for (key in pageKeys) page.cosObject.setItem(key, cosObject.getItem(key))

  // never follow a page's parent or an annotation link back into the original page tree
  val annotations = COSArray()
  for (annotation in this.annotations) {
    val item = COSDictionary(annotation.cosObject)
    for (key in links) item.removeItem(key)
    val action = item.getCOSDictionary(COSName.A)
    if (action?.getCOSName(COSName.S) == COSName.URI) {
      item.setItem(COSName.A, COSDictionary().apply {
        setItem(COSName.S, COSName.URI)
        setItem(COSName.URI, action.getItem(COSName.URI))
      })
    } else item.removeItem(COSName.A)
    annotations.add(item)
  }
  if (annotations.size() > 0) page.cosObject.setItem(COSName.ANNOTS, annotations)
  return PDPage(cloner.cloneForNewDocument(page) as COSDictionary)
}

internal fun PDPage.prepareLayer(width: Float, height: Float): Matrix {
  require(width > 0 && height > 0 && width.isFinite() && height.isFinite())
  // isolate the objects append mode modifies when pages share streams or resources
  cosObject.getCOSArray(COSName.CONTENTS)?.let { original ->
    cosObject.setItem(COSName.CONTENTS, COSArray().apply { addAll(original) })
  }
  resources?.let {
    val local = COSDictionary(it.cosObject)
    local.getCOSDictionary(COSName.XOBJECT)?.let { objects ->
      local.setItem(COSName.XOBJECT, COSDictionary(objects))
    }
    resources = PDResources(local)
  }
  // map the upright layer back into the unrotated crop rectangle
  val box = cropBox
  val w = box.width
  val h = box.height
  val x = box.lowerLeftX
  val y = box.lowerLeftY
  return when (rotation) {
    90 -> Matrix(0f, h / width, -w / height, 0f, x + w, y)
    180 -> Matrix(-w / width, 0f, 0f, -h / height, x + w, y + h)
    270 -> Matrix(0f, -h / width, w / height, 0f, x, y + h)
    else -> Matrix(w / width, 0f, 0f, h / height, x, y)
  }
}

private fun PDPage.mark(document: PDDocument, index: Int, overlay: Overlay) {
  val box = cropBox
  val w = box.width
  val h = box.height
  require(w.isFinite() && h.isFinite() && w > 0 && h > 0)
  val pixels = minOf(4_000_000L, Runtime.getRuntime().maxMemory() / 48)
  val scale = minOf(2400f / maxOf(w, h), sqrt(pixels.toFloat() / w / h))
  val width = (w * scale).roundToInt().coerceAtLeast(1)
  val height = (h * scale).roundToInt().coerceAtLeast(1)
  val image = if (rotation % 180 == 0) overlay(index, width, height) else overlay(index, height, width)
  if (image == null) return
  try {
    val matrix = prepareLayer(1f, 1f)
    val layer = LosslessFactory.createFromImage(document, image)
    PDPageContentStream(document, this, PDPageContentStream.AppendMode.APPEND, true, true).use {
      it.drawImage(layer, matrix)
    }
  } finally {
    image.recycle()
  }
}

private suspend fun write(
  memory: MemoryUsageSetting, stage: File, pages: List<PdfPage>, range: IntRange, overlay: Overlay, progress: (Int) -> Unit,
  keepForms: Boolean,
) {
  val count = range.last - range.first + 1
  if (keepForms) {
    val source = pages.first().file
    require(range == pages.indices && pages.indices.all { pages[it].file == source && pages[it].index == it })
    fun fields(doc: PDDocument) = checkNotNull(doc.documentCatalog.getAcroForm(null)).fieldTree.map {
      it.fullyQualifiedName to it.valueAsString
    }
    val before = read(source, memory) { document ->
      check(document.numberOfPages == count)
      val values = fields(document)
      for (index in range) {
        currentCoroutineContext().ensureActive()
        val page = document.getPage(index)
        page.rotation = (page.rotation + pages[index].turns * 90) % 360
        page.mark(document, index, overlay)
        progress(index + 1)
      }
      currentCoroutineContext().ensureActive()
      document.save(stage)
      values
    }
    read(stage, memory) { check(fields(it) == before) }
  } else PDDocument(memory).use { output ->
    val copies = arrayOfNulls<PDPage>(count)
    for ((file, indices) in range.groupBy { pages[it].file }) {
      currentCoroutineContext().ensureActive()
      read(file, memory) { input ->
        output.version = maxOf(output.version, input.version)
        input.documentCatalog.getAcroForm(null)?.flatten()
        val originals = input.pages.toList()
        check(originals.size == input.numberOfPages)
        val cloner = PDFCloneUtility(output)
        for (index in indices) {
          currentCoroutineContext().ensureActive()
          val page = pages[index]
          copies[index - range.first] = originals[page.index].copy(cloner, page.turns)
        }
      }
    }
    for (index in range) {
      currentCoroutineContext().ensureActive()
      val page = checkNotNull(copies[index - range.first])
      output.addPage(page)
      page.mark(output, index, overlay)
      progress(index + 1)
    }
    currentCoroutineContext().ensureActive()
    output.save(stage)
  }
  RandomAccessFile(stage, "rw").use { it.fd.sync() }
  ParcelFileDescriptor.open(stage, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
    PdfRenderer(fd).use { check(it.pageCount == count) }
  }
}

internal suspend fun joinScan(context: Context, target: File, parts: List<File>) = withContext(Dispatchers.IO) {
  require(parts.isNotEmpty())
  val pages = parts.map { PdfPage(it, 0) }
  write(scratch(context), target, pages, pages.indices, { _, _, _ -> null }, {}, false)
}

internal suspend fun exportPdf(
  context: Context, folder: File, name: String, pages: List<PdfPage>, overlay: Overlay, progress: (Int) -> Unit,
  keepForms: Boolean = false,
): File = save(context, folder, name, pages, listOf(pages.indices), overlay, progress, keepForms).single()

internal suspend fun splitPdf(
  context: Context, folder: File, name: String, pages: List<PdfPage>, after: Int, overlay: Overlay, progress: (Int) -> Unit,
): List<File> {
  require(after in 1 until pages.size)
  return save(context, folder, name, pages, listOf(0 until after, after..pages.lastIndex), overlay, progress)
}

internal suspend fun exportRanges(
  context: Context, source: File, pages: Int, ranges: List<IntRange>, progress: (Int) -> Unit,
): List<File> {
  require(ranges.isNotEmpty() && ranges.all { !it.isEmpty() && it.first >= 0 && it.last < pages })
  return save(context, checkNotNull(source.parentFile), source.name, List(pages) { PdfPage(source, it) },
    ranges, { _, _, _ -> null }, progress)
}

private suspend fun save(
  context: Context, folder: File, name: String, pages: List<PdfPage>, parts: List<IntRange>,
  overlay: Overlay, progress: (Int) -> Unit, keepForms: Boolean = false,
): List<File> = withContext(Dispatchers.IO) {
  require(pages.isNotEmpty() && name.length > 4 && name.endsWith(".pdf", true) && FileOperations.isValidName(name))
  val repo = FileRepository(context)
  require(folder.startsWith(repo.root) && folder.canonicalFile == folder && folder.isDirectory)
  require(!Trash.reserved(folder.path) && !FileOperations.staging(folder.path))
  val parent = checkNotNull(stamp(folder.path, true))
  val inputs = pages.map { it.file }.distinct().associateWith { checkNotNull(stamp(it.path)) }
  val memory = scratch(context)
  val stages = linkedMapOf<File, String>()
  val saved = linkedMapOf<File, String>()
  try {
    for (range in parts) {
      currentCoroutineContext().ensureActive()
      val stage = File.createTempFile(".fenox-", ".part", folder)
      stages[stage] = checkNotNull(stamp(stage.path, true))
      write(memory, stage, pages, range, overlay, progress, keepForms)
    }
    check(inputs.all { (file, before) -> stamp(file.path) == before })
    for ((index, stage) in stages.keys.withIndex()) {
      val range = parts[index]
      val suffix = if (range.first == range.last) "${range.first + 1}" else "${range.first + 1}-${range.last + 1}"
      val output = if (parts.size == 1) name else "${name.dropLast(4)} $suffix.pdf"
      val target = FileOperations.uniqueDestination(folder, output, false)
      require(FileOperations.isValidName(target.name))
      currentCoroutineContext().ensureActive()
      Trash.transfer(stage, target, false) {
        stamp(folder.path, true) == parent && stamp(stage.path, true) == stages[stage]
      }
      saved[target] = checkNotNull(stamp(target.path))
    }
    repo.notifyFilesChanged(saved.keys.map { it.path })
    TransferService.changed()
    saved.keys.toList()
  } catch (error: Throwable) {
    for ((file, version) in saved) if (stamp(file.path) == version) file.delete()
    throw error
  } finally {
    for ((stage, id) in stages) if (stamp(stage.path, true) == id) stage.delete()
  }
}

internal class PdfCopy(
  private val source: File,
  private val version: String,
  private val parent: String,
  private val draft: File,
  val original: Long,
  val bytes: Long,
  val count: Int,
  val report: OcrCounts?,
) {
  suspend fun save(context: Context, name: String): File = withContext(Dispatchers.IO) {
    val folder = checkNotNull(source.parentFile)
    fun valid() = stamp(folder.path, true) == parent && stamp(source.path) == version
    check(valid() && bytes > 0 && draft.length() == bytes)
    require(name.length > 4 && name.endsWith(".pdf", true) && FileOperations.isValidName(name))
    val stage = File.createTempFile(".fenox-", ".part", folder)
    val identity = checkNotNull(stamp(stage.path, true))
    try {
      draft.inputStream().use { input ->
        stage.outputStream().use { output ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
          }
          output.fd.sync()
        }
      }
      val target = FileOperations.uniqueDestination(folder, name, false)
      require(FileOperations.isValidName(target.name))
      ensureActive()
      Trash.transfer(stage, target, false) { valid() && stamp(stage.path, true) == identity && stage.length() == bytes }
      FileRepository(context).notifyFilesChanged(listOf(target.path))
      TransferService.changed()
      target
    } finally {
      if (stamp(stage.path, true) == identity) stage.delete()
    }
  }
}

internal suspend fun preparePdf(
  context: Context, source: File, draft: File, quality: PdfQuality, language: String?, mixed: Boolean = false,
  progress: (Int, Int) -> Unit,
): PdfCopy = withContext(Dispatchers.IO) {
  val folder = checkNotNull(source.parentFile)
  require(folder.startsWith(FileRepository(context).root) && folder.canonicalFile == folder)
  require(!Trash.reserved(folder.path) && !FileOperations.staging(folder.path))
  val parent = checkNotNull(stamp(folder.path, true))
  val version = checkNotNull(stamp(source.path))
  val original = source.length()
  var report: OcrCounts? = null
  val memory = scratch(context)
  val count = read(source, memory) { document ->
    val count = document.numberOfPages
    if (language == null) document.compress(quality) { progress(it, count) }
    else {
      val result = document.recognize(context, source, memory, language, mixed) { progress(it, count) }
      report = result
      check(result.total == count)
      if (result.added == 0) return@read count
    }
    ensureActive()
    document.save(draft)
    count
  }
  ensureActive()
  check(stamp(source.path) == version)
  if (language == null || checkNotNull(report).added > 0) {
    ParcelFileDescriptor.open(draft, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      PdfRenderer(descriptor).use { check(it.pageCount == count) }
    }
  }
  PdfCopy(source, version, parent, draft, original, draft.length(), count, report)
}
