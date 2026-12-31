package com.local.filemanager.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import kotlin.math.sin

private val silver = Brush.linearGradient(listOf(Color(0xFFD8E1E5), Color(0xFF9AAAB1), Color(0xFF737F83),
  Color(0xFF3B4346), Color(0xFF191D20)))
private val panel = Brush.linearGradient(listOf(Color(0xE3122048), Color(0xF510152B), Color(0xE4050922)))
private val beam = Brush.horizontalGradient(0f to Color(0x053887EB), .25f to Color(0xAD2C75CC),
  .53f to Color(0xD33A75C7), 1f to Color(0x05294DB3))
private val gold = Color(0xFFFFF06A)

@Composable
internal fun Ps2Browser(
  links: List<HomeLink>,
  index: Int,
  library: Boolean,
  columns: Int,
  wide: Boolean,
  compact: Boolean,
  options: List<Ps2Option>,
  row: Int,
  select: (HomeLink) -> Unit,
  menu: (HomeLink) -> Unit,
  setRow: (Int) -> Unit,
  enter: () -> Unit,
  drives: @Composable () -> Unit,
) {
  val link = links[index]
  val detail = link.detail.takeUnless { link.key.startsWith('/') }.orEmpty()
  Column(Modifier.fillMaxSize().padding(top = if (compact) 9.dp else 25.dp).background(silver)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = if (compact) 5.dp else 14.dp),
      verticalAlignment = Alignment.Top) {
      if (library) {
        Ps2Card(Modifier.size(if (compact) 28.dp else 36.dp))
        Spacer(Modifier.width(6.dp))
      }
      Ps2Text(stringResource(if (library) R.string.ps2_browser else R.string.app_name),
        if (compact) 19 else 22, outline = true)
      Spacer(Modifier.width(16.dp))
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
        Ps2Text(link.title, if (compact) 20 else 23, gold, outline = true)
        if (detail.isNotBlank()) Ps2Text(detail, if (compact) 15 else 18, outline = true)
      }
    }
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
      when {
        options.isNotEmpty() -> OptionList(options, row, setRow, enter, drives)
        library -> SavedItems(links, index, columns, select, menu, drives)
        else -> Devices(links, index, wide, compact, select, menu)
      }
    }
  }
}

@Composable
private fun Devices(
  links: List<HomeLink>,
  index: Int,
  wide: Boolean,
  compact: Boolean,
  select: (HomeLink) -> Unit,
  hold: (HomeLink) -> Unit,
) {
  val fold = LocalFold.current
  val phase = ps2Phase()
  BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val split = !wide && !compact && links.size == 3 && maxHeight >= 225.dp
    val slots = if (split) 2 else links.size
    val gap = fold?.gap ?: 0.dp
    val extent = minOf((maxWidth - gap) / slots, 222.dp)
    val available = (maxHeight - gap) / (if (split) 2 else 1)
    val cell = minOf(extent, available).coerceAtLeast(36.dp)
    val lift = minOf((maxHeight - cell).coerceAtLeast(0.dp) * .22f, 27.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      for ((group, devices) in links.chunked(slots).withIndex()) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          for ((slot, item) in devices.withIndex()) {
            val active = links[index] == item
            if (slot == 1 && fold?.vertical == true) Spacer(Modifier.width(gap))
            val track = item.category == HomeCategory.Audio
            val hit = Modifier.width(extent).height(cell)
            val pad = if (track) .89f else .83f
            Device(item, active, phase, hit, select, hold) {
              val icon = Modifier.size((cell * pad).coerceAtLeast(30.dp))
                .ps2Light(active, phase).graphicsLayer {
                  val s = phase.value * 6.2831855f
                  cameraDistance = 18f * density
                  rotationX = if (track) 42f + sin(s * 13f) * 4f else 25f + sin(s * 11f) * 7f
                  rotationY = if (track) -3f else (if (slot == 0) -8f else 8f) + sin(s * 8f) * 6f
                  translationY = (if (active) 3.dp else 1.dp).toPx() * sin(s * 19f + slot)
                }
              if (track) Ps2Disc(icon) else Ps2Card(icon)
            }
          }
        }
        if (group == 0 && split) Spacer(Modifier.height(gap))
      }
      if (!split) Spacer(Modifier.height(lift))
    }
  }
}

@Composable
private fun Device(
  link: HomeLink,
  active: Boolean,
  phase: State<Float>,
  modifier: Modifier,
  select: (HomeLink) -> Unit,
  hold: (HomeLink) -> Unit,
  icon: @Composable () -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val scale = animateFloatAsState(if (down) .86f else if (active) 1.07f else .96f,
    if (LocalMotion.current) spring(.74f, 420f) else snap(), label = "card")
  Column(modifier.onFocusChanged { if (it.isFocused) select(link) }.semantics { selected = active }
    .combinedClickable(source, null, role = Role.Button, onClickLabel = stringResource(R.string.ps2_enter),
      onLongClickLabel = stringResource(R.string.more_options), onLongClick = { hold(link) }) {
      select(link)
      link.open()
    }, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
      scaleX = scale.value
      scaleY = scale.value
      if (active) translationY = -1.dp.toPx() * sin(phase.value * 6.2831855f * 18f)
    }, contentAlignment = Alignment.Center) { icon() }
    Ps2Text(link.title, 17, if (active) gold else Color(0xFFEAF1FF), Modifier.padding(horizontal = 4.dp), outline = true)
  }
}

@Composable
private fun SavedItems(
  links: List<HomeLink>,
  index: Int,
  columns: Int,
  select: (HomeLink) -> Unit,
  menu: (HomeLink) -> Unit,
  drives: @Composable () -> Unit,
) {
  val grid = rememberLazyGridState()
  val motion = LocalMotion.current
  val phase = ps2Phase()
  LaunchedEffect(index, columns) {
    val info = grid.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null || item.offset.y < 0 || item.offset.y + item.size.height > info.viewportEndOffset) {
      if (motion) grid.animateScrollToItem(index) else grid.scrollToItem(index)
    }
  }
  LazyVerticalGrid(GridCells.Fixed(columns), Modifier.widthIn(max = 920.dp).fillMaxHeight(), state = grid,
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    itemsIndexed(links, key = { _, link -> link.key }) { i, link ->
      val active = index == i
      Device(link, active, phase, Modifier.height(if (columns >= 5) 97.dp else 113.dp), select, menu) {
        val icon = Modifier.size(if (columns >= 5) 63.dp else 75.dp).ps2Light(active, phase).graphicsLayer {
          if (active) rotationY = 22f * sin(phase.value * 6.2831855f * 15f)
        }
        when (link.category) {
          HomeCategory.InternalStorage -> Ps2Card(icon)
          HomeCategory.Audio -> Ps2Disc(icon.graphicsLayer { rotationX = 36f })
          else -> Image(painterResource(walkmanArt(link.art()) ?: R.drawable.walk29_folder), null, icon)
        }
      }
    }
    item(span = { GridItemSpan(maxLineSpan) }) { drives() }
  }
}

@Composable
private fun OptionList(
  options: List<Ps2Option>,
  row: Int,
  setRow: (Int) -> Unit,
  enter: () -> Unit,
  drives: @Composable () -> Unit,
) {
  val scroll = rememberLazyListState()
  LaunchedEffect(row) {
    val item = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
    if (item == null || item.offset < 0 || item.offset + item.size > scroll.layoutInfo.viewportEndOffset) {
      scroll.scrollToItem(row.coerceIn(options.indices))
    }
  }
  Box(Modifier.fillMaxSize().background(panel), contentAlignment = Alignment.Center) {
    LazyColumn(Modifier.widthIn(max = 620.dp).fillMaxWidth(), state = scroll, contentPadding = PaddingValues(vertical = 8.dp)) {
      itemsIndexed(options) { i, item ->
        val active = i == row
        val highlight = if (active) Modifier.background(beam) else Modifier
        Box(Modifier.fillMaxWidth().then(highlight).onFocusChanged { if (it.isFocused) setRow(i) }
          .semantics { selected = active }.clickable(role = Role.Button) {
            setRow(i)
            enter()
          }.heightIn(min = 49.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
          Ps2Text(item.name, 22, if (active) Color.White else Color(0xFFD0DAF4), glow = active)
        }
      }
      item { drives() }
    }
  }
}
