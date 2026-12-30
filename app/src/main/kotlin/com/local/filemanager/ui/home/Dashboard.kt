package com.local.filemanager.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.StorageInfo
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.Doticon
import com.local.filemanager.ui.icons.Glyph
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.Matrix
import com.local.filemanager.ui.theme.Signal

@Composable
private fun Dial(storage: StorageInfo, link: HomeLink, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val ink = colors.onSurface
  val percent = storage.usedPercent.coerceIn(0, 100)
  val ready = storage.totalBytes > 0
  val marker = if (ready) storage.usedBytes.toFloat() / storage.totalBytes * 360f else 0f
  Box(
    modifier.aspectRatio(1f).clip(CircleShape).background(colors.surfaceContainer)
      .clickable(onClick = link.open),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(Modifier.fillMaxSize().padding(10.dp)) {
      val radius = size.minDimension / 2
      for (i in 0 until 60) {
        val major = i % 5 == 0
        val length = radius * if (major) .135f else .074f
        val color = if (i * 6 < marker) ink else ink.copy(alpha = if (major) .48f else .23f)
        rotate(i * 6f) {
          drawLine(color, Offset(center.x, 0f), Offset(center.x, length), if (major) 1.8.dp.toPx() else 1.dp.toPx(), StrokeCap.Round)
        }
      }
      if (ready) rotate(marker) {
        val end = Offset(center.x, radius * .15f)
        drawLine(Signal, Offset(center.x, 0f), end, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(Signal, 3.5.dp.toPx(), end)
      }
    }
    Column(
      Modifier.fillMaxWidth(.7f),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (ready) Matrix("$percent%", if (percent == 100) 22.sp else 26.sp,
        stringResource(R.string.storage_used_percent, percent))
      Text(link.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
  }
}

@Composable
internal fun Storage(storage: StorageInfo, refreshing: Boolean, analysis: HomeLink?, open: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val ready = storage.totalBytes > 0
  val title = stringResource(R.string.cat_internal_storage)
  val free = if (ready) stringResource(R.string.analysis_free_space, formatSize(storage.freeBytes))
    else stringResource(if (refreshing) R.string.loading else R.string.unknown)
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val small = maxWidth.value / LocalDensity.current.fontScale < 295
    val split = analysis != null && !small
    val side = if (split) minOf(222.dp, (maxWidth - 12.dp) / 2) else 142.dp
    Column {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (analysis != null && !small) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
          Dial(storage, analysis, Modifier.size(side))
        }
        Surface(
          modifier = Modifier.weight(1f), onClick = open, color = colors.surfaceContainer, shape = RoundedCornerShape(24.dp),
        ) {
          Column(
            Modifier.heightIn(min = side).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(title, Modifier.weight(1f, fill = false), style = type.titleSmall, textAlign = TextAlign.Center)
              Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(16.dp))
            }
            Glyph(Doticon.Folder, Modifier.size(if (split) 64.dp else 52.dp))
            Text(free, style = type.titleMedium, textAlign = TextAlign.Center)
            if (ready) Text(
              stringResource(R.string.storage_usage, formatSize(storage.usedBytes), formatSize(storage.totalBytes)),
              style = type.bodySmall.copy(textDirection = TextDirection.Ltr), color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            )
          }
        }
      }
      if (analysis != null && small) {
        Surface(onClick = analysis.open, modifier = Modifier.padding(top = 8.dp), shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer) {
          Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(analysis.title, Modifier.weight(1f), style = type.titleMedium)
            if (ready) Matrix("${storage.usedPercent}%", 19.sp, analysis.detail)
          }
        }
      }
    }
  }
}

@Composable
private fun Quick(link: HomeLink?, search: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val label = stringResource(R.string.storage_search)
  val measure = rememberTextMeasurer()
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val space = constraints.maxWidth / 2 - with(LocalDensity.current) { 66.dp.roundToPx() }
    val stack = link != null && listOf(link.title, label).any { measure.measure(it, style = type.titleSmall).size.width > space }
    val items = listOfNotNull(link, HomeLink(null, label, Icons.Outlined.Search, "", open = search))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for (group in items.chunked(if (stack) 1 else 2)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          for (item in group) {
            val primary = item === link
            Surface(
              modifier = Modifier.weight(1f).fillMaxHeight(), onClick = item.open, shape = CircleShape,
              color = if (primary) Color(0xFFD71920) else colors.surfaceContainer,
              contentColor = if (primary) Color.White else colors.onSurface,
            ) {
              Row(
                Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              ) {
                Icon(item.icon, null)
                Column {
                  Text(item.title, style = type.titleSmall)
                  if (item.detail.isNotEmpty()) Text(item.detail, style = type.bodySmall.copy(textDirection = TextDirection.Ltr))
                }
              }
            }
          }
        }
      }
    }
  }
}

private val symbols = mapOf(
  HomeCategory.Downloads to Doticon.Download,
  HomeCategory.Images to Doticon.Images,
  HomeCategory.Video to Doticon.Video,
  HomeCategory.Audio to Doticon.Audio,
  HomeCategory.Documents to Doticon.Document,
  HomeCategory.Apps to Doticon.Apps,
)

@Composable
internal fun Dashboard(links: Shortcuts, search: () -> Unit, wide: Boolean) {
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (wide) 0.dp else 12.dp)) {
    val width = maxWidth.value / LocalDensity.current.fontScale
    val columns = if (width >= 306) 3 else if (width >= 186) 2 else 1
    Column {
      Quick(links.categories.firstOrNull(), search)
      if (links.categories.size > 1) Spacer(Modifier.height(16.dp))
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        links.categories.drop(1).chunked(columns).forEach { group ->
          Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (link in group) {
              Surface(
                onClick = link.open, modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer,
              ) {
                if (group.size < 3 && width >= group.size * 156) {
                  Row(
                    Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    Icon(link.icon, null, Modifier.size(26.dp))
                    Column {
                      Text(link.title, style = type.titleSmall)
                      Text(link.detail, style = type.bodySmall.copy(textDirection = TextDirection.Ltr), color = colors.onSurfaceVariant)
                    }
                  }
                } else Column(
                  Modifier.padding(horizontal = 6.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  val icon = symbols[link.category]
                  if (icon == null) Icon(link.icon, null, Modifier.size(44.dp))
                  else Glyph(icon, Modifier.size(44.dp))
                  Spacer(Modifier.height(12.dp))
                  Text(link.title, style = type.titleSmall, textAlign = TextAlign.Center)
                  Text(link.detail, style = type.bodySmall.copy(textDirection = TextDirection.Ltr), color = colors.onSurfaceVariant)
                }
              }
            }
          }
        }
      }
      if (links.actions.isNotEmpty()) {
        val count = if (width >= 78 * links.actions.size) links.actions.size else if (width > 156) 2 else 1
        Spacer(Modifier.height(20.dp))
        for (group in links.actions.chunked(count)) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (link in group) {
              Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = link.open).padding(bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Box(Modifier.size(58.dp).background(colors.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
                  Icon(link.icon, null, Modifier.size(26.dp))
                }
                Text(link.title, Modifier.padding(top = 6.dp), style = type.labelMedium, textAlign = TextAlign.Center)
                if (link.detail.isNotEmpty()) Text(link.detail, style = type.bodySmall.copy(textDirection = TextDirection.Ltr), color = colors.onSurfaceVariant,
                  textAlign = TextAlign.Center)
              }
            }
          }
        }
      }
    }
  }
}
