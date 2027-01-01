package com.local.filemanager.ui.browser

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.icons.ConsoleIcon
import com.local.filemanager.ui.theme.*

@Composable
internal fun LibraryToolbar(
  style: Style, folder: String, previous: () -> Unit, next: (() -> Unit)?, grid: Boolean,
  covers: Boolean, search: () -> Unit, view: (Boolean, Boolean) -> Unit,
) {
  val width = LocalConfiguration.current.screenWidthDp
  val compact = LocalConfiguration.current.screenHeightDp < 420
  val pc = style == Style.Winamp
  val phone = style == Style.TouchWiz || style == Style.Holo || style == Style.Sense
  val holo = style == Style.Holo
  val ink = style.headerInk()
  val accent = style.trim()
  val cells = listOf(R.string.grid_view, R.string.list_view, R.string.quick_look)
  val chosen = if (grid) 0 else if (covers) 2 else 1
  val colors = MaterialTheme.colorScheme
  val glyphs = listOf(Icons.Filled.GridView, Icons.AutoMirrored.Filled.List, Icons.Filled.ViewCarousel)

  @Composable
  fun title(modifier: Modifier) {
    val type = when (style) {
      Style.Xbox -> TextStyle(fontFamily = xboxFont, fontSize = 20.sp,
        shadow = Shadow(Color(0x7061c106), Offset.Zero, 7f))
      Style.Ps2 -> TextStyle(fontSize = 21.sp, shadow = Shadow(Color(0xff168cff), Offset.Zero, 9f))
      Style.Holo -> MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Normal)
      Style.Sense -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
      else -> classicTitle(style)
    }
    Text(folder, modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = type, color = ink)
  }

  @Composable
  fun arrows() {
    AquaTool(R.string.folder_previous, previous) {
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(28.dp))
    }
    AquaTool(R.string.folder_next, { next?.invoke() }, enabled = next != null) {
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(28.dp))
    }
  }

  @Composable
  fun tabs(fit: Boolean) {
    for ((i, label) in cells.withIndex()) {
      val active = i == chosen
      val title = stringResource(label)
      val tint = when {
        pc && active -> Color(0xff00ff15)
        pc -> Color.White
        style == Style.Walkman -> if (active) Color(0xff511800) else Color.White
        active -> if (phone) Color.White else accent
        else -> Color.White.copy(.76f)
      }
      val surface = when {
        pc -> Modifier.background(if (active) Color(0xff000080) else Color.Black).border(1.dp, Color(0xff545667))
        phone -> Modifier.background(if (active && !holo) Color.White.copy(.1f) else Color.Transparent)
        style == Style.Walkman && active -> Modifier.clip(RoundedCornerShape(6.dp)).background(
          Brush.verticalGradient(listOf(Color.White, Color(0xffffb433), Color(0xffff6800))))
        active -> Modifier.clip(CircleShape).border(1.dp, accent, CircleShape).background(accent.copy(.14f))
        else -> Modifier
      }
      val text = fit && (width >= 420 || pc)
      Box(Modifier.widthIn(min = if (text) 78.dp else 48.dp).heightIn(min = 45.dp).then(surface)
        .semantics { contentDescription = title; selected = active }
        .clickable(role = Role.Tab) { view(i == 0, i == 2) }, contentAlignment = Alignment.Center) {
        if (text) Text(title, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelLarge, color = tint)
        else Icon(glyphs[i], null, Modifier.size(22.dp), tint)
        if (phone && active) Spacer(Modifier.align(Alignment.BottomCenter).width(48.dp).height(3.dp).background(accent))
      }
    }
  }

  @Composable
  fun magnifier() {
    AquaTool(R.string.search, search) {
      if (style == Style.TouchWiz || style == Style.Sense || style == Style.Holo) ConsoleIcon(style, "search", Modifier.size(32.dp))
      else Icon(Icons.Filled.Search, null)
    }
  }

  if (style == Style.Switch || style == Style.Ps4 || style == Style.Ipod) {
    val ink = colors.onSurface
    val mark = if (style == Style.Switch && !AquaNight) Color(0xff007376) else if (style == Style.Ipod) colors.primary else accent
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).heightIn(min = 46.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        arrows()
        for ((i, label) in cells.withIndex()) {
          val chosenView = i == chosen
          val format = when {
            !chosenView -> Modifier
            style == Style.Ipod -> Modifier.background(classicSelection(style))
            style == Style.Switch -> Modifier.border(2.dp, mark, RoundedCornerShape(5.dp))
            else -> Modifier.border(1.dp, mark)
          }
          Box(format.width(46.dp).height(44.dp).semantics { selected = chosenView }.clickable(role = Role.Tab) { view(i == 0, i == 2) },
            contentAlignment = Alignment.Center) {
            Icon(glyphs[i], stringResource(label), Modifier.size(23.dp),
              tint = if (!chosenView) ink else if (style == Style.Ipod) Color.White else mark)
          }
        }
        magnifier()
      }
    }
    return
  }
  if (pc) {
    WinampFrame(folder, Modifier.fillMaxWidth()) {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        CompositionLocalProvider(LocalContentColor provides Color(0xff75ff00)) {
          arrows()
          tabs(width > 430)
          magnifier()
        }
      }
    }
    return
  }
  if (phone) {
    val tone = when (style) {
      Style.Holo -> Color(0xff252525)
      Style.TouchWiz -> Color(0xff142e44)
      else -> Color(0xff121212)
    }
    Row(Modifier.fillMaxWidth().classicBar(style, true, true).padding(end = 4.dp).heightIn(min = 48.dp),
      verticalAlignment = Alignment.CenterVertically) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        val label = stringResource(R.string.folder_previous)
        Row(Modifier.widthIn(min = 58.dp).heightIn(min = 48.dp).semantics { contentDescription = label }
          .clickable(role = Role.Button, onClick = previous), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(20.dp))
          ConsoleIcon(style, "folder", Modifier.size(35.dp))
        }
        title(Modifier.weight(1f).padding(horizontal = 6.dp))
        if (compact || width > 530) tabs(false)
        AquaTool(R.string.folder_next, { next?.invoke() }, enabled = next != null) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
        magnifier()
      }
    }
    if (!compact && width <= 530) {
      Row(Modifier.fillMaxWidth().background(tone)) {
        cells.forEachIndexed { index, id ->
          val active = index == chosen
          Box(Modifier.weight(1f).heightIn(min = 44.dp)
            .background(if (active && !holo) Color.White.copy(.09f) else Color.Transparent)
            .semantics { selected = active }.clickable(role = Role.Tab) { view(index == 0, index == 2) },
            contentAlignment = Alignment.Center) {
            val label = stringResource(id)
            Text(if (holo) label.uppercase() else label, Modifier.padding(vertical = 8.dp, horizontal = 5.dp),
              color = if (active) Color.White else Color(0xffcccccc), fontWeight = FontWeight.Medium,
              style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (active) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(accent))
          }
        }
      }
    }
    return
  }
  val head = when (style) {
    Style.Ps2 -> Modifier.background(Brush.horizontalGradient(listOf(Color(0xff01061d),Color(0xff0a2153),Color(0xff01061d))))
    Style.Xbox -> Modifier.background(Brush.horizontalGradient(listOf(Color(0xff284f04),Color(0xff102802),Color(0xff071500))))
    else -> Modifier.classicBar(style,true,true)
  }
  Column(head.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        if (style == Style.Ps2) Ps2Card(Modifier.size(42.dp))
        else ConsoleIcon(style,"folder", Modifier.size(43.dp))
        title(Modifier.weight(1f).padding(start = 9.dp))
        if (compact || width > 530) {
          arrows()
          tabs(false)
        }
        magnifier()
      }
    }
    if (!compact && width <= 530) {
      val strip = if (style == Style.Walkman) Color(0xff762305) else colors.background.copy(.6f)
      Row(Modifier.fillMaxWidth().background(strip).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
          arrows()
          tabs(width > 465)
        }
      }
    }
  }
}
