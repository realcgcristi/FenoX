package com.local.filemanager.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

internal data class Fold(val vertical: Boolean, val start: Dp, val end: Dp, val rtl: Boolean) {
  val gap get() = end - start + 16.dp
}

internal val LocalFold = staticCompositionLocalOf<Fold?> { null }

@Composable
internal fun FoldLayout(content: @Composable () -> Unit) {
  val activity = LocalActivity.current ?: return content()
  val layout by remember(activity) {
    WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
  }.collectAsStateWithLifecycle(initialValue = null)
  val hinge = layout?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull { it.isSeparating }
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val fold = hinge?.let {
    val vertical = it.orientation == FoldingFeature.Orientation.VERTICAL
    val rect = it.bounds
    with(LocalDensity.current) {
      Fold(vertical, (if (vertical) rect.left else rect.top).toDp(),
        (if (vertical) rect.right else rect.bottom).toDp(), rtl)
    }
  }
  CompositionLocalProvider(LocalFold provides fold, content = content)
}
