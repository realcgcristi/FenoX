package com.local.filemanager.ui.home

import android.system.Os
import android.system.OsConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.Trash
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

private const val drawerKey = "mobile/drawer"
private const val settingsKey = "mobile/settings"
private val gray = Color(0xff242424)
private val twilight = Brush.verticalGradient(0f to Color.Black.copy(.21f), .19f to Color.Transparent,
  .52f to Color.Transparent, 1f to Color.Black.copy(.36f))

@Composable
internal fun Mobile(
  samsung: Boolean,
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
  val store = SettingsStore.get(LocalContext.current)
  val paused by store.paused.collectAsStateWithLifecycle()
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  var drawer by rememberSaveable { mutableStateOf(false) }
  var choice by remember { mutableStateOf<HomeLink?>(null) }
  val pager = rememberPagerState(initialPage = 1) { 3 }
  val scope = rememberCoroutineScope()
  fun page(index: Int) {
    scope.launch {
      if (motion) pager.animateScrollToPage(index, animationSpec = tween(290)) else pager.scrollToPage(index)
    }
  }
  val storage = HomeLink(InternalStorage, stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Filled.Storage, "") { if (access) open(InternalStorage) else grant() }
  val lookup = HomeLink(null, stringResource(R.string.storage_search), Icons.Filled.Search, "", "mobile/search",
    if (access) search else grant)
  val preferences = HomeLink(null, stringResource(R.string.settings), Icons.Filled.Settings, "", settingsKey, settings)
  val menu = HomeLink(null, stringResource(R.string.menu), Icons.Filled.Apps, "", drawerKey) { drawer = true }
  val pinned = links.pinned.filter { access || it.category != null }
  val bookmarks = if (access) links.sections.getValue(R.string.bookmarks) else emptyList()
  val places = pinned + links.categories + links.actions + listOfNotNull(links.analysis) +
    links.network + bookmarks + if (access) links.folders else emptyList()
  val all = (listOf(storage) + places + preferences).distinctBy { it.key }
  val analysis = places.firstOrNull { it.category == StorageAnalysis } ?: storage
  val left = (listOf(storage) + places.filter { it.category == Downloads }).distinctBy { it.key }
  val favorites = (left + pinned + places.filter { it.category == Opened || it.category == Providers } +
    listOf(preferences) + places).distinctBy { it.key }.take(4)
  val dock = favorites.toMutableList().apply { add(if (samsung) size else minOf(size, 2), menu) }
  val top = (pinned + links.categories + listOf(preferences) + places).filterNot { it in dock }.distinctBy { it.key }.take(4)
  val network = (listOf(analysis) + places.filter { it.category == Providers || it.category == Remote } +
    bookmarks + links.folders.filter { access }).distinctBy { it.key }
  val actions = (links.actions + places.filter { it.category == Opened || it.category == NewFiles }).distinctBy { it.key }
  val recent = actions.firstOrNull { it.category == Opened }
  fun visit(link: HomeLink) {
    choice = null
    if (link.key != drawerKey) drawer = false
    link.open()
  }
  fun hold(link: HomeLink) { choice = link }
  ticks { pager.currentPage }
  gate(when {
    choice != null -> choice?.key
    drawer -> drawerKey
    else -> null
  })
  BackHandler(choice == null && (drawer || pager.currentPage != 1)) {
    if (drawer) drawer = false else page(1)
  }
  val fold = LocalFold.current?.takeIf { it.vertical }
  val wallpaper = if (samsung) R.drawable.touch30_dandelion else R.drawable.holo30_wallpaper
  val background = painterResource(wallpaper)
  val fade by animateFloatAsState(if (drawer) 1f else 0f, if (motion) tween(210) else snap(), label = "tray")
  Customize(links, trigger = { customize ->
    val tools = buildList {
      add(lookup)
      add(preferences)
      if (access) {
        add(HomeLink(null, stringResource(R.string.home_customize), Icons.Filled.Edit, "", "mobile/edit", customize))
        if (tabs != null) add(HomeLink(null, stringResource(R.string.tabs), Icons.Filled.Tab, "", "mobile/tabs") {
          tabs.visible = true
        })
        add(HomeLink(null, stringResource(if (refreshing) R.string.loading else R.string.refresh),
          Icons.Filled.Refresh, "", "mobile/refresh", refresh))
      }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
      val height = maxHeight
      val width = maxWidth
      val wide = width >= 545.dp && width > height || fold != null && width > 610.dp
      val compact = height < 600.dp || width < 345.dp
      val thumb = if (compact) 44.dp else if (width > 650.dp) 62.dp else 53.dp
      val split = if (fold == null) width * .46f else if (fold.rtl) width - fold.end else fold.start
      val hinge = fold?.gap ?: 8.dp
      Image(background, null, Modifier.matchParentSize().graphicsLayer {
        val x = if (motion) pager.currentPage - 1 + pager.currentPageOffsetFraction else 0f
        scaleX = 1.08f
        scaleY = 1.08f
        translationX = (if (rtl) x else -x) * size.width * .035f
      }, alignment = BiasAlignment(if (samsung) (if (rtl) .3f else -.3f) else 0f, 0f), contentScale = ContentScale.Crop)
      Box(Modifier.matchParentSize().background(twilight))
      val dockRow: @Composable () -> Unit = {
        MobileRow(samsung, dock, thumb, ::visit, ::hold, labels = samsung)
      }
      val dots: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          listOf(R.string.home_actions, R.string.home, R.string.cat_network).forEachIndexed { index, title ->
            val active = index == pager.currentPage
            val label = stringResource(title)
            Box(Modifier.size(if (samsung) 32.dp else 24.dp, 39.dp)
              .semantics { contentDescription = label; selected = active }
              .clickable(role = Role.Tab) { page(index) }, contentAlignment = Alignment.Center) {
              val w = if (active) 10.dp else if (samsung) 7.dp else 5.dp
              val shape = if (samsung) RoundedCornerShape(2.dp) else CircleShape
              Box(Modifier.size(w, if (samsung) 7.dp else w).shadow(1.dp, shape)
                .background(Color.White.copy(if (active) .98f else .52f)))
            }
          }
        }
      }
      Column(Modifier.fillMaxSize().then(if (drawer) Modifier.clearAndSetSemantics { } else Modifier).graphicsLayer {
        alpha = 1f - fade
        scaleX = 1f - .11f * fade
        scaleY = scaleX
      }, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !drawer) { index ->
          BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
            if (motion) {
              val offset = pager.currentPage - index + pager.currentPageOffsetFraction
              val progress = abs(offset).coerceIn(0f, 1f)
              alpha = 1f - progress * .45f
              if (samsung) {
                cameraDistance = size.width.coerceAtLeast(1f) * 2.8f
                rotationY = offset * if (rtl) 20f else -20f
              }
            }
          }, contentAlignment = Alignment.Center) {
            val widget: @Composable () -> Unit = {
              if (samsung) TouchWidget(stats, access, refreshing, if (access) analysis else storage,
                refresh, Modifier.widthIn(max = 436.dp).fillMaxWidth().padding(horizontal = 6.dp))
              else HoloStorage(stats, access, refreshing, if (access) analysis else storage,
                refresh, Modifier.widthIn(max = 430.dp).fillMaxWidth().padding(horizontal = 13.dp))
            }
            val shortcuts: @Composable () -> Unit = {
              MobileRow(samsung, top, thumb, ::visit, ::hold)
            }
            val query: @Composable () -> Unit = {
              MobileSearch(samsung, lookup, Modifier.fillMaxWidth().padding(horizontal = if (samsung) 7.dp else 13.dp))
            }
            val sheet: @Composable () -> Unit = {
              if (index == 0) {
                MobileList(samsung, tools + actions, ::visit, ::hold)
                if (access && !paused && launch != null && recent != null) {
                  History(store.opened, recent, launch)
                }
              } else {
                MobileList(samsung, network, ::visit, ::hold)
                if (access) drives()
              }
            }
            if (wide) {
              Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(split).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                  horizontalAlignment = Alignment.CenterHorizontally) {
                  if (index == 1) widget() else sheet()
                }
                Spacer(Modifier.width(hinge))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                  horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  query()
                  shortcuts()
                  dots()
                  dockRow()
                }
              }
            } else if (index == 1) {
              Column(Modifier.widthIn(max = 530.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight).padding(vertical = if (compact) 5.dp else 17.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                if (samsung) widget() else query()
                Spacer(Modifier.height(9.dp))
                if (samsung) query() else widget()
                Spacer(Modifier.height(9.dp))
                shortcuts()
              }
            } else Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(11.dp)
              .background(Color.Black.copy(.68f)).verticalScroll(rememberScrollState())) { sheet() }
          }
        }
        if (!wide) {
          dots()
          Box(Modifier.widthIn(max = 555.dp).padding(bottom = if (compact) 6.dp else 13.dp)) { dockRow() }
        }
      }
      AnimatedVisibility(drawer, enter = if (motion) fadeIn(tween(190)) + scaleIn(tween(210), initialScale = 1.16f)
          else EnterTransition.None,
        exit = if (motion) fadeOut(tween(150)) + scaleOut(tween(155), targetScale = 1.1f) else ExitTransition.None) {
        MobileDrawer(samsung, all, tools, ::visit, ::hold) { drawer = false }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp))
      choice?.let { link ->
        MobileDialog(samsung, link, places, tools, access, links, remove, ::visit) { choice = null }
      }
    }
  })
}

private fun HomeLink.mobileArt(samsung: Boolean): Int {
  val symbol = when (key) {
    drawerKey -> "drawer"
    settingsKey -> "settings"
    "mobile/search" -> "search"
    "mobile/tabs" -> "grid"
    "mobile/edit" -> "edit"
    "mobile/refresh" -> "refresh"
    else -> art()
  }
  return (if (samsung) touchArt(symbol) else holoArt(symbol)) ?: R.drawable.holo30_ic_doc_generic_am
}

@Composable
private fun Badge(samsung: Boolean, link: HomeLink, size: Dp) {
  MobileBadge(link.mobileArt(samsung), Modifier.size(size))
}

@Composable
private fun MobileRow(
  samsung: Boolean, items: List<HomeLink>, size: Dp, visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
  labels: Boolean = true,
) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
    items.forEach { link ->
      MobileIcon(samsung, link, size, visit, hold, labels, Modifier.weight(1f))
    }
  }
}

@Composable
private fun MobileIcon(
  samsung: Boolean, link: HomeLink, size: Dp, visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
  labels: Boolean, modifier: Modifier,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val motion = LocalMotion.current
  val ratio by animateFloatAsState(if (down) .91f else 1f, if (motion) tween(90) else snap(), label = "icon")
  val info = if (!labels) Modifier.semantics { contentDescription = link.title } else Modifier
  val line = if (samsung) Color(0xff56bdf8) else holoBlue
  Column(modifier.then(info).combinedClickable(source, null, role = Role.Button, onClick = { visit(link) },
    onLongClick = { hold(link) }).padding(horizontal = 1.dp, vertical = 3.dp).graphicsLayer {
      scaleX = ratio
      scaleY = ratio
    }.then(if (focused || down) Modifier.background(line.copy(.22f), RoundedCornerShape(4.dp)) else Modifier)
    .padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Badge(samsung, link, size)
    if (labels) Text(link.title, Modifier.padding(top = 2.dp), style = mobileText,
      maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
  }
}

@Composable
private fun MobileDrawer(
  samsung: Boolean, all: List<HomeLink>, tools: List<HomeLink>, visit: (HomeLink) -> Unit,
  hold: (HomeLink) -> Unit, close: () -> Unit,
) {
  val motion = LocalMotion.current
  val pager = rememberPagerState { 2 }
  val scope = rememberCoroutineScope()
  ticks { pager.currentPage }
  val shade = if (samsung) Color(0xf309151c) else Color(0xef060606)
  val accent = if (samsung) Color(0xff52caff) else holoBlue
  Column(Modifier.fillMaxSize().background(shade).clickable(
    remember { MutableInteractionSource() }, null, onClick = close)) {
    Row(Modifier.fillMaxWidth().background(if (samsung) Color(0xff16232a) else gray),
      verticalAlignment = Alignment.CenterVertically) {
      listOf(R.string.categories, R.string.home_actions).forEachIndexed { index, label ->
        val active = pager.currentPage == index
        Column(Modifier.weight(1f).semantics { selected = active }.clickable(role = Role.Tab) {
          scope.launch {
            if (motion) pager.animateScrollToPage(index, animationSpec = tween(235)) else pager.scrollToPage(index)
          }
        }) {
          Box(Modifier.heightIn(min = 45.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val text = stringResource(label)
            Text(if (samsung) text else text.uppercase(), Modifier.padding(horizontal = 4.dp),
              style = mobileText, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Spacer(Modifier.height(if (active) 4.dp else 1.dp).fillMaxWidth().background(accent))
        }
      }
      Image(painterResource(if (samsung) R.drawable.touch30_home else R.drawable.holo30_ic_allapps),
        stringResource(R.string.home), Modifier.size(49.dp).clickable(role = Role.Button, onClick = close).padding(10.dp))
    }
    HorizontalPager(pager, Modifier.weight(1f)) { index ->
      LazyVerticalGrid(GridCells.Adaptive(80.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(if (index == 0) all else tools, key = { it.key }) { link ->
          MobileIcon(samsung, link, 53.dp, visit, hold, true, Modifier.fillMaxWidth())
        }
      }
    }
  }
}

@Composable
private fun MobileList(
  samsung: Boolean, items: List<HomeLink>, visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
) {
  Column(Modifier.fillMaxWidth().background(if (samsung) Color(0xeb091822) else Color(0xf11a1a1a))) {
    for (item in items) {
      Row(Modifier.fillMaxWidth().combinedClickable(role = Role.Button,
        onClick = { visit(item) }, onLongClick = { hold(item) }).heightIn(min = 53.dp)
        .padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Badge(samsung, item, 38.dp)
        Column(Modifier.weight(1f)) {
          Text(item.title, style = mobileText, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (item.detail.isNotBlank()) Text(item.detail, style = mobileText, color = Color(0xffb7bfca),
            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
      }
      Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.17f)))
    }
  }
}

@Composable
private fun History(paths: List<String>, link: HomeLink, launch: (FileEntry, List<FileEntry>) -> Unit) {
  val files by produceState<List<FileEntry>>(emptyList(), paths) {
    value = withContext(Dispatchers.IO) {
      paths.asSequence().filterNot { "/." in it || Trash.reserved(it) || FileOperations.staging(it) }.mapNotNull { path ->
        val stat = runCatching { Os.lstat(path) }.getOrNull() ?: return@mapNotNull null
        if (!OsConstants.S_ISREG(stat.st_mode)) return@mapNotNull null
        FileEntry(File(path).name, path, false, stat.st_size, stat.st_mtime * 1000L)
      }.take(5).toList()
    }
  }
  if (files.isEmpty()) return
  Text(link.title, Modifier.padding(12.dp).semantics { heading() }, style = mobileText, color = holoBlue)
  for (entry in files) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { launch(entry, files) }
      .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(entry.name, Modifier.weight(1f), style = mobileText, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
      Text(formatSize(entry.sizeBytes), style = mobileText, color = Color.LightGray)
    }
  }
}

@Composable
private fun MobileDialog(
  samsung: Boolean, item: HomeLink, choices: List<HomeLink>, tools: List<HomeLink>, access: Boolean,
  links: Shortcuts, remove: (String) -> Unit, visit: (HomeLink) -> Unit, dismiss: () -> Unit,
) {
  Popup(alignment = Alignment.Center, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.58f)).clickable(
      remember { MutableInteractionSource() }, null, onClick = dismiss).padding(22.dp),
      contentAlignment = Alignment.Center) {
      Column(Modifier.widthIn(max = 370.dp).fillMaxWidth().shadow(6.dp)
        .background(if (samsung) Color(0xff14212c) else gray).border(1.dp, Color.White.copy(.25f))
        .verticalScroll(rememberScrollState())) {
        @Composable fun Choice(label: String, click: () -> Unit) {
          Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { dismiss(); click() }
            .heightIn(min = 51.dp).padding(horizontal = 17.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
            Text(label, style = mobileText, fontSize = 16.sp)
          }
          Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.16f)))
        }
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(11.dp)) {
          Badge(samsung, item, 41.dp)
          Column(Modifier.weight(1f)) {
            Text(item.title, style = mobileText, fontSize = 20.sp, color = holoBlue, maxLines = 2,
              overflow = TextOverflow.Ellipsis)
            if (item.detail.isNotBlank()) Text(item.detail, style = mobileText, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          }
        }
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(holoBlue))
        if (item.key == drawerKey) {
          for (tool in tools) Choice(tool.title) { visit(tool) }
        } else {
          Choice(item.title) { visit(item) }
          if (access && item in choices) {
            val pins = links.layout.pins
            val pin = item.key in pins
            Choice(stringResource(if (pin) R.string.home_unpin else R.string.home_pin, item.title)) {
              links.save(links.layout.copy(pins = if (pin) pins - item.key else pins + item.key))
            }
            if (item.key.startsWith('/')) Choice(stringResource(R.string.action_remove_bookmark)) { remove(item.key) }
          }
          tools.firstOrNull { it.key == "mobile/edit" && item.key != it.key }?.let { edit ->
            Choice(edit.title) { visit(edit) }
          }
        }
      }
    }
  }
}
