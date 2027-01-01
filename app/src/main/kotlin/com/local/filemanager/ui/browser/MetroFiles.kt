package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.CheckGlyph
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.icons.Icon
import java.text.DateFormat
import java.util.Date

@Composable
internal fun MetroPath(
  state: BrowserUiState,
  home: () -> Unit,
  open: (String) -> Unit,
  grid: Boolean,
  toggle: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val scroll = rememberScrollState()
  LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = home) {
      Icon(Icons.Rounded.Home, stringResource(R.string.home), Modifier.size(18.dp), colors.primary)
    }
    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
      ChevronRightGlyph(tint = colors.onSurfaceVariant)
      if (!state.isRoot) {
        val root = BrowserSegment(stringResource(R.string.metro_phone), Environment.getExternalStorageDirectory().path)
        for (segment in listOf(root) + state.segments.dropLast(1)) {
          TextButton(
            onClick = { open(segment.path) }, modifier = Modifier.siblings(segment.path, open),
            shape = RectangleShape,
            contentPadding = PaddingValues(horizontal = 4.dp),
          ) {
            Text(segment.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
          }
          ChevronRightGlyph(tint = colors.onSurfaceVariant)
        }
      }
    }
    IconButton(onClick = toggle) {
      Icon(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
        stringResource(if (grid) R.string.list_view else R.string.grid_view), Modifier.size(20.dp))
    }
  }
}

@Composable
internal fun MetroFolder(count: Int?, modifier: Modifier) {
  Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.BottomEnd) {
    if (count != null) {
      val description = pluralStringResource(R.plurals.items_count, count, count)
      Text(
        count.toString(),
        Modifier.clearAndSetSemantics { contentDescription = description }.padding(horizontal = 5.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = if (count >= 1000) 12.sp else 17.sp, maxLines = 1,
      )
    }
  }
}

@Composable
internal fun MetroCheck(selected: Boolean, modifier: Modifier) {
  val ink = MaterialTheme.colorScheme.onSurface
  Box(modifier.border(2.dp, ink), contentAlignment = Alignment.Center) {
    if (selected) CheckGlyph(Modifier.fillMaxSize(), ink)
  }
}

@Composable
internal fun MetroDetails(name: String, folder: Boolean, modified: Long, detail: String?, compact: Boolean) {
  val type = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme
  val locale = LocalResources.current.configuration.locales[0]
  val stamp = remember(modified, locale) {
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, locale).format(Date(modified))
  }
  Text(name, style = if (folder && !compact) type.titleLarge else type.bodyLarge, color = colors.onSurface,
    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
  Text(stamp, style = type.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
  if (detail != null) Text(detail, style = type.bodySmall, color = colors.onSurfaceVariant,
    maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
}
