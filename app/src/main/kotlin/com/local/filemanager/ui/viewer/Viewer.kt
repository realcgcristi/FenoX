package com.local.filemanager.ui.viewer

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.local.filemanager.ui.theme.AquaSlider as Slider
import androidx.compose.material3.SliderDefaults
import com.local.filemanager.ui.theme.Notice as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import androidx.compose.foundation.layout.RowScope
import com.local.filemanager.ui.theme.AeroStrip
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
import androidx.compose.ui.graphics.Color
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
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.ui.theme.source
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val rendering = Dispatchers.IO.limitedParallelism(1)

fun viewable(name: String): Boolean = when (name.substringAfterLast('.', "").lowercase()) {
  in com.local.filemanager.data.rawExtensions, in layered -> true
  "pdf", "jpg", "jpeg", "png", "gif", "webp", "bmp" -> true
  "heic", "heif" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
  "avif" -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  else -> false
}

private fun bitmap(file: File, index: Int, edge: Int): Pair<ImageBitmap, Int> {
  if (file.extension.lowercase() in layered) return file.layer(index, edge).let { it.bitmap.asImageBitmap() to it.names.size }
  if (file.extension.lowercase() in com.local.filemanager.data.rawExtensions) return file.fullRaw(edge).asImageBitmap() to 0
  if (!file.extension.equals("pdf", true)) return ThumbnailLoader.image(file, edge).asImageBitmap() to 0
  val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  val (bitmap, count) = ThumbnailLoader.page(descriptor, index, edge)
  return bitmap.asImageBitmap() to count
}

internal suspend fun render(file: File, page: Int, edge: Int): Pair<ImageBitmap, Int>? =
  withContext(rendering) { runCatching { bitmap(file, page, edge) }.getOrNull() }

internal class Zoom {
  var scale by mutableFloatStateOf(1f)
  var offset by mutableStateOf(Offset.Zero)

  fun transform(viewport: IntSize, image: ImageBitmap, center: Offset, pan: Offset, factor: Float) {
    val width = viewport.width.toFloat()
    val height = viewport.height.toFloat()
    val fit = minOf(width / image.width, height / image.height)
    val next = (scale * factor).coerceIn(1f, 6f)
    val focus = center - Offset(width, height) / 2f
    val moved = focus + (offset - focus) * (next / scale) + pan
    val x = ((image.width * fit * next - width) / 2).coerceAtLeast(0f)
    val y = ((image.height * fit * next - height) / 2).coerceAtLeast(0f)
    offset = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
    scale = next
  }

  fun reset(value: Float = 1f) {
    scale = value
    offset = Offset.Zero
  }
}

internal class PdfCopy(val key: String, val save: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Viewer(
  path: String, onBack: () -> Unit, initialPage: Int, copy: PdfCopy? = null,
  open: ((String) -> Unit)? = null, edit: ((Int) -> Unit)? = null,
) {
  val context = LocalContext.current
  val file = remember(path) { File(path) }
  if (file.extension.lowercase() in layered) return Layers(file, onBack)
  val resources = LocalResources.current
  val metrics = resources.displayMetrics
  val edge = (maxOf(metrics.widthPixels, metrics.heightPixels) * 2).coerceIn(1600, 3072)
  val pdf = file.extension.equals("pdf", true)
  var start by rememberSaveable(path) { mutableIntStateOf(initialPage) }
  var document by remember(path) { mutableStateOf<Reader?>(null) }
  var frame by remember(path) { mutableStateOf<ImageBitmap?>(null) }
  var failed by remember(path) { mutableStateOf(false) }
  val zoom = remember(path) { Zoom() }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var password by remember(path) { mutableStateOf<String?>(null) }
  var locked by remember(path) { mutableStateOf(false) }
  if (locked) AskPassword(file.name, password != null, onBack) { value ->
    if (value != password) {
      locked = false
      password = value
    }
  }
  LaunchedEffect(file, if (pdf) 0 else edge, password) {
    if (pdf) {
      try {
        readPdf(context.applicationContext, file, start, copy?.key, password) {
          document = it
          start = -1
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: SecurityException) {
        locked = true
      } catch (_: Exception) {
        failed = true
      }
    } else {
      frame = render(file, 0, edge)?.first
      failed = frame == null
    }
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

  val reader = document
  val page = reader?.page ?: 0
  val slider = remember(reader) { MutableInteractionSource() }
  var scrub by remember(reader, page) { mutableIntStateOf(page) }
  var searching by rememberSaveable(path) { mutableStateOf(false) }
  var tool by remember(path) { mutableStateOf<Boolean?>(null) }
  if (open != null) tool?.let { searchable -> PdfProcess(file, searchable, { tool = null }) { open(it.path) } }
  if (reader?.picker != null) Destinations(reader)
  var reading by rememberSaveable(path) { mutableIntStateOf(-1) }
  if (reading >= 0) ReadText(file, reading) { reading = -1 }
  var details by rememberSaveable(path) { mutableStateOf(false) }
  if (details) Metadata(path) { details = false }
  var redacting by remember(path) { mutableStateOf(false) }
  if (redacting) Redact(path) { redacting = false }

  val image = frame
  val glass = LocalGlass.current
  val colors = MaterialTheme.colorScheme
  val backdrop = rememberGlass()
  Scaffold(
    modifier = if (searching) Modifier.imePadding() else Modifier,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      val commands: @Composable RowScope.() -> Unit = {
        if (reader != null) {
          IconButton(onClick = { searching = true }, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.Search, stringResource(R.string.reader_find))
          }
          if (password == null && edit != null) IconButton(onClick = { edit(page) }, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.Edit, stringResource(R.string.pdf_edit))
          }
          if (copy != null) IconButton(onClick = copy.save, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.Save, stringResource(R.string.editor_copy))
          }
        }
        if (image != null || reader != null && password == null) {
          IconButton(onClick = { reading = page }, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.DocumentScanner, stringResource(R.string.ocr_read))
          }
        }
        if (image != null) ZoomButton(zoom)
        if (copy == null || reader != null) Box {
          var menu by remember { mutableStateOf(false) }
          IconButton(onClick = { menu = true }, modifier = Modifier.crystal()) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options))
          }
          ActionMenu(menu, { menu = false }) {
            if (reader != null) {
              PdfActions(reader) { menu = false }
              DropdownMenuItem(
                text = { Text(stringResource(R.string.bookmarks)) },
                leadingIcon = { Icon(Icons.Rounded.Bookmarks, null) },
                onClick = { menu = false; reader.picker = Reader.Picker.Bookmarks },
              )
              if (open != null && password == null) DropdownMenuItem(
                text = { Text(stringResource(R.string.pdf_compress)) },
                leadingIcon = { Icon(Icons.Rounded.Compress, null) },
                onClick = { menu = false; tool = false },
              )
              if (open != null && password == null) DropdownMenuItem(
                text = { Text(stringResource(R.string.pdf_searchable)) },
                leadingIcon = { Icon(Icons.Rounded.TextSnippet, null) },
                onClick = { menu = false; tool = true },
              )
              val reset = reader.scale > 1f
              DropdownMenuItem(
                text = { Text(stringResource(if (reset) R.string.viewer_fit else R.string.viewer_zoom)) },
                leadingIcon = { Icon(if (reset) Icons.Rounded.FitScreen else Icons.Rounded.ZoomIn, null) },
                onClick = { menu = false; reader.toggleZoom() },
              )
            }
            if (image != null) DropdownMenuItem(
              text = { Text(stringResource(R.string.image_metadata)) },
              leadingIcon = { Icon(Icons.Rounded.Info, null) },
              onClick = { menu = false; details = true },
            )
            if (image != null) DropdownMenuItem(
              text = { Text(stringResource(R.string.redact_copy)) },
              leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
              onClick = { menu = false; redacting = true },
            )
            if (copy == null) DropdownMenuItem(
              text = { Text(stringResource(R.string.action_share)) },
              leadingIcon = { Icon(Icons.Rounded.Share, null) },
              onClick = { menu = false; launch(true) },
            )
            if (copy == null) DropdownMenuItem(
              text = { Text(stringResource(R.string.action_open_with)) },
              leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
              onClick = { menu = false; launch(false) },
            )
          }
        }
      }
      if (reader != null && searching) {
        val recognize: (() -> Unit)? = if (open == null || password != null) null else {
          { searching = false; tool = true }
        }
        PdfSearch(file, reader, { searching = false }, recognize)
      } else if (LocalAqua.current) {
        AquaHeader(file.name, onBack, commands)
      } else if (LocalAero.current) Column {
        AeroHeading(file.name, onBack, if (pdf) "Article" else "Image")
        AeroStrip { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, content = commands) }
      } else TopAppBar(
        modifier = if (glass) {
          Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .padding(horizontal = 12.dp, vertical = 6.dp).glass(backdrop)
        } else Modifier,
        windowInsets = if (glass) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets,
        colors = if (glass) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
          else TopAppBarDefaults.topAppBarColors(),
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.crystal()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back))
          }
        },
        actions = commands,
      )
    },
    bottomBar = {
      if (reader != null && !searching) Pages(
        page, reader.count, Modifier.glass(backdrop, RoundedCornerShape(32.dp)), reader = reader,
        slider = slider, onScrub = { scrub = it },
      ) { reader.jump(it) }
    },
  ) { padding ->
    val workbench = if (LocalAqua.current && (reader != null || image != null)) {
      Modifier.background(colors.surfaceContainerHighest)
    } else Modifier
    Box(Modifier.fillMaxSize().source(backdrop).ground().padding(padding).then(workbench), contentAlignment = Alignment.Center) {
      when {
        failed -> Column(
          Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(stringResource(R.string.viewer_failed), style = MaterialTheme.typography.titleMedium)
          val open = copy?.save ?: { launch(false) }
          val label = stringResource(if (copy == null) R.string.action_open_with else R.string.editor_copy)
          if (LocalAqua.current) ActionButton(open) { Text(label) }
          else Button(
            onClick = open,
            modifier = Modifier.crystal(selected = true),
            colors = if (glass) ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onPrimary)
              else ButtonDefaults.buttonColors(),
          ) { Text(label) }
        }
        reader != null -> Continuous(reader)
        image == null -> CircularProgressIndicator()
        else -> Picture(image, file.name, zoom, source = file)
      }
      if (reader != null && !searching && slider.collectIsDraggedAsState().value) {
        Surface(
          modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
          shape = MaterialTheme.shapes.medium, shadowElevation = 6.dp,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
          Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PagePreview(reader, scrub, Modifier.size(108.dp, 136.dp))
            Text(stringResource(R.string.viewer_page, scrub + 1, reader.count),
              Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

@Composable
internal fun ZoomButton(zoom: Zoom, modifier: Modifier = Modifier) {
  val enlarged = zoom.scale > 1f
  IconButton(
    modifier = if (enlarged) modifier.crystal(selected = true) else modifier,
    onClick = { zoom.reset(if (enlarged) 1f else 2f) },
  ) {
    if (enlarged) {
      val colors = MaterialTheme.colorScheme
      Icon(
        Icons.Rounded.FitScreen, stringResource(R.string.viewer_fit),
        tint = if (LocalGlass.current) colors.onPrimary else colors.onSurface,
      )
    } else Icon(Icons.Rounded.ZoomIn, stringResource(R.string.viewer_zoom))
  }
}

@Composable
internal fun Picture(image: ImageBitmap, name: String, zoom: Zoom, paging: Boolean = false, source: File? = null) {
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  fun transform(center: Offset, pan: Offset, factor: Float) = zoom.transform(viewport, image, center, pan, factor)

  val gestures = if (paging) {
    val state = rememberTransformableState { factor, pan, _ ->
      transform(Offset(viewport.width / 2f, viewport.height / 2f), pan, factor)
    }
    Modifier.transformable(state, canPan = { zoom.scale > 1f })
  } else Modifier.pointerInput(image) {
    detectTransformGestures { center, pan, scale, _ -> transform(center, pan, scale) }
  }
  Box(
    Modifier.fillMaxSize().then(if (LocalGlass.current && !paging) Modifier else Modifier.clipToBounds())
      .onSizeChanged {
        viewport = it
        zoom.reset()
      }
      .pointerInput(image) {
        detectTapGestures(onDoubleTap = { transform(it, Offset.Zero, if (zoom.scale > 1f) 1f / zoom.scale else 2.5f) })
      }
      .then(gestures),
  ) {
    Detail(image, name, zoom, source, viewport)
  }
}

@Composable
internal fun Pages(
  page: Int, count: Int, modifier: Modifier, compact: Boolean = false, reader: Reader? = null,
  slider: MutableInteractionSource = remember { MutableInteractionSource() },
  onScrub: (Int) -> Unit = {}, onPage: (Int) -> Unit,
) {
  var preview by remember(page) { mutableIntStateOf(page) }
  val label = stringResource(R.string.viewer_page, preview + 1, count)
  val aqua = LocalAqua.current
  val footer = when {
    aqua && compact -> Modifier.padding(horizontal = 10.dp)
    aqua -> Modifier.alloy().navigationBarsPadding().padding(horizontal = 4.dp)
    else -> Modifier.navigationBarsPadding().padding(if (compact) 4.dp else 12.dp)
  }
  Box(Modifier.fillMaxWidth().then(footer), contentAlignment = Alignment.Center) {
    Surface(
      modifier = Modifier.widthIn(max = 520.dp).then(modifier),
      shape = if (aqua || LocalMetro.current || LocalAero.current) MaterialTheme.shapes.large else RoundedCornerShape(32.dp),
      color = if (aqua || LocalGlass.current) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
    ) {
      Row(if (aqua) Modifier else Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (count > 1) {
          if (!compact) IconButton(modifier = Modifier.crystal(), enabled = page > 0, onClick = { onPage(page - 1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
          }
          Slider(
            value = preview.toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            interactionSource = slider,
            colors = if (LocalMetro.current) SliderDefaults.colors(
              inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .8f),
            ) else SliderDefaults.colors(),
            onValueChange = {
              preview = it.roundToInt()
              onScrub(preview)
            },
            onValueChangeFinished = { onPage(preview) },
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
          )
        }
        if (reader != null) {
          val action = stringResource(R.string.reader_jump)
          TextButton(
            onClick = { reader.picker = Reader.Picker.Pages },
            modifier = Modifier.semantics { contentDescription = action },
          ) {
            Text("${preview + 1} / $count", style = MaterialTheme.typography.labelLarge, maxLines = 1)
          }
        } else Text(label, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelLarge)
        if (count > 1 && !compact) {
          IconButton(modifier = Modifier.crystal(), enabled = page + 1 < count, onClick = { onPage(page + 1) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
          }
        }
        if (reader != null) Bookmark(reader, page)
      }
    }
  }
}
