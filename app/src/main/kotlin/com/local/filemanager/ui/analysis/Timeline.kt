package com.local.filemanager.ui.analysis

import android.os.Environment

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import java.text.DateFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import kotlin.math.*
import kotlinx.coroutines.*

private const val day = 86_400_000L

private class Forecast(val rate: Long, val at: Long?)

private fun projection(readings: List<Reading>): Forecast? {
  val latest = readings.lastOrNull() ?: return null
  val recent = readings.takeLastWhile { it.total == latest.total && it.total > 0L }
    .asReversed().distinctBy { it.at / day }.asReversed()
  if (recent.size < 3 || latest.at - recent.first().at < 2 * day) return null
  val rates = mutableListOf<Double>()
  for (i in recent.indices) for (j in 0 until i) {
    val span = recent[i].at - recent[j].at
    if (span >= day) rates.add((recent[i].bytes - recent[j].bytes).toDouble() * day / span)
  }
  if (rates.size < 2) return null
  rates.sort()
  val rate = ((rates[rates.size / 2] + rates[rates.lastIndex / 2]) / 2).roundToLong()
  val until = if (rate <= 0) null else (latest.total - latest.bytes).toDouble() / rate
  return Forecast(rate, until?.takeIf { it <= 3650 }?.let { latest.at + (day * it).roundToLong() })
}

@Composable
internal fun GrowthWarning(open: (() -> Unit)? = null) {
  val context = LocalContext.current
  val settings = SettingsStore.get(context)
  val paused by settings.paused.collectAsStateWithLifecycle()
  if (paused || !settings.recording) return
  val revision by FindIndex.revision.collectAsStateWithLifecycle()
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  val current by key(omissions) {
    produceState<GrowthAlert?>(null, revision) {
      value = withContext(Dispatchers.IO) { runCatching { FindIndex.alert(context) }.getOrNull() }
    }
  }
  val alert = current ?: return
  val scope = rememberCoroutineScope()
  val type = MaterialTheme.typography
  alert.path?.let { path ->
    val folder = path.removePrefix(Environment.getExternalStorageDirectory().path).ifEmpty { stringResource(R.string.internal_storage) }
    val modifier = if (open == null) Modifier else Modifier.clickable(onClick = open).padding(12.dp)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.growth_alert, folder, formatSize(alert.bytes)), style = type.titleSmall,
          color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
        Text(scanned(alert.at), style = type.bodySmall)
      }
      if (open == null) PearlButton({
        scope.launch(Dispatchers.IO) { runCatching { FindIndex.dismiss(context, alert) } }
      }) { Text(stringResource(R.string.properties_close)) }
    }
  }
  if (open == null) {
    Text(stringResource(R.string.growth_watch), style = type.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for (size in listOf(0, 100, 500, 1024, 5120)) ScopeButton(alert.threshold == size, {
        if (alert.threshold != size) scope.launch(Dispatchers.IO) { runCatching { FindIndex.watch(context, size) } }
      }, { Text(if (size == 0) stringResource(R.string.video_captions_off) else formatSize(size * 1_048_576L)) })
    }
  }
}

@Composable
private fun HistoryMap(sample: Reading, previous: Reading?) {
  val rows = sample.folders
  if (rows.isEmpty()) return
  val root = stringResource(R.string.growth_files)
  val other = stringResource(R.string.cat_others)
  val blocks = remember(rows, root, other) {
    Blocks(rows.sumOf { it.second }, rows.size, { i ->
      when (val name = rows[i].first) { "" -> root; "." -> other; else -> name }
    }, { rows[it].second })
  }
  var selected by remember(sample) { mutableIntStateOf(0) }
  fun select(i: Int) { selected = i }
  Mosaic(blocks, Modifier.fillMaxWidth().height(170.dp), true, ::select, ::select)
  val (name, bytes) = rows[selected]
  val before = previous?.folders?.firstOrNull { it.first == name }?.second
  val delta = if (before == null || before == bytes || name == ".") ""
    else " · " + (if (bytes > before) "+" else "−") + formatSize(abs(bytes - before))
  Text(blocks.name(selected) + " · " + formatSize(bytes) + delta, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun StorageHistory(index: IndexedDrive, timeline: () -> Unit) {
  val context = LocalContext.current
  val revision by FindIndex.revision.collectAsStateWithLifecycle()
  val data by produceState<List<Reading>>(emptyList(), index, revision) {
    value = withContext(Dispatchers.IO) { runCatching { FindIndex.history(context, index.key) }.getOrDefault(emptyList()) }
  }
  val type = MaterialTheme.typography
  val local = index.key == FindIndex.local
  if (data.isNotEmpty()) {
    val first = data.first()
    val last = data.last()
    var picked by remember(data) { mutableIntStateOf(data.lastIndex) }
    val sample = data[picked]
    val date = remember { DateFormat.getDateInstance(DateFormat.SHORT) }
    val color = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val estimate = remember(data) { projection(data) }
    val title = stringResource(if (local) R.string.internal_storage else R.string.find_index)
    val measurements = if (local) {
      formatSize(sample.bytes) + " / " + formatSize(sample.total) + "   ·   " +
        stringResource(R.string.analysis_free_space, formatSize(sample.total - sample.bytes))
    } else formatSize(sample.bytes)
    Text(title + "   ·   " + scanned(sample.at), style = type.labelLarge)
    Text(measurements, style = type.bodyMedium)
    if (data.size > 1) {
      val min = data.minOf { it.bytes }
      val max = data.maxOf { it.bytes }
      val span = (last.at - first.at).coerceAtLeast(1)
      fun nearest(x: Float, w: Int) {
        val time = first.at + (x / w.coerceAtLeast(1)).coerceIn(0f, 1f) * span.toDouble()
        picked = data.indices.minBy { abs(data[it].at - time) }
      }
      Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.height(94.dp).padding(end = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
          Text(formatSize(max), style = type.labelSmall)
          Text(formatSize(min), style = type.labelSmall)
        }
        Column(Modifier.weight(1f)) {
          Canvas(Modifier.fillMaxWidth().height(84.dp).semantics {
            contentDescription = title + " " + scanned(sample.at) + " " + measurements
            progressBarRangeInfo = ProgressBarRangeInfo(picked.toFloat(), 0f..data.lastIndex.toFloat())
            setProgress { picked = it.roundToInt().coerceIn(data.indices); true }
          }.pointerInput(data) { detectTapGestures { nearest(it.x, size.width) } }
            .pointerInput(data) { detectHorizontalDragGestures { event, _ -> nearest(event.position.x, size.width) } }) {
            val width = size.width
            val h = size.height
            val slot = 4.dp.toPx()
            fun point(row: Reading) = Offset(
              ((row.at - first.at).toDouble() / span * width).toFloat(),
              if (min == max) h * .5f else slot + ((max - row.bytes).toDouble() /
                (max - min) * (h - slot * 2)).toFloat())
            for (i in 0..2) drawLine(axis, Offset(0f, h * i / 2), Offset(width, h * i / 2))
            val path = Path()
            for ((i, row) in data.withIndex()) {
              val p = point(row)
              if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color, style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
            val marked = point(sample)
            drawLine(color.copy(.52f), Offset(marked.x, 0f), Offset(marked.x, h))
            for (row in data) drawCircle(color, if (row === sample) slot else slot * .46f, point(row))
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(date.format(Date(first.at)), style = type.labelSmall)
            Text(date.format(Date(last.at)), style = type.labelSmall)
          }
        }
      }
    }
    if (data.size > 1) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        PearlButton({ picked = (picked - 1).coerceAtLeast(0) }, enabled = picked > 0) { Text(stringResource(R.string.player_previous)) }
        Text("${picked + 1} / ${data.size}", style = type.labelMedium)
        PearlButton({ picked = (picked + 1).coerceAtMost(data.lastIndex) }, enabled = picked < data.lastIndex) { Text(stringResource(R.string.player_next)) }
      }
    }
    HistoryMap(sample, data.getOrNull(picked - 1))
    if (local) {
      val target = when {
        estimate == null -> stringResource(R.string.forecast_minimum)
        estimate.rate <= 0 -> stringResource(R.string.forecast_stable)
        else -> {
          val dateText = if (estimate.at == null) "> " + date.format(Date(last.at + 3650L * day))
          else "≈ " + date.format(Date(estimate.at))
          stringResource(R.string.forecast_full) + "   " + dateText + "  (+" + formatSize(estimate.rate) + " / 24 h)"
        }
      }
      Text(target, style = type.bodyMedium)
      if (estimate != null && estimate.rate > 0) Text(stringResource(R.string.forecast_limit), style = type.bodySmall)
    }
  }
  if (local) GrowthWarning()
  BorderButton(timeline) { Text(stringResource(R.string.storage_timeline)) }
}

@Composable
internal fun Timeline(
  index: IndexedDrive, available: Boolean, close: () -> Unit, open: (FileDelta) -> Unit,
) {
  val context = LocalContext.current
  val omissions by SettingsStore.get(context).omissions.collectAsStateWithLifecycle()
  key(omissions) { Dates(index, available, close, open) }
}

@Composable
private fun Dates(index: IndexedDrive, available: Boolean, close: () -> Unit, open: (FileDelta) -> Unit) {
  val context = LocalContext.current
  val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
  val stamp = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
  var selected by remember(index) { mutableStateOf<FileDay?>(null) }
  val choice = selected
  var count by remember(choice) { mutableIntStateOf(160) }
  var failed by remember(index, choice) { mutableStateOf(false) }
  val days by produceState<List<FileDay>?>(null, index) {
    try {
      value = withContext(Dispatchers.IO) { FindIndex.timeline(context, index.key) }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { failed = true }
  }
  var files by remember(choice) { mutableStateOf<List<IndexRow>?>(null) }
  LaunchedEffect(choice, count) {
    if (choice != null) {
      try {
        files = withContext(Dispatchers.IO) { FindIndex.dated(context, index.key, choice.date, count) }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
    }
  }
  fun back() {
    if (choice == null) close() else selected = null
  }
  BrowserSheet(stringResource(R.string.storage_timeline), ::back) {
    Detail(stringResource(R.string.find_cached, scanned(index.scanned)))
    Detail(stringResource(R.string.properties_modified) + "   ·   " +
      (choice?.date?.format(format) ?: stringResource(R.string.find_index)))
    val records = days.orEmpty()
    val matches = files.orEmpty()
    when {
      failed -> Detail(stringResource(R.string.analysis_failed))
      days == null || choice != null && files == null -> LoadingBar(Modifier.fillMaxWidth())
      records.isEmpty() -> Detail(stringResource(R.string.storage_empty))
      choice == null -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        items(records, key = { it.date.toEpochDay() }) { entry ->
          Row(Modifier.fillMaxWidth().clickable { selected = entry }.heightIn(min = 50.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(entry.date.format(format), Modifier.weight(1f))
            Text(stringResource(R.string.size_with_count, formatSize(entry.bytes), entry.count))
          }
        }
      }
      else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        items(matches, key = { it.path }) { row ->
          val file = FileEntry(row.path.substringAfterLast('/'), row.path, false, row.size, row.modified)
          Row(Modifier.fillMaxWidth().clickable(enabled = available) {
            close()
            open(FileDelta(row.path, null, row.size, null))
          }.padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (index.key == FindIndex.local) Thumbnail(file, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
              Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              Text(row.path.substringBeforeLast('/'), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
              Text(stamp.format(Date(row.modified)))
              Text(formatSize(row.size), style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        if (choice.count > matches.size && matches.size == count)
          item { PearlButton({ count += 160 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.find_more)) } }
      }
    }
    PearlButton(::back, Modifier.fillMaxWidth()) {
      Text(stringResource(if (choice == null) R.string.review_done else R.string.player_back))
    }
  }
}
