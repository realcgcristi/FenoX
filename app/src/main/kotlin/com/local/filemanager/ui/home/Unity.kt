package com.local.filemanager.ui.home

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.theme.Notice

private fun tint(name: String) = when (name) {
  "launcher" -> Color(0xff865572)
  "home", "folder", "downloads", "documents" -> Color(0xffed773e)
  "settings" -> Color(0xff80548a)
  "music" -> Color(0xff773f6b)
  "pictures" -> Color(0xff97728d)
  "video", "movies" -> Color(0xff645369)
  "trash" -> Color(0xff968d80)
  "network", "remote" -> Color(0xff5d7a93)
  else -> Color(0xff705267)
}

@Composable
private fun LauncherButton(stage: Stage31, item: DeskItem, size: Dp, selected: Boolean = false) {
  val motion = LocalMotion.current
  val buttons = when (item.picture) {
    "launcher" -> stage.sections
    "home" -> stage.windows + stage.sections
    else -> stage.desk.commands(item)
  }
  DeskMenu31(true, buttons) { shown, trigger ->
    DeskButton31(item.label, {
      if (stage.menu && item.picture != "launcher") stage.toggle()
      item.run()
    }, Modifier.fillMaxWidth().height(size + 6.dp), active = shown, hold = trigger) { pressed ->
      val animated by animateFloatAsState(if (pressed) .88f else 1f, tween(if (motion) 105 else 0), label = "launcher")
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (selected) {
          Image(painterResource(R.drawable.u31_launcher_icon_glow_62), null, Modifier.size(size + 9.dp),
            colorFilter = ColorFilter.tint(Color.White.copy(.65f)))
          Image(painterResource(R.drawable.u31_launcher_arrow_ltr), null, Modifier.align(Alignment.CenterStart).size(5.dp, 9.dp))
          Image(painterResource(R.drawable.u31_launcher_arrow_rtl), null, Modifier.align(Alignment.CenterEnd).size(5.dp, 9.dp))
        }
        Box(Modifier.size(size).graphicsLayer { scaleX = animated; scaleY = animated }, contentAlignment = Alignment.Center) {
          Image(painterResource(R.drawable.u31_launcher_icon_shadow_62), null, Modifier.fillMaxSize())
          Image(painterResource(R.drawable.u31_squircle_base_54), null, Modifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(tint(item.picture).copy(if (selected) 1f else .71f)))
          UnityIcon(item.picture, Modifier.fillMaxSize(if (item.picture == "launcher") .87f else .78f))
          Image(painterResource(R.drawable.u31_squircle_edge_54), null, Modifier.fillMaxSize())
          Image(painterResource(R.drawable.u31_squircle_shine_54), null, Modifier.fillMaxSize())
        }
      }
    }
  }
}

@Composable
private fun Launcher(stage: Stage31, short: Boolean) {
  val desk = stage.desk
  val size = if (short) 42.dp else 48.dp
  val current = if (stage.opened && !stage.menu) stage.minimize else stage.current.run
  val toggle = DeskItem(stringResource(R.string.search), "launcher", run = stage.toggle)
  val home = DeskItem(stage.home.label, "home", run = current)
  val trash = desk.find(HomeCategory.Trash)
  val items = (desk.pins + listOfNotNull(desk.storage, desk.find(HomeCategory.Downloads),
    desk.find(HomeCategory.Images), desk.find(HomeCategory.Audio), desk.find(HomeCategory.Video),
    desk.find(HomeCategory.Documents), desk.find(HomeCategory.Remote), desk.prefs))
    .filterNot { it === trash }.distinctBy { it.shortcut?.key ?: it.label }
  Column(Modifier.width(size + 11.dp).fillMaxHeight().background(Color(0xb22a131e))
    .border(.6.dp, Color.White.copy(.22f)).padding(vertical = 3.dp)) {
    LauncherButton(stage, toggle, size, stage.menu)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
      LauncherButton(stage, home, size, stage.opened && !stage.menu)
      for (item in items) LauncherButton(stage, item, size)
    }
    if (trash != null) LauncherButton(stage, trash, size)
  }
}

@Composable
private fun Panel(stage: Stage31, wide: Boolean) {
  val desk = stage.desk
  Row(Modifier.fillMaxWidth().background(Ambiance.panel).heightIn(min = 33.dp).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically) {
    DeskMenu31(true, listOf(desk.storage, desk.search, desk.refresh, desk.customize) + stage.sections + stage.windows,
      Modifier.weight(1f)) { shown, trigger ->
      DeskButton31("", trigger, active = shown) { hot ->
        Text(if (stage.menu) stringResource(R.string.search) else stage.current.label,
          Modifier.fillMaxWidth().background(if (hot) Ambiance.accent else Color.Transparent)
            .padding(start = 7.dp, top = 7.dp, bottom = 7.dp, end = 5.dp),
          color = Ambiance.light, style = Ambiance.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (wide) {
      for ((label, choices) in listOf(R.string.properties_type_file to (listOf(desk.storage, desk.search) + desk.tabs),
        R.string.luna_edit to listOf(desk.customize, desk.prefs), R.string.luna_view to stage.views)) {
        DeskMenu31(true, choices) { active, toggle ->
          DeskButton31("", toggle, active = active) { hot ->
            Text(stringResource(label), Modifier.background(if (hot) Ambiance.accent else Color.Transparent)
              .padding(horizontal = 7.dp, vertical = 7.dp).widthIn(max = 86.dp),
              style = Ambiance.label, color = Ambiance.light, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
      Spacer(Modifier.width(20.dp))
    }
    val commands = listOfNotNull(desk.find(HomeCategory.NewFiles)?.let { "messages" to it },
      desk.find(HomeCategory.Remote)?.let { "signal" to it }, desk.find(HomeCategory.Audio)?.let { "volume" to it })
    for ((icon, target) in commands) {
      DeskButton31(target.label, target.run, Modifier.size(34.dp)) { active ->
        UnityIcon(icon, Modifier.size(if (active) 18.dp else 22.dp))
      }
    }
    DeskMenu31(true, listOfNotNull(desk.find(HomeCategory.Opened), desk.find(HomeCategory.NewFiles), desk.refresh)) { active, show ->
      DeskButton31("", show, active = active) { down ->
        Text(clock(), Modifier.background(if (down) Ambiance.accent else Color.Transparent).padding(7.dp)
          .widthIn(max = 96.dp), color = Ambiance.light, style = Ambiance.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    DeskMenu31(true, listOf(desk.prefs, desk.customize, desk.refresh) + stage.windows) { active, show ->
      DeskButton31(desk.prefs.label, show, Modifier.size(36.dp), active = active) { hot ->
        UnityIcon("session", Modifier.size(if (hot) 19.dp else 23.dp))
      }
    }
  }
}

@Composable
private fun Dash(stage: Stage31, modifier: Modifier) {
  var query by rememberSaveable { mutableStateOf("") }
  var lens by rememberSaveable { mutableStateOf(0) }
  val desk = stage.desk
  val all = listOf(desk.storage, desk.search, desk.prefs, desk.customize, desk.refresh) + stage.windows + desk.places + desk.recent
  val lenses = listOf(
    DeskItem(stage.home.label, "symbol") { lens = 0 },
    DeskItem(stringResource(R.string.luna_folders), "folder") { lens = 1 },
    DeskItem(stringResource(R.string.recent_opened), "recent") { lens = 2 },
    DeskItem(stringResource(R.string.home_actions), "tools") { lens = 3 },
  )
  val options = when (lens) {
    1 -> desk.quick + desk.pins + desk.groups[R.string.bookmarks].orEmpty()
    2 -> desk.recent + listOfNotNull(desk.find(HomeCategory.Opened), desk.find(HomeCategory.NewFiles))
    3 -> listOf(desk.prefs, desk.search, desk.customize, desk.refresh) + desk.tabs
    else -> desk.pins + all
  }.distinctBy { it.label to it.note }.filter { it.label.contains(query.trim(), true) }
  fun run(item: DeskItem) {
    stage.toggle()
    item.run()
  }
  Box(modifier.background(Color(0xce251526)).border(1.dp, Color.White.copy(.2f))) {
    Image(painterResource(R.drawable.u31_dash_noise), null, Modifier.matchParentSize().alpha(.2f), contentScale = ContentScale.Crop)
    Image(painterResource(R.drawable.u31_dash_sheen), null, Modifier.fillMaxWidth().height(104.dp), contentScale = ContentScale.FillBounds)
    Column(Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 8.dp)) {
      val hint = stringResource(R.string.search)
      BasicTextField(query, { query = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(.35f))
        .border(1.dp, Color.White.copy(.44f), RoundedCornerShape(6.dp)).semantics { contentDescription = hint },
        textStyle = Ambiance.label.copy(color = Color.White, fontSize = 17.sp), singleLine = true,
        cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { options.firstOrNull()?.let { run(it) } }),
        decorationBox = { input ->
          Row(Modifier.fillMaxWidth().heightIn(min = 43.dp), verticalAlignment = Alignment.CenterVertically) {
            UnityIcon("magnify", Modifier.padding(horizontal = 9.dp).size(24.dp))
            Box(Modifier.weight(1f)) {
              if (query.isBlank()) Text(hint, color = Color.White.copy(.68f), style = Ambiance.label)
              input()
            }
            if (query.isNotEmpty()) DeskButton31(stringResource(R.string.clear_search), { query = "" }, Modifier.size(40.dp)) {
              UnityIcon("close", Modifier.size(18.dp))
            }
          }
        })
      Text(lenses[lens].label, Modifier.padding(vertical = 9.dp).semantics { heading() }, color = Color.White,
        style = Ambiance.bold)
      val list = rememberScrollState()
      LaunchedEffect(query, lens) { list.scrollTo(0) }
      Column(Modifier.weight(1f).verticalScroll(list)) {
        if (options.isEmpty()) Text(stringResource(R.string.no_search_results, query), color = Color.White, style = Ambiance.label)
        for (item in options) {
          DeskButton31("", { run(item) }) { active ->
            Row(Modifier.fillMaxWidth().background(if (active) Color.White.copy(.2f) else Color.Transparent,
              RoundedCornerShape(5.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              UnityIcon(item.picture, Modifier.size(37.dp))
              Text(item.label, style = Ambiance.label, color = Color.White, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            }
          }
        }
      }
      Row(Modifier.fillMaxWidth().background(Color.Black.copy(.24f)), horizontalArrangement = Arrangement.SpaceEvenly) {
        for ((i, item) in lenses.withIndex()) DeskButton31(item.label, item.run, Modifier.size(48.dp), active = lens == i) { on ->
          UnityIcon(item.picture, Modifier.size(30.dp).alpha(if (on) 1f else .55f))
        }
      }
    }
  }
}
@Composable
private fun Places(stage: Stage31, modifier: Modifier) {
  val desk = stage.desk
  val groups = listOf(
    R.string.luna_computer to (listOf(stage.home, desk.storage) + desk.quick),
    R.string.home_pinned to desk.pins,
    R.string.bookmarks to desk.groups[R.string.bookmarks].orEmpty(),
    R.string.cat_network to desk.groups[R.string.cat_network].orEmpty(),
  )
  Column(modifier.background(Ambiance.paper).verticalScroll(rememberScrollState()).padding(vertical = 5.dp)) {
    for ((id, items) in groups) if (items.isNotEmpty()) {
      Text(stringResource(id), Modifier.padding(horizontal = 10.dp, vertical = 7.dp).semantics { heading() },
        style = Ambiance.bold, color = Ambiance.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
      for (item in items) {
        DeskMenu31(true, desk.commands(item)) { active, trigger ->
          DeskButton31("", item.run, active = active || stage.top && item === stage.home, hold = trigger) { pressed ->
            val fill = if (pressed) Modifier.background(Ambiance.selection) else Modifier
            Row(fill.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
              UnityIcon(item.picture, Modifier.size(20.dp))
              Text(item.label, style = Ambiance.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (pressed) Color.White else Ambiance.ink)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Location(stage: Stage31, wide: Boolean) {
  val desk = stage.desk
  Row(Modifier.fillMaxWidth().background(Ambiance.chrome).padding(horizontal = 4.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically) {
    DeskKey31(true, stringResource(R.string.folder_previous), "back", { stage.back?.run?.invoke() },
      enabled = stage.back != null, size = 17.dp)
    DeskKey31(true, stringResource(R.string.folder_next), "forward", { stage.next?.run?.invoke() },
      enabled = stage.next != null, size = 17.dp)
    val choices = stage.sections + stage.windows
    DeskMenu31(true, choices, Modifier.weight(1f).padding(horizontal = 5.dp)) { active, show ->
      DeskButton31("", show, active = active) { hot ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(if (hot) Ambiance.edge else Ambiance.paper)
          .border(1.dp, Ambiance.edge, RoundedCornerShape(4.dp)).heightIn(min = 33.dp).padding(horizontal = 7.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          UnityIcon(stage.current.picture, Modifier.size(17.dp))
          Text(stage.current.label, Modifier.weight(1f), color = Ambiance.ink, style = Ambiance.label,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
          val color = Ambiance.ink
          Canvas(Modifier.size(8.dp)) {
            drawPath(Path().apply {
              moveTo(0f, .25f * size.height)
              lineTo(size.width, .25f * size.height)
              lineTo(.5f * size.width, .8f * size.height)
              close()
            }, color)
          }
        }
      }
    }
    if (wide) {
      DeskKey31(true, desk.refresh.label, "refresh", desk.refresh.run, size = 18.dp)
      for (item in stage.views.take(2)) DeskKey31(true, item.label, item.picture, item.run, size = 16.dp,
        active = (item.picture == "grid") == stage.grid)
    }
    DeskKey31(true, desk.search.label, "preview", desk.search.run)
    DeskMenu31(true, stage.views + listOf(desk.prefs, desk.customize) + stage.windows) { lit, show ->
      DeskKey31(true, stringResource(R.string.luna_view), "tools", show, active = lit)
    }
  }
  Spacer(Modifier.fillMaxWidth().height(1.dp).background(Ambiance.edge))
}

@Composable
private fun Nautilus(
  stage: Stage31, drives: @Composable () -> Unit, modifier: Modifier,
) {
  val shape = if (stage.full) RectangleShape else RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)
  val scroll = rememberScrollState()
  LaunchedEffect(stage.group) { scroll.scrollTo(0) }
  val desk = stage.desk
  val items = stage.places
  BoxWithConstraints(modifier.fillMaxSize().shadow(if (stage.full) 0.dp else 10.dp, shape)
    .clip(shape).background(Ambiance.surface).border(.8.dp, Color.Black.copy(.5f), shape)) {
    val wide = maxWidth > 530.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val short = maxHeight < 405.dp
    Column(Modifier.fillMaxSize().padding(1.dp)) {
      if (!stage.full) DeskCaption31(true, stage.current.label, "home", stage.close, stage.minimize, stage.maximize,
        titleClick = stage.maximize)
      Location(stage, wide)
      Row(Modifier.fillMaxWidth().weight(1f)) {
        if (wide) {
          Places(stage, Modifier.width(171.dp).fillMaxHeight())
          Spacer(Modifier.width(1.dp).fillMaxHeight().background(Ambiance.edge))
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 5.dp, vertical = 6.dp)) {
          DeskFiles31(true, stage, items)
          if (stage.top || stage.group == R.string.glass_device) drives()
          if (stage.top && desk.recent.isNotEmpty()) {
            Text(stringResource(R.string.recent_opened), Modifier.padding(8.dp).semantics { heading() },
              style = Ambiance.bold, color = Ambiance.ink)
            DeskFiles31(true, stage, desk.recent, detail = true)
          }
        }
      }
      if (!short) {
        Spacer(Modifier.fillMaxWidth().height(.7.dp).background(Ambiance.edge))
        val count = pluralStringResource(R.plurals.items_count, items.size, items.size)
        val note = if (desk.storage.note.isBlank()) count else "$count · ${desk.storage.note}"
        Text(note, Modifier.fillMaxWidth().background(Ambiance.paper).padding(8.dp),
          color = Ambiance.ink, style = Ambiance.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
internal fun Unity(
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
    val stage = stage31(true, desk)
    val motion = LocalMotion.current
    BoxWithConstraints(modifier.fillMaxSize().background(Color(0xff302e29)).windowInsetsPadding(WindowInsets.safeDrawing)) {
      val wide = maxWidth >= 668.dp
      val low = maxHeight < 490.dp
      Image(painterResource(R.drawable.u31_precise), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
      val side by animateDpAsState(if (stage.full) 0.dp else if (wide) 23.dp else 6.dp,
        tween(if (motion) 160 else 0), label = "side")
      val gap by animateDpAsState(if (stage.full) 0.dp else if (low) 7.dp else 21.dp,
        tween(if (motion) 160 else 0), label = "top")
      Column(Modifier.fillMaxSize()) {
        if (stage.opened && stage.full && !stage.menu) DeskCaption31(true, stage.current.label, "home",
          stage.close, stage.minimize, stage.maximize, true, titleClick = stage.maximize)
        else Panel(stage, wide)
        Row(Modifier.fillMaxWidth().weight(1f)) {
          Launcher(stage, low)
          Box(Modifier.weight(1f).fillMaxHeight()) {
            androidx.compose.animation.AnimatedVisibility(stage.opened && !stage.menu, Modifier.fillMaxSize(),
              enter = if (motion) scaleIn(tween(190), .6f, TransformOrigin(0f, .12f)) + fadeIn(tween(145)) else EnterTransition.None,
              exit = if (motion) scaleOut(tween(140), .5f, TransformOrigin(0f, .12f)) + fadeOut(tween(100)) else ExitTransition.None) {
              Nautilus(stage, { if (access) drives() }, Modifier.padding(horizontal = side, vertical = gap))
            }
            if (stage.menu) Dash(stage, Modifier.fillMaxSize())
          }
        }
      }
      Notice(snackbar, Modifier.align(Alignment.BottomCenter))
    }
  })
}
