package com.local.filemanager.data

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale

enum class AnalysisCategory { Images, Videos, Audio, Documents, Archives, Others, Apps, Apks }

data class AnalysisCategoryStat(
  val category: AnalysisCategory,
  val sizeBytes: Long,
  val count: Int,
)

data class LargeFile(
  val name: String,
  val relativePath: String,
  val sizeBytes: Long,
  val path: String,
)

data class CacheEntry(
  val appName: String,
  val packageName: String?,
  val dirs: List<String>,
  val sizeBytes: Long,
  val isOwn: Boolean,
)

data class AnalysisStats(
  val storage: StorageInfo = StorageInfo(0L, 0L, 0L),
  val categories: List<AnalysisCategoryStat> = emptyList(),
  val extraCategories: List<AnalysisCategoryStat> = emptyList(),
  val largeFiles: List<LargeFile> = emptyList(),
  val cacheEntries: List<CacheEntry> = emptyList(),
) {
  val largeFilesTotal: Long get() = largeFiles.sumOf { it.sizeBytes }
  val cacheTotal: Long get() = cacheEntries.sumOf { it.sizeBytes }
}

/** Walks the shared storage to compute category sizes, large files, and accessible app caches. */
class StorageAnalyzer(private val context: Context) {

  fun analyze(root: File, storage: StorageInfo): AnalysisStats {
    val rootPath = root.absolutePath.trimEnd('/')
    val rootCanonical = try {
      root.canonicalPath.trimEnd('/')
    } catch (_: Exception) {
      rootPath
    }
    val sizes = LongArray(AnalysisCategory.entries.size)
    val counts = IntArray(AnalysisCategory.entries.size)
    val large = ArrayList<LargeFile>()

    val stack = ArrayDeque<File>()
    if (root.exists() && root.canRead()) stack.addLast(root)
    while (stack.isNotEmpty()) {
      val dir = stack.removeLast()
      val children = try {
        dir.listFiles()
      } catch (_: Exception) {
        null
      } ?: continue
      for (child in children) {
        if (FileOperations.staging(child.path) || (dir == root && Trash.reserved(child.path))) continue
        try {
          if (child.isDirectory) {
            // Skip Android/data and Android/obb (app-private, unreadable on Android 11+).
            if (child.name == "data" || child.name == "obb") {
              val parent = child.parentFile
              if (parent?.name == "Android" && parent.parentFile?.absolutePath?.trimEnd('/') == rootPath) continue
            }
            // Guard against symlink loops.
            val canonical = try {
              child.canonicalPath
            } catch (_: Exception) {
              null
            }
            if (canonical == null || !canonical.startsWith(rootCanonical)) continue
            stack.addLast(child)
          } else {
            val len = child.length().coerceAtLeast(0L)
            val category = categoryFor(child.name)
            val index = category.ordinal
            sizes[index] += len
            counts[index] += 1
            if (len >= LARGE_FILE_THRESHOLD) {
              val relative = "/" + child.absolutePath.removePrefix(rootPath).trimStart('/')
              large += LargeFile(child.name, relative, len, child.absolutePath)
            }
          }
        } catch (_: Exception) {
          // Ignore files that vanish or cannot be stat'ed during the walk.
        }
      }
    }

    val categories = listOf(
      AnalysisCategory.Images,
      AnalysisCategory.Videos,
      AnalysisCategory.Audio,
      AnalysisCategory.Documents,
      AnalysisCategory.Archives,
      AnalysisCategory.Others,
    ).map { cat ->
      AnalysisCategoryStat(cat, sizes[cat.ordinal], counts[cat.ordinal])
    }
    val apps = appStats()
    val extraCategories = listOf(
      AnalysisCategoryStat(AnalysisCategory.Apps, apps.sizeBytes, apps.count),
      AnalysisCategoryStat(AnalysisCategory.Apks, sizes[AnalysisCategory.Apks.ordinal], counts[AnalysisCategory.Apks.ordinal]),
    )
    large.sortByDescending { it.sizeBytes }

    return AnalysisStats(
      storage = storage,
      categories = categories,
      extraCategories = extraCategories,
      largeFiles = large,
      cacheEntries = scanCacheEntries(),
    )
  }

  fun clearCache(entries: List<CacheEntry>): Long {
    var freed = 0L
    for (entry in entries) {
      for (dirPath in entry.dirs) {
        freed += deleteChildren(File(dirPath))
      }
    }
    return freed
  }

  private fun categoryFor(name: String): AnalysisCategory {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
      "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg", "dng", "raw" ->
        AnalysisCategory.Images
      "mp4", "mkv", "avi", "mov", "webm", "3gp", "3g2", "m4v", "flv", "wmv", "mpg", "mpeg", "ts", "m2ts", "mts" ->
        AnalysisCategory.Videos
      "mp3", "wav", "flac", "aac", "ogg", "oga", "opus", "m4a", "wma", "amr", "mid", "midi", "awb" ->
        AnalysisCategory.Audio
      "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "ods", "odp", "csv", "md", "epub", "html", "htm", "xml", "json", "log" ->
        AnalysisCategory.Documents
      "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "jar", "lz", "zst" ->
        AnalysisCategory.Archives
      "apk", "xapk", "apks" -> AnalysisCategory.Apks
      else -> AnalysisCategory.Others
    }
  }

  private fun appStats(): CategoryStats {
    return try {
      val pm = context.packageManager
      val apps = pm.getInstalledApplications(0).filter {
        (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0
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
        try {
          if (child.isDirectory) {
            // Do not follow symlinks inside cache dirs.
            if (android.system.Os.readlink(child.absolutePath) != null) continue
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
    const val LARGE_FILE_THRESHOLD = 10L * 1024L * 1024L
  }
}

/** Fresh StatFs snapshot; mirrors FileRepository.storageInfo without needing an instance. */
fun readStorageInfo(root: File): StorageInfo {
  return try {
    val stat = StatFs(root.absolutePath)
    val total = stat.totalBytes
    val free = stat.availableBytes
    StorageInfo(usedBytes = (total - free).coerceAtLeast(0L), totalBytes = total, freeBytes = free)
  } catch (_: Exception) {
    StorageInfo(0L, 0L, 0L)
  }
}
