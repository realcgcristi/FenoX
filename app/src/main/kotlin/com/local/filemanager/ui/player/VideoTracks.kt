package com.local.filemanager.ui.player

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.local.filemanager.R
import com.local.filemanager.data.sidecar
import com.local.filemanager.playback.Marker
import com.local.filemanager.playback.PlaybackMemory
import com.local.filemanager.playback.Streams
import com.local.filemanager.playback.chapters
import com.local.filemanager.playback.streamInput
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val limit = 2 * 1024 * 1024

private fun mime(name: String) = when (name.substringAfterLast('.').lowercase()) {
  "srt" -> MimeTypes.APPLICATION_SUBRIP
  "vtt" -> MimeTypes.TEXT_VTT
  "ass", "ssa" -> MimeTypes.TEXT_SSA
  else -> null
}

internal data class Sidecar(val uri: Uri, val name: String) {
  val secondary get() = uri.scheme in listOf("file", "content") &&
    name.substringAfterLast('.').lowercase() in listOf("srt", "vtt")
}

internal data class TrackOptions(
  val tracks: Tracks = Tracks.EMPTY,
  val files: List<Sidecar> = emptyList(),
  val active: Sidecar? = null,
  val offset: Int = 0,
  val secondary: Sidecar? = null,
  val secondOffset: Int = 0,
  val chapters: List<Marker> = emptyList(),
  val automatic: Boolean = true,
) {
  val primary get() = active != null || tracks.isTypeSelected(C.TRACK_TYPE_TEXT)
  val enabled get() = primary || secondary != null
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class VideoTracks(
  private val context: Context,
  private val player: Player,
  private val scope: CoroutineScope,
  uri: Uri,
  private val delay: AtomicInteger,
  attachment: Boolean,
) : Player.Listener {
  private val memory = PlaybackMemory.get(context)
  private val options = MutableStateFlow(TrackOptions(automatic = memory.automatic))
  val state = options.asStateFlow()
  private val lines = MutableStateFlow<List<Cue>>(emptyList())
  val cues = lines.asStateFlow()
  private val translations = MutableStateFlow<List<Cue>>(emptyList())
  val second = translations.asStateFlow()
  private var subtitles = emptyList<CuesWithTiming>()
  private var loading: Job? = null
  private var times = emptyList<CuesWithTiming>()
  private var selecting: Job? = null
  private var chosen = false
  private var previous: MovieMark? = null

  init {
    player.addListener(this)
    if (!memory.automatic) {
      player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }
    if (!attachment && uri.scheme != "fenox-stream") scope.launch {
      val files = withContext(Dispatchers.IO) {
        try {
          nearby(uri)
        } catch (_: Exception) {
          emptyList()
        }
      }
      if (files.isEmpty()) return@launch
      options.value = options.value.copy(files = (options.value.files + files).distinctBy { it.uri })
      if (!chosen && options.value.automatic) open(files.first().uri, files.first().name)
    }
  }

  fun reconnect(uri: Uri, mark: MovieMark?) {
    val files = nearby(uri)
    options.value = options.value.copy(files = files)
    previous = mark
    if (mark == null) {
      if (files.isNotEmpty() && options.value.automatic) open(files.first().uri, files.first().name)
    } else if (mark.subtitles.isEmpty()) {
      select(null)
      val side = files.firstOrNull { it.key() == mark.side }
      if (side != null) {
        offset(mark.delay)
        open(side.uri, side.name)
      }
    }
  }

  private fun nearby(uri: Uri): List<Sidecar> {
    val remote = Streams.find(uri)
    val path = when {
      remote != null -> remote.entry.name
      uri.scheme == "file" -> uri.path
      uri.authority == MediaStore.AUTHORITY -> column(uri, MediaStore.MediaColumns.DATA)
      else -> null
    } ?: return emptyList()
    val video = File(path)
    val base = video.nameWithoutExtension
    val language = Locale.getDefault().language
    fun matches(name: String) =
      mime(name) != null && sidecar(base, name)
    val candidates = if (remote != null) {
      Streams.subtitles(uri).filter { matches(it.entry.name) && it.entry.size in 0L..limit.toLong() }
        .map { Sidecar(it.uri, it.entry.name) }
    } else {
      video.parentFile?.listFiles { _, name -> matches(name) }.orEmpty()
        .filter { it.isFile && it.canRead() && it.length() in 1L..limit.toLong() }
        .map { Sidecar(Uri.fromFile(it), it.name) }
    }
    return candidates.sortedWith(compareBy<Sidecar>(
      { !it.name.substringBeforeLast('.').equals(base, ignoreCase = true) },
      { !it.name.startsWith("$base.$language.", ignoreCase = true) },
      { it.name.length },
      { it.name },
    ))
  }

  private fun column(uri: Uri, key: String) =
    context.contentResolver.query(uri, arrayOf(key), null, null, null)?.use {
      if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(key)) else null
    }

  override fun onTracksChanged(tracks: Tracks) {
    options.value = options.value.copy(tracks = tracks, chapters = player.chapters())
    val mark = previous ?: return
    if (tracks.groups.isEmpty()) return
    previous = null
    fun apply(type: Int, key: String) {
      if (key.isEmpty()) return
      for (group in tracks.groups) if (group.type == type) {
        for (i in 0 until group.length) if (group.isTrackSupported(i) && group.trackKey(i) == key) {
          if (!group.isTrackSelected(i)) select(group, i)
          if (type == C.TRACK_TYPE_TEXT) offset(mark.delay)
          return
        }
      }
    }
    apply(C.TRACK_TYPE_AUDIO, mark.audio)
    apply(C.TRACK_TYPE_TEXT, mark.subtitles)
  }

  override fun onCues(cueGroup: CueGroup) {
    if (times.isEmpty()) lines.value = cueGroup.cues
  }

  fun select(group: Tracks.Group?, index: Int = 0) {
    val type = group?.type ?: C.TRACK_TYPE_TEXT
    if (type == C.TRACK_TYPE_TEXT) {
      chosen = true
      selecting?.cancel()
      times = emptyList()
      lines.value = emptyList()
      options.value = options.value.copy(active = null)
    }
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
      .setTrackTypeDisabled(type, group == null)
      .apply {
        if (group == null) clearOverridesOfType(type)
        else setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
      }
      .build()
    if (type == C.TRACK_TYPE_TEXT && group != null && group.isTrackSelected(index)) {
      lines.value = player.currentCues.cues
    }
  }

  fun clearSecondary() {
    loading?.cancel()
    subtitles = emptyList()
    translations.value = emptyList()
    options.value = options.value.copy(secondary = null, secondOffset = 0)
  }

  fun open(uri: Uri, name: String? = null, secondary: Boolean = false) {
    if (secondary) loading?.cancel() else {
      chosen = true
      selecting?.cancel()
    }
    val task = scope.launch {
      val (file, parsed) = try {
        withContext(Dispatchers.IO) {
          val file = Sidecar(uri, name ?: requireNotNull(column(uri, OpenableColumns.DISPLAY_NAME)))
          if (secondary) require(file.secondary && options.value.active?.uri != uri)
          file to parse(file)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(context, R.string.video_caption_error, Toast.LENGTH_LONG).show()
        return@launch
      }
      val files = (options.value.files + file).distinctBy { it.uri }
      if (secondary) {
        if (options.value.active?.uri == file.uri) return@launch
        subtitles = parsed
        options.value = options.value.copy(files = files, secondary = file, secondOffset = 0)
      } else {
        if (options.value.secondary?.uri == file.uri) clearSecondary()
        times = parsed
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
          .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        options.value = options.value.copy(files = files, active = file)
      }
      refresh()
    }
    if (secondary) loading = task else selecting = task
  }

  private fun parse(file: Sidecar): List<CuesWithTiming> {
    val format = Format.Builder().setSampleMimeType(requireNotNull(mime(file.name))).build()
    val source = streamInput(file.uri) ?: requireNotNull(context.contentResolver.openInputStream(file.uri))
    val bytes = source.use { input ->
      val output = ByteArrayOutputStream()
      val buffer = ByteArray(8192)
      while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        require(output.size() + n <= limit)
        output.write(buffer, 0, n)
      }
      output.toByteArray()
    }
    val result = mutableListOf<CuesWithTiming>()
    DefaultSubtitleParserFactory().create(format).parse(bytes, SubtitleParser.OutputOptions.allCues()) {
      if (it.startTimeUs != C.TIME_UNSET && it.cues.isNotEmpty()) result.add(it)
    }
    require(result.isNotEmpty())
    return result.sortedBy { it.startTimeUs }
  }

  fun automatic(enabled: Boolean) {
    memory.automatic = enabled
    options.value = options.value.copy(automatic = enabled)
  }

  fun offset(ms: Int) {
    options.value = options.value.copy(offset = ms.coerceIn(-10000, 10000))
    refresh()
  }

  fun secondaryOffset(ms: Int) {
    options.value = options.value.copy(secondOffset = ms.coerceIn(-10000, 10000))
    refresh()
  }

  fun refresh(): Long {
    val state = options.value
    val next = if (times.isEmpty()) {
      // let the text renderer consume its end marker before the video clock stops
      delay.set(if (player.duration - player.currentPosition in 0L..800L) 0 else state.offset)
      250L
    } else update(times, state.offset, lines)
    return if (subtitles.isEmpty()) next else minOf(next, update(subtitles, state.secondOffset, translations))
  }

  private fun update(times: List<CuesWithTiming>, offset: Int, lines: MutableStateFlow<List<Cue>>): Long {
    val now = (player.currentPosition - offset) * 1000L
    val search = times.binarySearchBy(now) { it.startTimeUs }
    val index = if (search < 0) -search - 2 else search
    val current = times.getOrNull(index)?.takeIf { it.endTimeUs == C.TIME_UNSET || now < it.endTimeUs }
    lines.value = current?.cues ?: emptyList()
    val end = current?.endTimeUs?.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
    val next = minOf(end, times.getOrNull(index + 1)?.startTimeUs ?: Long.MAX_VALUE)
    if (next == Long.MAX_VALUE) return 250L
    return ((next - now) / (1000f * player.playbackParameters.speed)).toLong().coerceIn(16L, 250L)
  }
}
