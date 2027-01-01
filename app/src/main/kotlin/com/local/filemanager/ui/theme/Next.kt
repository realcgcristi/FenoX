package com.local.filemanager.ui.theme

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.AquaIcon

internal fun Modifier.stepEdge(inset: Boolean = false) = drawWithCache {
  val p = 1.dp.toPx().coerceAtLeast(1f)
  val bright = Color.White.copy(.91f)
  val dark = Color.Black.copy(.93f)
  val w = size.width
  val h = size.height
  onDrawWithContent {
    drawContent()
    drawLine(if (inset) dark else bright, Offset(0f, p / 2), Offset(w, p / 2), p)
    drawLine(if (inset) dark else bright, Offset(p / 2, 0f), Offset(p / 2, h), p)
    drawLine(if (inset) bright else dark, Offset(0f, h - p / 2), Offset(w, h - p / 2), p)
    drawLine(if (inset) bright else dark, Offset(w - p / 2, 0f), Offset(w - p / 2, h), p)
    val line = if (inset) p * 1.5f else h - p * 1.5f
    drawLine(Color.Black.copy(.37f), Offset(p, line), Offset(w - p, line), p)
  }
}

@Composable
internal fun StepKey(label: String, click: () -> Unit, modifier: Modifier = Modifier,
  active: Boolean = false, enabled: Boolean = true, content: @Composable () -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val palette = MaterialTheme.colorScheme
  val ink = if (active || focus) Color.White else palette.onSurface
  Box(modifier.background(if (active || focus) Color.Black else palette.surfaceContainer)
    .stepEdge(down || active).clickable(source, null, enabled, role = Role.Button, onClick = click)
    .semantics { contentDescription = label; if (active) selected = true }.heightIn(min = 46.dp),
    contentAlignment = Alignment.Center) {
    CompositionLocalProvider(LocalContentColor provides ink.copy(if (enabled) 1f else .42f)) {
      Box(if (down) Modifier.offset(1.dp, 1.dp) else Modifier) { content() }
    }
  }
}

@Composable
internal fun StepTitle(title: String, control: Int, click: () -> Unit,
  leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
  Row(Modifier.fillMaxWidth().background(Color.Black).stepEdge(), verticalAlignment = Alignment.CenterVertically) {
    val label = stringResource(control)
    Box(Modifier.size(46.dp, 44.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = click),
      contentAlignment = Alignment.Center) {
      Box(Modifier.size(20.dp).background(Color.LightGray).stepEdge().padding(4.dp)) {
        if (control == R.string.properties_close || control == R.string.navigate_up) Canvas(Modifier.fillMaxSize()) {
          drawLine(Color.Black, Offset.Zero, Offset(size.width, size.height), 2.dp.toPx())
          drawLine(Color.Black, Offset(size.width, 0f), Offset(0f, size.height), 2.dp.toPx())
        } else Spacer(Modifier.fillMaxWidth().fillMaxHeight(if (control == R.string.preview_expand) .32f else 1f)
          .background(Color.White).stepEdge(true))
      }
    }
    if (leading != null) CompositionLocalProvider(LocalContentColor provides Color.White, content = leading)
    Text(title, Modifier.weight(1f).semantics { heading() }.padding(vertical = 5.dp), color = Color.White,
      fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
      textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    if (trailing == null) Spacer(Modifier.width(46.dp))
    else CompositionLocalProvider(LocalContentColor provides Color.White, content = trailing)
  }
}

@Composable
internal fun StepItem(title: String, art: String, modifier: Modifier = Modifier, active: Boolean = false,
  hold: (() -> Unit)? = null, click: () -> Unit,
) {
  val paint = MaterialTheme.colorScheme
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val bg = if (focus || down) paint.onSurface else if (active) paint.surface else Color.Transparent
  Column(modifier.semantics { if (active) selected = true }
    .combinedClickable(source, null, role = Role.Button, onLongClick = hold, onClick = click)
    .padding(vertical = 4.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    AquaIcon(art, Modifier.size(48.dp).background(bg).padding(2.dp))
    Text(title, Modifier.background(bg).padding(horizontal = 3.dp), color = if (focus || down) paint.surface else paint.onSurface, textAlign = TextAlign.Center,
      style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}
