package com.local.filemanager.data

import android.system.Os
import android.system.OsConstants
import androidx.exifinterface.media.ExifInterface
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

internal data class Pattern(
  val number: Boolean = true,
  val base: String = "",
  val start: String = "01",
  val find: String = "",
  val replacement: String = "",
  val original: Boolean = false,
  val date: Boolean = false,
) {
  val ready get() = if (number) (base.isNotBlank() || original || date) && start.toUIntOrNull() != null else find.isNotEmpty()

  fun json(): JSONObject = JSONObject().put("number", number).put("base", base).put("start", start)
    .put("find", find).put("replacement", replacement).put("original", original).put("date", date)

  companion object {
    fun read(row: JSONObject) = Pattern(
      row.getBoolean("number"), row.getString("base"), row.getString("start"),
      row.getString("find"), row.getString("replacement"), row.getBoolean("original"), row.getBoolean("date"),
    ).also {
      require(it.ready && it.start.length <= 9 && it.start.all { digit -> digit in '0'..'9' })
      require(it.base.length <= 255 && it.find.length <= 255 && it.replacement.length <= 255)
    }
  }

  fun parts(day: String?, stem: String, counter: String = start) = listOfNotNull(
    day.takeIf { date }, base.trim().takeIf { it.isNotEmpty() }, stem.takeIf { original }, counter,
  )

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
    } else stem.replace(find, replacement)
    return if (next.isBlank()) "" else (next + name.substring(split)).take(256)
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
    target.exists() -> NameProblem.Conflict
    else -> null
  }
}

internal class RenamePlan(val pattern: Pattern, val rows: List<Rename>) {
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
    checkpoint: () -> Unit,
  ): RenamePlan {
    require(pattern.ready)
    val names = entries.mapIndexed { index, entry ->
      checkpoint()
      val source = File(entry.path)
      val snapshot = version(source)?.takeIf {
        it.folder == entry.isDirectory && (it.folder || it.size == entry.sizeBytes) &&
          it.modified == entry.lastModified / 1000
      }
      Rename(source, pattern.name(entry, index, dates), snapshot)
    }
    val counts = names.groupingBy { it.target.path.lowercase(Locale.ROOT) }.eachCount()
    val rows = names.map { row ->
      checkpoint()
      if (!row.changed) return@map row
      val issue = row.check(busy) ?: if (counts.getValue(row.target.path.lowercase(Locale.ROOT)) > 1) NameProblem.Conflict else null
      row.copy(problem = issue)
    }
    return RenamePlan(pattern, rows)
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
        Trash.transfer(source, target, original.folder) {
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
