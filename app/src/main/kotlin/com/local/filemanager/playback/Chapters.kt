package com.local.filemanager.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.Chapter

internal data class Marker(val time: Long, val title: String?)

@androidx.annotation.OptIn(UnstableApi::class)
internal fun Player.chapters(): List<Marker> {
  if (currentTimeline.isEmpty || !isCommandAvailable(Player.COMMAND_GET_TRACKS)) return emptyList()
  val offset = currentTimeline.getWindow(currentMediaItemIndex, Timeline.Window()).positionInFirstPeriodUs / 1000L
  val result = sortedMapOf<Long, Marker>()
  for (group in currentTracks.groups) {
    for (i in 0 until group.length) {
      val metadata = group.getTrackFormat(i).metadata ?: continue
      for (j in 0 until metadata.length()) {
        val chapter = metadata[j] as? Chapter ?: continue
        if (chapter.isHidden || chapter.startTimeMs == C.TIME_UNSET) continue
        val time = (chapter.startTimeMs - offset).coerceAtLeast(0L)
        if (duration > 0L && time >= duration) continue
        val title = chapter.title?.value?.trim()?.takeIf(String::isNotEmpty)
        if (result[time]?.title == null) result[time] = Marker(time, title)
      }
    }
  }
  return result.values.toList()
}
