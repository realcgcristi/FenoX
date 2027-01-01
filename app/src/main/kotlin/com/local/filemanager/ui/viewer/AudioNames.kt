package com.local.filemanager.ui.viewer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.transfer.Companions
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*

private val formats = listOf(
  listOf("ARTIST", "TITLE"),
  listOf("TRACKNUMBER", "TITLE"),
  listOf("TRACKNUMBER", "ARTIST", "TITLE"),
  listOf("ALBUM", "TRACKNUMBER", "TITLE"),
  listOf("DISCNUMBER", "TRACKNUMBER", "ARTIST", "TITLE"),
)
private val forbidden = Regex("""[\\/:*?"<>|\p{Cc}]""")

private fun field(key: String, raw: String, reading: Boolean): String? {
  val value = raw.trim().takeIf { it.isNotBlank() } ?: return null
  if (!key.endsWith("NUMBER")) return if (reading) value else value.replace(forbidden, "_")
  val number = (if (reading) value else value.substringBefore('/')).toIntOrNull()?.takeIf { it > 0 } ?: return null
  return if (reading) number.toString() else number.toString().padStart(2, '0')
}

private class Song(val entry: FileEntry, val rename: Rename, val tags: Map<String, String>)
private class Names(val plan: RenamePlan, val edits: Map<FileEntry, Map<String, String>>)

private suspend fun names(songs: List<Song>, format: List<String>, reading: Boolean): Names {
  val job = currentCoroutineContext()
  val edits = mutableMapOf<FileEntry, Map<String, String>>()
  val rows = songs.associate { song ->
    job.ensureActive()
    val file = song.rename.source
    val values = if (reading) file.nameWithoutExtension.split(" - ", limit = format.size)
      else format.map { song.tags[it].orEmpty() }
    val parts = format.zip(values).mapNotNull { (key, value) -> field(key, value, reading) }
    var name = file.name
    if (parts.size == format.size && song.rename.original != null) {
      if (reading) {
        val tags = format.zip(parts).toMap().filter { (key, value) -> song.tags[key] != value }
        if (tags.isNotEmpty()) edits[song.entry] = tags
      } else name = parts.joinToString(" - ") + "." + file.extension
    }
    file.path to song.rename.copy(name = name)
  }
  val plan = Batch.preview(songs.map { it.entry }, Pattern(), TransferService::inUse, imported = rows) { job.ensureActive() }
  return Names(plan, edits)
}

private suspend fun FileRepository.retag(edits: Map<FileEntry, Map<String, String>>): Pair<Int, Int> {
  val history = Undo.Recorder(Undo.Kind.Copy)
  val saved = mutableListOf<String>()
  try {
    for ((entry, tags) in edits) {
      currentCoroutineContext().ensureActive()
      try {
        val copy = entry.tag(this, tags, null, false)
        history.add(File(entry.path), copy)
        saved.add(copy.path)
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { continue }
      catch (_: LinkageError) { break }
    }
  } finally {
    history.save(context)
    notifyFilesChanged(saved)
  }
  return saved.size to edits.size - saved.size
}

@Composable
internal fun AudioNames(entries: List<FileEntry>, back: () -> Unit, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val repo = remember(app) { FileRepository(app) }
  val labels = mapOf("ARTIST" to stringResource(R.string.meta_artist), "TITLE" to stringResource(R.string.meta_title),
    "TRACKNUMBER" to stringResource(R.string.audio_track_number), "ALBUM" to stringResource(R.string.audio_album),
    "DISCNUMBER" to "CD")
  var reading by remember { mutableStateOf(false) }
  var pattern by remember { mutableIntStateOf(0) }
  var result by remember { mutableStateOf<Pair<Int, Int>?>(null) }
  val tracks by produceState<List<Song>?>(null, entries) {
    value = withContext(Dispatchers.IO) {
      entries.map { entry ->
        ensureActive()
        val file = File(entry.path)
        try {
          repo.mediaInput(entry)
          val row = Rename(file, file.name)
          val values = file.metadata().propertyMap.filterKeys { it in labels }.mapValues { it.value.firstOrNull().orEmpty() }
          Song(entry, row, values)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { Song(entry, Rename(file, file.name, null), emptyMap()) }
        catch (_: LinkageError) { Song(entry, Rename(file, file.name, null), emptyMap()) }
      }
    }
  }
  var preview by remember(tracks, pattern, reading) { mutableStateOf<Names?>(null) }
  LaunchedEffect(tracks, pattern, reading) {
    val songs = tracks ?: return@LaunchedEffect
    preview = withContext(Dispatchers.IO) { names(songs, formats[pattern], reading) }
  }
  val exit = if (result == null) back else close
  Workshop(R.string.batch_title, exit) { work ->
    val ready = preview
    val complete = result
    if (complete != null) Detail(stringResource(if (reading) R.string.connected_partial else R.string.batch_failed,
      complete.first, complete.second))
    else {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScopeButton(!reading, { reading = false }, { Text(stringResource(R.string.rename_title)) })
        ScopeButton(reading, { reading = true }, { Text(stringResource(R.string.audio_tags)) })
      }
      for ((index, keys) in formats.withIndex()) ScopeButton(pattern == index, { pattern = index },
        { Text(keys.joinToString(" - ") { labels.getValue(it) }) }, Modifier.fillMaxWidth())
      if (ready == null) LoadingBar(Modifier.fillMaxWidth()) else {
        val same = stringResource(R.string.batch_unchanged)
        val conflict = stringResource(R.string.batch_conflict)
        val lines = remember(ready) {
          ready.plan.rows.mapIndexed { i, row ->
            val to = when {
              reading -> ready.edits[entries[i]]?.entries?.joinToString(" · ") { labels[it.key] + " = " + it.value }
              row.problem != null -> "⚠ " + row.name + " · " + conflict
              row.changed -> row.name
              else -> null
            }
            row.source.name + "\n→ " + (to ?: same)
          }
        }
        ReviewRows(lines)
        if (reading) {
          Detail(stringResource(R.string.pdf_original))
          ActionButton({ work.run({ repo.retag(ready.edits) }) { result = it } }, Modifier.fillMaxWidth(),
            enabled = ready.edits.isNotEmpty()) { Text(stringResource(R.string.images_save, ready.edits.size)) }
        } else {
          val plan = ready.plan
          if (plan.blocked > 0) Detail(stringResource(R.string.batch_blocked, plan.blocked))
          ActionButton({
            work.run({
              val selected = Companions.rename(plan.changes, entries.map { it.path }) ?: return@run null
              val renamed = RenameLog.run(repo, selected)
              renamed.undo.size to renamed.failed.size
            }) { result = it }
          }, Modifier.fillMaxWidth(), enabled = plan.blocked == 0 && plan.changes.isNotEmpty()) {
            Text(stringResource(R.string.batch_apply, plan.changes.size))
          }
        }
      }
    }
    PearlButton(exit, Modifier.fillMaxWidth()) {
      Text(stringResource(if (complete == null) R.string.player_back else R.string.review_done))
    }
  }
}
