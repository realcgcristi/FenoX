package com.local.filemanager.data

import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val suffix = Regex("""(?:[a-z]{2,3}(?:[-_][a-z]{2})?\.)?(?:(?:sdh|forced|cc)\.)?\w+""", RegexOption.IGNORE_CASE)

internal fun sidecar(base: String, name: String) =
  name.startsWith("$base.", ignoreCase = true) && suffix.matches(name.drop(base.length + 1))

private val cueTime = Regex("""(?:(\d{1,4}):)?(\d{2}):(\d{2})[.,](\d{3})""")

private fun stamp(value: String): Long {
  val match = cueTime.matchEntire(value.trim()) ?: error("time")
  val (h, m, s, ms) = match.destructured
  require(m.toInt() < 60 && s.toInt() < 60)
  return ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + ms.toLong()
}

internal suspend fun subtitles(file: File): List<Cue> {
  require(file.isFile && file.canonicalFile == file && file.length() in 1..8388608)
  val lines = file.readText().trimStart('\uFEFF').replace("\r\n", "\n").replace('\r', '\n').lines()
  val result = mutableListOf<Cue>()
  var i = 0
  while (i < lines.size) {
    currentCoroutineContext().ensureActive()
    val line = lines[i++]
    if ("-->" !in line) continue
    val start = stamp(line.substringBefore("-->"))
    val end = stamp(line.substringAfter("-->").trim().substringBefore(' '))
    val text = StringBuilder()
    while (i < lines.size && lines[i].isNotBlank()) {
      if (text.isNotEmpty()) text.append(' ')
      text.append(lines[i++].trim())
      require(text.length <= 8192)
    }
    if (text.isNotEmpty() && start < end) result += Cue(start, end, text.toString())
    require(result.size <= 50000)
  }
  require(result.isNotEmpty())
  return result.sortedBy { it.start }
}
