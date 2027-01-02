package com.local.filemanager.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.util.Locale

enum class MediaKind { Image, Audio, Video }

// mediastore can classify .ass subtitles as aac audio
private val mediaFilter = listOf("ass", "ssa", "srt", "vtt", "lrc", "ttml")
  .joinToString(" AND ") { "${MediaStore.MediaColumns.DISPLAY_NAME} NOT LIKE '%.$it'" }

internal fun playable(collection: Uri): String? =
  if (collection == MediaStore.Images.Media.EXTERNAL_CONTENT_URI) null else mediaFilter

// mediastore can assign the folder name and an unrelated photo to untagged audio
internal fun taggedAlbum(album: String?, artist: String?, folder: String): Boolean =
  !album.isNullOrBlank() && album != "<unknown>" &&
    (!album.equals(folder, true) || !artist.isNullOrBlank() && artist != "<unknown>")

data class MediaItem(
  val id: Long,
  val uri: String,
  val name: String,
  val path: String?,
  val bucketId: String,
  val bucketName: String,
  val sizeBytes: Long,
  val dateModified: Long,
  val durationMs: Long = 0L,
  val mimeType: String? = null,
  val albumArtUri: String? = null,
  /** Audio only: performer and album names as tagged in the file. */
  val artist: String? = null,
  val album: String? = null,
  val generation: Long = 0,
  val taken: Long? = null,
) {
  /** Best URI to use for a thumbnail (album art for audio, the media itself otherwise). */
  val thumbnailUri: String?
    get() = when {
      albumArtUri != null -> albumArtUri
      else -> uri
    }
}

data class MediaBucket(
  val id: String,
  val name: String,
  val items: List<MediaItem>,
) {
  val count: Int get() = items.size
  val sizeBytes: Long = items.sumOf { it.sizeBytes }
  val latestModified: Long = items.maxOfOrNull { it.dateModified } ?: 0L
  /** Most recent item; items are sorted newest first. */
  val cover: MediaItem get() = items.first()
}

/** Formats a duration like "1:23" or "1:02:03". */
fun formatDuration(durationMs: Long): String {
  val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
  val hours = totalSeconds / 3600
  val minutes = (totalSeconds % 3600) / 60
  val seconds = totalSeconds % 60
  return if (hours > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%d:%02d", minutes, seconds)
  }
}

/** Reads Images / Audio / Video from MediaStore and groups them into folder-like buckets. */
class MediaRepository(private val context: Context) {

  fun hasStorageAccess(): Boolean = FileRepository(context).hasStorageAccess()

  suspend fun loadBuckets(kind: MediaKind): List<MediaBucket> = kotlinx.coroutines.suspendCancellableCoroutine { result ->
    val signal = android.os.CancellationSignal()
    result.invokeOnCancellation { signal.cancel() }
    try {
      val buckets = loadItems(kind, signal).map { (id, list) ->
        signal.throwIfCanceled()
        MediaBucket(id, list.first().bucketName, list)
      }
      result.resumeWith(Result.success(buckets))
    } catch (error: Exception) {
      result.resumeWith(Result.failure(error))
    }
  }

  private fun loadItems(kind: MediaKind, signal: android.os.CancellationSignal): Map<String, List<MediaItem>> {
    val collection = when (kind) {
      MediaKind.Image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      MediaKind.Audio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
      MediaKind.Video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    val baseColumns = mutableListOf(
      MediaStore.MediaColumns._ID,
      MediaStore.MediaColumns.DISPLAY_NAME,
      MediaStore.MediaColumns.SIZE,
      MediaStore.MediaColumns.DATE_MODIFIED,
      MediaStore.MediaColumns.MIME_TYPE,
      MediaStore.MediaColumns.BUCKET_ID,
      MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
      MediaStore.MediaColumns.DATA,
    )
    if (kind != MediaKind.Audio) baseColumns += MediaStore.Images.Media.DATE_TAKEN
    if (kind != MediaKind.Image) {
      baseColumns += MediaStore.Video.Media.DURATION
    }
    if (kind == MediaKind.Audio) {
      baseColumns += MediaStore.Audio.AudioColumns.ALBUM_ID
      baseColumns += MediaStore.Audio.AudioColumns.ARTIST
      baseColumns += MediaStore.Audio.AudioColumns.ALBUM
    }
    if (android.os.Build.VERSION.SDK_INT >= 30) baseColumns += MediaStore.MediaColumns.GENERATION_MODIFIED
    val projection = baseColumns.toTypedArray()
    val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
    val result = linkedMapOf<String, MutableList<MediaItem>>()
    val preferences = SettingsStore.get(context)
    return checkNotNull(context.contentResolver.query(collection, projection, playable(collection), null, sortOrder, signal))
      .use { cursor ->
        val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val generation = if (android.os.Build.VERSION.SDK_INT >= 30) cursor.getColumnIndex(MediaStore.MediaColumns.GENERATION_MODIFIED) else -1
        val takenIdx = if (kind == MediaKind.Audio) -1 else cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
        val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
        val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        val bucketIdIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
        val bucketNameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
        val durationIdx = if (kind != MediaKind.Image) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
        val albumIdx = if (kind == MediaKind.Audio) cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ALBUM_ID) else -1
        val artistIdx = if (kind == MediaKind.Audio) cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ARTIST) else -1
        val albumNameIdx = if (kind == MediaKind.Audio) cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ALBUM) else -1
        fun textOrNull(idx: Int): String? =
          if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null

        while (cursor.moveToNext()) {
          signal.throwIfCanceled()
          val id = cursor.getLong(idIdx)
          val name = cursor.getString(nameIdx) ?: continue
          val dataPath = if (dataIdx >= 0 && !cursor.isNull(dataIdx)) cursor.getString(dataIdx) else null
          if (dataPath != null && preferences.omitted(dataPath)) continue
          val bucketName = cursor.getString(bucketNameIdx)?.takeIf { it.isNotBlank() }
            ?: dataPath?.substringBeforeLast('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Unknown"
          val bucketId = cursor.getString(bucketIdIdx)?.takeIf { it.isNotBlank() } ?: bucketName
          val dateModified = cursor.getLong(dateIdx) * 1000L
          val duration = if (durationIdx >= 0 && !cursor.isNull(durationIdx)) cursor.getLong(durationIdx) else 0L
          val albumId = if (albumIdx >= 0 && !cursor.isNull(albumIdx)) cursor.getLong(albumIdx) else -1L
          val artist = textOrNull(artistIdx)
          val album = textOrNull(albumNameIdx)?.takeIf { taggedAlbum(it, artist, bucketName) }
          val albumArt = if (album != null && albumId > 0L) {
            ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString()
          } else {
            null
          }
          result.getOrPut(bucketId) { mutableListOf() } += MediaItem(
            id = id,
            uri = ContentUris.withAppendedId(collection, id).toString(),
            name = name,
            path = dataPath,
            bucketId = bucketId,
            bucketName = bucketName,
            sizeBytes = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx),
            dateModified = dateModified,
            taken = if (takenIdx < 0 || cursor.isNull(takenIdx)) null else cursor.getLong(takenIdx).takeIf { it > 0 },
            generation = if (generation >= 0) cursor.getLong(generation) else 0L,
            durationMs = duration,
            mimeType = if (cursor.isNull(mimeIdx)) null else cursor.getString(mimeIdx),
            albumArtUri = albumArt,
            artist = artist,
            album = album,
          )
        }
        signal.throwIfCanceled()
        result
      }
  }

  private companion object {
    val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")
  }
}
