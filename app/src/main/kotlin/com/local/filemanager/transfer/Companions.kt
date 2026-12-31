package com.local.filemanager.transfer

import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.NameProblem
import com.local.filemanager.data.Rename
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Related(
  val media: File,
  val source: File,
  val target: File,
  val original: String,
  val problem: Int?,
)

internal class Review(val mode: ClipboardMode?, val count: Int, val rows: List<Related>) {
  val answer = CompletableDeferred<List<Related>?>()
}

internal object Companions {
  private val active = MutableStateFlow<Review?>(null)
  val pending = active.asStateFlow()
  private val languages = Regex("""(?:[a-z]{2,3}(?:[-_][a-z]{2})?\.)?(?:(?:sdh|forced|cc)\.)?""")

  private fun media(name: String) = fileKindFor(name).takeIf { it == FileKind.Audio || it == FileKind.Video }

  private fun stems(name: String): List<Pair<FileKind, String>> {
    val stem = name.substringBeforeLast('.')
    return when (name.substringAfterLast('.')) {
      "lrc", "ttml" -> listOf(FileKind.Audio to stem)
      "srt", "vtt", "ass", "ssa" -> buildList {
        add(FileKind.Video to stem)
        var prefix = stem
        repeat(2) {
          prefix = prefix.substringBeforeLast('.', "")
          if (prefix.isEmpty()) return@buildList
          if (languages.matches(name.substring(prefix.length + 1, stem.length + 1))) add(FileKind.Video to prefix)
        }
      }
      else -> emptyList()
    }
  }

  private suspend fun find(files: Map<File, File>, selected: Collection<String>): List<Related> {
    val job = currentCoroutineContext()
    val eligible = files.filter { (source, target) ->
      val kind = media(source.name)
      kind != null && kind == media(target.name) && source.nameWithoutExtension.isNotEmpty() &&
        target.nameWithoutExtension.isNotEmpty() && source.isFile &&
        (source.parent != target.parent || source.nameWithoutExtension != target.nameWithoutExtension)
    }
    if (eligible.isEmpty()) return emptyList()
    val requested = selected.mapTo(hashSetOf()) { it.lowercase() }
    val reserved = files.values.mapTo(hashSetOf()) { it.path.lowercase() }
    val planned = files.values.groupBy { it.parentFile }
    val folders = mutableMapOf<File, List<String>>()
    fun names(folder: File) = folders.getOrPut(folder) { folder.list().orEmpty().asList() }
    val indexes = mutableMapOf<File, Map<Pair<FileKind, String>, List<File>>>()
    fun owners(folder: File, name: String): List<File> {
      val keys = stems(name.lowercase())
      if (keys.isEmpty()) return emptyList()
      val index = indexes.getOrPut(folder) {
        (names(folder).asSequence().filter { media(it) != null }.map { File(folder, it) } +
          planned[folder].orEmpty()).distinct().groupBy { fileKindFor(it.name) to it.nameWithoutExtension.lowercase() }
      }
      return keys.flatMap { index[it].orEmpty() }
    }

    val matches = mutableListOf<Related>()
    for ((folder, group) in eligible.keys.groupBy { requireNotNull(it.parentFile) }) {
      job.ensureActive()
      val sources = group.toHashSet()
      for (name in names(folder)) {
        job.ensureActive()
        val candidates = owners(folder, name)
        val media = candidates.firstOrNull { it in sources } ?: continue
        val source = File(folder, name)
        if (source.path.lowercase() in requested || !source.isFile || FileOperations.staging(source.path)) continue
        if (runCatching { source.canonicalFile }.getOrNull() != source) continue
        val original = version(source) ?: continue
        val next = eligible.getValue(media)
        val parent = requireNotNull(next.parentFile)
        val target = File(parent, next.nameWithoutExtension + name.drop(media.nameWithoutExtension.length))
        val problem = when {
          !FileOperations.isValidName(target.name) || Trash.reserved(target.path) -> R.string.rename_error_invalid
          target.exists() || target.path.lowercase() in reserved -> R.string.batch_conflict
          candidates.any { it != media && it.exists() } ||
            owners(parent, target.name).any { it != next && it != media } -> R.string.companions_shared
          TransferService.inUse(source.path) || TransferService.inUse(target.path) -> R.string.clipboard_busy
          else -> null
        }
        matches += Related(media, source, target, original, problem)
      }
    }
    val counts = matches.groupingBy { it.target.path.lowercase() }.eachCount()
    return matches.sortedBy { it.source.path }.map {
      if (counts.getValue(it.target.path.lowercase()) > 1) it.copy(problem = R.string.batch_conflict) else it
    }
  }

  suspend fun review(files: Map<File, File>, selected: Collection<String>, mode: ClipboardMode?): List<Related>? {
    val rows = find(files, selected)
    if (rows.isEmpty()) return emptyList()
    val review = Review(mode, files.size, rows)
    if (!active.compareAndSet(null, review)) return null
    val choices = try {
      review.answer.await() ?: return null
    } finally {
      active.compareAndSet(review, null)
    }
    if (choices.isEmpty()) return choices
    val current = find(files, selected).toHashSet()
    return choices.map { if (it in current) it else it.copy(problem = R.string.transfer_changed) }
  }

  suspend fun rename(changes: List<Rename>, selected: Collection<String>): List<Rename>? {
    val rows = review(changes.associate { it.source to it.target }, selected, null) ?: return null
    if (rows.isEmpty()) return changes
    val grouped = rows.groupBy { it.media }
    return buildList {
      for (change in changes) {
        add(change)
        for (row in grouped[change.source].orEmpty()) {
          val next = Rename(row.source, row.target.name, media = row.media)
          add(if (row.problem == null && version(row.source) == row.original) next else next.copy(problem = NameProblem.Changed))
        }
      }
    }
  }
}
