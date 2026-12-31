package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaNight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.ScanPage
import com.local.filemanager.data.corners
import com.local.filemanager.data.exportScan
import com.local.filemanager.data.importPage
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Scan(folder: File, close: () -> Unit, saved: (File) -> Unit) {
  val context = LocalContext.current
  val pack = currentOcr()
  val scope = rememberCoroutineScope()
  val workspace = rememberSaveable { File(context.cacheDir, "scans/" + UUID.randomUUID()) }
  val camera = File(workspace, "camera.jpg")
  var pages by rememberSaveable { mutableStateOf(arrayListOf<ScanPage>()) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  var crop by rememberSaveable { mutableStateOf<FloatArray?>(null) }
  var task by remember { mutableStateOf<Job?>(null) }
  var progress by remember { mutableStateOf(0 to 0) }
  var failure by remember { mutableStateOf<Int?>(null) }
  var naming by rememberSaveable { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  val page = pages.getOrNull(index)

  LaunchedEffect(workspace) {
    withContext(Dispatchers.IO) {
      val expired = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
      workspace.parentFile?.listFiles()?.filter { it != workspace && it.lastModified() < expired }
        ?.forEach { it.deleteRecursively() }
    }
  }

  fun finish(file: File? = null) {
    scope.launch {
      withContext(Dispatchers.IO) { workspace.deleteRecursively() }
      if (file == null) close() else saved(file)
    }
  }
  fun back() {
    when {
      task != null -> task?.cancel()
      crop != null -> crop = null
      pages.isNotEmpty() -> leaving = true
      else -> finish()
    }
  }
  fun run(error: Int, block: suspend () -> Unit) {
    if (task != null) return
    failure = null
    progress = 0 to 0
    task = scope.launch {
      try {
        block()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failure = error
      } finally {
        task = null
      }
    }
  }
  fun append(sources: List<Uri?>) = run(R.string.editor_read) {
    val added = withContext(Dispatchers.IO) {
      check(workspace.isDirectory || workspace.mkdirs())
      sources.mapIndexedNotNull { i, uri ->
        ensureActive()
        progress = i to sources.size
        try {
          importPage(context, workspace, uri)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          null
        }
      }
    }
    if (added.size != sources.size) failure = R.string.editor_read
    if (added.isNotEmpty()) {
      index = pages.size
      pages = ArrayList(pages + added)
    }
  }
  val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { received ->
    if (received) append(listOf(null)) else scope.launch(Dispatchers.IO) { camera.delete() }
  }
  val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
    if (it.isNotEmpty()) append(it)
  }
  fun capture() = run(R.string.scan_camera_failed) {
    val uri = withContext(Dispatchers.IO) {
      check(workspace.isDirectory || workspace.mkdirs())
      camera.delete()
      check(camera.createNewFile())
      FileProvider.getUriForFile(context, context.packageName + ".fileprovider", camera)
    }
    photo.launch(uri)
  }
  fun choose() {
    try {
      images.launch(arrayOf("image/*"))
    } catch (_: Exception) {
      failure = R.string.editor_read
    }
  }
  fun move(to: Int) {
    pages = ArrayList(pages).apply { add(to, removeAt(index)) }
    index = to
  }
  fun replace(item: ScanPage) {
    pages = ArrayList(pages).apply { set(index, item) }
  }

  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Scaffold(
      topBar = {
        CompactBar(
          title = {
            val label = when {
              crop != null -> stringResource(R.string.scan_crop)
              page == null -> stringResource(R.string.scan_document)
              else -> stringResource(R.string.viewer_page, index + 1, pages.size)
            }
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
          },
          navigationIcon = {
            IconButton(onClick = ::back) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
          },
          actions = {
            if (page != null && task == null && crop == null) {
              IconButton(onClick = ::capture) { Icon(Icons.Rounded.AddAPhoto, stringResource(R.string.scan_camera)) }
              IconButton(onClick = ::choose) { Icon(Icons.Rounded.AddPhotoAlternate, stringResource(R.string.scan_images)) }
            }
          },
        )
      },
    ) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
        when {
          task != null -> Column(
            Modifier.widthIn(max = 420.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            val (done, total) = progress
            if (total > 0) Text(stringResource(R.string.viewer_page, done + 1, total))
            LoadingBar(Modifier.fillMaxWidth())
            TextButton(onClick = ::back, modifier = Modifier.crystal()) { Text(stringResource(R.string.rename_cancel)) }
          }
          page == null -> Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.DocumentScanner, null, Modifier.size(56.dp))
            Text(stringResource(R.string.scan_hint), style = MaterialTheme.typography.bodyLarge)
            ActionButton(::capture, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
              Icon(Icons.Rounded.PhotoCamera, null)
              Text(stringResource(R.string.scan_camera), Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = ::choose, modifier = Modifier.fillMaxWidth().crystal()) {
              Icon(Icons.Rounded.PhotoLibrary, null)
              Text(stringResource(R.string.scan_images), Modifier.padding(start = 8.dp))
            }
          }
          else -> DocumentLayout(
            content = {
              val editing = crop != null
              val image = preview(page, 1600, editing)
              when {
                image == null -> CircularProgressIndicator()
                image.isFailure -> Text(stringResource(R.string.viewer_failed))
                editing -> Crop(image.getOrThrow(), crop ?: page.crop) { crop = it }
                else -> Picture(image.getOrThrow(), stringResource(R.string.viewer_page, index + 1, pages.size), remember(page) { Zoom() })
              }
            },
            tools = {
              val points = crop
              if (points != null) {
                Text(stringResource(R.string.scan_corners), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  IconButton(onClick = { crop = corners() }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.CropFree, stringResource(R.string.viewer_fit))
                  }
                  ActionButton({
                    replace(page.copy(crop = points))
                    crop = null
                  }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.review_done)) }
                }
              } else {
                PageStrip(pages, index, { it.file.name }, { preview(it, 180)?.getOrNull() }) { index = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                  IconButton(onClick = { move(index - 1) }, enabled = index > 0, modifier = Modifier.crystal()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.home_up, (index + 1).toString()))
                  }
                  IconButton(onClick = { crop = page.crop }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.Crop, stringResource(R.string.scan_crop))
                  }
                  IconButton(onClick = { replace(page.rotate()) }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.RotateRight, stringResource(R.string.scan_rotate))
                  }
                  IconButton(onClick = {
                    pages = ArrayList(pages).apply { removeAt(index) }
                    index = index.coerceAtMost(pages.lastIndex).coerceAtLeast(0)
                    scope.launch(Dispatchers.IO) { page.file.delete() }
                  }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.scan_remove))
                  }
                  IconButton(onClick = { move(index + 1) }, enabled = index < pages.lastIndex, modifier = Modifier.crystal()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.home_down, (index + 1).toString()))
                  }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OcrButton(pack, Modifier.weight(1f))
                  ActionButton({ naming = true }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = pack != null) {
                    Text(stringResource(R.string.scan_save))
                  }
                }
              }
            },
          )
        }
      }
    }
  }
  if (naming) NamePdf({ naming = false }) { name ->
    naming = false
    val code = pack?.code ?: return@NamePdf
    run(R.string.scan_failed) {
      val file = exportScan(context, folder, pages, code, name) { progress = it to pages.size }
      finish(file)
    }
  }
  if (leaving) Discard({ leaving = false }) { leaving = false; finish() }
  failure?.let { message ->
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { failure = null },
      text = { Text(stringResource(message)) },
      confirmButton = { TextButton({ failure = null }) { Text(stringResource(R.string.rename_confirm)) } },
    )
  }
}

@Composable
internal fun Discard(dismiss: () -> Unit, confirm: () -> Unit) {
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(stringResource(R.string.editor_unsaved)) },
    confirmButton = { TextButton(confirm, modifier = Modifier.crystal()) { Text(stringResource(R.string.editor_discard)) } },
    dismissButton = { TextButton(dismiss, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

@Composable
private fun NamePdf(close: () -> Unit, save: (String) -> Unit) {
  var name by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())) }
  val base = name.trim().let { if (it.endsWith(".pdf", true)) it.dropLast(4) else it }
  val valid = FileOperations.isValidName(base) && FileOperations.isValidName("$base.pdf") && base.none { it.isISOControl() }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(R.string.scan_save)) },
    text = {
      OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text(stringResource(R.string.rename_label)) },
        suffix = { if (!name.endsWith(".pdf", true)) Text(".pdf") },
        isError = !valid, supportingText = { if (!valid) Text(stringResource(R.string.rename_error_invalid)) },
      )
    },
    confirmButton = { ActionButton({ save("$base.pdf") }, enabled = valid) { Text(stringResource(R.string.editor_save)) } },
    dismissButton = { TextButton(close, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

@Composable
internal fun DocumentLayout(content: @Composable BoxScope.() -> Unit, tools: @Composable ColumnScope.() -> Unit) {
  val aqua = LocalAqua.current
  val colors = MaterialTheme.colorScheme
  val desk = if (aqua) Modifier.background(colors.surfaceContainerHighest)
    else Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
  BoxWithConstraints(Modifier.fillMaxSize().then(desk)) {
    val side = maxWidth > maxHeight && maxWidth >= 520.dp
    val limit = maxHeight * 0.55f
    val scroll = rememberScrollState()
    val preview = if (aqua) Modifier.padding(12.dp).clipToBounds() else Modifier
    val inspector = if (aqua) {
      val finish = listOf(if (AquaNight) Color(0xFF424347) else Color(0xFFF9F9F9), colors.surfaceVariant)
      Modifier.background(if (side) Brush.horizontalGradient(finish) else Brush.verticalGradient(finish))
        .border(1.dp, colors.outlineVariant).verticalScroll(scroll).padding(10.dp)
    } else null
    if (side) {
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight().then(preview), contentAlignment = Alignment.Center, content = content)
        Column(
          if (inspector != null) Modifier.width(292.dp).fillMaxHeight().then(inspector)
          else Modifier.width(268.dp).padding(start = 12.dp).verticalScroll(scroll),
          verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
          content = tools,
        )
      }
    } else {
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().then(preview), contentAlignment = Alignment.Center, content = content)
        Column(
          Modifier.widthIn(max = 510.dp).heightIn(max = limit).then(inspector
            ?: Modifier.verticalScroll(scroll).padding(top = 8.dp)),
          verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
          content = tools,
        )
      }
    }
  }
}

private val previews = Dispatchers.IO.limitedParallelism(2)

@Composable
private fun preview(page: ScanPage, edge: Int, uncut: Boolean = false): Result<ImageBitmap>? {
  var image by remember(page, edge, uncut) { mutableStateOf<Result<ImageBitmap>?>(null) }
  LaunchedEffect(page, edge, uncut) {
    image = withContext(previews) { runCatching { page.render(edge, uncut).asImageBitmap() } }
  }
  return image
}

@Composable
internal fun <T> PageStrip(
  pages: List<T>, active: Int, id: (T) -> Any, thumbnail: @Composable (T) -> ImageBitmap?, select: (Int) -> Unit,
) {
  val state = rememberLazyListState()
  LaunchedEffect(active, pages.size) {
    if (state.layoutInfo.visibleItemsInfo.none { it.index == active }) state.scrollToItem(active)
  }
  LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
    itemsIndexed(pages, key = { _, page -> id(page) }) { i, page ->
      val image = thumbnail(page)
      val colors = MaterialTheme.colorScheme
      val aqua = LocalAqua.current
      val shape = if (aqua) RoundedCornerShape(2.dp) else MaterialTheme.shapes.medium
      val pageName = stringResource(R.string.viewer_page, i + 1, pages.size)
      Box(
        Modifier.size(56.dp, 72.dp).clip(shape).background(when {
          aqua && active == i -> colors.primaryContainer
          aqua -> colors.surface
          else -> colors.surfaceContainer
        }).then(when {
          active == i -> Modifier.border(2.dp, colors.primary, shape)
          aqua -> Modifier.border(1.dp, colors.outlineVariant, shape)
          else -> Modifier
        })
          .semantics { selected = active == i; contentDescription = pageName }.clickable { select(i) }.padding(4.dp),
        contentAlignment = Alignment.Center,
      ) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
        Text(
          (i + 1).toString(), Modifier.align(Alignment.BottomEnd).background(colors.surface, shape).padding(horizontal = 4.dp),
          style = MaterialTheme.typography.labelSmall,
        )
      }
    }
  }
}

private fun FloatArray.convex() = (0..6 step 2).all { i ->
  val a = (i + 2) % 8
  val b = (i + 4) % 8
  (this[a] - this[i]) * (this[b + 1] - this[i + 1]) - (this[b] - this[i]) * (this[a + 1] - this[i + 1]) > 0.005f
}

@Composable
private fun Crop(image: ImageBitmap, crop: FloatArray, set: (FloatArray) -> Unit) {
  val current by rememberUpdatedState(crop)
  Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.aspectRatio(image.width.toFloat() / image.height)) {
      Image(image, stringResource(R.string.scan_crop), Modifier.fillMaxSize())
      Canvas(Modifier.matchParentSize().pointerInput(image) {
        var handle = 0
        detectDragGestures(
          onDragStart = { start ->
            handle = (0..6 step 2).minBy { i ->
              (Offset(current[i] * size.width, current[i + 1] * size.height) - start).getDistanceSquared()
            }
          },
        ) { change, _ ->
          change.consume()
          val next = current.copyOf()
          next[handle] = (change.position.x / size.width).coerceIn(0f, 1f)
          next[handle + 1] = (change.position.y / size.height).coerceIn(0f, 1f)
          if (next.convex()) set(next)
        }
      }) {
        val points = (0..6 step 2).map { Offset(crop[it] * size.width, crop[it + 1] * size.height) }
        val outline = Path().apply {
          moveTo(points[0].x, points[0].y)
          for (point in points.drop(1)) lineTo(point.x, point.y)
          close()
        }
        drawPath(Path().apply {
          fillType = PathFillType.EvenOdd
          addRect(Rect(Offset.Zero, size))
          addPath(outline)
        }, Color.Black.copy(alpha = 0.56f))
        drawPath(outline, Color.Black, style = Stroke(3.dp.toPx()))
        drawPath(outline, Color.White, style = Stroke(1.5.dp.toPx()))
        for (point in points) {
          drawCircle(Color.Black, 10.dp.toPx(), point)
          drawCircle(Color.White, 8.dp.toPx(), point)
        }
      }
    }
  }
}
