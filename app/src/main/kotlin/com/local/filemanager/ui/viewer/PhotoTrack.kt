package com.local.filemanager.ui.viewer

import android.location.Location
import androidx.exifinterface.media.ExifInterface as Exif
import com.local.filemanager.data.StorageItem
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser

internal data class TrackPoint(val segment: Int, val time: Long, val latitude: Double, val longitude: Double)
internal class GeoMatch(val source: StorageItem, val point: TrackPoint, val seconds: Double, val distance: Int, val zone: String)

internal suspend fun InputStream.track(): List<TrackPoint> {
  val task = currentCoroutineContext()
  val points = mutableListOf<TrackPoint>()
  var segment = 0
  var latitude = 0.0
  var longitude = 0.0
  var point = 0
  mediaXml({ task.ensureActive() }) { event ->
    if (event == XmlPullParser.START_TAG) {
      when {
        depth == 1 -> require(name == "gpx")
        name == "trkseg" -> segment++
        name == "trkpt" -> {
          point = depth
          latitude = checkNotNull(attribute("lat")).toDouble()
          longitude = checkNotNull(attribute("lon")).toDouble()
          require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        }
        point != 0 && name == "time" && depth == point + 1 -> {
          val instant = Instant.parse(nextText().trim())
          require(points.size < 100_000)
          points.add(TrackPoint(segment, instant.toEpochMilli(), latitude, longitude))
          point = 0
        }
      }
    } else if (name == "trkpt") point = 0
  }
  require(points.isNotEmpty())
  points.sortBy { it.time }
  return points
}

internal fun Photo.match(
  track: List<TrackPoint>, shift: Long, gap: Long, distance: Int, format: DateTimeFormatter,
): GeoMatch? {
  val metadata = exif ?: return null
  if (!editable || motion() != null) return null
  val raw = metadata.getAttribute(Exif.TAG_DATETIME_ORIGINAL)?.trim() ?: return null
  val camera = LocalDateTime.parse(raw, format).plusSeconds(shift)
  val offset = metadata.getAttribute(Exif.TAG_OFFSET_TIME_ORIGINAL)?.trim()?.let { ZoneOffset.of(it) }
    ?: ZoneId.systemDefault().rules.getValidOffsets(camera).singleOrNull() ?: return null
  val time = camera.toInstant(offset).toEpochMilli()
  val index = track.binarySearchBy(time) { it.time }
  if (index >= 0) {
    if (track.getOrNull(index - 1)?.time == time || track.getOrNull(index + 1)?.time == time) return null
    return GeoMatch(original, track[index], 0.0, 0, offset.id.removePrefix("Z"))
  }
  val a = track.getOrNull(-index - 2) ?: return null
  val b = track.getOrNull(-index - 1) ?: return null
  if (track.getOrNull(-index - 3)?.time == a.time || track.getOrNull(-index)?.time == b.time) return null
  if (a.segment != b.segment || b.time - a.time > gap * 1000) return null
  val meters = FloatArray(1)
  Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, meters)
  if (meters[0] > distance) return null
  val nearest = if (time - a.time < b.time - time) a else b
  return GeoMatch(original, nearest, (nearest.time - time) / 1000.0, meters[0].roundToInt(), offset.id.removePrefix("Z"))
}
