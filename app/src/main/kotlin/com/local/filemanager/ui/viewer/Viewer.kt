package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileSharing
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val rendering = Dispatchers.IO.limitedParallelism(1)

fun viewable(name: String): Boolean = when (name.substringAfterLast('.', "").lowercase()) {
  "pdf", "jpg", "jpeg", "png", "gif", "webp", "bmp" -> true
  "heic", "heif" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
  "avif" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  else -> false
}

private fun scale(width: Int, height: Int, edge: Int): Float {
  require(width > 0 && height > 0)
  return minOf(edge.toFloat() / maxOf(width, height), sqrt(4_000_000f / width / height))
}

private fun image(file: File, edge: Int): Bitmap {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
      val size = info.size
      val ratio = scale(size.width, size.height, edge)
      if (ratio < 1f) {
        decoder.setTargetSize(
          (size.width * ratio).roundToInt().coerceAtLeast(1),
          (size.height * ratio).roundToInt().coerceAtLeast(1),
        )
      }
    }
  }
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(file.path, options)
  val ratio = scale(options.outWidth, options.outHeight, edge)
  options.inJustDecodeBounds = false
  options.inSampleSize = 1
  while (ratio * options.inSampleSize < 1f) options.inSampleSize *= 2
  val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, options))
  val orientation = runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrNull()
  val matrix = Matrix()
  when (orientation) {
    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
    ExifInterface.ORIENTATION_TRANSPOSE -> {
      matrix.setRotate(90f)
      matrix.postScale(-1f, 1f)
    }
    ExifInterface.ORIENTATION_TRANSVERSE -> {
      matrix.setRotate(90f)
      matrix.postScale(1f, -1f)
    }
    else -> return bitmap
  }
  return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private fun render(file: File, index: Int, edge: Int): Pair<ImageBitmap, Int> {
  if (!file.extension.equals("pdf", true)) return image(file, edge).asImageBitmap() to 0
  ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
    PdfRenderer(descriptor).use { document ->
      document.openPage(index).use { page ->
        val ratio = scale(page.width, page.height, edge)
        val width = (page.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (page.height * ratio).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap.asImageBitmap() to document.pageCount
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Viewer(path: String, onBack: () -> Unit) {
  val context = LocalContext.current
  val file = remember(path) { File(path) }
  val resources = LocalResources.current
  val metrics = resources.displayMetrics
  val edge = (maxOf(metrics.widthPixels, metrics.heightPixels) * 2).coerceIn(1600, 3072)
  var page by rememberSaveable(path) { mutableIntStateOf(0) }
  var count by remember(path) { mutableIntStateOf(0) }
  var frame by remember(path, page) { mutableStateOf<ImageBitmap?>(null) }
  var failed by remember(path, page) { mutableStateOf(false) }
  var zoom by remember(path, page) { mutableFloatStateOf(1f) }
  var offset by remember(path, page) { mutableStateOf(Offset.Zero) }
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  LaunchedEffect(file, page, edge) {
    val result = withContext(rendering) { runCatching { render(file, page, edge) }.getOrNull() }
    failed = result == null
    frame = result?.first
    if (result != null) count = result.second
  }

  fun launch(share: Boolean) {
    val intent = if (share) FileSharing.buildShareIntent(context, listOf(file)) else FileSharing.buildOpenIntent(context, file)
    try {
      context.startActivity(checkNotNull(intent))
    } catch (_: Exception) {
      val message = if (share) R.string.share_failed else R.string.open_with_failed
      scope.launch { snackbar.showSnackbar(resources.getString(message)) }
    }
  }

  val image = frame
  Scaffold(
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      TopAppBar(
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back)) }
        },
        actions = {
          if (image != null) {
            IconButton(onClick = {
              zoom = if (zoom > 1f) 1f else 2f
              offset = Offset.Zero
            }) {
              if (zoom > 1f) Icon(Icons.Rounded.FitScreen, stringResource(R.string.viewer_fit))
              else Icon(Icons.Rounded.ZoomIn, stringResource(R.string.viewer_zoom))
            }
          }
          IconButton(onClick = { launch(true) }) { Icon(Icons.Rounded.Share, stringResource(R.string.action_share)) }
          IconButton(onClick = { launch(false) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.action_open_with)) }
        },
      )
    },
    bottomBar = {
      if (count > 0) Pages(page, count) { page = it }
    },
  ) { padding ->
    Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
      when {
        failed -> Column(
          Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(stringResource(R.string.viewer_failed), style = MaterialTheme.typography.titleMedium)
          Button(onClick = { launch(false) }) { Text(stringResource(R.string.action_open_with)) }
        }
        image == null -> CircularProgressIndicator()
        else -> {
          fun transform(center: Offset, pan: Offset, factor: Float) {
            val width = viewport.width.toFloat()
            val height = viewport.height.toFloat()
            val fit = minOf(width / image.width, height / image.height)
            val next = (zoom * factor).coerceIn(1f, 6f)
            val focus = center - Offset(width, height) / 2f
            val moved = focus + (offset - focus) * (next / zoom) + pan
            val x = ((image.width * fit * next - width) / 2).coerceAtLeast(0f)
            val y = ((image.height * fit * next - height) / 2).coerceAtLeast(0f)
            offset = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
            zoom = next
          }
          Box(
            Modifier.fillMaxSize().clipToBounds()
              .onSizeChanged {
                viewport = it
                offset = Offset.Zero
                zoom = 1f
              }
              .pointerInput(image) {
                detectTapGestures(onDoubleTap = { transform(it, Offset.Zero, if (zoom > 1f) 1f / zoom else 2.5f) })
              }
              .pointerInput(image) {
                detectTransformGestures { center, pan, scale, _ -> transform(center, pan, scale) }
              },
          ) {
            Image(
              bitmap = image,
              contentDescription = file.name,
              modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun Pages(page: Int, count: Int, onPage: (Int) -> Unit) {
  var preview by remember(page) { mutableIntStateOf(page) }
  val label = stringResource(R.string.viewer_page, preview + 1, count)
  Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.Center) {
    Surface(
      modifier = Modifier.widthIn(max = 520.dp),
      shape = RoundedCornerShape(32.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
      Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (count > 1) {
          IconButton(enabled = page > 0, onClick = { onPage(page - 1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
          }
          Slider(
            value = preview.toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            onValueChange = { preview = it.roundToInt() },
            onValueChangeFinished = { onPage(preview) },
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
          )
        }
        Text(
          "${preview + 1} / $count",
          Modifier.padding(horizontal = 10.dp).semantics { contentDescription = label },
          style = MaterialTheme.typography.labelLarge,
        )
        if (count > 1) {
          IconButton(enabled = page + 1 < count, onClick = { onPage(page + 1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
          }
        }
      }
    }
  }
}
