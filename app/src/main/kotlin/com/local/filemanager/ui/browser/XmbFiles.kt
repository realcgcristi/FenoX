package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.Emblem
import com.local.filemanager.ui.theme.Symbol

@Composable
internal fun XmbPath(
  state: BrowserUiState, home: () -> Unit, open: (String) -> Unit, grid: Boolean, toggle: () -> Unit,
) {
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  val root = BrowserSegment(stringResource(R.string.internal_storage), Environment.getExternalStorageDirectory().path)
  Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    val label = stringResource(R.string.home)
    IconButton(onClick = home, modifier = Modifier.semantics { contentDescription = label }) {
      Symbol(R.drawable.xmb_folder, Modifier.size(43.dp), state.isRoot)
    }
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      for (part in listOf(root) + state.segments) {
        ChevronRightGlyph(Modifier.size(15.dp), Color.White.copy(.65f))
        val current = part.path == state.path
        Text(part.name, Modifier.siblings(part.path, open).clickable(enabled = !current, role = Role.Button) { open(part.path) }
          .padding(horizontal = 6.dp, vertical = 13.dp), style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(if (current) 1f else .78f), maxLines = 1)
      }
    }
    val view = stringResource(if (grid) R.string.list_view else R.string.grid_view)
    IconButton(onClick = toggle, modifier = Modifier.semantics { contentDescription = view }) {
      Emblem(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView, Modifier.size(22.dp))
    }
  }
}

@Composable
internal fun XmbDock(actions: @Composable RowScope.() -> Unit) {
  Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.34f))))
    .navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceEvenly, content = actions)
}

@Composable
internal fun XmbCommand(tool: ToolbarItem?, enabled: Boolean, click: () -> Unit) {
  val symbol = when (tool) {
    Tool.Folder -> R.drawable.xmb_item_tex_ps3game_folder
    Tool.Recent -> R.drawable.xmb_playlist
    Tool.File -> R.drawable.xmb_playlist
    Tool.Refresh -> R.drawable.xmb_update
    Tool.Search -> R.drawable.xmb_inet_search
    Tool.Settings -> R.drawable.xmb_setting
    Pick.Delete -> R.drawable.xmb_mp_delete
    Pick.Properties -> R.drawable.xmb_tex_info
    null -> R.drawable.xmb_glyph_triangle
    else -> null
  }
  Column(Modifier.widthIn(min = 70.dp, max = 114.dp).heightIn(min = 54.dp)
    .graphicsLayer { alpha = if (enabled) 1f else .45f }
    .clickable(enabled = enabled, role = Role.Button, onClick = click).padding(horizontal = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    if (symbol != null) Symbol(symbol, Modifier.size(if (tool == null) 24.dp else 32.dp))
    else if (tool != null) Emblem(tool.icon, Modifier.padding(vertical = 5.dp).size(22.dp))
    Text(stringResource(tool?.title ?: R.string.action_more), maxLines = 1,
      overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
  }
}
