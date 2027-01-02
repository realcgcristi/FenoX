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
import androidx.compose.ui.unit.dp
import com.local.filemanager.data.Style
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.theme.surface

@Composable
internal fun StudioPrefs(style: Style, sections: List<Pair<Int, List<Preference>>>) {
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
