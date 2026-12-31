package com.local.filemanager.ui.home

import android.animation.ValueAnimator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.LocalFold
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.flex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import java.text.SimpleDateFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val mint = Color(0xFF39EDA6)
private val readout = flex(13, 16, 580, 98f, 90f)
private val title = flex(17, 21, 660, 102f, 96f)
private val button = flex(19, 23, 680, 104f, 100f)

@Composable
private fun Sprite(id: Int, x: Int, y: Int, side: Int, modifier: Modifier) {
  val image = ImageBitmap.imageResource(id)
  Canvas(modifier) {
    drawImage(image, IntOffset(x, y), IntSize(side, side),
      dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
  }
}

@Composable
internal fun DsApplet(index: Int, modifier: Modifier) {
  Sprite(R.drawable.ds27_applets, index.coerceIn(0, 4) * 42, 0, 32, modifier)
}

@Composable
private fun Lattice(dark: Boolean, black: Boolean, modifier: Modifier) {
  val mask = ImageBitmap.imageResource(R.drawable.ds27_mask)
  Spacer(modifier.drawWithCache {
    val wash = Brush.verticalGradient(when {
      black -> listOf(Color.Black, Color.Black)
      dark -> listOf(Color(0xFF303239), Color(0xFF15161C))
      else -> listOf(Color(0xFFF9F9FA), Color(0xFFDFDFE4), Color(0xFFCBCBD7))
    })
    val step = (size.width / 6.35f).coerceIn(34.dp.toPx(), 110.dp.toPx())
    val dim = step.roundToInt()
    val stamp = IntSize(dim, dim)
    val origin = (size.height - step) / 2f % step
    val strip = Brush.verticalGradient(
      0f to Color.White.copy(.65f), .19f to Color.Transparent,
      .8f to Color.Transparent, 1f to Color.White.copy(.4f))
    val maskColor = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
      0f, 0f, 0f, 0f, 255f,
      0f, 0f, 0f, 0f, 255f,
      0f, 0f, 0f, 0f, 255f,
      if (dark) .076f else .38f, 0f, 0f, 0f, 0f,
    )))
    onDrawBehind {
      drawRect(wash)
      if (!black) {
        for (row in -1..(size.height / step).toInt()) {
          for (col in -1..(size.width / step).toInt()) {
            val left = ((col + .13f) * step).roundToInt()
            val top = (row * step + origin).roundToInt()
            drawImage(mask, dstOffset = IntOffset(left + dim / 9, top + dim / 9), dstSize = stamp,
              colorFilter = maskColor)
            drawImage(mask, dstOffset = IntOffset(left, top), dstSize = stamp, colorFilter = maskColor)
          }
        }
        if (!dark) drawRect(strip)
      }
    }
  })
}

@Composable
private fun DsConnection() {
  val manager = LocalContext.current.getSystemService(ConnectivityManager::class.java)
  val network by produceState<NetworkCapabilities?>(null, manager) {
    if (manager == null) return@produceState
    val observer = object : ConnectivityManager.NetworkCallback() {
      override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
        value = caps
      }
      override fun onLost(network: Network) {
        value = null
      }
    }
    runCatching {
      value = manager.getNetworkCapabilities(manager.activeNetwork)
      manager.registerDefaultNetworkCallback(observer)
    }.getOrElse { return@produceState }
    awaitDispose { runCatching { manager.unregisterNetworkCallback(observer) } }
  }
  val connected = network != null
  val name = when {
    !connected -> "Offline"
    network?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> "VPN"
    network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
    network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true -> "Internet"
    network?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile"
    else -> "LAN"
  }
  val base = if (connected) Color(0xFF07ABEC) else Color(0xFF848B99)
  val sky = Brush.verticalGradient(listOf(lerp(base, Color.White, .38f), base, lerp(base, Color.Black, .19f)))
  Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(20.dp, 16.dp)) {
      val d = size.height
      drawCircle(base, d * .11f, Offset(.11f * d, .13f * d))
      drawLine(base, Offset(d * .11f, d * .34f), Offset(d * .11f, d * .91f), d * .095f)
      for (i in 0..2) {
        drawRoundRect(sky, Offset(d * (.29f + .3f * i), d * (.59f - .26f * i)),
          Size(d * .23f, d * (.33f + .26f * i)), CornerRadius(d * .045f))
      }
    }
    Text(name, Modifier.widthIn(min = 70.dp).background(sky, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
      style = readout, textAlign = TextAlign.Center, color = Color.White, maxLines = 1)
  }
}

@Composable
private fun Status(stats: HomeStats, dark: Boolean) {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  val now by produceState(System.currentTimeMillis(), context) {
    while (true) {
      value = System.currentTimeMillis()
      delay(60000L - value % 60000L)
    }
  }
  val date = remember(now, locale) {
    val instant = java.util.Date(now)
    val clock = DateFormat.getTimeFormat(context).format(instant)
    SimpleDateFormat("M/d (EEE)", locale).format(instant) + "  " + clock
  }
  val battery = remember(now) {
    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
  }
  val ink = if (dark) Color(0xFFE2E9F2) else Color(0xFF272B31)
  Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    DsConnection()
    val space = stats.storage
    if (space.totalBytes > 0) {
      val used = stringResource(R.string.storage_used_percent, space.usedPercent)
      Canvas(Modifier.padding(start = 4.dp).size(16.dp)) {
        drawCircle(Color(0xFFC79737))
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFF1A2), Color(0xFFE9B73C))), size.width * .42f)
        drawCircle(Color(0xFFB88C2E), size.width * .29f, style = Stroke(size.width * .045f))
        drawCircle(Color(0xFFFFFBAC), size.width * .1f)
      }
      val usage = java.text.NumberFormat.getPercentInstance(locale).format(space.usedPercent / 100.0)
      Text(usage, Modifier.clearAndSetSemantics { contentDescription = used }, style = readout, color = ink, maxLines = 1)
    }
    Text(date, Modifier.weight(1f), color = ink, style = readout, textAlign = TextAlign.End,
      maxLines = 1, overflow = TextOverflow.StartEllipsis)
    if (battery != null && battery in 0..100) {
      val percent = java.text.NumberFormat.getPercentInstance(locale).format(battery / 100.0)
      Canvas(Modifier.size(26.dp, 15.dp).semantics { contentDescription = percent }) {
        val w = size.width
        val h = size.height
        drawRoundRect(ink, Offset(0f, .29f * h), Size(.16f * w, .42f * h), CornerRadius(.08f * h))
        drawRoundRect(ink, Offset(w * .08f, 0f), Size(w * .92f, h), CornerRadius(.14f * h))
        drawRect(Color.White, Offset(w * .13f, h * .1f), Size(w * .82f, h * .8f))
        val fill = if (battery < 16) Color(0xFFFB5147) else Color(0xFF00AFE9)
        val paint = Brush.verticalGradient(listOf(lerp(fill, Color.White, .6f), fill, lerp(fill, Color.Black, .25f)))
        for (n in 0..3) {
          val at = Offset((.76f - .195f * n) * w, .18f * h)
          val extent = Size(.175f * w, .64f * h)
          if (battery > n * 25) drawRect(paint, at, extent) else drawRect(Color(0xFFDCE0EA), at, extent)
        }
      }
    }
  }
}

private fun Modifier.folder() = drawWithCache {
  val w = size.width
  val back = Path().apply {
    moveTo(0f, .32f * w)
    lineTo(0f, .18f * w)
    quadraticTo(0f, .1f * w, .08f * w, .1f * w)
    lineTo(.41f * w, .1f * w)
    lineTo(.45f * w, .16f * w)
    lineTo(.92f * w, .16f * w)
    quadraticTo(w, .16f * w, w, .24f * w)
    lineTo(w, .38f * w)
    close()
  }
  val front = Brush.verticalGradient(
    0f to Color(0xFFCEF4F9), .1f to Color(0xFF92E1EE),
    .88f to Color(0xFF92E1EE), 1f to Color(0xFF65A8BB),
    startY = .28f * w, endY = .93f * w)
  onDrawBehind {
    drawPath(back, Color(0xFF65A8BB))
    drawRoundRect(Color(0xFF69A5B6), Offset(0f, .22f * w), Size(w, .73f * w), CornerRadius(.07f * w))
    drawRoundRect(Color(0xFFF4F4F4), Offset(.08f * w, .19f * w), Size(.84f * w, .45f * w), CornerRadius(.05f * w))
    drawRoundRect(front, Offset(0f, .29f * w), Size(w, .64f * w), CornerRadius(.07f * w))
  }
}

private fun Modifier.cartridge(dark: Boolean) = drawWithCache {
  val d = size.width
  val face = if (dark) Color(0xFF464548) else Color(0xFFDFDDDB)
  val outline = if (dark) Color(0xFF17171A) else Color(0xFFAFACA9)
  val lip = Path().apply {
    moveTo(.19f * d, .17f * d)
    lineTo(.19f * d, .065f * d)
    lineTo(.77f * d, .065f * d)
    lineTo(.81f * d, .17f * d)
    close()
  }
  val edge = Stroke(d * .023f, join = StrokeJoin.Round)
  onDrawBehind {
    drawRoundRect(face.copy(.5f), cornerRadius = CornerRadius(.16f * d))
    drawPath(lip, outline, style = edge)
    drawPath(lip, face)
    val at = Offset(d * .12f, d * .155f)
    val card = Size(d * .76f, d * .72f)
    val curve = CornerRadius(.061f * d)
    drawRoundRect(face, at, card, curve)
    drawRoundRect(outline, at, card, curve, style = edge)
  }
}

@Composable
private fun Cover(link: HomeLink, modifier: Modifier) {
  val image = when (link.category) {
    HomeCategory.Downloads -> R.drawable.ds27_downloadplay
    HomeCategory.Images -> R.drawable.ds27_camera
    HomeCategory.Documents -> R.drawable.ds27_gamenotes
    HomeCategory.Apps -> R.drawable.ds27_eshop
    HomeCategory.NewFiles -> R.drawable.ds27_notes
    HomeCategory.Tags -> R.drawable.ds27_friends
    HomeCategory.Remote -> R.drawable.ds27_online
    HomeCategory.StorageAnalysis -> R.drawable.ds27_activity
    else -> 0
  }
  val face = modifier.clip(RoundedCornerShape(8))
  when {
    image != 0 -> Sprite(image, 4, 4, 192, face)
    link.category == HomeCategory.Audio -> Sprite(R.drawable.ds27_sound, 6, 6, 48, face)
    link.category == null || link.category == HomeCategory.InternalStorage -> {
      Box(modifier.folder(), contentAlignment = Alignment.Center) {
        val glyph = if (link.title.isEmpty()) "" else link.title.take(Character.charCount(link.title.codePointAt(0)))
        Text(glyph, Modifier.graphicsLayer { translationY = size.height * .33f }, color = Color(0xFF347F96),
          style = button.copy(fontSize = 25.sp, lineHeight = 28.sp,
            shadow = Shadow(Color.White.copy(.66f), Offset(0f, 2f), 1f)), maxLines = 1)
      }
    }
    else -> {
      val (symbol, tint) = when (link.category) {
        HomeCategory.Video -> Icons.Rounded.PlayArrow to Color(0xFFE03B25)
        HomeCategory.Trash -> Icons.Rounded.Delete to Color(0xFF747C85)
        HomeCategory.Opened -> Icons.Rounded.History to Color(0xFFF9A900)
        HomeCategory.Providers -> Icons.Rounded.Cloud to Color(0xFF148FE0)
        else -> link.icon to Color(0xFF00ACC9)
      }
      val light = lerp(tint, Color.White, .38f)
      val shade = lerp(tint, Color.Black, .18f)
      Box(face.background(Brush.verticalGradient(
        0f to shade, .05f to light, .46f to tint, 1f to shade,
      )), contentAlignment = Alignment.Center) {
        Icon(symbol, null, Modifier.fillMaxSize(.84f).offset(y = 1.dp), shade)
        Icon(symbol, null, Modifier.fillMaxSize(.84f), Color.White)
      }
    }
  }
}

@Composable
private fun Orbit(phase: State<Float>, modifier: Modifier) {
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val dim = minOf(maxWidth * .138f, maxHeight * .42f, 82.dp)
    val radius = minOf(maxWidth * .293f, dim * 2.45f)
    repeat(10) { i ->
      DsApplet(i % 5, Modifier.size(dim).graphicsLayer {
        val angle = (phase.value + i * .1f + .035f) * 2 * PI
        val z = cos(angle).toFloat()
        translationX = radius.toPx() * sin(angle).toFloat()
        translationY = size.height * (.23f * z - .08f * sin(angle * 2).toFloat())
        scaleX = .86f + z * .2f
        scaleY = scaleX
        cameraDistance = 11 * density
        rotationY = -sin(angle).toFloat() * 60f
        alpha = .61f + .39f * z
      })
    }
  }
}

@Composable
private fun Banner(entry: HomeLink, stats: HomeStats, access: Boolean, dark: Boolean, motion: Boolean,
  wave: State<Float>, phase: State<Float>, modifier: Modifier) {
  val permission = !access && entry.category == HomeCategory.InternalStorage
  val items = when (entry.category) {
    HomeCategory.Downloads -> stats.downloads
    HomeCategory.Audio -> stats.audio
    HomeCategory.Images -> stats.images
    HomeCategory.Video -> stats.video
    HomeCategory.Documents -> stats.documents
    HomeCategory.Apps -> stats.apps
    else -> null
  }
  val detail = when {
    items != null && stats.storage.totalBytes > 0 ->
      pluralStringResource(R.plurals.items_count, items.count, items.count) + " · " + entry.detail
    else -> entry.detail
  }
  val ink = if (dark) Color(0xFFF7F7FA) else Color(0xFF36363D)
  val panel = if (dark) Color(0xEF25252B) else Color(0xEDFFFFFF)
  val turn = remember(entry.key) { Animatable(if (motion) 0f else 1f) }
  LaunchedEffect(turn, motion) {
    if (motion) turn.animateTo(1f, spring(.66f, 210f)) else turn.snapTo(1f)
  }
  BoxWithConstraints(modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
    val compact = maxHeight < 131.dp
    val internal = entry.category == HomeCategory.InternalStorage
    val symbol = minOf(maxHeight * .49f, maxWidth * .27f, 132.dp)
    val lift = if (compact) 0.dp else minOf(17.dp, maxHeight * .08f)
    Box(Modifier.fillMaxSize().offset(y = -lift).graphicsLayer {
      scaleX = .5f + .5f * turn.value
      scaleY = scaleX
      alpha = turn.value.coerceIn(0f, 1f)
    }, contentAlignment = Alignment.Center) {
      if (internal) Orbit(phase, Modifier.fillMaxSize())
      else if (!compact) {
        val face = Modifier.size(symbol).graphicsLayer {
          val tilt = wave.value
          translationY = -size.height * (.11f + tilt * .034f)
          cameraDistance = 12f * density
          rotationY = 18f * tilt + 90f * (turn.value - 1f)
          rotationZ = 2f * tilt
        }
        if (entry.category == null) Cover(entry, face)
        else Box(face.shadow(6.dp, RoundedCornerShape(16))
          .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFDFDFE1))), RoundedCornerShape(16)),
          contentAlignment = Alignment.Center) { Cover(entry, Modifier.fillMaxSize(.78f)) }
      }
    }
    val shape = RoundedCornerShape(9.dp)
    Column(Modifier.align(if (compact) Alignment.Center else Alignment.BottomCenter)
      .widthIn(max = 400.dp).fillMaxWidth(if (permission) .97f else .78f)
      .shadow(2.dp, shape).background(panel, shape).border(1.dp, Color.Black.copy(.13f), shape)
      .padding(horizontal = 8.dp, vertical = 5.dp).semantics(mergeDescendants = true) {
        liveRegion = LiveRegionMode.Polite
      }, horizontalAlignment = Alignment.CenterHorizontally) {
      Text(entry.title, style = title, color = ink, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        textAlign = TextAlign.Center)
      if (detail.isNotEmpty()) Text(detail, color = ink, style = readout,
        maxLines = if (permission) 3 else 1, textAlign = TextAlign.Center, overflow = TextOverflow.MiddleEllipsis)
    }
  }
}

private fun Modifier.brackets() = drawWithCache {
  val d = size.minDimension
  val corner = Path().apply {
    moveTo(.04f * d, .23f * d)
    lineTo(.04f * d, .12f * d)
    quadraticTo(.04f * d, .04f * d, .12f * d, .04f * d)
    lineTo(.23f * d, .04f * d)
  }
  val halo = Stroke(.157f * d, cap = StrokeCap.Round)
  val glow = Stroke(.122f * d, cap = StrokeCap.Round)
  val line = Stroke(.085f * d, cap = StrokeCap.Round)
  val core = Stroke(.064f * d, cap = StrokeCap.Round)
  onDrawBehind {
    repeat(4) {
      rotate(it * 90f) {
        drawPath(corner, mint.copy(.13f), style = halo)
        drawPath(corner, mint.copy(.25f), style = glow)
        drawPath(corner, Color(0xFF33E19A), style = line)
        drawPath(corner, mint, style = core)
      }
    }
  }
}

@Composable
private fun Tile(link: HomeLink, active: Boolean, dark: Boolean, wave: State<Float>, choose: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val open = stringResource(R.string.quick_open)
  val label = if (active) open else stringResource(R.string.select_item)
  Box(Modifier.fillMaxSize().semantics {
    contentDescription = link.title
    selected = active
    if (link.detail.isNotBlank()) stateDescription = link.detail
  }.onFocusChanged { if (it.isFocused) choose() }
    .combinedClickable(source, null, role = Role.Button, onClickLabel = label,
      onLongClickLabel = open, onLongClick = link.open, onClick = if (active) link.open else choose),
    contentAlignment = Alignment.Center) {
    val size = Modifier.fillMaxSize(if (down) .73f else .829f)
    val shape = RoundedCornerShape(17)
    when (link.category) {
      HomeCategory.InternalStorage -> if (link.icon == Icons.Rounded.LockOpen) Spacer(size.cartridge(dark))
        else Cover(link, size)
      null -> Cover(link, size)
      else -> {
        val surface = if (dark) listOf(Color(0xFF65646A), Color(0xFF414145), Color(0xFF2E2E34))
        else listOf(Color.White, Color(0xFFF9F9F8), Color(0xFFE9E9E7))
        Box(size.shadow(4.dp, shape).background(Brush.verticalGradient(surface), shape)
          .border(1.dp, if (dark) Color(0xFF868589) else Color.White, shape),
          contentAlignment = Alignment.Center) {
          Cover(link, Modifier.fillMaxSize(.735f))
        }
      }
    }
    if (active) Spacer(Modifier.fillMaxSize().graphicsLayer {
      scaleX = .963f + wave.value * .027f
      scaleY = scaleX
    }.brackets())
  }
}

@Composable
private fun Arrow(forward: Boolean, dark: Boolean, click: () -> Unit) {
  val label = stringResource(if (forward) R.string.player_next else R.string.player_previous)
  val color = if (dark) Color(0xDB55565E) else Color(0xDAF6F6F6)
  val arrow = if (dark) Color(0xFFE1EFF0) else Color(0xFF9FB2B1)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  Canvas(Modifier.size(48.dp, 96.dp).semantics { contentDescription = label }
    .clickable(source, null, role = Role.Button, onClick = click)) {
    val right = forward == (layoutDirection == LayoutDirection.Ltr)
    val x = size.width
    val y = center.y
    val body = Size(x * 1.99f, size.height)
    val at = Offset(x * .5f, 0f)
    val path = Path().apply {
      moveTo(.59f * x, y - .06f * x)
      lineTo(.7f * x, y - .06f * x)
      lineTo(.7f * x, y - .15f * x)
      lineTo(.87f * x, y)
      lineTo(.7f * x, y + .15f * x)
      lineTo(.7f * x, y + .06f * x)
      lineTo(.59f * x, y + .06f * x)
      close()
    }
    rotate(if (right) 0f else 180f) {
      drawOval(if (down || focused) mint else color, at, body)
      drawOval(Color.Black.copy(.13f), at, body, style = Stroke(1.dp.toPx()))
      drawPath(path, if (down || focused) Color.White else arrow)
    }
  }
}

@Composable
private fun ShelfGrid(
  links: List<HomeLink>, index: Int, columns: Int, dark: Boolean, motion: Boolean, wave: State<Float>,
  choose: (HomeLink) -> Unit, modifier: Modifier,
) {
  val grid = rememberLazyGridState()
  val current by rememberUpdatedState(index)
  val pick by rememberUpdatedState(choose)
  val entries by rememberUpdatedState(links)
  val shade = if (dark) Color(0xFF212126) else Color(0xFFDBD8D5)
  val edge = if (dark) Color(0xFF161619) else Color(0xFFC9C6C4)
  val background = Brush.verticalGradient(0f to edge, .06f to shade, .94f to shade, 1f to edge)
  BoxWithConstraints(modifier.clipToBounds().background(background).padding(vertical = 5.dp),
    contentAlignment = Alignment.Center) {
    val width = (maxWidth / (columns + .74f)).coerceAtLeast(48.dp)
    val inset = width * .36f
    val pixels = with(LocalDensity.current) { width.roundToPx().coerceAtLeast(1) }
    val limit = minOf((links.size + columns - 1) / columns, (maxHeight / 48.dp).toInt()).coerceIn(1, 6)
    val rows = (maxHeight / width).roundToInt().coerceIn(1, limit)
    val height = minOf(width, maxHeight / rows)
    val count = (links.size + rows - 1) / rows
    fun leading() = grid.firstVisibleItemIndex / rows + (grid.firstVisibleItemScrollOffset + pixels / 2) / pixels
    LaunchedEffect(index, columns, rows, pixels) {
      val first = leading()
      val target = (index / rows).let { col ->
        when {
          col < first -> col
          col >= first + columns -> col - columns + 1
          else -> return@LaunchedEffect
        }
      }
      if (motion) grid.animateScrollToItem(target * rows) else grid.scrollToItem(target * rows)
    }
    LaunchedEffect(grid, rows, columns, pixels) {
      snapshotFlow { grid.isScrollInProgress }.drop(1).collect { moving ->
        if (moving) return@collect
        val first = leading()
        val col = (current / rows).coerceIn(first, first + columns - 1)
        val next = (col * rows + current % rows).coerceAtMost(entries.lastIndex)
        if (current != next) pick(entries[next])
      }
    }
    LazyHorizontalGrid(GridCells.Fixed(rows), state = grid, horizontalArrangement = Arrangement.Center,
      contentPadding = PaddingValues(start = inset, end = width * .38f),
      modifier = Modifier.fillMaxWidth().height(height * rows),
      flingBehavior = rememberSnapFlingBehavior(grid, SnapPosition.Start)) {
      items(links.size, key = { links[it].key }) { i ->
        val entry = links[i]
        Box(Modifier.width(width), contentAlignment = Alignment.Center) {
          Box(Modifier.size(height)) {
            Tile(entry, i == index, dark, wave) { choose(entry) }
          }
        }
      }
    }
    if (count > columns) {
      if (grid.canScrollBackward) Box(Modifier.align(Alignment.CenterStart)) {
        Arrow(false, dark) {
          val previous = (leading() - 1).coerceAtLeast(0) * rows + index % rows
          choose(links[previous.coerceAtMost(links.lastIndex)])
        }
      }
      if (grid.canScrollForward) Box(Modifier.align(Alignment.CenterEnd)) {
        Arrow(true, dark) { choose(links[((leading() + columns) * rows + index % rows).coerceAtMost(links.lastIndex)]) }
      }
    }
  }
}

@Composable
private fun Press(label: Int, modifier: Modifier, enabled: Boolean = true, click: () -> Unit,
  content: @Composable (Boolean) -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val title = stringResource(label)
  Box(modifier.semantics { contentDescription = title }
    .then(if (focused) Modifier.border(2.dp, mint, RoundedCornerShape(6.dp)) else Modifier)
    .clickable(source, null, enabled, role = Role.Button, onClick = click)
    .graphicsLayer {
      scaleX = if (down) .89f else 1f
      scaleY = scaleX
      alpha = if (enabled) 1f else .39f
    }, contentAlignment = Alignment.Center) {
    content(down)
  }
}

@Composable
private fun Pad(value: String, ink: Color, round: Boolean = true) {
  val shape = if (round) RoundedCornerShape(50) else RoundedCornerShape(3.dp)
  Box(Modifier.size(17.dp).border(1.5.dp, ink, shape), contentAlignment = Alignment.Center) {
    Text(value, Modifier.clearAndSetSemantics {}, style = readout, textAlign = TextAlign.Center,
      color = ink, maxLines = 1)
  }
}

@Composable
private fun ShortcutsBar(dark: Boolean, refreshing: Boolean, search: () -> Unit, refresh: () -> Unit,
  images: () -> Unit) {
  val ink = if (dark) Color(0xFFE9E9F0) else Color(0xFF30323C)
  Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Press(R.string.storage_search, Modifier.size(52.dp, 48.dp), click = search) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), ink)
        Pad("Y", ink)
      }
    }
    Press(R.string.refresh, Modifier.size(52.dp, 48.dp), !refreshing, refresh) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Rounded.Refresh, null, Modifier.size(20.dp), ink)
        Pad("X", ink)
      }
    }
    Spacer(Modifier.weight(1f))
    Press(R.string.cat_images, Modifier.size(81.dp, 48.dp), click = images) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(19.dp), ink)
        Pad("L", ink, false)
        Text("+", Modifier.clearAndSetSemantics {}, color = ink, style = readout)
        Pad("R", ink, false)
      }
    }
  }
}

@Composable
private fun Dock(
  links: Shortcuts, access: Boolean, dark: Boolean, columns: Int, max: Int,
  resize: (Int) -> Unit, settings: () -> Unit, open: (HomeCategory) -> Unit,
) {
  val ink = if (dark) Color(0xFFBADAFF) else Color(0xFF839FC5)
  val count = stringResource(R.string.media_grid_columns, columns)
  val tones = if (dark) listOf(Color(0xFF56575F), Color(0xFF414149))
  else listOf(Color(0xFFF9F9FA), Color(0xFFE7E7EA))
  val outline = if (dark) Color(0xFF1F2024) else Color(0xFFCFCFD4)
  BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
    val width = (maxWidth / 8).coerceIn(40.dp, 72.dp)
    val hit = Modifier.width(width).fillMaxHeight()
    val icon = minOf(width * .68f, 35.dp)
    val shelf = Modifier.background(Brush.verticalGradient(tones)).border(1.dp, outline)
    val scroll = if (maxWidth < 320.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier
    Row(Modifier.fillMaxSize().then(scroll),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      val left = RoundedCornerShape(bottomEnd = 10.dp)
      val right = RoundedCornerShape(bottomStart = 10.dp)
      Press(R.string.settings, hit.clip(left).then(shelf), click = settings) {
        Box(Modifier.size(30.dp, 24.dp)) {
          Icon(Icons.Rounded.Home, null, Modifier.align(Alignment.TopStart).size(23.dp), ink)
          Icon(Icons.Rounded.Build, null, Modifier.align(Alignment.BottomEnd).size(15.dp), ink)
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (access) {
          Customize(links, trigger = { edit ->
            Press(R.string.home_customize, hit, click = edit) { DsApplet(0, Modifier.size(icon)) }
          })
          Press(R.string.recent_opened, hit, click = { open(HomeCategory.Opened) }) { DsApplet(1, Modifier.size(icon)) }
          Press(R.string.cat_new_files, hit, click = { open(HomeCategory.NewFiles) }) { DsApplet(2, Modifier.size(icon)) }
        }
        Press(R.string.cat_remote_storage, hit, click = { open(HomeCategory.Remote) }) { DsApplet(3, Modifier.size(icon)) }
        Press(R.string.providers_title, hit, click = { open(HomeCategory.Providers) }) { DsApplet(4, Modifier.size(icon)) }
      }
      Row(Modifier.clip(right).then(shelf).semantics { stateDescription = count }) {
        Press(R.string.fewer_columns, hit, columns > 2, { resize(columns - 1) }) {
          Box(Modifier.size(15.dp).background(ink, RoundedCornerShape(3.dp)))
        }
        Press(R.string.more_columns, hit, columns < max, { resize(columns + 1) }) {
          Canvas(Modifier.size(18.dp)) {
            val step = size.width * .55f
            val tile = Size(.45f * size.width, .45f * size.width)
            repeat(4) { i ->
              drawRoundRect(ink, Offset(step * (i % 2), step * (i / 2)), tile, CornerRadius(step * .12f))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Open(selected: HomeLink, dark: Boolean, grant: Boolean, remove: (String) -> Unit) {
  val ink = if (dark) Color(0xFFF2F2F4) else Color(0xFF3D3D3D)
  val colors = if (dark) listOf(Color(0xFF58554E), Color(0xFF393835))
  else listOf(Color(0xFFE6E3DF), Color(0xFFBDB9B5))
  val label = stringResource(if (grant) R.string.permission_grant else R.string.quick_open)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
  Row(Modifier.fillMaxWidth().padding(top = 4.dp).shadow(3.dp, shape).clip(shape)
    .background(Brush.verticalGradient(if (down) colors.reversed() else colors))
    .border(1.dp, if (focused) mint else Color.White.copy(.65f), shape),
    verticalAlignment = Alignment.CenterVertically) {
    if (selected.category == null && selected.key.startsWith('/')) {
      Press(R.string.action_remove_bookmark, Modifier.size(54.dp), click = { remove(selected.key) }) {
        Icon(Icons.Rounded.BookmarkRemove, null, Modifier.size(26.dp), ink)
      }
    }
    Box(Modifier.weight(1f).heightIn(min = 52.dp)
      .clickable(source, null, role = Role.Button, onClick = selected.open)
      .padding(horizontal = 8.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
      val shadow = if (dark) Color.Black.copy(.6f) else Color.White.copy(.8f)
      Text(label, Modifier.offset(y = if (down) 2.dp else 0.dp), style = button.copy(
        shadow = Shadow(shadow, Offset(0f, LocalDensity.current.density), 1f)),
        color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
  }
}

@Composable
internal fun ThreeDS(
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
  val storage = stats.storage
  val detail = when {
    !access -> stringResource(R.string.permission_body)
    storage.totalBytes > 0L -> stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes))
    refreshing -> stringResource(R.string.loading)
    else -> ""
  }
  val device = HomeLink(HomeCategory.InternalStorage,
    stringResource(if (access) R.string.cat_internal_storage else R.string.permission_title),
    if (access) Icons.Rounded.Folder else Icons.Rounded.LockOpen, detail) {
    if (access) open(HomeCategory.InternalStorage) else grant()
  }
  val entries = buildList {
    add(device)
    if (access) {
      addAll(links.pinned)
      addAll(links.categories)
      addAll(links.actions)
      links.analysis?.let { add(it) }
      addAll(links.folders)
      addAll(links.sections.getValue(R.string.bookmarks))
    }
    addAll(links.network)
  }
  var chosen by rememberSaveable { mutableStateOf(device.key) }
  val index = entries.indexOfFirst { it.key == chosen }.coerceAtLeast(0)
  val selected = entries[index]
  com.local.filemanager.ui.theme.ticks { chosen }
  val surface = MaterialTheme.colorScheme.surface
  val dark = surface.luminance() < .4f
  val black = surface == Color.Black
  val motion = LocalMotion.current && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
  val transition = if (motion) rememberInfiniteTransition(label = "3DS") else null
  val wave = transition?.animateFloat(-1f, 1f,
    infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "cursor")
    ?: remember { mutableFloatStateOf(0f) }
  val phase = if (transition != null && selected.category == HomeCategory.InternalStorage) {
    transition.animateFloat(0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "orbit")
  } else remember { mutableFloatStateOf(0f) }
  val store = SettingsStore.get(LocalContext.current)
  var density by remember { mutableIntStateOf(store.columns("home:3ds")) }
  val fold = LocalFold.current
  val screen = when {
    black -> Color.Black
    dark -> Color(0xFF1F1F23)
    else -> Color(0xFFE4E4E9)
  }
  val shoulders = remember { mutableSetOf<Int>() }
  BoxWithConstraints(modifier.fillMaxSize().background(screen).windowInsetsPadding(WindowInsets.safeDrawing)
    .onPreviewKeyEvent { event ->
      if (!access) return@onPreviewKeyEvent false
      val key = event.nativeKeyEvent.keyCode
      when (key) {
        android.view.KeyEvent.KEYCODE_BUTTON_X -> if (event.type == KeyEventType.KeyUp && !refreshing) refresh()
        android.view.KeyEvent.KEYCODE_BUTTON_Y -> if (event.type == KeyEventType.KeyUp) search()
        android.view.KeyEvent.KEYCODE_BUTTON_L1, android.view.KeyEvent.KEYCODE_BUTTON_R1 -> {
          if (event.type == KeyEventType.KeyUp) shoulders.remove(key)
          else if (shoulders.add(key) && shoulders.size == 2) {
            shoulders.clear()
            open(HomeCategory.Images)
          }
        }
        else -> return@onPreviewKeyEvent false
      }
      true
    }) {
    val wide = fold?.vertical ?: (maxWidth > maxHeight)
    val upper = @Composable { bounds: Modifier ->
      Box(bounds.clipToBounds()) {
        Lattice(dark, black, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
          Status(stats, dark)
          Banner(selected, stats, access, dark, motion, wave, phase, Modifier.fillMaxWidth().weight(1f))
          if (access) ShortcutsBar(dark, refreshing, search, refresh) { open(HomeCategory.Images) }
          else Spacer(Modifier.height(18.dp))
        }
      }
    }
    val lower = @Composable { bounds: Modifier ->
      BoxWithConstraints(bounds, contentAlignment = Alignment.Center) {
        val maximum = ((maxWidth / 48.dp) - .74f).toInt().coerceIn(2, 8)
        val columns = (if (density > 0) density else (maxWidth / 114.dp).roundToInt().coerceIn(3, 5))
          .coerceIn(2, maximum)
        val driveHeight = minOf(106.dp, maxHeight * .27f)
        Column(Modifier.fillMaxSize().drawBehind {
          val gap = 3.dp.toPx()
          var y = 0f
          while (y < size.height) {
            drawLine(Color.Black.copy(.034f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            y += gap
          }
        }) {
          Dock(links, access, dark, columns, maximum, {
            density = it
            store.columns("home:3ds", it)
          }, settings, open)
          if (access) Column(Modifier.heightIn(max = driveHeight)
            .verticalScroll(rememberScrollState())) { drives() }
          ShelfGrid(entries, index, columns, dark, motion, wave, { chosen = it.key },
            Modifier.fillMaxWidth().weight(1f))
          Open(selected, dark, !access && index == 0, remove)
        }
      }
    }
    if (wide) Row(Modifier.fillMaxSize()) {
      upper(Modifier.fillMaxHeight().weight(if (fold == null) .52f else .5f))
      Spacer(Modifier.width(fold?.gap ?: 4.dp))
      lower(Modifier.fillMaxHeight().weight(if (fold == null) .48f else .5f))
    } else Column(Modifier.fillMaxSize()) {
      val share = if (fold != null) .5f else .46f
      upper(Modifier.fillMaxWidth().weight(share))
      Spacer(Modifier.height(fold?.gap ?: 7.dp))
      lower(Modifier.fillMaxWidth().weight(1f - share))
    }
    Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 57.dp))
  }
}
