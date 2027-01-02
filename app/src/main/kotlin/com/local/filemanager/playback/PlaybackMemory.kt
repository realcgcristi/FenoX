package com.local.filemanager.playback

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.AtomicFile
import android.system.Os
import android.system.OsConstants
import com.local.filemanager.data.stamp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val transientMedia = "fenox.attachment"

internal fun localMedia(uri: Uri): Boolean = when (uri.scheme) {
  "file" -> uri.path?.startsWith("/storage/") == true && ".." !in uri.pathSegments
  "content" -> uri.authority == MediaStore.AUTHORITY && uri.lastPathSegment?.toLongOrNull() != null
  else -> false
}

internal fun MediaItem.local() = mediaMetadata.extras?.getBoolean(transientMedia) != true && localMedia(Uri.parse(mediaId))

internal data class Session(
  val tracks: List<MediaItem>,
  val index: Int,
  val position: Long,
  val shuffle: Boolean,
  val repeat: Int,
  val speed: Float,
)

internal data class VideoMark(val position: Long = 0L, val delay: Int = 0, val revision: String? = null)

internal fun mediaRevision(context: Context, uri: Uri): String? = runCatching {
  require(localMedia(uri))
  val stat = if (uri.scheme == "file") {
    val file = File(checkNotNull(uri.path))
    require(file.canonicalFile == file && file.canRead())
    Os.lstat(file.path)
  } else checkNotNull(context.contentResolver.openFileDescriptor(uri, "r")).use { Os.fstat(it.fileDescriptor) }
  require(OsConstants.S_ISREG(stat.st_mode))
  stat.stamp()
}.getOrNull()

internal class PlaybackMemory private constructor(private val context: Context) {
  companion object {
    private var instance: PlaybackMemory? = null
    @Synchronized fun get(context: Context): PlaybackMemory =
      instance ?: PlaybackMemory(context.applicationContext).also { instance = it }
  }

  private val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
  val enabled = MutableStateFlow(prefs.getBoolean("resume", false))
  var size: Int
    get() = prefs.getInt("size", 20).coerceIn(12, 36)
    set(value) { prefs.edit().putInt("size", value).apply() }
  var automatic: Boolean
    get() = prefs.getBoolean("automatic", true)
    set(value) { prefs.edit().putBoolean("automatic", value).apply() }

  private val dispatcher = Dispatchers.IO.limitedParallelism(1)
  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val queue = AtomicFile(File(context.noBackupFilesDir, "queue.json"))
  private val playhead = AtomicFile(File(context.noBackupFilesDir, "playhead.json"))
  private val videos = AtomicFile(File(context.noBackupFilesDir, "videos.json"))

  fun enable(value: Boolean) {
    prefs.edit().putBoolean("resume", value).apply()
    if (!value) {
      clear()
      scope.launch { videos.delete() }
    }
    enabled.value = value
  }

  fun clear() {
    scope.launch {
      queue.delete()
      playhead.delete()
    }
  }

  private fun AtomicFile.write(value: String) {
    val output = startWrite()
    try {
      output.write(value.toByteArray())
      finishWrite(output)
    } catch (e: Exception) {
      failWrite(output)
      throw e
    }
  }

  fun record(player: Player, changed: Boolean) {
    if (!enabled.value || !com.local.filemanager.data.SettingsStore.get(context).recording) return
    val current = player.currentMediaItem
    if (current == null || !current.local() || player.mediaItemCount > 10_000) {
      if (changed) clear()
      return
    }
    val tracks = if (changed) List(player.mediaItemCount, player::getMediaItemAt) else null
    val ended = player.playbackState == Player.STATE_ENDED
    val cursor = JSONObject()
      .put("index", player.currentMediaItemIndex)
      .put("uri", current.mediaId)
      .put("position", if (ended) 0L else player.currentPosition.coerceAtLeast(0L))
      .put("shuffle", player.shuffleModeEnabled)
      .put("repeat", player.repeatMode)
      .put("speed", player.playbackParameters.speed.toDouble())
    scope.launch {
      runCatching {
        if (tracks != null) {
          val items = JSONArray()
          for (track in tracks) {
            if (!track.local()) {
              queue.delete()
              playhead.delete()
              return@launch
            }
            val metadata = track.mediaMetadata
            items.put(JSONObject().put("uri", track.mediaId)
              .put("title", metadata.title?.toString()?.take(512))
              .put("artist", metadata.artist?.toString()?.take(512))
              .put("album", metadata.albumTitle?.toString()?.take(512))
              .put("art", metadata.artworkUri?.takeIf(::localMedia)?.toString()))
          }
          queue.write(items.toString())
        }
        playhead.write(cursor.toString())
      }
    }
  }

  suspend fun session(): Session? = withContext(dispatcher) {
    if (!enabled.value) return@withContext null
    runCatching {
      val head = JSONObject(String(playhead.readFully()))
      val tracks = JSONArray(String(queue.readFully()))
      val original = head.getInt("index")
      require(tracks.getJSONObject(original).getString("uri") == head.getString("uri"))
      val playable = ArrayList<MediaItem>()
      var index = -1
      var next = 0
      for (i in 0 until tracks.length()) {
        val track = tracks.getJSONObject(i)
        val uri = Uri.parse(track.getString("uri"))
        if (!localMedia(uri)) continue
        if (uri.scheme == "file" && !File(requireNotNull(uri.path)).let { it.isFile && it.canRead() }) continue
        if (i < original) next++
        if (i == original) index = playable.size
        fun field(key: String) = track.optString(key).takeIf { it.isNotBlank() }
        playable.add(AudioTrack(uri.toString(), field("title") ?: uri.lastPathSegment.orEmpty(),
          field("artist"), field("album"), field("art")?.takeIf { localMedia(Uri.parse(it)) }).toPlaybackItem())
      }
      require(playable.isNotEmpty())
      val start = if (index >= 0) index else next.coerceAtMost(playable.lastIndex)
      val uri = Uri.parse(playable[start].mediaId)
      if (uri.scheme == "content") requireNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).close()
      Session(playable, start, if (index < 0) 0L else head.getLong("position"),
        head.optBoolean("shuffle"), head.optInt("repeat").coerceIn(0, 2),
        head.optDouble("speed", 1.0).toFloat().coerceIn(.5f, 2f))
    }.getOrNull()
  }

  private fun history() = runCatching { JSONArray(String(videos.readFully())) }.getOrElse { JSONArray() }

  suspend fun mark(uri: Uri): VideoMark = withContext(dispatcher) {
    val revision = mediaRevision(context, uri) ?: return@withContext VideoMark()
    if (!enabled.value) return@withContext VideoMark(revision = revision)
    val list = history()
    for (i in 0 until list.length()) {
      val item = list.optJSONObject(i) ?: continue
      if (item.optString("uri") == uri.toString() && item.optString("revision") == revision) {
        return@withContext VideoMark(item.optLong("position").coerceAtLeast(0), item.optInt("delay").coerceIn(-10000, 10000), revision)
      }
    }
    VideoMark(revision = revision)
  }

  fun mark(uri: Uri, position: Long, delay: Int, revision: String?) {
    if (!enabled.value || revision == null || !localMedia(uri)) return
    scope.launch {
      runCatching {
        if (!enabled.value || mediaRevision(context, uri) != revision) return@launch
        val old = history()
        val list = JSONArray()
        if (position > 0L || delay != 0) {
          list.put(JSONObject().put("uri", uri.toString()).put("revision", revision).put("position", position).put("delay", delay))
        }
        for (i in 0 until old.length()) {
          if (list.length() >= 64) break
          val item = old.optJSONObject(i) ?: continue
          if (item.optString("uri") != uri.toString()) list.put(item)
        }
        videos.write(list.toString())
      }
    }
  }
}
