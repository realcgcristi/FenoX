package com.local.filemanager.ui.viewer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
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
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.ScanPage
import com.local.filemanager.data.ScanTone
import com.local.filemanager.data.straighten
import com.local.filemanager.data.corners
import com.local.filemanager.data.ScanBatch
import com.local.filemanager.data.ScanDraft
import com.local.filemanager.data.detect
import com.local.filemanager.data.OcrPack
import com.local.filemanager.data.OcrPacks
import com.local.filemanager.data.PackStatus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.local.filemanager.ui.theme.Meter
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.settings.native
import com.local.filemanager.ui.settings.OcrLanguages
import com.local.filemanager.ui.theme.AquaCheck
import com.local.filemanager.ui.theme.AquaRadio
import com.local.filemanager.ui.theme.AquaSlider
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Scan(folder: File, close: () -> Unit, saved: (File) -> Unit) {
  val context = LocalContext.current
  val pack = currentOcr()
  val scope = rememberCoroutineScope()
  val batch = remember(folder) { ScanBatch(context.applicationContext, folder) }
  val library = OcrPacks.get(context)
  val catalog by library.catalog.collectAsStateWithLifecycle()
  val tasks by library.status.collectAsStateWithLifecycle()
  val camera = batch.camera
  var draft by remember(batch) { mutableStateOf(ScanDraft()) }
  val pages = draft.pages
  val index = draft.index
  val page = pages.getOrNull(index)
  val selected = draft.languages.ifEmpty { listOfNotNull(pack?.code) }
  val installed = catalog.installed.filter { tasks[it] != PackStatus.Removing }
  val ready = selected.isNotEmpty() && installed.containsAll(selected)
  val label = selected.joinToString(" + ") { code -> catalog.packs.find { it.code == code }?.native() ?: code }
  val worker = draft.worker
  var loading by remember(batch) { mutableStateOf(true) }
  var locked by remember(batch) { mutableStateOf(false) }
  var resume by remember(batch) { mutableStateOf(false) }
  var pending by remember(batch) { mutableStateOf<List<Uri?>>(emptyList()) }
  var crop by remember { mutableStateOf<FloatArray?>(null) }
  var fold by remember { mutableStateOf<Float?>(null) }
  var reverse by rememberSaveable { mutableStateOf(false) }
  var cleanup by remember(page) { mutableStateOf<ScanPage?>(null) }
  var task by remember { mutableStateOf<Job?>(null) }
  val slow by produceState(false, task) {
    value = false
    if (task != null) {
      kotlinx.coroutines.delay(200)
      value = true
    }
  }
  var progress by remember { mutableStateOf(0 to 0) }
  var failure by remember { mutableStateOf<Int?>(null) }
  var languages by rememberSaveable { mutableStateOf(false) }
  var naming by rememberSaveable { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }

  LaunchedEffect(batch) {
    try {
      draft = withContext(Dispatchers.IO) { batch.recover() }
      resume = draft.worker.isEmpty() && (draft.pages.isNotEmpty() || draft.pending.isNotEmpty())
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      locked = true
      failure = R.string.editor_read
    } finally {
      loading = false
    }
  }

  LaunchedEffect(worker) {
    if (worker.isEmpty()) return@LaunchedEffect
    try {
      val info = batch.manager.getWorkInfoByIdFlow(UUID.fromString(worker)).first { state ->
        if (state != null) {
          progress = state.progress.getInt("done", 0) to state.progress.getInt("total", draft.total)
        }
        state == null || state.state.isFinished
      }
      val cancelled = info?.state == WorkInfo.State.CANCELLED
      val (current, result) = withContext(Dispatchers.IO) {
        val stored = batch.read()
        val exported = batch.published(stored)
        when {
          exported != null -> {
            batch.discard(stored)
            ScanDraft() to exported
          }
          stored.worker == worker -> {
            val stopped = batch.stopped(stored)
            (if (cancelled && stopped.pending.none(String::isEmpty)) batch.abandon(stopped) else stopped) to null
          }
          else -> stored to info?.outputData?.getString("result")?.let(::File)
        }
      }
      draft = current
      if (result != null) saved(result)
      else if (cancelled) resume = current.pending.isNotEmpty()
      else if (info?.state != WorkInfo.State.SUCCEEDED) {
        resume = current.pending.isNotEmpty()
        failure = if (current.name.isEmpty()) R.string.editor_read else R.string.scan_failed
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      locked = true
      failure = R.string.scan_failed
    }
  }

  fun run(error: Int, block: suspend () -> Unit) {
    if (task != null || worker.isNotEmpty() || loading || locked) return
    failure = null
    val job = scope.launch(start = CoroutineStart.LAZY) {
      try {
        block()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failure = error
        withContext(Dispatchers.IO) { runCatching { batch.recover() }.getOrNull() }?.let {
          draft = it
          resume = it.worker.isEmpty() && it.pending.isNotEmpty()
        }
      } finally {
        task = null
      }
    }
    task = job
    job.start()
  }
  fun commit(next: ScanDraft) = run(R.string.scan_failed) {
    draft = withContext(Dispatchers.IO) { batch.save(next) }
  }
  fun discard() = run(R.string.scan_failed) {
    withContext(Dispatchers.IO) { batch.discard(draft) }
    close()
  }
  fun back() {
    when {
      task != null -> return
      loading || locked || worker.isNotEmpty() -> close()
      cleanup != null -> cleanup = null
      crop != null -> { crop = null; fold = null }
      pages.isNotEmpty() || draft.pending.isNotEmpty() -> leaving = true
      else -> discard()
    }
  }
  fun start(next: ScanDraft, images: List<Uri?> = emptyList()) = run(R.string.scan_failed) {
    progress = 0 to (next.total + images.count { it != null || next.pending.none(String::isEmpty) })
    draft = withContext(Dispatchers.IO) { batch.launch(next, images) }
  }
  val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { received ->
    if (received) pending = listOf(null) else run(R.string.scan_camera_failed) {
      draft = withContext(Dispatchers.IO) { batch.recover() }
      resume = draft.pending.isNotEmpty()
    }
  }
  val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
    if (it.isNotEmpty()) pending = it
  }
  LaunchedEffect(pending, loading, task) {
    if (pending.isNotEmpty() && !loading && task == null && worker.isEmpty() && !locked) {
      resume = false
      start(draft.copy(name = ""), pending)
      pending = emptyList()
    }
  }
  fun capture() = run(R.string.scan_camera_failed) {
    draft = withContext(Dispatchers.IO) { batch.prepare(draft) }
    photo.launch(FileProvider.getUriForFile(context, context.packageName + ".fileprovider", camera))
  }
  fun choose() {
    try {
      images.launch(arrayOf("image/*"))
    } catch (_: Exception) {
      failure = R.string.editor_read
    }
  }
  fun move(to: Int) = commit(draft.copy(pages = ArrayList(pages).apply { add(to, removeAt(index)) }, index = to))
  fun replace(item: ScanPage) = commit(draft.copy(pages = ArrayList(pages).apply { set(index, item) }))

  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Scaffold(
      topBar = {
        CompactBar(
          title = {
            val label = when {
              cleanup != null -> stringResource(R.string.scan_cleanup)
              fold != null -> stringResource(R.string.documents_spread)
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
            if (page != null && task == null && worker.isEmpty() && crop == null && cleanup == null && !loading && !locked) {
              IconButton(onClick = ::capture) { Icon(Icons.Rounded.AddAPhoto, stringResource(R.string.scan_camera)) }
              IconButton(onClick = ::choose) { Icon(Icons.Rounded.AddPhotoAlternate, stringResource(R.string.scan_images)) }
            }
          },
        )
      },
    ) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
        when {
          loading || slow || locked -> CircularProgressIndicator()
          worker.isNotEmpty() -> Column(
            Modifier.widthIn(max = 420.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            val (done, total) = progress
            if (total > 0) {
              Text(stringResource(R.string.viewer_page, minOf(done + 1, total), total))
              Meter({ done.toFloat() / total }, Modifier.fillMaxWidth())
            } else LoadingBar(Modifier.fillMaxWidth())
            ActionButton(close) { Text(stringResource(R.string.scan_background)) }
            TextButton(onClick = { batch.manager.cancelWorkById(UUID.fromString(worker)) }, modifier = Modifier.crystal()) {
              Text(stringResource(R.string.rename_cancel))
            }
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
              val image = preview(cleanup ?: page, if (cleanup != null) 1024 else 1600, editing)
              when {
                image == null -> CircularProgressIndicator()
                image.isFailure -> Text(stringResource(R.string.viewer_failed))
                editing -> Crop(image.getOrThrow(), crop ?: page.crop, fold) { crop = it }
                else -> Picture(image.getOrThrow(), stringResource(R.string.viewer_page, index + 1, pages.size), remember(cleanup ?: page) { Zoom() })
              }
            },
            tools = {
              val points = crop
              val adjusted = cleanup
              if (adjusted != null) {
                Filters(adjusted, pages.size > 1, { cleanup = it }) { all ->
                  val result = pages.mapIndexed { i, item ->
                    when {
                      i == index -> adjusted
                      all -> item.copy(tone = adjusted.tone)
                      else -> item
                    }
                  }
                  commit(draft.copy(pages = result))
                  cleanup = null
                }
              } else if (points != null) {
                val binding = fold
                if (binding != null) {
                  val description = stringResource(R.string.documents_gutter)
                  AquaSlider(binding, { fold = it }, Modifier.fillMaxWidth().semantics { contentDescription = description },
                    valueRange = 0.15f..0.85f)
                  Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).toggleable(reverse, role = Role.Checkbox) { reverse = it },
                    verticalAlignment = Alignment.CenterVertically) {
                    AquaCheck(reverse, null)
                    Text(stringResource(R.string.documents_right), Modifier.padding(start = 9.dp))
                  }
                }
                Text(stringResource(R.string.scan_corners), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  IconButton(onClick = { crop = corners() }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.CropFree, stringResource(R.string.viewer_fit))
                  }
                  ActionButton({
                    run(R.string.scan_failed) {
                      draft = withContext(Dispatchers.IO) {
                        val parts = if (binding == null) listOf(points) else points.split(binding).let {
                          if (reverse) it.asReversed() else it
                        }
                        val result = parts.map {
                          require(it.convex())
                          page.copy(crop = it, angle = 0f).straighten()
                        }
                        batch.save(draft.copy(pages = ArrayList(pages).apply {
                          removeAt(index)
                          addAll(index, result)
                        }))
                      }
                      crop = null
                      fold = null
                    }
                  }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.review_done)) }
                }
              } else {
                PageStrip(pages, index, { pages.indexOf(it) }, { preview(it, 180)?.getOrNull() }) {
                  draft = draft.copy(index = it)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
                  IconButton(onClick = { move(index - 1) }, enabled = index > 0, modifier = Modifier.crystal()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.home_up, (index + 1).toString()))
                  }
                  IconButton(onClick = { crop = page.crop }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.Crop, stringResource(R.string.scan_crop))
                  }
                  IconButton(onClick = {
                    fold = .5f
                    val c = page.crop
                    // auto-crop can lock onto just one page of a spread
                    crop = if (c[0] + c[6] > .7f || c[2] + c[4] < 1.3f) corners() else c
                  }, enabled = pages.size < 10000, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.MenuBook, stringResource(R.string.documents_spread))
                  }
                  IconButton(onClick = { cleanup = page }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.scan_cleanup))
                  }
                  IconButton(onClick = { replace(page.rotate()) }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.RotateRight, stringResource(R.string.scan_rotate))
                  }
                  IconButton(onClick = {
                    run(R.string.scan_failed) {
                      val remaining = ArrayList(pages).apply { removeAt(index) }
                      val next = draft.copy(pages = remaining, index = index.coerceIn(0, remaining.lastIndex.coerceAtLeast(0)))
                      draft = withContext(Dispatchers.IO) {
                        batch.save(next).also { if (remaining.none { it.file == page.file }) page.file.delete() }
                      }
                    }
                  }, modifier = Modifier.crystal()) {
                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.scan_remove))
                  }
                  IconButton(onClick = { move(index + 1) }, enabled = index < pages.lastIndex, modifier = Modifier.crystal()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.home_down, (index + 1).toString()))
                  }
                }
                TextButton(onClick = {
                  run(R.string.editor_read) {
                    draft = withContext(Dispatchers.IO) {
                      val item = page.detect()
                      batch.save(draft.copy(pages = ArrayList(pages).apply { set(index, item) }))
                    }
                  }
                }, modifier = Modifier.fillMaxWidth().crystal()) {
                  Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp))
                  Text(stringResource(R.string.scan_detect), Modifier.padding(start = 6.dp))
                }
                if (!ready && pack != null) Text(stringResource(R.string.scan_missing_pack), color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  TextButton({ languages = true }, Modifier.weight(1f).heightIn(min = 48.dp).crystal()) {
                    Icon(Icons.Rounded.Language, stringResource(R.string.ocr_packs), Modifier.size(20.dp))
                    Text(label.ifEmpty { stringResource(R.string.loading) }, Modifier.padding(start = 5.dp),
                      maxLines = 2, overflow = TextOverflow.Ellipsis)
                  }
                  ActionButton({ naming = true }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = ready) {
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
  if (languages && !loading && pack != null) ScanLanguages(
    selected.filter { it in installed }, catalog.packs.filter { it.code in installed }, { languages = false },
  ) { codes ->
    languages = false
    commit(draft.copy(languages = codes))
  }
  if (naming && !loading && ready) NamePdf(draft.name, { naming = false }) { name ->
    naming = false
    start(draft.copy(name = name, languages = selected))
  }
  if (resume && failure == null && !leaving) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.scan_pending)) },
    text = { Text(folder.path, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
    onDismissRequest = close,
    confirmButton = {
      ActionButton({
        resume = false
        if (draft.pending.isNotEmpty()) start(draft)
      }) { Text(stringResource(R.string.scan_resume)) }
    },
    dismissButton = { TextButton({ leaving = true }) { Text(stringResource(R.string.editor_discard)) } },
  )
  if (leaving) AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.editor_unsaved)) },
    onDismissRequest = { leaving = false },
    confirmButton = { ActionButton(close) { Text(stringResource(R.string.editor_draft)) } },
    dismissButton = {
      TextButton({ leaving = false; discard() }) { Text(stringResource(R.string.editor_discard)) }
    },
  )
  failure?.let { message ->
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { failure = null; if (locked) close() },
      text = { Text(stringResource(message)) },
      confirmButton = { TextButton({ failure = null; if (locked) close() }) { Text(stringResource(R.string.rename_confirm)) } },
    )
  }
}

@Composable
private fun Filters(page: ScanPage, batch: Boolean, change: (ScanPage) -> Unit, save: (Boolean) -> Unit) {
  var all by remember { mutableStateOf(false) }
  var angle by remember(page.angle) { mutableFloatStateOf(page.angle) }
  Column(Modifier.fillMaxWidth()) {
    for (tone in ScanTone.entries) {
      val label = when (tone) {
        ScanTone.Original -> R.string.images_original
        ScanTone.Paper -> R.string.scan_shadows
        ScanTone.Ink -> R.string.scan_ink
      }
      Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.RadioButton) {
        change(page.copy(tone = tone))
      }, verticalAlignment = Alignment.CenterVertically) {
        AquaRadio(page.tone == tone, null)
        Text(stringResource(label), Modifier.padding(start = 9.dp))
      }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      IconButton({ angle = 0f; change(page.copy(angle = 0f)) }) {
        Icon(Icons.Rounded.Straighten, stringResource(R.string.scan_rotate))
      }
      AquaSlider(angle, { angle = kotlin.math.round(it * 10) / 10f }, Modifier.weight(1f),
        valueRange = -8f..8f, onValueChangeFinished = { change(page.copy(angle = angle)) })
      Text(String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.1f°", angle), Modifier.padding(start = 9.dp))
    }
    if (batch) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).toggleable(all, role = Role.Checkbox) { all = it },
      verticalAlignment = Alignment.CenterVertically) {
      AquaCheck(all, null)
      Text(stringResource(R.string.scan_all), Modifier.padding(start = 9.dp))
    }
    ActionButton({ save(all) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}

@Composable
private fun ScanLanguages(current: List<String>, installed: List<OcrPack>, close: () -> Unit, save: (List<String>) -> Unit) {
  var selected by remember { mutableStateOf(current) }
  var manage by remember { mutableStateOf(false) }
  val available = selected.filter { code -> installed.any { it.code == code } }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(R.string.ocr_packs)) },
    text = {
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.scan_languages, 3))
        for (pack in installed) {
          val checked = pack.code in available
          val enabled = checked || available.size < 3
          Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox) {
            selected = if (checked) available - pack.code else available + pack.code
          }, verticalAlignment = Alignment.CenterVertically) {
            AquaCheck(checked, null, enabled = enabled)
            Text(pack.native(), Modifier.padding(start = 12.dp))
          }
        }
        TextButton({ manage = true }, Modifier.fillMaxWidth().crystal()) {
          Text(stringResource(R.string.ocr_available))
        }
      }
    },
    confirmButton = {
      ActionButton({ save(available) }, enabled = available.isNotEmpty()) { Text(stringResource(R.string.review_done)) }
    },
    dismissButton = { TextButton(close) { Text(stringResource(R.string.delete_cancel)) } },
  )
  if (manage) OcrLanguages { manage = false }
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
private fun NamePdf(previous: String, close: () -> Unit, save: (String) -> Unit) {
  var name by rememberSaveable { mutableStateOf(previous.removeSuffix(".pdf").ifEmpty { SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date()) }) }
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

private fun FloatArray.split(fold: Float): List<FloatArray> {
  val left = copyOf()
  val right = copyOf()
  for (i in listOf(0, 1, 6, 7)) {
    val j = if (i < 2) i + 2 else i - 2
    left[j] = this[i] + (this[j] - this[i]) * fold
    right[i] = left[j]
  }
  return listOf(left, right)
}

@Composable
private fun Crop(image: ImageBitmap, crop: FloatArray, fold: Float?, set: (FloatArray) -> Unit) {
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
        if (fold != null) {
          val top = points[0] + (points[1] - points[0]) * fold
          val bottom = points[3] + (points[2] - points[3]) * fold
          drawLine(Color.Black, top, bottom, 4.dp.toPx())
          drawLine(Color.Yellow, top, bottom, 2.dp.toPx())
        }
        for (point in points) {
          drawCircle(Color.Black, 10.dp.toPx(), point)
          drawCircle(Color.White, 8.dp.toPx(), point)
        }
      }
    }
  }
}
