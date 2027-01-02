package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.pow

internal enum class QueryOrder(val label: Int) {
  Largest(R.string.sort_size_largest),
  Smallest(R.string.sort_size_smallest),
  Newest(R.string.sort_date_newest),
  Oldest(R.string.sort_date_oldest),
}

internal data class Natural(
  val term: String, val label: String,
  val category: AnalysisCategory?, val file: Boolean?, val suffix: String?,
  val minimum: Long?, val maximum: Long?, val from: Long?, val until: Long?,
  val inside: String?, val analyzer: StorageAnalyzer, val tagged: Set<String>?,
  val omitted: List<String>, val order: QueryOrder?, val excluding: String? = null,
) {
  fun accepts(path: String, folder: Boolean, bytes: Long, modified: Long, local: Boolean = true): Boolean {
    if (excluding != null && (path == excluding || path.startsWith("$excluding/"))) return false
    if (tagged != null && (!local || path !in tagged)) return false
    if ((order == QueryOrder.Largest || order == QueryOrder.Smallest) && (folder || bytes < 0)) return false
    if ((order == QueryOrder.Oldest || order == QueryOrder.Newest) && modified <= 0) return false
    if (file != null && file == folder) return false
    val name = path.substringAfterLast('/')
    if (omitted.any { name.contains(it, true) || path.contains("/$it/", true) }) return false
    if (category != null && (folder || analyzer.categoryFor(name) != category)) return false
    if (suffix != null && (folder || !name.endsWith(".$suffix", true))) return false
    if (minimum != null || maximum != null) {
      if (folder || bytes < 0 || minimum != null && bytes < minimum || maximum != null && bytes > maximum) return false
    }
    if (from != null || until != null) {
      if (modified <= 0 || from != null && modified < from || until != null && modified >= until) return false
    }
    return inside == null || path.contains("/$inside/", ignoreCase = true) ||
      inside.equals("downloads", true) && path.contains("/Download/", ignoreCase = true)
  }
}

private val tag = Regex("""(?<!\S)(?:tag:|#|tagged\s+|with tag\s+|cu eticheta\s+)(?:"([^"]+)"|(\S+))""",
  RegexOption.IGNORE_CASE)
private val omit = Regex("""(?<!\S)(?:-|except\s+|without\s+|excluding\s+|fără\s+)(?:"([^"]+)"|([^\s-]\S*))""",
  RegexOption.IGNORE_CASE)
private val named = Regex("""(?<!\S)(?:named|called|containing|numite|cu numele)\s+"([^"]+)"(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val extension = Regex("""(?<!\S)(?:ext:|extension:|extension\s+|cu extensia\s+)\.?([a-z0-9]{1,14})(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val sizeRange = Regex(
  """(?<!\S)(?:between|from|între|de la)\s+(\d{1,12}(?:[.,]\d{1,5})?)\s*([kmgt]?i?b)?\s+(?:and|to|și|până la)\s+(\d{1,12}(?:[.,]\d{1,5})?)\s*([kmgt]?i?b)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val dateRange = Regex(
  """(?<!\S)(?:between|from|între|de la)\s+(\d{4}-\d{2}-\d{2})\s+(?:and|to|through|și|până la)\s+(\d{4}-\d{2}-\d{2})(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val calendar = Regex(
  """(?<!\S)(?:in|from|during|din|în)\s+(?:([\p{L}.]+)\s+)?((?:19|20)\d{2})(?=\s|$)""", RegexOption.IGNORE_CASE)
private val age = Regex(
  """(?<!\S)(older than|newer than|mai vechi de|mai noi de)\s+(\d{1,4})\s+(hours?|days?|weeks?|months?|years?|ore|zile|săptămâni|luni|ani)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val sizes = Regex(
  """(?<!\S)(larger than|bigger than|at least|more than|over|above|smaller than|less than|under|below|at most|mai mari de|mai mici de|peste|sub|cel puțin|cel mult|>=|<=|>|<)\s*(\d{1,12}(?:[.,]\d{1,5})?)\s*([kmgt]?i?b)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val dates = Regex("""(?<!\S)(since|after|before|on|din|după|înainte de|pe)\s+(\d{4}-\d{2}-\d{2})(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val recent = Regex("""(?<!\S)(?:in the |from the |in |from )?(?:last|past|ultimele)\s+(\d{1,4})\s+(hours?|days?|weeks?|months?|ore|zile|săptămâni|luni)(?=\s|$)""",
  RegexOption.IGNORE_CASE)
private val location = Regex("""(?<!\S)(?:in|inside|în)\s+(?:the |my )?(?:"([^"]+)"|([^\s]+))(?=\s|$)""", RegexOption.IGNORE_CASE)
private val separators = Regex("""\s+""")

internal fun literal(context: Context, term: String) = Natural(
  term.trim().removeSurrounding("\""), "", null, null, null, null, null, null, null,
  null, StorageAnalyzer(context.applicationContext), null, emptyList(), null,
)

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
  var tagged: Set<String>? = null
  var literal: String? = null
  val omitted = mutableListOf<String>()
  val zone = ZoneId.systemDefault()
  val now = System.currentTimeMillis()
  val today = LocalDate.now(zone)
  fun LocalDate.midnight() = atStartOfDay(zone).toInstant().toEpochMilli()
  fun consume(vararg aliases: String): Boolean {
    for (alias in aliases) {
      if (alias.isBlank()) continue
      var cursor = 0
      while (cursor < text.length) {
        val start = text.indexOf(alias, cursor, ignoreCase = true)
        if (start < 0) break
        val end = start + alias.length
        if ((start == 0 || text[start - 1].isWhitespace()) &&
          (end == text.length || text[end].isWhitespace())) {
          text = text.replaceRange(start, end, " ")
          return true
        }
        cursor = end
      }
    }
    return false
  }
  fun bytes(number: String, unit: String): Long? {
    val power = "bkmgt".indexOf(unit.lowercase()[0])
    if (power < 0) return null
    val value = number.replace(',', '.').toDoubleOrNull()?.times(1024.0.pow(power)) ?: return null
    return value.takeIf { it < Long.MAX_VALUE.toDouble() }?.toLong()
  }
  named.find(text)?.let {
    literal = it.groupValues[1]
    text = text.replaceRange(it.range, " ")
  }
  tag.find(text)?.let {
    val name = it.groupValues[1].ifBlank { it.groupValues[2] }
    tagged = Tags.get(context).all.value.singleOrNull { tag -> tag.name.equals(name, true) }?.paths.orEmpty()
    details.add("#$name")
    text = text.replaceRange(it.range, " ")
  }
  for (match in omit.findAll(text).take(8).toList().asReversed()) {
    val name = match.groupValues[1].ifBlank { match.groupValues[2] }
    omitted.add(name)
    details.add("−$name")
    text = text.replaceRange(match.range, " ")
  }
  extension.find(text)?.let {
    suffix = it.groupValues[1]
    details.add("." + it.groupValues[1])
    text = text.replaceRange(it.range, " ")
  }
  val order = when {
    consume("largest", "biggest", "cele mai mari") -> QueryOrder.Largest
    consume("smallest", "cele mai mici") -> QueryOrder.Smallest
    consume("newest", "most recent", "cele mai noi", "cele mai recente") -> QueryOrder.Newest
    consume("oldest", "cele mai vechi") -> QueryOrder.Oldest
    else -> null
  }
  if (order != null) details.add(context.getString(order.label))
  sizeRange.find(text)?.let {
    val (a, first, b, last) = it.destructured
    minimum = bytes(a, first.ifBlank { last }) ?: return null
    maximum = bytes(b, last) ?: return null
    details.add(it.value)
    text = text.replaceRange(it.range, " ")
  }
  dateRange.find(text)?.let {
    val (first, last) = it.destructured
    from = runCatching { LocalDate.parse(first).midnight() }.getOrNull() ?: return null
    until = runCatching { LocalDate.parse(last).plusDays(1).midnight() }.getOrNull() ?: return null
    text = text.replaceRange(it.range, " ")
  }
  calendar.find(text)?.let {
    val month = it.groupValues[1].trimEnd('.')
    val locales = listOf(context.resources.configuration.locales[0], Locale.ENGLISH, Locale.forLanguageTag("ro"))
    val start = if (month.isEmpty()) Month.JANUARY else Month.values().firstOrNull { value ->
      locales.any { locale ->
        listOf(TextStyle.FULL, TextStyle.SHORT, TextStyle.FULL_STANDALONE).any { style ->
          value.getDisplayName(style, locale).trimEnd('.').equals(month, true)
        }
      }
    } ?: return@let
    val day = LocalDate.of(it.groupValues[2].toInt(), start, 1)
    from = day.midnight()
    until = (if (month.isEmpty()) day.plusYears(1) else day.plusMonths(1)).midnight()
    text = text.replaceRange(it.range, " ")
  }
  age.find(text)?.let {
    val (kind, number, unit) = it.destructured
    val n = number.toLong()
    val cutoff = when (unit.lowercase().first()) {
      'h', 'o' -> now - n * 3600000L
      'w', 's' -> today.minusWeeks(n).midnight()
      'm', 'l' -> today.minusMonths(n).midnight()
      'y', 'a' -> today.minusYears(n).midnight()
      else -> now - n * 86_400_000L
    }
    if (kind.lowercase() in listOf("older than", "mai vechi de")) until = cutoff else from = cutoff + 1
    text = text.replaceRange(it.range, " ")
  }
  for (size in sizes.findAll(text).take(2).toList().asReversed()) {
    val (comparison, number, unit) = size.destructured
    val value = bytes(number, unit) ?: return null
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
      consume("this year", "anul acesta", "anul ăsta") -> today.withDayOfYear(1).midnight() to now
      consume("last year", "anul trecut") -> today.minusYears(1).withDayOfYear(1).midnight() to today.withDayOfYear(1).midnight()
      consume("last weekend", "weekendul trecut") -> monday.minusDays(2).midnight() to monday.midnight()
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
  if (folder != null && (details.isNotEmpty() || text.substring(0, folder.range.first).isNotBlank())) {
    inside = folder.groupValues[1].ifBlank { folder.groupValues[2] }.trim('/').ifBlank { return null }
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
    if (suffix == null && consume(ext, ext + "s", ".$ext")) {
      suffix = ext
      details.add(0, ".$ext")
      break
    }
  }
  if (type(R.string.search_files, "files", "fișiere")) file = true
  else if (type(R.string.search_folders, "folders", "directories", "dosare", "foldere")) file = false
  if (details.isEmpty() && literal == null) return null
  literal?.let { details.add("“$it”") }
  val term = literal ?: text.trim().split(separators).filterNot {
    it.lowercase() in setOf("show", "find", "me", "all", "my", "the", "from", "in", "on", "and", "of",
      "named", "called", "modified", "din", "de", "și", "toate", "arată", "numele", "modificate")
  }.joinToString(" ").removeSurrounding("\"")
  return Natural(term, details.joinToString(" · "), category, file, suffix, minimum, maximum, from, until,
    inside, StorageAnalyzer(context.applicationContext), tagged, omitted, order)
}
