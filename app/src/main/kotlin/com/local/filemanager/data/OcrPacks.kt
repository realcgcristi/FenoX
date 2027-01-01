package com.local.filemanager.data

import android.content.Context
import kotlinx.coroutines.ensureActive
import androidx.core.content.edit
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

private const val source = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/88169441a5a6de8aa40939d709b3db1ab4270774/"

internal class OcrPack(
  val code: String,
  val locale: Locale,
  val name: String,
  val bytes: Long,
  val hash: String,
  val bundled: Boolean,
) {
  val file = "$code.traineddata"
}

internal data class OcrCatalog(
  val packs: List<OcrPack> = emptyList(),
  val installed: Set<String> = emptySet(),
  val selected: String? = null,
) {
  fun current(locale: Locale): OcrPack? {
    val code = selected ?: if (locale.language == "ro" && "ron" in installed) "ron" else "eng"
    return packs.find { it.code == code }
  }
}

internal sealed interface PackStatus {
  class Download(val percent: Int) : PackStatus
  data object Removing : PackStatus
  data object DownloadFailed : PackStatus
  data object RemoveFailed : PackStatus
}

internal class OcrPacks private constructor(context: Context) {
  private val prefs = context.getSharedPreferences("fm_ocr", Context.MODE_PRIVATE)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
  private val folder = File(context.noBackupFilesDir, "ocr/tessdata")
  private val client by lazy {
    OkHttpClient.Builder().followRedirects(false).callTimeout(3, TimeUnit.MINUTES).build()
  }
  private val library = MutableStateFlow(OcrCatalog())
  private val tasks = MutableStateFlow<Map<String, PackStatus>>(emptyMap())
  val catalog = library.asStateFlow()
  val status = tasks.asStateFlow()
  private val calls = mutableMapOf<String, Call>()
  private var pending: String? = null

  init {
    scope.launch {
      val builtIn = context.assets.list("tessdata").orEmpty().toSet()
      val packs = context.assets.open("tessdata/catalog.tsv").bufferedReader().useLines { lines ->
        lines.map { line ->
          val (code, tag, name, size, hash) = line.split('\t')
          OcrPack(code, Locale.forLanguageTag(tag), name, size.toLong(), hash, "$code.traineddata.xz" in builtIn)
        }.toList()
      }
      val installed = mutableSetOf<String>()
      for (pack in packs) {
        File(folder, pack.file + ".part").delete()
        if (pack.bundled || File(folder, pack.file).length() == pack.bytes) installed += pack.code
      }
      val selected = prefs.getString("selected", null)?.takeIf { it in installed }
      library.value = OcrCatalog(packs, installed, selected)
    }
  }

  @Synchronized
  fun select(code: String) {
    if (code !in library.value.installed || tasks.value[code] == PackStatus.Removing) return
    pending = null
    prefs.edit { putString("selected", code) }
    library.update { it.copy(selected = code) }
  }

  @Synchronized
  fun download(pack: OcrPack) {
    val code = pack.code
    if (pack !in library.value.packs || code in library.value.installed || code in calls) return
    val call = client.newCall(Request.Builder().url(source + pack.file).build())
    calls[code] = call
    pending = code
    tasks.update { it + (code to PackStatus.Download(0)) }
    scope.launch {
      val temp = File(folder, pack.file + ".part")
      var failed = false
      try {
        check(folder.isDirectory || folder.mkdirs())
        fetch(pack, call, temp)
        synchronized(this@OcrPacks) {
          check(!call.isCanceled() && temp.renameTo(File(folder, pack.file)))
          library.update { it.copy(installed = it.installed + code) }
          if (pending == code) select(code)
        }
      } catch (_: Exception) {
        failed = !call.isCanceled()
      } finally {
        temp.delete()
        synchronized(this@OcrPacks) {
          calls.remove(code)
          if (pending == code) pending = null
          tasks.update { if (failed) it + (code to PackStatus.DownloadFailed) else it - code }
        }
      }
    }
  }

  private fun fetch(pack: OcrPack, call: Call, temp: File) {
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    var percent = 0
    call.execute().use { response ->
      check(response.code == 200)
      val input = response.body.byteStream()
      temp.outputStream().use { output ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          val count = input.read(buffer)
          if (count < 0) break
          total += count
          check(total <= pack.bytes && !call.isCanceled())
          digest.update(buffer, 0, count)
          output.write(buffer, 0, count)
          val next = (total * 100 / pack.bytes).toInt()
          if (next != percent) {
            percent = next
            tasks.update { it + (pack.code to PackStatus.Download(next)) }
          }
        }
        check(total == pack.bytes && digest.digest().toHexString() == pack.hash)
        output.fd.sync()
      }
    }
  }

  suspend fun install(input: java.io.InputStream): OcrPack {
    val catalog = library.value.packs
    check(catalog.isNotEmpty())
    check(folder.isDirectory || folder.mkdirs())
    val max = catalog.maxOf { it.bytes }
    val temp = File.createTempFile("ocr", ".part", folder)
    try {
      val digest = MessageDigest.getInstance("SHA-256")
      val buffer = ByteArray(64 * 1024)
      var total = 0L
      temp.outputStream().use { out ->
        while (true) {
          kotlinx.coroutines.currentCoroutineContext().ensureActive()
          val count = input.read(buffer)
          if (count < 0) break
          total += count
          check(total <= max)
          digest.update(buffer, 0, count)
          out.write(buffer, 0, count)
        }
        out.fd.sync()
      }
      val hash = digest.digest().toHexString()
      val pack = catalog.single { it.bytes == total && it.hash == hash }
      synchronized(this) {
        val code = pack.code
        check(code !in calls && tasks.value[code] != PackStatus.Removing)
        if (code !in library.value.installed) {
          check(temp.renameTo(File(folder, pack.file)))
          library.update { it.copy(installed = it.installed + code) }
        }
        tasks.update { it - code }
        select(code)
      }
      return pack
    } finally { temp.delete() }
  }

  @Synchronized
  fun cancel(code: String) {
    calls[code]?.cancel()
  }

  @Synchronized
  fun remove(pack: OcrPack) {
    val code = pack.code
    if (pack.bundled || pack !in library.value.packs || code !in library.value.installed ||
      tasks.value[code] == PackStatus.Removing) return
    tasks.update { it + (code to PackStatus.Removing) }
    scope.launch {
      val file = File(folder, pack.file)
      val removed = runCatching { file.delete() || !file.exists() }.getOrDefault(false)
      synchronized(this@OcrPacks) {
        if (removed) {
          if (library.value.selected == code) prefs.edit { remove("selected") }
          library.update { state ->
            state.copy(installed = state.installed - code, selected = state.selected?.takeUnless { it == code })
          }
          tasks.update { it - code }
        } else tasks.update { it + (code to PackStatus.RemoveFailed) }
      }
    }
  }

  companion object {
    @Volatile private var instance: OcrPacks? = null

    fun get(context: Context): OcrPacks = instance ?: synchronized(this) {
      instance ?: OcrPacks(context.applicationContext).also { instance = it }
    }
  }
}
