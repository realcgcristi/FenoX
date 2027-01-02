package com.local.filemanager.data

import com.local.filemanager.transfer.CopySession
import com.local.filemanager.transfer.version
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.BitSet
import java.util.UUID
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod

/** Whether the clipboard holds items to copy or to move. */
enum class ClipboardMode { Copy, Cut }

data class FileClipboardState(
  val mode: ClipboardMode? = null,
  val paths: List<String> = emptyList(),
) {
  val isActive: Boolean get() = mode != null && paths.isNotEmpty()
  val count: Int get() = paths.size
}

internal fun String.ancestor(paths: Set<String>): String? {
  var slash = lastIndexOf('/')
  while (slash > 0) {
    val parent = substring(0, slash)
    if (parent in paths) return parent
    slash = lastIndexOf('/', slash - 1)
  }
  return null
}

/**
 * App-wide copy/cut clipboard. Kept outside the browser ViewModels so items can
 * be copied in one folder, browsed elsewhere and pasted into another folder.
 */
object FileClipboard {
  private val _state = MutableStateFlow(FileClipboardState())
  val state: StateFlow<FileClipboardState> = _state.asStateFlow()

  fun copy(paths: Collection<String>) {
    val list = paths.distinct()
    _state.value = if (list.isEmpty()) FileClipboardState() else FileClipboardState(ClipboardMode.Copy, list)
  }

  fun cut(paths: Collection<String>) {
    val list = paths.distinct()
    _state.value = if (list.isEmpty()) FileClipboardState() else FileClipboardState(ClipboardMode.Cut, list)
  }

  internal fun add(start: FileClipboardState, paths: Collection<String>): Int? {
    if (!start.isActive || _state.value !== start) return null
    val previous = start.paths.toSet()
    val combined = previous + paths
    val roots = combined.filterNot { it.ancestor(combined) != null }
    val added = roots.count { it !in previous }
    if (added == 0) return 0
    return if (_state.compareAndSet(start, start.copy(paths = roots))) added else null
  }

  fun finish(start: FileClipboardState, result: PasteResult, merged: Set<String> = emptySet()): FileClipboardState? {
    if (_state.value !== start || (!result.cut && !result.stopped && result.failed.isEmpty())) return null
    val done = result.completedSources.toMutableSet()
    if (!result.stopped && result.failed.isEmpty() && result.skipped.isEmpty()) done.addAll(merged)
    result.failed.filter { it.issue == PasteIssue.NotFound || it.issue == PasteIssue.Changed }.forEach { done += it.path }
    val remaining = start.paths.filterNot { it in done }
    val next = if (remaining.isEmpty()) FileClipboardState() else start.copy(paths = remaining)
    return if (_state.compareAndSet(start, next) && next.isActive) next else null
  }

  fun renamed(before: String, after: String) {
    _state.update { state ->
      state.copy(paths = state.paths.map { path ->
        if (path == before || path.startsWith("$before/")) after + path.removePrefix(before) else path
      }.distinct())
    }
  }

  fun discard(path: String) {
    _state.update { current ->
      val remaining = current.paths - path
      if (remaining.isEmpty()) FileClipboardState() else current.copy(paths = remaining)
    }
  }

  fun clear() {
    _state.value = FileClipboardState()
  }

  /** Drops [paths] (moved or no longer existing items) from a cut clipboard. */
  fun remove(paths: Collection<String>) {
    val gone = paths.toSet()
    _state.update { current ->
      if (current.mode != ClipboardMode.Cut || gone.isEmpty()) return@update current
      val remaining = current.paths.filterNot { it in gone }
      if (remaining.isEmpty()) FileClipboardState() else current.copy(paths = remaining)
    }
  }

  /**
   * Drops deleted [paths] (and anything inside a deleted folder) from the clipboard,
   * whether it was holding items for Copy or for Cut.
   */
  fun prune(paths: Collection<String>) {
    if (paths.isEmpty()) return
    val roots = paths.toList()
    _state.update { current ->
      if (!current.isActive) return@update current
      val remaining = current.paths.filterNot { path ->
        roots.any { root ->
          path == root || path.startsWith("$root/") || path.startsWith(root + File.separator)
        }
      }
      if (remaining.size == current.paths.size) {
        current
      } else if (remaining.isEmpty()) {
        FileClipboardState()
      } else {
        current.copy(paths = remaining)
      }
    }
  }
}

enum class DeleteIssue { PermissionDenied, Failed }

data class DeleteFailure(val path: String, val issue: DeleteIssue)

data class DeleteResult(
  /** Source paths that are gone after the operation. */
  val deletedPaths: List<String> = emptyList(),
  val failed: List<DeleteFailure> = emptyList(),
) {
  val deletedCount: Int get() = deletedPaths.size
  val failedCount: Int get() = failed.size
}

/** Result of zipping items into a new archive. */
data class CompressOutcome(
  /** Path of the created archive, or null when nothing could be compressed. */
  val zipPath: String? = null,
  /** Number of top-level selected items added to the archive. */
  val addedCount: Int = 0,
  /** Selected items that were missing or could not be read. */
  val failedCount: Int = 0,
) {
  val success: Boolean get() = zipPath != null
}

/** Size and contents summary shown in the Properties dialog. */
data class EntryProperties(
  val name: String,
  val path: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  /** For files: 1. For folders: number of files inside, recursively. */
  val fileCount: Int,
  /** For folders: number of sub-folders inside, recursively. */
  val folderCount: Int,
  val lastModified: Long,
)

enum class PasteIssue { DestinationMissing, NotFound, Changed, IntoItself, PermissionDenied, CannotMove, Failed }

data class PasteFailure(val path: String, val issue: PasteIssue)

data class PasteResult(
  /** Source paths that were copied/moved successfully. */
  val completedSources: List<String> = emptyList(),
  /** Destination paths that were created. */
  val completedDestinations: List<String> = emptyList(),
  /** Sources that were skipped because a cut item is already in the target folder. */
  val unchanged: List<String> = emptyList(),
  val failed: List<PasteFailure> = emptyList(),
  val cut: Boolean = false,
  val stopped: Boolean = false,
  val skipped: List<String> = emptyList(),
  val verified: Boolean = false,
) {
  val pastedCount: Int get() = completedSources.size
  val failedCount: Int get() = failed.size
}

sealed interface RenameResult {
  data class Success(val file: File) : RenameResult
  data object Unchanged : RenameResult
  data object InvalidName : RenameResult
  data object AlreadyExists : RenameResult
  data object Failed : RenameResult
}

/** Pure java.io file helpers behind the browser's copy / cut / paste / rename actions. */
object FileOperations {
  private val partials = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  internal fun staging(path: String): Boolean {
    if (Archives.staging(path) || com.local.filemanager.transfer.ServerCopy.staging(path)) return true
    return partials.any { root -> path.equals(root, true) || path.startsWith("$root/", true) }
  }

  private const val BUFFER_SIZE = 64 * 1024
  private class Stopped : IOException()
  private class Changed : IOException()

  /** A name is valid when it is non-blank, not "." / "..", has no separators and fits in 255 UTF-8 bytes. */
  fun isValidName(name: String): Boolean {
    if (name.isEmpty() || name == "." || name == "..") return false
    if (name != name.trim()) return false
    if (name.any { it == '/' || it == '\\' || it == '\u0000' }) return false
    return name.toByteArray(Charsets.UTF_8).size <= 255
  }

  /** First free name in [dir] for [sourceName], adding " (1)", " (2)", … before the extension. */
  fun uniqueDestination(dir: File, sourceName: String, isDirectory: Boolean): File {
    val direct = File(dir, sourceName)
    if (!direct.exists()) return direct
    var index = 1
    while (true) {
      val candidate = File(dir, numberedName(sourceName, isDirectory, index))
      if (!candidate.exists()) return candidate
      index++
    }
  }

  internal class Names {
    private val used = hashSetOf<String>()
    private val next = hashMapOf<Pair<String, Boolean>, Int>()

    fun reserve(name: String, folder: Boolean): String {
      val key = name.lowercase()
      if (used.add(key)) return name
      val group = key to folder
      var index = next[group] ?: 1
      while (true) {
        val label = numberedName(name, folder, index++)
        if (used.add(label.lowercase())) {
          next[group] = index
          return label
        }
      }
    }
  }

  internal fun numberedName(name: String, isDirectory: Boolean, index: Int): String {
    val suffix = " ($index)"
    val limit = 255 - suffix.length
    val dot = if (isDirectory) -1 else name.lastIndexOf('.')
    val extension = if (dot > 0) name.substring(dot) else ""
    if (name.length <= limit / 3 || name.toByteArray().size <= limit)
      return name.removeSuffix(extension) + suffix + extension

    // leave room for at least one full code point before the suffix
    val tail = extension.takeIf { it.toByteArray().size <= limit - 4 }.orEmpty()
    val bytes = name.toByteArray()
    var end = limit - tail.toByteArray().size
    while ((bytes[end].toInt() and 0xc0) == 0x80) end--
    return bytes.decodeToString(0, end) + suffix + tail
  }

  /**
   * Copies [paths] into [destinationDir]. Copies are never destructive: an
   * existing name in the destination gets a " (1)" suffix. For a cut, items are
   * moved, items already in [destinationDir] are reported as unchanged, and a
   * folder can never be moved into itself.
   */
  internal fun paste(
    paths: List<String>,
    destinationDir: File,
    cut: Boolean,
    cancelled: () -> Boolean = { false },
    progress: (Int) -> Unit = {},
    transferred: (File, Int) -> Unit = { _, _ -> },
    unchangedSource: (String) -> Boolean = { true },
    preparing: (Int, File, File) -> Unit = { _, _, _ -> },
    completed: (File, File) -> Unit = { _, _ -> },
    destination: (File) -> File? = { null },
    publish: ((File, File) -> Unit)? = null,
    session: CopySession? = null,
    buffer: ByteArray = ByteArray(BUFFER_SIZE),
  ): PasteResult {
    var stopped = false
    val completedSources = ArrayList<String>()
    val completedDestinations = ArrayList<String>()
    val unchanged = ArrayList<String>()
    val failed = ArrayList<PasteFailure>()

    val destDirCanonical = canonicalOrAbsolute(destinationDir)
    if (!destinationDir.exists() || !destinationDir.isDirectory) {
      return PasteResult(
        failed = paths.map { PasteFailure(it, PasteIssue.DestinationMissing) },
        cut = cut,
      )
    }

    for ((index, raw) in paths.distinct().withIndex()) {
      if (cancelled()) {
        stopped = true
        break
      }
      progress(index)
      val source = File(raw)
      if (!source.exists()) {
        failed += PasteFailure(raw, PasteIssue.NotFound)
        continue
      }
      if (!unchangedSource(raw)) {
        failed += PasteFailure(raw, PasteIssue.Changed)
        continue
      }
      val sourceCanonical = canonicalOrAbsolute(source)
      if (source.isDirectory && isInsideOrSame(destDirCanonical, sourceCanonical)) {
        failed += PasteFailure(raw, PasteIssue.IntoItself)
        continue
      }
      if (cut && canonicalOrAbsolute(source.parentFile ?: File("/")) == destDirCanonical) {
        unchanged += raw
        continue
      }
      val target = destination(source) ?: uniqueDestination(destinationDir, source.name, source.isDirectory)
      try {
        val moved = transfer(source, target, cut, cancelled, transferred, unchangedSource, buffer, publish, session) {
          preparing(index, target, it)
        }
        if (!moved) {
          failed += PasteFailure(raw, PasteIssue.CannotMove)
          continue
        }
        completedSources += raw
        completedDestinations += target.absolutePath
        completed(source, target)
        runCatching { session?.committed(source) }
      } catch (_: Changed) {
        failed += PasteFailure(raw, PasteIssue.Changed)
      } catch (_: Stopped) {
        stopped = true
        break
      } catch (_: SecurityException) {
        failed += PasteFailure(raw, PasteIssue.PermissionDenied)
      } catch (_: Exception) {
        failed += PasteFailure(raw, if (unchangedSource(raw)) PasteIssue.Failed else PasteIssue.Changed)
      }
    }

    return PasteResult(
      completedSources = completedSources,
      completedDestinations = completedDestinations,
      unchanged = unchanged,
      stopped = stopped,
      failed = failed,
      cut = cut,
    )
  }

  internal fun receive(
    names: List<String>,
    folder: File,
    valid: () -> Boolean,
    cancelled: () -> Boolean,
    report: (Int, Int) -> Unit,
    open: (Int) -> InputStream,
    length: (Int) -> Long?,
    imports: com.local.filemanager.transfer.Imports,
  ): PasteResult {
    val saved = mutableListOf<String>()
    val targets = mutableListOf<String>()
    val failed = mutableListOf<PasteFailure>()
    val buffer = ByteArray(BUFFER_SIZE)
    for ((index, name) in names.withIndex()) {
      if (cancelled()) break
      val stage = File(folder, ".fenox-${UUID.randomUUID()}.part")
      var owned = false
      try {
        require(valid() && isValidName(name) && !Trash.reserved(File(folder, name).path))
        report(index, 0)
        val target = uniqueDestination(folder, name, false)
        partials.add(stage.path)
        open(index).use { input ->
          check(stage.createNewFile())
          owned = true
          imports.stage(stage, target)
          stage.outputStream().use { output ->
            while (!cancelled()) {
              val count = input.read(buffer)
              if (count < 0) break
              output.write(buffer, 0, count)
              report(index, count)
            }
          }
        }
        if (cancelled()) break
        length(index)?.let { check(it == stage.length()) }
        check(valid())
        Trash.transfer(stage, target, false, valid)
        owned = false
        imports.added(target)
        saved += name
        targets += target.path
      } catch (_: Exception) {
        failed += PasteFailure(name, PasteIssue.Failed)
      } finally {
        if (owned) stage.delete()
        partials.remove(stage.path)
      }
    }
    return PasteResult(saved, targets, failed = failed, stopped = cancelled())
  }

  /** Renames [source] inside its own folder. Trimmed input is used. */
  fun rename(source: File, newName: String): RenameResult {
    val name = newName.trim()
    if (name == source.name) return RenameResult.Unchanged
    if (!isValidName(name)) return RenameResult.InvalidName
    if (!source.exists()) return RenameResult.Failed
    val target = File(source.parentFile, name)
    if (target.exists()) {
      if (!alias(source, target)) return RenameResult.AlreadyExists
      return runCatching {
        rename(source, target, source.isDirectory) { alias(source, target) }
        RenameResult.Success(target)
      }.getOrDefault(RenameResult.Failed)
    }
    return if (source.renameTo(target)) RenameResult.Success(target) else RenameResult.Failed
  }

  private fun transfer(
    source: File,
    target: File,
    cut: Boolean,
    cancelled: () -> Boolean,
    transferred: (File, Int) -> Unit,
    unchangedSource: (String) -> Boolean,
    buffer: ByteArray,
    publish: ((File, File) -> Unit)?,
    session: CopySession?,
    preparing: (File) -> Unit,
  ): Boolean {
    if (cancelled()) throw Stopped()
    if (!unchangedSource(source.path)) throw Changed()
    if (cut && publish != null) {
      publish(source, source)
      return true
    }
    if (publish == null && target.exists()) throw IOException()
    if (cut && source.renameTo(target)) return true
    // a partial recursive delete would leave neither folder safe to roll back
    if (cut && !source.isFile) return false

    val modified = source.lastModified()
    val temporary = session?.stage(source) ?: File(target.parentFile, ".fenox-${UUID.randomUUID()}.part")
    val created = ArrayList<File>()
    partials.add(temporary.path)
    try {
      copyEntry(source, temporary, created, cancelled, transferred, buffer, sync = cut, session = session) {
        session?.started(it)
        preparing(it)
      }
      session?.validate(buffer) { if (cancelled()) throw Stopped() }
      if (cancelled()) throw Stopped()
      if (!unchangedSource(source.path) || source.lastModified() != modified || (source.isFile && temporary.length() != source.length())) {
        throw Changed()
      }
      if (publish != null) publish(source, temporary)
      else if (target.exists() || !temporary.renameTo(target)) throw IOException()
    } catch (error: Exception) {
      if (session != null) session.abandon()
      else for (file in created.asReversed()) runCatching { file.delete() }
      throw error
    } finally {
      partials.remove(temporary.path)
    }
    if (!cut || !source.exists()) return true
    if (!unchangedSource(source.path)) throw Changed()
    return source.delete()
  }

  private fun copyEntry(
    source: File,
    destination: File,
    created: MutableList<File>,
    cancelled: () -> Boolean,
    transferred: (File, Int) -> Unit,
    buffer: ByteArray,
    sync: Boolean = false,
    session: CopySession? = null,
    preparing: ((File) -> Unit)? = null,
  ) {
    if (cancelled()) throw Stopped()
    if (!source.exists()) throw IOException("Source does not exist")
    if (source.canonicalFile != source.absoluteFile) throw Changed()
    val modified = source.lastModified()
    val folder = source.isDirectory
    val original = if (session != null) checkNotNull(version(source)) else null
    if (session?.reuse(destination, folder) != true) {
      val made = if (folder) destination.mkdir() else destination.createNewFile()
      if (!made) throw IOException("Destination already exists")
      if (session == null) created.add(destination)
    }
    preparing?.invoke(destination)
    if (folder) {
      val children = source.listFiles() ?: throw IOException("Could not read ${source.name}")
      for (child in children) {
        copyEntry(child, File(destination, child.name), created, cancelled, transferred, buffer, session = session)
      }
      if (session != null) check(destination.list()?.size == children.size)
    } else if (session != null) {
      session.stream(source, destination, buffer, transferred) { if (cancelled()) throw Stopped() }
    } else {
      FileInputStream(source).use { input ->
        FileOutputStream(destination).use { output ->
          val total = source.length()
          var copied = 0L
          while (true) {
            if (cancelled()) throw Stopped()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            copied += count
            transferred(source, count)
          }
          if (copied != total) throw IOException()
          if (sync) output.fd.sync()
        }
      }
    }
    if (source.lastModified() != modified) throw Changed()
    destination.setLastModified(modified)
    session?.recorded(source, original, destination)
  }

  /**
   * Permanently deletes [paths] (folders with everything inside them). Paths that
   * are already gone count as deleted; unreadable or protected items are reported
   * in [DeleteResult.failed].
   */
  fun delete(paths: List<String>): DeleteResult {
    val deleted = ArrayList<String>()
    val failed = ArrayList<DeleteFailure>()
    for (raw in paths.distinct()) {
      val file = File(raw)
      if (!file.exists()) {
        deleted += raw
        continue
      }
      try {
        if (file.deleteRecursively()) {
          deleted += raw
        } else {
          failed += DeleteFailure(raw, DeleteIssue.Failed)
        }
      } catch (_: SecurityException) {
        failed += DeleteFailure(raw, DeleteIssue.PermissionDenied)
      } catch (_: Exception) {
        failed += DeleteFailure(raw, DeleteIssue.Failed)
      }
    }
    return DeleteResult(deletedPaths = deleted, failed = failed)
  }

  /**
   * Zips [sources] into a new archive inside [destinationDir] without overwriting
   * anything: one item becomes `<name>.zip`, several become `Archive.zip`, and a
   * free " (1)" style name is picked on collision. Returns the archive path and how
   * many top-level items were added.
   */
  fun compress(
    sources: List<String>,
    destinationDir: File,
    password: CharArray? = null,
    checkpoint: () -> Unit = {},
  ): CompressOutcome {
    val unique = sources.distinct()
    if (!destinationDir.exists() || !destinationDir.isDirectory) {
      return CompressOutcome(failedCount = unique.size)
    }
    val entries = unique.map { File(it) }.filter { it.exists() }
    val missing = unique.size - entries.size
    if (entries.isEmpty()) return CompressOutcome(failedCount = unique.size)

    val baseName = if (entries.size == 1) {
      val name = entries.first().name
      if (name.endsWith(".zip", ignoreCase = true)) name else "$name.zip"
    } else {
      "Archive.zip"
    }
    val target = uniqueDestination(destinationDir, baseName, isDirectory = false)
    checkpoint()
    if (!runCatching { target.createNewFile() }.getOrDefault(false)) return CompressOutcome(failedCount = unique.size)
    var added = 0
    try {
      ZipOutputStream(BufferedOutputStream(FileOutputStream(target)), password).use { zip ->
        val names = mutableSetOf<String>()
        for (entry in entries) {
          var name = entry.name
          var index = 1
          while (!names.add(name.lowercase())) name = numberedName(entry.name, entry.isDirectory, index++)
          addToZip(zip, entry, name, password != null, checkpoint)
          added++
        }
      }
    } catch (failure: Exception) {
      // Abort the whole archive rather than leave a corrupt zip behind.
      runCatching { target.delete() }
      if (failure is CancellationException) throw failure
      return CompressOutcome(zipPath = null, addedCount = 0, failedCount = unique.size)
    }
    return CompressOutcome(
      zipPath = target.absolutePath,
      addedCount = added,
      failedCount = missing,
    )
  }

  fun extract(archive: File, password: CharArray? = null, checkpoint: () -> Unit = {}): File {
    val book = Archives.read(archive, password, checkpoint)
    val target = book.destination(requireNotNull(archive.parentFile))
    Archives.extract(book, BitSet(), target, checkpoint, password)
    return target
  }

  internal fun zipParameters(file: File, name: String, directory: Boolean, encrypted: Boolean) = ZipParameters().apply {
    fileNameInZip = name
    lastModifiedFileTime = file.lastModified()
    entrySize = if (directory) 0 else file.length()
    if (encrypted && !directory) {
      setEncryptFiles(true)
      encryptionMethod = EncryptionMethod.AES
      aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
    }
  }

  private fun addToZip(zip: ZipOutputStream, file: File, entryName: String, encrypted: Boolean, checkpoint: () -> Unit) {
    checkpoint()
    val directory = file.isDirectory
    val name = if (directory) "$entryName/" else entryName
    zip.putNextEntry(zipParameters(file, name, directory, encrypted))
    if (directory) {
      zip.closeEntry()
      val children = file.listFiles() ?: throw IOException()
      for (child in children) if (!staging(child.path)) addToZip(zip, child, name + child.name, encrypted, checkpoint)
    } else {
      FileInputStream(file).use { input ->
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
          checkpoint()
          val read = input.read(buffer)
          if (read < 0) break
          zip.write(buffer, 0, read)
        }
      }
      zip.closeEntry()
    }
  }

  /**
   * Computes properties for [paths]; folders are measured recursively. Missing
   * paths are skipped.
   */
  fun properties(paths: List<String>): List<EntryProperties> {
    val result = ArrayList<EntryProperties>()
    for (raw in paths.distinct()) {
      val file = File(raw)
      if (!file.exists()) continue
      if (file.isDirectory) {
        val counts = countTree(file)
        result += EntryProperties(
          name = file.name,
          path = file.absolutePath,
          isDirectory = true,
          sizeBytes = counts.size,
          fileCount = counts.files,
          folderCount = counts.folders,
          lastModified = file.lastModified(),
        )
      } else {
        result += EntryProperties(
          name = file.name,
          path = file.absolutePath,
          isDirectory = false,
          sizeBytes = file.length(),
          fileCount = 1,
          folderCount = 0,
          lastModified = file.lastModified(),
        )
      }
    }
    return result
  }

  private data class TreeCounts(val size: Long, val files: Int, val folders: Int)

  internal fun bytes(paths: List<String>, cancelled: () -> Boolean): Long = paths.sumOf { path ->
    if (cancelled()) return 0L
    val file = File(path)
    if (file.isDirectory) countTree(file, cancelled).size else file.length()
  }

  private fun countTree(root: File, cancelled: () -> Boolean = { false }): TreeCounts {
    var size = 0L
    var files = 0
    var folders = 0
    val stack = ArrayDeque<File>()
    stack.addLast(root)
    while (stack.isNotEmpty()) {
      val dir = stack.removeLast()
      val children = try {
        dir.listFiles()
      } catch (_: SecurityException) {
        null
      } ?: continue
      for (child in children) {
        if (cancelled()) return TreeCounts(0L, 0, 0)
        if (staging(child.path)) continue
        try {
          if (child.isDirectory) {
            if (child.canonicalFile != child.absoluteFile) continue
            folders++
            stack.addLast(child)
          } else {
            files++
            size += child.length()
          }
        } catch (_: SecurityException) {
          // Skip anything unreadable.
        }
      }
    }
    return TreeCounts(size, files, folders)
  }

  private fun canonicalOrAbsolute(file: File): File =
    runCatching { file.canonicalFile }.getOrElse { file.absoluteFile }

  private fun isInsideOrSame(child: File, parent: File): Boolean {
    val childPath = child.path
    val parentPath = parent.path
    return childPath == parentPath || childPath.startsWith(parentPath + File.separator)
  }
}
