package com.local.filemanager.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LocalOpaque
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.crystal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(
  title: String, dismiss: () -> Unit, action: (@Composable () -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val dark = colors.surface.luminance() < .5f
  val shape = RoundedCornerShape(32.dp)
  val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Expanded, SheetValue.Hidden))
  val rim = Brush.linearGradient(listOf(Color.White.copy(if (dark) .32f else .96f),
    colors.outline.copy(.12f), Color.White.copy(if (dark) .14f else .83f)))
  ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
    dragHandle = null, containerColor = Color.Transparent, contentColor = colors.onSurface,
    tonalElevation = 0.dp, scrimColor = Color.Black.copy(if (dark) .42f else .23f),
    contentWindowInsets = { WindowInsets(0, 0, 0, 0) }) {
    BoxWithConstraints(Modifier.fillMaxWidth()
      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
      .padding(horizontal = 10.dp, vertical = 8.dp),
      contentAlignment = Alignment.BottomCenter) {
      val limit = minOf(630.dp, maxHeight * if (maxHeight < 410.dp) .89f else .69f)
      val fill = if (LocalOpaque.current) colors.surface else colors.surfaceContainerLow
      Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().heightIn(max = limit).clip(shape)
        .background(fill).border(1.dp, rim, shape).padding(bottom = 12.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(38.dp, 5.dp)
          .background(colors.onSurface.copy(.23f), CircleShape))
        Box(Modifier.fillMaxWidth().padding(horizontal = 9.dp).heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
          Text(title, Modifier.padding(horizontal = 48.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
          ToolButton(dismiss, Modifier.align(Alignment.CenterEnd)) {
            Box(Modifier.size(34.dp).crystal(CircleShape), contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.Close, stringResource(R.string.properties_close), Modifier.size(19.dp))
            }
          }
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
          content = content)
        if (action != null) {
          HorizontalDivider(color = colors.onSurface.copy(.1f))
          Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center) { action() }
        }
      }
    }
  }
}

@Composable
internal fun RecentSegments(type: SearchType, select: (SearchType) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().clip(CircleShape).background(colors.onSurface.copy(.075f)).padding(3.dp),
    verticalAlignment = Alignment.CenterVertically) {
    for (option in listOf(SearchType.Any, SearchType.Files, SearchType.Folders)) {
      val active = option == type
      Box(Modifier.weight(1f).clip(CircleShape)
        .background(if (active) colors.surfaceContainerHighest else Color.Transparent)
        .clickable(role = Role.Tab) { select(option) }.heightIn(min = 42.dp).padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center) {
        Text(stringResource(if (option == SearchType.Any) R.string.search_all_types else option.label),
          fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
          style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}
