package com.local.filemanager.ui.settings

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.data.formatSize
import com.local.filemanager.playback.LyricLine
import com.local.filemanager.ui.browser.SampleRow
import com.local.filemanager.ui.browser.StudioBar
import com.local.filemanager.ui.player.*
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*

private enum class Task(val glyph: ImageVector, val title: Int) {
  Folder(Icons.Rounded.FolderOpen, R.string.cat_downloads),
  Transfer(Icons.Rounded.ContentCopy, R.string.action_copy),
  Pdf(Icons.Rounded.PictureAsPdf, R.string.pdf_pages),
  Track(Icons.Rounded.Lyrics, R.string.lyrics),
}

private val folder = listOf(
  "North Sea • Field recording - original mix (stereo, 96 kHz).flac" to 58449214L,
  "Marine survey - routes and observation points.pdf" to 518412L,
  "Dandelion.jpg" to 2289047L,
  "Route 06 - harbour to lighthouse - research notes.md" to 11742L,
  "Photographs · unedited.zip" to 625968101L,
  "Equipment checklist.xlsx" to 50261L,
  "Saturday 06.48 • sunrise and seabirds.mp4" to 81575218L,
).mapIndexed { i, (name, bytes) -> FileEntry(name, "sample/$i", false, bytes, 1751455972000L - 7502000L * i) }

@Composable
internal fun CompareStyles(
  prefs: SettingsStore, active: Style, other: Style, close: () -> Unit, apply: (Style, Int?) -> Unit,
) {
  var first by rememberSaveable { mutableStateOf(active) }
  var second by rememberSaveable { mutableStateOf(if (active != other) other else Style.entries[(active.ordinal + 1) % Style.entries.size]) }
  var choosing by rememberSaveable { mutableIntStateOf(-1) }
  var task by rememberSaveable { mutableStateOf(Task.Folder) }
  var selected by rememberSaveable { mutableIntStateOf(5) }
  var query by rememberSaveable { mutableStateOf("") }
  var search by rememberSaveable { mutableStateOf(false) }
  var paused by rememberSaveable { mutableStateOf(false) }
  var time by rememberSaveable { mutableIntStateOf(0) }
  var playing by rememberSaveable { mutableStateOf(false) }
  var zoom by rememberSaveable { mutableStateOf(false) }
  val base = rememberSaveable { prefs.typeScale.value }
  var size by rememberSaveable { mutableIntStateOf(base) }
  val scope = rememberCoroutineScope()
  val pager = rememberPagerState(initialPage = 1) { 2 }
  val choice = if (pager.currentPage == 0) first else second
  val colors = MaterialTheme.colorScheme
  val motion = LocalMotion.current
  val bitmap by produceState<ImageBitmap?>(null, task) {
    if (task == Task.Pdf && value == null) value = withContext(Dispatchers.IO) { page() }
  }
  LaunchedEffect(playing, task, choosing) {
    if (playing && task == Task.Track && choosing < 0) while (true) {
      delay(250)
      time = (time + 250) % 16000
    }
  }
  fun back() {
    when {
      choosing >= 0 -> choosing = -1
      task != Task.Folder -> task = Task.Folder
      search -> { search = false; query = "" }
      else -> close()
    }
  }
  fun jump(item: Task) {
    task = item
    if (task != Task.Track) playing = false
  }
  val rows = remember(query) { folder.filter { it.name.contains(query.trim(), true) } }
  val picked = folder.filterIndexed { index, _ -> selected and (1 shl index) != 0 }
  Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
      Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          IconButton(::back) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
          Text(stringResource(R.string.styles_compare), Modifier.weight(1f), maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
          IconButton({ size = (size - 5).coerceAtLeast(85) }, enabled = size > 85) {
            Icon(Icons.Rounded.TextDecrease, stringResource(R.string.studio_fonts) + " −")
          }
          Text("$size%", Modifier.clickable { size = base }.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
          IconButton({ size = (size + 5).coerceAtMost(130) }, enabled = size < 130) {
            Icon(Icons.Rounded.TextIncrease, stringResource(R.string.studio_fonts) + " +")
          }
        }
        if (choosing >= 0) {
          Styles(first, second, choosing, { chosen ->
            if (choosing == 0) first = chosen else second = chosen
            scope.launch { pager.scrollToPage(if (chosen == first) 0 else 1) }
            choosing = -1
          })
          return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(first, second).forEachIndexed { index, style ->
            val current = index == pager.currentPage
            Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
              .background(if (current) colors.secondaryContainer else colors.surfaceContainer)
              .semantics { this.selected = current }.clickable(role = Role.Tab) {
                scope.launch { if (motion) pager.animateScrollToPage(index) else pager.scrollToPage(index) }
              }.heightIn(min = 45.dp), verticalAlignment = Alignment.CenterVertically) {
              if (index == 0) Icon(Icons.Rounded.PushPin, null, Modifier.padding(start = 4.dp).size(16.dp))
              Text(style.title, Modifier.weight(1f).padding(start = 6.dp), maxLines = 2,
                color = if (current) colors.onSecondaryContainer else colors.onSurface,
                style = MaterialTheme.typography.labelLarge, overflow = TextOverflow.Ellipsis)
              IconButton({ choosing = index }, Modifier.width(38.dp)) {
                Icon(Icons.Rounded.ExpandMore, stringResource(R.string.interface_style) + " · " + style.title)
              }
            }
          }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp)) { index ->
          val style = if (index == 0) first else second
          TestStyle(prefs, style, size.toFloat() / base) {
            val label = when {
              task == Task.Folder && picked.isNotEmpty() -> stringResource(R.string.selected_count, picked.size)
              task == Task.Track -> "North Sea"
              else -> stringResource(task.title)
            }
            TestTitle(style, label, ::back)
            if (task == Task.Folder) {
              if (search) EntryField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                singleLine = true, label = { Text(stringResource(R.string.search)) },
                trailingIcon = { IconButton({ query = ""; search = false }) {
                  Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
                } })
              if (rows.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.padding(12.dp))
              LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                itemsIndexed(rows, key = { _, file -> file.path }) { number, file ->
                  val bit = 1 shl folder.indexOf(file)
                  SampleRow(number + 1, file, number == 0, number == rows.lastIndex,
                    selected and bit != 0, selected != 0, { selected = selected xor bit }) {
                    when (file) {
                      folder[0] -> jump(Task.Track)
                      folder[1] -> jump(Task.Pdf)
                      else -> selected = selected xor bit
                    }
                  }
                }
              }
            } else if (task == Task.Transfer) {
              Copy(picked.ifEmpty { listOf(folder.first()) }, paused, { paused = !paused }, ::back)
            } else if (task == Task.Pdf) {
              val image = bitmap
              Box(Modifier.fillMaxSize().background(Color(0xff777878)).verticalScroll(rememberScrollState()).padding(14.dp)) {
                if (image != null) {
                  BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val width = maxWidth * if (zoom) 1.65f else 1f
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                      Image(image, folder[1].name, Modifier.width(width).aspectRatio(.76f).shadow(3.dp)
                        .clickable(onClickLabel = stringResource(R.string.viewer_zoom)) { zoom = !zoom })
                    }
                  }
                }
              }
            } else {
              Lyrics(style, playing, time, { playing = !playing }) { time = it }
            }
          }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            Task.entries.forEach { option ->
              IconButton({ jump(option) }, Modifier.semantics { this.selected = option == task }) {
                Icon(option.glyph, stringResource(option.title),
                  tint = if (task == option) colors.primary else colors.onSurfaceVariant)
              }
            }
            IconButton({ jump(Task.Folder); search = !search; if (!search) query = "" }) {
              Icon(Icons.Rounded.Search, stringResource(R.string.search))
            }
          }
          ActionButton({ apply(choice, size.takeIf { it != base }) }) {
            Text(stringResource(R.string.select_item), maxLines = 1)
          }
        }
        Text(stringResource(R.string.styles_demo) + " · " + choice.title,
          Modifier.fillMaxWidth().padding(bottom = 3.dp), color = colors.onSurfaceVariant,
          style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
      }
    }
  }
}


@Composable
private fun Styles(first: Style, second: Style, index: Int, choose: (Style) -> Unit) {
  var query by rememberSaveable { mutableStateOf("") }
  val choices = styles.filter { (style, _) ->
    style != (if (index == 0) second else first) &&
      (style.title.contains(query, true) || style.aliases.contains(query, true) || style.name.contains(query, true))
  }
  EntryField(query, { query = it }, Modifier.fillMaxWidth().padding(9.dp), singleLine = true,
    label = { Text(stringResource(R.string.search)) })
  if (choices.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.padding(12.dp))
  LazyColumn {
    items(choices, key = { it.first.name }) { (style, _) ->
      Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { choose(style) }.padding(9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        LauncherSample(style, Modifier.size(43.dp))
        Text(style.title, Modifier.padding(start = 9.dp), style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
private fun TestStyle(prefs: SettingsStore, style: Style, scale: Float, content: @Composable ColumnScope.() -> Unit) {
  val mode = style.appearance(prefs.themeMode.collectAsStateWithLifecycle().value)
  val dark = when (mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    else -> true
  }
  val base = LocalDensity.current
  val density = remember(base, scale) { Density(base.density, base.fontScale * scale) }
  CompositionLocalProvider(LocalDensity provides density) {
    FileManagerTheme(darkTheme = dark, amoled = mode == ThemeMode.Amoled,
      glass = style == Style.Glass, dots = style == Style.Dots, metro = style == Style.Metro,
      xmb = style == Style.Xmb, aqua = style == Style.Aqua, console = style.takeIf { it.console },
      aero = style == Style.Aero, accent = prefs.accent.collectAsStateWithLifecycle().value, tint = prefs.tint.collectAsStateWithLifecycle().value,
      transparency = prefs.transparency.collectAsStateWithLifecycle().value, opaque = prefs.opaque.collectAsStateWithLifecycle().value, wave = prefs.wave.collectAsStateWithLifecycle().value) {
      Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize(), content = content)
      }
    }
  }
}

@Composable
private fun TestTitle(style: Style, label: String, back: () -> Unit) {
  when {
    style.custom -> StudioBar(style, false, false, {}, {
      Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }, {
      IconButton(back) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.navigate_up)) }
    }, {})
    style == Style.Aero -> AeroHeading(label, back)
    LocalAqua.current -> AquaTitle(label)
    else -> Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer),
      verticalAlignment = Alignment.CenterVertically) {
      IconButton(back) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.navigate_up)) }
      if (LocalDots.current) DotTitle(label)
      else Text(label, Modifier.weight(1f).padding(end = 9.dp), maxLines = 1,
        style = if (LocalMetro.current) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
        overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun Copy(items: List<FileEntry>, paused: Boolean, pause: () -> Unit, cancel: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val actions = rememberScrollState()
  Box(Modifier.fillMaxSize().background(Color.Black.copy(.19f)).verticalScroll(rememberScrollState()).padding(14.dp),
    contentAlignment = Alignment.Center) {
    val shape = if (LocalAqua.current || LocalMetro.current || LocalAero.current) RoundedCornerShape(2.dp) else RoundedCornerShape(24.dp)
    Column(Modifier.widthIn(max = 510.dp).fillMaxWidth().shadow(6.dp, shape).background(colors.surface, shape)) {
      val title = if (paused) stringResource(R.string.transfer_paused) else stringResource(R.string.transfer_progress, 1, items.size)
      if (LocalAqua.current) AquaTitle(title)
      else Text(title, Modifier.padding(15.dp), style = MaterialTheme.typography.titleLarge)
      Column(Modifier.padding(15.dp)) {
        Text(items.first().name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
        Meter({ .37f }, Modifier.fillMaxWidth().padding(vertical = 14.dp))
        Text("37%  ·  " + formatSize(items.sumOf { it.sizeBytes }), style = MaterialTheme.typography.bodySmall)
      }
      Row(Modifier.fillMaxWidth().horizontalScroll(actions).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End)) {
        BorderButton(cancel) { Text(stringResource(R.string.rename_cancel)) }
        ActionButton(pause) { Text(stringResource(if (paused) R.string.transfer_resume else R.string.player_pause)) }
      }
    }
  }
}

private val verses = listOf("At the waterline", "A light across the bay", "Footprints in the tide", "The morning rolls away")
  .mapIndexed { index, text -> LyricLine(index * 4000L, text, voice = 1 + index % 2) }

@Composable
private fun Lyrics(style: Style, playing: Boolean, time: Int, toggle: () -> Unit, seek: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val deck = style.deck
  val ink = if (deck) Color.White else colors.onSurface
  Box(Modifier.fillMaxSize()) {
    if (style.classic) ClassicBackdrop(style, Modifier.matchParentSize())
    else if (deck) Box(Modifier.matchParentSize().background(Color(0xff10263f)))
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp, horizontal = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally) {
      Image(painterResource(R.drawable.palm28_azalea), null, Modifier.size(93.dp).shadow(3.dp))
      Text("North Sea  ·  06:48", Modifier.padding(vertical = 11.dp), color = ink, style = MaterialTheme.typography.titleMedium)
      Row(Modifier.fillMaxWidth().controls(style).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Transport(style, if (playing) R.string.player_pause else R.string.player_play, toggle, main = true, compact = true) { tint ->
          Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = tint)
        }
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
          Rail(style, time / 16000f, ink, if (style.classic) style.light() else colors.primary, true)
        }
        Timecode("0:%02d".format(time / 1000), ink)
      }
      verses.forEachIndexed { index, line ->
        val active = time / 4000 == index
        Box(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.lyrics_seek)) { seek(index * 4000) }
          .then(if (active && style.classic) Modifier.songSelection(style) else Modifier).padding(8.dp)) {
          Lyric(line, active, true, { time.toLong() })
        }
      }
    }
  }
}

private fun page(): ImageBitmap {
  val bitmap = Bitmap.createBitmap(760, 1000, Bitmap.Config.ARGB_8888)
  fun draw(canvas: AndroidCanvas) {
    canvas.drawColor(0xfff9f8f2.toInt())
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff143c43.toInt() }
    pen.textSize = 23f
    canvas.drawText("06   /   48                       N O R T H   S E A", 50f, 85f, pen)
    pen.isFakeBoldText = true
    pen.textSize = 72f
    canvas.drawText("Marine survey", 49f, 187f, pen)
    pen.isFakeBoldText = false
    pen.textSize = 28f
    canvas.drawText("Routes and observation points", 52f, 250f, pen)
    for (i in 0..15) {
      pen.color = android.graphics.Color.rgb(25, 82 + 7 * i, 88 + 6 * i)
      for (j in 0..16) {
        val x = 70f + 38f * j
        val y = 425f + 24f * i + 71f * kotlin.math.sin((j + .42f * i) / 3f)
        canvas.drawCircle(x, y, 4f + 1.5f * (j % 4), pen)
      }
    }
    pen.color = 0xff143c43.toInt()
    canvas.drawText("56° 12′ N     3° 40′ E", 52f, 940f, pen)
    canvas.drawText("01", 670f, 940f, pen)
  }
  val rendered = Build.VERSION.SDK_INT >= 30 && runCatching {
    val fd = Os.memfd_create("style-preview", 0)
    try {
      val document = PdfDocument()
      try {
        val page = document.startPage(PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create())
        try { draw(page.canvas) } finally { document.finishPage(page) }
        ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(fd)).use { document.writeTo(it) }
      } finally { document.close() }
      Os.lseek(fd, 0L, OsConstants.SEEK_SET)
      PdfRenderer(ParcelFileDescriptor.dup(fd)).use { renderer ->
        renderer.openPage(0).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
      }
    } finally { Os.close(fd) }
  }.isSuccess
  if (!rendered) draw(AndroidCanvas(bitmap))
  return bitmap.asImageBitmap()
}
