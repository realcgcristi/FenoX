package com.local.filemanager.data

import android.system.Os
import android.system.OsConstants
import androidx.exifinterface.media.ExifInterface
import com.google.re2j.Pattern as Expression
import com.local.filemanager.R
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

internal class RenameDates {
  private val values = ConcurrentHashMap<String, String>()

  operator fun get(entry: FileEntry): String = values.getOrPut(entry.path) {
    val file = File(entry.path)
    val taken = if (!entry.isDirectory && FileSharing.mimeTypeFor(file).startsWith("image/")) {
      runCatching {
        ExifInterface(file).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
          ?.take(10)?.replace(':', '-')?.let { LocalDate.parse(it) }
      }.getOrNull()
    } else null
    (taken ?: Instant.ofEpochMilli(entry.lastModified).atZone(ZoneId.systemDefault()).toLocalDate()).toString()
  }
}

internal enum class LetterCase(val label: Int) {
  Lower(R.string.batch_lower), Upper(R.string.batch_upper), Title(R.string.batch_title_case);

  fun convert(value: String) = when (this) {
    Lower -> value.lowercase(Locale.ROOT)
    Upper -> value.uppercase(Locale.ROOT)
    Title -> buildString {
      var first = true
      for (letter in value.lowercase(Locale.ROOT)) {
        append(if (first) letter.titlecaseChar() else letter)
        first = !letter.isLetterOrDigit()
      }
    }
  }
}

internal data class Pattern(
  val number: Boolean = true,
  val base: String = "",
  val start: String = "01",
  val find: String = "",
  val replacement: String = "",
  val original: Boolean = false,
  val date: Boolean = false,
  val regex: Boolean = false,
  val perFolder: Boolean = false,
  val casing: LetterCase? = null,
) {
  private val expression by lazy {
    if (number || !regex || find.isEmpty() || find.length > 255) null
    else runCatching { Expression.compile(find) }.getOrNull()
  }
  private val groups by lazy { Regex("""\$(\d+)""").findAll(replacement).toList() }
  val invalid by lazy {
    !number && regex && find.isNotEmpty() && (expression == null ||
      groups.any { (it.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE) > expression!!.matcher("").groupCount() })
  }
  val ready get() = if (number) (base.isNotBlank() || original || date) && start.toUIntOrNull() != null
    else !invalid && (find.isNotEmpty() || casing != null && replacement.isEmpty())

  fun json(): JSONObject = JSONObject().put("number", number).put("base", base).put("start", start)
    .put("find", find).put("replacement", replacement).put("original", original).put("date", date)
    .put("regex", regex).put("perFolder", perFolder).put("casing", casing?.name)

  companion object {
    fun read(row: JSONObject) = Pattern(
      row.getBoolean("number"), row.getString("base"), row.getString("start"),
      row.getString("find"), row.getString("replacement"), row.getBoolean("original"), row.getBoolean("date"),
      row.optBoolean("regex"), row.optBoolean("perFolder"), row.optString("casing").takeIf { it.isNotEmpty() }?.let { LetterCase.valueOf(it) },
    ).also {
      require(it.base.length <= 255 && it.find.length <= 255 && it.replacement.length <= 255)
      require(it.ready && it.start.length <= 9 && it.start.all { digit -> digit in '0'..'9' })
    }
  }

  fun parts(day: String?, stem: String, counter: String = start) = listOfNotNull(
    day.takeIf { date }, base.trim().takeIf { it.isNotEmpty() }, stem.takeIf { original }, counter,
  )

  private fun replace(stem: String): String {
    if (find.isEmpty()) return stem
    val matcher = expression?.matcher(stem) ?: return stem.replace(find, replacement)
    return buildString {
      var from = 0
      while (matcher.find() && length < 256) {
        append(stem, from, matcher.start())
        var index = 0
        for (group in groups) {
          append(replacement, index, group.range.first)
          append(matcher.group(group.groupValues[1].toInt()).orEmpty())
          index = group.range.last + 1
        }
        append(replacement, index, replacement.length)
        from = matcher.end()
      }
      append(stem, from, stem.length)
    }
  }

  fun name(entry: FileEntry, index: Int, dates: RenameDates = RenameDates()): String {
    val name = entry.name
    val dot = name.lastIndexOf('.')
    val archive = Archives.suffix(name)
    val split = when {
      entry.isDirectory || dot <= 0 -> name.length
      archive.startsWith(".tar.") && name.length > archive.length -> name.length - archive.length
      else -> dot
    }
    val stem = name.substring(0, split)
    val next = if (number) {
      val counter = (start.toLong() + index).toString().padStart(start.length, '0')
      parts(if (date) dates[entry] else null, stem, counter).joinToString(" ")
    } else replace(stem)
    return if (next.isBlank()) "" else ((casing?.convert(next) ?: next) + name.substring(split)).take(256)
  }
}

internal enum class NameProblem { Invalid, Conflict, Changed, Busy, Failed }

internal data class RenameStamp(val device: Long, val inode: Long, val size: Long, val modified: Long, val changed: Long, val folder: Boolean)

private fun version(file: File): RenameStamp? = runCatching {
  val stat = Os.lstat(file.path)
  val folder = OsConstants.S_ISDIR(stat.st_mode)
  check(folder || OsConstants.S_ISREG(stat.st_mode))
  RenameStamp(stat.st_dev, stat.st_ino, stat.st_size, stat.st_mtime, stat.st_ctime, folder)
}.getOrNull()

internal data class Rename(
  val source: File,
  val name: String,
  val original: RenameStamp? = version(source),
  val problem: NameProblem? = null,
  val media: File? = null,
) {
  val target get() = File(source.parentFile, name)
  val changed get() = source.name != name

  fun check(busy: (String) -> Boolean): NameProblem? = when {
    problem != null -> problem
    !FileOperations.isValidName(name) || Trash.reserved(target.path) -> NameProblem.Invalid
    busy(source.path) || busy(target.path) || FileOperations.staging(source.path) -> NameProblem.Busy
    original == null || version(source) != original -> NameProblem.Changed
    target.exists() && !alias(source, target) -> NameProblem.Conflict
    else -> null
  }
}

internal fun alias(source: File, target: File): Boolean {
  if (source == target || source.parent != target.parent || !source.name.equals(target.name, true)) return false
  val original = version(source) ?: return false
  return original == version(target) && (original.folder || runCatching { Os.lstat(source.path).st_nlink == 1L }.getOrDefault(false))
}

internal fun intermediate(file: File) =
  File(file.parentFile, "FenoX-" + java.util.UUID.nameUUIDFromBytes(file.path.toByteArray()) + ".rename")

internal fun rename(source: File, target: File, directory: Boolean, unchanged: () -> Boolean) {
  if (!target.exists()) return Trash.transfer(source, target, directory, unchanged)
  // a direct rename to the same inode can silently do nothing on android
  val stage = intermediate(source)
  val expected = checkNotNull(version(source))
  Trash.transfer(source, stage, directory) { unchanged() && alias(source, target) }
  fun ours() = version(stage)?.copy(changed = expected.changed) == expected
  try {
    Trash.transfer(stage, target, directory, ::ours)
  } catch (e: Exception) {
    if (ours() && !source.exists()) Trash.transfer(stage, source, directory, ::ours)
    throw e
  }
}

internal class RenamePlan(val pattern: Pattern, val rows: List<Rename>, val imported: Map<String, Rename>? = null) {
  val changes = rows.filter { it.changed }
  val blocked = changes.count { it.problem != null }
}

internal data class RenameResultSet(
  val undo: List<Rename>,
  val failed: List<Rename>,
  val action: Undo.Action? = null,
)

internal object Batch {
  fun preview(
    entries: List<FileEntry>,
    pattern: Pattern,
    busy: (String) -> Boolean,
    dates: RenameDates = RenameDates(),
    imported: Map<String, Rename>? = null,
    checkpoint: () -> Unit,
  ): RenamePlan {
    require(imported != null || pattern.ready)
    val counters = hashMapOf<String?, Int>()
    val names = entries.mapIndexed { index, entry ->
      checkpoint()
      imported?.let { return@mapIndexed it.getValue(entry.path) }
      val source = File(entry.path)
      val snapshot = version(source)?.takeIf {
        it.folder == entry.isDirectory && (it.folder || it.size == entry.sizeBytes) &&
          it.modified == entry.lastModified / 1000
      }
      val position = if (pattern.number && pattern.perFolder) {
        val next = counters[source.parent] ?: 0
        counters[source.parent] = next + 1
        next
      } else index
      Rename(source, pattern.name(entry, position, dates), snapshot)
    }
    val counts = names.groupingBy { it.target.path.lowercase(Locale.ROOT) }.eachCount()
    val rows = names.map { row ->
      checkpoint()
      if (!row.changed) return@map row
      val issue = row.check(busy) ?: if (counts.getValue(row.target.path.lowercase(Locale.ROOT)) > 1) NameProblem.Conflict else null
      row.copy(problem = issue)
    }
    return RenamePlan(pattern, rows, imported)
  }

  fun apply(changes: List<Rename>, busy: (String) -> Boolean, recorder: Undo.Recorder): RenameResultSet {
    val failures = changes.mapNotNullTo(ArrayList()) { row ->
      row.check(busy)?.let { row.copy(problem = it) }
    }
    if (failures.isNotEmpty()) return RenameResultSet(emptyList(), failures)
    val undo = ArrayList<Rename>()
    val failed = hashSetOf<File>()
    for (row in changes) {
      val source = row.source
      val target = row.target
      try {
        check(row.media == null || row.media !in failed)
        val original = checkNotNull(row.original)
        rename(source, target, original.folder) {
          version(source) == original && !busy(source.path) && !busy(target.path)
        }
        recorder.add(source, target)
        undo += Rename(target, source.name, version(target))
        FileClipboard.renamed(source.path, target.path)
      } catch (_: Exception) {
        failed += source
        failures += row.copy(problem = row.check(busy) ?: NameProblem.Failed)
      }
    }
    return RenameResultSet(undo, failures)
  }
}
