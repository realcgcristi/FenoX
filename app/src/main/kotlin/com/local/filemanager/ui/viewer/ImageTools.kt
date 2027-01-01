package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.core.content.edit
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaSlider as Slider
import com.local.filemanager.ui.theme.BorderButton as OutlinedButton
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.shape.RoundedCornerShape
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.bezel
import com.local.filemanager.ui.theme.alloy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.MainActivity
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.browser.folderLabel
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.DotMeter
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun ImageOption(entries: List<FileEntry>, dismiss: () -> Unit) {
  val action = imageAction(entries, dismiss) ?: return
  Option(R.string.images_tools, Icons.Rounded.PhotoSizeSelectLarge, action)
}

@Composable
internal fun imageAction(entries: List<FileEntry>, dismiss: () -> Unit): (() -> Unit)? {
  val selected = remember(entries) {
    entries.filter { !it.isDirectory && viewable(it.name) && !it.name.endsWith(".pdf", true) }
  }
  if (selected.isEmpty()) return null
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  return {
    dismiss()
    show { close -> ImageTools(selected, reveal, close) }
  }
}

private class Report(rows: List<Output>, val left: List<FileEntry>) {
  val saved = rows.filter { it.copy != null }
  val failed = rows.filter { it.copy == null }
  val before = saved.sumOf { it.entry.sizeBytes }
  val after = saved.sumOf { it.copy!!.bytes }
}

@Composable
private fun ImageTools(selected: List<FileEntry>, reveal: ((String) -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context.applicationContext) }
  val scope = rememberCoroutineScope()
  var entries by remember { mutableStateOf(selected) }
  val motion = hasMotion(entries)
  var recipe by remember {
    val format = when {
      selected.all { File(it.name).extension.lowercase() in setOf("jpeg", "jpg", "heic", "heif") } -> Encoding.JPEG
      selected.all { it.name.endsWith(".png", true) } -> Encoding.PNG
      else -> Encoding.WebP
    }
    mutableStateOf(Recipe(format))
  }
  var folder by remember {
    val parent = File(selected.first().path).parentFile
    mutableStateOf(parent?.takeIf { selected.all { File(it.path).parentFile == parent } } ?: File(repo.root, Environment.DIRECTORY_PICTURES))
  }
  var choosing by remember { mutableStateOf(false) }
  var sharing by remember { mutableStateOf(false) }
  var presets by remember { mutableStateOf(false) }
  var work by remember { mutableStateOf<Job?>(null) }
  var index by remember { mutableIntStateOf(0) }
  var report by remember { mutableStateOf<Report?>(null) }
  fun save() {
    if (work != null) return
    index = 0
    val job = scope.launch(start = CoroutineStart.LAZY) {
      val rows = ArrayList<Output>()
      try {
        withContext(encoder) {
          val parent = stamp(folder.path, true)
          try {
            for (entry in entries) {
              ensureActive()
              rows += if (parent == null) Output(entry, null, R.string.folder_missing)
                else recipe.save(repo, entry, folder, parent)
              index = rows.size
            }
          } finally {
            val files = rows.mapNotNull { it.copy?.path }
            if (files.isNotEmpty()) {
              files.chunked(128).forEach { repo.notifyFilesChanged(it) }
              TransferService.changed()
            }
          }
        }
      } finally {
        report = Report(rows, entries.drop(rows.size))
        work = null
      }
    }
    work = job
    job.start()
  }
  val busy = work != null
  val result = report
  if (result != null && result.failed.isEmpty() && result.left.isEmpty() &&
    (LocalActivity.current as? MainActivity)?.shortcut?.value != null) {
    SideEffect(close)
  }
  val pager = key(entries) { rememberPagerState { entries.size } }
  fun step(delta: Int) {
    val next = pager.currentPage + delta
    if (next in entries.indices) scope.launch { pager.animateScrollToPage(next) }
  }
  Dialog({ if (!busy) close() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Scaffold(
      topBar = {
        CompactBar(
          title = { Text(stringResource(R.string.images_tools), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          navigationIcon = {
            IconButton(onClick = close, enabled = !busy, modifier = Modifier.crystal()) {
              Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
            }
          },
          actions = {
            if (entries.size > 1 && !busy && result == null) {
              IconButton({ step(-1) }, enabled = pager.currentPage > 0) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.quick_previous))
              }
              Text("${pager.currentPage + 1} / ${entries.size}", style = MaterialTheme.typography.labelLarge)
              IconButton({ step(1) }, enabled = pager.currentPage < entries.lastIndex) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.quick_next))
              }
            }
            if (!busy && result == null) IconButton({ presets = true }, Modifier.crystal()) {
              Icon(Icons.Rounded.Tune, stringResource(R.string.images_presets))
            }
          },
        )
      },
      bottomBar = {
        if (!busy && result == null) Column {
          if (motion) Text(stringResource(R.string.media_motion_hint), Modifier.padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodySmall)
          Row(
            Modifier.fillMaxWidth().then(if (LocalAqua.current) Modifier.alloy() else Modifier)
              .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton({ choosing = true }, Modifier.weight(1f).heightIn(min = 50.dp).crystal()) {
              Icon(Icons.Rounded.FolderOpen, stringResource(R.string.choose_destination))
              Text(folderLabel(folder), Modifier.padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            }
            IconButton({ sharing = true }, Modifier.crystal()) {
              Icon(Icons.Rounded.Share, stringResource(R.string.action_share) + " · " + stringResource(R.string.share_limit))
            }
            ActionButton(::save, Modifier.weight(1f).heightIn(min = 50.dp)) {
              Text(if (entries.size == 1) stringResource(R.string.editor_copy) else stringResource(R.string.images_save, entries.size))
            }
          }
        }
      },
    ) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.Center) {
        when {
          busy -> Column(
            Modifier.widthIn(max = 440.dp).padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            val current = index.coerceAtMost(entries.lastIndex)
            Text(stringResource(R.string.review_position, current + 1, entries.size), style = MaterialTheme.typography.titleLarge)
            Text(entries[current].name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            val fraction = index.toFloat() / entries.size
            if (entries.size == 1) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (LocalDots.current) DotMeter(fraction, Modifier.fillMaxWidth().height(10.dp))
            else LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
            TextButton({ work?.cancel() }, Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) }
          }
          result != null -> Summary(result, reveal, close) {
            entries = result.failed.map { it.entry } + result.left
            report = null
          }
          else -> Studio(repo, entries, pager, recipe) { recipe = it }
        }
      }
    }
    if (sharing) PhotoShare(repo, entries, recipe, motion) { sharing = false }
    if (presets) Presets(recipe, { presets = false }) {
      recipe = it
      presets = false
    }
    if (choosing) Destination(folder.path, { choosing = false }) {
      folder = File(it)
      choosing = false
    }
  }
}

@Composable
private fun Presets(recipe: Recipe, dismiss: () -> Unit, apply: (Recipe) -> Unit) {
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("image_presets", Context.MODE_PRIVATE) }
  Presets(prefs, recipe, dismiss, apply,
    read = { row ->
      Recipe(
        Encoding.valueOf(row.getString("format")),
        Resize(row.getInt("edge"), row.getInt("percent")),
        row.getInt("quality"), row.getInt("limit"), row.getInt("turns"),
        Aspect.valueOf(row.optString("crop", Aspect.Original.name)), row.optInt("anchor", 4).coerceIn(0, 8),
        Watermark(row.optString("mark").take(120), row.optInt("size", 6).coerceIn(2, 20),
          row.optInt("opacity", 75).coerceIn(10, 100), row.optInt("position", 8).coerceIn(0, 8)),
      )
    },
    write = {
      JSONObject().put("format", recipe.format.name)
        .put("edge", recipe.resize.edge).put("percent", recipe.resize.percent)
        .put("quality", recipe.quality).put("limit", recipe.limit).put("turns", recipe.turns)
        .put("crop", recipe.crop.name).put("anchor", recipe.anchor)
        .put("mark", recipe.watermark.text).put("size", recipe.watermark.size)
        .put("opacity", recipe.watermark.alpha).put("position", recipe.watermark.anchor)
    },
    summary = { preset -> listOfNotNull(preset.format.name, preset.crop.takeUnless { it == Aspect.Original }?.label,
      preset.watermark.text.takeIf { it.isNotBlank() }).joinToString(" · ") },
  )
}

@Composable
internal fun <T> Presets(
  prefs: android.content.SharedPreferences, current: T, dismiss: () -> Unit, apply: (T) -> Unit,
  read: (JSONObject) -> T, write: () -> JSONObject, ready: Boolean = true, summary: ((T) -> String)? = null,
) {
  var saved by remember(prefs) {
    mutableStateOf(prefs.all.mapNotNull { (name, value) ->
      runCatching { name to read(JSONObject(value as String)) }.getOrNull()
    }.toMap())
  }
  var input by remember { mutableStateOf("") }
  var removing by remember { mutableStateOf<String?>(null) }
  val name = input.trim()
  val duplicate = saved.keys.any { it.equals(name, ignoreCase = true) }
  val target = removing
  if (target != null) {
    AlertDialog(
      onDismissRequest = { removing = null },
      modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
      title = { Text(stringResource(R.string.images_delete_preset, target)) },
      confirmButton = {
        TextButton({
          prefs.edit { remove(target) }
          saved = saved - target
          removing = null
          if (!ready && saved.isEmpty()) dismiss()
        }) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.delete_cancel)) } },
    )
    return
  }
  AlertDialog(
    onDismissRequest = dismiss,
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.images_presets)) },
    text = {
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
        if (ready) item {
          OutlinedTextField(
            input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.batch_name)) }, isError = duplicate,
          )
          if (duplicate) Text(stringResource(R.string.rename_error_exists, name), color = MaterialTheme.colorScheme.error)
        }
        items(saved.keys.sortedWith(String.CASE_INSENSITIVE_ORDER), key = { it }) { title ->
          val preset = saved.getValue(title)
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ apply(preset) }, Modifier.weight(1f)) {
              Column(Modifier.weight(1f)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (summary != null) Text(summary(preset), maxLines = 2, overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (preset == current) Icon(Icons.Rounded.Check, null)
            }
            IconButton({ removing = title }) {
              Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.images_delete_preset, title))
            }
          }
        }
      }
    },
    confirmButton = {
      if (ready) ActionButton({
        prefs.edit { putString(name, write().toString()) }
        dismiss()
      }, enabled = name.isNotEmpty() && !duplicate) { Text(stringResource(R.string.images_save_preset)) }
    },
    dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.delete_cancel)) } },
  )
}

@Composable
private fun Studio(
  repo: FileRepository,
  entries: List<FileEntry>,
  pager: PagerState,
  recipe: Recipe,
  update: (Recipe) -> Unit,
) {
  val current = entries[pager.currentPage]
  var original by remember { mutableStateOf(false) }
  var split by remember { mutableStateOf(false) }
  var comparing by remember { mutableStateOf(false) }
  if (comparing && entries.size > 1) ComparePhotos(entries, current.path) { comparing = false }
  var sample by remember(current, recipe) { mutableStateOf<Sample?>(null) }
  var error by remember(current, recipe) { mutableIntStateOf(0) }
  var loading by remember(current, recipe) { mutableStateOf(true) }
  LaunchedEffect(current, recipe, pager.isScrollInProgress) {
    if (pager.isScrollInProgress) return@LaunchedEffect
    delay(240)
    try {
      sample = withContext(encoder) { recipe.sample(repo, current) }
    } catch (failure: Throwable) {
      error = failure.problem()
      sample = null
    }
    loading = false
  }
  val preview = sample
  DocumentLayout(
    content = {
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { i ->
          val file = entries[i]
          val source by produceState<ImageBitmap?>(null, file) {
            value = render(File(file.path), 0, 1440)?.first
          }
          val before = source
          if (split && current == file && preview != null && before != null) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
              Box(Modifier.weight(1f)) { Proof(before, stringResource(R.string.images_original)) }
              Box(Modifier.weight(1f)) { Proof(preview.image, stringResource(R.string.images_copy)) }
            }
          } else {
            val image = if (original || file != current) before else preview?.image ?: before
            if (image != null) Proof(image, file.name)
          }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != 0) Text(stringResource(error), Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error)
        Row(
          Modifier.padding(top = 6.dp, start = 10.dp, end = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            current.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
          )
          if (preview != null) Savings(current.sizeBytes, preview.bytes)
        }
      }
    },
    tools = {
      Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Compare(R.string.images_original, preview?.before, current.sizeBytes, original && !split) { original = true; split = false }
        Compare(R.string.images_copy, preview?.after, preview?.bytes, !original && !split) { original = false; split = false }
      }
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(split, { split = !split }, label = { Text(stringResource(R.string.photo_split)) },
          leadingIcon = { Icon(Icons.Rounded.Compare, null, Modifier.size(18.dp)) })
        if (entries.size > 1) TextButton({ comparing = true }) { Text(stringResource(R.string.photo_compare)) }
      }
      if (preview != null && (preview.transparent || preview.bytes > current.sizeBytes)) {
        val note = listOfNotNull(
          if (preview.transparent) stringResource(R.string.images_alpha) else null,
          if (preview.bytes > current.sizeBytes) stringResource(R.string.photo_larger) else null,
        ).joinToString(" ")
        Text(note, Modifier.fillMaxWidth().padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error)
      }
      Controls(recipe, update)
    },
  )
}

@Composable
private fun Proof(image: ImageBitmap, label: String) {
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    if (image.hasAlpha) Spacer(Modifier.aspectRatio(image.width.toFloat() / image.height).drawWithCache {
      val step = 9.dp.toPx()
      val squares = Path()
      for (y in 0..(size.height / step).toInt()) {
        for (x in y % 2..(size.width / step).toInt() step 2) {
          squares.addRect(Rect(x * step, y * step, minOf(size.width, (x + 1) * step), minOf(size.height, (y + 1) * step)))
        }
      }
      onDrawBehind {
        drawRect(Color(0xFFA8ABB1))
        drawPath(squares, Color(0xFFDDDFE2))
      }
    })
    Picture(image, label, remember(image) { Zoom() }, paging = true)
  }
}

@Composable
private fun Savings(before: Long, after: Long) {
  if (before <= 0 || before == after) return
  val locale = LocalResources.current.configuration.locales[0]
  val percent = remember(locale, before, after) {
    NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
      .format(kotlin.math.abs(after - before).toDouble() / before)
  }
  val smaller = after < before
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Icon(if (smaller) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward, null, Modifier.size(18.dp))
    Text(stringResource(if (smaller) R.string.images_less else R.string.images_more, percent),
      style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun RowScope.Compare(title: Int, dimensions: String?, bytes: Long?, chosen: Boolean, click: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  val shape = if (aqua) RoundedCornerShape(5.dp) else MaterialTheme.shapes.large
  Surface(
    onClick = click,
    modifier = Modifier.weight(1f).semantics { selected = chosen }
      .then(if (aqua) Modifier.bezel(pressed = chosen) else Modifier.crystal(shape, selected = chosen)),
    shape = shape,
    color = if (aqua) Color.Transparent else (if (chosen) colors.primary else colors.surfaceContainer).panel(),
    contentColor = if (chosen) (if (aqua) Color.White else colors.onPrimary) else colors.onSurface,
  ) {
    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(stringResource(title) + (bytes?.let { " · " + formatSize(it) } ?: ""), style = MaterialTheme.typography.labelLarge)
      Text(dimensions ?: "…", style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Composable
private fun Controls(recipe: Recipe, change: (Recipe) -> Unit) {
  val resize = recipe.resize
  val lossless = recipe.format == Encoding.PNG
  var sizing by remember { mutableStateOf(false) }
  var limiting by remember { mutableStateOf(false) }
  var panel by remember { mutableIntStateOf(0) }
  Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (format in Encoding.entries) {
      val chosen = recipe.format == format
      FilterChip(
        chosen, { change(recipe.copy(format = format)) },
        label = { Text(format.name) }, modifier = Modifier.crystal(selected = chosen),
        leadingIcon = if (chosen) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null,
      )
    }
    val rotate = stringResource(R.string.images_rotate)
    IconButton({ change(recipe.copy(turns = (recipe.turns + 1) % 4)) }, Modifier.crystal().semantics { contentDescription = rotate }) {
      if (recipe.turns == 0) Icon(Icons.Rounded.RotateRight, null)
      else Text("${recipe.turns * 90}°", style = MaterialTheme.typography.labelLarge)
    }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val size = when {
      resize.edge != 0 -> "${resize.edge} px"
      resize.percent != 100 -> "${resize.percent}%"
      else -> stringResource(R.string.images_original)
    }
    Setting(R.string.images_resize, size) { sizing = true }
    if (!lossless) Setting(
      R.string.images_limit,
      if (recipe.limit > 0) formatSize(recipe.limit * 1024L) else stringResource(R.string.video_captions_off),
    ) { limiting = true }
  }
  if (!lossless) Row(
    Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val label = stringResource(R.string.images_quality)
    Text(label, Modifier.weight(.42f), style = MaterialTheme.typography.labelLarge)
    Slider(
      value = recipe.quality.toFloat(),
      onValueChange = { change(recipe.copy(quality = it.roundToInt())) },
      modifier = Modifier.weight(1f).semantics { contentDescription = label },
      valueRange = 20f..100f,
    )
    Text(recipe.quality.toString(), style = MaterialTheme.typography.labelLarge)
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val off = stringResource(R.string.video_captions_off)
    Setting(R.string.photo_crop, if (recipe.crop == Aspect.Original) off else recipe.crop.label) {
      panel = if (panel == 1) 0 else 1
    }
    Setting(R.string.photo_watermark, recipe.watermark.text.take(20).ifBlank { off }) {
      panel = if (panel == 2) 0 else 2
    }
  }
  if (panel == 1) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (aspect in Aspect.entries) FilterChip(recipe.crop == aspect, { change(recipe.copy(crop = aspect)) },
        label = { Text(if (aspect == Aspect.Original) stringResource(R.string.images_original) else aspect.label) })
    }
    if (recipe.crop != Aspect.Original) Anchor(recipe.anchor) { change(recipe.copy(anchor = it)) }
  }
  if (panel == 2) {
    val mark = recipe.watermark
    fun apply(value: Watermark) = change(recipe.copy(watermark = value))
    OutlinedTextField(mark.text, { apply(mark.copy(text = it.take(120).filterNot(Char::isISOControl))) },
      Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.photo_watermark)) }, singleLine = true,
      trailingIcon = if (mark.text.isEmpty()) null else ({
        IconButton({ apply(mark.copy(text = "")) }) { Icon(Icons.Rounded.Close, stringResource(R.string.video_captions_off)) }
      }))
    if (mark.text.isNotBlank()) {
      Level(R.string.photo_size, mark.size, 2f..20f) { apply(mark.copy(size = it)) }
      Level(R.string.photo_opacity, mark.alpha, 10f..100f) { apply(mark.copy(alpha = it)) }
      Anchor(mark.anchor) { apply(mark.copy(anchor = it)) }
    }
  }
  Text(
    stringResource(R.string.images_private) +
      (if (recipe.format == Encoding.JPEG) " " + stringResource(R.string.images_alpha) else ""),
    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  if (sizing || limiting) Measure(recipe, limiting, { sizing = false; limiting = false }) {
    change(it)
    sizing = false
    limiting = false
  }
}

@Composable
private fun Level(title: Int, number: Int, range: ClosedFloatingPointRange<Float>, set: (Int) -> Unit) {
  val label = stringResource(title)
  Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(label, Modifier.weight(.6f), style = MaterialTheme.typography.labelLarge)
    Slider(number.toFloat(), { set(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = label },
      valueRange = range)
    Text("$number%", style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun Anchor(anchor: Int, set: (Int) -> Unit) {
  val label = stringResource(R.string.photo_anchor)
  val colors = MaterialTheme.colorScheme
  val angles = listOf(-45f, 0f, 45f, -90f, 0f, 90f, -135f, 180f, 135f)
  Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
    Column(Modifier.selectableGroup()) {
      for (row in 0..2) Row {
        for (col in 0..2) {
          val index = row * 3 + col
          val chosen = anchor == index
          Surface({ set(index) }, Modifier.size(48.dp).semantics { selected = chosen },
            shape = RoundedCornerShape(8.dp), color = if (chosen) colors.primary else colors.surfaceContainerHigh) {
            Icon(if (index == 4) Icons.Rounded.CenterFocusStrong else Icons.Rounded.ArrowUpward,
              "$label ${col * 50}% × ${row * 50}%", Modifier.padding(10.dp).rotate(angles[index]))
          }
        }
      }
    }
  }
}

@Composable
private fun RowScope.Setting(title: Int, value: String, click: () -> Unit) {
  val aqua = LocalAqua.current
  val shape = if (aqua) RoundedCornerShape(5.dp) else MaterialTheme.shapes.large
  Surface(
    onClick = click, modifier = Modifier.weight(1f).then(if (aqua) Modifier.bezel() else Modifier.crystal(shape)), shape = shape,
    color = if (aqua) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer.panel(),
  ) {
    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(stringResource(title), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
      }
      Icon(Icons.Rounded.ExpandMore, null)
    }
  }
}

@Composable
private fun Measure(recipe: Recipe, limit: Boolean, dismiss: () -> Unit, save: (Recipe) -> Unit) {
  var scale by remember { mutableStateOf(!limit && recipe.resize.edge == 0) }
  val range = when {
    limit -> 10..102400
    scale -> 1..100
    else -> 1..16384
  }
  var text by remember(scale) {
    val current = when {
      limit -> recipe.limit.takeIf { it > 0 } ?: 512
      scale -> recipe.resize.percent
      else -> recipe.resize.edge.takeIf { it > 0 } ?: 2048
    }
    mutableStateOf(current.toString())
  }
  val number = text.toIntOrNull() ?: 0
  fun commit(n: Int) = save(when {
    limit -> recipe.copy(limit = n)
    scale -> recipe.copy(resize = Resize(percent = n))
    else -> recipe.copy(resize = Resize(n))
  })
  AlertDialog(
    onDismissRequest = dismiss,
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(if (limit) R.string.images_limit else R.string.images_resize)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (limit) Text(stringResource(R.string.images_limit_hint))
        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(!scale, { scale = false }, label = { Text(stringResource(R.string.images_edge)) })
          FilterChip(scale, { scale = true }, label = { Text(stringResource(R.string.images_scale) + " (%)") })
        }
        val presets = when {
          limit -> listOf(250, 500, 1024, 2048)
          scale -> listOf(25, 50, 75, 100)
          else -> listOf(720, 1280, 2048, 4096)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (n in presets) FilterChip(number == n, { text = n.toString() }, label = {
            Text(if (limit) formatSize(n * 1024L) else if (scale) "$n%" else "$n")
          })
        }
        OutlinedTextField(
          text, { if (it.length <= 6 && it.all(Char::isDigit)) text = it }, Modifier.fillMaxWidth(),
          singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          label = { Text(stringResource(R.string.images_custom)) },
          suffix = { Text(if (limit) "KB" else if (scale) "%" else "px") },
          supportingText = { Text("${range.first}–${range.last}") },
          isError = number !in range,
        )
        TextButton({ if (limit) commit(0) else save(recipe.copy(resize = Resize())) }) {
          Text(stringResource(if (limit) R.string.video_captions_off else R.string.images_original))
        }
      }
    },
    dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = { ActionButton({ commit(number) }, enabled = number in range) { Text(stringResource(R.string.rename_confirm)) } },
  )
}

@Composable
private fun Summary(report: Report, reveal: ((String) -> Unit)?, close: () -> Unit, retry: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val first = report.saved.firstOrNull()?.copy
  var sharing by remember { mutableStateOf(false) }
  fun share() {
    sharing = true
    scope.launch {
      val intent = withContext(Dispatchers.IO) {
        val files = report.saved.mapNotNull { it.copy?.takeIf { item -> item.matches() }?.let { item -> File(item.path) } }
        if (files.size == report.saved.size) FileSharing.buildShareIntent(context, files) else null
      }
      if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
      }
      sharing = false
    }
  }
  LazyColumn(
    Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(horizontal = 18.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    contentPadding = PaddingValues(vertical = 12.dp),
  ) {
    if (first != null) {
      item {
        Text(stringResource(R.string.pdf_saved, File(first.parent).name), style = MaterialTheme.typography.headlineSmall)
        Text(pluralStringResource(R.plurals.items_count, report.saved.size, report.saved.size))
        Text(formatSize(report.before) + " → " + formatSize(report.after), style = MaterialTheme.typography.titleMedium)
        Savings(report.before, report.after)
      }
      item {
        ActionButton(::share, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = !sharing) {
          Icon(Icons.Rounded.Share, null)
          Text(stringResource(R.string.action_share), Modifier.padding(start = 8.dp))
        }
        if (reveal != null) TextButton({ close(); reveal(first.path) }, Modifier.fillMaxWidth().crystal()) {
          Icon(Icons.Rounded.FolderOpen, null)
          Text(stringResource(R.string.open_location), Modifier.padding(start = 8.dp))
        }
      }
    }
    if (report.left.isNotEmpty()) item {
      Text(stringResource(R.string.paste_skipped, report.left.size))
    }
    if (report.failed.isNotEmpty()) item {
      Text(stringResource(R.string.paste_partial_failed, report.failed.size), color = MaterialTheme.colorScheme.error)
    }
    if (report.left.isNotEmpty() || report.failed.isNotEmpty()) item {
      OutlinedButton(retry, Modifier.fillMaxWidth()) { Text(stringResource(R.string.folder_retry)) }
    }
    item { TextButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) } }
    items(report.failed) { row ->
      Column(Modifier.fillMaxWidth()) {
        Text(row.entry.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        Text(stringResource(row.error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    items(report.saved) { row ->
      val file = checkNotNull(row.copy)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Text(formatSize(file.bytes))
      }
    }
  }
}
