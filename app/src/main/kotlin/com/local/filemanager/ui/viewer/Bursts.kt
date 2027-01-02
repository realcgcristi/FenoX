package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.*
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.*

private data class CameraId(val name: String, val serial: String)
private data class Capture(
  val photo: StorageItem,
  val whenTaken: Long,
  val camera: CameraId,
  val family: List<StorageItem>,
)
private data class SequenceScan(val captures: List<Capture>, val missing: Int, val partial: Boolean)

private val alternate = Regex("""(?:[-_ .](?:edit(?:ed)?|modified|enhanced|adjusted|motion)(?:[-_ ]?\d+)?)$""")
private val appleEdit = Regex("""^img_e(?=\d+$)""")
private fun File.stem() = nameWithoutExtension.lowercase().replace(alternate, "").replace(appleEdit, "img_")

private fun File.capture(files: List<StorageItem>): Capture? = runCatching {
  val tags = Exif(this)
  val date = taken(tags) ?: return null
  val model = tags.getAttribute(Exif.TAG_MODEL)?.trim()?.takeIf { it.isNotBlank() } ?: return null
  val serial = tags.getAttribute("BodySerialNumber")?.trim()?.takeIf { it.isNotBlank() && it.any { c -> c != '0' } }
  val make = tags.getAttribute(Exif.TAG_MAKE)?.trim().orEmpty()
  val camera = CameraId(if (model.startsWith(make, true)) model else "$make $model", serial ?: parent.orEmpty())
  Capture(files.first { it.path == path }, date, camera, files)
}.getOrNull()

private suspend fun FileRepository.captures(
  folder: File, selected: List<FileEntry>, progress: (String) -> Unit,
): SequenceScan {
  val settings = SettingsStore.get(context)
  var partial = false
  val photos = selected.ifEmpty {
    val (items, skipped) = mediaFiles(folder, true) { progress(it.toString()) }
    partial = skipped
    items.asSequence().filter { fileKindFor(it.name) == FileKind.Image }.map { it.entry() }.toList()
  }.filterNot { "/." in it.path || settings.omitted(it.path) }
  val shots = ArrayList<Capture>()
  var missing = 0
  var done = 0
  photos.groupBy { File(it.path).parentFile }.forEach { (parent, entries) ->
    currentCoroutineContext().ensureActive()
    if (parent == null || !parent.startsWith(root) || parent.canonicalFile != parent || Trash.reserved(parent.path)) {
      partial = true
      return@forEach
    }
    val parents = entries.groupBy { File(it.path).stem() }
    val files = parent.listFiles()
    if (files == null) partial = true
    val known = entries.associateBy { it.path }
    val extra = files.orEmpty().asSequence().filter { !it.name.startsWith('.') && !settings.omitted(it.path) &&
      (it.extension.lowercase() in setOf("mov", "mp4", "xmp", "aae") || fileKindFor(it.name) == FileKind.Image) &&
      it.stem() in parents }.groupBy { it.stem() }
    for ((stem, family) in parents) {
      currentCoroutineContext().ensureActive()
      if (done == 0 || done / 8 != (done + family.size) / 8) progress(done.toString() + "/" + photos.size)
      done += family.size
      val members = (family.map { File(it.path) } + extra[stem].orEmpty()).distinct().mapNotNull { child ->
        try {
          val entry = known[child.path]
          if (entry != null) mediaInput(entry) else if (child.canonicalFile == child) child.snapshot() else null
        } catch (_: Exception) { partial = true; null }
      }
      val options = members.map { File(it.path) }.filter { fileKindFor(it.name) == FileKind.Image }
        .sortedBy { (if (it.nameWithoutExtension.lowercase() == stem) 0 else 2) +
          (if (it.extension.lowercase() in rawExtensions) 1 else 0) }
      val frame = options.firstNotNullOfOrNull { it.capture(members) }
      if (frame == null) missing++ else shots.add(frame)
    }
  }
  return SequenceScan(shots.sortedWith(compareBy({ it.whenTaken }, { it.photo.name })), missing, partial)
}

private fun SequenceScan.bursts(gap: Int): List<List<Capture>> = buildList {
  for (group in captures.groupBy { it.camera }.values) {
    var start = 0
    for (i in 1..group.size) {
      if (i == group.size || group[i].whenTaken - group[i - 1].whenTaken > gap) {
        if (i - start > 1) add(group.subList(start, i))
        start = i
      }
    }
  }
}

private fun List<Capture>.summary(context: Context): String {
  val frame = first()
  val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM,
    context.resources.configuration.locales[0])
  return date.format(Date(frame.whenTaken)) + "   ·   " +
    ((last().whenTaken - frame.whenTaken) / 1000.0).toString() + " s"
}

@Composable
internal fun Bursts(folder: File, selected: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val settings = SettingsStore.get(context)
  val omissions by settings.omissions.collectAsState()
  val paused by settings.paused.collectAsState()
  var scan by remember(omissions) { mutableStateOf<SequenceScan?>(null) }
  var failed by remember(omissions) { mutableStateOf(false) }
  var progress by remember { mutableStateOf("") }
  var gap by remember { mutableIntStateOf(1000) }
  var selectedGroup by remember(omissions) { mutableStateOf<List<Capture>?>(null) }
  val picks = remember(omissions) { mutableStateMapOf<String, Capture>() }
  var review by remember(omissions) { mutableStateOf<List<Capture>?>(null) }
  val result = scan
  val group = selectedGroup
  val inspect = review
  val bursts = remember(result, gap) { result?.bursts(gap).orEmpty() }
  LaunchedEffect(omissions) {
    try {
      scan = withContext(Dispatchers.IO) { repo.captures(folder, selected) { progress = it } }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  if (inspect != null) {
    ReviewFrames(inspect, !paused && settings.recording) { review = null }
    return
  }
  if (group != null) {
    val first = group.first().photo.path
    CompareFrames(group, picks[first], { best -> picks[first] = best }, { review = it }) { selectedGroup = null }
    return
  }
  DocumentDialog(close) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.burst_title), close)
      Column(Modifier.weight(1f).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(stringResource(R.string.burst_info), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (span in listOf(250, 500, 1000, 2000, 5000)) ScopeButton(gap == span,
            { if (gap != span) { gap = span; picks.clear() } }, { Text(if (span < 1000) "$span ms" else (span / 1000).toString() + " s") })
        }
        when {
          failed -> Text(stringResource(R.string.action_problem))
          result == null -> {
            LoadingBar(Modifier.fillMaxWidth())
            Text(progress)
          }
          else -> {
            if (result.partial) Text(stringResource(R.string.search_skipped), style = MaterialTheme.typography.bodySmall)
            if (result.missing > 0) Text(stringResource(R.string.burst_undated, result.missing),
              style = MaterialTheme.typography.bodySmall)
            if (bursts.isEmpty()) Text(stringResource(R.string.burst_none))
            LazyColumn(Modifier.weight(1f)) {
              itemsIndexed(bursts) { _, frames ->
                val first = frames.first().photo.path
                val best = picks[first]
                Row(Modifier.fillMaxWidth().clickable { selectedGroup = frames }.padding(vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  Thumbnail((best ?: frames.first()).photo.entry(), Modifier.size(72.dp))
                  Column(Modifier.weight(1f)) {
                    Text(frames.first().camera.name, style = MaterialTheme.typography.titleMedium)
                    Text(frames.summary(context), style = MaterialTheme.typography.bodySmall)
                    if (best != null) Text("★ " + best.photo.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  }
                  Text("×" + frames.size, style = MaterialTheme.typography.titleMedium)
                }
              }
            }
            if (picks.isNotEmpty()) BorderButton({ review = picks.values.toList() }, Modifier.fillMaxWidth()) {
              Text(stringResource(R.string.burst_keep) + " · " + picks.size)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompareFrames(
  group: List<Capture>, best: Capture?, pick: (Capture) -> Unit, review: (List<Capture>) -> Unit, close: () -> Unit,
) {
  val zoom = remember { Zoom() }
  val strip = rememberLazyListState()
  var index by remember { mutableIntStateOf(group.indexOf(best).coerceAtLeast(0)) }
  var image by remember { mutableStateOf<ImageBitmap?>(null) }
  var loaded by remember { mutableIntStateOf(-1) }
  val frame = group[index]
  val photo = frame.photo
  val bitmap = image
  LaunchedEffect(index) {
    strip.scrollToItem((index - 2).coerceAtLeast(0))
    val valid = withContext(Dispatchers.IO) { photo.matches() }
    val result = if (valid) render(File(photo.path), 0, 2200)?.first else null
    ensureActive()
    image = result
    loaded = index
  }
  DocumentDialog(close) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.review_position, index + 1, group.size), close) { ZoomButton(zoom) }
      Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        if (bitmap != null) Picture(bitmap, photo.name, zoom)
        else if (loaded == index) Text(stringResource(R.string.review_failed))
        if (loaded != index) LoadingBar(Modifier.fillMaxWidth())
      }
      Text(photo.name + if (frame.family.size > 1) "   +" + (frame.family.size - 1) else "",
        Modifier.padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        style = MaterialTheme.typography.labelMedium)
      LazyRow(Modifier.fillMaxWidth(), state = strip, horizontalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(horizontal = 10.dp)) {
        itemsIndexed(group) { i, shot ->
          val colors = MaterialTheme.colorScheme
          Box(Modifier.size(56.dp).background(if (i == index) colors.primary else colors.surfaceContainer)
            .semantics { contentDescription = shot.photo.name }
            .selectable(i == index) { index = i }.padding(3.dp)) {
            Thumbnail(shot.photo.entry(), Modifier.fillMaxSize())
            if (shot == best) Icon(Icons.Rounded.Star, stringResource(R.string.burst_best),
              Modifier.align(Alignment.TopEnd).background(colors.primaryContainer), colors.onPrimaryContainer)
          }
        }
      }
      AquaSlider(index.toFloat(), { index = it.roundToInt().coerceIn(group.indices) },
        Modifier.padding(horizontal = 14.dp), valueRange = 0f..group.lastIndex.toFloat())
      Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ActionButton({ pick(frame) }, Modifier.weight(1f), enabled = bitmap != null && loaded == index && frame != best) {
          Text(stringResource(if (frame == best) R.string.burst_best else R.string.burst_pick))
        }
        BorderButton({ review(group.filter { it != best }) }, Modifier.weight(1f), enabled = best != null) {
          Text(stringResource(R.string.burst_others))
        }
      }
    }
  }
}

@Composable
private fun ReviewFrames(frames: List<Capture>, canSave: Boolean, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val work = remember(scope) { Operation(scope) }
  val selected = remember { mutableStateListOf<Int>() }
  var shelf by remember { mutableStateOf<List<String>?>(null) }
  val files = shelf
  if (files != null) {
    Shelf(files, null, { shelf = null })
    return
  }
  DocumentDialog(close) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
      DocumentHeader(stringResource(R.string.burst_title), close)
      Text(stringResource(R.string.burst_note), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
      LazyColumn(Modifier.weight(1f)) {
        itemsIndexed(frames) { i, shot ->
          Row(Modifier.fillMaxWidth().toggleable(i in selected) {
            if (it) selected.add(i) else selected.remove(i)
          }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Thumbnail(shot.photo.entry(), Modifier.size(64.dp))
            Column(Modifier.weight(1f)) {
              Text(shot.photo.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              for (member in shot.family) if (member.path != shot.photo.path) {
                Text("+ " + member.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                  style = MaterialTheme.typography.bodySmall)
              }
            }
            AquaCheck(i in selected, null)
          }
        }
      }
      if (work.failed) Text(stringResource(R.string.transfer_changed), color = MaterialTheme.colorScheme.error)
      if (!canSave) Text(stringResource(R.string.find_paused))
      ActionButton({
        val originals = selected.flatMap { frames[it].family }
        work.run({
          val settings = SettingsStore.get(app)
          require(settings.recording && originals.all { it.matches() && !settings.omitted(it.path) })
          originals.map { it.path }
        }) { shelf = it }
      }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), enabled = canSave && selected.isNotEmpty() && !work.busy) {
        Text(stringResource(R.string.shelf_add) + " · " + selected.size)
      }
    }
  }
}
