package com.local.filemanager.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Rect
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.PdfCopy as PublishedPdf
import com.local.filemanager.data.SignedPdf
import com.local.filemanager.data.Trash
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.form.*
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal data class Concealed(val page: Int, val area: Rect, val extra: List<Rect> = emptyList()) {
  val boxes = listOf(area) + extra
}
internal enum class InputKind { Text, Check, Single, Multiple }
internal class PdfInput(
  val id: String,
  val label: String,
  val type: InputKind,
  val values: List<String>,
  val options: List<String> = emptyList(),
  val titles: List<String> = options,
  val lines: Boolean = false,
  val limit: Int = 0,
)

private fun PDField.input(): PdfInput? {
  if (isReadOnly || this is PDNonTerminalField || widgets.none { !it.isHidden && !it.isNoView && !it.isInvisible }) return null
  val name = fullyQualifiedName?.takeIf { it.isNotBlank() } ?: return null
  val label = alternateFieldName?.takeIf { it.isNotBlank() } ?: name
  val title = if (isRequired) "$label *" else label
  val input = when (this) {
    is PDTextField -> if (isFileSelect || isPassword || isRichText) null else
      PdfInput(name, title, InputKind.Text, listOf(valueAsString.orEmpty()), lines = isMultiline, limit = maxLen)
    is PDCheckBox -> if (onValue.isNullOrEmpty()) null else
      PdfInput(name, title, InputKind.Check, if (isChecked) listOf(onValue) else emptyList(), listOf(onValue))
    is PDChoice -> if (optionsExportValues.isEmpty()) null else
      PdfInput(name, title, if (isMultiSelect) InputKind.Multiple else InputKind.Single, value.toList(),
        optionsExportValues.toList(), optionsDisplayValues.toList())
    is PDRadioButton -> {
      val choices = onValues.filterNotNull().filter { it.isNotBlank() && it != "Off" }
      if (choices.isEmpty()) null else PdfInput(name, title, InputKind.Single, listOf(value).filter { it != "Off" }, choices)
    }
    else -> null
  }
  if (input != null) bound(input.options.size < 5000 && input.label.length < 4096 &&
    input.values.sumOf { it.length.toLong() } < 256000)
  return input
}

private fun PDField.replace(values: List<String>) {
  when (this) {
    is PDCheckBox -> if (values.isEmpty()) unCheck() else check()
    is PDChoice -> if (isMultiSelect) setValue(values) else setValue(values.single())
    else -> setValue(values.single())
  }
}

private fun storage(context: Context): MemoryUsageSetting {
  PDFBoxResourceLoader.init(context.applicationContext)
  return MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 512L * 1024 * 1024).setTempDir(context.cacheDir)
}

internal fun File.document(context: Context): PDDocument {
  val pdf = try {
    PDDocument.load(this, storage(context))
  } catch (e: InvalidPasswordException) {
    throw UnsupportedOperationException(e)
  }
  try {
    if (pdf.isEncrypted) throw UnsupportedOperationException()
    if (pdf.signatureDictionaries.isNotEmpty()) throw SignedPdf()
    if (pdf.documentCatalog.getAcroForm(null)?.hasXFA() == true) throw UnsupportedOperationException()
    check(pdf.numberOfPages > 0)
    return pdf
  } catch (failure: Throwable) {
    pdf.close()
    throw failure
  }
}

private inline fun <T> File.pages(block: (PdfRenderer) -> T): T =
  ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) }

internal class PdfOrigin private constructor(
  val file: File,
  private val version: String,
  private val parent: String,
  val count: Int,
  val inputs: List<PdfInput>,
) {
  companion object {
    suspend fun open(context: Context, file: File, forms: Boolean) = withContext(documentWork) {
      val folder = checkNotNull(file.parentFile)
      require(file.startsWith(FileRepository(context).root) && file.canonicalFile == file && file.isFile)
      require(!Trash.reserved(file.path) && !FileOperations.staging(file.path) && !TransferService.inUse(file.path))
      val version = checkNotNull(stamp(file.path))
      val parent = checkNotNull(stamp(folder.path, true))
      val inputs = mutableListOf<PdfInput>()
      val count = file.document(context).use { pdf ->
        if (forms) {
          if (!pdf.currentAccessPermission.canFillInForm()) throw UnsupportedOperationException()
          val form = pdf.documentCatalog.getAcroForm(null)
          if (form != null) {
            val names = mutableSetOf<String>()
            for (field in form.fieldTree) {
              ensureActive()
              val slot = field.input() ?: continue
              bound(inputs.size < 1000)
              require(names.add(slot.id))
              inputs.add(slot)
            }
          }
        } else {
          if (!pdf.currentAccessPermission.canPrint() || !pdf.currentAccessPermission.canModify()) throw UnsupportedOperationException()
          bound(pdf.numberOfPages <= 500)
        }
        pdf.numberOfPages
      }
      if (!forms) file.pages { check(it.pageCount == count) }
      check(stamp(file.path) == version)
      PdfOrigin(file, version, parent, count, inputs)
    }
  }

  private fun validate() {
    check(stamp(file.path) == version && stamp(checkNotNull(file.parent), true) == parent &&
      file.canonicalFile == file && !TransferService.inUse(file.path))
  }

  suspend fun preview(index: Int): Bitmap = withContext(documentWork) {
    validate()
    val result = file.pages { it.openPage(index).use { page -> page.render(1750) } }
    validate()
    result
  }

  suspend fun locate(context: Context, query: String, progress: (Int) -> Unit) = withContext(documentWork) {
    validate()
    val hits = pdfMatches(context, file, query, null, strict = true, progress = progress)
    validate()
    hits
  }

  private fun PdfRenderer.Page.render(edge: Int): Bitmap {
    bound(width > 0 && height > 0 && width <= 24000 && height <= 24000)
    val ratio = minOf(3.2f, edge.toFloat() / maxOf(width, height))
    val target = Bitmap.createBitmap((width * ratio).roundToInt().coerceAtLeast(1),
      (height * ratio).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    target.eraseColor(Color.WHITE)
    render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    target.setHasAlpha(false)
    return target
  }

  private fun fill(context: Context, draft: File, changes: Map<String, List<String>>, job: Job) {
    val pending = changes.toMutableMap()
    file.document(context).use { pdf ->
      val form = checkNotNull(pdf.documentCatalog.acroForm)
      val refresh = form.needAppearances
      form.setNeedAppearances(false)
      for (field in form.fieldTree) {
        job.ensureActive()
        val values = pending.remove(field.fullyQualifiedName) ?: continue
        check(field.input() != null)
        field.replace(values)
        check(field.input()?.values?.toSet() == values.toSet())
      }
      check(pending.isEmpty())
      if (refresh) form.refreshAppearances()
      pdf.save(draft)
    }
    draft.document(context).use { pdf ->
      check(pdf.numberOfPages == count)
      val form = checkNotNull(pdf.documentCatalog.getAcroForm(null))
      val expected = changes.toMutableMap()
      for (field in form.fieldTree) {
        job.ensureActive()
        val values = expected.remove(field.fullyQualifiedName) ?: continue
        check(field.input()?.values?.toSet() == values.toSet())
        if (field is PDTextField || field is PDChoice) check(field.widgets.all { it.normalAppearanceStream != null })
      }
      check(expected.isEmpty())
    }
  }

  suspend fun flatten(context: Context, draft: File, progress: (Int) -> Unit) = withContext(documentWork) {
    require(draft.canonicalFile == draft && draft.parentFile?.parentFile == File(context.cacheDir, "photo-shares").canonicalFile && !draft.exists())
    validate()
    conceal(context, draft, emptyList(), coroutineContext.job, progress)
    validate()
  }

  private fun conceal(context: Context, draft: File, areas: List<Concealed>, job: Job, progress: (Int) -> Unit) {
    require(areas.all { it.page in 0 until count && it.boxes.all { box ->
      box.left >= 0f && box.top >= 0f && box.right <= 1f && box.bottom <= 1f && !box.isEmpty
    } })
    val masks = areas.groupBy { it.page }
    val black = Paint().apply { color = Color.BLACK; isAntiAlias = false }
    file.pages { source ->
      PDDocument(storage(context)).use { output ->
        for (i in 0 until count) source.openPage(i).use { page ->
          job.ensureActive()
          progress(i)
          val image = page.render(2400)
          try {
            val canvas = Canvas(image)
            for (mark in masks[i].orEmpty()) for (box in mark.boxes) {
              canvas.drawRect(floor(box.left * image.width) - 1f, floor(box.top * image.height) - 1f,
                ceil(box.right * image.width) + 1f, ceil(box.bottom * image.height) + 1f, black)
            }
            val width = page.width.toFloat()
            val height = page.height.toFloat()
            val target = PDPage(PDRectangle(width, height))
            output.addPage(target)
            PDPageContentStream(output, target).use { stream ->
              stream.drawImage(LosslessFactory.createFromImage(output, image), 0f, 0f, width, height)
            }
          } finally {
            image.recycle()
          }
        }
        job.ensureActive()
        output.save(draft)
      }
    }
    draft.document(context).use { pdf ->
      check(pdf.numberOfPages == count && pdf.documentCatalog.getAcroForm(null) == null)
      for (page in pdf.pages) check(page.annotations.isEmpty() && page.resources.getXObjectNames().count() == 1)
      check(PDFTextStripper().getText(pdf).isBlank())
    }
    draft.pages { source ->
      for ((index, group) in masks) source.openPage(index).use { page ->
        job.ensureActive()
        val image = page.render(2400)
        try {
          val covered = android.graphics.Region()
          for (mark in group) for (box in mark.boxes) {
            val left = floor(box.left * image.width).toInt().coerceIn(0, image.width - 1)
            val top = floor(box.top * image.height).toInt().coerceIn(0, image.height - 1)
            val right = ceil(box.right * image.width).toInt().coerceIn(left + 1, image.width)
            val bottom = ceil(box.bottom * image.height).toInt().coerceIn(top + 1, image.height)
            covered.op(left, top, right, bottom, android.graphics.Region.Op.UNION)
          }
          check(!covered.isEmpty)
          val spans = android.graphics.RegionIterator(covered)
          val area = android.graphics.Rect()
          val pixels = IntArray(image.width * 32)
          while (spans.next(area)) {
            for (top in area.top until area.bottom step 32) {
              job.ensureActive()
              val height = minOf(32, area.bottom - top)
              image.getPixels(pixels, 0, area.width(), area.left, top, area.width(), height)
              for (i in 0 until area.width() * height) check(pixels[i] == Color.BLACK)
            }
          }
        } finally { image.recycle() }
      }
    }
  }

  suspend fun save(context: Context, changes: Map<String, List<String>>, areas: List<Concealed>, progress: (Int) -> Unit): File =
    withContext(documentWork) {
      require(changes.isNotEmpty() xor areas.isNotEmpty())
      validate()
      val draft = File.createTempFile("copy-", ".pdf", context.cacheDir)
      try {
        val job = currentCoroutineContext().job
        if (areas.isEmpty()) fill(context, draft, changes, job) else conceal(context, draft, areas, job, progress)
        draft.pages { check(it.pageCount == count) }
        job.ensureActive()
        validate()
        PublishedPdf(file, version, parent, draft, file.length(), draft.length(), count, null).save(context, file.name)
      } finally {
        draft.delete()
      }
    }
}
