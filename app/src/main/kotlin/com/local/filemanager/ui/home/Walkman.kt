package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.os.Environment
import android.provider.MediaStore
import android.view.KeyEvent as AndroidKey
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.data.playable
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.home.HomeCategory.Apps
import com.local.filemanager.ui.home.HomeCategory.Audio
import com.local.filemanager.ui.home.HomeCategory.Documents
import com.local.filemanager.ui.home.HomeCategory.Downloads
import com.local.filemanager.ui.home.HomeCategory.Images
import com.local.filemanager.ui.home.HomeCategory.InternalStorage
import com.local.filemanager.ui.home.HomeCategory.NewFiles
import com.local.filemanager.ui.home.HomeCategory.Opened
import com.local.filemanager.ui.home.HomeCategory.Providers
import com.local.filemanager.ui.home.HomeCategory.Video
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val optionsKey = "walkman/settings"
private const val lookupKey = "walkman/search"
private val titleText = letter(Style.Walkman, 29, 34, 730).copy(color = Color.White, shadow = walkShadow, textAlign = TextAlign.Center)
private val itemText = letter(Style.Walkman, 16, 20, 625).copy(color = Color.White, shadow = walkShadow, textAlign = TextAlign.Center)
private val listText = letter(Style.Walkman, 21, 25, 670)
private val softText = letter(Style.Walkman, 24, 28, 730)
private val ink = Color(0xFF260E19)
private val selectFill = Brush.horizontalGradient(0f to Color.White, .42f to Color(0xFFFFF3DA),
  .80f to Color(0xFFFFC078), 1f to Color(0x02FFE0B4))
private val softFill = Brush.verticalGradient(0f to Color(0xCEFFB66C), .05f to Color(0xFCFF9F4C),
  .55f to Color(0xF5FF8C36), 1f to Color(0xDCFF7921))

private fun HomeLink.symbol() = when (key) {
  optionsKey -> "settings"
  lookupKey -> "search"
  else -> art()
}

@Composable
private fun HomeLink.info(stats: HomeStats): String {
  val group = when (category) {
    Audio -> stats.audio
    Video -> stats.video
    Images -> stats.images
    Documents -> stats.documents
    Downloads -> stats.downloads
    NewFiles -> stats.newFiles
    Apps -> stats.apps
    else -> null
  } ?: return detail
  return pluralStringResource(R.plurals.items_count, group.count, group.count) + " · " + formatSize(group.sizeBytes)
}

private fun layout(storage: HomeLink, places: List<HomeLink>, search: HomeLink, settings: HomeLink, defaults: Boolean): List<HomeLink> {
  val order = listOf<HomeCategory?>(Downloads, Providers, Apps, Images, Audio, Documents, Video, NewFiles, Opened)
  val available = if (defaults) places.sortedBy { item -> order.indexOf(item.category).takeIf { it >= 0 } ?: order.size } else places
  val grid = available.take(9).toMutableList()
  grid.add(minOf(4, grid.size), storage)
  grid.add(minOf(9, grid.size), search)
  grid.add(settings)
  return grid
}

@Composable
internal fun Walkman(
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
  val root = stats.storage
  val free = if (access && root.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(root.freeBytes)) else ""
  val storage = HomeLink(InternalStorage, stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, free) { if (access) open(InternalStorage) else grant() }
  val options = HomeLink(null, stringResource(R.string.settings), Icons.Rounded.Settings, "", optionsKey, settings)
  val lookup = HomeLink(null, stringResource(R.string.storage_search), Icons.Rounded.Search, "", lookupKey, if (access) search else grant)
  val places = (links.pinned + links.categories + links.actions + listOfNotNull(links.analysis) + links.network +
    links.folders + links.sections.getValue(R.string.bookmarks)).distinctBy { it.key }
  val grid = layout(storage, places, lookup, options, links.pinned.isEmpty() && links.layout.order.isEmpty())
  var cursor by rememberSaveable { mutableStateOf(storage.key) }
  val selected = grid.firstOrNull { it.key == cursor } ?: storage
  var menu by rememberSaveable { mutableStateOf(false) }
  var details by rememberSaveable { mutableStateOf(false) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val tabs = LocalTabs.current
  val paused by SettingsStore.get(LocalContext.current).paused.collectAsStateWithLifecycle()
  val focus = remember { FocusRequester() }
  val fold = LocalFold.current
  fun show(hold: Boolean) {
    details = hold
    menu = true
    index = 0
  }
  fun back() {
    menu = false
    index = 0
  }
  BackHandler(menu, ::back)
  gate(if (menu) selected.key else null)
  ticks { if (menu) index else cursor }
  LaunchedEffect(menu) { focus.requestFocus() }
  Customize(links, trigger = { customize ->
    val choices: List<Shortcut> = if (menu) {
      val tracks = if (details && selected.category == Audio && access && !paused && launch != null) recordings() else emptyList()
      buildList {
        if (details) {
          add(Shortcut(selected.title, selected.symbol(), selected.open))
          if (launch != null) for (track in tracks) {
            add(Shortcut(track.name, "headset") { launch(track, tracks) })
          }
          if (access && selected in places) {
            val pinned = selected in links.pinned
            add(Shortcut(stringResource(if (pinned) R.string.home_unpin else R.string.home_pin, selected.title), "tags") {
              val pins = links.layout.pins
              links.save(links.layout.copy(pins = if (pinned) pins - selected.key else pins + selected.key))
            })
            if (selected.key.startsWith('/')) add(Shortcut(stringResource(R.string.action_remove_bookmark), "trash") {
              remove(selected.key)
            })
            add(Shortcut(stringResource(R.string.home_hide, selected.title), "folder") {
              links.save(links.layout.copy(hidden = links.layout.hidden + selected.key))
            })
          }
        } else {
          for (link in places) if (link !in grid) add(Shortcut(link.title, link.symbol(), link.open))
          if (access && tabs != null) {
            add(Shortcut(stringResource(R.string.tabs), "folder") { tabs.visible = true })
            add(Shortcut(stringResource(R.string.workspaces), "smart") { tabs.workspaces = true })
            add(Shortcut(stringResource(R.string.new_tab), "new") { tabs.new() })
          }
        }
        if (access) {
          add(Shortcut(stringResource(R.string.home_customize), "edit", customize))
          if (!refreshing) add(Shortcut(stringResource(R.string.refresh), "refresh", refresh))
        }
        if (!details || selected !== lookup) add(Shortcut(lookup.title, "search", lookup.open))
        if (!details || selected !== options) add(Shortcut(options.title, "settings", options.open))
      }
    } else emptyList()
    fun choose(i: Int = index) {
      if (!menu) return selected.open()
      val shortcut = choices.getOrNull(i) ?: return
      back()
      shortcut.open()
    }
    Box(modifier.fillMaxSize()) {
      WalkmanBackdrop()
      BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val compact = maxHeight < 420.dp
        val tall = maxHeight >= 545.dp
        val wide = fold?.vertical ?: (maxWidth > maxHeight)
        val columns = if (wide) 4 else 3
        val rows = (grid.size + columns - 1) / columns
        val current = grid.indexOf(selected)
        fun step(x: Int, y: Int) {
          if (menu) {
            index = (index + (if (y == 0) x else y)).mod(choices.size)
          } else {
            val next = (current + (if (rtl) -x else x) + y * columns).mod(grid.size)
            cursor = grid[next].key
          }
          focus.requestFocus()
        }
        val screen = Modifier.fillMaxSize().onPreviewKeyEvent {
          if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          val code = it.nativeKeyEvent.keyCode
          when (code) {
            AndroidKey.KEYCODE_DPAD_LEFT -> step(-1, 0)
            AndroidKey.KEYCODE_DPAD_RIGHT -> step(1, 0)
            AndroidKey.KEYCODE_DPAD_UP -> step(0, -1)
            AndroidKey.KEYCODE_DPAD_DOWN -> step(0, 1)
            AndroidKey.KEYCODE_F1, AndroidKey.KEYCODE_BUTTON_A, AndroidKey.KEYCODE_SOFT_LEFT,
            AndroidKey.KEYCODE_DPAD_CENTER, AndroidKey.KEYCODE_ENTER -> choose()
            AndroidKey.KEYCODE_F2, AndroidKey.KEYCODE_MENU, AndroidKey.KEYCODE_SOFT_RIGHT ->
              if (menu) back() else show(false)
            AndroidKey.KEYCODE_ESCAPE, AndroidKey.KEYCODE_BUTTON_B -> if (menu) back() else return@onPreviewKeyEvent false
            AndroidKey.KEYCODE_BUTTON_X, AndroidKey.KEYCODE_SEARCH -> {
              back()
              lookup.open()
            }
            AndroidKey.KEYCODE_BUTTON_Y -> if (menu) back() else show(true)
            else -> {
              val digit = when (code) {
                in AndroidKey.KEYCODE_1..AndroidKey.KEYCODE_9 -> code - AndroidKey.KEYCODE_1
                AndroidKey.KEYCODE_STAR -> 9
                AndroidKey.KEYCODE_0 -> 10
                AndroidKey.KEYCODE_POUND -> 11
                else -> return@onPreviewKeyEvent false
              }
              if (menu) choose(digit) else grid.getOrNull(digit)?.let { link ->
                cursor = link.key
                link.open()
              }
            }
          }
          true
        }.focusRequester(focus).focusable()
        Column(screen) {
          WalkmanStatus(refreshing, compact)
          val header = if (menu && !details) stringResource(R.string.menu) else selected.title
          val description = if (access && (!menu || details)) selected.info(stats) else ""
          Head(header, description, compact, tall, if (menu) null else ({ show(true) }))
          val pane = Modifier.weight(1f).fillMaxWidth()
          if (menu) {
            Menu(choices, index, motion, { index = it }, { choose(it) }, pane) {
              if (access && (!details || selected.category == InternalStorage)) drives()
            }
          } else {
            Handset(grid, columns, rows, selected, wide, motion, pane, { cursor = it.key }) {
              cursor = it.key
              show(true)
            }
          }
          Row(Modifier.fillMaxWidth().background(softFill).heightIn(min = if (compact) 48.dp else 59.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Softkey(R.string.select_item, false, compact) { choose() }
            Softkey(if (menu) R.string.player_back else R.string.action_more, true, compact) {
              if (menu) back() else show(false)
            }
          }
        }
        Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (compact) 48.dp else 62.dp))
      }
    }
  })
}

private class Shortcut(val title: String, val art: String, val open: () -> Unit)

@Composable
internal fun recordings(): List<FileEntry> {
  val context = LocalContext.current.applicationContext
  val tracks by produceState<List<FileEntry>>(emptyList()) {
    value = withContext(Dispatchers.IO) {
      val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
      val columns = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
      val root = Environment.getExternalStorageDirectory()
      runCatching {
        buildList<FileEntry> {
          context.contentResolver.query(uri, columns, playable(uri), null, columns.last() + " DESC")?.use { cursor ->
            while (size < 5 && cursor.moveToNext()) {
              val file = File(cursor.getString(0) ?: continue)
              if (!file.startsWith(root) || "/." in file.path || file.canonicalFile != file || !file.isFile) continue
              add(FileEntry(file.name, file.path, false, cursor.getLong(1), cursor.getLong(2) * 1000))
            }
          }
        }
      }.getOrDefault(emptyList())
    }
  }
  return tracks
}

@Composable
private fun Head(title: String, detail: String, compact: Boolean, tall: Boolean, hold: (() -> Unit)?) {
  val size = if (compact) 21.sp else 29.sp
  val target = if (hold == null) Modifier else Modifier.clickable(role = Role.Button,
    onClickLabel = stringResource(R.string.more_options), onClick = hold)
  Column(Modifier.fillMaxWidth().then(target).heightIn(min = if (compact) 34.dp else 54.dp)
    .padding(horizontal = 10.dp, vertical = if (compact) 1.dp else 5.dp).semantics { heading() },
    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    BasicText(title, style = titleText, maxLines = 1, overflow = TextOverflow.Ellipsis,
      autoSize = TextAutoSize.StepBased(14.sp, size, 1.sp))
    if (tall) BasicText(detail, style = itemText, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
  }
}

@Composable
private fun RowScope.Softkey(label: Int, right: Boolean, compact: Boolean, click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(Modifier.weight(1f).background(if (down) Color(0x7F9E2100) else Color.Transparent)
    .clickable(source, null, role = Role.Button, onClick = click)
    .heightIn(min = if (compact) 48.dp else 59.dp).padding(horizontal = 12.dp),
    contentAlignment = if (right) Alignment.CenterEnd else Alignment.CenterStart) {
    BasicText(stringResource(label), style = softText.copy(color = if (down) Color.White else ink), maxLines = 1,
      autoSize = TextAutoSize.StepBased(13.sp, if (compact) 20.sp else 24.sp, 1.sp), overflow = TextOverflow.Ellipsis)
  }
}
@Composable
private fun Handset(
  grid: List<HomeLink>,
  columns: Int,
  rows: Int,
  selected: HomeLink,
  wide: Boolean,
  motion: Boolean,
  modifier: Modifier,
  select: (HomeLink) -> Unit,
  hold: (HomeLink) -> Unit,
) {
  val fold = LocalFold.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val links by rememberUpdatedState(grid)
  val pick by rememberUpdatedState(select)
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val width = minOf(maxWidth, if (wide) maxHeight * 3f else maxHeight * 1.3f)
    val gx = if (fold?.vertical == true) fold.gap else 0.dp
    val gy = if (fold?.vertical == false) fold.gap else 0.dp
    val cell = ((width - gx) / columns).coerceIn(1.dp, 230.dp)
    val height = ((maxHeight - gy) / rows).coerceIn(1.dp, 234.dp)
    val labels = height >= 102.dp
    val caption = if (labels) (height * .22f).coerceIn(25.dp, 39.dp) else 0.dp
    val icon = minOf(cell * .68f, (height - caption) * .74f, 124.dp)
    Box(Modifier.size(cell * columns + gx, height * rows + gy)
      .pointerInput(columns, rows, rtl, cell, height, gx, gy) {
        detectDragGestures { event, _ ->
          event.consume()
          val x = if (rtl) size.width - event.position.x else event.position.x
          val y = event.position.y
          val col = ((x - if (x > size.width / 2) gx.toPx() else 0f) / cell.toPx()).toInt().coerceIn(0, columns - 1)
          val row = ((y - if (y > size.height / 2) gy.toPx() else 0f) / height.toPx()).toInt().coerceIn(0, rows - 1)
          links.getOrNull(row * columns + col)?.let(pick)
        }
      }) {
      grid.forEachIndexed { i, link ->
        key(link.key) {
          val col = i % columns
          val row = i / columns
          val x = cell * col + if (col >= 2) gx else 0.dp
          val y = height * row + if (row >= 2) gy else 0.dp
          val active = link == selected
          val source = remember { MutableInteractionSource() }
          val pressed by source.collectIsPressedAsState()
          val glow = animateFloatAsState(if (active) 1f else 0f, if (motion) tween(115) else snap(), label = "focus")
          val zoom = animateFloatAsState(when {
            pressed -> .9f
            active -> 1.25f
            else -> 1f
          }, if (motion) spring(.66f, 580f) else snap(), label = "zoom")
          Column(Modifier.offset(x, y).size(cell, height).semantics { this.selected = active }
            .onFocusChanged { if (it.isFocused) select(link) }
            .combinedClickable(source, null, role = Role.Button, onLongClickLabel = stringResource(R.string.more_options),
              onLongClick = { hold(link) }) {
              select(link)
              link.open()
            }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().weight(1f).lens(icon, glow), contentAlignment = Alignment.Center) {
              val mark = link.category == Audio
              val id = if (mark) R.drawable.walk29_splash else walkmanArt(link.symbol()) ?: R.drawable.walk29_folder
              val image = painterResource(id)
              Box(Modifier.size(icon).graphicsLayer {
                scaleX = zoom.value
                scaleY = zoom.value
              }) {
                if (mark) Image(image, null, Modifier.fillMaxSize().offset(y = 2.dp), colorFilter = ColorFilter.tint(Color(0x9E722204)))
                Image(image, if (labels) null else link.title, Modifier.fillMaxSize(),
                  colorFilter = if (mark) ColorFilter.tint(Color.White) else null)
              }
            }
            if (labels) {
              val title = if (link.category == Providers) stringResource(R.string.providers) else link.title
              BasicText(title, Modifier.height(caption).padding(horizontal = 3.dp), style = itemText,
                autoSize = TextAutoSize.StepBased(11.sp, if (active) 17.sp else 16.sp, 1.sp),
                overflow = TextOverflow.Ellipsis, maxLines = 1)
            }
          }
        }
      }
    }
  }
}

private fun Modifier.lens(icon: Dp, glow: State<Float>) = drawWithCache {
  val center = Offset(size.width / 2, size.height / 2)
  val w = minOf(icon.toPx() * 1.93f, size.width * 1.36f)
  val h = minOf(size.height, icon.toPx() * 1.38f)
  val origin = Offset(center.x - w / 2, center.y - h / 2)
  val bounds = Size(w, h)
  val glass = Brush.verticalGradient(0f to Color(0xEFFFFBE6), .25f to Color(0xADFFF5F6), .49f to Color(0x7CF9D8D8),
    .84f to Color(0x9CFFD8AD), 1f to Color(0xE4FFDCC6), startY = origin.y, endY = origin.y + h)
  val shadow = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x752E0F00), Color.Transparent),
    center.x - w * .28f, center.x + w * .28f)
  val rim = Stroke(.85.dp.toPx())
  onDrawBehind {
    if (glow.value > 0) {
      drawOval(glass, origin, bounds, glow.value)
      drawOval(Color(0x9EFFF2D0), origin, bounds, glow.value, rim)
    }
    drawOval(shadow, Offset(center.x - w * .28f, center.y + h * .29f), Size(w * .56f, h * .09f))
  }
}

@Composable
private fun Menu(
  choices: List<Shortcut>,
  index: Int,
  motion: Boolean,
  select: (Int) -> Unit,
  choose: (Int) -> Unit,
  modifier: Modifier,
  drives: @Composable () -> Unit,
) {
  val state = rememberLazyListState()
  LaunchedEffect(index) {
    val target = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (target == null || target.offset < 0 || target.offset + target.size > state.layoutInfo.viewportEndOffset) {
      if (motion) state.animateScrollToItem(index) else state.scrollToItem(index)
    }
  }
  Box(modifier, contentAlignment = Alignment.TopCenter) {
    Image(painterResource(R.drawable.walk29_splash), null, Modifier.align(Alignment.BottomEnd)
      .padding(12.dp).width(122.dp), colorFilter = ColorFilter.tint(Color(0x30FFFFFF)))
    LazyColumn(Modifier.widthIn(max = 610.dp).fillMaxHeight(), state = state) {
      itemsIndexed(choices) { i, item ->
        val active = index == i
        val highlight = if (active) Modifier.background(selectFill) else Modifier
        Row(Modifier.fillMaxWidth().semantics { selected = active }.onFocusChanged { if (it.isFocused) select(i) }
          .then(highlight).clickable(role = Role.Button) { choose(i) }
          .heightIn(min = 53.dp).padding(horizontal = 10.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically) {
          Image(painterResource(walkmanArt(item.art) ?: R.drawable.walk29_folder), null, Modifier.size(37.dp))
          BasicText(item.title, Modifier.weight(1f).padding(start = 11.dp),
            style = listText.copy(color = if (active) ink else Color.White, shadow = if (active) null else walkShadow),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
      item { drives() }
    }
  }
}
