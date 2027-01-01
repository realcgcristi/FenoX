package com.local.filemanager.ui.viewer

import android.view.KeyEvent as Key
import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.Cover
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Panel { Menu, Info, Compare, Edit, Read, Redact, Download, Motion }

@Composable
internal fun Gallery(path: String, onBack: () -> Unit) {
  val source = photoSequence(path)
  var copies by remember(path) { mutableStateOf(emptyList<Pair<String, FileEntry>>()) }
  val files = remember(source, copies) {
    if (copies.isEmpty()) source else source.toMutableList().apply {
      for ((after, copy) in copies) {
        val anchor = indexOfFirst { it.path == after }
        if (anchor >= 0 && none { it.path == copy.path }) add(anchor + 1, copy)
      }
    }
  }
  var last by rememberSaveable(path) { mutableStateOf(path) }
  val start = remember(files) { files.indexOfFirst { it.path == last }.coerceAtLeast(0) }
  key(path) {
    Album(files, start, { last = it }, onBack) { index, copy ->
      last = copy.path
      copies = copies + (files[index].path to copy)
    }
  }
}

@Composable
internal fun Album(
  files: List<FileEntry>, start: Int, viewed: (String) -> Unit, close: () -> Unit,
  network: NetworkPhotos? = null,
  saved: (Int, FileEntry) -> Unit,
) {
  val context = LocalContext.current
  val owner = LocalLifecycleOwner.current
  val pager = key(files.size) { rememberPagerState(initialPage = start) { files.size } }
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  val position = pager.settledPage
  val item = files[position]
  val file = remember(item.path) { File(item.path) }
  val local = photoLocal(item.path)
  val ready = network == null || network.status[position] == 0
  val zoom = remember(item.path) { Zoom() }
  val enlarged by remember(zoom) { derivedStateOf { zoom.scale > 1f } }
  var panel by remember(item.path) { mutableStateOf<Panel?>(null) }
  var shown by rememberSaveable { mutableStateOf(true) }
  var playing by remember { mutableStateOf(false) }
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val focus = remember { FocusRequester() }
  val many = files.size > 1
  if (network != null) {
    LaunchedEffect(network, pager) { network.watch { pager.settledPage } }
    LaunchedEffect(item.path, network.status[position]) {
      if ((network.status[position] ?: 0) != 0) {
        playing = false
        shown = true
      }
    }
  }
  val details by produceState<Triple<String, Boolean, MotionClip?>?>(null, item.path, ready) {
    value = null
    if (!ready) return@produceState
    value = withContext(Dispatchers.IO) {
      runCatching { Photo(file).run {
        Triple(dimensions + "  ·  " + formatSize(original.bytes), editablePhoto(file, type),
          if (local) this.motion() else null)
      } }.getOrNull()
    }
  }
  fun open(action: Panel) {
    playing = false
    shown = true
    panel = action
  }
  fun dismiss() {
    panel = null
  }
  fun send(share: Boolean) {
    dismiss()
    playing = false
    scope.launch {
      val intent = withContext(Dispatchers.IO) {
        if (share) FileSharing.buildShareIntent(context, listOf(file)) else FileSharing.buildOpenIntent(context, file)
      }
      try {
        context.startActivity(requireNotNull(intent))
      } catch (_: Exception) {
        Toast.makeText(context, if (share) R.string.share_failed else R.string.open_with_failed, Toast.LENGTH_SHORT).show()
      }
    }
  }
  suspend fun scroll(index: Int) {
    if (motion) pager.animateScrollToPage(index) else pager.scrollToPage(index)
  }
  fun select(index: Int) {
    if (index !in files.indices) return
    playing = false
    zoom.reset()
    scope.launch { scroll(index) }
  }
  fun play() {
    playing = !playing
    shown = !playing
    zoom.reset()
  }
  fun resize() {
    playing = false
    zoom.reset(if (enlarged) 1f else 2f)
  }
  LaunchedEffect(item.path) {
    if (local) photoViewed(context, item.path)
    viewed(item.path)
  }
  LaunchedEffect(playing, owner, motion, pager) {
    if (playing) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      while (playing) {
        delay(4000)
        if (!pager.isScrollInProgress && (network == null || network.status[pager.settledPage] == 0)) {
          scroll((pager.settledPage + 1) % files.size)
        }
      }
    }
  }
  LaunchedEffect(panel) { if (panel == null) focus.requestFocus() }
  LaunchedEffect(enlarged) {
    if (enlarged && playing) {
      playing = false
      shown = true
    }
  }
  BackHandler((playing || enlarged) && panel == null) {
    playing = false
    shown = true
    zoom.reset()
  }
  if (LocalConsole.current == com.local.filemanager.data.Style.Ipod) {
    if (panel == null) com.local.filemanager.ui.home.IpodControls(
      turn = { select((pager.targetPage + it).coerceIn(files.indices)) },
      click = { shown = !shown }, play = { if (many) play() else shown = !shown },
      previous = { select(position - 1) }, next = { select(position + 1) },
    )
  } else if (network == null) Immersive(true)
  val keys = Modifier.onPreviewKeyEvent {
    if (panel != null || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    if (!ready && it.nativeKeyEvent.keyCode !in listOf(Key.KEYCODE_DPAD_LEFT, Key.KEYCODE_DPAD_RIGHT, Key.KEYCODE_ESCAPE)) {
      return@onPreviewKeyEvent false
    }
    when (it.nativeKeyEvent.keyCode) {
      Key.KEYCODE_DPAD_LEFT -> select(position + if (rtl) 1 else -1)
      Key.KEYCODE_DPAD_RIGHT -> select(position + if (rtl) -1 else 1)
      Key.KEYCODE_SPACE, Key.KEYCODE_MEDIA_PLAY_PAUSE -> if (many) play() else shown = !shown
      Key.KEYCODE_I, Key.KEYCODE_DPAD_UP -> open(Panel.Info)
      Key.KEYCODE_PLUS, Key.KEYCODE_EQUALS -> zoom.reset((zoom.scale * 1.5f).coerceAtMost(6f))
      Key.KEYCODE_MINUS -> zoom.reset((zoom.scale / 1.5f).coerceAtLeast(1f))
      Key.KEYCODE_Z -> resize()
      Key.KEYCODE_ESCAPE -> close()
      else -> return@onPreviewKeyEvent false
    }
    true
  }.focusRequester(focus).focusable()
  val bars = if (network != null) Modifier.safeDrawingPadding() else Modifier
  BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).then(bars).then(keys)) {
    val wide = maxWidth > maxHeight
    val edge = maxOf(constraints.maxWidth, constraints.maxHeight).coerceIn(1440, 2560)
    val lens = rememberGlass()
    Box(Modifier.matchParentSize().source(lens)) {
      if (shown && !enlarged) PhotoStage()
      HorizontalPager(pager, Modifier.fillMaxSize(), key = { files[it].path },
        userScrollEnabled = !enlarged && many, pageSpacing = 10.dp) { index ->
        val entry = files[index]
        val source = remember(entry.path) { File(entry.path) }
        val active = index == position
        val state = if (active) zoom else remember { Zoom() }
        if (network != null && network.status[index] != 0) {
          val error = network.status[index]
          Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            if (error == null) Spinner()
            else {
              Text(stringResource(error), color = MaterialTheme.colorScheme.onSurface)
              if (error != R.string.document_limit) PearlButton({ network.retry++ }) {
                Text(stringResource(R.string.folder_retry))
              }
              ActionButton({ open(Panel.Download) }) { Text(stringResource(R.string.remote_download)) }
            }
          }
          return@HorizontalPager
        }
        var failed by remember(source, edge) { mutableStateOf(false) }
        val result by produceState<ImageBitmap?>(null, source, edge) {
          value = render(source, 0, edge)?.first
          failed = value == null
        }
        val image = result
        if (image != null) {
          PhotoSurface(image, source, state, {
            if (playing) { playing = false; shown = true } else shown = !shown
          }, close, { open(Panel.Info) }, active = active, controls = shown)
        } else {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (failed) Text(stringResource(R.string.viewer_failed), Modifier.padding(24.dp), color = if (shown) MaterialTheme.colorScheme.onSurface else Color.White)
            else CircularProgressIndicator(Modifier.size(30.dp), color = if (shown) MaterialTheme.colorScheme.primary else Color.White, strokeWidth = 2.dp)
          }
        }
      }
    }
    val duration = if (motion) 175 else 0
    androidx.compose.animation.AnimatedVisibility(shown, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))) {
      CompositionLocalProvider(LocalLens provides lens) {
        Column(Modifier.fillMaxSize().displayCutoutPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
          PhotoHeader(item.name, details?.first ?: if (network != null && item.sizeBytes >= 0) formatSize(item.sizeBytes) else null, navigation = {
            PhotoKey(Icons.AutoMirrored.Rounded.ArrowBack, R.string.player_back, close, header = true)
          }) {
            if (many) {
              PhotoCount(position + 1, files.size)
              PhotoKey(Icons.Rounded.Slideshow, R.string.photo_slideshow, ::play, ready, header = true)
            }
          }
          Spacer(Modifier.weight(1f))
          PhotoTray(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            if (many && !wide) Film(files, position, ::select, network)
            Row(Modifier.widthIn(max = 430.dp).fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
              if (local) PhotoKey(Icons.Rounded.Share, R.string.action_share, { send(true) })
              if (network != null) PhotoKey(Icons.Rounded.Download, R.string.remote_download, { open(Panel.Download) })
              if ((local || network != null) && ready && details?.second == true) PhotoKey(Icons.Rounded.Edit,
                R.string.luna_edit, { open(if (details?.third != null) Panel.Motion else Panel.Edit) })
              if (enlarged) PhotoKey(Icons.Rounded.FitScreen, R.string.viewer_fit, ::resize)
              else PhotoKey(Icons.Rounded.ZoomIn, R.string.viewer_zoom, ::resize, ready)
              PhotoKey(Icons.Rounded.Info, R.string.image_metadata, { open(Panel.Info) }, ready)
              if (local) Box {
                PhotoKey(Icons.Rounded.MoreVert, R.string.more_options, { open(Panel.Menu) })
                ActionMenu(panel == Panel.Menu, ::dismiss) {
                  if (details?.third != null) MenuEntry({ Text(stringResource(R.string.media_motion)) },
                    { open(Panel.Motion) }, leadingIcon = { Icon(Icons.Rounded.Movie, null) })
                  if (many) MenuEntry({ Text(stringResource(R.string.photo_compare)) }, { open(Panel.Compare) },
                    leadingIcon = { Icon(Icons.Rounded.Compare, null) })
                  MenuEntry({ Text(stringResource(R.string.ocr_read)) }, { open(Panel.Read) },
                    leadingIcon = { Icon(Icons.Rounded.DocumentScanner, null) })
                  MenuEntry({ Text(stringResource(R.string.redact_copy)) }, { open(Panel.Redact) },
                    leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) })
                  MenuEntry({ Text(stringResource(R.string.action_open_with)) }, { send(false) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) })
                }
              }
            }
          }
        }
      }
    }
  }
  when (panel) {
    Panel.Motion -> details?.third?.let { clip ->
      MotionPhoto(clip, if (details?.second == true) ({ open(Panel.Edit) }) else null, ::dismiss)
    }
    Panel.Edit -> key(file) {
      PhotoEdit(file, ::dismiss, remote = network != null) {
        if (network == null) saved(position, it)
        dismiss()
      }
    }
    Panel.Download -> if (network != null) Destination(android.os.Environment.getExternalStorageDirectory().path, ::dismiss) {
      network.download(position, it)
      dismiss()
    }
    Panel.Info -> Metadata(item.path, readOnly = !local, onDismiss = ::dismiss)
    Panel.Read -> ReadText(file, 0, ::dismiss)
    Panel.Redact -> Redact(item.path, ::dismiss)
    Panel.Compare -> ComparePhotos(files, item.path, ::dismiss)
    else -> Unit
  }
}

@Composable
private fun Film(files: List<FileEntry>, position: Int, select: (Int) -> Unit, network: NetworkPhotos?) {
  val state = rememberLazyListState(position)
  val shape = photoShape()
  val accent = photoAccent()
  val motion = LocalMotion.current
  val context = LocalContext.current
  LaunchedEffect(position, motion) {
    if (motion) state.animateScrollToItem(position) else state.scrollToItem(position)
  }
  BoxWithConstraints(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
    LazyRow(Modifier.fillMaxWidth(), state, contentPadding = PaddingValues(horizontal = (maxWidth / 2 - 24.dp).coerceAtLeast(0.dp))) {
      itemsIndexed(files, key = { _, file -> file.path }) { index, entry ->
        val current = index == position
        val id = ThumbnailLoader.cacheKey(entry, 132)
        val ready = network == null || network.status[index] == 0
        val frame by produceState<ImageBitmap?>(null, id, ready) {
          value = when {
            !ready -> null
            network == null && SettingsStore.get(context).recording -> ThumbnailLoader.load(context, entry, 132, Cover.Image)
            else -> withContext(Dispatchers.IO) {
              runCatching { ThumbnailLoader.image(File(entry.path), 132).asImageBitmap() }.getOrNull()
            }
          }
        }
        Box(Modifier.size(48.dp, 56.dp).semantics { selected = current }.clickable(role = Role.Button) { select(index) },
          contentAlignment = Alignment.Center) {
          val border = if (current) Modifier.border(2.dp, accent, shape).padding(4.dp) else Modifier
          val bitmap = frame
          Box(Modifier.size(if (current) 48.dp else 40.dp).then(border).clip(shape)
            .background(Color(0xFF2C2C2E))) {
            if (bitmap != null) Image(bitmap, entry.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text((index + 1).toString(), Modifier.align(Alignment.Center).semantics { contentDescription = entry.name },
              style = MaterialTheme.typography.labelSmall, color = Color.White)
          }
        }
      }
    }
  }
}
