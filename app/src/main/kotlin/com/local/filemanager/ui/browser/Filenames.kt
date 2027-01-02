package com.local.filemanager.ui.browser

import android.icu.text.BreakIterator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.local.filemanager.data.Archives
import com.local.filemanager.data.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private fun suffix(name: String): String = Archives.suffix(name).ifEmpty {
  name.lastIndexOf('.').takeIf { it > 0 && name.length - it <= 12 }?.let(name::substring).orEmpty()
}

internal suspend fun distinguish(entries: List<FileEntry>): Map<String, String> {
  val job = currentCoroutineContext()
  val groups = HashMap<String, MutableList<FileEntry>>()
  for (entry in entries) {
    job.ensureActive()
    val name = entry.name
    if (name.length >= 20) groups.getOrPut(name.take(5) + name.takeLast(5)) { arrayListOf() }.add(entry)
  }
  val result = mutableMapOf<String, String>()
  val chars = BreakIterator.getCharacterInstance()
  for (group in groups.values) {
    if (group.size < 2) continue
    job.ensureActive()
    val ordered = group.sortedBy { it.name }
    for ((index, entry) in ordered.withIndex()) {
      val name = entry.name
      val prefix = maxOf(ordered.getOrNull(index - 1)?.name?.commonPrefixWith(name)?.length ?: 0,
        ordered.getOrNull(index + 1)?.name?.commonPrefixWith(name)?.length ?: 0)
      val ext = if (entry.isDirectory) "" else suffix(name)
      val end = name.length - ext.length
      if (prefix !in 5 until end) continue
      chars.setText(name)
      val left = chars.preceding(prefix).coerceAtLeast(0)
      val right = chars.following(minOf(end - 1, prefix + 2)).takeIf { it >= 0 } ?: end
      val start = chars.preceding(6).coerceAtLeast(0)
      val part = name.substring(left, minOf(end, right))
      val last = if (right < end) "…" else ""
      val label = name.take(start) + "…" + part + last + ext
      if (label.length < name.length) result[entry.path] = label
    }
    val repeated = ordered.groupBy { result[it.path] ?: it.name }
    for (same in repeated.values) if (same.size > 1) same.forEach { result.remove(it.path) }
  }
  return result
}

@Composable
internal fun labels(entries: List<FileEntry>) = produceState(emptyMap<String, String>(), entries) {
  value = emptyMap()
  if (entries.size > 1) value = withContext(Dispatchers.Default) { distinguish(entries) }
}.value
