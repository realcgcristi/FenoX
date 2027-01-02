package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Rect
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Bitmap.codes(): List<Rect> {
  val pixels = IntArray(width * height)
  getPixels(pixels, 0, width, 0, 0, width, height)
  val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
  val reader = GenericMultipleBarcodeReader(MultiFormatReader())
  val codes = try {
    reader.decodeMultiple(image, mapOf(DecodeHintType.TRY_HARDER to true))
  } catch (_: NotFoundException) { return emptyList() }
  return codes.mapNotNull { result ->
    val points = result.resultPoints.orEmpty().filterNotNull()
    if (points.size < 2) return@mapNotNull null
    val left = points.minOf { it.x }.roundToInt()
    val top = points.minOf { it.y }.roundToInt()
    val right = points.maxOf { it.x }.roundToInt()
    val bottom = points.maxOf { it.y }.roundToInt()
    val margin = maxOf(12, maxOf(right - left, bottom - top) / 2)
    Rect(maxOf(0, left - margin), maxOf(0, top - margin),
      minOf(width, right + margin), minOf(height, bottom + margin))
  }
}

@Composable
private fun Brightness() {
  val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: LocalActivity.current?.window ?: return
  LifecycleResumeEffect(window) {
    val previous = window.attributes.screenBrightness
    window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
    onPauseOrDispose { window.attributes = window.attributes.apply { screenBrightness = previous } }
  }
}

@Composable
internal fun Ticket(file: File, close: () -> Unit) {
  var page by rememberSaveable(file.path) { mutableIntStateOf(0) }
  var count by remember(file) { mutableIntStateOf(0) }
  DocumentDialog(close) {
    key(file, page) {
      var frame by remember { mutableStateOf<Bitmap?>(null) }
      var codes by remember { mutableStateOf(emptyList<Rect>()) }
      var selected by remember { mutableIntStateOf(0) }
      var failed by remember { mutableStateOf(false) }
      val zoom = remember(selected) { Zoom() }
      LaunchedEffect(Unit) {
        val result = render(file, page, 2048)
        if (result == null) {
          failed = true
          return@LaunchedEffect
        }
        count = result.second
        val bitmap = result.first.asAndroidBitmap()
        codes = withContext(Dispatchers.Default) { bitmap.codes() }
        frame = bitmap
      }
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        DocumentHeader(stringResource(R.string.ticket_mode), close) { ZoomButton(zoom) }
        val bitmap = frame
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          when {
            failed -> Text(stringResource(R.string.viewer_failed))
            bitmap == null -> LoadingBar(Modifier.fillMaxWidth())
            else -> {
              Brightness()
              val image = remember(selected) {
                val area = codes.getOrNull(selected)
                if (area == null) bitmap else Bitmap.createBitmap(bitmap, area.left, area.top, area.width(), area.height())
              }
              Box(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                Picture(image.asImageBitmap(), file.name, zoom)
              }
            }
          }
        }
        if (bitmap != null) {
          if (codes.isEmpty()) Text(stringResource(R.string.ticket_manual), Modifier.padding(12.dp))
          else PearlButton({ selected = (selected + 1) % (codes.size + 1) }) {
            Text(if (selected + 1 == codes.size) stringResource(R.string.ticket_full)
              else stringResource(R.string.ticket_code, (selected + 1) % (codes.size + 1) + 1, codes.size))
          }
        }
        if (count > 1) Pages(page, count, Modifier) { page = it }
        else Spacer(Modifier.navigationBarsPadding())
      }
    }
  }
}
