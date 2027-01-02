package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice
import com.local.filemanager.ui.theme.letter

@Composable
internal fun Pane98(title: String, artwork: String, subtitle: String, wide: Boolean, modifier: Modifier = Modifier) {
  val bg = Shell98.paper
  val dark = Shell98.dark
  val rainbow = Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue))
  Box(modifier) {
    Image(painterResource(R.drawable.w98_31_clouds), null,
      Modifier.width(if (wide) 190.dp else 257.dp).height(if (wide) 158.dp else 85.dp).drawWithCache {
        val mist = Brush.linearGradient(listOf(bg.copy(if (dark) .64f else .08f), bg.copy(if (dark) .84f else .64f), bg),
          Offset.Zero, Offset(size.width * .55f, size.height * .64f))
        onDrawWithContent { drawContent(); drawRect(mist) }
      }, contentScale = ContentScale.Crop)
    val font = letter(Style.Win98, 21, 23, 775)
    if (wide) Column(Modifier.fillMaxWidth().padding(top = 13.dp)) {
      Win98Icon(artwork, Modifier.padding(start = 13.dp).size(36.dp))
      Text(title, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { heading() }, style = font,
        color = Shell98.ink, maxLines = 4, overflow = TextOverflow.Ellipsis)
      Spacer(Modifier.fillMaxWidth(.94f).height(1.dp).background(rainbow))
      if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(12.dp), style = Shell98.label, color = Shell98.ink)
    } else Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      Win98Icon(artwork, Modifier.size(34.dp))
      Column(Modifier.weight(1f)) {
        Text(title, Modifier.semantics { heading() }, style = font, color = Shell98.ink,
          maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.padding(top = 4.dp).width(138.dp).height(1.dp).background(rainbow))
      }
      if (subtitle.isNotBlank()) Text(subtitle, Modifier.widthIn(max = 108.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = Shell98.small, color = Shell98.ink, textAlign = TextAlign.End)
    }
  }
}

@Composable
private fun Menus(stage: Stage31) {
  val desk = stage.desk
  val menus = listOf(
    R.string.properties_type_file to (listOf(desk.storage, desk.search) + desk.tabs + desk.prefs),
    R.string.luna_edit to (listOf(desk.customize, desk.prefs) + desk.pins),
    R.string.luna_view to stage.views,
    R.string.luna_folders to stage.sections,
    R.string.bookmarks to (desk.pins + desk.groups[R.string.bookmarks].orEmpty() + desk.customize),
  )
  Row(Modifier.fillMaxWidth().bevel98(thin = true, dark = Shell98.dark).padding(1.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
      for ((label, choices) in menus) {
        val title = stringResource(label)
        DeskMenu31(false, choices) { active, toggle ->
          DeskButton31("", toggle, active = active) { down ->
            val fill = if (down) Modifier.bevel98(inset = true, thin = true, dark = Shell98.dark) else Modifier
            Text(buildAnnotatedString {
              append(title)
              if (title.isNotEmpty()) addStyle(SpanStyle(textDecoration = TextDecoration.Underline), 0, 1)
            }, fill.padding(horizontal = 9.dp, vertical = 8.dp), color = Shell98.ink, style = Shell98.label, maxLines = 1)
          }
        }
      }
    }
    DeskButton31(desk.prefs.label, desk.prefs.run) { active ->
      Win98Icon("windows", Modifier.background(if (active) Shell98.active else Color.Black)
        .padding(horizontal = 10.dp, vertical = 4.dp).size(26.dp))
    }
  }
}

@Composable
internal fun Address98(current: DeskItem, choices: List<DeskItem>, modifier: Modifier = Modifier) {
  Row(modifier.fillMaxWidth().bevel98(thin = true, dark = Shell98.dark).padding(horizontal = 5.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(stringResource(R.string.luna_address), Modifier.widthIn(max = 99.dp), style = Shell98.label,
      color = Shell98.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    DeskMenu31(false, choices, Modifier.weight(1f)) { shown, trigger ->
      DeskButton31("", trigger, active = shown) { down ->
        Row(Modifier.fillMaxWidth().heightIn(min = 33.dp).background(Shell98.paper)
          .bevel98(true, dark = Shell98.dark).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
          Win98Icon(current.picture, Modifier.padding(horizontal = 3.dp).size(18.dp))
          Text(current.label, Modifier.weight(1f).background(if (down) Shell98.active else Color.Transparent)
            .padding(3.dp), color = if (down) Color.White else Shell98.ink,
            style = Shell98.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Drop98(down)
        }
      }
    }
  }
}

@Composable
internal fun Drop98(pressed: Boolean) {
  val color = Shell98.ink
  Canvas(Modifier.size(27.dp).background(Shell98.face).bevel98(pressed, dark = Shell98.dark).padding(8.dp)) {
    val h = size.height
    val w = size.width
    drawPath(Path().apply {
      moveTo(0f, .27f * h)
      lineTo(w, .27f * h)
      lineTo(w / 2f, .8f * h)
      close()
    }, color)
  }
}

@Composable
private fun Actions(stage: Stage31, captions: Boolean, refreshing: Boolean) {
  val desk = stage.desk
  Row(Modifier.fillMaxWidth().bevel98(thin = true, dark = Shell98.dark).padding(horizontal = 3.dp)
    .horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceEvenly) {
    @Composable fun key(item: DeskItem, enabled: Boolean = true, active: Boolean = false) {
      DeskKey31(false, item.label, item.picture, item.run, enabled = enabled, active = active, caption = captions)
    }
    @Composable fun split() {
      Spacer(Modifier.width(2.dp).height(if (captions) 38.dp else 24.dp).bevel98(true, true, Shell98.dark))
    }
    val back = DeskItem(stringResource(R.string.player_back), "back") { stage.back?.run?.invoke() }
    val next = DeskItem(stringResource(R.string.folder_next), "forward") { stage.next?.run?.invoke() }
    key(back, stage.back != null)
    key(next, stage.next != null)
    key(DeskItem(stringResource(R.string.navigate_up), "up", run = stage.home.run), !stage.top)
    split()
    key(DeskItem(desk.search.label, "find", run = desk.search.run))
    key(desk.refresh, !refreshing)
    split()
    key(stage.views[0], active = stage.grid)
    key(stage.views[1], active = !stage.grid)
    if (captions) key(desk.customize)
  }
}

@Composable
private fun Start98(stage: Stage31, modifier: Modifier) {
  val desk = stage.desk
  val links = listOf(stage.home, desk.storage) + listOfNotNull(desk.find(HomeCategory.Downloads)) +
    desk.pins.take(3) + listOfNotNull(desk.find(HomeCategory.Documents), desk.find(HomeCategory.Opened),
      desk.find(HomeCategory.Remote)) + desk.prefs + desk.search + desk.customize
  Row(modifier.background(Shell98.face).bevel98(dark = Shell98.dark).padding(3.dp).height(IntrinsicSize.Min)) {
    Box(Modifier.fillMaxHeight().width(28.dp).background(Brush.verticalGradient(listOf(Shell98.active, Color.Blue))),
      contentAlignment = Alignment.BottomCenter) {
      Image(painterResource(R.drawable.w98_31_side), null, Modifier.fillMaxWidth().heightIn(max = 146.dp))
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      for (item in links.distinctBy { it.label }) {
        if (item === desk.prefs) Spacer(Modifier.fillMaxWidth().height(2.dp).bevel98(true, true, Shell98.dark))
        DeskButton31("", { stage.toggle(); item.run() }) { lit ->
          Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).background(if (lit) Shell98.active else Color.Transparent)
            .padding(horizontal = 9.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Win98Icon(item.picture, Modifier.size(29.dp))
            Text(item.label, style = Shell98.label, color = if (lit) Color.White else Shell98.ink,
              maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
private fun Taskbar98(stage: Stage31, wide: Boolean, modifier: Modifier) {
  val ink = Shell98.ink
  val dark = Shell98.dark
  val desk = stage.desk
  Row(modifier.fillMaxWidth().height(46.dp).background(Shell98.face).bevel98(thin = true, dark = dark)
    .padding(horizontal = 3.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    DeskButton31("", stage.toggle, active = stage.menu) { down ->
      Row(Modifier.fillMaxHeight().bevel98(down, dark = dark).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Win98Icon("launcher", Modifier.size(23.dp))
        Text(stringResource(R.string.batch_start), Modifier.widthIn(max = 82.dp), color = ink, style = Shell98.caption,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (wide) for (item in listOfNotNull(desk.search, desk.find(HomeCategory.Downloads), desk.prefs)) {
      DeskKey31(false, item.label, item.picture, item.run, size = 20.dp)
    }
    val restore = if (stage.opened) stage.minimize else stage.current.run
    DeskButton31("", restore, Modifier.weight(1f), active = stage.opened) { active ->
      Row(Modifier.fillMaxSize().background(if (active) ink.copy(.12f) else Color.Transparent).bevel98(active, dark = dark)
        .padding(horizontal = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Win98Icon(stage.current.picture, Modifier.size(20.dp))
        Text(stage.current.label, style = if (stage.opened) Shell98.caption else Shell98.label,
          color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    val audio = desk.find(HomeCategory.Audio)
    Row(Modifier.fillMaxHeight().bevel98(true, true, dark).padding(horizontal = 5.dp),
      verticalAlignment = Alignment.CenterVertically) {
      if (audio != null) DeskButton31(audio.label, audio.run, Modifier.size(31.dp, 38.dp)) { active ->
        Win98Icon("volume", Modifier.size(if (active) 16.dp else 19.dp))
      }
      Text(clock(), Modifier.widthIn(max = 85.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = Shell98.small, color = ink)
    }
  }
}
@Composable
internal fun Win98(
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
  Customize(links, trigger = { customize ->
    val desk = desk(stats, links, access, refreshing, grant, open, refresh, search, settings, remove, launch, customize)
    val stage = stage31(false, desk)
    val scroll = rememberScrollState()
    val motion = LocalMotion.current
    LaunchedEffect(stage.group) { scroll.scrollTo(0) }
    val dark = Shell98.dark
    val current = stage.current
    val entries = if (stage.top) stage.places + desk.prefs else stage.places
    val count = pluralStringResource(R.plurals.items_count, entries.size, entries.size)
    val recent = desk.recent.takeIf { stage.top }.orEmpty()
    val visible = if (dark) Color(0xff005352) else Shell98.teal
    BoxWithConstraints(modifier.fillMaxSize().background(visible).windowInsetsPadding(WindowInsets.safeDrawing)) {
      val height = 46.dp
      val low = maxHeight < 485.dp
      val wide = maxWidth > 552.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
      val captions = wide || maxWidth >= 387.dp && maxHeight >= 635.dp
      val menuHeight = (maxHeight - height).coerceAtLeast(0.dp)
      val margin = if (stage.full) 0.dp else if (wide) 23.dp else 10.dp
      if (!stage.opened || !stage.full) {
        val places = listOfNotNull(stage.current, desk.storage, desk.find(HomeCategory.Downloads),
          desk.find(HomeCategory.Providers), desk.find(HomeCategory.Trash), desk.prefs)
        DeskFiles31(false, stage, places, Modifier.width(if (low) 213.dp else 108.dp)
          .padding(bottom = height).verticalScroll(rememberScrollState()).padding(start = 4.dp, top = 7.dp),
          detail = false, desktop = true)
      }
      androidx.compose.animation.AnimatedVisibility(stage.opened,
        Modifier.fillMaxSize().padding(bottom = height).padding(margin),
        enter = if (motion) expandVertically(tween(110), expandFrom = Alignment.Bottom) else EnterTransition.None,
        exit = if (motion) shrinkVertically(tween(100), shrinkTowards = Alignment.Bottom) else ExitTransition.None) {
        Column(Modifier.fillMaxSize().background(Shell98.face).bevel98(dark = dark).padding(3.dp)) {
          DeskCaption31(false, current.label, current.picture, stage.close, stage.minimize, stage.maximize,
            stage.full, titleClick = stage.maximize)
          Menus(stage)
          if (!low) Actions(stage, captions, refreshing)
          Address98(current, stage.sections + stage.windows)
          Row(Modifier.fillMaxWidth().weight(1f).background(Shell98.paper).bevel98(true, dark = dark).padding(3.dp)) {
            if (wide) Pane98(current.label, current.picture, if (stage.top) desk.storage.note else count, true,
              Modifier.width(163.dp).fillMaxHeight().verticalScroll(rememberScrollState()))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll)) {
              if (!wide && !low) Pane98(current.label, current.picture, if (stage.top) desk.storage.note else count,
                false, Modifier.fillMaxWidth())
              DeskFiles31(false, stage, entries)
              if (access && (stage.top || stage.group == R.string.glass_device)) drives()
              if (recent.isNotEmpty()) {
                Text(stringResource(R.string.recent_opened), Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                  .semantics { heading() }, style = Shell98.caption, color = Shell98.ink)
                DeskFiles31(false, stage, recent, detail = true)
              }
            }
          }
          if (!low) Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(count, Modifier.weight(.42f).bevel98(true, true, dark).padding(5.dp), style = Shell98.small,
              color = Shell98.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.weight(.58f).bevel98(true, true, dark).padding(horizontal = 5.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              Win98Icon("computer", Modifier.size(17.dp))
              Text(if (refreshing) desk.refresh.label else current.label, style = Shell98.small, color = Shell98.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
      if (stage.menu) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null,
        onClick = stage.toggle))
      androidx.compose.animation.AnimatedVisibility(stage.menu, Modifier.align(Alignment.BottomStart).padding(bottom = height),
        enter = if (motion) expandVertically(tween(125), expandFrom = Alignment.Bottom) else EnterTransition.None,
        exit = ExitTransition.None) {
        Start98(stage, Modifier.width(232.dp).heightIn(max = menuHeight))
      }
      Taskbar98(stage, wide, Modifier.align(Alignment.BottomCenter))
      Notice(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = height))
    }
  })
}
