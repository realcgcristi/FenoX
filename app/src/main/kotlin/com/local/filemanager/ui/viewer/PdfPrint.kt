package com.local.filemanager.ui.viewer

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.local.filemanager.R
import com.local.filemanager.transfer.stamp
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.*

internal fun printPdf(activity: Activity, info: PdfInfo, pages: Int) {
  val printer = checkNotNull(activity.getSystemService(PrintManager::class.java))
  val adapter = PdfPrinter(info.file, pages, info.version, activity.cacheDir, activity.getString(R.string.pdf_print_failed))
  printer.print(info.file.name, adapter, null)
}

private class PdfPrinter(
  val file: File, val pages: Int, val version: String?, val cache: File, val error: String,
) : PrintDocumentAdapter() {
  private val scope = MainScope()
  private var attributes: PrintAttributes? = null

  override fun onLayout(
    oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, signal: CancellationSignal,
    callback: LayoutResultCallback, extras: Bundle?,
  ) {
    if (signal.isCanceled) return callback.onLayoutCancelled()
    attributes = newAttributes
    val info = PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
      .setPageCount(pages).build()
    callback.onLayoutFinished(info, oldAttributes != newAttributes)
  }

  override fun onWrite(
    ranges: Array<out PageRange>, destination: ParcelFileDescriptor, signal: CancellationSignal,
    callback: WriteResultCallback,
  ) {
    val settings = attributes
    scope.launch {
      try {
        withContext(Dispatchers.IO) {
          ParcelFileDescriptor.AutoCloseOutputStream(destination).use { stream ->
            check(version != null && stamp(file.path) == version)
            val memory = MemoryUsageSetting.setupMixed(4L * 1024 * 1024).setTempDir(cache)
            PDDocument(memory).use { printed ->
              ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { source ->
                  check(source.pageCount == pages)
                  for (i in 0 until pages) {
                    ensureActive()
                    if (signal.isCanceled) throw CancellationException()
                    if (ranges.none { i in it.start..it.end }) continue
                    source.openPage(i).use { draw(it, printed, checkNotNull(settings)) }
                  }
                }
              }
              if (signal.isCanceled) throw CancellationException()
              check(printed.numberOfPages > 0 && stamp(file.path) == version)
              printed.save(stream)
            }
          }
        }
        if (signal.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(ranges)
      } catch (_: CancellationException) {
        callback.onWriteCancelled()
      } catch (_: Exception) {
        callback.onWriteFailed(error)
      }
    }
  }

  private fun draw(input: PdfRenderer.Page, output: PDDocument, settings: PrintAttributes) {
    val paper = checkNotNull(settings.mediaSize)
    val width = paper.widthMils * .072f
    val height = paper.heightMils * .072f
    val margins = settings.minMargins ?: PrintAttributes.Margins.NO_MARGINS
    val w = width - (margins.leftMils + margins.rightMils) * .072f
    val h = height - (margins.topMils + margins.bottomMils) * .072f
    val scale = minOf(w / input.width, h / input.height)
    check(scale.isFinite() && scale > 0)
    val page = PDPage(PDRectangle(width, height))
    output.addPage(page)
    val pixels = minOf(5_000_000L, Runtime.getRuntime().maxMemory() / 52)
    val dpi = (settings.resolution?.horizontalDpi ?: 240).coerceIn(72, 300)
    val factor = minOf(scale * dpi / 72f, sqrt(pixels.toFloat() / input.width / input.height))
    val bitmap = Bitmap.createBitmap((factor * input.width).roundToInt().coerceIn(1, 8192),
      (factor * input.height).roundToInt().coerceIn(1, 8192), Bitmap.Config.ARGB_8888)
    try {
      bitmap.eraseColor(Color.WHITE)
      input.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
      val image = LosslessFactory.createFromImage(output, bitmap)
      val x = margins.leftMils * .072f + (w - scale * input.width) / 2f
      val y = margins.bottomMils * .072f + (h - scale * input.height) / 2f
      PDPageContentStream(output, page).use {
        it.drawImage(image, x, y, input.width * scale, input.height * scale)
      }
    } finally {
      bitmap.recycle()
    }
  }

  override fun onFinish() {
    scope.cancel()
    super.onFinish()
  }
}
