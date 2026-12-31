package com.local.filemanager.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MediaMetadata
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.MediaItem as FmMediaItem
import java.io.File

/** One playable audio track, independent of where it was discovered. */
data class AudioTrack(
  val uri: String,
  val title: String,
  val artist: String? = null,
  val album: String? = null,
  val artworkUri: String? = null,
  val durationMs: Long = 0L,
  val attachment: Boolean = false,
)

/** File name without its extension, used as the display title. */
fun audioTitleFromFileName(name: String): String {
  val dot = name.lastIndexOf('.')
  val base = if (dot > 0) name.substring(0, dot) else name
  return base.ifBlank { name }
}

/** An audio file found in the folder browser. */
fun fileEntryToTrack(entry: FileEntry): AudioTrack = AudioTrack(
  uri = Uri.fromFile(File(entry.path)).toString(),
  title = audioTitleFromFileName(entry.name),
)

/** An audio item from the MediaStore-backed Audio tab. */
fun FmMediaItem.toAudioTrack(): AudioTrack = AudioTrack(
  uri = uri,
  title = audioTitleFromFileName(name),
  artist = artist?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) },
  album = album?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) },
  artworkUri = albumArtUri,
  durationMs = durationMs,
)

/** Converts a track into the Media3 item the service plays. */
fun AudioTrack.toPlaybackItem(): ExoMediaItem {
  val metadata = MediaMetadata.Builder()
    .setTitle(title)
    .setArtist(artist)
    .setAlbumTitle(album)
    .setIsBrowsable(false)
    .setIsPlayable(true)
    .apply {
      if (attachment) setExtras(Bundle().apply { putBoolean(transientMedia, true) })
      if (!artworkUri.isNullOrBlank()) setArtworkUri(Uri.parse(artworkUri))
    }
    .build()
  return ExoMediaItem.Builder()
    .setMediaId(uri)
    .setUri(uri)
    .setMediaMetadata(metadata)
    .build()
}
