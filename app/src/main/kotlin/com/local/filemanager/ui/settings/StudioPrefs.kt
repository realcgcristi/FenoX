package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.theme.surface
import com.local.filemanager.ui.theme.epoch
import com.local.filemanager.ui.theme.plate

@Composable
internal fun StudioPrefs(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  if (style.collection) return Pages(style, sections)
  val p = style.surface()
  val vim = style == Style.Vim
  val silica = style == Style.Silica
  sections.forEach { (title, items) ->
    Text((if (vim) "-- " else "") + stringResource(title), Modifier.fillMaxWidth().semantics { heading() }
      .padding(16.dp, 14.dp), color = p.accent, style = MaterialTheme.typography.titleSmall,
      textAlign = if (silica) TextAlign.End else if (style == Style.Gear) TextAlign.Center else TextAlign.Start)
    items.forEachIndexed { index, item ->
      Row(Modifier.fillMaxWidth().background(if (silica || style == Style.Gear || vim) Color.Transparent else p.panel)
        .clickable(role = Role.Button, onClick = item.open).heightIn(min = 60.dp).padding(15.dp, 9.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (vim) Text((index + 1).toString().padStart(2), color = p.ink.copy(.7f))
        StudioIcon(style, item.icon, Modifier.size(if (vim) 21.dp else 36.dp))
        Text(stringResource(item.title), Modifier.weight(1f), color = p.ink)
        if (!silica && !vim) Text("›", style = MaterialTheme.typography.titleLarge, color = p.ink.copy(.6f))
      }
      if (!silica && !vim) HorizontalDivider(color = p.ink.copy(.14f))
    }
  }
}

@Composable
private fun Pages(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  val p = style.surface()
  val kin = style == Style.Kin
  val filer = style == Style.Risc
  val pen = style == Style.Courier
  val watch = style == Style.Pebble
  sections.forEachIndexed { index, (category, entries) ->
    val label = stringResource(category)
    Text(if (kin) label.uppercase() else label,
      Modifier.fillMaxWidth().padding(top = if (kin || pen || filer) 10.dp else 0.dp)
        .epoch(style, true).semantics { heading() }.padding(14.dp, if (kin) 12.dp else 8.dp),
      color = if (kin) p.accent else p.heading, fontStyle = if (pen || style == Style.Fsn) FontStyle.Italic else FontStyle.Normal,
      fontWeight = if (pen) FontWeight.Normal else FontWeight.Bold,
      style = if (kin || watch || pen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
      textAlign = if (filer || style == Style.Arena) TextAlign.Center else TextAlign.Start)
    if (filer) {
      BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xffdddddd)).border(1.dp, Color.Black).padding(5.dp)) {
        val columns = (maxWidth / 99.dp).toInt().coerceIn(2, 6)
        Column {
          for (row in entries.chunked(columns)) {
            Row(Modifier.fillMaxWidth()) {
              for (item in row) {
                Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = item.open).padding(6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally) {
                  StudioIcon(style, item.icon, Modifier.size(43.dp))
                  Text(stringResource(item.title), maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    color = p.ink, style = MaterialTheme.typography.bodyMedium)
                }
              }
              if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
            }
          }
        }
      }
    } else for (item in entries) {
      Row(Modifier.fillMaxWidth().plate(style, index % 2 == 0).clickable(role = Role.Button, onClick = item.open)
        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioIcon(style, item.icon, Modifier.size(if (style == Style.Fsn) 28.dp else 36.dp))
        Text(stringResource(item.title), Modifier.weight(1f), color = p.ink,
          style = if (watch) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
          fontWeight = if (watch) FontWeight.Bold else FontWeight.Normal)
        if (!kin && !pen) Text(if (watch) "▸" else "›", color = p.ink, style = MaterialTheme.typography.titleLarge)
      }
      if (kin || pen || watch) HorizontalDivider(color = p.ink.copy(if (watch) .83f else .24f))
    }
  }
}
