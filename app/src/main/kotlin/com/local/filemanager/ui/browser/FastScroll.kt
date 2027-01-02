package com.local.filemanager.ui.browser

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.stepEdge
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

private val thumb = Brush.horizontalGradient(
  0f to Color(0xFFA3CAFE), .27f to Color(0xFF61A7FE), .48f to Color(0xFF237AE0),
  .52f to Color(0xFF0064D4), 1f to Color(0xFF80D1FF),
)

@Composable
internal fun FastScroll(
  list: LazyGridState,
  entries: List<FileEntry>,
  sort: SortOption,
  headers: Int,
  measured: Map<String, Long>,
  modifier: Modifier,
) {
  if (entries.size < 24 || (!list.canScrollBackward && !list.canScrollForward)) return
  val locale = LocalResources.current.configuration.locales[0]
  val dates = remember(locale) { SimpleDateFormat("MMM yyyy", locale) }
  val label = stringResource(R.string.fast_scroll)
  val folder = stringResource(R.string.properties_type_folder)
  val unknown = stringResource(R.string.unknown)
  val feedback = LocalHapticFeedback.current
  val height = with(LocalDensity.current) { 56.dp.toPx() }
  var travel by remember { mutableFloatStateOf(1f) }
  var drag by remember(entries, sort) { mutableStateOf<Float?>(null) }
  var marker by remember { mutableStateOf("") }
  val aqua = LocalAqua.current
  val width by animateDpAsState(if (aqua) {
    if (drag != null) 13.dp else 8.dp
  } else if (drag != null) 10.dp else 5.dp)
  var extent by remember { mutableStateOf(1) }
  val length by remember(list, headers, entries.size) {
    derivedStateOf {
      val visible = list.layoutInfo.visibleItemsInfo
      val clipped = visible.count { it.offset.y + it.size.height > list.layoutInfo.viewportEndOffset }
      (entries.size + headers - visible.size + clipped).coerceIn(1, entries.size + headers - 1)
    }
  }
  val fraction by remember(list, headers, entries.size) {
    derivedStateOf {
      if (!list.canScrollForward) 1f else (list.firstVisibleItemIndex.toFloat() / length).coerceIn(0f, 1f)
    }
  }

  fun seek(position: Float) {
    val index = if (position == 1f) entries.lastIndex + headers else (position * extent).roundToInt()
    val item = entries[(index - headers).coerceIn(entries.indices)]
    val next = when (sort) {
      SortOption.Captured -> measured[item.path]?.let { dates.format(Date(it)) } ?: unknown
      SortOption.DateNewest, SortOption.DateOldest -> dates.format(Date(item.received ?: item.lastModified))
      SortOption.SizeLargest, SortOption.SizeSmallest -> if (item.isDirectory) measured[item.path]?.let(::formatSize) ?: folder else formatSize(item.sizeBytes)
      else -> {
        val first = item.name.trimStart('.', ' ').firstOrNull()
        if (first != null && first.isLetter()) first.toString().uppercase(locale) else "#"
      }
    }
    if (marker != next) {
      feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
      marker = next
    }
    list.requestScrollToItem(index)
  }

  Box(modifier.fillMaxHeight().padding(vertical = 4.dp).onSizeChanged {
    travel = (it.height - height).coerceAtLeast(1f)
  }, contentAlignment = Alignment.TopEnd) {
    Row(
      Modifier.offset { IntOffset(0, ((drag ?: fraction) * travel).roundToInt()) },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (drag != null && marker.isNotEmpty()) {
        Surface(
          modifier = Modifier.crystal(RoundedCornerShape(18.dp), selected = true),
          color = if (aqua) Color.Black.copy(.82f) else MaterialTheme.colorScheme.inverseSurface.panel(),
          contentColor = if (aqua) Color.White else MaterialTheme.colorScheme.inverseOnSurface,
          shape = RoundedCornerShape(if (aqua) 6.dp else 18.dp),
        ) {
          Text(marker, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.titleLarge)
        }
      }
      Box(
        Modifier.size(48.dp, 56.dp)
          .semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            setProgress {
              extent = length
              seek(it.coerceIn(0f, 1f))
              true
            }
          }
          .pointerInput(list, entries, headers, sort) {
            detectVerticalDragGestures(
              onDragStart = {
                marker = ""
                extent = length
                drag = fraction
              },
              onVerticalDrag = { change, delta ->
                change.consume()
                val position = ((drag ?: fraction) + delta / travel).coerceIn(0f, 1f)
                drag = position
                seek(position)
              },
              onDragEnd = { drag = null },
              onDragCancel = { drag = null },
            )
          }.padding(end = 4.dp),
        contentAlignment = Alignment.CenterEnd,
      ) {
        val handle = Modifier.size(width, 44.dp)
        if (LocalConsole.current == Style.Next) Box(handle.background(MaterialTheme.colorScheme.surfaceContainer).stepEdge())
        else if (aqua) Box(handle.background(thumb, CircleShape).border(1.dp, Color(0xB2265284), CircleShape))
        else Box(handle.background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (drag != null) 1f else 0.53f), CircleShape))
      }
    }
  }
}
