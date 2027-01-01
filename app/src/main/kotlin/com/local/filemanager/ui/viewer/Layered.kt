package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.*

internal val layered = setOf("psd", "tiff", "tif")
internal data class RasterLayer(val names: List<String>, val bitmap: Bitmap)
private val pictures = Dispatchers.IO.limitedParallelism(1)

internal fun File.fullRaw(edge: Int): Bitmap {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    try {
      return ImageDecoder.decodeBitmap(ImageDecoder.createSource(this)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val w = info.size.width
        val h = info.size.height
        bound(w.toLong() * h in 1..160000000L)
        val ratio = ThumbnailLoader.scale(w, h, edge, 6000000).coerceAtMost(1f)
        decoder.setTargetSize((w * ratio).roundToInt().coerceAtLeast(1), (h * ratio).roundToInt().coerceAtLeast(1))
      }
    } catch (_: Exception) { }
  }
  if (extension.equals("dng", true)) runCatching {
    RandomAccessFile(this, "r").use { it.tiff(0, edge, raw = true) }
  }.getOrNull()?.let { return it.bitmap }
  return ThumbnailLoader.image(this, edge)
}

internal fun File.layer(index: Int, edge: Int): RasterLayer = RandomAccessFile(this, "r").use { input ->
  if (extension.equals("psd", true)) input.photoshop(index, edge) else input.tiff(index, edge)
}

internal class Plane(val width: Int, val height: Int, edge: Int, minStep: Int = 1) {
  init {
    bound(width in 1..64000 && height in 1..64000 && width.toLong() * height <= 154000000)
  }
  val step = maxOf(minStep, ceil(maxOf(width, height).toDouble() / edge).toInt(),
    ceil(sqrt(width.toDouble() * height / 3500000.0)).toInt())
  val w = (width + step - 1) / step
  val h = (height + step - 1) / step
  val pixels = IntArray(w * h) { 0xff000000.toInt() }
  fun bitmap() = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

internal fun ByteArray.unpackBits(length: Int): ByteArray {
  val target = ByteArray(length)
  var at = 0
  var dst = 0
  while (dst < length) {
    val code = this[at++].toInt()
    if (code >= 0) {
      copyInto(target, dst, at, at + code + 1)
      at += code + 1
      dst += code + 1
    } else if (code != -128) {
      target.fill(this[at++], dst, dst + 1 - code)
      dst += 1 - code
    }
  }
  return target
}

@Composable
internal fun Layers(file: File, back: () -> Unit) {
  val context = LocalContext.current
  var page by rememberSaveable(file.path) { mutableIntStateOf(0) }
  var names by remember(file) { mutableStateOf(emptyList<String>()) }
  var sheet by remember { mutableStateOf(false) }
  var rendered by remember(file, page) { mutableStateOf<RasterLayer?>(null) }
  var failed by remember(file, page) { mutableStateOf(false) }
  val zoom = remember(page) { Zoom() }
  val label = names.getOrNull(page).orEmpty().ifBlank { file.name }
  LaunchedEffect(file, page) {
    try {
      val layer = withContext(pictures) { file.layer(page, 2560) }
      names = layer.names
      rendered = layer
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
    DocumentHeader(label, back) {
      ZoomButton(zoom)
      if (names.size > 1) ToolButton({ sheet = true }) {
        Icon(Icons.Rounded.Layers, stringResource(R.string.pdf_contents))
      }
      ToolButton({
        runCatching { context.startActivity(FileSharing.buildShareIntent(context, listOf(file))) }
      }) { Icon(Icons.Rounded.Share, stringResource(R.string.action_share)) }
    }
    val image = rendered
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      when {
        failed -> Text(stringResource(R.string.viewer_failed))
        image == null -> Spinner()
        else -> Picture(remember(image) { image.bitmap.asImageBitmap() }, label, zoom)
      }
    }
    if (names.size > 1) Pages(page, names.size, Modifier.fillMaxWidth()) { page = it }
  }
  if (sheet) WindowPrompt({ sheet = false }, title = { Text(file.name) }, text = {
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
      itemsIndexed(names) { index, name ->
        Text(name.ifBlank { stringResource(R.string.viewer_page, index + 1, names.size) },
          Modifier.fillMaxWidth().clickable { page = index; sheet = false }.padding(14.dp))
      }
    }
  }, confirmButton = { PearlButton({ sheet = false }) { Text(stringResource(R.string.review_done)) } })
}
