package com.local.filemanager.ui.theme

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

internal val LocalMotion = staticCompositionLocalOf { true }
private val LocalDrag = staticCompositionLocalOf<MutableFloatState?> { null }

@Composable
internal fun BackSurface(animate: Boolean, content: @Composable () -> Unit) {
  val drag = remember { mutableFloatStateOf(0f) }
  val progress by animateFloatAsState(
    drag.floatValue,
    if (drag.floatValue == 0f) spring(1f, 600f) else snap(),
  )
  CompositionLocalProvider(LocalMotion provides animate, LocalDrag provides if (animate) drag else null) {
    Box(Modifier.fillMaxSize().graphicsLayer {
      val fraction = kotlin.math.abs(progress)
      scaleX = 1f - 0.045f * fraction
      scaleY = scaleX
      translationX = 18.dp.toPx() * progress
      clip = fraction > 0f
      shape = RoundedCornerShape((24 * fraction).dp)
    }) { content() }
  }
}

@Composable
internal fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
  val drag = LocalDrag.current
  val back by rememberUpdatedState(onBack)
  PredictiveBackHandler(enabled) { events ->
    try {
      events.collect { event ->
        drag?.floatValue = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -event.progress else event.progress
      }
      back()
    } finally {
      drag?.floatValue = 0f
    }
  }
}
