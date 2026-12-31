package com.local.filemanager.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import kotlin.math.abs
import kotlinx.coroutines.launch

internal class Channel(
  val id: Int,
  val icon: Int,
  val items: List<ChannelItem>,
  val extra: (@Composable () -> Unit)? = null,
)

internal class ChannelItem(
  val label: String,
  val icon: Int,
  val detail: String = "",
  val value: Boolean? = null,
  val options: (() -> Unit)? = null,
  val open: () -> Unit,
)

@Composable
internal fun Symbol(id: Int, modifier: Modifier = Modifier, glow: Boolean = false) {
  val painter = painterResource(id)
  Box(modifier, contentAlignment = Alignment.Center) {
    if (glow) Spacer(Modifier.matchParentSize().graphicsLayer { scaleX = 1.65f; scaleY = 1.65f }
      .background(Brush.radialGradient(listOf(Color.White.copy(.34f), Color.Transparent))))
    Image(painter, null, Modifier.matchParentSize().offset(y = 2.dp), colorFilter = ColorFilter.tint(Color.Black.copy(.35f)))
    Image(painter, null, Modifier.matchParentSize())
  }
}

@Composable
internal fun PromptKey(icon: Int, label: Int, click: () -> Unit) {
  Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = click)
    .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Symbol(icon, Modifier.size(24.dp))
    Text(stringResource(label), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
  }
}

@Composable
private fun Command(item: ChannelItem, active: Boolean, compact: Boolean) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val tone by animateFloatAsState(if (down) .85f else if (active) 1f else .71f,
    if (xmbMotion()) tween(160) else snap())
  val type = MaterialTheme.typography
  val role = if (item.value == null) Role.Button else Role.Switch
  Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 54.dp else 70.dp)
    .combinedClickable(source, null, role = role, onLongClick = item.options, onClick = item.open)
    .graphicsLayer { alpha = if (active) 1f else .84f }.padding(end = 14.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(if (compact) 62.dp else 78.dp), contentAlignment = Alignment.Center) {
      Symbol(item.icon, Modifier.size(if (compact) 54.dp else 68.dp).graphicsLayer {
        scaleX = tone * 1.22f
        scaleY = scaleX
      }, active)
    }
    Column(Modifier.weight(1f).padding(start = 7.dp, top = 6.dp, bottom = 6.dp)) {
      Text(item.label, style = (if (active) type.titleLarge else type.bodyLarge).copy(
        shadow = Shadow(Color.Black.copy(.77f), Offset(1f, 2f), 5f)), color = Color.White,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (item.detail.isNotBlank()) Text(item.detail, style = type.bodyMedium, color = Color.White.copy(.85f),
        maxLines = if (active) 2 else 1, overflow = TextOverflow.MiddleEllipsis)
    }
    if (item.value != null) Checkbox(item.value, null)
    if (item.options != null) IconButton(onClick = item.options) {
      val caption = stringResource(R.string.more_options)
      Box(Modifier.semantics { contentDescription = caption }) { Symbol(R.drawable.xmb_glyph_triangle, Modifier.size(21.dp)) }
    }
  }
}

@Composable
internal fun Crossbar(
  channels: List<Channel>,
  start: Int,
  modifier: Modifier = Modifier,
  commands: @Composable RowScope.() -> Unit,
) {
  val pager = rememberPagerState(initialPage = start) { channels.size }
  val scope = rememberCoroutineScope()
  val focus = remember { FocusRequester() }
  val motion = xmbMotion()
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val page = pager.currentPage.coerceIn(channels.indices)
  val list = channels.map { key(it.id) { rememberLazyListState() } }
  val active = list[page]
  val entries = channels[page].items
  val current = entries.getOrNull(active.firstVisibleItemIndex)
  fun switch(index: Int) {
    scope.launch {
      val target = index.coerceIn(channels.indices)
      if (motion) pager.animateScrollToPage(target, animationSpec = tween(235)) else pager.scrollToPage(target)
    }
  }
  fun step(delta: Int) {
    val index = (active.firstVisibleItemIndex + delta).coerceIn(0, entries.lastIndex.coerceAtLeast(0))
    scope.launch { if (motion) active.animateScrollToItem(index) else active.scrollToItem(index) }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
  BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()
    .onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
      when (it.key) {
        Key.DirectionLeft -> switch(page + if (rtl) 1 else -1)
        Key.DirectionRight -> switch(page + if (rtl) -1 else 1)
        Key.DirectionDown -> step(1)
        Key.DirectionUp -> step(-1)
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> current?.open?.invoke() ?: return@onPreviewKeyEvent false
        Key.ButtonY -> current?.options?.invoke() ?: return@onPreviewKeyEvent false
        else -> return@onPreviewKeyEvent false
      }
      true
    }.focusRequester(focus).focusable()) {
    val wide = maxHeight < 465.dp
    val space = (maxWidth / 5.7f).coerceIn(57.dp, 104.dp)
    val pivot = if (wide) maxWidth * .25f else maxOf(space + 14.dp, maxWidth * .22f)
    val extent = if (wide) 54.dp else 72.dp
    val header = if (wide) 84.dp else 116.dp
    val threshold = with(LocalDensity.current) { (space * .4f).toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val inset = if (wide) 0.dp else minOf(132.dp, maxHeight * .125f)
    Column {
      Spacer(Modifier.height(inset))
      Box(Modifier.fillMaxWidth().height(header).clipToBounds().selectableGroup()
        .draggable(rememberDraggableState { drag += it }, Orientation.Horizontal, reverseDirection = rtl,
          onDragStarted = { drag = 0f }, onDragStopped = { speed ->
            if (abs(drag) > threshold || abs(speed) > 400) switch(page + if (drag < 0f) 1 else -1)
            drag = 0f
          })) {
        channels.forEachIndexed { index, group ->
          val selected = index == page
          val title = stringResource(group.id)
          val glow by animateFloatAsState(if (selected) 1f else .61f, if (motion) tween(170) else snap())
          Box(Modifier.offset {
            val position = index - pager.currentPage - pager.currentPageOffsetFraction
            IntOffset((pivot - space / 2 + space * position).roundToPx(), 0)
          }.width(space).height(extent).semantics { contentDescription = title }
            .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab) { switch(index) },
            contentAlignment = Alignment.Center) {
            Symbol(group.icon, Modifier.size(extent).graphicsLayer {
              alpha = if (selected) 1f else .8f
              scaleX = glow * 1.38f
              scaleY = scaleX
            }, selected)
          }
        }
        val span = (pivot * 2 - 8.dp).coerceAtMost(260.dp)
        Text(stringResource(channels[page].id), Modifier.offset(x = pivot - span / 2, y = extent).width(span)
          .clearAndSetSemantics {}, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black, Offset(1f, 2f), 6f)))
      }
      HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top) { index ->
        val group = channels[index]
        val scroll = list[index]
        BoxWithConstraints(Modifier.fillMaxSize()) {
          val bottom = (maxHeight - if (wide) 62.dp else 82.dp).coerceAtLeast(0.dp)
          val offset = pivot - if (wide) 31.dp else 39.dp
          LazyColumn(Modifier.fillMaxSize(), state = scroll,
            contentPadding = PaddingValues(start = offset, bottom = bottom),
            flingBehavior = rememberSnapFlingBehavior(scroll, SnapPosition.Start)) {
            itemsIndexed(group.items) { row, entry ->
              val selected by remember(scroll, row) { derivedStateOf { scroll.firstVisibleItemIndex == row } }
              Command(entry, selected, wide)
            }
            group.extra?.let { block -> item { block() } }
          }
        }
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically, content = commands)
    }
  }
}
