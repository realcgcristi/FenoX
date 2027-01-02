package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import android.animation.ValueAnimator
import android.os.Build
import android.os.Environment
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.HomeCategory.*
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.aero
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.LocalSounds
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter
import com.local.filemanager.ui.theme.ticks
import com.local.filemanager.ui.viewer.QuickLook
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

internal fun bladeArt(name: String): Int? = when (name) {
  "drive", "storage" -> R.drawable.blade28_memory
  "settings", "preferences" -> R.drawable.blade28_settings
  "appearance" -> R.drawable.blade28_customize
  "network", "remote" -> R.drawable.blade28_network_settings
  "language" -> R.drawable.aero_globe
  "search" -> R.drawable.aero_search
  "audio", "disc", "music" -> R.drawable.blade28_music
  "camera", "pictures", "image" -> R.drawable.blade28_pictures
  "video", "movies" -> R.drawable.blade28_videos
  "apps", "applications" -> R.drawable.blade28_apps
  "downloads", "update" -> R.drawable.blade28_active_downloads
  "recent" -> R.drawable.aero_history
  "bell" -> R.drawable.aero_bell
  "text", "documents", "pdf" -> R.drawable.blade28_documents
  "tags" -> R.drawable.aero_tag
  "trash" -> R.drawable.aero_trash
  "details" -> R.drawable.aero_info
  "folder" -> R.drawable.aero_folder
  "smart" -> R.drawable.aero_favorite
  "archive", "zips" -> R.drawable.aero_archive
  else -> null
}

private val hues = listOf(Color(0xFFFFB442), Color(0xFF72DE55), Color(0xFF62B5FF), Color(0xFFBB94FA))
private val headingType = letter(Style.Blades, 23, 27, 445)
private val menuType = letter(Style.Blades, 17, 21, 510)
private val keyType = letter(Style.Blades, 15, 18, 455)
private val relief = Shadow(Color.Black.copy(.74f), Offset(1f, 2f), 3f)
private val silver = Color(0xFFB8BBBD)
private val face = Color(0xFF101A18)

private fun tone(night: Boolean) = if (night) Color.White else face

internal fun Modifier.bladePaper(page: Int, dark: Boolean) = drawWithCache {
  val hue = hues[page]
  val w = size.width
  val h = size.height
  val shade = lerp(hue, Color(0xFF202433), if (dark) .88f else .33f)
  val shine = if (dark) lerp(hue, Color(0xFF0F1722), .64f) else lerp(hue, Color.White, .12f)
  val body = Brush.verticalGradient(0f to lerp(shade, silver, if (dark) .05f else .34f), .31f to shine,
    .57f to lerp(shine, shade, .52f), .77f to lerp(shine, shade, .24f),
    1f to lerp(shade, silver, if (dark) .05f else .52f))
  val radius = w.coerceAtLeast(1f)
  val glow = Brush.radialGradient(listOf(hue.copy(if (dark) .19f else .61f), Color.Transparent),
    Offset(w * .86f, w * .40f), radius * .53f)
  val veil = Brush.radialGradient(0f to Color.Transparent, .22f to Color.Transparent,
    .35f to shade.copy(.32f), .48f to shine.copy(.66f), .66f to shade.copy(.39f),
    .79f to shine.copy(.47f), 1f to Color.Transparent, center = Offset(w * .62f, w * .47f), radius = radius * if (h > w) .82f else .69f)
  val streak = Brush.linearGradient(0f to Color.Transparent, .13f to Color.White.copy(.06f),
    .144f to Color.Transparent, .156f to Color.White.copy(.055f), .172f to Color.Transparent,
    start = Offset.Zero, end = Offset(radius, radius * .62f))
  val edges = Brush.horizontalGradient(0f to Color.Black.copy(.32f), .046f to Color.Transparent,
    .954f to Color.Transparent, 1f to Color.Black.copy(.32f))
  onDrawBehind {
    drawRect(body)
    scale(1f, h / radius, Offset.Zero) {
      drawRect(glow, size = Size(w, w))
      drawRect(veil, size = Size(w, w))
    }
    drawRect(streak)
    drawRect(edges)
  }
}

internal fun Modifier.bladeSelection(dark: Boolean) = drawWithCache {
  val color = if (dark) Color(0xFF071525) else Color.White
  val beam = Brush.horizontalGradient(0f to color.copy(.09f), .26f to color.copy(.50f),
    .50f to color.copy(.75f), .8f to color.copy(.29f), 1f to color.copy(.06f))
  val glint = Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(.9f), Color.Transparent))
  val line = .85.dp.toPx()
  val shadow = Brush.verticalGradient(listOf(Color.Black.copy(.35f), Color.Transparent),
    size.height, size.height + 4.dp.toPx())
  onDrawBehind {
    drawRect(beam)
    drawRect(glint, size = Size(size.width, line))
    drawRect(glint, Offset(0f, size.height - line), Size(size.width, line))
    drawRect(shadow, Offset(0f, size.height), Size(size.width, 4.dp.toPx()))
  }
}

@Composable
internal fun BladeButton(letter: Char, modifier: Modifier) {
  val color = when (letter.uppercaseChar()) {
    'A' -> Color(0xFF77DE46)
    'B' -> Color(0xFFFF4E48)
    'X' -> Color(0xFF42A5FF)
    else -> Color(0xFFFFD81C)
  }
  Box(modifier.drawWithCache {
    val r = size.minDimension / 2
    val jewel = Brush.radialGradient(0f to lerp(color, Color.White, .62f),
      .56f to color, .86f to lerp(color, Color.Black, .37f), 1f to color,
      center = size.center + Offset(-r * .09f, -r * .09f), radius = (r * 1.14f).coerceAtLeast(1f))
    val gloss = Brush.verticalGradient(listOf(Color.White.copy(.89f), Color.White.copy(.08f)), 0f, r)
    onDrawBehind {
      drawCircle(Color.Black.copy(.30f), r, center + Offset(.5.dp.toPx(), 1.dp.toPx()))
      drawCircle(jewel, r)
      drawCircle(Color.Black.copy(.42f), r, style = Stroke(.7.dp.toPx()))
      drawOval(gloss, center - Offset(r * .63f, r * .9f), Size(1.26f * r, .8f * r))
    }
  }.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
    BasicText(letter.toString(), Modifier.fillMaxSize(.88f).wrapContentHeight(),
      style = menuType.copy(color = Color(0xFF151B17), textAlign = TextAlign.Center, lineHeight = TextUnit.Unspecified),
      autoSize = TextAutoSize.StepBased(8.sp, 24.sp, 1.sp), maxLines = 1)
  }
}

private fun Modifier.chrome() = background(Brush.verticalGradient(listOf(Color(0xFFC8C9CB),
  Color(0xFFACAFB2), Color(0xFFC4C6C7), Color(0xFFA8ABAD))))

private const val bow = .38f

private fun Modifier.ribbon(index: Int, active: Boolean, mirror: Boolean) = graphicsLayer {
  scaleX = if (mirror) -1f else 1f
}.drawWithCache {
  val w = size.width
  val h = size.height
  val arc = bow * w
  val body = Path().apply {
    moveTo(-arc, 0f)
    quadraticTo(arc, h * .5f, -arc, h)
    lineTo(w - arc, h)
    quadraticTo(w + arc, h * .5f, w - arc, 0f)
    close()
  }
  val tip = (if (active) .148f else .19f)
  fun edge(t: Float) = -arc * (1f - 2f * t) * (1f - 2f * t)
  val x = edge(tip)
  val y = tip * h
  val a = edge(.65f)
  val b = edge(.815f)
  val notch = Path().apply {
    moveTo(-arc, 0f)
    lineTo(w - arc, 0f)
    lineTo(x + w * .99f, y - w * .24f)
    quadraticTo(x + w, y, x + w * .73f, y)
    lineTo(x + w * .27f, y)
    quadraticTo(x, y, x + w * .015f, y + w * .24f)
    quadraticTo(w * .083f, (y + .65f * h) * .5f, a, .65f * h)
    cubicTo(a, h * .715f, w + b, h * .75f, w + b, h * .815f)
    quadraticTo(w - arc * .62f, h * .91f, w - arc, h)
    lineTo(-arc, h)
    quadraticTo(arc, h * .5f, -arc, 0f)
    close()
  }
  val hue = hues[index]
  val core = if (active) hue else Color(0xFFD4D5D6)
  val fill = Brush.verticalGradient(listOf(lerp(core, Color.Black, .42f), lerp(core, Color.White, .43f),
    core, lerp(core, silver, .33f), lerp(core, Color.Black, .47f)))
  val light = Brush.horizontalGradient(0f to Color.Transparent, .36f to Color.White.copy(.24f),
    .81f to Color.Transparent, 1f to Color.Black.copy(.20f))
  val aluminium = Brush.verticalGradient(0f to Color(0xFFB0AFAD), .086f to Color(0xFFF9F8F5),
    .39f to Color(0xFFF0EFF0), .73f to lerp(Color.White, hue, if (active) .2f else .04f),
    1f to Color(0xFFBEBFC1))
  val rim = Brush.horizontalGradient(0f to Color.Black.copy(.19f), .30f to Color.Transparent,
    .7f to Color.Transparent, 1f to Color.Black.copy(.12f), startX = -arc, endX = w)
  val hair = .8.dp.toPx()
  onDrawBehind {
    for (i in 1..4) drawPath(body, Color.Black.copy(.12f), style = Stroke(w * i * .12f))
    drawPath(body, fill)
    drawPath(body, light)
    drawPath(notch, aluminium)
    drawPath(notch, rim)
    drawPath(notch, Color.Black.copy(.33f), style = Stroke(hair * 1.65f))
    drawPath(body, Color.Black.copy(.49f), style = Stroke(hair * 1.35f))
  }
}

@Composable
private fun Rail(index: Int, label: String, current: Int, width: Dp, modifier: Modifier, turn: (Int) -> Unit) {
  val active = current == index
  val cap = with(LocalDensity.current) { (width * .76f).toSp().value }.coerceAtMost(if (active) 23f else 20f)
  val reverse = (index > current) != (LocalLayoutDirection.current == LayoutDirection.Rtl)
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Box(modifier.selectable(active, source, null, role = Role.Tab) { turn(index) }) {
    Box(Modifier.matchParentSize().ribbon(index, active || pressed || focused, reverse))
    Box(Modifier.fillMaxSize().layout { measurable, c ->
      val length = (c.maxHeight * .42f).roundToInt()
      val item = measurable.measure(Constraints.fixed(length, c.maxWidth))
      val start = (c.maxHeight * if (active) .177f else .217f).roundToInt()
      layout(c.maxWidth, c.maxHeight) {
        val offset = (c.maxWidth * if (active) .095f else .066f).roundToInt()
        item.place((c.maxWidth - length) / 2 + if (reverse) offset else -offset, start + (length - c.maxWidth) / 2)
      }
    }.rotate(90f), contentAlignment = Alignment.CenterStart) {
      BasicText(label.lowercase(LocalConfiguration.current.locales[0]), maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = headingType.copy(lineHeight = TextUnit.Unspecified, color = if (active) face else Color(0xFF464849),
          shadow = Shadow(Color.White.copy(.85f), Offset(1f, -1f), 1f)),
        autoSize = TextAutoSize.StepBased(minOf(cap, 9f).sp, cap.sp, 1.sp))
    }
  }
}

internal val silverInk = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
  .13f, .43f, .05f, 0f, 107f,
  .13f, .43f, .05f, 0f, 107f,
  .13f, .43f, .05f, 0f, 107f,
  0f, 0f, 0f, 1f, 0f,
)))

private fun HomeLink.bladeIcon() = when (category) {
  Documents -> R.drawable.blade28_documents
  Apps -> R.drawable.blade28_apps
  Downloads -> R.drawable.blade28_active_downloads
  Audio -> R.drawable.blade28_music
  Images -> R.drawable.blade28_pictures
  Video -> R.drawable.blade28_videos
  Remote -> R.drawable.blade28_network_settings
  InternalStorage -> R.drawable.blade28_memory
  else -> when (key) {
    "Blades/settings" -> R.drawable.blade28_settings
    "Blades/edit" -> R.drawable.blade28_customize
    else -> aero(icon.name) ?: R.drawable.aero_folder
  }
}

@Composable
private fun Relief(link: HomeLink, modifier: Modifier) {
  val painter = painterResource(link.bladeIcon())
  Box(modifier) {
    Image(painter, null, Modifier.matchParentSize().offset(.6.dp, .9.dp),
      colorFilter = ColorFilter.tint(Color.Black.copy(.63f)))
    Image(painter, null, Modifier.matchParentSize(), colorFilter = silverInk)
  }
}

@Composable
private fun Legend(label: String, color: Color, modifier: Modifier = Modifier,
  size: Int = 17, shadow: Boolean = false, lines: Int = 1, min: Int = 12) {
  BasicText(label, modifier, style = (if (size > 19) headingType else if (shadow) keyType else menuType)
    .copy(color = color, lineHeight = TextUnit.Unspecified, shadow = if (shadow) relief else null),
    autoSize = TextAutoSize.StepBased(min.sp, size.sp, 1.sp),
    maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Mark(small: Boolean) {
  Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Box(Modifier.size(if (small) 23.dp else 40.dp).drawWithCache {
      val pearl = Brush.radialGradient(0f to Color.White, .42f to Color(0xFFD8DAD7),
        .80f to Color(0xFF848787), 1f to Color(0xFFE0E1DF), center = size.center,
        radius = size.minDimension * .5f)
      onDrawBehind {
        drawCircle(Color.Black.copy(.31f), center = center + Offset(1f, 2f))
        drawCircle(pearl)
      }
    }) {
      Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize().scale(1.34f),
        colorFilter = ColorFilter.tint(Color(0xFF438C0C)))
    }
    Legend(stringResource(R.string.app_name), Color.White, size = if (small) 15 else 24, shadow = true)
  }
}

private fun Modifier.ridge(bottom: Boolean) = drawWithCache {
  val depth = 3.dp.toPx()
  val line = .7.dp.toPx()
  val shadow = Brush.verticalGradient(listOf(Color.Black.copy(.19f), Color.Transparent))
  onDrawBehind {
    val y = if (bottom) size.height else 0f
    drawRect(shadow, Offset(0f, y), Size(size.width, depth))
    drawRect(Color.Black.copy(.23f), Offset(0f, y - line), Size(size.width, line))
    drawRect(Color.White.copy(.24f), Offset(0f, y), Size(size.width, line))
  }
}

@Composable
private fun Profile(disk: StorageInfo, entry: HomeLink, selected: Boolean, dark: Boolean, select: () -> Unit) {
  val known = disk.totalBytes > 0L
  val title = if (known) stringResource(R.string.storage_used_percent, disk.usedPercent) else stringResource(R.string.loading)
  val background = if (dark) Color(0xFF112323) else Color.White
  val shape = RoundedCornerShape(6.dp)
  val trim = if (selected) Color(0xFFFFDF76) else Color.Black.copy(.41f)
  Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(shape)
    .background(Brush.horizontalGradient(listOf(background.copy(.11f), background.copy(.65f), background.copy(.12f))))
    .border(if (selected) 2.dp else 1.4.dp, trim, shape)
    .onFocusChanged { if (it.isFocused) select() }
    .clickable(role = Role.Button) {
      select()
      entry.open()
    }.semantics { this.selected = selected }) {
    Legend(entry.title, face, Modifier.fillMaxWidth().background(
      Brush.horizontalGradient(listOf(Color(0xFFF9CB53), Color(0xFFFBE58B), Color(0xBBB2D97B))))
      .padding(horizontal = 8.dp, vertical = 2.dp), size = 17, lines = 2)
    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(Modifier.size(42.dp).background(Color(0xFF48504C))
        .border(1.dp, Color.Black.copy(.56f)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.aero_computer), null, Modifier.fillMaxSize(.89f))
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Legend(title, tone(dark), size = 14, min = 10)
        if (known) {
          Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.Black.copy(.44f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(disk.usedPercent.coerceIn(0, 100) / 100f)
              .background(Brush.verticalGradient(listOf(Color(0xFFD0FF7D), Color(0xFF86CD22), Color(0xFF397100)))))
          }
          Legend(entry.detail, tone(dark), size = 14, min = 10)
        }
      }
    }
  }
}

@Composable
private fun Option(link: HomeLink, picked: Boolean, dark: Boolean, wide: Boolean, minimum: Dp,
  select: () -> Unit, more: (() -> Unit)?) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val glow = if (picked || focus || down) Modifier.bladeSelection(dark) else Modifier.ridge(true)
  val size = link.detail.takeIf {
    !wide && link.category in listOf(Images, Audio, Video, Downloads, Documents, Apps)
  }
  Row(Modifier.fillMaxWidth().then(glow).onFocusChanged { if (it.isFocused) select() }
    .combinedClickable(interactionSource = source, indication = null, role = Role.Button, onClick = {
      select()
      link.open()
    }, onLongClick = more, onLongClickLabel = stringResource(R.string.action_more))
    .semantics { selected = picked }.heightIn(min = minimum).padding(horizontal = 5.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Relief(link, Modifier.size(if (minimum >= 46.dp) 29.dp else 24.dp))
    Legend(link.title, tone(dark), Modifier.weight(1f), lines = 2)
    if (!size.isNullOrEmpty()) Legend(size, tone(dark).copy(.80f), Modifier.widthIn(max = 55.dp), size = 13, min = 10)
  }
}

@Composable
private fun Tray(link: HomeLink, dark: Boolean, height: Dp, picked: Boolean, select: () -> Unit) {
  val band = maxOf(27.dp * LocalDensity.current.fontScale, height * .57f).coerceIn(36.dp, height)
  Row(Modifier.fillMaxWidth().height(height).onFocusChanged { if (it.isFocused) select() }
    .clickable(role = Role.Button) {
      select()
      link.open()
    }.semantics { selected = picked }
    .padding(start = 4.dp).drawWithCache {
      val area = band.toPx().coerceAtMost(size.height)
      val start = size.height * .15f
      val top = Offset(start, (size.height - area) / 2)
      val slot = Size(size.width - start, area)
      val radius = CornerRadius(area * .5f)
      val inner = Brush.verticalGradient(listOf(Color.Black.copy(.19f), Color.Transparent,
        Color.White.copy(.12f), Color.Black.copy(.15f)), top.y, top.y + area)
      onDrawBehind {
        drawRoundRect(inner, top, slot, radius)
        if (picked) drawRoundRect(Color.White.copy(if (dark) .16f else .53f), top, slot, radius)
        drawRoundRect(if (picked) Color.White else Color.Black.copy(.23f), top, slot, radius,
          style = Stroke(1.dp.toPx()))
      }
    }, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(minOf(height * .85f, 50.dp)).clip(CircleShape).background(
      Brush.verticalGradient(listOf(Color.Black.copy(.2f), Color.White.copy(.09f), Color.Black.copy(.12f))))
      .border(1.dp, Color.Black.copy(.21f), CircleShape), contentAlignment = Alignment.Center) {
      Relief(link, Modifier.fillMaxSize(.55f))
    }
    Legend(link.title, tone(dark), Modifier.weight(1f).padding(start = 5.dp, end = 12.dp).heightIn(max = band),
      size = 15, lines = 2, min = 9)
  }
}

@Composable
private fun Hint(letter: Char, label: String, start: Boolean, modifier: Modifier, click: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Row(modifier.clickable(source, null, role = Role.Button, onClick = click)
    .padding(horizontal = 2.dp).scale(if (down) .94f else 1f),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp,
      if (start) Alignment.Start else Alignment.End)) {
    if (start) BladeButton(letter, Modifier.size(20.dp))
    Legend(label, if (focused || down) Color(0xFFFFDF73) else Color.White,
      Modifier.weight(1f, fill = false), size = 16, shadow = true, min = 10)
    if (!start) BladeButton(letter, Modifier.size(20.dp))
  }
}

@Composable
private fun Commands(height: Dp, bottom: Dp, inset: Dp, gap: Dp, secondary: String, action: () -> Unit,
  search: () -> Unit, back: () -> Unit, open: () -> Unit) {
  Row(Modifier.fillMaxWidth().height(height + bottom).background(Color.Black.copy(.22f),
    RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).ridge(false)
    .padding(start = inset, end = inset, bottom = bottom), horizontalArrangement = Arrangement.spacedBy(gap)) {
    Column(Modifier.weight(1f)) {
      Hint('Y', secondary, true, Modifier.weight(1f).fillMaxWidth(), action)
      Hint('X', stringResource(R.string.search), true, Modifier.weight(1f).fillMaxWidth(), search)
    }
    Column(Modifier.weight(1f)) {
      Hint('B', stringResource(R.string.player_back), false, Modifier.weight(1f).fillMaxWidth(), back)
      Hint('A', stringResource(R.string.select_item), false, Modifier.weight(1f).fillMaxWidth(), open)
    }
  }
}

@Composable
private fun HomeLink.detail(stats: HomeStats): String {
  val group = when (category) {
    Images -> stats.images
    Video -> stats.video
    Audio -> stats.audio
    Apps -> stats.apps
    Documents -> stats.documents
    Downloads -> stats.downloads
    NewFiles -> stats.newFiles
    else -> null
  } ?: return detail
  if (detail == stringResource(R.string.loading)) return detail
  val count = pluralStringResource(R.plurals.items_count, group.count, group.count)
  return count + " · " + formatSize(group.sizeBytes)
}

@Composable
private fun Recent(link: HomeLink, dark: Boolean, launch: (FileEntry, List<FileEntry>) -> Unit) {
  val context = LocalContext.current
  val path = when {
    link.category == Downloads -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
    link.key.startsWith('/') -> link.key
    else -> return
  }
  val files by produceState<List<FileEntry>>(emptyList(), path) {
    value = emptyList()
    kotlinx.coroutines.delay(220)
    value = withContext(Dispatchers.IO) {
      try {
        FileRepository(context).listDirectory(path).filterNot { it.isDirectory }
          .sortedByDescending { it.lastModified }.take(3)
      } catch (_: IOException) {
        emptyList()
      } catch (_: SecurityException) {
        emptyList()
      }
    }
  }
  var preview by remember(path) { mutableStateOf<String?>(null) }
  for (file in files) {
    Row(Modifier.fillMaxWidth().ridge(true).clickable(onClickLabel = stringResource(R.string.quick_look)) {
      preview = file.path
    }.heightIn(min = 45.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Thumbnail(file, Modifier.size(35.dp))
      Legend(file.name, tone(dark), Modifier.weight(1f), size = 14, lines = 2)
    }
  }
  preview?.let { file ->
    QuickLook(files, file, { preview = null }, { entry ->
      preview = null
      launch(entry, files)
    })
  }
}

@Composable
private fun Details(link: HomeLink, stats: HomeStats, dark: Boolean, access: Boolean,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?, modifier: Modifier) {
  Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 5.dp)) {
    Box(Modifier.fillMaxWidth().height(78.dp).ridge(true), contentAlignment = Alignment.Center) {
      Mark(false)
    }
    Legend(link.title, tone(dark), Modifier.padding(top = 8.dp), size = 19, lines = 2)
    val more = if (link.category == InternalStorage && !access) stringResource(R.string.permission_body)
      else link.detail(stats)
    if (more.isNotEmpty()) Legend(more, tone(dark), Modifier.padding(vertical = 4.dp), size = 16, lines = 4)
    if (access && launch != null) Recent(link, dark, launch)
  }
}

@Composable
private fun Guide(page: Int, dark: Boolean, link: HomeLink, links: Shortcuts, stats: HomeStats,
  remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?, close: () -> Unit) {
  Dialog(close) {
    val ink = tone(dark)
    val cap = RoundedCornerShape(13.dp)
    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(cap).bladePaper(page, dark)
      .border(1.dp, silver, cap)) {
      Row(Modifier.fillMaxWidth().background(Color.Black.copy(.35f)).ridge(true).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Relief(link, Modifier.size(31.dp))
        Legend(link.title, Color.White, Modifier.weight(1f).semantics { heading() }, 19, true, lines = 2)
      }
      Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        val detail = link.detail(stats)
        if (detail.isNotEmpty()) Legend(detail, ink, Modifier.padding(vertical = 9.dp), size = 15, lines = 4)
        if (launch != null) Recent(link, dark) { file, files ->
          close()
          launch(file, files)
        }
        val layout = links.layout
        val pinned = link in links.pinned
        val pin = stringResource(if (pinned) R.string.home_unpin else R.string.home_pin, link.title)
        GuideItem(pin, ink) {
          close()
          links.save(layout.copy(pins = if (pinned) layout.pins - link.key else layout.pins + link.key))
        }
        GuideItem(stringResource(R.string.home_hide, link.title), ink) {
          close()
          links.save(layout.copy(hidden = layout.hidden + link.key))
        }
        if (link.category == null && link.key.startsWith('/')) {
          GuideItem(stringResource(R.string.action_remove_bookmark), ink) {
            close()
            remove(link.key)
          }
        }
      }
      Row(Modifier.fillMaxWidth().height(50.dp).background(Color.Black.copy(.27f)).padding(horizontal = 8.dp)) {
        Hint('B', stringResource(R.string.player_back), true, Modifier.weight(1f).fillMaxHeight(), close)
        Hint('A', stringResource(R.string.quick_open), false, Modifier.weight(1f).fillMaxHeight()) {
          close()
          link.open()
        }
      }
    }
  }
}

@Composable
private fun GuideItem(label: String, ink: Color, click: () -> Unit) {
  Box(Modifier.fillMaxWidth().ridge(true).clickable(role = Role.Button, onClick = click)
    .heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
    Legend(label, ink, size = 16, lines = 2)
  }
}

private data class Bounds(val top: Dp, val bottom: Dp, val inset: Dp, val hinge: Dp?, val area: Dp)

@Composable
private fun BladePage(
  page: Int, title: String, rows: List<HomeLink>, links: Shortcuts, stats: HomeStats, bounds: Bounds,
  visible: Boolean, dark: Boolean, access: Boolean, refreshing: Boolean, motion: Boolean,
  drives: @Composable () -> Unit, back: () -> Unit, search: () -> Unit, refresh: () -> Unit,
  remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
) {
  val profile = rows.first().category == InternalStorage
  val area = bounds.area
  val tray = links.analysis?.takeIf { page != 3 && area >= 295.dp }
  val first = if (profile && access) rows.getOrNull(1) ?: rows.first() else rows.first()
  var cursor by rememberSaveable { mutableStateOf(first.key) }
  val picked = tray?.takeIf { it.key == cursor } ?: rows.firstOrNull { it.key == cursor } ?: first
  var active by rememberSaveable { mutableStateOf<String?>(null) }
  val context = rows.firstOrNull { it.key == active }
  val sound = LocalSounds.current
  val list = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val focus = remember { FocusRequester() }
  fun editable(row: HomeLink) = access && row !== tray && row.category != InternalStorage &&
    (page != 3 || row.category != null)
  val canEdit = editable(picked)
  val y = stringResource(when {
    canEdit -> R.string.action_more
    refreshing -> R.string.loading
    else -> R.string.refresh
  })
  fun secondary() {
    if (canEdit) active = picked.key else if (!refreshing) refresh()
  }
  fun step(delta: Int) {
    val current = if (picked == tray) rows.size else rows.indexOf(picked)
    val target = current + delta
    val next = rows.getOrNull(target) ?: tray?.takeIf { target == rows.size } ?: return
    focus.requestFocus()
    cursor = next.key
    sound?.scroll()
    if (next === tray) return
    val view = list.layoutInfo
    val item = view.visibleItemsInfo.firstOrNull { it.index == target }
    if (item != null && item.offset >= view.viewportStartOffset &&
      item.offset + item.size <= view.viewportEndOffset) return
    scope.launch {
      val offset = if (item == null || delta < 0) 0 else (item.size - view.viewportEndOffset).coerceAtMost(0)
      if (motion) list.animateScrollToItem(target, offset) else list.scrollToItem(target, offset)
    }
  }
  LaunchedEffect(visible) { if (visible) focus.requestFocus() }
  BoxWithConstraints(Modifier.fillMaxSize().bladePaper(page, dark)
    .onPreviewKeyEvent {
      if (!visible || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
      when (it.key) {
        Key.DirectionDown -> step(1)
        Key.DirectionUp -> step(-1)
        Key.ButtonX -> search()
        Key.ButtonY -> secondary()
        Key.Escape, Key.ButtonB -> back()
        else -> return@onPreviewKeyEvent false
      }
      true
    }.onKeyEvent {
      if (!visible || it.type != KeyEventType.KeyDown) return@onKeyEvent false
      when (it.key) {
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> picked.open()
        else -> return@onKeyEvent false
      }
      true
    }.focusRequester(focus).focusable()) {
    val top = bounds.top
    val bottom = bounds.bottom
    val inset = bounds.inset
    val fold = LocalFold.current
    val horizontal = fold?.vertical == false
    val two = !horizontal && (maxWidth - 2 * inset >= 405.dp || fold?.vertical == true)
    val compact = area < 420.dp
    val header = (area * .109f).coerceIn(35.dp, 72.dp)
    val footer = (area * .17f).coerceIn(if (area < 300.dp) 58.dp else 72.dp, 104.dp)
    val side = maxWidth - inset * 2
    val gap = fold?.gap ?: (side * .035f).coerceIn(12.dp, 25.dp)
    val left = (bounds.hinge?.minus(inset + 8.dp) ?: (side - gap) / 2)
      .coerceIn(0.dp, (side - gap).coerceAtLeast(0.dp))
    val trayHeight = if (tray == null) 0.dp else (area * .12f).coerceIn(45.dp, 77.dp)
    val itemHeight = if (compact) 39.dp else (area * .077f).coerceIn(46.dp, 58.dp)
    val leftPane = @Composable { modifier: Modifier ->
      LazyColumn(modifier, state = list) {
        itemsIndexed(rows, key = { _, row -> row.key }) { index, link ->
          val selected = link === picked
          val select = { cursor = link.key }
          if (profile && index == 0) Profile(stats.storage, link, selected, dark, select)
          else Option(link, selected, dark, two || side < 227.dp, itemHeight, select,
            if (editable(link)) ({
              cursor = link.key
              active = link.key
            }) else null)
        }
        if (access && page == 1) item { drives() }
        if (!two && !horizontal && !access) item {
          Legend(stringResource(R.string.permission_body), tone(dark),
            Modifier.padding(vertical = 11.dp), size = 15, lines = 5)
        }
      }
    }
    val details = @Composable { modifier: Modifier ->
      Details(picked, stats, dark, access, launch?.takeIf { visible && !refreshing }, modifier)
    }
    Column(Modifier.fillMaxSize()) {
      Row(Modifier.fillMaxWidth().height(top + header).background(
        Brush.verticalGradient(listOf(Color.Black.copy(.16f), Color.Black.copy(.39f))),
        RoundedCornerShape(bottomStart = 15.dp, bottomEnd = 15.dp)).ridge(true)
        .padding(start = inset + 3.dp, end = inset + 3.dp, top = top),
        verticalAlignment = Alignment.CenterVertically) {
        Legend(title, Color.White, Modifier.weight(1f).semantics { heading() }, size = 23, shadow = true)
        if (!two && side >= 185.dp) {
          Spacer(Modifier.width(10.dp))
          Mark(true)
        }
      }
      val body = Modifier.weight(1f).fillMaxWidth().padding(horizontal = inset)
      when {
        two -> Row(body, horizontalArrangement = Arrangement.spacedBy(gap)) {
          leftPane(Modifier.width(left).fillMaxHeight())
          details(Modifier.weight(1f).fillMaxHeight())
        }
        horizontal -> {
          val upper = (fold.start - top - header - 8.dp).coerceIn(0.dp,
            (area - header - footer - trayHeight - gap).coerceAtLeast(0.dp))
          Column(body, verticalArrangement = Arrangement.spacedBy(gap)) {
            leftPane(Modifier.fillMaxWidth().height(upper))
            details(Modifier.fillMaxWidth().weight(1f))
          }
        }
        else -> leftPane(body)
      }
      if (tray != null) Box(Modifier.padding(horizontal = inset)
        .then(if (bounds.hinge != null) Modifier.width(left) else Modifier)) {
        Tray(tray, dark, trayHeight, picked === tray) { cursor = tray.key }
      }
      Commands(footer, bottom, inset, if (two) gap else 4.dp, y, ::secondary, search, back, picked.open)
    }
    if (context != null) Guide(page, dark, context, links, stats, remove, launch) { active = null }
  }
}

@Composable
internal fun Blades(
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
  val disk = stats.storage
  val free = if (disk.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)) else ""
  val storage = HomeLink(InternalStorage, stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    Icons.Rounded.Storage, free) { if (access) open(InternalStorage) else grant() }
  val section = listOf(stringResource(R.string.settings_appearance), stringResource(R.string.settings_languages_and_input),
    stringResource(R.string.settings_about)).joinToString("\n") { "• $it" }
  val options = HomeLink(null, stringResource(R.string.settings), Icons.Rounded.Settings, section, "Blades/settings", settings)
  val titles = listOf(stringResource(R.string.home_actions), stringResource(R.string.home),
    stringResource(R.string.blades_media), options.title)
  val pager = rememberPagerState(initialPage = 1) { titles.size }
  val scope = rememberCoroutineScope()
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val motion = LocalMotion.current && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
  val settle = tween<Float>(if (motion) 260 else 0, easing = LinearOutSlowInEasing)
  val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
  val safe = WindowInsets.safeDrawing.asPaddingValues()
  val fold = LocalFold.current
  fun turn(target: Int) {
    val index = target.coerceIn(titles.indices)
    if (pager.targetPage == index && !pager.isScrollInProgress) return
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
      if (motion) pager.animateScrollToPage(index, animationSpec = settle) else pager.scrollToPage(index)
    }
  }
  fun back() {
    if (pager.currentPage != 1) turn(1) else dispatcher?.onBackPressed()
  }
  BackHandler(pager.currentPage != 1) { turn(1) }
  ticks { pager.settledPage }
  Customize(links, trigger = { edit ->
    val customize = HomeLink(null, stringResource(R.string.home_customize), Icons.Rounded.Tune, "", "Blades/edit", edit)
    val shelves = listOf(
      listOf(storage) + links.actions + links.sections.getValue(R.string.bookmarks) + links.folders,
      listOf(storage) + links.pinned + links.categories,
      listOf(storage) + (links.categories + links.actions + links.pinned).filter {
        it.category in listOf(Images, Video, Audio, NewFiles, Opened)
      },
      listOfNotNull(options, customize.takeIf { access }, links.analysis) + links.network,
    )
    BoxWithConstraints(modifier.fillMaxSize().chrome()
      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
      .onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (it.nativeKeyEvent.keyCode) {
          android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_BUTTON_L1 ->
            turn(pager.targetPage + if (rtl) 1 else -1)
          android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_BUTTON_R1 ->
            turn(pager.targetPage + if (rtl) -1 else 1)
          else -> return@onPreviewKeyEvent false
        }
        true
      }) {
      val wide = maxWidth >= 605.dp
      val rail = if (wide) (maxWidth * .046f).coerceIn(31.dp, 62.dp)
        else (maxWidth * .079f).coerceIn(20.dp, 33.dp)
      val outer = if (wide) (maxWidth * .052f).coerceAtMost(114.dp) else rail * .48f
      val curve = rail * bow
      val span = (maxWidth - outer * 2 - rail * 4).coerceAtLeast(1.dp)
      val viewport = span + curve * 2
      val inset = curve + (span * .037f).coerceIn(8.dp, 28.dp)
      val top = safe.calculateTopPadding()
      val bottom = safe.calculateBottomPadding()
      val area = (maxHeight - top - bottom).coerceAtLeast(0.dp)
      val hinge = fold?.takeIf { it.vertical }?.let {
        if (rtl) maxWidth - it.end + safe.calculateLeftPadding(LayoutDirection.Ltr)
        else it.start - safe.calculateLeftPadding(LayoutDirection.Ltr)
      }
      fun position() = pager.currentPage + pager.currentPageOffsetFraction
      HorizontalPager(pager, Modifier.fillMaxHeight().width(viewport).offset {
        IntOffset((outer + rail * (position() + 1f) - curve).roundToPx(), 0)
      }, pageSpacing = rail - curve * 2,
        flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = settle)) { index ->
        val start = outer + rail * (index + 1) - curve
        BladePage(index, titles[index], shelves[index], links, stats, Bounds(top, bottom, inset, hinge?.minus(start), area),
          pager.settledPage == index, dark, access, refreshing, motion, drives, ::back,
          if (access) search else grant, refresh, remove, launch)
      }
      for ((index, title) in titles.withIndex()) {
        Rail(index, title, pager.currentPage, rail, Modifier.width(rail).fillMaxHeight().offset {
          val travel = (index - position()).coerceIn(0f, 1f)
          IntOffset((outer + rail * index + span * travel).roundToPx(), 0)
        }, ::turn)
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
  })
}
