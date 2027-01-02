package com.local.filemanager.ui.player

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Tracks
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.playback.Stream
import com.local.filemanager.playback.Streams
import com.local.filemanager.transfer.serial
import com.local.filemanager.ui.theme.PearlButton
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

private fun keyOf(values: List<*>) =
  MessageDigest.getInstance("SHA-256").digest(JSONArray(values).toString().toByteArray()).serial()

internal fun Tracks.Group.trackKey(index: Int): String {
  val fmt = getTrackFormat(index)
  return keyOf(listOf(fmt.id, fmt.language, fmt.label, fmt.sampleMimeType, fmt.channelCount, index))
}

internal fun Sidecar.key(): String? = Streams.find(uri)?.entry?.let { row ->
  keyOf(listOf(row.name, row.revision, row.size, row.modified))
}

internal data class MovieMark(
  val position: Long, val audio: String, val subtitles: String, val side: String, val delay: Int,
)

internal class MovieHistory private constructor(app: Context, private val stream: Stream) {
  companion object {
    private val cleared = MutableStateFlow(0)
    private fun prefs(app: Context) = app.getSharedPreferences("movie_positions", Context.MODE_PRIVATE)

    fun forStream(app: Context, stream: Stream?): MovieHistory? {
      if (stream == null || !SettingsStore.get(app).recording) return null
      val item = stream.entry
      if (item.ambiguous || item.directory || item.size <= 0 || item.revision.isNullOrBlank()) return null
      if ((stream.folder + item.name).any { it.startsWith('.') }) return null
      return MovieHistory(app, stream)
    }

    @Composable
    fun Forget(app: Context) {
      val generation by cleared.collectAsStateWithLifecycle()
      if (remember(generation) { prefs(app).all.isNotEmpty() } && SettingsStore.get(app).recording) {
        PearlButton({
          prefs(app).edit().clear().apply()
          cleared.value++
        }) { Text(stringResource(R.string.movie_forget)) }
      }
    }
  }

  private val settings = SettingsStore.get(app)
  private val store = prefs(app)
  private val account = stream.client.account.serial()
  private val file = keyOf(stream.folder + stream.entry.name)
  private val revision = keyOf(listOf(stream.entry.revision, stream.entry.modified, stream.entry.size))
  private fun history() = runCatching { JSONArray(store.getString(account, "[]")) }.getOrElse { JSONArray() }

  @Composable
  fun Setting() {
    val generation by cleared.collectAsStateWithLifecycle()
    if (settings.recording) MediaSetting(R.string.movie_remember, remember(generation) { store.contains(account) }, { enabled ->
      if (enabled) store.edit().putString(account, "[]").apply()
      else store.edit().remove(account).apply()
      cleared.value++
    }, R.string.movie_remember_detail)
  }

  suspend fun restore(): MovieMark? = withContext(Dispatchers.IO) {
    if (!settings.recording || !store.contains(account)) return@withContext null
    val entries = history()
    val row = (0 until entries.length()).mapNotNull { entries.optJSONObject(it) }
      .firstOrNull { it.optString("file") == file && it.optString("version") == revision } ?: return@withContext null
    val same = runCatching {
      stream.client.list(stream.folder).singleOrNull { it.name == stream.entry.name } == stream.entry
    }.getOrDefault(false)
    if (!same || !settings.recording || !store.contains(account)) return@withContext null
    MovieMark(row.optLong("position").coerceAtLeast(0L), row.optString("audio"),
      row.optString("subtitles"), row.optString("side"), row.optInt("delay").coerceIn(-10000, 10000))
  }

  fun save(position: Long, state: TrackOptions) {
    if (!settings.recording || !store.contains(account)) return
    fun selected(type: Int): String? {
      for (group in state.tracks.groups) if (group.type == type) {
        for (i in 0 until group.length) if (group.isTrackSelected(i)) return group.trackKey(i)
      }
      return null
    }
    val rows = history()
    val next = JSONArray().put(JSONObject().put("file", file).put("version", revision)
      .put("position", position.coerceAtLeast(0L)).put("audio", selected(C.TRACK_TYPE_AUDIO))
      .put("subtitles", selected(C.TRACK_TYPE_TEXT)).put("side", state.active?.key()).put("delay", state.offset))
    for (i in 0 until rows.length()) {
      if (next.length() >= 48) break
      val row = rows.optJSONObject(i) ?: continue
      if (row.optString("file") != file) next.put(row)
    }
    store.edit().putString(account, next.toString()).apply()
  }
}
