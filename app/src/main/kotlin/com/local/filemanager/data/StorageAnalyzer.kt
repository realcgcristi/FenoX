package com.local.filemanager.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import java.io.File
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class AnalysisCategory { Images, Videos, Audio, Documents, Archives, Others, Apps, Apks }

data class AnalysisCategoryStat(
  val category: AnalysisCategory,
  val sizeBytes: Long,
  val count: Int,
)

data class InstalledApp(val name: String, val packageName: String, val bytes: Long)

internal fun ApplicationInfo.packageBytes(): Long =
  (listOfNotNull(sourceDir) + splitSourceDirs.orEmpty()).sumOf { File(it).length() }

data class CacheEntry(
  val appName: String,
  val packageName: String?,
  val dirs: List<String>,
  val sizeBytes: Long,
  val isOwn: Boolean,
)

class AnalysisStats(
  val storage: StorageInfo,
  val categories: List<AnalysisCategoryStat> = emptyList(),
  val files: List<StorageItem> = emptyList(),
  val large: CategoryStats = CategoryStats(),
  val applications: List<InstalledApp> = emptyList(),
  val cacheEntries: List<CacheEntry> = emptyList(),
  val skipped: Boolean = false,
  val skips: Map<String, Int> = emptyMap(),
) {
  val cacheTotal: Long get() = cacheEntries.sumOf { it.sizeBytes }
}

class StorageAnalyzer(private val context: Context) {
  suspend fun analyze(root: File, hidden: Boolean, storage: StorageInfo, progress: (Int) -> Unit): AnalysisStats {
    val (files, skipped, skips) = scan(root, hidden, ::categoryFor, progress, null, SettingsStore.get(context).omissions.value)
    val job = currentCoroutineContext()
    val sizes = LongArray(AnalysisCategory.entries.size)
    val counts = IntArray(AnalysisCategory.entries.size)
    var largeCount = 0
    var largeBytes = 0L
    for (file in files) {
      job.ensureActive()
      val index = file.category?.ordinal ?: continue
      sizes[index] += file.bytes
      counts[index]++
      if (file.bytes >= LARGE_FILE_THRESHOLD) {
        largeCount++
        largeBytes += file.bytes
      }
    }
    val apps = applications()
    counts[AnalysisCategory.Apps.ordinal] = apps.size
    sizes[AnalysisCategory.Apps.ordinal] = apps.sumOf { it.bytes }
    return AnalysisStats(
      storage = storage,
      categories = AnalysisCategory.entries.map {
        AnalysisCategoryStat(it, sizes[it.ordinal], counts[it.ordinal])
      }.sortedByDescending { it.sizeBytes },
      files = files,
      large = CategoryStats(largeBytes, largeCount),
      applications = apps,
      cacheEntries = scanCacheEntries(),
      skipped = skipped,
      skips = skips,
    )
  }

  fun clearCache(entries: List<CacheEntry>): Long {
    var freed = 0L
    for (entry in entries) {
      if (!entry.isOwn) continue
      for (dirPath in entry.dirs) {
        freed += deleteChildren(File(dirPath))
      }
    }
    return freed
  }

  internal fun categoryFor(name: String): AnalysisCategory {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
      "jpg", "jpeg", "avif", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg", in rawExtensions ->
        AnalysisCategory.Images
      "mp4", "mkv", "avi", "mov", "webm", "3gp", "3g2", "m4v", "flv", "wmv", "mpg", "mpeg", "ts", "m2ts", "mts" ->
        AnalysisCategory.Videos
      "mp3", "wav", "flac", "aac", "ogg", "oga", "opus", "m4a", "wma", "amr", "mid", "midi", "awb" ->
        AnalysisCategory.Audio
      "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "ods", "odp", "csv", "md", "epub", "html", "htm", "xml", "json", "log", "text", "markdown", "rst", "env", "cfg" ->
        AnalysisCategory.Documents
      "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "jar", "lz", "zst" ->
        AnalysisCategory.Archives
      "apk", "xapk", "apks" -> AnalysisCategory.Apks
      else -> AnalysisCategory.Others
    }
  }

  private suspend fun applications(): List<InstalledApp> {
    val pm = context.packageManager
    val job = currentCoroutineContext()
    val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
    return apps.mapNotNull { app ->
      job.ensureActive()
      if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
      runCatching {
        InstalledApp(app.loadLabel(pm).toString(), app.packageName, app.packageBytes())
      }.getOrNull()
    }.sortedByDescending { it.bytes }
  }

  private fun scanCacheEntries(): List<CacheEntry> {
    val result = ArrayList<CacheEntry>()
    val pm = context.packageManager
    val ownDirs = listOfNotNull(context.cacheDir, context.externalCacheDir, context.codeCacheDir)
      .filter { it.exists() }
      .map { it.absolutePath }
    val ownLabel = try {
      context.applicationInfo.loadLabel(pm).toString()
    } catch (_: Exception) {
      "Fenox"
    }
    result += CacheEntry(
      appName = ownLabel,
      packageName = context.packageName,
      dirs = ownDirs,
      sizeBytes = ownDirs.sumOf { dirSize(File(it)) },
      isOwn = true,
    )

    // Best effort: other apps' external caches are usually unreadable on Android 11+.
    try {
      val dataDir = File(Environment.getExternalStorageDirectory(), "Android/data")
      val packages = dataDir.listFiles() ?: emptyArray()
      for (pkgDir in packages) {
        if (pkgDir.name == context.packageName) continue
        val cacheDir = File(pkgDir, "cache")
        val size = dirSize(cacheDir)
        if (size > 0L) {
          val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkgDir.name, 0)).toString()
          } catch (_: Exception) {
            pkgDir.name
          }
          result += CacheEntry(
            appName = label,
            packageName = pkgDir.name,
            dirs = listOf(cacheDir.absolutePath),
            sizeBytes = size,
            isOwn = false,
          )
        }
      }
    } catch (_: Exception) {
      // Ignore: not readable on this device/OS version.
    }
    result.sortByDescending { it.sizeBytes }
    return result
  }

  private fun working(file: File): Boolean = file.parentFile == context.cacheDir &&
    (file.name in retained || file.name.startsWith("edit-"))

  private fun dirSize(dir: File): Long {
    if (!dir.exists()) return 0L
    var total = 0L
    val stack = ArrayDeque<File>()
    stack.addLast(dir)
    while (stack.isNotEmpty()) {
      val current = stack.removeLast()
      val children = try {
        current.listFiles()
      } catch (_: Exception) {
        null
      } ?: continue
      for (child in children) {
        if (working(child)) continue
        try {
          if (child.isDirectory) {
            // Do not follow symlinks inside cache dirs.
            if (child.canonicalFile != child) continue
            stack.addLast(child)
          } else {
            total += child.length().coerceAtLeast(0L)
          }
        } catch (_: Exception) {
          try {
            if (!child.isDirectory) total += child.length().coerceAtLeast(0L)
          } catch (_: Exception) {
          }
        }
      }
    }
    return total
  }

  private fun deleteChildren(dir: File): Long {
    if (!dir.exists() || !dir.isDirectory) return 0L
    var freed = 0L
    val children = try {
      dir.listFiles()
    } catch (_: Exception) {
      null
    } ?: return 0L
    for (child in children) {
      if (working(child)) continue
      try {
        if (child.isDirectory) {
          freed += deleteRecursively(child)
        } else {
          val len = child.length().coerceAtLeast(0L)
          if (child.delete()) freed += len
        }
      } catch (_: Exception) {
      }
    }
    return freed
  }

  private fun deleteRecursively(target: File): Long {
    var freed = 0L
    if (android.system.OsConstants.S_ISLNK(android.system.Os.lstat(target.path).st_mode)) return 0L
    if (target.isDirectory) {
      val children = try {
        target.listFiles()
      } catch (_: Exception) {
        null
      } ?: emptyArray()
      for (child in children) {
        freed += deleteRecursively(child)
      }
    } else {
      val len = target.length().coerceAtLeast(0L)
      if (target.delete()) freed += len
      return freed
    }
    target.delete()
    return freed
  }

  companion object {
    private val retained = setOf("receiving", "updates", "edit", "scans", "photo-shares", "attachments", "redacted")
    const val LARGE_FILE_THRESHOLD = 10L * 1024L * 1024L
  }
}
