package com.local.filemanager.ui.viewer

import android.graphics.Typeface
import android.os.Build
import android.webkit.*
import android.widget.TextView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.local.filemanager.R
import com.local.filemanager.ui.editor.Editor
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*

internal val specimens = setOf("ttf", "otf", "ttc")
internal val markupPages = setOf("html", "htm", "xhtml")
private data class Axis(val tag: String, val low: Float, val default: Float, val high: Float)

private fun File.axes(): List<Axis> = RandomAccessFile(this, "r").use { reader ->
  val collection = reader.readInt() == 0x74746366
  if (collection) {
    reader.seek(12)
    reader.seek(reader.readInt().toLong() + 4)
  }
  val count = reader.readUnsignedShort()
  val directory = reader.filePointer + 6
  bound(count in 1..512)
  for (i in 0 until count) {
    reader.seek(directory + 16 * i)
    if (reader.readInt() != 0x66766172) continue
    reader.skipBytes(4)
    val table = reader.readInt().toLong()
    reader.seek(table + 4)
    val offset = reader.readUnsignedShort()
    reader.skipBytes(2)
    val axes = reader.readUnsignedShort()
    val size = reader.readUnsignedShort()
    bound(axes in 1..64 && size >= 20)
    return@use List(axes) { index ->
      reader.seek(table + offset + index * size)
      val tag = String(ByteArray(4).also { reader.readFully(it) }, Charsets.US_ASCII)
      Axis(tag, reader.readInt() / 65536f, reader.readInt() / 65536f, reader.readInt() / 65536f)
    }.filter { it.low < it.high && it.default in it.low..it.high && it.tag.all { char -> char.isLetterOrDigit() } }
  }
  emptyList()
}

@Composable
internal fun Specimen(file: File, back: () -> Unit) {
  val settings = remember(file) { mutableStateMapOf<String, Float>() }
  var type by remember(file) { mutableStateOf<Typeface?>(null) }
  var axes by remember(file) { mutableStateOf(emptyList<Axis>()) }
  var error by remember(file) { mutableStateOf(false) }
  var text by remember(file) { mutableStateOf("FenoX\nAa Bb Cc Dd Ee Ff Gg\n0123456789 · @#?!") }
  var size by remember { mutableFloatStateOf(36f) }
  val ink = MaterialTheme.colorScheme.onSurface.toArgb()
  LaunchedEffect(file) {
    try {
      val result = withContext(documentWork) {
        bound(file.length() in 1..64L * 1024 * 1024)
        val face = if (Build.VERSION.SDK_INT >= 26) checkNotNull(Typeface.Builder(file).build()) else Typeface.createFromFile(file)
        face to if (Build.VERSION.SDK_INT >= 26) file.axes() else emptyList()
      }
      type = result.first
      axes = result.second
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = true }
  }
  Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
    DocumentHeader(file.name, back)
    if (error) Text(stringResource(R.string.viewer_failed), Modifier.padding(12.dp))
    else if (type == null) Spinner()
    else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)) {
      val variation = axes.joinToString(", ") { "'${it.tag}' ${settings[it.tag] ?: it.default}" }
      AndroidView(factory = { TextView(it) }, modifier = Modifier.fillMaxWidth().heightIn(min = 128.dp), update = { sample ->
        sample.typeface = type
        sample.setTextColor(ink)
        if (Build.VERSION.SDK_INT >= 26 && variation.isNotEmpty()) sample.setFontVariationSettings(variation)
        sample.textSize = size
        sample.text = text
      })
      EntryField(text, { text = it.take(1000) }, Modifier.fillMaxWidth(), maxLines = 5,
        label = { Text(stringResource(R.string.studio_fonts)) })
      Text(size.toInt().toString() + " sp")
      AquaSlider(size, { size = it }, Modifier.fillMaxWidth(), valueRange = 10f..120f)
      for (axis in axes) {
        val n = settings[axis.tag] ?: axis.default
        Text(axis.tag + " · " + n.toString().take(7))
        AquaSlider(n, { settings[axis.tag] = it }, Modifier.fillMaxWidth(), valueRange = axis.low..axis.high)
      }
      PearlButton({ settings.clear(); size = 36f }) { Text(stringResource(R.string.refresh)) }
    }
  }
}

private class LocalWebsite(private val root: File) : WebViewClient() {
  override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

  override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
    val uri = request.url
    val fallback = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
    if (uri.scheme != "https" || uri.host != "appassets.androidplatform.net" || request.method != "GET" ||
      request.isForMainFrame || uri.pathSegments.isEmpty() || uri.pathSegments.any { it.startsWith('.') || '/' in it }) return fallback
    return runCatching {
      val file = File(root, uri.pathSegments.joinToString("/"))
      val type = when (file.extension.lowercase()) {
        "css" -> "text/css"
        "jpeg", "jpg" -> "image/jpeg"
        "png", "gif", "webp" -> "image/" + file.extension.lowercase()
        "woff", "woff2", "ttf", "otf" -> "font/" + file.extension.lowercase()
        else -> return fallback
      }
      if (!file.startsWith(root) || file.canonicalFile != file || !file.isFile || file.length() > 8 * 1024 * 1024) return fallback
      WebResourceResponse(type, if (type == "text/css") "UTF-8" else null, file.inputStream())
    }.getOrDefault(fallback)
  }
}

@Composable
internal fun Website(file: File, back: () -> Unit) {
  var edit by remember(file) { mutableStateOf(false) }
  BackHandler(enabled = edit) { edit = false }
  if (edit) return Editor(file.path, onBack = { edit = false })
  var html by remember(file) { mutableStateOf<String?>(null) }
  var failed by remember(file) { mutableStateOf(false) }
  LaunchedEffect(file) {
    try {
      html = withContext(documentWork) {
        bound(file.length() in 0L..4L * 1024 * 1024)
        check(file.canonicalFile == file)
        val bytes = ByteArray(file.length().toInt())
        DataInputStream(file.inputStream()).use { it.readFully(bytes) }
        val rules = "default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; base-uri 'none'; form-action 'none'"
        "<meta http-equiv=\"Content-Security-Policy\" content=\"$rules\">" + String(bytes, Charsets.UTF_8)
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  Column(Modifier.fillMaxSize().navigationBarsPadding()) {
    DocumentHeader(file.name, back) {
      ToolButton({ edit = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.luna_edit)) }
    }
    val content = html
    if (failed) Text(stringResource(R.string.viewer_failed), Modifier.padding(14.dp))
    else if (content == null) Spinner()
    else AndroidView(factory = { context ->
      WebView(context).apply {
        outlineProvider = android.view.ViewOutlineProvider.BOUNDS
        clipToOutline = true
        settings.javaScriptEnabled = false
        settings.allowContentAccess = false
        settings.allowFileAccess = false
        settings.blockNetworkLoads = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        setDownloadListener { _, _, _, _, _ -> }
        webViewClient = LocalWebsite(checkNotNull(file.parentFile))
        loadDataWithBaseURL("https://appassets.androidplatform.net/", content, "text/html", "UTF-8", null)
      }
    }, modifier = Modifier.fillMaxSize().clipToBounds(), onRelease = { it.stopLoading(); it.destroy() })
  }
}
