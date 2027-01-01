package com.local.filemanager.transfer

import android.content.Context
import android.os.Build
import android.os.Environment
import android.system.Os
import android.widget.Toast
import com.local.filemanager.R
import com.local.filemanager.data.AnalysisCategory
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.duplicates
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.data.sameBytes
import com.local.filemanager.ui.browser.available
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal enum class Choice { Both, Skip, Rename, Replace, Merge, Identical, Newer, Larger }

internal class Decision(val choice: Choice, val name: String, val repeat: Boolean, val matching: Boolean)

internal class Conflict(
  val incoming: File,
  val existing: File,
  val next: File,
  val replace: Boolean,
  val merge: Boolean,
  val more: Boolean,
  val copying: Boolean,
  val comparable: Boolean,
  val matching: Boolean,
  val changed: Boolean,
  val available: (String) -> Boolean,
) {
  val answer = CompletableDeferred<Decision?>()
}

internal fun version(file: File): String? = runCatching {
  val stat = Os.lstat(file.path)
  val id = "${stat.st_dev}:${stat.st_ino}:${stat.st_size}:${stat.st_mtime}:${stat.st_ctime}"
  if (Build.VERSION.SDK_INT >= 27) "$id:${stat.st_mtim.tv_nsec}:${stat.st_ctim.tv_nsec}" else id
}.getOrNull()

internal data class Step(
  val source: File,
  val target: File,
  val root: Int,
  val original: String,
  val parent: String,
  val replace: String? = null,
  val partial: Partial? = null,
  val media: Step? = null,
  val dependency: String? = null,
  val proof: Pair<File, String>? = null,
  val snapshot: String? = null,
) {
  private var published = false
  var backup: Trash.Backup? = null
    private set

  fun ready(): Boolean = runCatching {
    media?.published != false && (proof == null || version(proof.first) == proof.second) &&
      original == version(source) && parent == stamp(target.parent!!, true) &&
      !FileOperations.staging(source.path) && !FileOperations.staging(target.path) &&
      source.canonicalFile == source && target.canonicalFile == target
  }.getOrDefault(false)

  fun publish(context: Context, staged: File, saved: (Trash.Backup) -> Unit, valid: () -> Boolean) = synchronized(Trash) {
    check(ready() && valid())
    if (snapshot != null) check(Trash.signature(source) == snapshot)
    val old = if (replace == null) null else checkNotNull(Trash.move(context, listOf(target.path)) {
      Trash.signature(target) == replace && ready() && valid()
    }.singleOrNull())
    try {
      backup = old?.let(Trash::backup)
      backup?.let(saved)
      Trash.transfer(staged, target, staged.isDirectory) { ready() && valid() }
      published = true
    } catch (error: Exception) {
      if (old != null && !target.exists()) Trash.restore(context, old)
      throw error
    }
  }
}

internal class PastePlan(
  val entries: List<Step>,
  val skipped: List<String>,
  val merged: Set<String>,
  val retry: Receipt? = null,
) {
  var limits: CopyLimits? = null
  var budget: Budget? = null
  var destinationToken: Int? = null
  val paths = entries.map { it.source.path }
  val bySource = entries.associateBy { it.source.path }
}

internal class Simulation(val plan: PastePlan, val moving: Boolean, val space: Space, val copies: Map<Step, File>) {
  val answer = CompletableDeferred<Boolean?>()
}

internal object Paste {
  private val preview = MutableStateFlow<Simulation?>(null)
  val simulation = preview.asStateFlow()
  private val current = MutableStateFlow<Conflict?>(null)
  val conflict = current.asStateFlow()
  private val comparing = MutableStateFlow<File?>(null)
  val checking = comparing.asStateFlow()
  private val warning = MutableStateFlow<Space?>(null)
  val space = warning.asStateFlow()
  private var planning: Deferred<Boolean>? = null

  fun cancel() {
    if (comparing.value != null) planning?.cancel()
  }

  fun request(
    context: Context, clipboard: FileClipboardState, destination: File, schedule: Schedule? = null,
    limits: CopyLimits? = null, simulate: Boolean = false,
  ): Deferred<Boolean>? {
    if (!clipboard.isActive || planning?.isCompleted == false) return null
    if (schedule != null && clipboard.mode != ClipboardMode.Copy) return null
    val app = context.applicationContext
    val token = SettingsStore.get(app).destinationToken
    return CoroutineScope(Dispatchers.Main).async {
      try {
        var plan = withContext(Dispatchers.IO) { prepare(clipboard, destination, schedule != null) } ?: return@async false
        val moving = clipboard.mode == ClipboardMode.Cut
        var omitted = emptyMap<Step, File>()
        val detect = !moving && schedule == null && app.getSharedPreferences("copy", Context.MODE_PRIVATE).getBoolean("duplicates", false)
        if (simulate || detect) {
          comparing.value = destination
          val copies = if (moving) emptyMap() else withContext(Dispatchers.IO) { copies(plan) }
          if (simulate || copies.isNotEmpty()) {
            val space = withContext(Dispatchers.IO) { measure(destination, plan, moving) }
            val sheet = Simulation(plan, moving, space, copies)
            comparing.value = null
            preview.value = sheet
            val skip = sheet.answer.await() ?: return@async false
            preview.value = null
            if (skip && copies.isNotEmpty()) {
              omitted = copies
              val skipped = copies.keys.map { it.source.path }
              plan = PastePlan(plan.entries.filterNot { it in copies }, plan.skipped + skipped, plan.merged)
            }
          }
        }
        plan.limits = limits
        plan.destinationToken = token
        if (plan.entries.isNotEmpty() && !capacity(destination, plan, moving)) return@async false
        if (omitted.isNotEmpty()) {
          comparing.value = destination
          withContext(Dispatchers.IO) {
            val checked = omitted.mapValues { (step, file) -> checkNotNull(step.duplicate(file)) }
            for ((step, file) in omitted) {
              check(step.ready() && version(file) == checked.getValue(step) && !TransferService.inUse(file.path))
            }
          }
          comparing.value = null
        }
        val error = when {
          plan.entries.isEmpty() -> app.getString(R.string.paste_skipped, plan.skipped.size)
          schedule != null -> {
            schedule.enqueue(app, destination, plan)
            Toast.makeText(context, app.getString(R.string.transfer_scheduled) + " · " + schedule.date, Toast.LENGTH_LONG).show()
            null
          }
          !TransferService.enqueue(app, clipboard, destination, plan = plan) -> app.getString(R.string.clipboard_busy)
          else -> null
        }
        if (error != null) Toast.makeText(app, error, Toast.LENGTH_SHORT).show()
        error == null
      } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        Toast.makeText(app, app.getString(R.string.transfer_changed), Toast.LENGTH_LONG).show()
        false
      } finally {
        comparing.value = null
        preview.value = null
        current.value = null
        warning.value = null
      }
    }.also { planning = it }
  }

  private suspend fun Step.duplicate(file: File): String? {
    currentCoroutineContext().ensureActive()
    if (source == file || TransferService.inUse(file.path) || !file.isFile || file.canonicalFile != file || !ready()) return null
    val before = version(file) ?: return null
    return before.takeIf { sameBytes(source, file, source.length()) && before == version(file) && ready() }
  }

  private suspend fun copies(plan: PastePlan): Map<Step, File> {
    val found = mutableMapOf<Step, File>()
    val linked = plan.entries.mapNotNullTo(hashSetOf()) { it.media }
    val replacing = plan.entries.filter { it.replace != null }.mapTo(hashSetOf()) { it.target }
    val folders = replacing.filter { it.isDirectory }
    val job = currentCoroutineContext()
    val eligible = plan.entries.filter { it.media == null && it !in linked && it.replace == null && it.source.isFile }
    for ((folder, steps) in eligible.groupBy { it.target.parentFile }) {
      if (folder != null && folders.any { folder.startsWith(it) }) continue
      val sizes = steps.groupBy { it.source.length() }
      val targets = folder?.listFiles().orEmpty().filter { file ->
        job.ensureActive()
        !file.isHidden && file !in replacing && file.length() in sizes && file.isFile &&
          file.canonicalFile == file && !TransferService.inUse(file.path)
      }.groupBy { it.length() }
      fun item(file: File) = runCatching {
        StorageItem(file.parent!!, file.name, AnalysisCategory.Others, Os.lstat(file.path))
      }.getOrNull()
      for ((size, sources) in sizes) {
        val existing = targets[size] ?: continue
        val index = mutableMapOf<String, File>()
        if (size > 0 && sources.size > 1) {
          val candidates = (sources.map { it.source } + existing).distinct().mapNotNull(::item)
          val destinations = existing.mapTo(hashSetOf()) { it.path }
          val groups = duplicates(candidates, { TransferService.inUse(it) }) { _, _ -> }.first
          for (group in groups) {
            val copy = group.files.firstOrNull { it.path in destinations } ?: continue
            for (file in group.files) index[file.path] = File(copy.path)
          }
        }
        for (step in sources) {
          job.ensureActive()
          if (!step.ready()) continue
          val matches = if (size == 0L || sources.size == 1) existing else listOfNotNull(index[step.source.path])
          for (file in matches) {
            if (step.duplicate(file) != null) {
              found[step] = file
              break
            }
          }
        }
      }
    }
    return found
  }

  private suspend fun measure(folder: File, plan: PastePlan, moving: Boolean): Space {
    val volume = Volume(folder)
    val task = currentCoroutineContext()
    val budget = volume.measure(plan.entries, moving) { task.ensureActive(); false }
    plan.budget = budget
    return volume.check(budget, TransferService.queue.value)
  }

  private suspend fun capacity(folder: File, plan: PastePlan, moving: Boolean): Boolean {
    comparing.value = folder
    val result = withContext(Dispatchers.IO) { measure(folder, plan, moving) }
    comparing.value = null
    if (!result.blocked && !result.uncertain) return true
    warning.value = result
    return result.answer.await() && !result.blocked
  }

  private class Candidate(val source: File, val parent: File, val root: Int, var matching: Boolean = false) {
    val original = checkNotNull(version(source))
    val parentId = checkNotNull(stamp(parent.path, true))
    var changed = false
  }

  private suspend fun prepare(clipboard: FileClipboardState, directory: File, delayed: Boolean): PastePlan? {
    val root = Environment.getExternalStorageDirectory()
    check(directory.available(root))
    val destination = checkNotNull(stamp(directory.path, true))
    val pending = ArrayDeque<Candidate>()
    val sources = clipboard.paths.map { Trash.original(it) }
    val selected = sources.mapTo(HashSet()) { it.path.lowercase(Locale.ROOT) }
    sources.forEachIndexed { index, source ->
      check(!directory.startsWith(source))
      var parent = source.parentFile
      while (parent != null && parent != root) {
        check(parent.path.lowercase(Locale.ROOT) !in selected)
        parent = parent.parentFile
      }
      pending.addLast(Candidate(source, directory, index))
    }
    val choices = mutableMapOf<Pair<Boolean, Boolean>, Choice>()
    val reserved = mutableMapOf<String, File>()
    val skipped = mutableListOf<String>()
    val merged = mutableSetOf<String>()
    val steps = mutableListOf<Step>()
    val copying = clipboard.mode == ClipboardMode.Copy
    var repeatMatching = false
    while (pending.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      val item = pending.removeFirst()
      val matching = item.matching
      val source = item.source
      val parent = item.parent
      check(parent.available(root) && source.canonicalFile == source && !FileOperations.staging(source.path))
      val parentId = item.parentId
      val original = item.original
      check(stamp(parent.path, true) == parentId && version(source) == original)
      val folder = source.isDirectory
      var target = Trash.original(File(parent, source.name).path)
      var replacement: String? = null
      val planned = reserved[target.path.lowercase(Locale.ROOT)]
      val existing = planned ?: target
      if (item.changed) check(existing.isFile && source.isFile)
      if (clipboard.mode == ClipboardMode.Cut && source.parentFile == parent) {
        skipped += source.path
        continue
      }
      if (existing.exists()) {
        val before = checkNotNull(version(existing))
        val kind = folder to existing.isDirectory
        val protectedTarget = planned != null || sources.any { it.startsWith(target) } ||
          stamp(source.path, true) == stamp(existing.path, true) || TransferService.inUse(target.path) ||
          FileOperations.staging(target.path)
        val merge = !delayed && !protectedTarget && folder && existing.isDirectory
        val replace = !delayed && !protectedTarget && folder == existing.isDirectory
        val comparable = copying && replace && source.isFile && existing.isFile && source.length() == existing.length()
        if (matching && comparable) {
          comparing.value = source
          val equal = sameBytes(source, existing, source.length())
          check(version(source) == original && version(existing) == before && stamp(parent.path, true) == parentId)
          if (equal) {
            skipped += source.path
            continue
          }
        }
        fun vacant(name: String): Boolean {
          val file = File(parent, name)
          return FileOperations.isValidName(name) && !Trash.reserved(file.path) &&
            file.path.lowercase(Locale.ROOT) !in reserved && !file.exists()
        }
        val automatic = if (item.changed) null else choices[kind]?.takeUnless {
          when (it) {
            Choice.Newer, Choice.Larger -> !replace || folder || !source.isFile || !existing.isFile
            Choice.Replace -> !replace
            Choice.Merge -> !merge
            else -> false
          }
        }
        val signature = if (replace && (automatic == null || automatic == Choice.Replace ||
            automatic == Choice.Newer || automatic == Choice.Larger)) Trash.signature(target) else null
        var position = 1
        var name: String
        do {
          name = FileOperations.numberedName(source.name, folder, position++)
          if (!FileOperations.isValidName(name)) name = "($position) " + source.name.trim().take(54).trimEnd().ifBlank { "_" }
          check(position < 100_000)
        } while (!vacant(name))
        val answer = if (automatic == null) {
          comparing.value = null
          val conflict = Conflict(source, existing, File(parent, name), replace, merge,
            pending.isNotEmpty() || merge, copying, comparable, matching, item.changed, ::vacant)
          current.value = conflict
          val decision = conflict.answer.await() ?: return null
          current.value = null
          if (replace && !folder && (version(source) != original || version(existing) != before)) {
            check(parentId == stamp(parent.path, true) && existing.isFile && source.isFile)
            pending.addFirst(Candidate(source, parent, item.root).apply { changed = true })
            continue
          }
          if (decision.repeat && decision.choice != Choice.Rename && decision.choice != Choice.Identical) choices[kind] = decision.choice
          decision
        } else Decision(automatic, name, false, repeatMatching)
        check(version(source) == original && stamp(parent.path, true) == parentId && version(existing) == before)
        when (answer.choice) {
          Choice.Identical -> {
            check(comparable && !matching)
            // the standalone command covers the rest of the copy
            pending.addFirst(item)
            pending.forEach { it.matching = true }
            repeatMatching = true
            continue
          }
          Choice.Both, Choice.Rename -> {
            val proposed = if (answer.choice == Choice.Both) name else answer.name
            check(vacant(proposed))
            target = Trash.original(File(parent, proposed).path)
          }
          Choice.Skip -> {
            skipped += source.path
            continue
          }
          Choice.Replace, Choice.Newer, Choice.Larger -> {
            check(replace)
            if (answer.choice != Choice.Replace) {
              check(source.isFile && existing.isFile)
              val wins = if (answer.choice == Choice.Newer) source.lastModified() > existing.lastModified()
                else source.length() > existing.length()
              if (!wins) {
                skipped += source.path
                continue
              }
            }
            replacement = checkNotNull(signature)
          }
          Choice.Merge -> {
            check(merge && target.available(root))
            if (answer.repeat) repeatMatching = answer.matching
            merged += source.path
            for (file in checkNotNull(source.listFiles())) {
              pending.addLast(Candidate(Trash.original(file.path), target, item.root, answer.matching))
            }
            continue
          }
        }
      }
      reserved[target.path.lowercase(Locale.ROOT)] = source
      val snapshot = if (folder && (delayed || !copying || replacement != null)) Trash.signature(source) else null
      steps += Step(source, target, item.root, original, parentId, replacement, snapshot = snapshot)
    }
    comparing.value = null
    val roots = steps.filter { it.source == sources[it.root] }.associateBy { it.source }
    val related = Companions.review(roots.mapValues { it.value.target }, clipboard.paths, clipboard.mode) ?: return null
    if (related.isNotEmpty()) {
      val grouped = related.groupBy { it.media }
      val expanded = mutableListOf<Step>()
      for (step in steps) {
        expanded += step
        for (row in grouped[step.source].orEmpty()) {
          check(row.problem == null && !row.target.exists() && step.ready())
          expanded += Step(row.source, row.target, step.root, row.original, step.parent, media = step)
        }
      }
      steps.clear()
      steps.addAll(expanded)
    }
    check(destination == stamp(directory.path, true))
    return PastePlan(steps, skipped, merged)
  }
}
