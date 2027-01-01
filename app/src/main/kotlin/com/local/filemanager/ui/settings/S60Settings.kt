package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.icons.S60Icon
import com.local.filemanager.ui.theme.*

@Composable
internal fun S60Settings(sections: List<Pair<Int, List<Preference>>>) {
  var selected by rememberSaveable { mutableIntStateOf(sections.first().second.first().title) }
  val scheme = MaterialTheme.colorScheme
  val strip = Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainerHighest))
  for ((section, items) in sections) {
    Text(stringResource(section), Modifier.fillMaxWidth().background(strip).semantics { heading() }
      .padding(horizontal = 14.dp, vertical = 5.dp), color = scheme.primary, style = MaterialTheme.typography.titleSmall)
    HorizontalDivider(color = scheme.outlineVariant)
    for (item in items) {
      val active = selected == item.title
      val ink = if (active) Color.White else scheme.onSurface
      Row(Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) selected = item.title }
        .clickable(role = Role.Button) { selected = item.title; item.open() }
        .then(if (active) Modifier.background(s60Selection()) else Modifier)
        .heightIn(min = 56.dp).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        S60Icon(item.icon, Modifier.size(42.dp))
        Text(stringResource(item.title), Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleMedium)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ink)
      }
    }
  }
}
