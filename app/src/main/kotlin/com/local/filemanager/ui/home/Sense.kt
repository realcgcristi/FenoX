package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks
import kotlinx.coroutines.launch
import java.util.Date

private val soft = letter(Style.Sense, 19, 24, 355)
private val caption = letter(Style.Sense, 14, 17, 440)
private val key = letter(Style.Sense, 18, 23, 410)
private val black = Color(0xff080808)
private val pale = Color(0xffbdbdc0)

@Composable
internal fun Sense(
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
  val paused by SettingsStore.get(LocalContext.current).paused.collectAsStateWithLifecycle()
  val motion = LocalMotion.current
  val statsText = if (access && stats.storage.totalBytes > 0) stringResource(R.string.analysis_free_space,
    formatSize(stats.storage.freeBytes)) else ""
  val storage = HomeLink(InternalStorage, stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Filled.Storage, statsText) { if (access) open(InternalStorage) else grant() }
  val preferences = HomeLink(null, stringResource(R.string.settings), Icons.Filled.Settings, "", "options", settings)
  val find = HomeLink(null, stringResource(R.string.search), Icons.Filled.Search, "", "lookup", if (access) search else grant)
  val bookmarks = if (access) links.sections.getValue(R.string.bookmarks) else emptyList()
  val pinned = if (access) links.pinned else emptyList()
  val shortcuts = (pinned + links.categories + links.actions + listOfNotNull(links.analysis) +
    links.network + bookmarks + if (access) links.folders else emptyList()).distinctBy { it.key }
  val places = shortcuts.filter { it.category in listOf(Providers, Remote) }
  val analysis = shortcuts.firstOrNull { it.category == StorageAnalysis }
  val sections = buildList {
    add(SenseTab(stringResource(R.string.home), Manila.home))
    add(SenseTab(stringResource(R.string.categories), Manila.folder))
    if (places.isNotEmpty()) add(SenseTab(stringResource(R.string.cat_network), Manila.globe, places.first()))
    for (category in listOf(Images, Audio, Video)) {
      val link = shortcuts.firstOrNull { it.category == category } ?: continue
      add(SenseTab(link.title, senseArt(link.art()), link))
    }
    add(SenseTab(preferences.title, preferences.icon, preferences))
  }
  val scope = rememberCoroutineScope()
  val pager = rememberPagerState { sections.size }
  var scrub by remember(sections.size) { mutableStateOf<Int?>(null) }
  var menu by remember { mutableStateOf(false) }
  var selected by remember { mutableStateOf<HomeLink?>(null) }
  val page = pager.currentPage.coerceIn(sections.indices)
  val time = senseTime()
  val tab = sections[page]
  fun select(index: Int) {
    menu = false
    scope.launch {
      if (motion && kotlin.math.abs(index - page) == 1) pager.animateScrollToPage(index, animationSpec = tween(235))
      else pager.scrollToPage(index)
    }
  }
  fun hold(link: HomeLink) { selected = link }
  ticks { scrub ?: pager.currentPage }
  gate(if (menu || selected != null) "sense" else null)
  BackHandler(page != 0 && !menu && selected == null) { select(0) }
  BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val compact = maxHeight < 485.dp
    val landscape = maxWidth > maxHeight && maxWidth >= 525.dp
    val railHeight = if (compact) 59.dp else 74.dp
    val side = if (landscape) 16.dp else 0.dp
    Customize(links, trigger = { customize ->
      val commands = buildList {
        add(preferences)
        add(find)
        if (access) {
          add(HomeLink(null, stringResource(R.string.home_customize), Icons.Filled.Tune, "", "customize", customize))
          if (tabs != null) add(HomeLink(null, stringResource(R.string.tabs), Icons.Filled.Tab, "", "tabs") { tabs.visible = true })
          add(HomeLink(null, stringResource(if (refreshing) R.string.loading else R.string.refresh),
            Icons.Filled.Refresh, "", "refresh", refresh))
        }
      }
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().senseFloor()) {
          HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            val part = sections[index]
            val link = part.link
            Column(Modifier.fillMaxSize().padding(horizontal = side)
              .graphicsLayer {
                if (motion) {
                  val distance = (pager.currentPage - index + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                  cameraDistance = 11 * density
                  rotationY = distance * 19f
                  alpha = 1f - .46f * kotlin.math.abs(distance)
                }
              }, horizontalAlignment = Alignment.CenterHorizontally) {
              if (index == 0) {
                val locale = LocalConfiguration.current.locales[0]
                val date = remember(time, locale) {
                  val mask = DateFormat.getBestDateTimePattern(locale, "yMMMEd")
                  DateFormat.format(mask, time).toString()
                }
                Row(Modifier.fillMaxWidth().senseShade().heightIn(min = if (compact) 36.dp else 45.dp)
                  .padding(horizontal = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                  Text(date, Modifier.weight(1f), color = Color.White, style = senseCaption,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(stringResource(R.string.app_name), Modifier.padding(start = 16.dp),
                    style = senseCaption, color = Color.White)
                }
              } else {
                Text(part.title, Modifier.fillMaxWidth().senseShade().semantics { heading() }.padding(5.dp),
                  color = Color.White, style = if (compact) senseBody else senseHeading,
                  textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              when {
                index == 0 -> Today(time, storage, stats, analysis, pinned, shortcuts, landscape, drives, ::hold)
                index == 1 -> Section(listOf(storage) + shortcuts, access, drives, ::hold)
                link == preferences -> Section(commands + links.actions, false, {}, ::hold)
                link != null && link.category in listOf(Providers, Remote) -> Internet(places, bookmarks, landscape, ::hold)
                link != null -> SenseAlbum(link, access && !paused && pager.settledPage == index, launch, landscape)
              }
            }
          }
          scrub?.let { SensePreview(sections[it]) }
        }
        Box(Modifier.widthIn(max = 820.dp).fillMaxWidth()) {
          SenseRail(sections, pager, compact, scrub, { scrub = it }, ::select)
        }
        val left = when {
          page == 0 -> find
          page == 1 -> storage
          else -> tab.link ?: find
        }
        Row(Modifier.fillMaxWidth().background(Color.Black)) {
          SoftKey(left.title, Modifier.weight(1f), left.open)
          SoftKey(stringResource(R.string.menu), Modifier.weight(1f)) { menu = true }
        }
      }
      val link = selected
      if (menu || link != null) {
        fun dismiss() {
          selected = null
          menu = false
        }
        val choices = if (link == null) buildList {
          add(storage)
          addAll(commands.drop(1))
          add(preferences)
        } else buildList {
          add(link)
          if (link.key.startsWith("/")) add(HomeLink(null, stringResource(R.string.action_remove_bookmark),
            Icons.Filled.BookmarkRemove, "") { remove(link.key) })
          if (access && link in shortcuts) {
            val pin = link in pinned
            add(HomeLink(null, stringResource(if (pin) R.string.home_unpin else R.string.home_pin, link.title),
              Icons.Filled.PushPin, "") {
              val pins = links.layout.pins
              links.save(links.layout.copy(pins = if (pin) pins - link.key else pins + link.key))
            })
          }
          if (access) add(HomeLink(null, stringResource(R.string.home_customize), Icons.Filled.Tune, "", open = customize))
        }
        Popup(alignment = Alignment.Center, onDismissRequest = ::dismiss, properties = PopupProperties(focusable = true)) {
          Box(Modifier.fillMaxSize().background(Color.Black.copy(.74f)).clickable(onClick = ::dismiss),
            contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 530.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp)) {
              Column(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(Color.White).verticalScroll(rememberScrollState())) {
                for (choice in choices) Text(choice.title,
                  Modifier.fillMaxWidth().clickable { dismiss(); choice.open() }.senseRule().padding(15.dp),
                  style = key, color = black)
              }
              SoftKey(stringResource(R.string.properties_close), Modifier.align(Alignment.End).widthIn(min = 132.dp), ::dismiss)
            }
          }
        }
      }
    })
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = railHeight + 48.dp))
  }
}

@Composable
private fun SoftKey(title: String, modifier: Modifier, perform: () -> Unit) {
  Box(modifier.background(Color.Black).clickable(role = Role.Button, onClick = perform)
    .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
    Text(title, style = soft, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Today(
  time: Long, storage: HomeLink, stats: HomeStats, analysis: HomeLink?, pinned: List<HomeLink>,
  shortcuts: List<HomeLink>, landscape: Boolean, drives: @Composable () -> Unit, hold: (HomeLink) -> Unit,
) {
  val fold = LocalFold.current
  val motion = LocalMotion.current
  var expanded by rememberSaveable { mutableStateOf(false) }
  val top = (listOf(storage) + shortcuts.filter { it.category == Downloads } + pinned +
    shortcuts.filter { it.category == NewFiles || it.category == Opened }).distinctBy { it.key }
  val extra = shortcuts.filterNot { it in top }
  val show = stringResource(if (expanded) R.string.preview_collapse else R.string.preview_expand)
  val dial: @Composable () -> Unit = {
    Column(Modifier.widthIn(max = 430.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
      val change = Modifier.clickable(role = Role.Button, onClickLabel = show) { expanded = !expanded }
        .pointerInput(Unit) {
          var distance = 0f
          detectVerticalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
            if (kotlin.math.abs(distance) > 25.dp.toPx()) expanded = distance < 0
          }) { change, amount -> change.consume(); distance += amount }
        }
      if (!landscape && fold == null && expanded) {
        Text(DateFormat.getTimeFormat(LocalContext.current).format(Date(time)),
          change.fillMaxWidth().padding(vertical = 8.dp), color = Color.White,
          textAlign = TextAlign.Center, style = senseHeading)
      } else {
        SenseClock(time, if (landscape || fold != null) Modifier.fillMaxWidth() else change.fillMaxWidth())
      }
      if (storage.detail.isNotBlank()) {
        val link = analysis ?: storage
        Row(Modifier.fillMaxWidth().senseRule().clickable(role = Role.Button, onClickLabel = link.title, onClick = link.open)
          .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(storage.detail, Modifier.weight(1f), style = senseCaption, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(stats.storage.usedPercent.toString() + "%", style = senseCaption, color = pale)
          Icon(Icons.Filled.PieChartOutline, null, Modifier.padding(start = 5.dp).size(19.dp), tint = pale)
        }
      }
    }
  }
  val lists: @Composable () -> Unit = {
    val entries = if (expanded) top + extra else top
    for (item in entries) {
      val count = if (item.category == NewFiles) stats.newFiles.count else 0
      SenseLine(item, hold, plain = true, count = count)
    }
    if (extra.isNotEmpty()) Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
      .heightIn(min = 48.dp), contentAlignment = Alignment.TopCenter) {
      Icon(if (expanded) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown,
        show, Modifier.size(33.dp), tint = Color.White)
    }
    drives()
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val open = fold != null && fold.vertical && maxWidth - fold.gap > 484.dp
    if (landscape || open) {
      val left = if (open && fold != null) (if (fold.rtl) maxWidth - fold.end else fold.start) - 8.dp else maxWidth * .47f
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(left).padding(horizontal = 10.dp).verticalScroll(rememberScrollState()),
          contentAlignment = Alignment.Center) { dial() }
        Spacer(Modifier.width(if (open) fold!!.gap else 12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { lists() }
      }
    } else {
      Column(Modifier.align(Alignment.TopCenter).widthIn(max = 510.dp).fillMaxWidth(.785f)
        .verticalScroll(rememberScrollState()).padding(top = (maxHeight * .05f).coerceIn(8.dp, 32.dp))) {
        Box(Modifier.fillMaxWidth().then(if (motion) Modifier.animateContentSize(tween(265)) else Modifier),
          contentAlignment = Alignment.Center) { dial() }
        lists()
      }
    }
  }
}

@Composable
private fun Section(links: List<HomeLink>, connected: Boolean, drives: @Composable () -> Unit, hold: (HomeLink) -> Unit) {
  Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 19.dp)) {
    for (item in links) {
      SenseLine(item, hold)
      if (item.category == InternalStorage && connected) drives()
    }
  }
}

@Composable
private fun SenseLine(link: HomeLink, hold: (HomeLink) -> Unit, plain: Boolean = false, count: Int = 0) {
  val vector = if (link.category != null || link.key.startsWith('/')) senseArt(link.art()) else link.icon
  Row(Modifier.fillMaxWidth().senseRule().combinedClickable(role = Role.Button,
    onLongClick = { hold(link) }, onClick = link.open)
    .heightIn(min = if (plain) 53.dp else 60.dp).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Silver(vector, null, true, Modifier.size(if (plain) 26.dp else 33.dp))
    Column(Modifier.weight(1f)) {
      Text(link.title, style = if (plain) senseBody else key, color = Color.White,
        maxLines = if (plain) 1 else 2, overflow = TextOverflow.Ellipsis)
      if (!plain && link.detail.isNotEmpty()) Text(link.detail, style = caption, color = pale,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
    if (count > 0) Box(Modifier.heightIn(min = 25.dp).widthIn(min = 25.dp).background(
      Brush.verticalGradient(listOf(Color(0xffa4d836), Color(0xff689e09))), CircleShape)
      .border(.6.dp, senseGreen, CircleShape).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
      Text(count.toString(), style = caption, color = Color.Black)
    }
  }
}

private fun Modifier.orbits() = drawWithCache {
  val w = size.minDimension
  val center = Offset(size.width * .5f, size.height * .5f)
  val glow = Brush.radialGradient(0f to Color.Transparent, .84f to Color.Transparent,
    .88f to Color(0x9fe5faff), 1f to Color.Transparent, center = center, radius = (w * .5f).coerceAtLeast(1f))
  val band = Brush.horizontalGradient(listOf(Color(0xff9bebff), Color(0x4749bded), Color(0xff60c7ff)))
  val line = Stroke(w * .009f)
  val position = center - Offset(w * .48f, w * .12f)
  val orbit = Size(w * .96f, w * .24f)
  val angles = floatArrayOf(32f, -39f, 85f)
  onDrawWithContent {
    for (angle in angles) rotate(angle) { drawOval(band, position, orbit, style = line) }
    drawContent()
    drawCircle(glow)
    for (angle in angles) rotate(angle) { drawArc(band, 0f, 180f, false, position, orbit, style = line) }
  }
}

@Composable
private fun Internet(places: List<HomeLink>, bookmarks: List<HomeLink>, landscape: Boolean, hold: (HomeLink) -> Unit) {
  val hero: @Composable () -> Unit = {
    Image(painterResource(R.drawable.palm28_globe), null,
      Modifier.size(if (landscape) 162.dp else 218.dp).orbits().clickable(role = Role.Button,
        onClickLabel = places.first().title, onClick = places.first().open))
  }
  if (landscape) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { hero() }
      Box(Modifier.weight(1f)) { Section(places + bookmarks, false, {}, hold) }
    }
  } else {
    Column(Modifier.widthIn(max = 510.dp).fillMaxWidth().padding(horizontal = 20.dp)
      .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
      hero()
      for (link in places + bookmarks) SenseLine(link, hold)
    }
  }
}
