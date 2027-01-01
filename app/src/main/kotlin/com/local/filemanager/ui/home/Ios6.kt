package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.icons.IosIcon
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.classicBar
import com.local.filemanager.ui.theme.classicSelection
import com.local.filemanager.ui.theme.classicTitle
import com.local.filemanager.ui.theme.face
import com.local.filemanager.ui.theme.iosBlack
import com.local.filemanager.ui.theme.pinstripe
import kotlinx.coroutines.launch

@Composable
internal fun Ios6(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  open: (HomeCategory) -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val tabs = LocalTabs.current
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val state = rememberLazyListState()
  val library = rememberLazyListState()
  val scope = rememberCoroutineScope()
  var saved by rememberSaveable { mutableStateOf(false) }
  BackHandler(saved) { saved = false }
  val disk = stats.storage
  val storage = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, if (access && disk.totalBytes > 0) stringResource(R.string.analysis_free_space,
      formatSize(disk.freeBytes)) else "") { if (access) open(HomeCategory.InternalStorage) else grant() }
  val device = listOf(storage) + links.categories.filter { it.category == HomeCategory.Downloads } + listOfNotNull(links.analysis)
  val media = links.categories.filterNot { it.category == HomeCategory.Downloads }
  val motion = LocalMotion.current
  val marks = if (access) links.sections.getValue(R.string.bookmarks) else emptyList()
  val pins = links.pinned.filter { access || it.category != null }
  val folders = if (access) links.folders else emptyList()
  val savedGroups = listOf(R.string.home_pinned to pins, R.string.bookmarks to marks, R.string.smart_folders to folders)
  val homeGroups = listOf(R.string.home_pinned to pins, R.string.categories to media, R.string.home_actions to links.actions,
    R.string.smart_folders to folders, R.string.bookmarks to marks, R.string.cat_network to links.network)
  Column(modifier.fillMaxSize().background(Color(0xff223044)).windowInsetsPadding(WindowInsets.safeDrawing)) {
    Box(Modifier.fillMaxWidth().classicBar(Style.Ios6, true, dark).heightIn(min = 45.dp).padding(horizontal = 6.dp)) {
      ButtonKey(refresh, Modifier.align(Alignment.CenterStart)) {
        if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), Modifier.size(21.dp), tint = Color.White)
      }
      Text(stringResource(if (saved) R.string.bookmarks else R.string.app_name),
        Modifier.align(Alignment.Center).padding(horizontal = 78.dp), style = classicTitle(Style.Ios6), fontSize = 20.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      Customize(links, trigger = { customize ->
        ButtonKey(customize, Modifier.align(Alignment.CenterEnd)) {
          Text(stringResource(R.string.luna_edit), color = Color.White, style = classicTitle(Style.Ios6),
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      })
    }
    Box(Modifier.fillMaxWidth().weight(1f).pinstripe(dark), contentAlignment = Alignment.TopCenter) {
      LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxHeight(), state = if (saved) library else state,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 10.dp)) {
        if (!saved) {
          item { Group(device, dark, remove) }
          item { drives() }
        }
        for ((key, group) in if (saved) savedGroups else homeGroups) if (group.isNotEmpty()) item {
          GroupTitle(key, dark)
          Group(group, dark, remove)
        }
        if (saved && savedGroups.all { it.second.isEmpty() }) item {
          GroupTitle(R.string.bookmarks, dark)
          Customize(links, trigger = { edit ->
            val custom = HomeLink(null, stringResource(R.string.home_customize), Icons.Rounded.Edit, "", open = edit)
            Group(listOf(storage, custom), dark, remove)
          })
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    Row(Modifier.fillMaxWidth().background(iosBlack).padding(2.dp)) {
      TabKey(R.string.home, Icons.Rounded.Home, !saved) {
        if (!saved) scope.launch { if (motion) state.animateScrollToItem(0) else state.scrollToItem(0) }
        saved = false
      }
      TabKey(R.string.bookmarks, Icons.Rounded.Star, saved) {
        if (saved) scope.launch { if (motion) library.animateScrollToItem(0) else library.scrollToItem(0) }
        saved = true
      }
      if (tabs != null) TabKey(R.string.tabs, Icons.Rounded.FilterNone) { tabs.visible = true }
      TabKey(R.string.search, Icons.Rounded.Search, action = if (access) search else grant)
      TabKey(R.string.settings, Icons.Rounded.Settings, action = settings)
    }
  }
}

@Composable
private fun ButtonKey(action: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val shape = RoundedCornerShape(5.dp)
  Box(modifier.widthIn(45.dp, 80.dp).heightIn(min = 46.dp)
    .clickable(source, null, role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
    Box(Modifier.heightIn(min = 30.dp).widthIn(min = 41.dp).shadow(1.dp, shape)
      .background(face(Style.Ios6, false, down, false)).border(1.dp, Color(0xff385474), shape)
      .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { content() }
  }
}

@Composable
private fun RowScope.TabKey(label: Int, icon: ImageVector, selected: Boolean = false, action: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val lit = selected || down
  val color = if (lit) Color.White else Color(0xffb5b5b5)
  val ink = if (lit) listOf(Color(0xffeefaff), Color(0xff53caff), Color(0xff038fff), Color(0xff7bdeff))
    else listOf(Color(0xffeeeeee), Color(0xffbbbbbb), Color(0xff868686))
  Column(Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).semantics { this.selected = selected }
    .clickable(source, null, role = Role.Tab, onClick = action)
    .background(if (lit) Color.White.copy(.16f) else Color.Transparent).padding(top = 3.dp, bottom = 2.dp),
    horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(29.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
      .drawWithCache {
        val light = Brush.verticalGradient(ink)
        onDrawWithContent { drawContent(); drawRect(light, blendMode = BlendMode.SrcIn) }
      }, tint = Color.White)
    Text(stringResource(label), color = color, fontSize = 10.sp, lineHeight = 14.sp,
      fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun GroupTitle(label: Int, dark: Boolean) {
  val shine = if (dark) Color.Black else Color.White
  Text(stringResource(label), Modifier.padding(start = 11.dp, bottom = 7.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(shine.copy(.88f), Offset(0f, 2f), .5f)),
    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (dark) Color(0xffb8c5d6) else Color(0xff4c566c))
}

@Composable
private fun Group(items: List<HomeLink>, dark: Boolean, remove: (String) -> Unit) {
  val edge = if (dark) Color(0xff4e5e70) else Color(0xffa4a9b0)
  val shape = RoundedCornerShape(10.dp)
  val fill = MaterialTheme.colorScheme.surface
  val ink = MaterialTheme.colorScheme.onSurface
  Column(Modifier.fillMaxWidth().padding(bottom = 20.dp).shadow(1.dp, shape).background(fill).border(.75.dp, edge, shape)) {
    items.forEachIndexed { index, item ->
      if (index > 0) HorizontalDivider(thickness = .75.dp, color = edge)
      val source = remember(item.key) { MutableInteractionSource() }
      val down by source.collectIsPressedAsState()
      val bookmark = item.key.startsWith('/')
      Row(Modifier.fillMaxWidth()
        .combinedClickable(source, null, role = Role.Button, onClick = item.open,
          onLongClickLabel = if (bookmark) stringResource(R.string.action_remove_bookmark) else null,
          onLongClick = if (bookmark) ({ remove(item.key) }) else null)
        .background(if (down) classicSelection(Style.Ios6) else SolidColor(fill))
        .heightIn(min = 48.dp).padding(start = 8.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IosIcon(item.art(), Modifier.size(29.dp))
        Spacer(Modifier.width(10.dp))
        Text(item.title, Modifier.weight(1f), color = if (down) Color.White else ink, fontWeight = FontWeight.Bold,
          fontSize = 17.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.detail.isNotEmpty() && !bookmark) Text(item.detail, Modifier.widthIn(max = 115.dp).padding(start = 6.dp),
          color = if (down) Color.White else if (dark) Color(0xffafc6ec) else Color(0xff355585), fontSize = 15.sp,
          lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp),
          tint = if (down) Color.White else ink.copy(.55f))
      }
    }
  }
}
