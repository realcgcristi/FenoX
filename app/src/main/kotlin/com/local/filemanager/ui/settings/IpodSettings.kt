package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.IpodTitle
import com.local.filemanager.ui.theme.classicSelection

@Composable
internal fun IpodHeading(title: String, back: () -> Unit) {
  Column(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding()) { IpodTitle(title, back) }
}

@Composable
internal fun IpodSections(sections: List<Pair<Int, List<Preference>>>) {
  val colors = MaterialTheme.colorScheme
  val rows = sections.flatMap { it.second }
  var cursor by remember { mutableIntStateOf(0) }
  com.local.filemanager.ui.home.IpodControls(
    turn = { cursor = (cursor + it).coerceIn(rows.indices) },
    click = { rows[cursor].open() },
  )
  for ((section, items) in sections) {
    Text(stringResource(section), Modifier.fillMaxWidth().background(colors.surfaceVariant)
      .padding(horizontal = 12.dp, vertical = 5.dp).semantics { heading() }, color = colors.onSurfaceVariant,
      fontSize = 14.sp, fontWeight = FontWeight.Bold)
    HorizontalDivider(color = colors.outlineVariant)
    for (item in items) {
      val source = remember { MutableInteractionSource() }
      val pressed by source.collectIsPressedAsState()
      val focused by source.collectIsFocusedAsState()
      val index = rows.indexOf(item)
      val reveal = remember { BringIntoViewRequester() }
      val selected = cursor == index
      LaunchedEffect(selected) { if (selected) reveal.bringIntoView() }
      val active = pressed || focused || selected
      val ink = if (active) Color.White else colors.onSurface
      Row(Modifier.fillMaxWidth().then(if (active) Modifier.background(classicSelection(Style.Ipod)) else Modifier)
        .semantics { this.selected = selected }.bringIntoViewRequester(reveal)
        .clickable(source, null, role = Role.Button) { cursor = index; item.open() }
        .heightIn(min = 46.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(item.title), Modifier.weight(1f), color = ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = ink)
      }
    }
  }
}
