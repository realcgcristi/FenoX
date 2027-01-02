package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.Browser
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.browser.Tabs
import com.local.filemanager.ui.browser.badgeFor
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.FolderRowIcon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun palmArt(name: String): Int? = when (name) {
  "drive" -> R.drawable.palm28_cabinet
  "storage" -> R.drawable.palm28_monitor
  "downloads", "update" -> R.drawable.palm28_downloads
  "camera", "pictures", "image" -> R.drawable.palm28_photo
  "audio", "disc", "music" -> R.drawable.palm28_music
  "video", "movies" -> R.drawable.palm28_video
  "documents", "text", "file" -> R.drawable.palm28_paper
  "pdf" -> R.drawable.palm28_pdf
  "apps", "applications" -> R.drawable.palm28_app
  "recent" -> R.drawable.palm28_clock
  "bell", "new" -> R.drawable.palm28_tasks
  "tags" -> R.drawable.palm28_tags
  "trash" -> R.drawable.palm28_trash
  "folder" -> R.drawable.palm28_folder
  "smart" -> R.drawable.palm28_smart
  "archive", "zips" -> R.drawable.palm28_archive
  "network", "language" -> R.drawable.palm28_globe
  "remote" -> R.drawable.palm28_wireless
  "settings", "preferences" -> R.drawable.palm28_settings
  "appearance" -> R.drawable.palm28_display
  "details" -> R.drawable.palm28_info
  "search" -> R.drawable.palm28_search
  "location" -> R.drawable.palm28_compass
  "launcher" -> R.drawable.palm28_launcher
  else -> null
}

private const val drawer = "Palm/launcher"
private const val preferences = "Palm/settings"
private const val find = "Palm/search"
private const val adjust = "Palm/customize"
private val frame = RoundedCornerShape(21.dp)
private val corners = RoundedCornerShape(12.dp)
private val headType = letter(Style.Palm, 17, 21, 565)
private val prompt = letter(Style.Palm, 18, 22, 415)
private val caption = letter(Style.Palm, 14, 17, 550)
private val line = letter(Style.Palm, 15, 20, 450)
private val hint = letter(Style.Palm, 13, 16, 460)
private val shade = Shadow(Color(0x82000000), Offset(0f, 1f), 2.6f)
private val arrowInk = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
  0f, 0f, 0f, 0f, 240f,
  0f, 0f, 0f, 0f, 246f,
  0f, 0f, 0f, 0f, 250f,
  0f, 0f, 0f, 2.6f, 0f,
)))
private val orb = Brush.verticalGradient(0f to Color(0xFF8F8F8F), .4f to Color(0xFF363636),
  .52f to Color(0xFF141414), 1f to Color(0xFF343434))

private sealed interface Panel {
  data object Menu : Panel
  data class Shortcut(val key: String) : Panel
  data class Card(val id: Long, val choosing: Boolean = false) : Panel
}

private fun HomeLink.picture() = when (key) {
  drawer -> "launcher"
  preferences -> "settings"
  find -> "search"
  adjust -> "appearance"
  else -> art()
}

@Composable
internal fun Palm(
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
  val groups = if (access && !paused) tabs?.cards().orEmpty() else emptyList()
  val motion = LocalMotion.current
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val fold = LocalFold.current
  var launcher by rememberSaveable { mutableStateOf(false) }
  var panel by remember { mutableStateOf<Panel?>(null) }
  var focus by rememberSaveable(tabs?.active) { mutableStateOf<Long?>(null) }
  val disk = stats.storage
  val storage = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, if (access && disk.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)) else "",
  ) { if (access) open(HomeCategory.InternalStorage) else grant() }
  val options = HomeLink(null, stringResource(R.string.settings), Icons.Rounded.Settings, "", preferences, settings)
  val lookup = HomeLink(null, stringResource(R.string.storage_search), Icons.Rounded.Search, "", find,
    if (access) search else grant)
  val expand = HomeLink(null, stringResource(R.string.palm_launcher), Icons.Rounded.Apps, "", drawer) { launcher = true }
  val bookmarks = if (access) links.sections.getValue(R.string.bookmarks) else emptyList()
  val smart = if (access) links.folders else emptyList()
  val places = (links.pinned + links.categories + links.actions + listOfNotNull(links.analysis) +
    links.network + smart + bookmarks).distinctBy { it.key }
  val shortcuts = listOf(storage) + places + options + lookup
  val favorites = (listOf(storage) + places.filter { it.category == HomeCategory.Downloads } + links.pinned +
    places.filter { it.category in listOf(HomeCategory.Images, HomeCategory.Audio) } + shortcuts).distinctBy { it.key }.take(4)

  fun visit(link: HomeLink) {
    panel = null
    if (link.key != drawer) launcher = false
    val path = when (link.category) {
      HomeCategory.InternalStorage -> tabs?.root
      HomeCategory.Downloads -> tabs?.root?.let { File(it, Environment.DIRECTORY_DOWNLOADS).path }
      else -> null
    }
    if (tabs == null || path == null || !access || paused) return link.open()
    val card = groups.flatten().firstOrNull { (it.path ?: tabs.root) == path }
    if (card == null) tabs.new(path) else tabs.switch(card, resume = true)
  }
  fun hold(link: HomeLink) {
    panel = if (link.key == drawer) Panel.Menu else Panel.Shortcut(link.key)
  }
  gate(if (launcher) drawer else null)
  BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val vertical = fold?.vertical ?: true
    val gap = fold?.gap ?: 8.dp
    val split = when {
      fold == null -> maxWidth >= 620.dp && maxWidth > maxHeight
      vertical -> maxWidth - gap >= 520.dp
      else -> maxHeight - gap >= 540.dp
    }
    val shown = launcher && !split
    val compact = !shown && (maxHeight < 335.dp || (!vertical && split))
    BackHandler(shown && panel == null) { launcher = false }
    val screen: @Composable () -> Unit = {
      Column(Modifier.fillMaxSize()) {
        Status(shown, refreshing, lookup.takeIf { compact }) { panel = Panel.Menu }
        Box(Modifier.weight(1f).clip(frame)) {
          Image(painterResource(R.drawable.palm28_azalea), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alpha = if (dark) .72f else 1f)
          if (!shown) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
              if (!compact) Search(lookup)
              Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (tabs == null || groups.isEmpty()) {
                  Device(stats, storage, places, access, drives, ::visit, ::hold)
                } else {
                  key(groups.map { it.first().tab }) {
                    Cards(tabs, groups, focus, refreshing, { focus = it }, { panel = Panel.Card(it) })
                  }
                }
              }
              Dock(favorites + if (split) options else expand, ::visit, ::hold)
            }
          }
        }
      }
    }
    Customize(links, trigger = { customize ->
      val edit = HomeLink(null, stringResource(R.string.home_customize), Icons.Rounded.Edit, "", adjust, customize)
      val pages: @Composable () -> Unit = {
        val categories = (listOf(storage) + links.pinned + links.categories + links.actions + listOfNotNull(links.analysis))
          .distinctBy { it.key }
        val tools = links.network + listOfNotNull(lookup, options, edit.takeIf { access })
        val sections = listOf(
          R.string.categories to categories,
          R.string.bookmarks to bookmarks,
          R.string.smart_folders to smart,
          R.string.home_actions to tools,
        ).filter { it.second.isNotEmpty() }
        key(sections.map { it.first }) {
          Launcher(sections, dark, ::visit, ::hold, if (split) null else ({ launcher = false }))
        }
      }
      if (split) {
        if (vertical) {
          val start = if (fold == null) (maxWidth - gap) * .46f
            else (if (fold.rtl) maxWidth - fold.end else fold.start) - 8.dp
          Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(start.coerceIn(220.dp, this@BoxWithConstraints.maxWidth - gap - 220.dp))) { screen() }
            Spacer(Modifier.width(gap))
            Box(Modifier.weight(1f)) { pages() }
          }
        } else {
          val top = (fold.start - 8.dp).coerceIn(220.dp, this@BoxWithConstraints.maxHeight - gap - 220.dp)
          Column(Modifier.fillMaxSize()) {
            Box(Modifier.height(top)) { screen() }
            Spacer(Modifier.height(gap))
            Box(Modifier.weight(1f)) { pages() }
          }
        }
      } else {
        screen()
        Box(Modifier.fillMaxSize().padding(top = statusHeight()).clip(frame)) {
          androidx.compose.animation.AnimatedVisibility(shown,
            enter = if (motion) slideInVertically(tween(265)) { it } + fadeIn(tween(135)) else EnterTransition.None,
            exit = if (motion) slideOutVertically(tween(225)) { it } + fadeOut(tween(155)) else ExitTransition.None,
          ) { pages() }
        }
      }
      panel?.let { current ->
        val close = { panel = null }
        PopupMenu(current == Panel.Menu, close) {
          when (current) {
            Panel.Menu -> {
              if (!split) Choice(stringResource(if (shown) R.string.palm_cards else R.string.palm_launcher)) {
                close()
                launcher = !shown
              }
              Choice(storage.title, detail = storage.detail) { if (access) hold(storage) else visit(storage) }
              if (tabs != null && access) {
                Choice(stringResource(R.string.new_tab)) { close(); launcher = false; tabs.new() }
                Choice(stringResource(R.string.tab_private)) { close(); launcher = false; tabs.new(secret = true) }
                if (!paused && tabs.canReopen) Choice(stringResource(R.string.tab_reopen)) { close(); launcher = false; tabs.reopen() }
              }
              if (access) {
                Choice(stringResource(if (refreshing) R.string.loading else R.string.refresh)) { close(); refresh() }
                Choice(edit.title) { close(); customize() }
              }
              Choice(options.title) { close(); settings() }
            }
            is Panel.Shortcut -> {
              val link = (shortcuts + edit).firstOrNull { it.key == current.key }
              if (link == null) LaunchedEffect(Unit) { close() } else {
                Choice(link.title, detail = link.detail) { visit(link) }
                if (access && link == storage) drives()
                if (access && !paused && link.category == HomeCategory.Downloads && launch != null && tabs != null) {
                  Downloads(tabs.root) { item, files -> close(); launch(item, files) }
                }
                if (access && link.key.startsWith('/')) Choice(stringResource(R.string.action_remove_bookmark)) {
                  close()
                  remove(link.key)
                }
                if (access && link in places) {
                  val pinned = link in links.pinned
                  Choice(stringResource(if (pinned) R.string.home_unpin else R.string.home_pin, link.title)) {
                    close()
                    val pins = links.layout.pins
                    links.save(links.layout.copy(pins = if (pinned) pins - link.key else pins + link.key))
                  }
                }
                if (access && link.key != adjust) Choice(edit.title) { close(); customize() }
              }
            }
            is Panel.Card -> {
              val group = groups.firstOrNull { cards -> cards.any { it.tab == current.id } }
              if (group == null || tabs == null) LaunchedEffect(Unit) { close() } else {
                CardMenu(current, tabs, group, groups, { panel = it }) { focus = it }
              }
            }
          }
        }
      }
    })
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 82.dp))
  }
}

private val levels = intArrayOf(
  R.drawable.palm28_battery0, R.drawable.palm28_battery1, R.drawable.palm28_battery2,
  R.drawable.palm28_battery3, R.drawable.palm28_battery4, R.drawable.palm28_battery5,
  R.drawable.palm28_battery6, R.drawable.palm28_battery7, R.drawable.palm28_battery8,
  R.drawable.palm28_battery9, R.drawable.palm28_battery10,
)

@Composable
private fun statusHeight() = (34.dp * LocalDensity.current.fontScale).coerceIn(34.dp, 52.dp)

@Composable
private fun Status(launcher: Boolean, refreshing: Boolean, lookup: HomeLink?, menu: () -> Unit) {
  val context = LocalContext.current
  val now by produceState(System.currentTimeMillis()) {
    while (true) {
      value = System.currentTimeMillis()
      delay(60_000L - value % 60_000L)
    }
  }
  val battery = remember(now) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
  }
  val wifi = remember(now) {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
  }
  val clock = DateFormat.getTimeFormat(context).format(Date(now))
  val title = stringResource(if (launcher) R.string.palm_launcher else R.string.app_name)
  val label = stringResource(R.string.menu)
  Box(Modifier.fillMaxWidth().height(statusHeight()), contentAlignment = Alignment.Center) {
    Row(Modifier.align(Alignment.CenterStart).fillMaxHeight().widthIn(min = 70.dp).fillMaxWidth(.34f)
      .clickable(onClickLabel = label, role = Role.Button, onClick = menu),
      verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(
        Color(0xFF585858), Color(0xFF222222), Color.Black))).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicText(title, Modifier.weight(1f, fill = false), style = caption.copy(color = Color.White),
          autoSize = TextAutoSize.StepBased(10.sp, 14.sp, 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Image(painterResource(R.drawable.palm28_chevron), null, Modifier.padding(start = 4.dp).size(15.dp, 25.dp))
      }
    }
    BasicText(clock, Modifier.fillMaxWidth(.32f), maxLines = 1, overflow = TextOverflow.Ellipsis,
      style = headType.copy(color = Color.White, textAlign = TextAlign.Center),
      autoSize = TextAutoSize.StepBased(10.sp, 16.sp, 1.sp))
    Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      if (lookup != null) {
        Box(Modifier.width(48.dp).fillMaxHeight().clickable(role = Role.Button, onClick = lookup.open),
          contentAlignment = Alignment.Center) {
          Image(painterResource(R.drawable.palm28_magnifier), lookup.title, Modifier.size(28.dp))
        }
      } else {
        if (refreshing) Image(painterResource(R.drawable.palm28_clock), stringResource(R.string.loading), Modifier.size(18.dp))
        if (wifi) Image(painterResource(R.drawable.palm28_wifi), null, Modifier.size(20.dp))
      }
      if (battery != null && battery in 0..100) {
        Image(painterResource(levels[(battery / 10f).roundToInt()]), "$battery%", Modifier.size(22.dp, 26.dp))
      }
    }
  }
}

@Composable
private fun Search(link: HomeLink) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val art = ImageBitmap.imageResource(R.drawable.palm28_pill)
  val caps = remember(art) {
    listOf(0 to 40, 40 to 220, 260 to 60).map { (start, width) ->
      BitmapPainter(art, IntOffset(start, 0), IntSize(width, art.height))
    }
  }
  Box(Modifier.widthIn(max = 552.dp).fillMaxWidth().heightIn(min = 50.dp)
    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = link.open),
    contentAlignment = Alignment.CenterStart) {
    Row(Modifier.matchParentSize()) {
      caps.forEachIndexed { index, painter ->
        val area = if (index == 1) Modifier.weight(1f) else Modifier.aspectRatio(
          painter.intrinsicSize.width / painter.intrinsicSize.height, matchHeightConstraintsFirst = true)
        Image(painter, null, Modifier.fillMaxHeight().then(area).graphicsLayer {
          scaleX = if (rtl) -1f else 1f
        }, contentScale = ContentScale.FillBounds)
      }
    }
    Text(link.title + "…", Modifier.padding(start = 23.dp, top = 14.dp, end = 60.dp, bottom = 14.dp),
      style = prompt.copy(fontStyle = FontStyle.Italic, shadow = shade), color = Color.White,
      maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Glyph(link: HomeLink, modifier: Modifier) {
  val key = link.picture()
  val calendar = key == "new"
  val resource = if (calendar) R.drawable.palm28_calendar else palmArt(key) ?: R.drawable.palm28_folder
  Box(modifier, contentAlignment = Alignment.Center) {
    if (key == "launcher") Spacer(Modifier.fillMaxSize(.88f).shadow(3.dp, CircleShape)
      .background(orb).border(1.dp, Color(0xAA151515), CircleShape))
    Image(painterResource(resource), null, Modifier.fillMaxSize())
    if (calendar) {
      val day by produceState(DateFormat.format("d", Date()).toString()) {
        while (true) {
          delay(60_000L - System.currentTimeMillis() % 60_000L)
          value = DateFormat.format("d", Date()).toString()
        }
      }
      BasicText(day, Modifier.fillMaxWidth(.66f).fillMaxHeight(.52f).clearAndSetSemantics {},
        style = headType.copy(color = Color(0xFF222222), textAlign = TextAlign.Center, lineHeight = TextUnit.Unspecified),
        maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, 30.sp, 1.sp))
    }
  }
}

@Composable
private fun Shortcut(link: HomeLink, modifier: Modifier, size: Dp, label: Boolean, hover: Boolean,
  visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val selected by source.collectIsFocusedAsState()
  val glowing = pressed || selected || hover
  val motion = LocalMotion.current
  val scale by animateFloatAsState(if (hover) 1.24f else if (pressed) .92f else 1f,
    if (motion) spring(dampingRatio = .8f, stiffness = 840f) else snap(), label = "shortcut")
  Column(modifier.semantics {
    if (!label) contentDescription = link.title
    if (link.detail.isNotBlank() && !link.key.startsWith('/')) stateDescription = link.detail
  }.combinedClickable(interactionSource = source, indication = null, role = Role.Button, onLongClickLabel = stringResource(R.string.more_options),
    onLongClick = { hold(link) }, onClick = { visit(link) }),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
      if (glowing) Image(painterResource(R.drawable.palm28_glow), null, Modifier.requiredSize(size * 1.44f))
      Glyph(link, Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale })
    }
    if (label) BasicText(link.title, Modifier.padding(horizontal = 3.dp).fillMaxWidth(), minLines = 2, maxLines = 2,
      style = caption.copy(textAlign = TextAlign.Center, color = Color.White, shadow = shade),
      autoSize = TextAutoSize.StepBased(12.sp, 15.sp, 1.sp), overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Dock(links: List<HomeLink>, visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit) {
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val motion = LocalMotion.current
  var highlighted by remember { mutableIntStateOf(-1) }
  val current by rememberUpdatedState(links)
  val open by rememberUpdatedState(visit)
  val items = links.size
  ticks { highlighted }
  BoxWithConstraints(Modifier.widthIn(max = 556.dp).fillMaxWidth()) {
    val short = maxHeight <= 330.dp
    val size = (maxWidth / items * .79f).coerceAtMost(if (short) 48.dp else 69.dp)
    val rail = (size + if (short) 12.dp else 20.dp).coerceAtLeast(58.dp)
    Box(Modifier.fillMaxWidth().height(rail).pointerInput(items, rtl) {
      var start = 0L
      var travel = Offset.Zero
      detectDragGestures(onDragStart = {
        start = SystemClock.uptimeMillis()
        travel = Offset.Zero
      }, onDragCancel = { highlighted = -1 }, onDragEnd = {
        val flick = current.last().key == drawer && SystemClock.uptimeMillis() - start < 320L &&
          travel.y < -45.dp.toPx() && abs(travel.x) < -travel.y * .55f
        val link = if (flick) current.last() else current.getOrNull(highlighted)
        highlighted = -1
        if (link != null) open(link)
      }) { change, delta ->
        travel += delta
        val p = change.position
        val slot = (p.x * items / this.size.width).toInt()
        highlighted = if (p.y > this.size.height * .6f || p.y < -this.size.height * 2f || p.x < 0 || slot >= items) -1
          else if (rtl) items - 1 - slot else slot
      }
    }) {
      Image(painterResource(R.drawable.palm28_dock), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
      if (highlighted in links.indices) {
        val index = if (rtl) items - 1 - highlighted else highlighted
        Canvas(Modifier.matchParentSize()) {
          val w = this.size.width
          val h = this.size.height
          val x = w * (index + .5f) / items
          val curve = Path().apply {
            moveTo(-w, h)
            lineTo(-w, 0f)
            cubicTo(x - w * .23f, 0f, x - w * .38f, -h * .94f, x, -h * .94f)
            cubicTo(x + w * .38f, -h * .94f, x + w * .23f, 0f, w * 2, 0f)
            lineTo(w * 2, h)
            close()
          }
          drawPath(curve, Brush.verticalGradient(listOf(Color(0xD5F9CB66), Color(0xC56C512C), Color.Transparent), -h, h))
        }
        Text(links[highlighted].title, Modifier.align(Alignment.TopCenter).offset(y = -rail - 33.dp)
          .clip(corners).background(Color(0xCF101010)).padding(horizontal = 13.dp, vertical = 5.dp),
          color = Color.White, style = caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        links.forEachIndexed { index, link ->
          val lift = if (highlighted < 0) 0f else (.78f - abs(highlighted - index) * .28f).coerceAtLeast(.04f)
          val amount by animateFloatAsState(lift, if (motion) spring(stiffness = 830f) else snap(), label = "wave")
          Shortcut(link, Modifier.weight(1f).fillMaxHeight().graphicsLayer { translationY = -rail.toPx() * amount },
            size, false, highlighted == index, visit, hold)
        }
      }
    }
  }
}

private fun Modifier.pull(dismiss: (() -> Unit)?, ready: () -> Boolean) = if (dismiss == null) this
  else pointerInput(dismiss, ready) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      if (!ready()) return@awaitEachGesture
      while (true) {
        val contact = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
        val drag = contact.position - down.position
        if (contact.id != down.id || abs(drag.x) > 46.dp.toPx() || drag.y < -12.dp.toPx()) break
        if (!contact.pressed) {
          if (drag.y > 68.dp.toPx()) dismiss()
          break
        }
      }
    }
  }

@Composable
private fun Launcher(
  pages: List<Pair<Int, List<HomeLink>>>, dark: Boolean, visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
  dismiss: (() -> Unit)?,
) {
  val pager = rememberPagerState { pages.size }
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val scope = rememberCoroutineScope()
  ticks { pager.settledPage }
  val noise = ImageBitmap.imageResource(R.drawable.palm28_grain)
  val title = stringResource(R.string.palm_launcher)
  Column(Modifier.fillMaxSize().clip(frame).semantics { paneTitle = title }
    .drawWithCache {
      val panel = Brush.verticalGradient(if (dark) listOf(Color(0xFA545F6C), Color(0xFA2C3745), Color(0xF7151C24))
        else listOf(Color(0xF794A3B2), Color(0xEB63768B), Color(0xF0334657)))
      val grain = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated))
      onDrawBehind {
        drawRect(panel)
        drawRect(grain, alpha = .08f)
      }
    }.padding(horizontal = 7.dp)) {
    val index = pager.currentPage.coerceIn(pages.indices)
    @Composable
    fun arrow(delta: Int) {
      val next = index + delta
      if (next !in pages.indices) Spacer(Modifier.size(48.dp)) else {
        val label = stringResource(pages[next].first)
        Box(Modifier.size(48.dp).clickable(role = Role.Button) {
          scope.launch {
            if (motion) pager.animateScrollToPage(next, animationSpec = tween(290)) else pager.scrollToPage(next)
          }
        }, contentAlignment = Alignment.Center) {
          Image(painterResource(R.drawable.palm28_next), label,
            Modifier.size(17.dp, 23.dp).graphicsLayer { scaleX = if ((delta > 0) != rtl) 1f else -1f },
            colorFilter = arrowInk)
        }
      }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 53.dp).pull(dismiss) { true }, verticalAlignment = Alignment.CenterVertically) {
      arrow(-1)
      Text(stringResource(pages[index].first), Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
        style = headType.copy(shadow = shade), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
      arrow(1)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(bottom = 7.dp).clip(RoundedCornerShape(16.dp))
      .drawWithCache {
        val shadow = Brush.verticalGradient(0f to Color(0x6B141B22), .14f to Color(0x251A2935), 1f to Color.Transparent,
          endY = 16.dp.toPx())
        val bottom = Brush.verticalGradient(listOf(Color.Transparent, Color(0x51111D28)), startY = size.height - 15.dp.toPx())
        onDrawWithContent {
          drawContent()
          drawRect(shadow)
          drawRect(bottom)
        }
      }) {
      val factor = LocalDensity.current.fontScale.coerceIn(1f, 1.65f)
      val wide = maxWidth > maxHeight
      val limit = if (wide) 6 else 3
      val cell = if (wide && maxHeight < 400.dp) 92.dp else 106.dp
      val columns = (maxWidth / (cell * factor)).toInt().coerceIn(
        if (maxWidth >= 280.dp && factor < 1.23f) 3 else 2, limit)
      val rows = (12 + columns - 1) / columns
      val available = (maxHeight - 8.dp) / rows
      val text = 48.dp * factor
      val icon = minOf(maxWidth / columns * .62f, available - text)
        .coerceIn(42.dp, if (maxWidth > 516.dp) 106.dp else 80.dp)
      val row = available.coerceAtLeast(icon + text)
      HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
        val shortcuts = pages.getOrNull(page)?.second ?: return@HorizontalPager
        val grid = rememberLazyGridState()
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize().pull(dismiss) { !grid.canScrollBackward },
          state = grid, contentPadding = PaddingValues(vertical = 3.dp)) {
          items(shortcuts, key = { it.key }) { link ->
            Shortcut(link, Modifier.fillMaxWidth().heightIn(min = row).padding(vertical = 6.dp),
              icon, true, false, visit, hold)
          }
        }
      }
    }
  }
}

@Composable
private fun PopupMenu(start: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val title = stringResource(R.string.menu)
  BoxWithConstraints(Modifier.fillMaxSize().padding(top = statusHeight()).background(Color(0x63000000))) {
    val limit = maxHeight * .95f
    Popup(if (start) Alignment.TopStart else Alignment.TopCenter, onDismissRequest = dismiss,
      properties = PopupProperties(focusable = true)) {
      Column(Modifier.widthIn(max = 367.dp).fillMaxWidth().heightIn(max = limit)
        .shadow(15.dp, frame).background(Brush.verticalGradient(listOf(Color(0xFA8C8F93), Color(0xFA646669), Color(0xFA38393C))))
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x88FFFFFF), Color(0x90131313))), frame)
        .semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(vertical = 3.dp),
        content = content)
    }
  }
}

@Composable
private fun Choice(title: String, detail: String = "", click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
    .background(if (pressed || focused) Color(0xCF176DAA) else Color.Transparent)
    .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = click)
    .drawBehind {
      val width = size.width
      val line = Brush.horizontalGradient(0f to Color.Transparent, .35f to Color(0x70000000),
        .65f to Color(0x70000000), 1f to Color.Transparent)
      drawLine(line, Offset(0f, size.height - 1f), Offset(width, size.height - 1f))
      drawLine(Color(0x22FFFFFF), Offset(0f, size.height), Offset(width, size.height))
    }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f), style = headType.copy(shadow = shade), color = Color.White,
      maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, Modifier.weight(.72f).padding(start = 9.dp), color = Color.White,
      textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = hint)
  }
}

@Composable
private fun Browser.palmTitle() = path?.let { File(it).name } ?: stringResource(R.string.cat_internal_storage)

@Composable
private fun CardMenu(
  selection: Panel.Card,
  tabs: Tabs,
  members: List<Browser>,
  groups: List<List<Browser>>,
  show: (Panel.Card?) -> Unit,
  focus: (Long) -> Unit,
) {
  val card = members.first { it.tab == selection.id }
  if (selection.choosing) {
    for (other in groups.filterNot { card in it }) {
      val target = other.first()
      val subtitle = if (other.size > 1) stringResource(R.string.size_with_count, stringResource(R.string.tabs), other.size)
        else target.path?.substringBeforeLast('/')?.removePrefix(tabs.root).orEmpty()
      Choice(target.palmTitle(), subtitle) {
        tabs.group(card.tab, target.tab)
        focus(card.tab)
        show(null)
      }
    }
    Choice(stringResource(android.R.string.cancel)) { show(null) }
  } else {
    Choice(card.palmTitle(), stringResource(R.string.quick_open)) {
      show(null)
      tabs.switch(card, resume = true)
    }
    if (groups.size > 1) Choice(stringResource(R.string.palm_stack)) { show(selection.copy(choosing = true)) }
    if (members.size > 1) {
      Choice(stringResource(R.string.palm_unstack)) {
        tabs.group(card.tab)
        focus(card.tab)
        show(null)
      }
      for (other in members.filterNot { it == card }) {
        Choice(other.palmTitle(), other.path?.substringBeforeLast('/')?.removePrefix(tabs.root).orEmpty()) {
          focus(other.tab)
          show(null)
        }
      }
    }
    Choice(stringResource(R.string.close_tab)) {
      show(null)
      tabs.close(card.tab, stayHome = true)
    }
  }
}

@Composable
private fun Window(
  name: String, title: String, modifier: Modifier, count: Int = 0, menu: () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
) {
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val paper = if (dark) listOf(Color(0xFF353B3E), Color(0xFF202427)) else listOf(Color(0xFFFAFAFA), Color(0xFFDEDFE0))
  Column(modifier.shadow(7.dp, corners).background(Brush.verticalGradient(paper))
    .border(.75.dp, Color(0x65444546), corners)) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
      Color(0xFF7694AC), Color(0xFF486D8B), Color(0xFF395871), Color(0xFF354D5E))))
      .padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
      Image(painterResource(palmArt(name) ?: R.drawable.palm28_folder), null, Modifier.size(30.dp))
      Text(title, Modifier.padding(start = 7.dp).weight(1f), color = Color.White, style = headType.copy(shadow = shade),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      val options = stringResource(R.string.more_options)
      Row(Modifier.height(48.dp).widthIn(min = 45.dp).semantics { contentDescription = options }
        .clickable(role = Role.Button, onClick = menu).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (count > 1) Text(count.toString(), style = caption, color = Color.White)
        Image(painterResource(R.drawable.palm28_chevron), null, Modifier.size(15.dp, 25.dp))
      }
    }
    content()
  }
}

@Composable
private fun Record(name: String, title: String, detail: String, modifier: Modifier = Modifier) {
  val palette = MaterialTheme.colorScheme
  Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
    .drawBehind {
      drawLine(Color(0x34000000), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f))
      drawLine(Color(0x48FFFFFF), Offset(0f, size.height), Offset(size.width, size.height))
    }.padding(start = 12.dp, end = 13.dp, top = 7.dp, bottom = 7.dp),
    verticalAlignment = Alignment.CenterVertically) {
    when (name) {
      "folder" -> FolderRowIcon(Modifier.size(32.dp), badgeFor(title))
      "file" -> FileRowIcon(Modifier.size(32.dp), fileKindFor(title))
      else -> Image(painterResource(palmArt(name) ?: R.drawable.palm28_paper), null, Modifier.size(32.dp))
    }
    val entry = name == "file" || name == "folder"
    Text(title, Modifier.padding(start = 10.dp).weight(1f), style = line, color = palette.onSurface,
      maxLines = if (entry) 1 else 2, overflow = if (entry) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, Modifier.padding(start = 6.dp).widthIn(max = 86.dp),
      style = hint, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun Device(
  stats: HomeStats, storage: HomeLink, places: List<HomeLink>, access: Boolean, drives: @Composable () -> Unit,
  visit: (HomeLink) -> Unit, hold: (HomeLink) -> Unit,
) {
  val disk = stats.storage
  val analysis = places.firstOrNull { it.category == HomeCategory.StorageAnalysis }
  val palette = MaterialTheme.colorScheme
  BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val width = (maxWidth * if (maxWidth > maxHeight) .81f else .77f).coerceIn(minOf(maxWidth, 235.dp), minOf(maxWidth, 411.dp))
    val limit = minOf(maxHeight * .93f, width * 1.8f)
    val lineHeight = with(LocalDensity.current) { hint.lineHeight.toDp() }
    val top = if (disk.totalBytes > 0) 83.dp + lineHeight else 48.dp
    val rows = ((limit - top) / 48.dp).toInt()
    val height = if (rows > 0 && access && lineHeight <= 23.dp) top + 48.dp * rows else limit
    val card = Modifier.width(width).heightIn(max = height)
    Window("drive", stringResource(R.string.cat_internal_storage),
      if (access) card.combinedClickable(role = Role.Button, onClick = { visit(storage) }, onLongClick = { hold(storage) })
      else card, menu = { if (access) hold(storage) else visit(storage) }) {
      if (!access) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
          Text(stringResource(R.string.permission_title), color = palette.onSurface, style = headType)
          Text(stringResource(R.string.permission_body), Modifier.padding(top = 8.dp), color = palette.onSurface, style = line)
          Box(Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 48.dp).clip(corners)
            .background(Brush.verticalGradient(listOf(Color(0xFF689F42), Color(0xFF407523), Color(0xFF315F1A))))
            .border(1.dp, Color(0xFF2C511C), corners).clickable(role = Role.Button) { visit(storage) }
            .padding(9.dp), contentAlignment = Alignment.Center) {
            Text(storage.title, style = headType.copy(shadow = shade), color = Color.White, textAlign = TextAlign.Center)
          }
        }
      } else {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
          if (disk.totalBytes > 0) {
            Column(Modifier.fillMaxWidth().background(Color(0x12000000)).clickable { visit(analysis ?: storage) }
              .padding(horizontal = 15.dp, vertical = 10.dp)) {
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(storage.detail, Modifier.weight(1f), style = hint, color = palette.onSurface, maxLines = 2,
                  overflow = TextOverflow.Ellipsis)
                Text(formatSize(disk.totalBytes), style = hint, color = palette.onSurfaceVariant)
              }
              val meter = RoundedCornerShape(6.dp)
              Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(9.dp).clip(meter)
                .background(Brush.verticalGradient(listOf(Color(0xFF7C7E80), Color(0xFFA9B1B6))))) {
                Spacer(Modifier.fillMaxHeight().fillMaxWidth((disk.usedBytes.toFloat() / disk.totalBytes).coerceIn(0f, 1f))
                  .background(Brush.verticalGradient(listOf(Color(0xFF9CD9FF), Color(0xFF3896CD), Color(0xFF136FAC))), meter))
              }
            }
          }
          drives()
          for (link in places.filterNot { it.category == HomeCategory.StorageAnalysis }.take(8)) {
            Record(link.picture(), link.title, if (link.category == null) "" else link.detail,
              Modifier.combinedClickable(role = Role.Button, onClick = { visit(link) }, onLongClick = { hold(link) }))
          }
        }
      }
    }
  }
}

private data class Sample(val files: List<FileEntry> = emptyList(), val message: Int = R.string.empty_folder)

@Composable
private fun sample(path: String, refreshing: Boolean = false): Sample? {
  val items by produceState<Sample?>(null, path, refreshing) {
    if (refreshing && value != null) return@produceState
    value = withContext(Dispatchers.IO) {
      val directory = File(path)
      val names = runCatching {
        if (OsConstants.S_ISDIR(Os.lstat(path).st_mode)) directory.list() else null
      }.getOrNull() ?: return@withContext Sample(message = if (directory.exists()) R.string.permission_denied else R.string.folder_missing)
      val files = names.asSequence().filterNot { it.startsWith('.') }.take(32).mapNotNull { name ->
        val file = File(directory, name)
        if (FileOperations.staging(file.path) || Trash.reserved(file.path)) return@mapNotNull null
        val stat = runCatching { Os.lstat(file.path) }.getOrNull() ?: return@mapNotNull null
        val folder = OsConstants.S_ISDIR(stat.st_mode)
        if (!folder && !OsConstants.S_ISREG(stat.st_mode)) return@mapNotNull null
        FileEntry(name, file.path, folder, if (folder) 0L else stat.st_size, stat.st_mtime * 1000L)
      }.take(12).sortedWith(compareByDescending<FileEntry> { it.isDirectory }.thenBy { it.name.lowercase() }).toList()
      Sample(files)
    }
  }
  return items
}

@Composable
private fun Downloads(root: String, launch: (FileEntry, List<FileEntry>) -> Unit) {
  val files = sample(File(root, Environment.DIRECTORY_DOWNLOADS).path)?.files.orEmpty()
    .filterNot { it.isDirectory }.sortedByDescending { it.lastModified }
  for (item in files.take(4)) Choice(item.name, formatSize(item.sizeBytes)) { launch(item, files) }
}

@Composable
private fun Cards(
  tabs: Tabs,
  groups: List<List<Browser>>,
  focus: Long?,
  refreshing: Boolean,
  select: (Long) -> Unit,
  menu: (Long) -> Unit,
) {
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val target = focus?.takeIf { id -> groups.any { stack -> stack.any { it.tab == id } } } ?: tabs.active
  val initial = groups.indexOfFirst { stack -> stack.any { it.tab == target } }.coerceAtLeast(0)
  val pager = rememberPagerState(initialPage = initial) { groups.size }
  ticks { pager.settledPage }
  LaunchedEffect(target, initial) {
    if (initial != pager.currentPage) {
      if (motion) pager.animateScrollToPage(initial, animationSpec = tween(260)) else pager.scrollToPage(initial)
    }
  }
  val stacked = groups.any { it.size > 1 }
  val neighbors = stacked && groups.size > 1
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = if (neighbors) minOf(maxWidth * .61f, 415.dp)
      else (maxWidth * if (maxWidth > maxHeight) .75f else .69f).coerceIn(minOf(maxWidth, 213.dp), minOf(maxWidth, 415.dp))
    val limit = minOf(maxHeight * .91f, width * 1.73f)
    val rows = ((limit - 78.dp) / 48.dp).toInt()
    val height = if (rows > 0 && LocalDensity.current.fontScale == 1f) 78.dp + 48.dp * rows else limit
    val page = when {
      neighbors -> width * 1.22f
      stacked -> minOf(maxWidth, width * 1.36f)
      else -> width
    }
    val fan = (page - width) / 2
    HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = if (neighbors) 8.dp else 14.dp,
      contentPadding = PaddingValues(horizontal = (maxWidth - page) / 2),
      key = { groups.getOrNull(it)?.firstOrNull()?.tab ?: "stale/$it" }) { position ->
      val group = groups.getOrNull(position)?.takeIf { it.isNotEmpty() } ?: return@HorizontalPager
      val top = group.firstOrNull { it.tab == target } ?: group.firstOrNull { it.tab == tabs.active } ?: group.last()
      val visible = group.filterNot { it == top }.takeLast(2) + top
      val spread = if (visible.size == 2) fan * .73f else fan
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        visible.forEachIndexed { index, card ->
          key(card.tab) {
            val x = if (visible.size == 1) 0f else (index * 2f / visible.lastIndex - 1f) * if (rtl) -1 else 1
            val offset by animateFloatAsState(x, if (motion) spring(stiffness = 545f) else snap(), label = "stack")
            val layer = Modifier.size(width, height).graphicsLayer {
              translationX = spread.toPx() * offset
              rotationZ = offset * if (visible.size == 2) 2.4f else 4f
            }
            val front = card == top
            Folder(tabs, card, layer, front, group.size, refreshing, { select(card.tab) }, { menu(card.tab) })
          }
        }
      }
    }
  }
}

@Composable
private fun Folder(
  tabs: Tabs, card: Browser, modifier: Modifier, front: Boolean, count: Int, refreshing: Boolean,
  select: () -> Unit, menu: () -> Unit,
) {
  val path = card.path ?: tabs.root
  val listing = sample(path, refreshing)
  val motion = LocalMotion.current
  val palette = MaterialTheme.colorScheme
  val close = stringResource(R.string.close_tab)
  val title = card.palmTitle()
  val options = stringResource(R.string.more_options)
  var offset by remember { mutableFloatStateOf(0f) }
  var leaving by remember { mutableStateOf(false) }
  val limit = with(LocalDensity.current) { 710.dp.toPx() }
  var extent by remember { mutableFloatStateOf(1f) }
  val drag = rememberDraggableState { delta ->
    offset = (offset + delta).coerceIn(-extent * 1.4f, 0f)
  }
  fun dismiss() {
    if (!leaving) tabs.close(card.tab, stayHome = true)
  }
  val click = {
    if (front) tabs.switch(card, resume = true) else select()
  }
  Window("folder", title, modifier.graphicsLayer {
    translationY = offset
    alpha = if (motion) (1f + offset / (size.height * 1.2f).coerceAtLeast(1f)).coerceIn(0f, 1f) else 1f
  }.semantics {
    contentDescription = title
    customActions = listOf(CustomAccessibilityAction(close) { dismiss(); true })
  }.onSizeChanged { extent = it.height.coerceAtLeast(1).toFloat() }
    .draggable(drag, Orientation.Vertical, enabled = !leaving,
    onDragStopped = { speed ->
      val discard = offset < -extent * .27f || (speed < -limit && offset < -12f)
      leaving = discard
      if (motion) animate(offset, if (discard) -extent * 1.45f else 0f, initialVelocity = speed,
        animationSpec = if (discard) tween(180, easing = FastOutLinearInEasing) else spring(stiffness = 480f)) { value, _ ->
        offset = value
      }
      if (discard) tabs.close(card.tab, stayHome = true) else offset = 0f
    }).combinedClickable(role = Role.Button, onClickLabel = stringResource(R.string.quick_open),
      onClick = click, onLongClick = menu, onLongClickLabel = options), count, menu) {
    val detail = card.path?.removePrefix(tabs.root)?.ifEmpty { "/" } ?: "/"
    Text(detail, Modifier.fillMaxWidth().background(Color(0x16000000)).padding(horizontal = 12.dp, vertical = 7.dp),
      style = hint, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, color = palette.onSurfaceVariant)
    if (listing == null || listing.files.isEmpty()) {
      Box(Modifier.fillMaxSize().padding(15.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(listing?.message ?: R.string.loading),
          style = line, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
      }
    } else {
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val space = maxHeight
        val rows = with(LocalDensity.current) {
          space.roundToPx() / maxOf(48.dp.roundToPx(), 20.sp.roundToPx() + 14.dp.roundToPx())
        }
        Column {
          for (item in listing.files.take(rows)) Record(if (item.isDirectory) "folder" else "file",
            item.name, if (item.isDirectory) "" else formatSize(item.sizeBytes))
        }
      }
    }
  }
}
