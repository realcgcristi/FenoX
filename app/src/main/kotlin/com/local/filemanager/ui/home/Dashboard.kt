package com.local.filemanager.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.Doticon
import com.local.filemanager.ui.icons.Glyph
import com.local.filemanager.ui.theme.Matrix
import com.local.filemanager.ui.theme.Signal

@Composable
private fun Symbol(link: HomeLink) {
  val glyph = when (link.category) {
    HomeCategory.Downloads -> Doticon.Download
    HomeCategory.Images -> Doticon.Images
    HomeCategory.Video -> Doticon.Video
    HomeCategory.Audio -> Doticon.Audio
    HomeCategory.Documents -> Doticon.Document
    HomeCategory.Apps -> Doticon.Apps
    else -> null
  }
  if (glyph == null) Icon(link.icon, null, Modifier.size(36.dp))
  else Glyph(glyph, Modifier.size(38.dp))
}

@Composable
internal fun Storage(storage: StorageInfo, refreshing: Boolean, analysis: HomeLink?, open: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val ready = storage.totalBytes > 0
  val percent = storage.usedPercent.coerceIn(0, 100)
  val joint = if (analysis == null) 20.dp else 5.dp
  Surface(
    onClick = open, color = colors.surfaceContainer, contentColor = colors.onSurface,
    shape = RoundedCornerShape(20.dp, 20.dp, joint, joint),
  ) {
    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.cat_internal_storage), Modifier.weight(1f, fill = false), style = type.titleMedium)
          Spacer(Modifier.width(6.dp))
          Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.height(20.dp))
        if (ready) {
          Matrix("$percent%", 38.sp, stringResource(R.string.storage_used_percent, percent))
          Spacer(Modifier.height(10.dp))
          Text(
            stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
            style = type.bodyMedium, color = colors.onSurfaceVariant,
          )
        } else Text(stringResource(if (refreshing) R.string.loading else R.string.unknown))
      }
      if (ready) {
        val dim = if (colors.surface.luminance() < .5f) Color(0xFF464646) else Color(0xFFE0E0E0)
        val ink = colors.onSurface
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        BoxWithConstraints(Modifier.fillMaxWidth(.36f), contentAlignment = Alignment.CenterEnd) {
          Canvas(Modifier.size(minOf(maxWidth, 120.dp))) {
            val step = size.minDimension / 10
            for (i in 0..99) {
              val column = if (rtl) 9 - i / 10 else i / 10
              val center = Offset((column + .5f) * step, (9.5f - i % 10) * step)
              drawCircle(when {
                i == percent - 1 -> Signal
                i < percent -> ink
                else -> dim
              }, step * .345f, center)
            }
          }
        }
      }
    }
  }
  if (analysis != null) {
    Surface(
      onClick = analysis.open, modifier = Modifier.padding(top = 4.dp), color = colors.surfaceContainer,
      shape = RoundedCornerShape(5.dp, 5.dp, 20.dp, 20.dp),
    ) {
      Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(analysis.icon, null, Modifier.size(22.dp))
        Text(analysis.title, Modifier.weight(1f), style = type.titleSmall)
        if (ready) Text(stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes)),
          Modifier.weight(.86f), style = type.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
      }
    }
  }
}

@Composable
internal fun Dashboard(links: Shortcuts) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val width = maxWidth.value / LocalDensity.current.fontScale
    val columns = when {
      width >= 660 -> 6
      width >= 324 && links.categories.size != 4 -> 3
      width >= 206 -> 2
      else -> 1
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      links.categories.chunked(columns).forEach { group ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          group.forEach { link ->
            Surface(
              onClick = link.open, modifier = Modifier.weight(1f).fillMaxHeight(),
              shape = RoundedCornerShape(16.dp), color = colors.surfaceContainer, contentColor = colors.onSurface,
            ) {
              Column(Modifier.padding(14.dp)) {
                Text(link.title, style = type.titleSmall)
                Text(link.detail, style = type.bodySmall, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Symbol(link)
              }
            }
          }
        }
      }
      if (links.actions.isNotEmpty()) {
        val count = if (width >= 78 * links.actions.size) links.actions.size else if (width > 156) 2 else 1
        Spacer(Modifier.height(10.dp))
        links.actions.chunked(count).forEach { group ->
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (link in group) {
              Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = link.open),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp).background(colors.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
                  Icon(link.icon, null, Modifier.size(24.dp))
                }
                Text(link.title, Modifier.padding(top = 6.dp), style = type.labelMedium, textAlign = TextAlign.Center)
                if (link.detail.isNotEmpty()) Text(link.detail, style = type.bodySmall, color = colors.onSurfaceVariant,
                  textAlign = TextAlign.Center)
              }
            }
          }
        }
      }
    }
  }
}
