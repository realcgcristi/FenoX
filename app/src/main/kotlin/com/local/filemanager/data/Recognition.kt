package com.local.filemanager.data

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.LruCache
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val recognition = Dispatchers.IO.limitedParallelism(1)

internal class Recognition(private val context: Context, private val language: String) {
  class Page(val text: String, val count: Int)

  private val pages = object : LruCache<String, Page>(2 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Page) = 128 + (value.text.length + key.length) * 2
  }

  private fun engine(): TessBaseAPI {
    val root = File(context.noBackupFilesDir, "ocr")
    val data = File(root, "tessdata")
    check(data.isDirectory || data.mkdirs())
    for (language in listOf("eng", "ron")) {
      val file = File(data, "$language.traineddata")
      if (file.isFile) continue
      val temp = File.createTempFile("ocr", null, data)
      try {
        context.assets.open("tessdata/" + file.name).use { input ->
          temp.outputStream().use { input.copyTo(it) }
        }
        check(temp.renameTo(file))
      } finally {
        temp.delete()
      }
    }
    val api = TessBaseAPI()
    try {
      check(language.isNotEmpty() && language.split('+').all { File(data, "$it.traineddata").isFile })
      check(api.init(root.absolutePath, language))
      return api
    } catch (error: Exception) {
      api.recycle()
      throw error
    }
  }

  inner class Reader {
    private var api: TessBaseAPI? = null

    fun session() = api ?: engine().also { api = it }

    suspend fun read(file: File, page: Int): Page {
      currentCoroutineContext().ensureActive()
      val stat = Os.stat(file.path)
      val key = "$page/${stat.st_ino}/${stat.st_mtime}/${stat.st_ctime}/${stat.st_size}/${file.path}"
      pages.get(key)?.let { return it }
      val reader = session()
      val (image, count) = if (file.extension.equals("pdf", true)) {
        ThumbnailLoader.page(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), page, 1800)
      } else ThumbnailLoader.image(file, 1800) to 1
      try {
        val bitmap = if (image.config == Bitmap.Config.ARGB_8888) image else image.copy(Bitmap.Config.ARGB_8888, false)
        try {
          reader.setImage(bitmap)
          val result = Page(reader.getUTF8Text().orEmpty().trim(), count)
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

    fun close() { api?.recycle() }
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
