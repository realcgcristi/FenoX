package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.StudioIcon
import kotlinx.coroutines.launch

private val chrome = Color(0xffbebebe)
private val paper = Color(0xffdddddd)
private val shadow = Color(0xff979797)

@Composable
internal fun RiscButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, action: () -> Unit) {
  Box(modifier.background(chrome).border(1.dp, Color.Black).clickable(role = Role.Button, onClick = action)
    .size(38.dp), contentAlignment = Alignment.Center) {
    Icon(icon, label, Modifier.size(22.dp), tint = Color.Black)
  }
}

@Composable
internal fun RiscTitle(
  title: String, close: () -> Unit, behind: (() -> Unit)? = null, maximize: (() -> Unit)? = null, expanded: Boolean = false,
) {
  Row(Modifier.fillMaxWidth().background(chrome).border(1.dp, Color.Black), verticalAlignment = Alignment.CenterVertically) {
    if (behind != null) RiscButton(Icons.Rounded.FilterNone, stringResource(R.string.tabs), action = behind)
    RiscButton(Icons.Rounded.Close, stringResource(R.string.properties_close), action = close)
    Text(title, Modifier.padding(horizontal = 4.dp).weight(1f), color = Color.Black, textAlign = TextAlign.Center,
      fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 15.sp, overflow = TextOverflow.MiddleEllipsis)
    if (maximize != null) RiscButton(if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
      stringResource(if (expanded) R.string.preview_collapse else R.string.preview_expand), action = maximize)
  }
}

@Composable
internal fun Filer(s: Places) {
  val desk = s.desk
  val clock = clock()
  var window by rememberSaveable { mutableIntStateOf(0) }
  var expanded by rememberSaveable { mutableStateOf(false) }
  val groups = s.sections.filterKeys { it != R.string.glass_device }
  val tools = desk.windows + desk.tabs + listOf(desk.search, desk.prefs, desk.customize, desk.refresh)
  val rows = if (window == R.string.tabs) tools else groups[window] ?: s.all
  val state = rememberLazyGridState()
  val scope = rememberCoroutineScope()
  fun show(id: Int) {
    window = id
    scope.launch { state.scrollToItem(0) }
  }
  fun close() { show(if (window == 0) -1 else 0) }
  fun scroll(direction: Int) {
    val page = (state.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
    val next = (state.firstVisibleItemIndex + direction * page).coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    scope.launch { state.animateScrollToItem(next) }
  }
  BackHandler(window != 0 || expanded) {
    if (expanded) expanded = false else show(0)
  }
  Column(Modifier.fillMaxSize().background(Color(0xff767676))) {
    Box(Modifier.weight(1f).fillMaxWidth().padding(if (expanded) 0.dp else 10.dp)) {
      if (window >= 0) {
        Column(Modifier.fillMaxSize().background(paper).border(1.dp, Color.Black)) {
          val path = if (window == 0) "ADFS::FenoX.$" else "FenoX:$." + stringResource(window)
          RiscTitle(path, ::close, { show(if (window == R.string.tabs) 0 else R.string.tabs) }, { expanded = !expanded }, expanded)
          Row(Modifier.weight(1f)) {
            LazyVerticalGrid(GridCells.Adaptive(86.dp), Modifier.weight(1f), state = state, contentPadding = PaddingValues(5.dp)) {
              items(rows) { item -> FilerIcon(s, item, Modifier.heightIn(min = 88.dp)) }
              if (window == 0) item(span = { GridItemSpan(maxLineSpan) }) { s.drives() }
            }
            Column(Modifier.fillMaxHeight().width(34.dp).background(shadow).border(1.dp, Color.Black)) {
              RiscButton(Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up)) { scroll(-1) }
              Canvas(Modifier.weight(1f).fillMaxWidth().padding(3.dp)) {
                val visible = state.layoutInfo.visibleItemsInfo.size.toFloat().coerceAtLeast(1f)
                val total = rows.size.toFloat().coerceAtLeast(visible)
                val travel = (size.height * visible / total).coerceIn(0f, size.height)
                val edge = size.height - travel
                val y = (edge * state.firstVisibleItemIndex / maxOf(total - visible, 1f)).coerceIn(0f, edge)
                drawRect(Color.Black, Offset(0f, y), Size(size.width, travel))
                drawRect(paper, Offset(1.dp.toPx(), y + 1.dp.toPx()), Size(size.width - 2.dp.toPx(), (travel - 2.dp.toPx()).coerceAtLeast(0f)))
              }
              RiscButton(Icons.Rounded.ArrowDownward, stringResource(R.string.preview_expand)) { scroll(1) }
            }
          }
        }
      } else {
        LazyVerticalGrid(GridCells.Adaptive(95.dp), Modifier.fillMaxSize()) {
          items(groups.keys.toList()) { id ->
            FilerIcon(s, DeskItem(stringResource(id), "folder") { show(id) }, Modifier, Color.White)
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth().background(paper).border(1.dp, Color.Black).padding(2.dp),
      verticalAlignment = Alignment.CenterVertically) {
      BoxWithConstraints(Modifier.weight(1f)) {
        val width = (maxWidth - 24.dp).coerceAtLeast(64.dp)
        val cell = width / (width.value / 64f).toInt().coerceAtLeast(1)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
          val root = DeskItem("FenoX", "folder") { show(0) }
          val apps = DeskItem(stringResource(R.string.tabs), "apps") { show(R.string.tabs) }
          for (item in (listOf(desk.storage, root, apps) + desk.windows + desk.pins.take(4)).unique()) {
            FilerIcon(s, item, Modifier.width(if (item.picture == "drive") cell + 24.dp else cell), bar = true)
          }
          Text(clock, Modifier.background(Color.White).border(2.dp, Color(0xff0070bc)).padding(4.dp), color = Color.Black)
          FilerIcon(s, desk.search, Modifier.width(65.dp), bar = true)
        }
      }
      FilerIcon(s, desk.prefs, Modifier.width(76.dp), bar = true)
      Box(Modifier.size(46.dp).clickable(onClickLabel = stringResource(R.string.menu), onClick = s.menu), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(28.dp)) {
          val values = listOf(0xff111111,0xff444444,0xff888888,0xffaaaaaa,0xff0000ee,0xffffee00,0xff00994b,0xffed2525)
          values.forEachIndexed { index, color ->
            val w = size.width / 4f
            drawRect(Color(color), Offset(index % 4 * w, index / 4 * w * 2), Size(w, w * 2))
          }
        }
      }
    }
  }
}

@Composable
private fun FilerIcon(s: Places, item: DeskItem, modifier: Modifier, color: Color = Color.Black, bar: Boolean = false) {
  Column(modifier.combinedClickable(onClick = item.run, role = Role.Button, onLongClick = { s.options(item) })
    .padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    StudioIcon(Style.Risc, item.picture, Modifier.size(if (bar) 36.dp else 44.dp))
    Text(item.label, color = color, textAlign = TextAlign.Center, fontSize = if (bar) 11.sp else 14.sp,
      lineHeight = 16.sp, maxLines = if (bar) 1 else 3, overflow = TextOverflow.Ellipsis)
  }
}
