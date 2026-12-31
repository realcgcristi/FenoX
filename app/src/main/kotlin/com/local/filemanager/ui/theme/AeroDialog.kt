package com.local.filemanager.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.local.filemanager.R
import com.local.filemanager.ui.icons.AeroIcon

@Composable
internal fun AeroDialog(
  title: String,
  dismiss: () -> Unit,
  icon: String = "Folder",
  enabled: Boolean = true,
  buttons: (@Composable () -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  Dialog(
    onDismissRequest = { if (enabled) dismiss() },
    properties = DialogProperties(dismissOnBackPress = enabled, dismissOnClickOutside = enabled, usePlatformDefaultWidth = false),
  ) {
    DialogBars()
    val colors = MaterialTheme.colorScheme
    val opacity = LocalWindowAlpha.current
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window, opacity) {
      if (window == null || opacity == 1f) return@DisposableEffect onDispose {}
      val previous = window.attributes.dimAmount
      window.setDimAmount(.38f)
      if (Build.VERSION.SDK_INT >= 31) {
        window.attributes = window.attributes.apply {
          flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
          blurBehindRadius = 16
        }
      }
      onDispose {
        window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.setDimAmount(previous)
      }
    }
    val animate = LocalMotion.current
    val opening = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
      if (animate) opening.animateTo(1f, tween(158)) else opening.snapTo(1f)
    }
    Surface(
      modifier = Modifier.widthIn(max = 508.dp).fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp)
        .graphicsLayer {
          alpha = .35f + .65f * opening.value
          scaleX = .92f + .08f * opening.value
          scaleY = scaleX
        }.semantics { paneTitle = title }.onPreviewKeyEvent {
          if (it.key != Key.Escape) false else {
            if (enabled && it.type == KeyEventType.KeyUp) dismiss()
            true
          }
        },
      color = Color.Transparent, contentColor = colors.onSurface,
      border = BorderStroke(1.dp, colors.outline), shape = RoundedCornerShape(7.dp), shadowElevation = 9.dp,
    ) {
      Column(Modifier.border(5.dp, colors.surfaceContainerHighest.copy(opacity), RoundedCornerShape(7.dp))) {
        AeroFrame(Modifier.consumeWindowInsets(WindowInsets.statusBars), opacity) {
          AeroIcon(icon, Modifier.padding(horizontal = 7.dp).size(22.dp))
          Text(title, Modifier.weight(1f).semantics { heading() }.padding(vertical = 5.dp),
            style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          AeroClose(enabled, dismiss, Modifier.align(Alignment.Top))
        }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().padding(start = 5.dp, end = 5.dp, bottom = 5.dp)
          .border(1.dp, colors.outlineVariant)) {
          Column(Modifier.weight(1f, fill = false).fillMaxWidth().background(colors.surface.copy(opacity))
            .verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp), content = content)
          if (buttons != null) {
            FlowRow(Modifier.fillMaxWidth().aeroPane().padding(horizontal = 12.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End),
              verticalArrangement = Arrangement.spacedBy(6.dp)) {
              buttons()
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun AeroClose(enabled: Boolean, click: () -> Unit, modifier: Modifier) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val hover by source.collectIsHoveredAsState()
  val hot by animateFloatAsState(if (down || focus || hover) 1f else 0f, tween(if (LocalMotion.current) 100 else 0))
  val label = stringResource(R.string.properties_close)
  val shape = RoundedCornerShape(bottomStart = 5.dp, bottomEnd = 5.dp)
  Box(modifier.size(width = 56.dp, height = 48.dp)
    .semantics { contentDescription = label }
    .clickable(source, null, enabled = enabled, role = Role.Button, onClick = click),
    contentAlignment = Alignment.TopCenter) {
    val red = Brush.verticalGradient(
      0f to Color(0xFFF9B3A6), .46f to Color(0xFFE8806F), .49f to Color(0xFFB32C15), 1f to Color(0xFFD45A3A))
    Spacer(Modifier.size(51.dp, 32.dp).graphicsLayer { alpha = if (enabled) 1f else .5f }
      .border(1.dp, Color(0xFF783226), shape).background(red, shape).drawWithCache {
        val d = 6.dp.toPx()
        onDrawBehind {
          drawCircle(Color(0xFFFF5F18), radius = size.height / 2f, alpha = .65f * hot)
          for (color in listOf(Color(0x99483232), Color.White)) {
            val line = if (color == Color.White) 3.dp.toPx() else 4.dp.toPx()
            drawLine(color, center - Offset(d, d), center + Offset(d, d), line)
            drawLine(color, center - Offset(d, -d), center + Offset(d, -d), line)
          }
        }
      })
  }
}
