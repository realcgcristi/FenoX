package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.ui.icons.S60Icon
import com.local.filemanager.ui.theme.*

@Composable
internal fun S60Options(entries: List<DeskItem>, dismiss: () -> Unit, title: String, note: String = "") {
  WindowDialog(dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    DialogBars()
    val scheme = MaterialTheme.colorScheme
    val first = remember { FocusRequester() }
    var cursor by remember { mutableIntStateOf(0) }
    fun activate(item: DeskItem) {
      dismiss()
      item.run()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
      Spacer(Modifier.matchParentSize().clickable(null, null, onClick = dismiss).clearAndSetSemantics {})
      Column(Modifier.fillMaxWidth()) {
        Surface(Modifier.widthIn(max = 400.dp).fillMaxWidth(.87f).weight(1f, false).padding(start = 4.dp),
          color = scheme.surface, shadowElevation = 8.dp, border = BorderStroke(1.dp, S60Blue)) {
          Column(Modifier.background(Brush.verticalGradient(listOf(scheme.surface, scheme.surfaceContainer)))) {
            Column(Modifier.fillMaxWidth().s60Rule(true).padding(horizontal = 10.dp, vertical = 7.dp)) {
              Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
              if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodyMedium, color = Color.White,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
              entries.forEachIndexed { index, item ->
                val active = cursor == index
                Row(Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                  .onFocusChanged { if (it.isFocused) cursor = index }
                  .clickable(role = Role.Button) { activate(item) }
                  .then(if (active) Modifier.background(s60Selection()) else Modifier)
                  .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  S60Icon(item.picture, Modifier.size(31.dp))
                  Text(item.label, style = MaterialTheme.typography.bodyLarge,
                    color = if (active) Color.White else scheme.onSurface)
                }
              }
            }
          }
        }
        S60Softkeys(R.string.select_item, { activate(entries[cursor]) }, R.string.rename_cancel, dismiss)
      }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
  }
}
