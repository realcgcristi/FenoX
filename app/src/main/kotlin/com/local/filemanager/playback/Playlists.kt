package com.local.filemanager.playback

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val limit = 4 * 1024 * 1024

internal fun playlist(name: String) = name.endsWith(".m3u", true) || name.endsWith(".m3u8", true)

private fun File.playable(root: File) = startsWith(root) && isFile && canRead() &&
  !FileOperations.staging(path) && !Trash.reserved(path) &&
  (fileKindFor(name) == FileKind.Audio || name.endsWith(".m4b", true))

internal suspend fun readPlaylist(path: String): List<AudioTrack> = withContext(Dispatchers.IO) {
  val source = File(path)
  val root = Environment.getExternalStorageDirectory().canonicalFile
  if (!playlist(source.name) || source.length() !in 1L..limit.toLong()) return@withContext emptyList()
  val tracks = mutableListOf<AudioTrack>()
  try {
    source.bufferedReader().useLines { lines ->
      var title: String? = null
      var remaining = limit
      for (line in lines) {
        ensureActive()
        remaining -= line.length + 1
        if (remaining < -1 || tracks.size >= 10000) break
        val value = line.removePrefix("\uFEFF").trim()
        if (value.startsWith("#EXT-X-", true)) return@withContext emptyList()
        if (value.startsWith("#EXTINF:", true)) title = value.substringAfter(',', "").trim().take(512)
        if (value.isEmpty() || value.startsWith('#')) continue
        val label = title
        title = null
        if (value.length > 4096 || value.contains("://") || value.any(Char::isISOControl)) continue
        val file = runCatching {
          val entry = File(value.replace('\\', '/'))
          (if (entry.isAbsolute) entry else File(source.parentFile, entry.path)).canonicalFile
        }.getOrNull() ?: continue
        if (!file.playable(root)) continue
        tracks.add(AudioTrack(Uri.fromFile(file).toString(), label?.takeIf(String::isNotBlank) ?: audioTitleFromFileName(file.name)))
      }
    }
  } catch (_: java.io.IOException) {
    return@withContext emptyList()
  } catch (_: SecurityException) {
    return@withContext emptyList()
  }
  tracks
}

internal suspend fun savePlaylist(context: Context, tracks: List<MediaItem>, folder: String, name: String): File =
  withContext(Dispatchers.IO) {
    val directory = File(folder).canonicalFile
    val root = Environment.getExternalStorageDirectory().canonicalFile
    require(directory.startsWith(root) && !Trash.reserved(directory.path) && !FileOperations.staging(directory.path))
    require(FileOperations.isValidName(name) && tracks.size in 1..10000)
    val result = StringBuilder("#EXTM3U\n")
    for (track in tracks) {
      ensureActive()
      require(track.local())
      val uri = Uri.parse(track.mediaId)
      val path = if (uri.scheme == "file") uri.path else {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
          ?.use { if (it.moveToFirst()) it.getString(0) else null }
      }
      val file = File(requireNotNull(path)).canonicalFile
      require(file.playable(root))
      val relative = file.relativeTo(directory).invariantSeparatorsPath
      require(relative.none(Char::isISOControl) && '\\' !in relative)
      val label = track.mediaMetadata.title?.toString()?.take(512)?.filterNot(Char::isISOControl)
      if (!label.isNullOrBlank()) result.appendLine("#EXTINF:-1,$label")
      result.appendLine("./$relative")
      require(result.length <= limit)
    }
    val data = result.toString().toByteArray()
    require(data.size <= limit)
    val file = FileOperations.uniqueDestination(directory, name, false)
    check(file.createNewFile())
    try {
      file.writeBytes(data)
      file
    } catch (e: Exception) {
      file.delete()
      throw e
    }
  }
