package com.local.filemanager.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.animation.rememberSplineBasedDecay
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoundEffectOnInteraction
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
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
    if (glow) Spacer(Modifier.matchParentSize()
      .background(Brush.radialGradient(listOf(Color.White.copy(.56f), Color.White.copy(.19f), Color.Transparent))))
    Image(painter, null, Modifier.matchParentSize().offset(y = 2.dp), colorFilter = ColorFilter.tint(Color.Black.copy(.35f)))
    Image(painter, null, Modifier.matchParentSize(), colorFilter = if (glow && id != R.drawable.xmb_whatsnew) ColorFilter.tint(Color.White) else null)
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

private class Cursor(val scroll: LazyListState) {
  private val position by derivedStateOf {
    val index = scroll.firstVisibleItemIndex
    val height = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: 0
    if (height > 0) index + scroll.firstVisibleItemScrollOffset.toFloat() / height else index.toFloat()
  }
  val nearest by derivedStateOf { position.roundToInt() }
  private var job: Job? = null
  private var target = 0
  val row get() = if (job?.isActive == true) target else nearest

  fun focus(index: Int) = (1f - abs(position - index)).coerceAtLeast(0f)

  fun step(scope: CoroutineScope, index: Int, motion: Boolean) {
    if (index == row && (job?.isActive == true || scroll.firstVisibleItemScrollOffset == 0)) return
    job?.cancel()
    target = index
    job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
      if (!motion || scroll.layoutInfo.visibleItemsInfo.isEmpty()) {
        scroll.scrollToItem(index)
      } else scroll.scroll {
        val list = LazyLayoutScrollScope(scroll, this)
        var previous = 0f
        animate(0f, 1f, animationSpec = tween(150, easing = LinearOutSlowInEasing)) { progress, _ ->
          if (progress > previous) {
            scrollBy(list.calculateDistanceTo(index) * (progress - previous) / (1f - previous))
            previous = progress
          }
        }
        if (list.calculateDistanceTo(index) != 0) list.snapToItem(index, 0)
      }
    }
  }
}

@Composable
private fun Command(item: ChannelItem, cursor: Cursor, index: Int, compact: Boolean, motion: Boolean) {
  val active by remember(cursor, index) { derivedStateOf { cursor.nearest == index } }
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val press by animateFloatAsState(if (down) .86f else 1f, if (motion) tween(90) else snap())
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val type = MaterialTheme.typography
  val role = if (item.value == null) Role.Button else Role.Switch
  Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 54.dp else 70.dp)
    .semantics {
      if (item.value != null) toggleableState = androidx.compose.ui.state.ToggleableState(item.value)
    }.combinedClickable(source, null, role = role, onLongClick = item.options, onClick = item.open)
    .graphicsLayer {
      compositingStrategy = CompositingStrategy.ModulateAlpha
      alpha = .84f + .16f * cursor.focus(index)
    }.padding(end = 14.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(if (compact) 62.dp else 78.dp), contentAlignment = Alignment.Center) {
      Symbol(item.icon, Modifier.size(if (compact) 54.dp else 68.dp).graphicsLayer {
        scaleX = (.87f + .35f * cursor.focus(index)) * press
        scaleY = scaleX
      }, active)
    }
    Column(Modifier.weight(1f).padding(start = 7.dp, top = 6.dp, bottom = 6.dp)) {
      Text(item.label, Modifier.graphicsLayer {
        transformOrigin = TransformOrigin(if (rtl) 1f else 0f, if (item.detail.isBlank()) .5f else 1f)
        scaleX = .78f + .22f * cursor.focus(index)
        scaleY = scaleX
      }, style = type.titleLarge.copy(
        shadow = Shadow(Color.Black.copy(.77f), Offset(1f, 2f), 5f)), color = Color.White,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (item.detail.isNotBlank()) Text(item.detail, style = type.bodyMedium, color = Color.White.copy(.85f),
        maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    }
    if (item.value != null) {
      Box(Modifier.padding(horizontal = 10.dp).size(18.dp).border(1.dp, Color.White.copy(.8f)),
        contentAlignment = Alignment.Center) {
        if (item.value) Symbol(R.drawable.xmb_glyph_cross, Modifier.size(17.dp))
      }
    }
    if (item.options != null) Box(Modifier.size(48.dp)) {
      if (active) IconButton(onClick = item.options) {
        val caption = stringResource(R.string.more_options)
        Box(Modifier.semantics { contentDescription = caption }) { Symbol(R.drawable.xmb_glyph_triangle, Modifier.size(21.dp)) }
      }
    }
  }
}

@Composable
private fun Previous(channels: List<Channel>, cursors: List<Cursor>, pager: PagerState, pivot: Dp, inset: Dp, up: () -> Unit) {
  if (inset < 83.dp) return
  val page = pager.currentPage.coerceIn(channels.indices)
  val previous = channels[page].items.getOrNull(cursors[page].nearest - 1) ?: return
  Row(Modifier.padding(start = pivot - 24.dp).height(48.dp)
    .clickable(role = Role.Button, onClick = up).graphicsLayer {
      compositingStrategy = CompositingStrategy.ModulateAlpha
      alpha = .60f
    }, verticalAlignment = Alignment.CenterVertically) {
    Symbol(previous.icon, Modifier.size(48.dp))
    Text(previous.label, Modifier.padding(start = 22.dp, end = 16.dp),
      style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Category(channels: List<Channel>, pager: PagerState, modifier: Modifier) {
  val page = pager.currentPage.coerceIn(channels.indices)
  Text(stringResource(channels[page].id), modifier.graphicsLayer {
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = 1f - 1.65f * abs(pager.currentPageOffsetFraction)
  }.clearAndSetSemantics {}, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
    style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black, Offset(1f, 2f), 6f)))
}

@Composable
internal fun Crossbar(
  channels: List<Channel>,
  start: Int,
  modifier: Modifier = Modifier,
  search: (() -> Unit)? = null,
  settings: (() -> Unit)? = null,
  back: (() -> Unit)? = null,
  commands: @Composable RowScope.() -> Unit,
) {
  val pager = rememberPagerState(initialPage = start) { channels.size }
  val scope = rememberCoroutineScope()
  val focus = remember { FocusRequester() }
  val motion = xmbMotion()
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val cursors = channels.map { channel ->
    key(channel.id) {
      val scroll = rememberLazyListState()
      remember(scroll) { Cursor(scroll) }
    }
  }
  fun page() = pager.targetPage.coerceIn(channels.indices)
  fun current(): ChannelItem? {
    val index = page()
    return channels[index].items.getOrNull(cursors[index].row)
  }
  ticks {
    val index = pager.currentPage.coerceIn(cursors.indices)
    index to cursors[index].nearest
  }
  fun switch(index: Int) {
    val target = index.coerceIn(channels.indices)
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
      if (motion) pager.animateScrollToPage(target, animationSpec = tween(165, easing = LinearOutSlowInEasing))
      else pager.scrollToPage(target)
    }
  }
  fun step(delta: Int) {
    val index = page()
    val cursor = cursors[index]
    val last = channels[index].items.lastIndex
    if (last >= 0) cursor.step(scope, (cursor.row + delta).coerceIn(0, last), motion)
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
  BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()
    .onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
      when (it.key) {
        Key.DirectionLeft -> switch(pager.targetPage + if (rtl) 1 else -1)
        Key.DirectionRight -> switch(pager.targetPage + if (rtl) -1 else 1)
        Key.DirectionDown -> step(1)
        Key.DirectionUp -> step(-1)
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> current()?.open?.invoke() ?: return@onPreviewKeyEvent false
        Key.ButtonB -> back?.invoke() ?: return@onPreviewKeyEvent false
        Key.ButtonX -> search?.invoke() ?: return@onPreviewKeyEvent false
        Key.ButtonY -> (current()?.options ?: settings)?.invoke() ?: return@onPreviewKeyEvent false
        else -> return@onPreviewKeyEvent false
      }
      true
    }.focusRequester(focus).focusable()) {
    val wide = maxHeight < 465.dp
    val space = (maxWidth / 5.7f).coerceIn(57.dp, 104.dp)
    val pivot = if (wide) maxWidth * .25f else maxOf(space * 1.48f, maxWidth * .22f)
    val extent = if (wide) 54.dp else 72.dp
    val header = if (wide) 84.dp else 116.dp
    val spacing = with(LocalDensity.current) { space.toPx() }
    val direction = if (rtl) -1f else 1f
    var position by remember(pager) { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta ->
      position = (position - delta / spacing).coerceIn(0f, channels.lastIndex.toFloat())
      val index = position.roundToInt()
      pager.requestScrollToPage(index, position - index)
    }
    val inset = if (wide) 0.dp else minOf(132.dp, maxHeight * .125f)
    Column {
      Box(Modifier.fillMaxWidth().height(inset), contentAlignment = Alignment.BottomStart) {
        Previous(channels, cursors, pager, pivot, inset) { step(-1) }
      }
      Box(Modifier.fillMaxWidth().height(header).selectableGroup()
        .draggable(drag, Orientation.Horizontal, reverseDirection = rtl,
          onDragStarted = {
            pager.stopScroll()
            position = pager.currentPage + pager.currentPageOffsetFraction
          }, onDragStopped = { speed ->
            val coast = (speed * .09f / spacing).coerceIn(-.6f, .6f)
            switch((position - coast).roundToInt())
          })) {
        SoundEffectOnInteraction(enabled = false) {
          channels.forEachIndexed { index, group ->
            val selected by remember(pager, index) { derivedStateOf { index == pager.currentPage } }
            val title = stringResource(group.id)
            Box(Modifier.offset(x = pivot - space / 2).width(space).height(extent).graphicsLayer {
              translationX = direction * spacing * (index - pager.currentPage - pager.currentPageOffsetFraction)
            }.semantics { contentDescription = title }
              .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab) { switch(index) },
              contentAlignment = Alignment.Center) {
              Symbol(group.icon, Modifier.size(extent).graphicsLayer {
                val distance = abs(index - pager.currentPage - pager.currentPageOffsetFraction).coerceAtMost(1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = 1f - .26f * distance
                scaleX = 1.38f - .54f * distance
                scaleY = scaleX
              }, selected)
            }
          }
        }
        val span = (pivot * 2 - 8.dp).coerceAtMost(260.dp)
        Category(channels, pager, Modifier.offset(x = pivot - span / 2, y = extent).width(span))
      }
      val settle = if (motion) tween<Float>(155, easing = LinearOutSlowInEasing) else snap<Float>()
      val decay = rememberSplineBasedDecay<Float>()
      HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top,
        flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = settle)) { index ->
        val group = channels[index]
        val cursor = cursors[index]
        val scroll = cursor.scroll
        BoxWithConstraints(Modifier.fillMaxSize()) {
          val bottom = (maxHeight - if (wide) 54.dp else 70.dp).coerceAtLeast(0.dp)
          val offset = pivot - if (wide) 31.dp else 39.dp
          LazyColumn(Modifier.fillMaxSize().graphicsLayer {
            val distance = pager.currentPage - index + pager.currentPageOffsetFraction
            compositingStrategy = CompositingStrategy.ModulateAlpha
            translationX = direction * size.width * .72f * distance
            alpha = (1f - abs(distance) * 1.7f).coerceIn(0f, 1f)
          }, state = scroll,
            contentPadding = PaddingValues(start = offset, bottom = bottom),
            flingBehavior = remember(scroll, decay, settle) {
              snapFlingBehavior(SnapLayoutInfoProvider(scroll, SnapPosition.Start), decay, settle)
            }) {
            itemsIndexed(group.items) { row, entry ->
              Command(entry, cursor, row, wide, motion)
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
