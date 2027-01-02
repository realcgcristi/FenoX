package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.LruCache
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream

private val recognition = ThumbnailLoader.workers.limitedParallelism(1)

internal class Recognition(private val context: Context, private val language: String) {
  class Page(val text: String, val count: Int)

  private val pages = object : LruCache<String, Page>(2 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Page) = 128 + (value.text.length + key.length) * 2
  }

  private fun engine(): TessBaseAPI {
    val root = File(context.noBackupFilesDir, "ocr")
    val data = File(root, "tessdata")
    check(data.isDirectory || data.mkdirs())
    val bundled = context.assets.list("tessdata").orEmpty().toSet()
    for (language in language.split('+')) {
      val file = File(data, "$language.traineddata")
      val asset = "${file.name}.xz"
      if (file.isFile || asset !in bundled) continue
      val temp = File.createTempFile("ocr", null, data)
      try {
        XZInputStream(context.assets.open("tessdata/$asset")).use { input ->
          temp.outputStream().use { input.copyTo(it) }
        }
        check(temp.renameTo(file))
      } finally {
        temp.delete()
      }
    }
    val api = TessBaseAPI()
    try {
      val requested = language.split('+')
      val available = requested.filter { File(data, "$it.traineddata").isFile }
      check(available.isNotEmpty() && (available == requested || requested.toSet() == setOf("eng", "ron")))
      check(api.init(root.absolutePath, available.joinToString("+")))
      return api
    } catch (error: Exception) {
      api.recycle()
      throw error
    }
  }

  inner class Reader {
    private var api: TessBaseAPI? = null
    private var renderer: PdfRenderer? = null
    private var document: String? = null

    fun releasePdf() {
      val source = renderer
      renderer = null
      document = null
      source?.close()
    }

    private fun open(file: File, id: String): PdfRenderer {
      if (document == id) return checkNotNull(renderer)
      releasePdf()
      val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      return try {
        PdfRenderer(descriptor).also {
          renderer = it
          document = id
        }
      } catch (problem: Throwable) {
        descriptor.close()
        throw problem
      }
    }

    fun session() = api ?: engine().also { api = it }

    suspend fun read(file: File, page: Int): Page {
      currentCoroutineContext().ensureActive()
      val id = "${checkNotNull(com.local.filemanager.transfer.version(file))}/${file.path}"
      if (document != null && id != document) releasePdf()
      val key = "$page/$id"
      pages.get(key)?.let { return it }
      val reader = session()
      val (image, count) = if (file.extension.equals("pdf", true)) {
        ThumbnailLoader.page(open(file, id), page, 1800)
      } else ThumbnailLoader.image(file, 1800) to 1
      try {
        val bitmap = if (image.config == Bitmap.Config.ARGB_8888) image else image.copy(Bitmap.Config.ARGB_8888, false)
        try {
          reader.setImage(bitmap)
          val result = Page(reader.getUTF8Text().orEmpty().trim(), count)
          currentCoroutineContext().ensureActive()
          pages.put(key, result)
          return result
        } finally {
          reader.clear()
          if (bitmap !== image) bitmap.recycle()
        }
      } finally {
        image.recycle()
      }
    }

    fun close() {
      try { releasePdf() } finally { api?.recycle() }
    }
  }

  suspend fun <T> scan(block: suspend Reader.() -> T): T = withContext(recognition) {
    val reader = Reader()
    try {
      reader.block()
    } finally {
      reader.close()
    }
  }
}
