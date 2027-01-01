package com.local.filemanager.ui.viewer

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.Recognition
import com.local.filemanager.data.Word
import com.local.filemanager.data.flatten
import com.local.filemanager.data.redacted
import com.local.filemanager.data.region
import com.local.filemanager.data.screenshot
import com.local.filemanager.data.words
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Redact(path: String, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val pack = currentOcr()
  val result by produceState<Result<Bitmap>?>(null, path) {
    value = withContext(Dispatchers.IO) { runCatching { screenshot(File(path)) } }
  }
  val source = result?.getOrNull()
  val language = pack?.code
  var detected by remember(source, language) { mutableStateOf<Result<List<Word>>?>(null) }
  LaunchedEffect(source, language) {
    if (source != null && language != null) {
      detected = runCatching { Recognition(context, language).words(source) }
    }
  }

  var marks by remember(source) { mutableStateOf(emptyList<Rect>()) }
  var count by remember(source) { mutableIntStateOf(0) }
  var review by remember(source) { mutableStateOf<Bitmap?>(null) }
  var busy by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf<File?>(null) }
  var error by remember { mutableStateOf<Int?>(null) }
  val copy = review
  val active = remember(marks, count) { marks.take(count) }
  val zoom = remember(copy) { Zoom() }

  fun back() {
    when {
      busy -> return
      copy != null -> {
        review = null
        error = null
      }
      count > 0 && saved == null -> leaving = true
      else -> close()
    }
  }
  fun change(next: Int) {
    count = next
    saved = null
    error = null
  }
  fun work(task: suspend () -> Unit) {
    if (busy) return
    busy = true
    error = null
    scope.launch {
      try {
        task()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        error = R.string.editor_write
      } catch (_: OutOfMemoryError) {
        error = R.string.viewer_failed
      } finally {
        busy = false
      }
    }
  }

  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Scaffold(
      topBar = {
        CompactBar(
          title = {
            Text(
              stringResource(if (copy == null) R.string.redact_copy else R.string.redact_preview),
              maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
          },
          navigationIcon = {
            IconButton(onClick = ::back, enabled = !busy) {
              if (copy == null) Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
              else Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back))
            }
          },
          actions = {
            if (source != null && !busy) {
              if (copy == null) {
                IconButton(onClick = { change(count - 1) }, enabled = count > 0) {
                  Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
                }
                IconButton(onClick = { change(count + 1) }, enabled = count < marks.size) {
                  Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
                }
              }
              ZoomButton(zoom)
            }
          },
        )
      },
    ) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
        when {
          result == null || busy -> CircularProgressIndicator()
          source == null -> Text(stringResource(R.string.viewer_failed))
          copy != null -> DocumentLayout(
            content = {
              Picture(remember(copy) { copy.asImageBitmap() }, stringResource(R.string.redact_preview), zoom)
            },
            tools = {
              Text(stringResource(R.string.redact_flattened), style = MaterialTheme.typography.bodyMedium)
              error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
              saved?.let { Text(stringResource(R.string.editor_saved, it.name)) }
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saved == null) TextButton(
                  onClick = {
                    work {
                      saved = withContext(Dispatchers.IO) { copy.redacted(context, checkNotNull(File(path).parentFile)) }
                    }
                  },
                  modifier = Modifier.weight(1f).crystal(),
                ) { Text(stringResource(R.string.editor_copy)) }
                else TextButton(onClick = close, modifier = Modifier.weight(1f).crystal()) { Text(stringResource(R.string.review_done)) }
                ActionButton({
                  work {
                    val file = withContext(Dispatchers.IO) { copy.redacted(context, null) }
                    try {
                      context.startActivity(checkNotNull(FileSharing.buildShareIntent(context, listOf(file))))
                    } catch (_: Exception) {
                      withContext(Dispatchers.IO) { file.delete() }
                      error = R.string.share_failed
                    }
                  }
                }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                  Icon(Icons.Rounded.Share, null)
                  Text(stringResource(R.string.action_share), Modifier.padding(start = 8.dp))
                }
              }
            },
          )
          else -> DocumentLayout(
            content = {
              Covers(source, detected?.getOrNull().orEmpty(), active, zoom) { area ->
                marks = marks.take(count) + area
                change(marks.size)
              }
            },
            tools = {
              val words = detected
              when {
                words == null -> LoadingBar(Modifier.fillMaxWidth())
                words.isFailure -> Text(stringResource(R.string.ocr_error))
                words.getOrThrow().isEmpty() -> Text(stringResource(R.string.ocr_none))
              }
              Text(stringResource(R.string.redact_hint), style = MaterialTheme.typography.bodyMedium)
              error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OcrButton(pack, Modifier.weight(1f))
                ActionButton({
                  work { review = withContext(Dispatchers.Default) { source.flatten(active) } }
                }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = active.isNotEmpty()) {
                  Text(stringResource(R.string.redact_preview))
                }
              }
            },
          )
        }
      }
    }
  }
  if (leaving) Discard({ leaving = false }, close)
}

private fun List<Word>.nearest(at: Offset, padding: Float): Rect? {
  val candidates = asSequence().map { it.box }.filter {
    at.x in (it.left - padding)..(it.right + padding) && at.y in (it.top - padding)..(it.bottom + padding)
  }
  return candidates.minByOrNull {
    val dx = at.x - at.x.coerceIn(it.left.toFloat(), it.right.toFloat())
    val dy = at.y - at.y.coerceIn(it.top.toFloat(), it.bottom.toFloat())
    dx * dx + dy * dy
  }
}

@Composable
private fun Covers(source: Bitmap, words: List<Word>, marks: List<Rect>, zoom: Zoom, add: (Rect) -> Unit) {
  val image = remember(source) { source.asImageBitmap() }
  val label = stringResource(R.string.redact_hint)
  val available = remember(words, marks) {
    words.filterNot { word -> marks.any { it.contains(word.box.centerX(), word.box.centerY()) } }
  }
  val targets by rememberUpdatedState(available)
  val cover by rememberUpdatedState(add)
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  var draft by remember { mutableStateOf<Rect?>(null) }
  fun ratio() = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height) * zoom.scale
  fun origin(scale: Float) = zoom.offset + Offset(
    (viewport.width - image.width * scale) / 2f, (viewport.height - image.height * scale) / 2f,
  )
  Canvas(
    Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it; zoom.reset() }
      .semantics {
        contentDescription = label
        val scale = ratio()
        val start = origin(scale)
        customActions = available.asSequence().filter {
          val center = start + Offset(it.box.exactCenterX(), it.box.exactCenterY()) * scale
          center.x > 0 && center.x < viewport.width && center.y > 0 && center.y < viewport.height
        }.take(30).map { word ->
          CustomAccessibilityAction(word.text) { cover(word.box); true }
        }.toList()
      }
      .pointerInput(image, viewport) {
        if (viewport == IntSize.Zero) return@pointerInput
        awaitEachGesture {
          val down = awaitFirstDown()
          val scale = ratio()
          val start = origin(scale)
          val anchor = (down.position - start) / scale
          var dragging = false
          var pinching = false
          try {
            do {
              val event = awaitPointerEvent()
              if (event.changes.count { it.pressed } > 1) {
                pinching = true
                draft = null
                if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                  zoom.transform(viewport, image, event.calculateCentroid(false), event.calculatePan(), event.calculateZoom())
                }
              } else if (!pinching) {
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                if (finger.isConsumed) break
                val at = (finger.position - start) / scale
                if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) dragging = true
                if (dragging) draft = source.region(anchor.x, anchor.y, at.x, at.y)
                if (!finger.pressed) {
                  val area = if (dragging) draft else targets.nearest(at, 10.dp.toPx() / scale)
                  if (area != null) cover(area)
                }
              }
              event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
          } finally {
            draft = null
          }
        }
      },
  ) {
    val scale = ratio()
    if (scale <= 0f) return@Canvas
    val start = origin(scale)
    val line = 1.dp.toPx() / scale
    withTransform({ translate(start.x, start.y); scale(scale, scale, Offset.Zero) }) {
      drawRect(Color.White, size = Size(image.width.toFloat(), image.height.toFloat()))
      drawImage(image)
      fun outline(box: Rect, covered: Boolean) {
        val corner = Offset(box.left.toFloat(), box.top.toFloat())
        val area = Size(box.width().toFloat(), box.height().toFloat())
        if (covered) drawRect(Color.Black, corner, area)
        else drawRect(Color.Black.copy(alpha = 0.32f), corner, area, style = Stroke(line * 2f))
        drawRect(Color.White.copy(alpha = if (covered) 0.9f else 0.65f), corner, area, style = Stroke(line))
      }
      for (word in available) outline(word.box, false)
      for (box in marks) outline(box, true)
      draft?.let { outline(it, true) }
    }
  }
}
