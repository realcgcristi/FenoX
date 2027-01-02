package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import java.util.Calendar
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalMotion
import kotlinx.coroutines.launch
import kotlin.math.*

@Composable
internal fun Arena(s: Places) {
  val tabs = listOf(R.string.luna_folders, R.string.luna_places, R.string.blades_media, R.string.transfers)
  val symbols = listOf("folder", "drive", "music", "history")
  val state = rememberPagerState { tabs.size }
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  val recent = deliveries(s).filter { row ->
    val file = row.file ?: return@filter false
    !file.isDirectory && when (fileKindFor(file.name)) {
      FileKind.Image, FileKind.Video, FileKind.Audio -> true
      else -> false
    }
  }
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val threshold = with(LocalDensity.current) { 38.dp.toPx() }
  var travel by remember { mutableFloatStateOf(0f) }
  val drag = rememberDraggableState { amount -> travel += amount }
  fun turn(target: Int) {
    val page = target.mod(tabs.size)
    scope.launch {
      if (motion) state.animateScrollToPage(page)
      else state.scrollToPage(page)
    }
  }
  BackHandler(state.currentPage != 0) { turn(0) }
  Column(Modifier.fillMaxSize().background(Color(0xff17171a))) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff404045), Color(0xff121215))))
      .draggable(drag, Orientation.Horizontal, onDragStarted = { travel = 0f }, onDragStopped = { speed ->
        val delta = if (abs(travel) > threshold) travel else if (abs(speed) > 560f) speed else 0f
        if (delta != 0f) turn(state.currentPage + (if ((delta > 0) == rtl) 1 else -1))
      }).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton({ turn(state.currentPage - 1) }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.player_previous)) }
      Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(tabs[state.currentPage]), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          repeat(4) { i ->
            Box(Modifier.size(6.dp).background(if (state.currentPage == i) s.p.accent else Color.White.copy(.65f), CircleShape))
          }
        }
      }
      IconButton({ turn(state.currentPage + 1) }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.player_next)) }
    }
    HorizontalPager(state, Modifier.weight(1f).fillMaxWidth().clipToBounds(), userScrollEnabled = false) { page ->
      BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
        if (motion) {
          val shift = (page - state.currentPage - state.currentPageOffsetFraction) * if (rtl) -1 else 1
          val offset = shift.coerceIn(-1f, 1f)
          transformOrigin = TransformOrigin(if (offset < 0f) 1f else 0f, .5f)
          rotationY = offset * 84f
          cameraDistance = 13f * density
          alpha = 1f - .5f * abs(offset)
        }
      }.background(Brush.verticalGradient(listOf(Color(0xff19191e), Color(0xff4c4e55), Color(0xff939397), Color(0xff45454d))))) {
        when (page) {
          0 -> {
            val entries = (s.list + s.desk.places + s.desk.search + s.desk.prefs).unique()
            val cols = (maxWidth / 85.dp).toInt().coerceIn(3, 7)
            LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize(),
              contentPadding = PaddingValues(11.dp, 11.dp, 11.dp, 14.dp),
              verticalArrangement = Arrangement.spacedBy(5.dp)) {
              item(span = { GridItemSpan(maxLineSpan) }) { Dashboard(s) }
              items(entries) { item ->
                Column(Modifier.combinedClickable(role = Role.Button, onClick = item.run, onLongClick = { s.options(item) })
                  .padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                  StudioIcon(s.style, item.picture, Modifier.size(53.dp))
                  Text(item.label, Modifier.padding(top = 7.dp).background(Color(0x9a000000), RoundedCornerShape(4.dp))
                    .padding(5.dp, 2.dp), fontSize = 12.sp, maxLines = 3,
                    textAlign = TextAlign.Center, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
          1 -> LazyColumn(Modifier.fillMaxSize()) {
            item { Reel(s, (listOf(s.desk.storage) + s.desk.pins + s.desk.windows + s.desk.groups[R.string.cat_network].orEmpty()).distinct()) }
            item { s.drives() }
            items((s.desk.windows + s.desk.tabs + s.desk.places).distinct()) { link ->
              Place(s, link, Modifier.background(Color(0xaa151519)))
            }
          }
          2 -> {
            val media = (s.desk.quick + s.desk.pins).filter { it.picture in setOf("music", "pictures", "movies") }
            LazyColumn(Modifier.fillMaxSize()) {
              item { Reel(s, (recent + media).ifEmpty { listOf(s.desk.storage) }) }
              items((media + recent).distinct()) { link -> Place(s, link, Modifier.background(Color(0xaa151519))) }
            }
          }
          3 -> Pins(s, null)
        }
      }
    }
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color(0xffc7c7c7), .03f to Color(0xff717174),
      .55f to Color(0xff39393b), 1f to Color(0xff202022))).padding(vertical = 3.dp),
      horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
      for (i in tabs.indices) {
        val active = state.currentPage == i
        val label = stringResource(tabs[i])
        Box(Modifier.size(53.dp).semantics { selected = active; contentDescription = label }
          .clickable(role = Role.Tab) { turn(i) }.padding(7.dp), contentAlignment = Alignment.Center) {
          Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xffbebec0),
            .48f to Color(0xff85858a), .50f to Color(0xff616166), 1f to Color(0xff999999)), RoundedCornerShape(6.dp))
            .border(1.dp, Color.White.copy(if (active) .88f else .43f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center) {
            Icon(com.local.filemanager.ui.icons.glyph(symbols[i], false), null, Modifier.size(27.dp), tint = Color.White)
          }
          if (active) Box(Modifier.align(Alignment.BottomCenter).offset(y = 7.dp)
            .size(31.dp, 3.dp).background(s.p.accent, CircleShape))
        }
      }
      IconButton(s.menu) { Icon(Icons.Rounded.Apps, stringResource(R.string.menu)) }
    }
  }
}

@Composable
private fun Reel(s: Places, items: List<DeskItem>) {
  if (items.isEmpty()) return
  val pages = rememberPagerState { items.size }
  val motion = LocalMotion.current
  val scope = rememberCoroutineScope()
  BoxWithConstraints(Modifier.fillMaxWidth().height(222.dp)
    .background(Brush.verticalGradient(listOf(Color(0xff16161c), Color(0xff363844), Color(0xff151619))))) {
    val width = minOf(135.dp, maxWidth * .4f)
    val pad = (maxWidth - width) / 2
    HorizontalPager(pages, Modifier.fillMaxSize().padding(bottom = 30.dp),
      contentPadding = PaddingValues(horizontal = pad), pageSize = PageSize.Fixed(width), beyondViewportPageCount = 1) { n ->
      val item = items.getOrNull(n) ?: return@HorizontalPager
      val file = item.file
      Column(Modifier.fillMaxWidth().graphicsLayer {
        val shift = (n - pages.currentPage - pages.currentPageOffsetFraction).coerceIn(-1f, 1f)
        if (motion) {
          rotationY = -shift * 46
          cameraDistance = 10f * density
          scaleX = 1f - abs(shift) * .17f
          scaleY = scaleX
        }
        alpha = 1f - abs(shift) * .34f
      }.combinedClickable(onClick = {
        if (n == pages.currentPage) item.run() else scope.launch {
          if (n >= pages.pageCount) return@launch
          if (motion) pages.animateScrollToPage(n) else pages.scrollToPage(n)
        }
      }, onLongClick = { s.options(item) }), horizontalAlignment = Alignment.CenterHorizontally) {
        val art = @Composable {
          if (file != null && !file.isDirectory) Thumbnail(file, Modifier.size(width))
          else StudioIcon(Style.Arena, item.picture, Modifier.size(width))
        }
        art()
        Box(Modifier.padding(top = 3.dp).height(28.dp).clipToBounds()) {
          Box(Modifier.requiredHeight(width).graphicsLayer { scaleY = -1f; alpha = .3f }) { art() }
          Spacer(Modifier.size(width, 28.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xff16161b)))))
        }
      }
    }
    Text(items.getOrNull(pages.currentPage)?.label.orEmpty(), Modifier.align(Alignment.BottomCenter).padding(10.dp),
      color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Dashboard(s: Places) {
  val time = clock(true)
  val calendar = remember(time) { Calendar.getInstance() }
  Row(Modifier.fillMaxWidth().padding(6.dp).clickable(onClick = s.desk.storage.run),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
    Canvas(Modifier.size(91.dp).shadow(4.dp, CircleShape)) {
      val r = size.minDimension / 2f
      drawCircle(Brush.sweepGradient(listOf(Color.White, Color.DarkGray, Color.White, Color.Gray, Color.White)))
      drawCircle(Color.DarkGray, r * .94f)
      drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xffdddde0))), r * .91f)
      drawCircle(Color.White, r * .84f, style = Stroke(1.dp.toPx()))
      fun point(angle: Float, radius: Float): Offset {
        val t = ((angle / 60) * 2 * PI).toFloat()
        return center + Offset(sin(t), -cos(t)) * (radius * r)
      }
      repeat(60) { i ->
        val major = i % 5 == 0
        drawLine(if (major) Color.Black else Color.Gray, point(i.toFloat(), if (major) .71f else .81f),
          point(i.toFloat(), .86f), if (major) 1.75.dp.toPx() else .5.dp.toPx())
      }
      val m = calendar.get(Calendar.MINUTE).toFloat()
      val hour = calendar.get(Calendar.HOUR) * 5 + m / 12
      drawLine(Color.Black, point(hour, -.11f), point(hour, .49f), 3.dp.toPx(), StrokeCap.Round)
      drawLine(Color.Black, point(m, -.16f), point(m, .76f), 1.8.dp.toPx(), StrokeCap.Round)
      drawCircle(Color(0xffbd221d), 2.dp.toPx())
      drawOval(Brush.verticalGradient(listOf(Color.White.copy(.65f), Color.Transparent)), Offset(r * .27f, r * .1f), Size(1.46f * r, .8f * r))
    }
    Column(Modifier.widthIn(max = 207.dp).padding(start = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(time.substringBefore('\n'), fontSize = 25.sp, color = Color.White, maxLines = 1)
      Text(time.substringAfter('\n'), fontSize = 14.sp, color = Color.White, maxLines = 1)
      Text(s.desk.storage.note.ifBlank { s.desk.storage.label }, Modifier.padding(top = 5.dp).background(
        Brush.verticalGradient(listOf(Color.White, Color(0xffbababe))), RoundedCornerShape(4.dp))
        .padding(9.dp, 3.dp), color = Color.Black, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}
