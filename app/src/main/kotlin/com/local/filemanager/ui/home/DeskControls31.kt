package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.local.filemanager.R

@Composable
internal fun DeskButton31(
  label: String, click: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, active: Boolean = false,
  hold: (() -> Unit)? = null, draw: @Composable (Boolean) -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val focus by source.collectIsFocusedAsState()
  val action = if (hold == null) Modifier.clickable(source, null, enabled = enabled, role = Role.Button, onClick = click)
    else Modifier.combinedClickable(source, null, enabled = enabled, role = Role.Button, onClick = click,
      onLongClickLabel = stringResource(R.string.action_more), onLongClick = hold)
  Box(modifier.hoverable(source, enabled).then(action).semantics {
    if (label.isNotBlank()) contentDescription = label
    if (active) selected = true
  }, contentAlignment = Alignment.Center) {
    draw(enabled && (down || hover || focus || active))
  }
}

@Composable
internal fun DeskKey31(
  ubuntu: Boolean, label: String, icon: String, click: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false,
  enabled: Boolean = true, caption: Boolean = false, size: Dp = 21.dp,
) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val mirror = rtl && (icon == "back" || icon == "forward")
  DeskButton31(label, click, modifier.defaultMinSize(minWidth = 41.dp, minHeight = 40.dp), enabled, active) { pressed ->
    val shape = RoundedCornerShape(4.dp)
    val frame = when {
      ubuntu && pressed -> Modifier.background(if (Ambiance.dark) Color(0xff191817) else Color(0xffc7c3be), shape)
        .border(1.dp, Ambiance.edge, shape)
      ubuntu -> Modifier.background(Ambiance.chrome, shape).border(1.dp, Ambiance.edge, shape)
      pressed -> Modifier.bevel98(inset = true, thin = true, dark = Shell98.dark)
      else -> Modifier
    }
    val position = if (pressed) 1.dp else 0.dp
    Column(frame.defaultMinSize(minWidth = if (ubuntu) 38.dp else 40.dp, minHeight = if (ubuntu) 32.dp else 38.dp)
      .offset(position, position).alpha(if (enabled) 1f else .38f).padding(horizontal = 4.dp, vertical = 3.dp),
      horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
      val iconSize = Modifier.size(size).graphicsLayer { scaleX = if (mirror) -1f else 1f }
      if (ubuntu) UnityIcon(icon, iconSize) else Win98Icon(icon, iconSize)
      if (caption) Text(label, Modifier.widthIn(max = 86.dp), style = if (ubuntu) Ambiance.small else Shell98.small,
        color = if (ubuntu) Ambiance.ink else Shell98.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun FrameKey(ubuntu: Boolean, mark: Int, click: () -> Unit) {
  val label = when (mark) {
    0 -> R.string.properties_close
    1 -> R.string.preview_collapse
    2 -> R.string.preview_expand
    else -> R.string.restore
  }
  DeskButton31(stringResource(label), click, Modifier.size(if (ubuntu) 33.dp else 32.dp, 36.dp)) { down ->
    if (ubuntu) {
      val art = when (mark) {
        0 -> R.drawable.u31_close_dash
        1 -> R.drawable.u31_minimize_dash
        2 -> R.drawable.u31_maximize_dash
        else -> R.drawable.u31_unmaximize_dash
      }
      Image(painterResource(art), null, Modifier.size(if (down) 19.dp else 22.dp).alpha(if (down) .7f else 1f))
    } else {
      val color = Shell98.ink
      Canvas(Modifier.size(26.dp, 24.dp).background(Shell98.face).bevel98(down, dark = Shell98.dark)
        .offset(y = if (down) 1.dp else 0.dp).padding(horizontal = 7.dp, vertical = 6.dp)) {
        val width = size.width
        val height = size.height
        val pixel = width / 10f
        fun frame(x: Float, y: Float, span: Float) {
          drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(span, span), style = Stroke(pixel))
          drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(span, 1.5f * pixel))
        }
        when (mark) {
          0 -> {
            drawLine(color, Offset.Zero, Offset(width, height), pixel * 2)
            drawLine(color, Offset(width, 0f), Offset(0f, height), pixel * 2)
          }
          1 -> drawLine(color, Offset(0f, height), Offset(.8f * width, height), pixel * 2)
          2 -> frame(0f, 0f, width)
          else -> {
            frame(.35f * width, 0f, .65f * width)
            frame(0f, .35f * height, .65f * width)
          }
        }
      }
    }
  }
}

@Composable
internal fun DeskCaption31(
  ubuntu: Boolean, title: String, icon: String, close: (() -> Unit)?,
  minimize: (() -> Unit)? = null, zoom: (() -> Unit)? = null, full: Boolean = false, titleClick: (() -> Unit)? = null,
) {
  val top = if (ubuntu) Ambiance.panel else Shell98.title
  Row(Modifier.fillMaxWidth().background(top).heightIn(min = 34.dp).padding(horizontal = 3.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (ubuntu) {
      if (close != null) FrameKey(true, 0, close)
      if (minimize != null) FrameKey(true, 1, minimize)
      if (zoom != null) FrameKey(true, if (full) 3 else 2, zoom)
    } else Win98Icon(icon, Modifier.padding(start = 4.dp).size(20.dp))
    val link = if (titleClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = titleClick)
    Text(title, Modifier.weight(1f).then(link).padding(horizontal = 6.dp, vertical = 7.dp).semantics { heading() },
      color = if (ubuntu) Ambiance.light else Color.White, style = if (ubuntu) Ambiance.caption else Shell98.caption,
      maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    if (!ubuntu) {
      if (minimize != null) FrameKey(false, 1, minimize)
      if (zoom != null) FrameKey(false, if (full) 3 else 2, zoom)
      if (close != null) FrameKey(false, 0, close)
    }
  }
}

private object Drop31 : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
  ): IntOffset {
    val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
    val space = windowSize.height - anchorBounds.bottom
    val y = if (space >= popupContentSize.height || space >= anchorBounds.top) anchorBounds.bottom
      else anchorBounds.top - popupContentSize.height
    return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
      y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
  }
}

@Composable
internal fun DeskMenu31(
  ubuntu: Boolean, items: List<DeskItem>, modifier: Modifier = Modifier,
  trigger: @Composable (Boolean, () -> Unit) -> Unit,
) {
  var shown by remember { mutableStateOf(false) }
  Box(modifier) {
    trigger(shown) { if (items.isNotEmpty()) shown = !shown }
    if (shown) Popup(Drop31, { shown = false }, PopupProperties(focusable = true)) {
      val bounds = LocalWindowInfo.current.containerSize
      val max = with(LocalDensity.current) { (bounds.height * .69f).toDp() }
      val surface = if (ubuntu) Modifier.shadow(7.dp, RoundedCornerShape(4.dp))
        .background(Color(0xff3d3c38)) else Modifier.background(Shell98.face).bevel98(dark = Shell98.dark)
      Column(Modifier.width(232.dp).heightIn(max = max).then(surface).verticalScroll(rememberScrollState()).padding(3.dp)) {
        for (command in items) {
          DeskButton31("", { shown = false; command.run() }) { active ->
            val fill = when {
              !active -> Modifier
              ubuntu -> Modifier.background(Ambiance.selection)
              else -> Modifier.background(Shell98.active)
            }
            Row(fill.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
              if (ubuntu) UnityIcon(command.picture, Modifier.size(22.dp)) else Win98Icon(command.picture, Modifier.size(21.dp))
              Text(command.label, Modifier.weight(1f), color = if (active) Color.White else if (ubuntu) Ambiance.light else Shell98.ink,
                style = if (ubuntu) Ambiance.label else Shell98.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}
