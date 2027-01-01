package com.local.filemanager.ui.home

import android.view.KeyEvent as Pad
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.settings.WhatsNew
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.gate
import com.local.filemanager.ui.theme.ticks

private enum class SystemPage { Start, Browser, Shortcuts, Version }
internal class Ps2Option(val name: String, val open: () -> Unit)

@Composable
internal fun Ps2(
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
  val context = LocalContext.current
  val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  val paused by SettingsStore.get(context).paused.collectAsStateWithLifecycle()
  val tabs = LocalTabs.current
  val fold = LocalFold.current
  val motion = LocalMotion.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val focus = remember { FocusRequester() }
  var page by rememberSaveable { mutableStateOf(SystemPage.Start) }
  var config by rememberSaveable { mutableStateOf(false) }
  var news by rememberSaveable { mutableStateOf(false) }
  var pending by rememberSaveable { mutableStateOf(false) }
  var row by rememberSaveable { mutableIntStateOf(0) }
  var device by rememberSaveable { mutableStateOf(HomeCategory.InternalStorage.name) }
  var file by rememberSaveable { mutableStateOf(HomeCategory.InternalStorage.name) }
  val storage = HomeLink(HomeCategory.InternalStorage, stringResource(
    if (access) R.string.cat_internal_storage else R.string.permission_grant), Icons.Rounded.Storage,
    if (access && stats.storage.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(stats.storage.freeBytes))
    else "") { if (access) open(HomeCategory.InternalStorage) else grant() }
  val shortcuts = (listOf(storage) + links.pinned + links.categories + links.actions + listOfNotNull(links.analysis) +
    links.network + links.folders + links.sections.getValue(R.string.bookmarks)).distinctBy { it.key }
  val slots = listOfNotNull(storage, shortcuts.firstOrNull { it.category == HomeCategory.Downloads },
    shortcuts.firstOrNull { it.category == HomeCategory.Audio })
  val library = page == SystemPage.Shortcuts
  val choices = if (library) shortcuts else slots
  val current = choices.firstOrNull { it.key == if (library) file else device } ?: storage
  val index = choices.indexOf(current)
  val boot = page == SystemPage.Start
  val info = page == SystemPage.Version
  val flip = remember { Animatable(if (motion) .05f else 1f) }

  fun select(link: HomeLink) {
    if (library) file = link.key else device = link.key
  }
  fun menu(link: HomeLink) {
    select(link)
    row = 0
    pending = true
  }
  fun back() {
    when {
      pending -> pending = false
      library -> page = SystemPage.Browser
      else -> page = SystemPage.Start
    }
  }
  fun more() {
    when {
      pending -> back()
      boot -> page = SystemPage.Version
      info -> settings()
      library -> menu(current)
      else -> {
        file = current.key
        page = SystemPage.Shortcuts
      }
    }
  }
  fun find() {
    pending = false
    if (access) search() else grant()
  }
  BackHandler(!boot || pending, ::back)
  gate(if (boot) null else if (pending) "options" else page.name)
  ticks { if (pending) row else if (boot) config else if (library) file else device }
  LaunchedEffect(page, pending) { focus.requestFocus() }
  LaunchedEffect(page, motion) {
    if (motion) {
      flip.snapTo(.05f)
      flip.animateTo(1f, tween(230, easing = LinearOutSlowInEasing))
    } else flip.snapTo(1f)
  }
  Customize(links, trigger = { customize ->
    val options = if (pending) {
      val tracks = if (access && !paused && current.category == HomeCategory.Audio && launch != null) recordings() else emptyList()
      buildList<Ps2Option> {
        add(Ps2Option(stringResource(R.string.quick_open), current.open))
        if (access && current != storage) {
          val pinned = current in links.pinned
          add(Ps2Option(stringResource(if (pinned) R.string.home_unpin else R.string.home_pin, current.title)) {
            val pins = links.layout.pins
            links.save(links.layout.copy(pins = if (pinned) pins - current.key else pins + current.key))
          })
          add(Ps2Option(stringResource(R.string.home_hide, current.title)) {
            links.save(links.layout.copy(hidden = links.layout.hidden + current.key))
          })
          if (current.key.startsWith('/')) add(Ps2Option(stringResource(R.string.action_remove_bookmark)) { remove(current.key) })
        }
        if (access) {
          add(Ps2Option(stringResource(R.string.home_customize), customize))
          if (tabs != null) {
            add(Ps2Option(stringResource(R.string.tabs)) { tabs.visible = true })
            add(Ps2Option(stringResource(R.string.workspaces)) { tabs.workspaces = true })
            add(Ps2Option(stringResource(R.string.new_tab)) { tabs.new() })
          }
          if (!refreshing) add(Ps2Option(stringResource(R.string.refresh), refresh))
        }
        add(Ps2Option(stringResource(R.string.settings), settings))
        if (launch != null) for (track in tracks) add(Ps2Option(track.name) { launch(track, tracks) })
      }
    } else emptyList()
    fun enter() {
      when {
        pending -> {
          val option = options.getOrNull(row) ?: options.first()
          pending = false
          option.open()
        }
        info -> news = true
        boot -> if (config) settings() else page = SystemPage.Browser
        else -> current.open()
      }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
      val wide = fold?.vertical ?: (maxWidth > maxHeight * 1.10f)
      val columns = if (wide) 5 else 3
      val compact = maxHeight < 425.dp
      fun step(dx: Int, dy: Int) {
        val x = if (rtl) -dx else dx
        when {
          pending -> row = (row + x + dy).mod(options.size)
          boot -> config = !config
          !info -> {
            val width = if (library) columns else if (!wide && !compact && slots.size == 3) 2 else slots.size
            val rows = (choices.size + width - 1) / width
            val next = if (dy == 0 || rows == 1) (index + x + dy).mod(choices.size)
              else (index / width + dy).mod(rows) * width + (index % width)
            select(choices[minOf(next, choices.lastIndex)])
          }
        }
        focus.requestFocus()
      }
      val input = Modifier.fillMaxSize().onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val code = it.nativeKeyEvent.keyCode
        when (code) {
          Pad.KEYCODE_DPAD_LEFT -> step(-1, 0)
          Pad.KEYCODE_DPAD_RIGHT -> step(1, 0)
          Pad.KEYCODE_DPAD_UP -> step(0, -1)
          Pad.KEYCODE_DPAD_DOWN -> step(0, 1)
          Pad.KEYCODE_BUTTON_A, Pad.KEYCODE_BUTTON_START, Pad.KEYCODE_ENTER, Pad.KEYCODE_DPAD_CENTER -> enter()
          Pad.KEYCODE_BUTTON_B, Pad.KEYCODE_ESCAPE -> if (boot) return@onPreviewKeyEvent false else back()
          Pad.KEYCODE_BUTTON_Y, Pad.KEYCODE_MENU -> more()
          Pad.KEYCODE_BUTTON_X, Pad.KEYCODE_SEARCH -> find()
          Pad.KEYCODE_BUTTON_L1 -> storage.open()
          Pad.KEYCODE_BUTTON_R1 -> slots.firstOrNull { it.category == HomeCategory.Downloads }?.open?.invoke()
          else -> return@onPreviewKeyEvent false
        }
        true
      }.focusRequester(focus).focusable()
      val extra = when {
        boot -> R.string.ps2_version
        info -> R.string.settings
        library -> R.string.more_options
        else -> R.string.action_more
      }
      Column(input) {
        Box(Modifier.fillMaxWidth().weight(1f).graphicsLayer { alpha = flip.value }) {
          when {
            boot -> StartScreen(config, wide, compact, { config = it }, { chosen ->
              config = chosen
              if (chosen) settings() else page = SystemPage.Browser
            }, { storage.open() }, ::more)
            info -> Ps2Version(version, wide, ::enter)
            else -> Ps2Browser(choices, index, library, columns, wide, compact, options, row, ::select,
              ::menu, { row = it }, ::enter) { if (access) drives() }
          }
        }
        Ps2Buttons(boot, info, pending, compact, extra, ::enter, ::back, ::find, ::more)
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (compact) 49.dp else 70.dp))
    }
  })
  if (news) WhatsNew(version) { news = false }
}

@Composable
private fun StartScreen(
  config: Boolean,
  wide: Boolean,
  compact: Boolean,
  focus: (Boolean) -> Unit,
  enter: (Boolean) -> Unit,
  storage: () -> Unit,
  version: () -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val diameter = if (wide) minOf(maxWidth * .42f, maxHeight * .74f, 442.dp)
      else minOf(maxWidth * .83f, maxHeight * .55f, 450.dp)
    val rail = if (wide) maxWidth * .30f else 0.dp
    val split = LocalFold.current?.gap ?: 0.dp
    Ps2Orbs(Modifier.size(diameter).offset(if (wide) -(maxWidth * .107f + split) else 0.dp,
      if (wide) 0.dp else -(diameter * .26f + split)))
    val text = minOf(if (wide) maxWidth * .52f else maxWidth * .95f, 500.dp)
    Column(Modifier.width(text).offset(rail / 2, if (wide) 0.dp else diameter * .42f + split),
      horizontalAlignment = Alignment.CenterHorizontally) {
      for (setting in listOf(false, true)) {
        val active = config == setting
        val label = stringResource(if (setting) R.string.ps2_configuration else R.string.ps2_browser)
        val hold = stringResource(if (setting) R.string.ps2_version else R.string.cat_internal_storage)
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val scale = animateFloatAsState(if (pressed) .93f else if (active) 1f else .975f,
          if (LocalMotion.current) tween(135) else snap(), label = "choice")
        Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 52.dp)
          .semantics { selected = active }.onFocusChanged { if (it.isFocused) focus(setting) }
          .combinedClickable(source, null, role = Role.Button, onClickLabel = stringResource(R.string.ps2_enter),
            onLongClickLabel = hold, onLongClick = if (setting) version else storage, onClick = { enter(setting) })
          .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
          }, contentAlignment = Alignment.Center) {
          Ps2Text(label, if (compact) 24 else 30, if (pressed) Color.White else if (active) ps2Blue else Color(0xFF838389),
            glow = active || pressed)
        }
      }
    }
  }
}
