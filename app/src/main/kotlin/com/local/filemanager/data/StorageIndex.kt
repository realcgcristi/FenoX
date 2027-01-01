package com.local.filemanager.data

import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import android.util.LruCache
import com.local.filemanager.R
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class StorageItem internal constructor(
  val parent: String,
  val name: String,
  val category: AnalysisCategory?,
  stat: StructStat,
) {
  val folder get() = category == null
  internal val single = stat.st_nlink == 1L
  val path get() = "$parent/$name"
  val modified = stat.st_mtime * 1000L
  var bytes = if (folder) 0L else stat.st_size.coerceAtLeast(0L)
    internal set
  private val device = stat.st_dev
  private val inode = stat.st_ino
  private val changed = stat.st_ctime
  internal val identity get() = if (single) "$device:$inode" else null

  internal fun matches(): Boolean = runCatching {
    val now = Os.lstat(path)
    !folder && OsConstants.S_ISREG(now.st_mode) && now.st_nlink == 1L &&
      now.st_dev == device && now.st_ino == inode && now.st_size == bytes &&
      now.st_mtime * 1000L == modified && now.st_ctime == changed &&
      !FileOperations.staging(path) && File(path).canonicalPath == path
  }.getOrDefault(false)

  internal fun entry() = FileEntry(name, path, folder, bytes, modified)
}

// keep a single parent string per directory and materialize only nearby rows
internal class StorageRows(val items: List<StorageItem>) : AbstractList<FileEntry>() {
  private val pages = object : LruCache<Int, List<FileEntry>>(5) {
    override fun create(key: Int): List<FileEntry> =
      items.subList(key, minOf(key + 64, items.size)).map { it.entry() }
  }
  override val size get() = items.size
  override fun get(index: Int): FileEntry = pages.get(index - index % 64)!![index % 64]
}

internal suspend fun scan(
  root: File, hidden: Boolean, category: (String) -> AnalysisCategory, progress: (Int) -> Unit,
) = scan(root, hidden, category, progress, null)

internal suspend fun scan(
  root: File,
  hidden: Boolean,
  category: (String) -> AnalysisCategory,
  progress: (Int) -> Unit,
  visitor: ((StorageItem) -> Unit)?,
  omitted: Set<String> = emptySet(),
): Triple<List<StorageItem>, Boolean, Map<String, Int>> {
  val job = currentCoroutineContext()
  val volume = Os.lstat(root.path).st_dev
  val files = ArrayList<StorageItem>()
  var count = 0
  val pending = ArrayDeque<File>()
  val folders = HashMap<String, StorageItem>()
  var next = SystemClock.elapsedRealtime() + 400L
  var skipped = false
  val skips = linkedMapOf<String, Int>()
  fun note(path: String, reason: Int) {
    if (skips.size < 100) skips[path] = reason
  }
  pending.addLast(root)
  while (pending.isNotEmpty()) {
    job.ensureActive()
    val dir = pending.removeLast()
    val names = runCatching { dir.list() }.getOrNull()
    if (names == null) {
      if (dir == root) throw SecurityException()
      skipped = true
      note(dir.path, R.string.skip_unreadable)
      continue
    }
    for (name in names) {
      job.ensureActive()
      if (!hidden && name.startsWith('.')) continue
      if (dir.parent == root.path && dir.name == "Android" && (name == "data" || name == "obb")) {
        note(File(dir, name).path, R.string.skip_android)
        continue
      }
      val child = File(dir, name)
      if (child.path in omitted || FileOperations.staging(child.path) || (dir == root && Trash.reserved(child.path))) continue
      val stat = runCatching { Os.lstat(child.path) }.getOrNull()
      if (stat == null || stat.st_dev != volume) {
        skipped = true
        note(child.path, if (stat == null) R.string.skip_unreadable else R.string.skip_volume)
        continue
      }
      val folder = OsConstants.S_ISDIR(stat.st_mode)
      if (!folder && !OsConstants.S_ISREG(stat.st_mode)) continue
      val item = StorageItem(dir.path, name, if (folder) null else category(name), stat)
      count++
      if (visitor == null) files.add(item) else visitor(item)
      if (folder) {
        if (visitor == null) folders[child.path] = item
        pending.addLast(child)
      }
      if (count % 128 == 0 && SystemClock.elapsedRealtime() >= next) {
        progress(count)
        next = SystemClock.elapsedRealtime() + 400L
      }
    }
  }
  for (item in files.asReversed()) {
    job.ensureActive()
    folders[item.parent]?.let { it.bytes += item.bytes }
  }
  return Triple(files, skipped, skips)
}
