package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.pow

internal class Natural(
  val term: String, val label: String,
  private val category: AnalysisCategory?, private val file: Boolean?, private val suffix: String?,
  private val minimum: Long?, private val maximum: Long?, private val from: Long?, private val until: Long?,
  private val inside: String?, private val analyzer: StorageAnalyzer,
) {
  fun accepts(path: String, folder: Boolean, bytes: Long, modified: Long): Boolean {
    if (file != null && file == folder) return false
    val name = path.substringAfterLast('/')
    if (category != null && (folder || analyzer.categoryFor(name) != category)) return false
    if (suffix != null && (folder || !name.endsWith(".$suffix", true))) return false
    if (minimum != null || maximum != null) {
      if (folder || bytes < 0 || minimum != null && bytes < minimum || maximum != null && bytes > maximum) return false
    }
    if (from != null || until != null) {
      if (modified <= 0 || from != null && modified < from || until != null && modified >= until) return false
    }
    return inside == null || path.contains("/$inside/", ignoreCase = true)
  }
}

private val sizes = Regex(
  """(?<!\S)(larger than|bigger than|at least|more than|over|above|smaller than|less than|under|below|at most|mai mari de|mai mici de|peste|sub|cel puțin|cel mult|>=|<=|>|<)\s*(\d{1,12}(?:[.,]\d{1,5})?)\s*([kmgt]?i?b)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val dates = Regex("""(?<!\S)(since|after|before|on|din|după|înainte de|pe)\s+(\d{4}-\d{2}-\d{2})(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val recent = Regex("""(?<!\S)(?:in the |from the |in |from )?(?:last|past|ultimele)\s+(\d{1,4})\s+(hours?|days?|weeks?|months?|ore|zile|săptămâni|luni)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val location = Regex("""(?<!\S)(?:in|inside|în)\s+(?:"([^"/]+)"|([^/\s]+))(?=\s|$)""", RegexOption.IGNORE_CASE)
private val separators = Regex("""\s+""")

internal fun natural(context: Context, input: String): Natural? {
  val query = input.trim()
  if (query.length !in 2..512 || query.startsWith('"')) return null
  val details = mutableListOf<String>()
  var text = query
  var minimum: Long? = null
  var maximum: Long? = null
  var from: Long? = null
  var until: Long? = null
  var suffix: String? = null
  var category: AnalysisCategory? = null
  var file: Boolean? = null
  var inside: String? = null
  val zone = ZoneId.systemDefault()
  val now = System.currentTimeMillis()
  val today = LocalDate.now(zone)
  fun LocalDate.midnight() = atStartOfDay(zone).toInstant().toEpochMilli()
  fun consume(vararg aliases: String): Boolean {
    for (alias in aliases) {
      val start = text.indexOf(alias, ignoreCase = true)
      val end = start + alias.length
      if (start >= 0 && (start == 0 || text[start - 1].isWhitespace()) &&
        (end == text.length || text[end].isWhitespace())) {
        text = text.replaceRange(start, end, " ")
        return true
      }
    }
    return false
  }
  for (size in sizes.findAll(text).take(2).toList().asReversed()) {
    val (comparison, number, unit) = size.destructured
    val power = "bkmgt".indexOf(unit.lowercase()[0])
    if (power < 0) return null
    val bytes = number.replace(',', '.').toDouble() * 1024.0.pow(power)
    if (bytes >= Long.MAX_VALUE.toDouble()) return null
    val value = bytes.toLong()
    when (comparison.lowercase()) {
      "at least", "cel puțin", ">=" -> minimum = value
      "at most", "cel mult", "<=" -> maximum = value
      "under", "below", "smaller than", "less than", "mai mici de", "sub", "<" -> maximum = value - 1
      else -> minimum = value + 1
    }
    details.add(size.value)
    text = text.replaceRange(size.range, " ")
  }
  for (specific in dates.findAll(text).take(2).toList().asReversed()) {
    val (preposition, iso) = specific.destructured
    val day = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return null
    when (preposition.lowercase()) {
      "before", "înainte de" -> until = day.midnight()
      "after", "după" -> from = day.plusDays(1).midnight()
      "on", "pe" -> {
        from = day.midnight()
        until = day.plusDays(1).midnight()
      }
      else -> from = day.midnight()
    }
    text = text.replaceRange(specific.range, " ")
  }
  if (from == null && until == null) {
    val relative = recent.find(text)
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val first = today.withDayOfMonth(1)
    val range = when {
      relative != null -> {
        val n = relative.groupValues[1].toLong().takeIf { it > 0 } ?: return null
        text = text.replaceRange(relative.range, " ")
        val start = when (relative.groupValues[2].lowercase().first()) {
          'h', 'o' -> now - n * 3600000L
          'w', 's' -> today.minusWeeks(n).midnight()
          'm', 'l' -> today.minusMonths(n).midnight()
          else -> now - n * 86_400_000L
        }
        start to now
      }
      consume("today", "azi", "astăzi") -> today.midnight() to today.plusDays(1).midnight()
      consume("yesterday", "ieri") -> today.minusDays(1).midnight() to today.midnight()
      consume("this week", "săptămâna aceasta", "săptămâna asta") -> monday.midnight() to now
      consume("last week", "săptămâna trecută") -> monday.minusWeeks(1).midnight() to monday.midnight()
      consume("this month", "luna aceasta", "luna asta") -> first.midnight() to now
      consume("last month", "luna trecută") -> first.minusMonths(1).midnight() to first.midnight()
      consume(context.getString(R.string.search_day)) -> now - 86_400_000L to now
      consume(context.getString(R.string.search_week)) -> now - 7 * 86_400_000L to now
      consume(context.getString(R.string.search_month)) -> now - 30 * 86_400_000L to now
      else -> null
    }
    from = range?.first
    until = range?.second
  }
  if (from != null || until != null) {
    val left = from?.let(::formatDate).orEmpty()
    val right = until?.let { formatDate(it - 1) }.orEmpty()
    details.add(if (left == right) left else "$left → $right")
  }
  val folder = location.find(text)
  if (folder != null && !text.substring(0, folder.range.first).isBlank()) {
    inside = folder.groupValues[1].ifBlank { folder.groupValues[2] }
    text = text.replaceRange(folder.range, " ")
    details.add("/$inside/")
  }
  fun type(id: Int, vararg names: String): Boolean {
    val title = context.getString(id)
    if (!consume(title, *names)) return false
    details.add(0, title)
    return true
  }
  category = when {
    type(R.string.cat_images, "photos", "pictures", "images", "poze", "fotografii", "imagini") -> AnalysisCategory.Images
    type(R.string.cat_video, "videos", "movies", "videoclipuri", "filme") -> AnalysisCategory.Videos
    type(R.string.cat_audio, "audio", "music", "songs", "muzică", "melodii") -> AnalysisCategory.Audio
    type(R.string.cat_documents, "documents", "docs", "documente") -> AnalysisCategory.Documents
    type(R.string.cat_archives, "archives", "arhive") -> AnalysisCategory.Archives
    type(R.string.cat_apps, "apks", "apk") -> AnalysisCategory.Apks
    else -> null
  }
  for (ext in listOf("pdf", "zip", "mp4", "mp3", "jpg", "png", "gif", "webp", "m4a", "flac", "docx", "txt", "mkv")) {
    if (consume(ext, ext + "s", ".$ext")) {
      suffix = ext
      details.add(0, ".$ext")
      break
    }
  }
  if (type(R.string.search_files, "files", "fișiere")) file = true
  else if (type(R.string.search_folders, "folders", "directories", "dosare", "foldere")) file = false
  if (details.isEmpty()) return null
  val term = text.trim().split(separators).filterNot {
    it.lowercase() in setOf("show", "find", "me", "all", "my", "the", "from", "in", "on", "and", "of",
      "named", "called", "modified", "din", "de", "și", "toate", "arată", "numele", "modificate")
  }.joinToString(" ").removeSurrounding("\"")
  return Natural(term, details.joinToString(" · "), category, file, suffix, minimum, maximum, from, until,
    inside, StorageAnalyzer(context.applicationContext))
}
