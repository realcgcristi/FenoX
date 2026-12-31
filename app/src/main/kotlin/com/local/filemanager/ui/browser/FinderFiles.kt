package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.cover
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.bezel
import com.local.filemanager.ui.theme.LocalMotion
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private fun shine(top: Color, bottom: Color) = Brush.verticalGradient(listOf(top, bottom))

@Composable
internal fun FinderDock(content: @Composable RowScope.() -> Unit) {
  AquaBar(Modifier.navigationBarsPadding()) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content)
  }
}

@Composable
private fun Segments(content: @Composable RowScope.() -> Unit) {
  Box(contentAlignment = Alignment.Center) {
    Box(Modifier.matchParentSize().padding(vertical = 8.dp).bezel())
    Row(verticalAlignment = Alignment.CenterVertically, content = content)
  }
}

@Composable
private fun Segment(
  label: String,
  action: (() -> Unit)?,
  active: Boolean? = null,
  first: Boolean = false,
  icon: @Composable () -> Unit,
) {
  val selected = active == true
  Box(Modifier.size(48.dp).semantics {
    contentDescription = label
    if (active != null) this.selected = active
  }.clickable(action != null, role = Role.Button) { action?.invoke() }, contentAlignment = Alignment.Center) {
    if (!first) Box(Modifier.align(Alignment.CenterStart).size(1.dp, 30.dp).background(Color.Black.copy(.34f)))
    if (selected) Box(Modifier.fillMaxWidth().height(32.dp).bezel(pressed = true))
    val ink = if (selected || AquaNight) Color.White else Color(0xff292929)
    CompositionLocalProvider(LocalContentColor provides ink.copy(if (action == null) .31f else 1f), content = icon)
  }
}

@Composable
internal fun FinderToolbar(
  back: () -> Unit,
  next: (() -> Unit)?,
  grid: Boolean,
  covers: Boolean,
  search: () -> Unit,
  view: (Boolean, Boolean) -> Unit,
) {
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
  AquaBar {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val scroll = if (maxWidth < 320.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier
      val room = (maxWidth - 272.dp).coerceIn(48.dp, 300.dp)
      val compact = room < 86.dp * LocalDensity.current.fontScale
      Row(Modifier.fillMaxWidth().then(scroll).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Segments {
          Segment(stringResource(R.string.folder_previous), back, first = true) {
            Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(28.dp).graphicsLayer { rotationZ = direction * 90f })
          }
          Segment(stringResource(R.string.folder_next), next) {
            Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(28.dp).graphicsLayer { rotationZ = direction * -90f })
          }
        }
        Segments {
          Segment(stringResource(R.string.grid_view), { view(true, false) }, grid, first = true) {
            Icon(Icons.Filled.GridView, null, Modifier.size(19.dp))
          }
          Segment(stringResource(R.string.list_view), { view(false, false) }, !grid && !covers) {
            Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(23.dp))
          }
          Segment("Cover Flow", { view(false, true) }, !grid && covers) {
            Icon(Icons.Filled.ViewCarousel, null, Modifier.size(24.dp))
          }
        }
        val label = stringResource(R.string.search)
        Box(Modifier.width(room).height(48.dp).clickable(role = Role.Button, onClick = search),
          contentAlignment = Alignment.CenterStart) {
          Row(Modifier.fillMaxWidth().height(32.dp).clip(CircleShape)
            .background(if (AquaNight) Color(0xff252525) else Color.White)
            .border(1.dp, Color.Black.copy(.45f), CircleShape).padding(horizontal = 8.dp),
            horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, if (compact) label else null, Modifier.size(18.dp))
            if (!compact) Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
internal fun FinderPath(state: BrowserUiState, modifier: Modifier, home: () -> Unit, open: (String) -> Unit) {
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val turn = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -90f else 90f
  Row(modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
    val label = stringResource(R.string.home)
    Box(Modifier.size(48.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = home),
      contentAlignment = Alignment.Center) { AquaIcon("drive", Modifier.size(28.dp)) }
    @Composable
    fun part(name: String, path: String, folder: Boolean) {
      Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(17.dp).graphicsLayer { rotationZ = turn })
      val link = if (state.path == path) Modifier else Modifier.clickable(role = Role.Button) { open(path) }
      Row(link.heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (folder) AquaIcon("folder", Modifier.size(20.dp))
        Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
      }
    }
    part(stringResource(R.string.internal_storage), Environment.getExternalStorageDirectory().path, false)
    for (segment in state.segments) part(segment.name, segment.path, true)
  }
}

@Composable
internal fun FinderHead(state: BrowserUiState, columns: AeroColumns, enabled: Boolean, change: (SortOption) -> Unit) {
  val metal = if (AquaNight) shine(Color(0xff525252), Color(0xff363636)) else shine(Color(0xfffdfdfd), Color(0xffd5d5d5))
  val blue = if (AquaNight) shine(Color(0xff377eac), Color(0xff285071)) else shine(Color(0xffe6f4ff), Color(0xff8fc2eb))
  Row(Modifier.fillMaxWidth().background(metal), verticalAlignment = Alignment.CenterVertically) {
    @Composable
    fun field(label: Int, first: SortOption, other: SortOption, modifier: Modifier) {
      val active = !state.added && (state.sort == first || state.sort == other)
      val description = stringResource(sortLabelRes(state.sort))
      Row(modifier.background(if (active) blue else metal).heightIn(min = 34.dp).semantics {
        heading()
        if (active) stateDescription = description
      }.clickable(enabled, role = Role.Button) { change(if (active && state.sort == first) other else first) }
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
          textAlign = if (label == R.string.properties_size) TextAlign.End else TextAlign.Start,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) {
          val ascending = state.sort == SortOption.NameAsc || state.sort == SortOption.SizeSmallest || state.sort == SortOption.DateOldest
          Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(16.dp).graphicsLayer { rotationZ = if (ascending) 180f else 0f })
        }
      }
    }
    field(R.string.batch_name, SortOption.NameAsc, SortOption.NameDesc, Modifier.weight(1f))
    if (columns.date > 0.dp) {
      VerticalDivider(Modifier.height(32.dp), color = Color.Black.copy(.22f))
      field(R.string.properties_modified, SortOption.DateNewest, SortOption.DateOldest, Modifier.width(columns.date))
    }
    if (columns.size > 0.dp) {
      VerticalDivider(Modifier.height(32.dp), color = Color.Black.copy(.22f))
      field(R.string.properties_size, SortOption.SizeLargest, SortOption.SizeSmallest, Modifier.width(columns.size))
    }
  }
  HorizontalDivider(color = Color.Black.copy(.28f))
}

@Composable
internal fun finderSurface(grid: Boolean, striped: Boolean, selected: Boolean): Modifier {
  val base = if (grid) Modifier.padding(4.dp).clip(RoundedCornerShape(6.dp)) else Modifier
  return when {
    selected -> base.background(shine(Color(0xff3473ce), Color(0xff1a59b8)))
    striped && !grid -> base.background(if (AquaNight) Color(0xff303641) else Color(0xffedf3fe))
    else -> base
  }
}

@Composable
internal fun FinderRow(
  columns: AeroColumns,
  modifier: Modifier,
  wide: Boolean,
  date: Long,
  size: String?,
  selecting: Boolean,
  selected: Boolean,
  visual: @Composable () -> Unit,
  caption: @Composable (Modifier) -> Unit,
  check: @Composable () -> Unit,
) {
  val inks = MaterialTheme.colorScheme
  val ink = if (selected) Color.White else inks.onSurfaceVariant
  val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
  Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    if (selecting) Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) { check() }
    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { visual() }
    caption(Modifier.weight(1f).padding(end = 6.dp, top = 3.dp, bottom = 3.dp))
    if (columns.date > 0.dp) {
      val locale = LocalResources.current.configuration.locales[0]
      val stamp = remember(date, locale, wide) {
        val format = if (wide) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
          else DateFormat.getDateInstance(DateFormat.SHORT, locale)
        format.format(Date(date))
      }
      Text(stamp, Modifier.width(columns.date + 1.dp).padding(horizontal = 8.dp), style = style, color = ink,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (columns.size > 0.dp) Text(size.orEmpty(), Modifier.width(columns.size + 1.dp).padding(end = 8.dp),
      style = style, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
  }
}

internal suspend fun PagerState.focus(index: Int, motion: Boolean) {
  if (motion) animateScrollToPage(index) else scrollToPage(index)
}

@Composable
private fun Artwork(entry: FileEntry, side: Dp) {
  if (entry.isDirectory) {
    FolderRowIcon(Modifier.fillMaxSize(), badgeFor(entry.name))
    return
  }
  val kind = remember(entry.name) { fileKindFor(entry.name) }
  val type = cover(entry.name, kind)
  val context = LocalContext.current
  val px = with(LocalDensity.current) { side.roundToPx().coerceIn(1, 512) }
  val key = ThumbnailLoader.cacheKey(entry, px)
  val bitmap by produceState(ThumbnailLoader.cached(key), key) {
    value = type?.let { ThumbnailLoader.cached(key) ?: ThumbnailLoader.load(context, entry, px, it) }
  }
  val image = bitmap
  if (image == null) {
    FileRowIcon(Modifier.fillMaxSize(), kind)
  } else {
    val aspect = image.width.toFloat() / image.height
    val frame = if (aspect >= 1f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()
    Image(image, null, frame.aspectRatio(aspect).border(1.dp, Color.White.copy(.66f)))
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Scrubber(pager: PagerState, page: Int, last: Int, enabled: Boolean) {
  val scope = rememberCoroutineScope()
  val slider = key(last) { rememberSliderState(page.toFloat(), 0, 0f..last.toFloat()) }
  LaunchedEffect(page, slider) { slider.value = page.toFloat() }
  Slider(
    state = slider,
    enabled = enabled,
    onValueChange = { value ->
      slider.value = value
      val target = value.roundToInt()
      if (target != pager.currentPage) scope.launch { pager.scrollToPage(target) }
    },
    modifier = Modifier.fillMaxWidth(.77f).height(28.dp).semantics { contentDescription = "Cover Flow" },
    thumb = {
      Box(Modifier.size(32.dp, 9.dp).background(shine(Color(0xfff2f2f2), Color(0xff959595)), CircleShape))
    },
    track = {
      Box(Modifier.fillMaxWidth().height(9.dp).background(Color.Black.copy(.58f), CircleShape)
        .border(1.dp, Color.White.copy(.38f), CircleShape))
    },
  )
}

@Composable
internal fun FinderFlow(
  entries: List<FileEntry>,
  pager: PagerState,
  list: LazyGridState,
  header: Int,
  enabled: Boolean,
  open: (FileEntry) -> Unit,
) {
  val motion = LocalMotion.current
  val scope = rememberCoroutineScope()
  val page = pager.currentPage.coerceIn(entries.indices)
  LaunchedEffect(pager, list, header) {
    snapshotFlow { list.firstVisibleItemIndex }.collectLatest { index ->
      val rows = list.layoutInfo.visibleItemsInfo
      val outside = rows.isNotEmpty() && rows.none { it.index == pager.currentPage + header }
      if (!pager.isScrollInProgress && pager.pageCount > 0 && (list.isScrollInProgress || outside)) {
        pager.scrollToPage((index - header).coerceIn(0, pager.pageCount - 1))
      }
    }
  }
  LaunchedEffect(pager, list, header) {
    snapshotFlow { pager.currentPage }.collectLatest { current ->
      val layout = list.layoutInfo
      val row = layout.visibleItemsInfo.firstOrNull { it.index == current + header }
      if (!list.isScrollInProgress && (row == null || row.offset.y < layout.viewportStartOffset ||
        row.offset.y + row.size.height > layout.viewportEndOffset)) {
        list.scrollToItem(current + header)
      }
    }
  }
  val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
  BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(.46f)
    .background(shine(Color(0xff090909), Color(0xff262626)))) {
    val labels = maxHeight > 115.dp
    val slider = maxHeight >= 189.dp && entries.size > 1
    val reserve = if (slider) 62.dp else if (labels) 40.dp else 12.dp
    val side = minOf((maxHeight - reserve).coerceAtLeast(1.dp), maxWidth * .50f)
    val top = ((maxHeight - side - reserve) * .5f).coerceAtLeast(0.dp) + 6.dp
    val strip = minOf(maxWidth, side * 4f)
    HorizontalPager(
      state = pager, modifier = Modifier.width(strip).fillMaxHeight().align(Alignment.Center), userScrollEnabled = enabled,
      pageSize = PageSize.Fixed(side), pageSpacing = side * -.58f, beyondViewportPageCount = 1,
      contentPadding = PaddingValues(horizontal = (strip - side) / 2),
      key = { entries[it].path },
    ) { index ->
      val entry = entries[index]
      val action = if (entry.isDirectory) entry.name else stringResource(R.string.quick_look) + " · " + entry.name
      Box(Modifier.fillMaxSize().zIndex(-abs(page - index).toFloat()).graphicsLayer {
        val offset = if (motion) pager.currentPageOffsetFraction else 0f
        val delta = (pager.currentPage - index + offset) * direction
        val lean = delta.coerceIn(-1f, 1f)
        cameraDistance = 5f * size.width
        translationX = -lean * size.width * .42f
        rotationY = 56f * lean
        scaleX = 1f - .16f * abs(lean)
        scaleY = scaleX
        alpha = (1.15f - .31f * abs(delta)).coerceIn(.14f, 1f)
      }.padding(top = top), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.size(side).semantics {
          contentDescription = if (page == index) action else entry.name
          selected = page == index
        }.clickable(enabled, role = Role.Button) {
          if (index == pager.currentPage) open(entry)
          else scope.launch { pager.focus(index, motion) }
        }.drawWithContent {
          drawContent()
          translate(top = size.height * 2f + 2.dp.toPx()) {
            scale(1f, -1f, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
          }
        }, contentAlignment = Alignment.BottomCenter) { Artwork(entry, side) }
      }
    }
    Box(Modifier.fillMaxSize().padding(top = side + top)
      .background(shine(Color.Black.copy(.62f), Color(0xff1a1a1a))))
    if (labels) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = if (slider) 2.dp else 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Text(entries[page].name, Modifier.padding(horizontal = 16.dp), color = Color.White,
        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      if (slider) Scrubber(pager, page, entries.lastIndex, enabled)
    }
  }
}
