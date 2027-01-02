package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Inbox
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.inbox
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import kotlin.math.*

internal fun List<DeskItem>.unique() = distinctBy {
  when {
    it.file != null -> it.file.path
    it.picture == "folder" && it.shortcut == null && it.note.startsWith('/') -> it.note
    it.picture == "downloads" -> android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).path
    it.picture == "drive" && it.shortcut == null -> android.os.Environment.getExternalStorageDirectory().path
    else -> it.shortcut?.key ?: it.label + it.note
  }
}

internal class Places(
  val style: Style,
  val desk: Desk,
  val stats: HomeStats,
  val access: Boolean,
  val palette: () -> Unit,
  val menu: () -> Unit,
  val options: (DeskItem) -> Unit,
  val drives: @Composable () -> Unit,
) {
  val p = style.surface()
  val sections = desk.groups.toMutableMap().apply {
    if (desk.windows.isNotEmpty()) put(R.string.tabs, desk.windows)
  }
  val all = if (style.collection) sections.values.flatten().unique()
    else sections.values.flatten().distinctBy { it.shortcut?.key ?: it.file?.path ?: it.label + it.note }
  val list = listOf(desk.storage) + desk.pins + desk.quick
}

@Composable
internal fun StudioHome(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, snackbar: SnackbarHostState,
  drives: @Composable () -> Unit, grant: () -> Unit, open: (HomeCategory) -> Unit, refresh: () -> Unit,
  search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit, launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) {
  val style = checkNotNull(LocalConsole.current)
  val palette = LocalPalette.current
  var menu by remember { mutableStateOf(false) }
  var options by remember { mutableStateOf<DeskItem?>(null) }
  Customize(links, trigger = { customize ->
    val space = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val commands = DeskItem(stringResource(R.string.home_actions), "tools", run = palette)
    val items = listOf(space.search, space.prefs, commands, space.customize, space.refresh) + space.tabs
    val places = Places(style, space, stats, access, palette, { menu = true }, { options = it }, drives)
    val p = places.p
    val base = if (style.collection || style == Style.Inbox || style == Style.Garmin || style == Style.Tape) p.bar else MaterialTheme.colorScheme.surface
    Box(modifier.fillMaxSize().background(base)) {
      CompositionLocalProvider(LocalContentColor provides p.ink) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().background(MaterialTheme.colorScheme.surface)) {
          when (style) {
            Style.Silica -> Silica(places)
            Style.Inbox -> Bundles(places)
            Style.Tape -> Tape(places)
            Style.Garmin -> Route(places)
            Style.Gear -> Bezel(places)
            Style.Vim -> Vim(places)
            Style.Kin -> Kin(places)
            Style.Fsn -> Fsn(places)
            Style.Timescape -> Timescape(places)
            Style.Arena -> Arena(places)
            Style.Pebble -> Pebble(places)
            Style.Risc -> Filer(places)
            Style.Courier -> Courier(places)
            else -> Unit
          }
          Notice(snackbar, Modifier.align(Alignment.BottomCenter))
        }
      }
      val item = options
      if (menu || item != null) {
        fun close() { menu = false; options = null }
        BrowserSheet(item?.label ?: stringResource(R.string.menu), ::close) {
          val choices = if (item != null) space.commands(item) else items
          choices.forEach { action -> Place(places, action, click = { close(); action.run() }, hold = null) }
        }
      }
    }
  })
}

@Composable
internal fun Place(s: Places, item: DeskItem, modifier: Modifier = Modifier, click: () -> Unit = item.run,
  hold: (() -> Unit)? = { s.options(item) }, trailing: @Composable RowScope.() -> Unit = {},
) {
  val style = s.style
  val silica = style == Style.Silica
  val p = s.p
  val scale = when (style) {
    Style.Gear -> 45.dp
    Style.Silica -> 34.dp
    Style.Vim -> 21.dp
    else -> 38.dp
  }
  val tap = if (hold == null) Modifier.clickable(role = Role.Button, onClick = click)
    else Modifier.combinedClickable(role = Role.Button, onClick = click, onLongClick = hold, onLongClickLabel = stringResource(R.string.menu))
  Row(modifier.fillMaxWidth().then(tap).heightIn(min = if (silica) 66.dp else 61.dp).padding(16.dp, 9.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    val file = item.file
    if (file != null && !file.isDirectory) Thumbnail(file, Modifier.size(scale).clip(RoundedCornerShape(4.dp)))
    else StudioIcon(style, item.picture, Modifier.size(scale))
    Column(Modifier.weight(1f)) {
      Text(item.label, style = if (silica || style == Style.Gear) MaterialTheme.typography.titleLarge
        else MaterialTheme.typography.bodyLarge, color = p.ink, fontWeight = if (silica) FontWeight.Light else FontWeight.Normal,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (item.note.isNotBlank()) Text(item.note, style = MaterialTheme.typography.bodySmall, maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis, color = if (silica) p.accent else p.ink.copy(.76f))
    }
    trailing()
  }
}

@Composable
internal fun Controls(s: Places, dark: Boolean = false, modifier: Modifier = Modifier) {
  val color = if (dark) Color.White else s.p.ink
  Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
    IconButton(s.menu) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu), tint = color) }
    IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label, tint = color) }
    IconButton(s.palette) { Icon(Icons.Rounded.Terminal, stringResource(R.string.home_actions), tint = color) }
    IconButton(s.desk.prefs.run) { Icon(Icons.Rounded.Settings, s.desk.prefs.label, tint = color) }
  }
}

@Composable
internal fun Section(s: Places, title: Int) {
  val end = s.style == Style.Silica
  Text(stringResource(title), Modifier.fillMaxWidth().semantics { heading() }.padding(17.dp, 13.dp),
    color = s.p.accent, textAlign = if (end) TextAlign.End else TextAlign.Start,
    style = if (end) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
}
