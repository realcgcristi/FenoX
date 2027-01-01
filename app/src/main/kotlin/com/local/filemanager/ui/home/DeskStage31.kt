package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.gate

internal class Stage31(
  val desk: Desk, val home: DeskItem, val sections: List<DeskItem>, val current: DeskItem, val group: Int,
  val opened: Boolean, val full: Boolean, val menu: Boolean, val grid: Boolean,
  val order: Int, val back: DeskItem?, val next: DeskItem?, val views: List<DeskItem>,
  val minimize: () -> Unit, val maximize: () -> Unit, val close: () -> Unit, val toggle: () -> Unit,
) {
  val top = group == 0
  fun sorted(items: List<DeskItem>) = when (order) {
    -1 -> items.sortedByDescending { it.label.lowercase() }
    1 -> items.sortedBy { it.label.lowercase() }
    else -> items
  }
  val places = sorted(if (top) desk.places else desk.groups[group].orEmpty())
  val windows = desk.tabs + desk.windows
}

@Composable
internal fun stage31(ubuntu: Boolean, desk: Desk): Stage31 {
  var opened by rememberSaveable { mutableStateOf(true) }
  var full by rememberSaveable { mutableStateOf(!ubuntu) }
  var menu by rememberSaveable { mutableStateOf(false) }
  var grid by rememberSaveable { mutableStateOf(true) }
  var order by rememberSaveable { mutableIntStateOf(0) }
  var history by rememberSaveable { mutableStateOf(listOf(0)) }
  var cursor by rememberSaveable { mutableIntStateOf(0) }
  val current = history[cursor].takeIf { it in desk.groups } ?: 0
  fun show(group: Int) {
    menu = false
    opened = true
    if (history[cursor] != group) {
      history = (history.take(cursor + 1) + group).takeLast(48)
      cursor = history.lastIndex
    }
  }
  BackHandler(menu || !opened || cursor > 0) {
    when {
      menu -> menu = false
      !opened -> opened = true
      else -> cursor--
    }
  }
  gate(when {
    menu -> "desk31/menu"
    opened -> "desk31/$current"
    else -> null
  })
  val home = DeskItem(stringResource(if (ubuntu) R.string.home else R.string.luna_computer),
    if (ubuntu) "home" else "computer") { show(0) }
  val sections = mutableListOf(home)
  for ((id, entries) in desk.groups) {
    val art = when (id) {
      R.string.luna_folders -> "folder"
      R.string.recent_opened -> "recent"
      R.string.home_pinned, R.string.bookmarks -> "favorites"
      R.string.smart_folders -> "smart"
      R.string.home_actions -> "tools"
      else -> entries.first().picture
    }
    sections += DeskItem(stringResource(id), art) { show(id) }
  }
  val back = if (cursor > 0) DeskItem(stringResource(R.string.folder_previous), "back") { cursor-- } else null
  val next = if (cursor < history.lastIndex) DeskItem(stringResource(R.string.folder_next), "forward") { cursor++ } else null
  val views = listOf(
    DeskItem(stringResource(R.string.grid_view), "grid") { grid = true },
    DeskItem(stringResource(R.string.list_view), "list") { grid = false },
    DeskItem(stringResource(R.string.sort_name_asc), "sort") { order = 1 },
    DeskItem(stringResource(R.string.sort_name_desc), "sort") { order = -1 },
    DeskItem(stringResource(R.string.home), "home") { order = 0; show(0) },
    desk.refresh,
  )
  return Stage31(desk, home, sections, sections[desk.groups.keys.indexOf(current) + 1], current, opened, full,
    menu, grid, order, back, next, views,
    minimize = { opened = false; menu = false },
    maximize = { full = !full },
    close = { opened = false; menu = false; history = listOf(0); cursor = 0 },
    toggle = { menu = !menu })
}

@Composable
internal fun DeskFiles31(
  ubuntu: Boolean, stage: Stage31, items: List<DeskItem>, modifier: Modifier = Modifier,
  detail: Boolean = !stage.grid, desktop: Boolean = false,
) {
  val font = if (ubuntu) Ambiance.label else Shell98.label
  val small = if (ubuntu) Ambiance.small else Shell98.small
  val ink = if (desktop) Color.White else if (ubuntu) Ambiance.ink else Shell98.ink
  val accent = if (ubuntu) Ambiance.accent else Shell98.active
  val size = if (ubuntu) 46.dp else 36.dp
  val density = LocalDensity.current.fontScale.coerceAtLeast(1f)
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val n = if (detail) 1 else (maxWidth / ((if (ubuntu) 98.dp else 89.dp) * density)).toInt().coerceIn(1, 10)
    Column(Modifier.fillMaxWidth()) {
      for (group in items.chunked(n)) {
        Row(Modifier.fillMaxWidth()) {
          for (item in group) {
            key(item.label, item.picture, item.note) {
              DeskMenu31(ubuntu, stage.desk.commands(item), Modifier.weight(1f)) { shown, toggle ->
                DeskButton31("", item.run, Modifier.fillMaxWidth(), active = shown, hold = toggle) { active ->
                  val color = if (active) Color.White else ink
                  val fill = if (active) accent else Color.Transparent
                  if (detail) Row(Modifier.fillMaxWidth().background(fill).heightIn(min = 45.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (ubuntu) UnityIcon(item.picture, Modifier.size(24.dp)) else Win98Icon(item.picture, Modifier.size(22.dp))
                    Text(item.label, Modifier.weight(1f), style = font, color = color, maxLines = 2,
                      overflow = TextOverflow.MiddleEllipsis)
                    if (item.note.isNotBlank()) Text(item.note, Modifier.widthIn(max = 101.dp), style = small,
                      color = color.copy(.82f), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                  } else {
                    val label = if (active && !ubuntu) Modifier.drawWithContent {
                      drawContent()
                      drawRect(Color.Yellow, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 3f))))
                    } else Modifier
                    Column(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = if (ubuntu) 10.dp else 8.dp),
                      horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      if (ubuntu) UnityIcon(item.picture, Modifier.size(size)) else Win98Icon(item.picture, Modifier.size(size))
                      Text(item.label, label.background(fill).padding(horizontal = 2.dp, vertical = 1.dp),
                        style = if (desktop) font.copy(shadow = Shadow(Color.Black, Offset(1f, 2f), 3f)) else font,
                        color = color, maxLines = 3, overflow = TextOverflow.MiddleEllipsis, textAlign = TextAlign.Center)
                    }
                  }
                }
              }
            }
          }
          if (group.size < n) Spacer(Modifier.weight((n - group.size).toFloat()))
        }
      }
    }
  }
}
