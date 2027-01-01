package com.local.filemanager.ui.viewer

import android.animation.ValueAnimator
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.Cover
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.ThumbnailLoader
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalReveal
import com.local.filemanager.ui.editor.CodePreview
import com.local.filemanager.ui.editor.code
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.excerpt
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.SelectionCheckGlyph
import com.local.filemanager.ui.icons.cover
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.consoleBar
import com.local.filemanager.ui.theme.consoleKey
import com.local.filemanager.ui.theme.radius
import com.local.filemanager.ui.theme.aquaColors
import com.local.filemanager.ui.theme.AeroClose
import com.local.filemanager.ui.theme.AeroFrame
import com.local.filemanager.ui.theme.aeroPane
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.xmbMotion
import com.local.filemanager.ui.theme.crystal
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val glassPanel = RoundedCornerShape(10.dp)
private val glassLight = Brush.verticalGradient(
  0f to Color(0xEA525457), .48f to Color(0xEC363739), .52f to Color(0xED262729), 1f to Color(0xF1161719),
)

private fun Modifier.hud() = background(glassLight, glassPanel)
  .border(1.dp, Color.White.copy(.31f), glassPanel)

@Composable
private fun PreviewWindow(close: () -> Unit, content: @Composable () -> Unit) {
  Dialog(
    onDismissRequest = close,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    if (LocalAqua.current) MaterialTheme(colorScheme = aquaColors(true, false)) {
      DialogBars()
      content()
    } else {
      DialogBars()
      content()
    }
  }
}

@Composable
fun QuickLook(
  entries: List<FileEntry>,
  start: String,
  onDismiss: () -> Unit,
  onOpen: (FileEntry) -> Unit,
  origin: Rect? = null,
  selected: Set<String> = emptySet(),
  keeper: String? = null,
  onSelect: ((String) -> Unit)? = null,
  archive: (@Composable (FileEntry) -> Unit)? = null,
) {
  val files = remember(entries) { entries.filterNot { it.isDirectory } }
  val first = remember(files, start) { files.indexOfFirst { it.path == start } }
  if (first < 0) {
    LaunchedEffect(start) { onDismiss() }
    return
  }
  val pager = rememberPagerState(initialPage = first) { files.size }
  val index = pager.currentPage.coerceIn(files.indices)
  val entry = files[index]
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val reveal = LocalReveal.current
  val xmb = LocalXmb.current
  val motion = if (xmb) xmbMotion() else LocalMotion.current && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
  fun select(page: Int) {
    scope.launch { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
  }
  val progress = remember(motion) { Animatable(if (motion) 0f else 1f) }
  var closing by remember { mutableStateOf(false) }
  var sharing by remember { mutableStateOf(false) }
  val ready = !closing && !sharing && !pager.isScrollInProgress
  val bounds = origin?.takeIf { !it.isEmpty && entry.path == start }
  val edge = origin?.let { maxOf(it.width, it.height).roundToInt().coerceIn(1, 512) }
  val sample = remember(motion, bounds, entry) {
    if (motion && bounds != null && edge != null) ThumbnailLoader.cached(ThumbnailLoader.cacheKey(entry, edge)) else null
  }
  val title = stringResource(R.string.quick_look)
  val aero = LocalAero.current
  val aqua = LocalAqua.current
  val console = LocalConsole.current
  val candidates = remember(files, archive == null) {
    if (archive != null) emptyList() else files.filter(::comparableFile)
  }
  var comparing by rememberSaveable { mutableStateOf(false) }
  if (comparing && candidates.size >= 2) {
    val split = remember(candidates, entry.path, selected) {
      val chosen = candidates.filter { it.path in selected || it.path == entry.path }
      if (chosen.size >= 2) chosen else candidates
    }
    Comparison(split, entry.path, false, { comparing = false })
    return
  }
  PreviewWindow({ closing = true }) {
    val view = LocalView.current
    SideEffect {
      val window = (view.parent as? DialogWindowProvider)?.window
      if (window != null && window.attributes.windowAnimations != 0) window.setWindowAnimations(0)
    }
    var offset by remember { mutableStateOf<Offset?>(null) }
    val measured = offset != null
    LaunchedEffect(closing, motion, measured) {
      if (motion && measured) progress.animateTo(if (closing) 0f else 1f, tween(if (closing) 180 else 300))
      if (closing) onDismiss()
    }
    val frame = if (aqua) Modifier.safeDrawingPadding().padding(7.dp) else Modifier
    Surface(
      color = when {
        aqua -> Color(0xE8121316)
        xmb -> Color.Black
        else -> MaterialTheme.colorScheme.surface
      },
      contentColor = if (xmb || aqua) Color.White else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.fillMaxSize().then(frame).semantics { paneTitle = title }
        .onPlaced { offset = it.positionInWindow() }.graphicsLayer {
          val t = progress.value
          val remaining = 1f - t
          val initial = if (bounds == null) .9f else maxOf(bounds.width / size.width, bounds.height / size.height)
          scaleX = initial * remaining + t
          scaleY = scaleX
          if (bounds != null) {
            val center = bounds.center - (offset ?: Offset.Zero)
            translationX = (center.x - size.width / 2f) * remaining
            translationY = (center.y - size.height / 2f) * remaining
          }
          alpha = (t * if (bounds == null) 3f else 8f).coerceAtMost(1f)
          shape = if (bounds != null && remaining > 0f) {
            val w = (bounds.width * remaining + size.width * t) / scaleX
            val h = (bounds.height * remaining + size.height * t) / scaleY
            val radius = ((if (aero || xmb || aqua) 2.dp else 14.dp).toPx() * remaining +
              (if (aqua) 10.dp.toPx() * t else 0f)) / scaleX
            GenericShape { area, _ ->
              val x = (area.width - w) / 2f
              val y = (area.height - h) / 2f
              addRoundRect(RoundRect(Rect(x, y, x + w, y + h), CornerRadius(radius)))
            }
          } else if (aqua) glassPanel else RoundedCornerShape(((if (aero || xmb) 5f else 36f) * remaining).dp)
          clip = true
        }.drawWithContent {
          drawContent()
          if (sample == null || bounds == null || progress.value >= .7f) return@drawWithContent
          val t = progress.value
          val initial = maxOf(bounds.width / size.width, bounds.height / size.height)
          val crop = maxOf(bounds.width / sample.width, bounds.height / sample.height)
          val fit = minOf(size.width / sample.width, size.height / sample.height)
          val zoom = (crop * (1f - t) + fit * t) / (initial * (1f - t) + t)
          val w = (sample.width * zoom).roundToInt()
          val h = (sample.height * zoom).roundToInt()
          drawImage(sample, dstOffset = IntOffset((size.width.toInt() - w) / 2, (size.height.toInt() - h) / 2),
            dstSize = IntSize(w, h), alpha = 1f - t / .7f)
        }.then(if (aqua) Modifier.border(1.dp, Color.White.copy(.36f), glassPanel) else Modifier),
    ) {
      val insets = if (aero) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        else Modifier.safeDrawingPadding()
      BoxWithConstraints(insets) {
        val compact = maxHeight < 420.dp && maxWidth >= 360.dp + 240.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
          val caption: @Composable RowScope.() -> Unit = {
            if (xmb) IconButton(onClick = { closing = true }, modifier = Modifier.label(R.string.properties_close)) {
              Symbol(R.drawable.xmb_glyph_circle, Modifier.size(25.dp))
            } else if (aqua) IconButton(onClick = { closing = true }) {
              Icon(Icons.Rounded.Close, stringResource(R.string.properties_close),
                Modifier.size(23.dp).background(Color.Black.copy(.55f), CircleShape)
                  .border(1.dp, Color.White.copy(.72f), CircleShape).padding(3.dp))
            } else if (!aero) IconButton(onClick = { closing = true },
              modifier = if (console == null) Modifier.crystal() else Modifier.consoleKey(console, false, false)) {
              Icon(Icons.Rounded.Close, stringResource(R.string.properties_close))
            }
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
              .then(if (aero) Modifier.padding(horizontal = 8.dp, vertical = 6.dp) else Modifier)) {
              Text(
                entry.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
              )
              val detail = remember(entry) {
                val size = formatSize(entry.sizeBytes)
                if (entry.lastModified <= 0L) size else "$size · ${formatDate(entry.lastModified)}"
              }
              Text(
                detail, style = MaterialTheme.typography.bodySmall,
                color = if (aero) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
              )
            }
            if (compact && files.size > 1) Files(index, files.size, Modifier, ::select)
            ActionButton(onClick = { onOpen(entry) }, enabled = ready) {
              Text(stringResource(when {
                archive == null -> R.string.quick_open
                entry.path in selected -> R.string.deselect_item
                else -> R.string.select_item
              }))
            }
            if (aero) AeroClose(true, { closing = true }, Modifier.align(Alignment.Top))
          }
          if (aero) AeroFrame(content = caption)
          else if (console != null) Row(
            Modifier.fillMaxWidth().consoleBar(console, true).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = caption,
          )
          else if (aqua) Row(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF515256), Color(0xFF27282A))))
              .padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = caption,
          )
          else Row(
            Modifier.fillMaxWidth().then(if (xmb) Modifier.background(Brush.verticalGradient(
              listOf(MaterialTheme.colorScheme.surface, Color.Black))).padding(horizontal = 10.dp, vertical = 7.dp)
              else Modifier.padding(12.dp)), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp), content = caption,
          )
          HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().weight(1f),
            pageSpacing = 12.dp,
            key = { files[it].path },
          ) { page ->
            Box(Modifier.fillMaxSize().graphicsLayer {
              val distance = if (motion) abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceAtMost(1f) else 0f
              scaleX = 1f - distance * 0.06f
              scaleY = scaleX
              alpha = 1f - distance * 0.35f
            }) {
              if (archive == null) {
                Preview(files[page], edge, active = page == index && ready)
                if (candidates.size >= 2 && page == index && comparableFile(entry)) {
                  IconButton({ comparing = true }, Modifier.align(Alignment.TopStart).padding(12.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape), enabled = ready) {
                    Icon(Icons.Rounded.Compare, stringResource(R.string.compare_files))
                  }
                }
              } else if (abs(page - index) <= 1) archive(files[page])
            }
          }
          Row(
            if (aqua) Modifier.padding(horizontal = 4.dp, vertical = 7.dp).hud().padding(horizontal = 3.dp)
            else if (console != null) Modifier.fillMaxWidth().consoleBar(console, false).padding(6.dp)
            else (if (aero) Modifier.fillMaxWidth().aeroPane().navigationBarsPadding()
            else if (xmb) Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black, MaterialTheme.colorScheme.surface)))
            else Modifier).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
          ) {
            if (!compact && files.size > 1) Files(index, files.size, Modifier.weight(1f, fill = false), ::select)
            if (onSelect != null) {
              val checked = entry.path in selected
              val kept = entry.path == keeper
              val action = when {
                kept -> R.string.storage_kept
                checked -> R.string.deselect_item
                else -> R.string.select_item
              }
              IconToggleButton(
                checked, { onSelect(entry.path) }, enabled = ready && !kept,
                modifier = Modifier.label(action),
              ) { SelectionCheckGlyph(checked) }
            }
            if (archive != null && selected.isNotEmpty()) Text(
              stringResource(R.string.selected_count, selected.size),
              Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
              style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (archive == null) IconButton(enabled = ready, onClick = {
              sharing = true
              scope.launch {
                val intent = withContext(Dispatchers.IO) {
                  FileSharing.buildShareIntent(context, listOf(File(entry.path)))
                }
                if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
                  Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
                }
                sharing = false
              }
            }) { Icon(Icons.Rounded.Share, stringResource(R.string.action_share)) }
            if (archive == null && reveal != null) IconButton(enabled = ready, onClick = {
              onDismiss()
              reveal(entry.path)
            }) { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_location)) }
          }
        }
      }
    }
  }
}

@Composable
internal fun ComparePhotos(files: List<FileEntry>, start: String, close: () -> Unit) {
  Comparison(files, start, true, close)
}

@Composable
internal fun CompareFiles(entries: List<FileEntry>, close: () -> Unit) {
  if (comparableFiles(entries)) Comparison(entries, entries.first().path, false, close)
  else LaunchedEffect(Unit) { close() }
}

@Composable
internal fun Comparison(files: List<FileEntry>, start: String, photos: Boolean, close: () -> Unit, conflict: Boolean = false) {
  if (files.size < 2) return
  val first = files.indexOfFirst { it.path == start }.coerceAtLeast(0)
  val a = rememberPagerState(initialPage = first) { files.size }
  val b = rememberPagerState(initialPage = (first + 1) % files.size) { files.size }
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  val console = LocalConsole.current
  val left = files[a.currentPage.coerceIn(files.indices)]
  val right = files[b.currentPage.coerceIn(files.indices)]
  val text = editable(left.name) && editable(right.name)
  var changes by rememberSaveable { mutableStateOf(false) }
  var metadata by rememberSaveable { mutableStateOf(false) }
  val title = stringResource(if (photos) R.string.photo_compare else R.string.compare_files)
  PreviewWindow(close) {
    if (metadata) MetadataInspector(listOf(left, right).distinctBy { it.path }) { metadata = false }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize().semantics { paneTitle = title }) {
      Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(if (console == null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().consoleBar(console, true),
          verticalAlignment = Alignment.CenterVertically) {
          IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.properties_close)) }
          Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (text) IconButton({ changes = !changes }) {
            Icon(if (changes) Icons.Rounded.VerticalSplit else Icons.Rounded.Difference,
              stringResource(if (changes) R.string.photo_split else R.string.git_status))
          }
          if (!conflict) IconButton({ metadata = true }) { Icon(Icons.Rounded.Info, stringResource(R.string.metadata_inspector)) }
          IconButton({
            val left = a.currentPage
            val right = b.currentPage
            scope.launch { a.scrollToPage(right); b.scrollToPage(left) }
          }) { Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.compare_swap)) }
        }
        if (changes && text) TextChanges(left, right, Modifier.weight(1f))
        else BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(colors.outlineVariant)) {
          val pane: @Composable (androidx.compose.foundation.pager.PagerState, Modifier) -> Unit = { pager, size ->
            Column(size.background(colors.surface), horizontalAlignment = Alignment.CenterHorizontally) {
              val entry = files[pager.currentPage.coerceIn(files.indices)]
              val label = if (conflict) stringResource(if (entry.path == start) R.string.paste_existing else R.string.paste_incoming)
                else entry.name
              Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              if (conflict) Text(entry.path, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), userScrollEnabled = files.size > 2,
                key = { files[it].path }) { page ->
                Preview(files[page], null, active = page == pager.currentPage && !pager.isScrollInProgress)
              }
              if (files.size > 2) Files(pager.currentPage, files.size, Modifier.widthIn(max = 280.dp)) {
                scope.launch { if (motion) pager.animateScrollToPage(it) else pager.scrollToPage(it) }
              }
            }
          }
          if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            pane(a, Modifier.fillMaxHeight().weight(1f))
            pane(b, Modifier.fillMaxHeight().weight(1f))
          } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            pane(a, Modifier.fillMaxWidth().weight(1f))
            pane(b, Modifier.fillMaxWidth().weight(1f))
          }
        }
      }
    }
  }
}

@Composable
private fun Files(index: Int, count: Int, modifier: Modifier, select: (Int) -> Unit) {
  Row(
    modifier.widthIn(max = 400.dp).crystal().padding(horizontal = if (LocalAqua.current) 0.dp else 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    IconButton(enabled = index > 0, onClick = { select(index - 1) }) {
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.quick_previous))
    }
    val label = stringResource(R.string.quick_position, index + 1, count)
    Text(
      "${index + 1} / $count", Modifier.weight(1f, fill = false).clearAndSetSemantics { contentDescription = label },
      style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    IconButton(enabled = index < count - 1, onClick = { select(index + 1) }) {
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.quick_next))
    }
  }
}

@Composable
internal fun Preview(
  entry: FileEntry, thumbnailSize: Int?, source: File? = null, active: Boolean = true, initialPage: Int = 0, line: Int = 0,
) {
  val context = LocalContext.current
  val file = source ?: remember(entry) { File(entry.path) }
  val type = remember(entry) { cover(entry.name) }
  val metrics = LocalResources.current.displayMetrics
  val edge = maxOf(metrics.widthPixels, metrics.heightPixels).coerceIn(1024, 1600)
  var page by rememberSaveable(entry, initialPage) { mutableIntStateOf(initialPage) }
  var count by remember(entry) { mutableIntStateOf(0) }
  var loading by remember(entry, page) { mutableStateOf(type != null || editable(entry.name)) }
  var image by remember(entry, page) { mutableStateOf<ImageBitmap?>(null) }
  var text by remember(entry) { mutableStateOf<Pair<String, Boolean>?>(null) }
  val thumbnail = remember(entry, thumbnailSize) {
    thumbnailSize?.let { ThumbnailLoader.cached(ThumbnailLoader.cacheKey(entry, it)) }
  }
  LaunchedEffect(entry, page, edge) {
    if (line > 0 || editable(entry.name)) {
      text = withContext(Dispatchers.IO) {
        runCatching {
          if (line > 0) sourceText(file).lineSequence().drop(line - 1).take(320).joinToString("\n").take(16384) to true
          else if (entry.name.endsWith(".json", true) && file.length() <= 128 * 1024L) sourceText(file) to false else excerpt(file)
        }.getOrNull()
      }
    }
    if (text == null && entry.sizeBytes > 0L) {
      when (type) {
        Cover.Image, Cover.Pdf -> {
          val result = render(file, page, edge)
          image = result?.first
          if (result != null) count = result.second
        }
        null -> Unit
        else -> if (source == null) image = ThumbnailLoader.load(context, entry, if (type == Cover.Video) 1024 else 512, type)
      }
    }
    loading = false
  }

  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      val picture = image
      val sample = text
      when {
        active && source == null && (type == Cover.Audio || type == Cover.Video) && sample == null && !loading ->
          PreviewPlayer(file, picture ?: thumbnail, type == Cover.Video)
        loading && thumbnail != null && page == 0 -> Image(thumbnail, null, Modifier.fillMaxSize())
        loading -> CircularProgressIndicator()
        sample != null && sample.first.isNotEmpty() -> Document(entry.name, sample.first, sample.second)
        sample != null -> Text(stringResource(R.string.quick_empty))
        picture != null && type != Cover.Apk && type != Cover.Audio -> {
          val zoom = remember(picture) { Zoom() }
          Picture(picture, entry.name, zoom, paging = true, source = file.takeIf { active && type == Cover.Image })
          ZoomButton(
            zoom, Modifier.align(Alignment.TopEnd).padding(12.dp)
              .then(if (LocalAqua.current) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)),
          )
        }
        source != null -> Text(stringResource(R.string.viewer_failed))
        else -> Details(file, picture)
      }
    }
    if (count > 1) Pages(page, count, Modifier.crystal(), compact = true) { page = it }
  }
}

@Composable
private fun Document(name: String, text: String, partial: Boolean) {
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(LocalConsole.current?.radius() ?: if (LocalAqua.current || LocalXmb.current) 2.dp else 24.dp)
  Column(
    Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 12.dp)
      .background(colors.surfaceContainer, shape).clip(shape),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
      Structured(name, text, partial) {
        if (code(name)) CodePreview(name, text) else SelectionContainer {
          Text(text, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp))
        }
      }
    }
    if (partial) Text(
      stringResource(R.string.quick_excerpt), Modifier.padding(12.dp),
      style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
    )
  }
}

@Composable
private fun Details(file: File, picture: ImageBitmap?) {
  val type = remember(file) { FileSharing.mimeTypeFor(file) }
  Column(
    Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (picture == null) {
      FileRowIcon(Modifier.size(88.dp), fileKindFor(file.name))
    } else {
      val app = file.extension.equals("apk", true)
      val side = if (app) 112.dp else 256.dp
      val frame = if ((LocalXmb.current || LocalAqua.current) && !app) Modifier.border(2.dp, Color.White).padding(2.dp)
        else Modifier.clip(RoundedCornerShape(12))
      Image(picture, file.name, Modifier.size(side).then(frame))
    }
    Text(
      if (type == "*/*") stringResource(R.string.properties_type_file) else type,
      style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
    )
    SelectionContainer {
      Text(
        file.path, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
}
