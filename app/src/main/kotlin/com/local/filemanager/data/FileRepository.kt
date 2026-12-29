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
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
)

data class FileEntry(
  val name: String,
  val path: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val lastModified: Long,
  val itemCount: Int = 0,
)

/** Formats a byte count compactly: "0 B", "2.6 MB", "32 GB". */
fun formatSize(bytes: Long): String {
  if (bytes <= 0L) return "0 B"
  val units = arrayOf("B", "KB", "MB", "GB", "TB")
  var value = bytes.toDouble()
  var unit = 0
  while (value >= 1024.0 && unit < units.lastIndex) {
    value /= 1024.0
    unit++
  }
  if (unit == 0) return "${bytes} B"
  val text = if (abs(value - Math.round(value)) < 0.05) {
    Math.round(value).toString()
  } else {
    String.format(Locale.US, "%.1f", value)
  }
  return "$text ${units[unit]}"
}

/** Formats a timestamp as yyyy/M/d, e.g. 2024/8/2. */
fun formatDate(millis: Long): String =
  SimpleDateFormat("yyyy/M/d", Locale.getDefault()).format(Date(millis))

class FileRepository(private val context: Context) {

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
    val weekAgoSeconds = (System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000) / 1000
    return HomeStats(
      storage = storage,
      images = mediaStats(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
      audio = mediaStats(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI),
      video = mediaStats(MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
      documents = dirStats(File(root, Environment.DIRECTORY_DOCUMENTS)),
      downloads = dirStats(File(root, Environment.DIRECTORY_DOWNLOADS)),
      apps = appStats(),
      newFiles = newFilesStats(weekAgoSeconds),
    )
  }

  fun listDirectory(dirPath: String, hidden: Boolean = false): List<FileEntry> {
    val dir = File(dirPath)
    if (!dir.exists() || !dir.isDirectory) return emptyList()
    val children = dir.listFiles() ?: return emptyList()
    return children
      .asSequence()
      .filter { hidden || !it.name.startsWith(".") }
      .map { file ->
        val isDir = file.isDirectory
        FileEntry(
          name = file.name,
          path = file.absolutePath,
          isDirectory = isDir,
          sizeBytes = if (isDir) 0L else file.length(),
          lastModified = file.lastModified(),
          itemCount = if (isDir) countChildren(file, hidden) else 0,
        )
      }
      .toList()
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

  private fun countChildren(dir: File, hidden: Boolean): Int =
    dir.listFiles()?.count { hidden || !it.name.startsWith(".") } ?: 0

  private fun mediaStats(uri: Uri): CategoryStats {
    var size = 0L
    var count = 0
    try {
      val projection = arrayOf(MediaStore.MediaColumns.SIZE)
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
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

  private fun newFilesStats(sinceSeconds: Long): CategoryStats {
    var size = 0L
    var count = 0
    try {
      val collection = MediaStore.Files.getContentUri("external")
      val projection = arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
      val selection = "${MediaStore.MediaColumns.DATE_MODIFIED} >= ?"
      context.contentResolver
        .query(collection, projection, selection, arrayOf(sinceSeconds.toString()), null)
        ?.use { cursor ->
          val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
          while (cursor.moveToNext()) {
            if (!cursor.isNull(sizeIndex)) {
              size += cursor.getLong(sizeIndex)
              count++
            }
          }
        }
    } catch (_: Exception) {
      // Ignore and report zero.
    }
    return CategoryStats(size, count)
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
      var size = 0L
      for (app in apps) {
        val source = app.sourceDir ?: continue
        val apk = File(source)
        if (apk.exists()) size += apk.length()
      }
      CategoryStats(size, apps.size)
    } catch (_: Exception) {
      CategoryStats()
    }
  }

  // ---- Media categories (Images / Audio / Videos) ----

  private val mediaRepository = MediaRepository(context)
  private val analyzer = StorageAnalyzer(context)

  @Volatile private var cachedAnalysis: AnalysisStats? = null

  fun loadMediaBuckets(kind: MediaKind): List<MediaBucket> = mediaRepository.loadBuckets(kind)

  // ---- Storage analysis ----

  fun loadAnalysis(force: Boolean = false): AnalysisStats {
    cachedAnalysis?.let { if (!force) return it }
    val stats = analyzer.analyze(root, storageInfo())
    cachedAnalysis = stats
    return stats
  }

  fun clearCache(entries: List<CacheEntry>): Long {
    val freed = analyzer.clearCache(entries)
    cachedAnalysis = null
    return freed
  }

  /**
   * Tells MediaStore about files created or renamed in the browser so the
   * media categories pick them up, and drops the cached storage analysis.
   */
  fun notifyFilesChanged(paths: List<String>) {
    cachedAnalysis = null
    if (paths.isEmpty()) return
    runCatching {
      MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null, null)
    }
  }
}
