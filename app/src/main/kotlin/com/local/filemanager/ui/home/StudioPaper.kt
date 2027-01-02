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
import com.local.filemanager.data.SettingsStore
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

@Composable
internal fun Silica(s: Places) {
  val p = s.p
  val list = rememberLazyListState()
  val rows = listOf(s.desk.search, s.desk.refresh, s.desk.customize, s.desk.prefs)
  val brush = Brush.linearGradient(listOf(Color(0xff087078), Color(0xff073c54), Color(0xff071529)))
  val black = MaterialTheme.colorScheme.surface == Color.Black
  Box(Modifier.fillMaxSize().then(if (black) Modifier else Modifier.background(brush).drawWithCache {
    val light = Brush.radialGradient(listOf(Color(0x612ec998), Color.Transparent), Offset(0f, size.height * .57f), size.width * .9f)
    val wash = Brush.radialGradient(listOf(Color(0x615e79bd), Color.Transparent), Offset(size.width, 0f), size.width * .8f)
    onDrawBehind { drawRect(light); drawRect(wash) }
  }).clipToBounds()) {
    Pulley(rows, { !list.canScrollBackward }) {
      LazyColumn(Modifier.fillMaxSize(), state = list) {
        item {
          Box(Modifier.fillMaxWidth().height(4.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, p.accent, Color.Transparent))))
          Row(Modifier.fillMaxWidth().padding(11.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(s.menu) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu), tint = p.accent) }
            Text("FenoX", Modifier.weight(1f).padding(end = 9.dp), color = p.accent, fontSize = 32.sp,
              fontWeight = FontWeight.Light, textAlign = TextAlign.End)
          }
        }
        s.sections.forEach { (title, items) ->
          if (title != R.string.glass_device) item { Section(s, title) }
          items(items) { Place(s, it) }
          if (title == R.string.glass_device) item { s.drives() }
        }
        item { Controls(s) }
      }
    }
  }
}

@Composable
internal fun Pulley(
  rows: List<DeskItem>, atTop: () -> Boolean, content: @Composable () -> Unit,
) {
  val p = Style.Silica.surface()
  val haptic = LocalHapticFeedback.current
  val actions by rememberUpdatedState(rows)
  val top by rememberUpdatedState(atTop)
  val height = with(LocalDensity.current) { max(54.dp.toPx(), 23.sp.toPx() + 16.dp.toPx()) }
  val limit = rows.size * height
  var locked by remember(limit) { mutableStateOf(false) }
  var pull by remember(limit) { mutableFloatStateOf(0f) }
  val depth by animateFloatAsState(pull, label = "pulley")
  fun index(y: Float) = (y / height + .33f).toInt().coerceIn(0, rows.size) - 1
  val drag = remember(limit, height) {
    object : NestedScrollConnection {
      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (pull <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val before = pull
        pull = (before + available.y).coerceAtLeast(0f)
        if (pull == 0f) locked = false
        return Offset(0f, pull - before)
      }
      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || !top() || limit <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
        val before = index(pull)
        pull = (pull + available.y * .87f).coerceAtMost(limit)
        if (before != index(pull)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        return Offset(0f, available.y)
      }
      override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull == 0f) return Velocity.Zero
        if (pull >= limit) locked = true
        else {
          val selected = actions.getOrNull(index(pull))
          pull = 0f
          if (!locked) selected?.run?.invoke()
          locked = false
        }
        return available
      }
    }
  }
  fun close() { pull = 0f; locked = false }
  BackHandler(locked, ::close)
  Box(Modifier.fillMaxSize().clipToBounds()) {
    val amount = if (pull > 0f || !LocalMotion.current) pull else depth
    if (amount > 0f) Column(Modifier.fillMaxWidth().offset { IntOffset(0, (amount - limit).roundToInt()) }) {
      rows.indices.reversed().forEach { i ->
        Box(Modifier.height(with(LocalDensity.current) { height.toDp() }).fillMaxWidth()
          .background(if (!locked && index(pull) == i) p.focus else Color.Black.copy(.35f))
          .clickable(enabled = locked, role = Role.Button) { close(); rows[i].run() }, contentAlignment = Alignment.Center) {
          Text(rows[i].label, color = p.ink, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    Box(Modifier.fillMaxSize().offset { IntOffset(0, amount.roundToInt()) }.nestedScroll(drag)) { content() }
  }
}

@Composable
internal fun Bundles(s: Places) {
  val p = s.p
  val show = LocalPanel.current
  var pinned by rememberSaveable { mutableStateOf(false) }
  var expanded by rememberSaveable { mutableIntStateOf(0) }
  var batchKey by remember { mutableStateOf<String?>(null) }
  val settings = SettingsStore.get(LocalContext.current)
  val paused by settings.paused.collectAsState()
  val review = s.access && !paused && settings.recording
  val batches = inbox(review && !pinned)
  val inbox = stringResource(R.string.download_inbox)
  val decks = s.sections.filterKeys { it != R.string.glass_device }
  BackHandler(pinned || expanded != 0 || batchKey != null) {
    when { pinned -> pinned = false; batchKey != null -> batchKey = null; else -> expanded = 0 }
  }
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().shadow(3.dp).background(p.bar).padding(horizontal = 4.dp).heightIn(min = 57.dp),
      verticalAlignment = Alignment.CenterVertically) {
      IconButton(s.menu) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu), tint = Color.White) }
      Text(if (pinned) stringResource(R.string.home_pinned) else "FenoX", Modifier.weight(1f).padding(start = 9.dp),
        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
      IconToggleButton(pinned, { pinned = it }) {
        Box(Modifier.size(40.dp, 30.dp).background(Color.White.copy(if (pinned) 1f else .24f), CircleShape),
          contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.PushPin, stringResource(R.string.home_pinned), Modifier.size(19.dp).rotate(if (pinned) 0f else 42f),
            tint = if (pinned) p.accent else Color.White)
        }
      }
      IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label, tint = Color.White) }
    }
    Box(Modifier.fillMaxSize()) {
      LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 84.dp)) {
        if (!pinned) {
          item {
            Section(s, R.string.glass_device)
            Column(Modifier.fillMaxWidth().background(Color.White)) {
              Place(s, s.desk.storage)
              s.drives()
            }
          }
          if (review) {
            item {
              Row(Modifier.fillMaxWidth().clickable { show { close -> Inbox(close) } }.heightIn(min = 48.dp)
                .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(inbox, Modifier.weight(1f), color = p.accent, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp), tint = p.accent)
              }
            }
            items(batches.orEmpty().take(5)) { batch ->
              val first = batch.items.first()
              val source = batch.source ?: stringResource(R.string.cat_downloads)
              val name = if (batch.later) stringResource(R.string.workflow_later) + " · " + source else source
              val id = first.path
              val active = batchKey == id
              Column(Modifier.fillMaxWidth().background(Color.White).clickable {
                batchKey = if (active) null else id
                expanded = 0
              }.padding(horizontal = 15.dp, vertical = 13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  StudioIcon(Style.Inbox, if (batch.later) "later" else "inbox", Modifier.size(38.dp))
                  Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(name, color = p.ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!active) Text(first.name, color = p.ink.copy(.75f), maxLines = 1, style = MaterialTheme.typography.bodySmall, overflow = TextOverflow.MiddleEllipsis)
                  }
                  Text(batch.items.size.toString(), color = p.accent)
                  Icon(if (active) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = p.accent)
                }
                if (active) {
                  batch.items.take(4).forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                      Thumbnail(item, Modifier.size(42.dp).clip(RoundedCornerShape(3.dp)))
                      Text(item.name, Modifier.weight(1f).padding(horizontal = 10.dp), color = p.ink,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    }
                  }
                  TextButton({ show { close -> Inbox(close, batch) } }, Modifier.align(Alignment.End)) {
                    Text(inbox)
                    Icon(Icons.Rounded.OpenInNew, null, Modifier.padding(start = 8.dp).size(18.dp))
                  }
                } else Row(Modifier.padding(start = 52.dp, top = 7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  batch.items.take(4).forEach { Thumbnail(it, Modifier.size(47.dp).clip(RoundedCornerShape(3.dp))) }
                }
              }
              HorizontalDivider(color = p.page)
            }
          }
        }
        if (pinned && s.desk.pins.isEmpty()) item { Place(s, s.desk.customize, Modifier.background(Color.White)) }
        decks.forEach { (section, links) ->
          if (!pinned || section == R.string.home_pinned) {
            val group = section != R.string.luna_folders && section != R.string.home_pinned
            if (!group || expanded == section) {
              item { Box(if (group) Modifier.clickable { expanded = 0 } else Modifier) { Section(s, section) } }
              items(links) { item ->
                Place(s, item, Modifier.background(Color.White)) {
                  if (section == R.string.home_pinned) Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), tint = p.accent)
                }
                HorizontalDivider(Modifier.padding(start = 68.dp), color = p.page)
              }
            } else item {
              val bundle = DeskItem(stringResource(section), links.first().picture, links.joinToString(", ") { it.label }) {
                batchKey = null
                expanded = section
              }
              Place(s, bundle, Modifier.background(Color.White), hold = null) { Text(links.size.toString(), color = p.accent) }
              HorizontalDivider(color = p.page)
            }
          }
        }
      }
      Box(Modifier.align(Alignment.BottomEnd).padding(17.dp).size(56.dp).shadow(6.dp, CircleShape)
        .background(Color(0xffdb4437), CircleShape).clip(CircleShape).clickable(role = Role.Button, onClick = s.palette),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Add, stringResource(R.string.home_actions), tint = Color.White)
      }
    }
  }
}
