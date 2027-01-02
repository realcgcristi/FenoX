package com.local.filemanager.ui.viewer

import java.io.File
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.PushbackReader
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser

private const val columns = 512
private const val cells = 180000

private class SheetRows {
  val data = mutableListOf<List<String>>()
  private var row = mutableListOf<String>()
  private var count = 0
  private var chars = 0L
  private var spaces = 0
  private var emptyRows = 0

  fun append(value: String, repeat: Int = 1, position: Int? = null) {
    val index = position ?: (row.size + spaces)
    bound(repeat in 1..1048576 && index in row.size..1048576 && value.length <= 131072)
    if (value.isEmpty()) {
      spaces = index + repeat - row.size
      return
    }
    bound(index + repeat <= columns)
    while (row.size < index) row.add("")
    repeat(repeat) { row.add(value) }
    spaces = 0
  }

  fun finish(repeat: Int = 1, index: Int? = null) {
    bound(repeat in 1..1048576)
    spaces = 0
    if (row.isEmpty()) {
      emptyRows = (emptyRows + repeat).coerceAtMost(1048576)
      return
    }
    val start = index ?: (data.size + emptyRows)
    bound(start in data.size..40000 && start + repeat <= 40000)
    count += row.size * repeat
    chars += row.sumOf { it.length.toLong() } * repeat
    bound(count <= cells && chars <= 6000000)
    while (data.size < start) data.add(emptyList())
    repeat(repeat) { data.add(row) }
    row = mutableListOf()
    emptyRows = 0
  }
}

internal data class Delimited(
  val encoding: String = "",
  val separator: Char? = null,
  val first: Int = 1,
  val quotes: Boolean = true,
  val header: Boolean = false,
) : java.io.Serializable

private fun String.delimiter(options: Delimited): Char {
  val separators = charArrayOf(',', ';', '\t', '|')
  val counts = IntArray(separators.size)
  var quoted = false
  var record = 1
  for ((at, char) in withIndex()) {
    if (options.quotes && char == '"') quoted = !quoted
    if (quoted) continue
    if (char == '\r' || char == '\n') {
      if (char == '\n' && getOrNull(at - 1) == '\r') continue
      if (record >= options.first && counts.any { it > 0 }) break
      record++
    } else if (record >= options.first) {
      val index = separators.indexOf(char)
      if (index >= 0) counts[index]++
    }
  }
  return separators[counts.indices.maxBy { counts[it] }]
}

internal fun separated(
  source: File, tsv: Boolean, job: Job, options: Delimited = Delimited(), preview: Boolean = false,
): List<List<String>> {
  bound(source.length() <= 16L * 1024 * 1024)
  val rows = SheetRows()
  PushbackInputStream(source.inputStream().buffered(), 3).use { input ->
    val first = input.read()
    val second = input.read()
    val detected = when {
      first == 0xff && second == 0xfe -> Charsets.UTF_16LE
      first == 0xfe && second == 0xff -> Charsets.UTF_16BE
      else -> {
        if (second >= 0) input.unread(second)
        if (first >= 0) input.unread(first)
        Charsets.UTF_8
      }
    }
    val charset = if (options.encoding.isEmpty()) detected else java.nio.charset.Charset.forName(options.encoding)
    val decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
    val reader = PushbackReader(InputStreamReader(input, decoder).buffered(), 8192)
    val probe = CharArray(8192)
    val size = reader.read(probe)
    if (size <= 0) return emptyList()
    val skip = if (probe[0] == '\ufeff') 1 else 0
    reader.unread(probe, skip, size - skip)
    val delimiter = options.separator ?: if (tsv) '\t' else String(probe, skip, size - skip).delimiter(options)
    var record = 1
    val field = StringBuilder()
    var quoted = false
    var started = false
    var total = 0
    fun finish() {
      if (record >= options.first) rows.append(field.toString())
      field.setLength(0)
      started = false
    }
    while (true) {
      if (++total % 4096 == 0) job.ensureActive()
      val next = reader.read()
      if (next < 0) break
      val char = next.toChar()
      if (char == '"' && quoted) {
        val peek = reader.read()
        if (peek == '"'.code) field.append('"')
        else {
          quoted = false
          if (peek >= 0) reader.unread(peek)
        }
      } else if (options.quotes && char == '"' && !started) {
        started = true
        quoted = true
      } else if (!quoted && char == delimiter) finish()
      else if (!quoted && (char == '\n' || char == '\r')) {
        finish()
        if (record++ >= options.first) rows.finish()
        if (preview && rows.data.size >= 12) return rows.data.take(12)
        if (char == '\r') {
          val peek = reader.read()
          if (peek >= 0 && peek != '\n'.code) reader.unread(peek)
        }
      } else {
        field.append(char)
        started = true
      }
      bound(field.length <= 131072)
    }
    require(!quoted)
    finish()
    rows.finish()
  }
  return rows.data
}

private fun String.value(kind: String?, shared: List<String>, format: Int, epoch: Boolean): String {
  if (isEmpty()) return ""
  if (kind == "s") return shared[toInt()]
  if (kind == "b") return if (this == "1") "TRUE" else "FALSE"
  if (kind != null && kind != "n") return this
  val number = toDoubleOrNull()?.takeIf { it.isFinite() } ?: return this
  if (format == 9 || format == 10) return (number * 100).toString().removeSuffix(".0") + "%"
  if (format !in 14..22 && format !in 45..47 || number !in 0.0..2958465.0) return this
  val seconds = ((number % 1) * 86400).roundToLong() % 86400
  val time = LocalTime.ofSecondOfDay(seconds).toString()
  if (format in 18..21 || format >= 45) return time
  val date = when {
    epoch -> LocalDate.of(1904, 1, 1).plusDays(number.toLong()).toString()
    number.toInt() == 60 -> "1900-02-29"
    else -> LocalDate.of(1899, 12, 31).plusDays(number.toLong() - if (number >= 61) 1L else 0L).toString()
  }
  return if (format == 22) "$date $time" else date
}

private fun column(reference: String): Int {
  var result = 0
  for (letter in reference.takeWhile { it in 'A'..'Z' }) {
    result = result * 26 + (letter - 'A') + 1
    bound(result <= 16384)
  }
  return result - 1
}

internal class Workbook(val shared: List<String>, val formats: List<Int>, val epoch: Boolean)

internal fun DocumentInput.styles(): Workbook {
  val shared = mutableListOf<String>()
  val numberFormats = mutableListOf<Int>()
  val value = StringBuilder()
  var reading = false
  var epoch = false
  xml("xl/workbook.xml") { type ->
    if (type == XmlPullParser.START_TAG && name == "workbookPr") epoch = attribute("date1904") in setOf("1", "true")
  }
  if (exists("xl/styles.xml")) xml("xl/styles.xml") { type ->
    if (name == "cellXfs") reading = type == XmlPullParser.START_TAG
    if (reading && type == XmlPullParser.START_TAG && name == "xf") {
      bound(numberFormats.size < 66000)
      numberFormats.add(attribute("numFmtId")?.toIntOrNull() ?: 0)
    }
  }
  reading = false
  if (exists("xl/sharedStrings.xml")) xml("xl/sharedStrings.xml") { type ->
    when (type) {
      XmlPullParser.START_TAG -> when (name) {
        "si" -> value.clear()
        "t" -> reading = true
      }
      XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> if (reading) value.append(text.orEmpty())
      XmlPullParser.END_TAG -> when (name) {
        "si" -> {
          bound(shared.size < cells && value.length <= 131072)
          shared.add(value.toString())
        }
        "t" -> reading = false
      }
    }
  }
  return Workbook(shared, numberFormats, epoch)
}

internal fun DocumentInput.workbook(
  path: String, data: Workbook = styles(), visit: ((String) -> Unit)? = null,
): List<List<String>> {
  pending = false
  val value = StringBuilder()
  val formula = StringBuilder()
  var calculated = false
  var row: Int? = null
  var position: Int? = null
  var kind: String? = null
  var format = 0
  var mode = 0
  val rows = SheetRows()
  xml(path) { type ->
    when (type) {
      XmlPullParser.START_TAG -> when (name) {
        "row" -> row = attribute("r")?.toIntOrNull()?.minus(1)
        "c" -> {
          position = attribute("r")?.let(::column)
          kind = attribute("t")
          format = data.formats.getOrNull(attribute("s")?.toIntOrNull() ?: 0) ?: 0
          value.clear()
          formula.clear()
          calculated = false
        }
        "t", "v" -> mode = 1
        "f" -> {
          calculated = true
          mode = 2
        }
      }
      XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> when (mode) {
        1 -> value.append(text.orEmpty())
        2 -> formula.append(text.orEmpty())
      }
      XmlPullParser.END_TAG -> when (name) {
        "t", "v", "f" -> mode = 0
        "c" -> {
          val display = if (value.isEmpty() && calculated) {
            pending = true
            "=" + formula.toString().ifEmpty { "…" }
          } else value.toString().value(kind, data.shared, format, data.epoch)
          if (visit != null) visit(display) else rows.append(display, position = position)
        }
        "row" -> if (visit == null) rows.finish(index = row)
      }
    }
  }
  return rows.data
}

internal fun DocumentInput.opendocument(index: Int): List<List<String>> {
  pending = false
  val rows = SheetRows()
  val field = StringBuilder()
  var sheet = -1
  var selected = false
  var rowCount = 1
  var colCount = 1
  var value: String? = null
  var formula: String? = null
  var reading = false
  xml("content.xml") { type ->
    if (name == "table") {
      if (type == XmlPullParser.START_TAG) selected = ++sheet == index
      if (type == XmlPullParser.END_TAG) selected = false
    }
    if (!selected) return@xml
    when (type) {
      XmlPullParser.START_TAG -> when (name) {
        "table-row" -> rowCount = attribute("number-rows-repeated")?.toIntOrNull() ?: 1
        "covered-table-cell", "table-cell" -> {
          colCount = attribute("number-columns-repeated")?.toIntOrNull() ?: 1
          field.clear()
          formula = attribute("formula")
          value = attribute("value") ?: attribute("date-value") ?: attribute("boolean-value") ?: attribute("string-value")
        }
        "p" -> {
          if (field.isNotEmpty()) field.append('\n')
          reading = true
        }
        "line-break" -> if (reading) field.append('\n')
        "s" -> if (reading) field.append(" ".repeat((attribute("c")?.toIntOrNull() ?: 1).coerceIn(1, 64)))
      }
      XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> if (reading) field.append(text.orEmpty())
      XmlPullParser.END_TAG -> when (name) {
        "p" -> reading = false
        "covered-table-cell", "table-cell" -> {
          val display = field.toString().ifEmpty { value.orEmpty() }
          if (display.isEmpty() && formula != null) {
            pending = true
            rows.append("=" + formula.orEmpty().substringAfter('=').ifEmpty { "…" }, colCount)
          } else rows.append(display, colCount)
        }
        "table-row" -> rows.finish(rowCount)
      }
    }
  }
  return rows.data
}
