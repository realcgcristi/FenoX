package com.local.filemanager.data

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.local.filemanager.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileNotFoundException
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

data class StorageInfo(val usedBytes: Long, val totalBytes: Long, val freeBytes: Long) {
  val usedPercent: Int
    get() = if (totalBytes <= 0L) 0 else ((usedBytes * 100) / totalBytes).toInt()
}

data class CategoryStats(val sizeBytes: Long = 0L, val count: Int = 0)

data class HomeStats(
  val storage: StorageInfo = StorageInfo(0L, 0L, 0L),
  val images: CategoryStats = CategoryStats(),
  val audio: CategoryStats = CategoryStats(),
  val video: CategoryStats = CategoryStats(),
  val documents: CategoryStats = CategoryStats(),
  val downloads: CategoryStats = CategoryStats(),
  val apps: CategoryStats = CategoryStats(),
  val newFiles: CategoryStats = CategoryStats(),
  val apks: CategoryStats = CategoryStats(),
  val archives: CategoryStats = CategoryStats(),
)

data class FileEntry(
  val name: String,
  val path: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val lastModified: Long,
  val itemCount: Int? = null,
  val received: Long? = null,
  val source: String? = null,
  val inode: Long = 0,
  val changed: Long = 0,
)

internal fun StructStat.entry(name: String, path: String): FileEntry {
  val folder = OsConstants.S_ISDIR(st_mode)
  val modified = st_mtime * 1000L + if (Build.VERSION.SDK_INT >= 27) st_mtim.tv_nsec / 1_000_000L else 0L
  val changed = st_ctime * 1_000_000_000L + if (Build.VERSION.SDK_INT >= 27) st_ctim.tv_nsec else 0L
  return FileEntry(name, path, folder, if (folder) 0 else st_size, modified, inode = st_ino, changed = changed)
}

internal fun File.localEntry() = try { Os.lstat(path).entry(name, path) } catch (_: ErrnoException) { null }

data class SearchResult(
  val entries: List<FileEntry>,
  val truncated: Boolean = false,
  val skipped: Boolean = false,
  val skips: Map<String, Int> = emptyMap(),
)

private class Formats(val locale: Locale) {
  val number = NumberFormat.getNumberInstance(locale).apply {
    isGroupingUsed = false
    maximumFractionDigits = 1
    roundingMode = java.math.RoundingMode.HALF_UP
  }
  val date = DateFormat.getDateInstance(DateFormat.SHORT, locale)
}

private val local = ThreadLocal<Formats>()

private fun formats(): Formats {
  val locale = Locale.getDefault()
  return local.get()?.takeIf { it.locale == locale } ?: Formats(locale).also(local::set)
}

private val units = listOf("B", "KB", "MB", "GB", "TB")

fun formatSize(bytes: Long): String {
  var value = bytes.coerceAtLeast(0L).toDouble()
  var unit = 0
  while (value >= 1024.0 && unit < units.lastIndex) {
    value /= 1024.0
    unit++
  }
  return "${formats().number.format(value)} ${units[unit]}"
}

fun formatDate(millis: Long): String {
  val date = formats().date
  val zone = java.util.TimeZone.getDefault()
  if (date.timeZone != zone) date.timeZone = zone
  return date.format(Date(millis))
}

class FileRepository(internal val context: Context) {

  private val preferences by lazy { SettingsStore.get(context) }
  val root: File
    get() = Environment.getExternalStorageDirectory()

  fun hasStorageAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
    }

  fun storageInfo(): StorageInfo {
    return try {
      val stat = StatFs(root.absolutePath)
      val total = stat.totalBytes
      val free = stat.availableBytes
      StorageInfo(usedBytes = (total - free).coerceAtLeast(0L), totalBytes = total, freeBytes = free)
    } catch (_: Exception) {
      StorageInfo(0L, 0L, 0L)
    }
  }

  fun loadHomeStats(): HomeStats {
    val storage = storageInfo()
    return fileStats().copy(
      storage = storage,
      images = mediaStats(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
      audio = mediaStats(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI),
      video = mediaStats(MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
      downloads = dirStats(File(root, Environment.DIRECTORY_DOWNLOADS)),
      apps = appStats(),
    )
  }

  suspend fun listDirectory(
    dirPath: String, hidden: Boolean = false, order: Comparator<String>? = null,
    first: (suspend (List<FileEntry>) -> Unit)? = null,
  ): List<FileEntry> {
    val job = currentCoroutineContext()
    val dir = File(dirPath)
    if (FileOperations.staging(dirPath) || !dir.isDirectory) throw FileNotFoundException()
    val children = dir.list() ?: throw SecurityException()
    val early = children.size >= 1000 && order != null && first != null
    if (early) {
      val firstNames = java.util.PriorityQueue(96, checkNotNull(order).reversed())
      for (name in children) {
        job.ensureActive()
        if (!hidden && name.startsWith('.')) continue
        if (firstNames.size < 96) firstNames.offer(name)
        else if (order.compare(name, firstNames.peek()) < 0) {
          firstNames.poll()
          firstNames.offer(name)
        }
      }
      val batch = firstNames.toHashSet()
      var offset = 0
      for (i in children.indices) if (children[i] in batch) {
        val name = children[i]
        children[i] = children[offset]
        children[offset++] = name
      }
    }
    val entries = ArrayList<FileEntry>(children.size)
    for (name in children) {
      job.ensureActive()
      if (!hidden && name.startsWith('.')) continue
      val path = File(dir, name).absolutePath
      if (preferences.omitted(path) || FileOperations.staging(path) || dir == root && Trash.reserved(path)) continue
      val stat = try { Os.lstat(path) } catch (e: ErrnoException) {
        if (e.errno == OsConstants.ENOENT) continue
        throw e
      }
      entries.add(stat.entry(name, path))
      if (early && entries.size == 96) first?.invoke(entries.toList())
    }
    return entries
  }

  suspend fun search(
    dirPath: String,
    query: String,
    hidden: Boolean,
    matches: (FileEntry) -> Boolean,
    progress: suspend (List<FileEntry>) -> Unit,
  ): SearchResult {
    val needle = query.trim()
    val job = currentCoroutineContext()
    val folder = File(dirPath)
    require(!FileOperations.staging(dirPath) && folder.canonicalFile.startsWith(root.canonicalFile))
    val pending = ArrayDeque<File>()
    val seen = HashSet<Pair<Long, Long>>()
    val found = ArrayList<FileEntry>()
    val first = Os.lstat(folder.path)
    require(OsConstants.S_ISDIR(first.st_mode))
    seen.add(first.st_dev to first.st_ino)
    pending.addLast(folder)
    val skips = linkedMapOf<String, Int>()
    fun skip(path: String, reason: Int) {
      if (skips.size < 100) skips[path] = reason
    }
    if (needle.isNotBlank()) {
      val recent = FindIndex.early(context, folder, needle).filter(matches)
      if (recent.isNotEmpty()) progress(recent)
    }
    var reported = 0
    var next = android.os.SystemClock.elapsedRealtime() + 400
    while (pending.isNotEmpty()) {
      job.ensureActive()
      val dir = pending.removeFirst()
      val names = try {
        dir.list()
      } catch (_: SecurityException) {
        null
      }
      if (names == null) {
        if (dir == folder) throw SecurityException()
        skip(dir.path, R.string.skip_unreadable)
        continue
      }
      for (name in names) {
        job.ensureActive()
        if (found.size > reported && reported < 2048 && android.os.SystemClock.elapsedRealtime() >= next) {
          val batch = found.take(2048)
          progress(batch)
          reported = batch.size
          next = android.os.SystemClock.elapsedRealtime() + 400
        }
        if (!hidden && name.startsWith('.')) continue
        val child = File(dir, name)
        if (dir.parent == root.path && dir.name == "Android" && (name == "data" || name == "obb")) {
          skip(child.path, R.string.skip_android)
          continue
        }
        if (preferences.omitted(child.path) || FileOperations.staging(child.path) || (dir == root && Trash.reserved(child.path))) continue
        val stat = try {
          Os.lstat(child.path)
        } catch (_: ErrnoException) {
          skip(child.path, R.string.skip_unreadable)
          continue
        }
        if (stat.st_dev != first.st_dev) {
          skip(child.path, R.string.skip_volume)
          continue
        }
        val directory = OsConstants.S_ISDIR(stat.st_mode)
        if (directory) {
          if (!seen.add(stat.st_dev to stat.st_ino)) continue
          pending.addLast(child)
        } else if (!OsConstants.S_ISREG(stat.st_mode)) continue
        if (!name.contains(needle, ignoreCase = true)) continue
        val entry = stat.entry(name, child.path)
        if (!matches(entry)) continue
        found.add(entry)
      }
    }
    return SearchResult(found, skipped = skips.isNotEmpty(), skips = skips)
  }

  /** (name, absolutePath) for each folder between the storage root and [path], inclusive. */
  fun relativeSegments(path: String): List<Pair<String, String>> {
    val rootPath = root.absolutePath
    if (path == rootPath) return emptyList()
    val relative = path.removePrefix(rootPath).trim('/')
    if (relative.isEmpty()) return emptyList()
    val segments = ArrayList<Pair<String, String>>()
    var current = rootPath
    for (part in relative.split('/')) {
      current = "$current/$part"
      segments += part to current
    }
    return segments
  }

  private fun mediaStats(uri: Uri): CategoryStats {
    var size = 0L
    var count = 0
    try {
      val projection = arrayOf(MediaStore.MediaColumns.SIZE)
      context.contentResolver.query(uri, projection, playable(uri), null, null)?.use { cursor ->
        val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        while (cursor.moveToNext()) {
          if (!cursor.isNull(sizeIndex)) {
            size += cursor.getLong(sizeIndex)
            count++
          }
        }
      }
    } catch (_: Exception) {
      // Missing permission or provider issue: leave stats at zero.
    }
    return CategoryStats(size, count)
  }

  private fun fileStats(): HomeStats {
    val since = System.currentTimeMillis() - 7L * 86_400_000L
    var documents = 0L
    var documentCount = 0
    var apks = 0L
    var apkCount = 0
    var archives = 0L
    var archiveCount = 0
    var recent = 0L
    var recentCount = 0
    fun add(category: AnalysisCategory, modified: Long, bytes: Long) {
      when (category) {
        AnalysisCategory.Documents -> {
          documents += bytes
          documentCount++
        }
        AnalysisCategory.Apks -> {
          apks += bytes
          apkCount++
        }
        AnalysisCategory.Archives -> {
          archives += bytes
          archiveCount++
        }
        else -> Unit
      }
      if (modified >= since) {
        recent += bytes
        recentCount++
      }
    }

    val show = hidden
    val analysis = cached(version, show)
    if (analysis != null) {
      for (item in analysis.files) add(item.category ?: continue, item.modified, item.bytes)
    } else {
      // use the media index to avoid walking every folder on startup
      val directory = root.path
      val data = "$directory/Android/data/"
      val obb = "$directory/Android/obb/"
      val collection = MediaStore.Files.getContentUri("external")
      val projection = arrayOf(FileColumns.DATA, FileColumns.SIZE, FileColumns.DATE_MODIFIED)
      val media = "${FileColumns.MEDIA_TYPE_IMAGE},${FileColumns.MEDIA_TYPE_AUDIO},${FileColumns.MEDIA_TYPE_VIDEO}"
      val selection = "${FileColumns.SIZE} IS NOT NULL AND ${FileColumns.DATA} LIKE ? AND " +
        "(${FileColumns.DATE_MODIFIED} >= ? OR ${FileColumns.MEDIA_TYPE} NOT IN ($media))"
      val args = arrayOf("$directory/%", (since / 1000L).toString())
      try {
        context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
          while (cursor.moveToNext()) {
            val path = cursor.getString(0) ?: continue
            if (!show && "/." in path) continue
            if (preferences.omitted(path) || path.startsWith(data) || path.startsWith(obb) || Trash.reserved(path) || FileOperations.staging(path)) continue
            add(analyzer.categoryFor(path.substringAfterLast('/')), cursor.getLong(2) * 1000L, cursor.getLong(1))
          }
        }
      } catch (_: Exception) {
        return HomeStats(documents = dirStats(File(root, Environment.DIRECTORY_DOCUMENTS)))
      }
    }
    return HomeStats(
      documents = CategoryStats(documents, documentCount),
      newFiles = CategoryStats(recent, recentCount),
      apks = CategoryStats(apks, apkCount),
      archives = CategoryStats(archives, archiveCount),
    )
  }

  private fun dirStats(dir: File): CategoryStats {
    if (!dir.exists() || !dir.canRead()) return CategoryStats()
    var size = 0L
    var count = 0
    val stack = ArrayDeque<File>()
    stack.addLast(dir)
    while (stack.isNotEmpty()) {
      val current = stack.removeLast()
      val children = current.listFiles() ?: continue
      for (child in children) {
        if (child.name.startsWith(".")) continue
        if (child.isDirectory) {
          stack.addLast(child)
        } else {
          size += child.length()
          count++
        }
      }
    }
    return CategoryStats(size, count)
  }

  private fun appStats(): CategoryStats {
    return try {
      val pm = context.packageManager
      val apps = pm.getInstalledApplications(0).filter {
        (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0
      }
      CategoryStats(apps.sumOf { it.packageBytes() }, apps.size)
    } catch (_: Exception) {
      CategoryStats()
    }
  }

  // ---- Media categories (Images / Audio / Videos) ----

  private val mediaRepository = MediaRepository(context)
  private val analyzer = StorageAnalyzer(context)

  private class Snapshot(val version: Long, val hidden: Boolean, val omitted: Set<String>, stats: AnalysisStats) {
    val scanned = SystemClock.elapsedRealtime()
    val result = WeakReference(stats)
  }

  private companion object {
    val revision = AtomicLong()
    @Volatile var snapshot: Snapshot? = null
  }

  internal val hidden get() = SettingsStore.get(context).hidden.value
  internal val version get() = revision.get()

  suspend fun loadMediaBuckets(kind: MediaKind): List<MediaBucket> = mediaRepository.loadBuckets(kind)

  // ---- Storage analysis ----

  private fun cached(start: Long, show: Boolean): AnalysisStats? {
    val last = snapshot ?: return null
    if (last.version != start || last.hidden != show || last.omitted != preferences.omissions.value || SystemClock.elapsedRealtime() - last.scanned >= 15_000L) return null
    return last.result.get()
  }

  internal suspend fun arrivals(dir: String, files: List<FileEntry>): List<FileEntry> {
    val job = currentCoroutineContext()
    val owners = mutableMapOf<String, String>()
    val dates = mutableMapOf<String, Pair<Long, String?>>()
    val projection = mutableListOf(FileColumns.DATA, FileColumns.DATE_ADDED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) projection.add(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
    val uri = MediaStore.Files.getContentUri("external")
    try {
      context.contentResolver.query(
        uri, projection.toTypedArray(), "${FileColumns.DATA} LIKE ? AND ${FileColumns.DATA} NOT LIKE ?",
        arrayOf("$dir/%", "$dir/%/%"), null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          job.ensureActive()
          val path = cursor.getString(0) ?: continue
          val added = cursor.getLong(1)
          if (added <= 0L) continue
          val owner = if (cursor.columnCount > 2) cursor.getString(2)?.takeIf { it.isNotBlank() } else null
          val label = owner?.let { name ->
            owners.getOrPut(name) {
              val pm = context.packageManager
              runCatching { pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString() }.getOrDefault(name)
            }
          }
          dates[path] = added * 1000L to label
        }
      }
    } catch (_: RuntimeException) {
      job.ensureActive()
    }
    return files.map { entry ->
      val found = dates[entry.path]
      if (found == null || entry.isDirectory) entry else entry.copy(received = found.first, source = found.second)
    }.sortedWith(compareBy<FileEntry> { it.isDirectory }
      .thenByDescending { it.received }.thenByDescending { it.lastModified }.thenBy { it.name })
  }

  internal suspend fun indexed(text: String): AnalysisStats? {
    val job = currentCoroutineContext()
    val base = root.path + "/"
    val show = hidden
    val found = ArrayList<StorageItem>()
    for (entry in FindIndex.early(context, root, text)) {
      val stat = runCatching { Os.lstat(entry.path) }.getOrNull() ?: continue
      val parent = File(entry.path).parent ?: continue
      found += StorageItem(parent, entry.name, if (entry.isDirectory) null else analyzer.categoryFor(entry.name), stat)
    }
    if (found.isNotEmpty()) return AnalysisStats(storageInfo(), files = found)
    val uri = MediaStore.Files.getContentUri("external")
    val needle = text.replace('%', '_')
    try {
      context.contentResolver.query(
        uri, arrayOf(FileColumns.DATA), "${FileColumns.DISPLAY_NAME} LIKE ?", arrayOf("%$needle%"),
        "${FileColumns.DATE_MODIFIED} DESC",
      )?.use { cursor ->
        while (found.size < 256 && cursor.moveToNext()) {
          job.ensureActive()
          val path = cursor.getString(0) ?: continue
          if (preferences.omitted(path) || !path.startsWith(base) || !show && path.contains("/.") || Trash.reserved(path) ||
            FileOperations.staging(path) || path.startsWith(base + "Android/data/") ||
            path.startsWith(base + "Android/obb/")) continue
          val file = File(path)
          if (!file.name.contains(text, ignoreCase = true)) continue
          val stat = runCatching { Os.lstat(path) }.getOrNull() ?: continue
          if (!OsConstants.S_ISREG(stat.st_mode) || runCatching { file.canonicalPath }.getOrNull() != path) continue
          found += StorageItem(file.parent ?: continue, file.name, analyzer.categoryFor(file.name), stat)
        }
      }
    } catch (_: RuntimeException) {
      job.ensureActive()
      return null
    }
    return if (found.isEmpty()) null else AnalysisStats(storageInfo(), files = found)
  }

  suspend fun loadAnalysis(force: Boolean = false, filesOnly: Boolean = false, progress: (Int) -> Unit = {}): AnalysisStats {
    val start = version
    val show = hidden
    if (!force) cached(start, show)?.let { return it }
    if (filesOnly) {
      val (files, skipped, skips) = scan(root, show, analyzer::categoryFor, progress, null, preferences.omissions.value)
      return AnalysisStats(storageInfo(), files = files, skipped = skipped, skips = skips)
    }
    val omitted = preferences.omissions.value
    val stats = analyzer.analyze(root, show, storageInfo(), progress)
    snapshot = Snapshot(start, show, omitted, stats)
    return stats
  }

  fun clearCache(entries: List<CacheEntry>): Long {
    val freed = analyzer.clearCache(entries)
    revision.incrementAndGet()
    return freed
  }

  /**
   * Tells MediaStore about files created or renamed in the browser so the
   * media categories pick them up, and drops the cached storage analysis.
   */
  fun notifyFilesChanged(paths: List<String>) = notifyFilesChanged(paths, null)

  internal fun notifyFilesChanged(paths: List<String>, scanned: (() -> Unit)?) {
    revision.incrementAndGet()
    if (paths.isEmpty()) return
    val listener = scanned?.let { complete ->
      val remaining = AtomicInteger(paths.size)
      MediaScannerConnection.OnScanCompletedListener { _, _ ->
        if (remaining.decrementAndGet() == 0) complete()
      }
    }
    runCatching {
      MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null, listener)
    }
  }
}
