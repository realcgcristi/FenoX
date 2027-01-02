package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.icons.IosIcon
import com.local.filemanager.ui.theme.*
import java.text.Collator

private typealias Sections = List<Pair<Int, List<Preference>>>

@Composable
internal fun WindowHeading(style: Style, title: String, back: () -> Unit) {
  val root = title == stringResource(R.string.settings)
  val parent = stringResource(if (root) R.string.home else R.string.settings)
  when (style) {
    Style.Platinum -> Box(Modifier.fillMaxWidth().background(PlatinumPaint.metal).statusBarsPadding()) {
      PlatinumTitle(title, Modifier.platinumEdge(), if (root) "settings" else "preferences", close = back)
    }
    Style.Luna -> Row(Modifier.fillMaxWidth().background(Color(0xff0055dc)).statusBarsPadding()
      .background(LunaPaint.title).heightIn(min = 40.dp).padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically) {
      LunaIcon("settings", 22.dp, Modifier.padding(start = 4.dp))
      LunaLabel(title, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() },
        LunaPaint.caption, Color.White, 2)
      LunaFrameButton(3, back)
    }
    Style.Win11 -> Row(Modifier.fillMaxWidth().background(WinPaint.mica).statusBarsPadding()
      .heightIn(min = 45.dp).padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
      WinKey(DeskItem(parent, "back", run = back), Modifier.size(44.dp))
      Text(title, Modifier.weight(1f).padding(start = 5.dp).semantics { heading() }, style = WinPaint.title,
        color = WinPaint.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
      WinKey(DeskItem(stringResource(R.string.properties_close), "close", run = back), Modifier.size(44.dp), size = 14.dp)
    }
    Style.Ios6 -> IosNavigation(title, parent, back)
    else -> Unit
  }
}

@Composable
internal fun WindowPreferences(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val language by store.appLanguage.collectAsStateWithLifecycle()
  val mode by store.themeMode.collectAsStateWithLifecycle()
  val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  val values = mapOf(
    R.string.interface_style to style.title,
    R.string.settings_appearance to stringResource(themes.first { it.mode == style.appearance(mode) }.title),
    R.string.settings_language to language.label(),
    R.string.settings_about to version,
  )
  when (style) {
    Style.Ios6 -> IosGroups(sections, values)
    Style.Win11 -> WindowsSettings(sections, values)
    Style.Platinum -> Panels(sections.flatMap { it.second }, values)
    Style.Luna -> Categories(sections.flatMap { it.second }, values)
    else -> Unit
  }
}

@Composable
private fun Press(
  item: Preference, modifier: Modifier = Modifier,
  content: @Composable (Boolean) -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val hover by source.collectIsHoveredAsState()
  Box(modifier.hoverable(source).clickable(source, null, role = Role.Button, onClick = item.open)) {
    content(down || focus || hover)
  }
}

private val pointer = GenericShape { size, direction ->
  val w = size.width
  val h = size.height
  val r = h * .16f
  val lead = h * .38f
  fun x(value: Float) = if (direction == LayoutDirection.Rtl) w - value else value
  moveTo(x(0f), h * .5f)
  lineTo(x(lead), 0f)
  lineTo(x(w - r), 0f)
  quadraticTo(x(w), 0f, x(w), r)
  lineTo(x(w), h - r)
  quadraticTo(x(w), h, x(w - r), h)
  lineTo(x(lead), h)
  close()
}

@Composable
private fun IosNavigation(title: String, parent: String, back: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xff445873)).statusBarsPadding()
    .background(iosBlue).heightIn(min = 48.dp).padding(horizontal = 5.dp),
    contentAlignment = Alignment.CenterStart) {
    val width = (maxWidth * .25f).coerceIn(56.dp, 104.dp)
    Box(Modifier.widthIn(max = width).heightIn(min = 46.dp).clickable(source, null, role = Role.Button, onClick = back),
      contentAlignment = Alignment.Center) {
      Text(parent, Modifier.background(face(Style.Ios6, false, down, false), pointer)
        .border(1.dp, Color(0xff304566), pointer).padding(start = 17.dp, end = 9.dp, top = 7.dp, bottom = 7.dp),
        style = letter(Style.Ios6, 13, 17, 690).copy(shadow = Shadow(Color.Black.copy(.58f), Offset(0f, -1.5f), 1f)),
        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(title, Modifier.fillMaxWidth().padding(horizontal = width + 3.dp, vertical = 7.dp).semantics { heading() },
      style = classicTitle(Style.Ios6), fontSize = 19.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun IosGroups(sections: Sections, values: Map<Int, String>) {
  val dark = AquaNight
  val ink = if (dark) Color.White else Color(0xff101010)
  val hairline = if (dark) Color(0xff17191f) else Color(0xffb0b3b8)
  val shape = RoundedCornerShape(10.dp)
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  Column(Modifier.fillMaxWidth().pinstripe(dark).padding(horizontal = 10.dp)) {
    for ((id, items) in sections) {
      Text(stringResource(if (id == R.string.settings_language) R.string.settings_languages_and_input else id),
        Modifier.padding(start = 10.dp, top = 15.dp, bottom = 5.dp).semantics { heading() },
        style = letter(Style.Ios6, 16, 20, 690).copy(shadow = Shadow(if (dark) Color.Black else Color.White,
          Offset(0f, 1.8f), 1f)), color = if (dark) Color(0xffdee6f0) else Color(0xff45566f))
      Column(Modifier.fillMaxWidth().shadow(1.dp, shape).clip(shape)
        .background(if (dark) Color(0xff3a424c) else Color.White).border(1.dp, hairline, shape)) {
        items.forEachIndexed { index, item ->
          if (index > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(hairline.copy(.67f)))
          Press(item) { active ->
            val fill = if (active) Modifier.background(classicSelection(Style.Ios6)) else Modifier
            Row(fill.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 7.dp),
              horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
              IosIcon(if (item.title == R.string.toolbar) "tabs" else item.icon, Modifier.size(30.dp))
              Text(stringResource(item.title), Modifier.weight(1f), style = letter(Style.Ios6, 16, 20, 665),
                color = if (active) Color.White else ink)
              values[item.title]?.let {
                Text(it, Modifier.widthIn(max = 106.dp), style = letter(Style.Ios6, 15, 19, 435),
                  color = if (active || dark) Color.White else Color(0xff3a5d89), maxLines = 2, overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.End)
              }
              Canvas(Modifier.size(9.dp, 14.dp).rotate(if (rtl) 180f else 0f)) {
                val color = if (active) Color.White else Color(0xff89909b)
                val center = Offset(size.width * .82f, size.height / 2f)
                for (y in listOf(.1f, .9f)) drawLine(color, Offset(size.width * .15f, size.height * y),
                  center, 2.8.dp.toPx(), StrokeCap.Square)
              }
            }
          }
        }
      }
    }
  }
}
@Composable
private fun WindowsSearch(query: String, onChange: (String) -> Unit) {
  val source = remember { MutableInteractionSource() }
  val focused by source.collectIsFocusedAsState()
  val accent = if (focused) WinPaint.blue else WinPaint.ink.copy(.47f)
  val focus = LocalFocusManager.current
  val shape = RoundedCornerShape(5.dp)
  val label = stringResource(R.string.search)
  BasicTextField(query, onChange, Modifier.fillMaxWidth().clip(shape).background(WinPaint.surface.copy(.8f))
    .border(1.dp, WinPaint.edge, shape).drawWithContent {
      drawContent()
      drawLine(accent, Offset(0f, size.height), Offset(size.width, size.height), (if (focused) 4.dp else 2.dp).toPx())
    }.semantics { contentDescription = label },
    singleLine = true, interactionSource = source, textStyle = WinPaint.label.copy(color = WinPaint.ink),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    cursorBrush = SolidColor(WinPaint.blue), decorationBox = { field ->
      Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(start = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
          if (query.isEmpty()) Text(label, style = WinPaint.label, color = WinPaint.detail)
          field()
        }
        if (query.isEmpty()) Win11Icon("search", Modifier.padding(horizontal = 12.dp).size(16.dp), WinPaint.detail)
        else WinKey(DeskItem(stringResource(R.string.clear_search), "close") { onChange("") }, size = 14.dp)
      }
    })
}

@Composable
private fun WindowsSettings(sections: Sections, values: Map<Int, String>) {
  var query by rememberSaveable { mutableStateOf("") }
  var selected by rememberSaveable { mutableIntStateOf(0) }
  val resources = LocalResources.current
  val density = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val shape = RoundedCornerShape(7.dp)
  val entries = sections.flatMap { it.second }
  val about = entries.firstOrNull { it.title == R.string.settings_about }
  val categories = listOf(R.string.home) + sections.map { it.first }
  BoxWithConstraints(Modifier.fillMaxWidth().background(WinPaint.mica).padding(horizontal = 13.dp, vertical = 7.dp)) {
    val wide = maxWidth >= 540.dp * density
    val current = if (wide && query.isBlank()) selected else 0
    val groups = sections.mapIndexedNotNull { i, (id, items) ->
      val visible = items.filter {
        resources.getString(it.title).contains(query.trim(), true) || values[it.title]?.contains(query.trim(), true) == true
      }
      if (visible.isEmpty() || (current != 0 && current != i + 1)) null else id to visible
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      if (wide) Column(Modifier.width(180.dp * density), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WindowsSearch(query) { query = it; selected = 0 }
        Spacer(Modifier.height(7.dp))
        for ((i, title) in categories.withIndex()) {
          val active = current == i
          val art = when (title) {
            R.string.settings_appearance -> "appearance"
            R.string.settings_language -> "language"
            R.string.settings_about -> "details"
            else -> "home"
          }
          Press(Preference(title, art) { selected = i; query = "" }, Modifier.fillMaxWidth().clip(shape)
            .semantics { this.selected = active }) { down ->
            Box(Modifier.fillMaxWidth().background(if (down || active) WinPaint.hover else Color.Transparent),
              contentAlignment = Alignment.CenterStart) {
              if (active) Spacer(Modifier.size(3.dp, 18.dp).background(WinPaint.blue, CircleShape))
              Row(Modifier.fillMaxWidth().heightIn(min = 43.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Win11Icon(art, Modifier.size(22.dp))
                Text(stringResource(title), style = WinPaint.label, color = WinPaint.ink)
              }
            }
          }
        }
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (!wide) WindowsSearch(query) { query = it; selected = 0 }
        if (about != null && current == 0 && query.isBlank()) {
          Press(about, Modifier.fillMaxWidth().clip(shape)) { active ->
            Row(Modifier.fillMaxWidth().background(if (active) WinPaint.hover else Color.Transparent)
              .padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
              Sample(Style.Win11, WinPaint.blue)
              Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(stringResource(R.string.app_name), style = letter(Style.Win11, 19, 24, 645), color = WinPaint.ink)
                Text(stringResource(R.string.settings_version, values[about.title].orEmpty()),
                  style = WinPaint.label, color = WinPaint.detail)
              }
              Win11Icon("next", Modifier.padding(horizontal = 12.dp).size(14.dp).rotate(if (rtl) 180f else 0f), WinPaint.detail)
            }
          }
        }
        if (groups.isEmpty()) Text(stringResource(R.string.no_search_results, query.trim()),
          Modifier.padding(vertical = 12.dp), style = WinPaint.title, color = WinPaint.ink)
        for ((id, items) in groups) {
          Column(Modifier.fillMaxWidth().clip(shape).background(WinPaint.surface.copy(.72f)).border(1.dp, WinPaint.edge, shape)) {
            Text(stringResource(if (id == R.string.settings_language) R.string.settings_languages_and_input else id),
              Modifier.padding(horizontal = 15.dp, vertical = 12.dp).semantics { heading() },
              style = letter(Style.Win11, 16, 20, 630), color = WinPaint.ink)
            for (item in items) {
              WinLine()
              Press(item) { active ->
                Row(Modifier.fillMaxWidth().background(if (active) WinPaint.hover else Color.Transparent)
                  .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                  horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Win11Icon(if (item.title == R.string.toolbar) "apps" else item.icon, Modifier.size(21.dp), WinPaint.blue)
                  Text(stringResource(item.title), Modifier.weight(1f), style = WinPaint.label, color = WinPaint.ink)
                  values[item.title]?.let {
                    Text(it, Modifier.widthIn(max = 100.dp), style = WinPaint.small, color = WinPaint.detail,
                      maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                  }
                  Win11Icon("next", Modifier.size(14.dp).rotate(if (rtl) 180f else 0f), WinPaint.detail)
                }
              }
            }
          }
        }
      }
    }
  }
}
@Composable
private fun Panels(items: List<Preference>, values: Map<Int, String>) {
  var grid by rememberSaveable { mutableStateOf(true) }
  var descending by rememberSaveable { mutableStateOf(false) }
  val resources = LocalResources.current
  val language = LocalConfiguration.current.locales[0]
  val collator = remember(language) { Collator.getInstance(language) }
  val ordered = items.sortedWith { a, b -> collator.compare(resources.getString(a.title), resources.getString(b.title)) }
  val list = if (descending) ordered.reversed() else ordered
  val density = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val dark = PlatinumPaint.dark
  val ink = PlatinumPaint.ink
  val sort = if (descending) R.string.sort_name_asc else R.string.sort_name_desc
  Column(Modifier.fillMaxWidth().background(PlatinumPaint.metal).platinumEdge().padding(3.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).background(PlatinumPaint.tray)
      .platinumEdge(outline = false), verticalAlignment = Alignment.CenterVertically) {
      Text(pluralStringResource(R.plurals.items_count, items.size, items.size), Modifier.weight(1f).padding(horizontal = 10.dp),
        style = PlatinumPaint.label, color = ink)
      val key = Modifier.size(43.dp, 40.dp)
      PlatinumKey(DeskItem(stringResource(R.string.grid_view), "grid") { grid = true }, key, grid)
      PlatinumKey(DeskItem(stringResource(R.string.list_view), "list") { grid = false }, key, !grid)
      val source = remember { MutableInteractionSource() }
      val pressed by source.collectIsPressedAsState()
      val hint = stringResource(sort)
      Box(key.platinumEdge(!pressed, false).clickable(source, null, role = Role.Button) { descending = !descending }
        .semantics { contentDescription = hint }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(17.dp, 12.dp).graphicsLayer { if (descending) scaleY = -1f }) {
          for (i in 0..3) drawLine(ink, Offset(0f, size.height * i / 3),
            Offset(size.width * (1f - .23f * i), size.height * i / 3), 2.dp.toPx())
        }
      }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().background(PlatinumPaint.surface).platinumEdge(false).padding(2.dp)) {
      val columns = if (grid) (maxWidth / (102.dp * density)).toInt().coerceIn(1, 5) else 1
      Column(Modifier.fillMaxWidth().padding(vertical = if (grid) 12.dp else 0.dp)) {
        list.chunked(columns).forEachIndexed { index, group ->
          Row(Modifier.fillMaxWidth()) {
            for (item in group) {
              val icon = if (item.title == R.string.toolbar) "edit" else item.icon
              Press(item, Modifier.weight(1f)) { active ->
                val selection = if (active) PlatinumPaint.selection else Color.Transparent
                val color = if (active) Color.White else ink
                if (grid) Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 13.dp),
                  horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  PlatinumIcon(icon, Modifier.size(37.dp).drawWithContent {
                    drawContent()
                    if (active) drawRect(Color.Black.copy(.34f), blendMode = BlendMode.SrcAtop)
                  })
                  Text(stringResource(item.title), Modifier.background(selection).padding(horizontal = 3.dp, vertical = 1.dp),
                    style = PlatinumPaint.label, color = color, textAlign = TextAlign.Center)
                } else {
                  val stripe = if (index % 2 == 0) PlatinumPaint.surface else if (dark) Color(0xff30303a) else Color(0xffececf5)
                  Row(Modifier.fillMaxWidth().background(if (active) selection else stripe).heightIn(min = 44.dp)
                    .padding(horizontal = 10.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PlatinumIcon(icon, Modifier.size(20.dp))
                    Text(stringResource(item.title), Modifier.weight(1f), style = PlatinumPaint.label, color = color)
                    values[item.title]?.let {
                      Text(it, Modifier.widthIn(max = 100.dp), style = PlatinumPaint.small, color = color,
                        textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                  }
                }
              }
            }
            if (group.size < columns) Spacer(Modifier.weight((columns - group.size).toFloat()))
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp).heightIn(min = 20.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
      Text(stringResource(if (descending) R.string.sort_name_desc else R.string.sort_name_asc),
        style = PlatinumPaint.small, color = ink)
    }
  }
}
@Composable
private fun Categories(items: List<Preference>, values: Map<Int, String>) {
  var grid by rememberSaveable { mutableStateOf(false) }
  val dark = LunaPaint.dark
  val blue = if (dark) Color(0xff263775) else Color(0xff6277d3)
  val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val density = LocalDensity.current
  val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
  val insets = WindowInsets.systemBars.asPaddingValues()
  val available = window - insets.calculateTopPadding() - insets.calculateBottomPadding() - 60.dp
  val version = values[R.string.settings_about].orEmpty()
  val style = values[R.string.interface_style].orEmpty()
  BoxWithConstraints(Modifier.fillMaxWidth().background(if (grid) LunaPaint.paper else blue)) {
    val wide = maxWidth >= 526.dp * scale
    Column(Modifier.fillMaxWidth().heightIn(min = available.coerceAtLeast(0.dp))) {
      Row(Modifier.fillMaxWidth().background(LunaPaint.chrome).lunaRule().padding(start = 7.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        LunaLabel(stringResource(R.string.luna_address), Modifier.widthIn(max = 90.dp),
          style = LunaPaint.small, color = LunaPaint.quiet)
        Row(Modifier.weight(1f).background(LunaPaint.paper).border(1.dp, Color(0xff7f9db9))
          .padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          LunaIcon("settings", 18.dp)
          LunaLabel(stringResource(if (grid) R.string.grid_view else R.string.categories), Modifier.padding(start = 5.dp))
        }
        LunaKey(R.string.list_view, { grid = false }, Modifier.width(40.dp), active = !grid) { LunaIcon("list", 21.dp) }
        LunaKey(R.string.grid_view, { grid = true }, Modifier.width(40.dp), active = grid) { LunaIcon("grid", 21.dp) }
      }
      Row(Modifier.fillMaxWidth()) {
        if (wide) {
          var expanded by rememberSaveable { mutableStateOf(true) }
          val cap = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)
          val tones = if (dark) listOf(Color(0xff4263ab), Color(0xff293972)) else listOf(Color(0xff7ba2e7), blue)
          Column(Modifier.width(157.dp * scale).heightIn(min = (available - 40.dp).coerceAtLeast(0.dp))
            .background(Brush.verticalGradient(tones)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Column(Modifier.fillMaxWidth().clip(cap).background(Color(0xffd6dff7))) {
              Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff003caf), Color(0xff285dc8))))
                .clickable(role = Role.Button, onClickLabel = stringResource(if (expanded) R.string.preview_collapse else R.string.preview_expand))
                { expanded = !expanded }.heightIn(min = 40.dp).padding(horizontal = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                LunaIcon("settings", 21.dp)
                LunaLabel(stringResource(R.string.luna_tasks), Modifier.weight(1f), LunaPaint.section, Color.White, 2)
                LunaDisclosure(expanded)
              }
              if (expanded) {
                for (item in items.filter { it.title == R.string.check_updates || it.title == R.string.setup_title }) {
                  Press(item) { down ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 43.dp).padding(horizontal = 5.dp, vertical = 4.dp),
                      horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                      LunaIcon(item.icon, 18.dp)
                      Text(stringResource(item.title), style = LunaPaint.small, color = Color(0xff133e9e),
                        textDecoration = if (down) TextDecoration.Underline else TextDecoration.None)
                    }
                  }
                }
              }
            }
            Column(Modifier.fillMaxWidth().clip(cap).background(Color(0xffd6dff7))) {
              LunaLabel(stringResource(R.string.luna_details), Modifier.fillMaxWidth().background(
                Brush.horizontalGradient(listOf(Color.White, Color(0xffbecdf2)))).padding(7.dp),
                LunaPaint.section, Color(0xff164795))
              Column(Modifier.padding(7.dp)) {
                LunaLabel(stringResource(R.string.app_name), style = LunaPaint.section, color = Color.Black)
                LunaLabel(stringResource(R.string.settings_version, version), style = LunaPaint.small, color = Color.Black, lines = 2)
                LunaLabel(style, style = LunaPaint.small, color = Color.Black, lines = 2)
              }
            }
          }
        }
        BoxWithConstraints(Modifier.weight(1f).background(if (grid) LunaPaint.paper else blue)) {
          if (!grid) LunaIcon("settings", 175.dp, Modifier.align(Alignment.BottomEnd).alpha(.08f))
          val columns = (maxWidth / ((if (grid) 101.dp else 187.dp) * scale)).toInt().coerceIn(1, if (grid) 5 else 2)
          Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 12.dp)) {
            if (!grid) Text(stringResource(R.string.categories), Modifier.padding(start = 4.dp, bottom = 9.dp).semantics { heading() },
              style = letter(Style.Ps2, 23, 28, 730), color = Color(0xffe6edff))
            for (row in items.chunked(columns)) {
              Row(Modifier.fillMaxWidth()) {
                for (item in row) {
                  val icon = if (item.title == R.string.toolbar) "tabs" else item.icon
                  Press(item, Modifier.weight(1f)) { active ->
                    if (grid) Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
                      horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                      LunaIcon(icon, 39.dp)
                      Text(stringResource(item.title), Modifier.background(if (active) LunaPaint.blue else Color.Transparent)
                        .padding(horizontal = 3.dp), style = LunaPaint.body, color = if (active) Color.White else LunaPaint.text,
                        textAlign = TextAlign.Center)
                    } else Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(vertical = 5.dp, horizontal = 3.dp),
                      horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                      LunaIcon(icon, if (columns == 1) 38.dp else 35.dp)
                      Text(stringResource(item.title), style = LunaPaint.section.copy(
                        shadow = Shadow(Color(0xff2a4387), Offset(1f, 1.5f), 1.5f)), color = Color.White,
                        textDecoration = if (active) TextDecoration.Underline else TextDecoration.None)
                    }
                  }
                }
                if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
              }
            }
          }
        }
      }
    }
  }
}
