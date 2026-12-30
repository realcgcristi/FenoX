package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.googlecode.leptonica.android.ReadFile
import com.googlecode.tesseract.android.TessBaseAPI
import com.googlecode.tesseract.android.TessPdfRenderer
import java.io.File
import java.io.Serializable
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun corners() = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

internal data class ScanPage(
  val file: File,
  val turns: Int = 0,
  val crop: FloatArray = corners(),
) : Serializable {
  fun rotate(): ScanPage {
    val result = FloatArray(8)
    for (i in 0..6 step 2) {
      result[(i + 2) % 8] = 1f - crop[i + 1]
      result[(i + 3) % 8] = crop[i]
    }
    return copy(turns = (turns + 1) % 4, crop = result)
  }

  fun render(edge: Int, uncut: Boolean = false): Bitmap {
    val source = ThumbnailLoader.image(file, edge)
    try {
      val points = if (uncut) corners() else crop.copyOf()
      for (i in 0..6 step 2) {
        repeat(turns) {
          val x = points[i]
          points[i] = points[i + 1]
          points[i + 1] = 1f - x
        }
        points[i] *= source.width.toFloat()
        points[i + 1] *= source.height.toFloat()
      }
      fun side(a: Int, b: Int) = hypot(points[a] - points[b], points[a + 1] - points[b + 1])
      val w = maxOf(side(0, 2), side(4, 6))
      val h = maxOf(side(2, 4), side(6, 0))
      val scale = minOf(1f, sqrt(4_000_000f / (w * h)))
      val width = (w * scale).roundToInt().coerceAtLeast(1)
      val height = (h * scale).roundToInt().coerceAtLeast(1)
      val target = corners().apply {
        for (i in indices) this[i] *= (if (i % 2 == 0) width else height).toFloat()
      }
      val transform = Matrix()
      check(transform.setPolyToPoly(points, 0, target, 0, 4))
      return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        it.eraseColor(Color.WHITE)
        Canvas(it).drawBitmap(source, transform, Paint(Paint.FILTER_BITMAP_FLAG))
      }
    } finally {
      source.recycle()
    }
  }
}

internal suspend fun importPage(context: Context, folder: File, source: Uri?): ScanPage {
  val target = File.createTempFile("page", ".jpg", folder)
  val camera = File(folder, "camera.jpg")
  try {
    if (source == null) {
      check(camera.renameTo(target))
    } else {
      require(source.scheme == "content" && source.authority?.substringAfterLast('@') != context.packageName + ".fileprovider")
      checkNotNull(context.contentResolver.openInputStream(source)).use { input ->
        target.outputStream().use { output ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
          }
        }
      }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(target.path, bounds)
    check(bounds.outWidth > 0 && bounds.outHeight > 0)
    ThumbnailLoader.image(target, 128).recycle()
    return ScanPage(target)
  } catch (error: Exception) {
    target.delete()
    throw error
  }
}

internal suspend fun Recognition.Reader.renderScan(pdf: File, jpeg: File, count: Int, render: (Int) -> Bitmap) {
  val api = session()
  api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
  val writer = TessPdfRenderer(api, pdf.path.removeSuffix(".pdf"))
  try {
    check(api.beginDocument(writer))
    for (index in 0 until count) {
      currentCoroutineContext().ensureActive()
      val image = render(index)
      val pixels = try {
        jpeg.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        api.setVariable("user_defined_dpi", (maxOf(image.width, image.height) / 11).coerceIn(72, 300).toString())
        checkNotNull(ReadFile.readBitmap(image))
      } finally {
        image.recycle()
      }
      try {
        check(api.addPageToDocument(pixels, jpeg.path, writer))
      } finally {
        pixels.recycle()
        api.clear()
      }
    }
    check(api.endDocument(writer))
  } finally {
    writer.recycle()
  }
}

internal suspend fun exportScan(
  context: Context,
  folder: File,
  pages: List<ScanPage>,
  language: String,
  name: String,
  progress: (Int) -> Unit,
): File = Recognition(context, language).scan {
  require(pages.isNotEmpty() && FileOperations.isValidName(name) && folder.isDirectory)
  val workspace = checkNotNull(pages.first().file.parentFile)
  val jpeg = File(workspace, "sheet.jpg")
  val pdf = File(workspace, "document.pdf")
  try {
    renderScan(pdf, jpeg, pages.size) { index ->
      progress(index)
      pages[index].render(2400)
    }
    currentCoroutineContext().ensureActive()
    val stage = File.createTempFile(".fenox-", ".part", folder)
    try {
      pdf.inputStream().use { input ->
        stage.outputStream().use { output ->
          input.copyTo(output)
          output.fd.sync()
        }
      }
      // the native page writer reports success even if tesseract skipped a page
      ParcelFileDescriptor.open(stage, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { document -> check(document.pageCount == pages.size) }
      }
      currentCoroutineContext().ensureActive()
      val target = FileOperations.uniqueDestination(folder, name, false)
      check(target.createNewFile())
      if (!stage.renameTo(target)) {
        target.delete()
        error("rename")
      }
      FileRepository(context).notifyFilesChanged(listOf(target.path))
      target
    } finally {
      stage.delete()
    }
  } finally {
    jpeg.delete()
    pdf.delete()
  }
}
