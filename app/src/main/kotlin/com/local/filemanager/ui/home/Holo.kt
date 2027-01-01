package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.formatSize

@Composable
internal fun Holo(
  stats: HomeStats,
  links: Shortcuts,
  access: Boolean,
  refreshing: Boolean,
  snackbar: SnackbarHostState,
  drives: @Composable () -> Unit,
  grant: () -> Unit,
  open: (HomeCategory) -> Unit,
  refresh: () -> Unit,
  search: () -> Unit,
  settings: () -> Unit,
  remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?,
  modifier: Modifier,
) = Mobile(false, stats, links, access, refreshing, snackbar, drives, grant, open,
  refresh, search, settings, remove, launch, modifier)

internal val holoBlue = Color(0xff33b5e5)
internal val mobileText = TextStyle(fontFamily = FontFamily.SansSerif, color = Color.White, fontSize = 14.sp,
  lineHeight = 17.sp, shadow = Shadow(Color.Black, Offset(0f, 2f), 4f))

@Composable
internal fun MobileSearch(samsung: Boolean, search: HomeLink, modifier: Modifier) {
  val glass = if (samsung) Modifier.border(.8.dp, Color.Black.copy(.48f))
    .padding(1.dp).border(2.dp, Color.White.copy(.65f)) else Modifier
  Row(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = search.title, onClick = search.open)
    .drawWithCache {
      val brush = Brush.verticalGradient(listOf(Color.White.copy(if (samsung) .15f else .32f),
        Color.White.copy(if (samsung) .09f else .24f)))
      val stroke = 1.dp.toPx()
      onDrawBehind {
        drawLine(Color.Black.copy(.4f), Offset(0f, size.height + stroke),
          Offset(size.width, size.height + stroke), stroke * 2)
        drawRoundRect(brush, cornerRadius = androidx.compose.ui.geometry.CornerRadius(if (samsung) 0f else 2.dp.toPx()))
      }
    }.then(glass).padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(R.string.app_name), style = mobileText.copy(fontFamily = FontFamily.Serif,
      fontSize = 23.sp, lineHeight = 26.sp), maxLines = 1)
    Spacer(Modifier.width(14.dp))
    Text(search.title, Modifier.weight(1f), style = mobileText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Image(painterResource(if (samsung) R.drawable.touch30_search else R.drawable.holo30_ic_home_search_normal_holo),
      null, Modifier.size(27.dp), colorFilter = ColorFilter.tint(Color.White))
  }
}

@Composable
internal fun HoloStorage(stats: HomeStats, access: Boolean, refreshing: Boolean, link: HomeLink, refresh: () -> Unit,
  modifier: Modifier,
) {
  val disk = stats.storage
  val title = if (access && disk.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes))
    else link.title
  Column(modifier.background(Brush.verticalGradient(listOf(Color(0xef262626), Color(0xf3060606))))
    .border(1.dp, Color.White.copy(.33f))) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = link.title, onClick = link.open)
      .padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
        if (title != link.title) Text(link.title, color = holoBlue, style = mobileText,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, style = mobileText.copy(fontWeight = FontWeight.Light, fontSize = 25.sp, lineHeight = 29.sp),
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (access) Image(painterResource(R.drawable.holo30_ic_menu_refresh),
        stringResource(if (refreshing) R.string.loading else R.string.refresh),
        Modifier.size(48.dp).clickable(role = Role.Button, enabled = !refreshing, onClick = refresh).padding(10.dp))
    }
    if (access && disk.totalBytes > 0) {
      Row(Modifier.fillMaxWidth().height(9.dp).background(Color(0xff414141))) {
        var occupied = disk.usedBytes.coerceIn(0L, disk.totalBytes)
        val slices = listOf(stats.images.sizeBytes to Color(0xffaa66cc), stats.video.sizeBytes to Color(0xffffbb33),
          stats.audio.sizeBytes to Color(0xff99cc00))
        for ((bytes, color) in slices + (occupied to holoBlue)) {
          val used = bytes.coerceIn(0L, occupied)
          occupied -= used
          if (used > 0) Spacer(Modifier.weight(used.toFloat() / disk.totalBytes).fillMaxHeight().background(color))
        }
        if (disk.usedBytes < disk.totalBytes) Spacer(Modifier.weight((disk.totalBytes - disk.usedBytes.coerceAtLeast(0L)).toFloat() / disk.totalBytes))
      }
    }
  }
}

@Composable
internal fun HoloIcon(name: String, modifier: Modifier) {
  MobileBadge(holoArt(name) ?: R.drawable.holo30_ic_doc_generic_am, modifier.padding(3.dp))
}

@Composable
internal fun MobileBadge(id: Int, modifier: Modifier) {
  val tone = when (id) {
    R.drawable.holo30_ic_doc_text_am, R.drawable.holo30_ic_doc_generic_am,
    R.drawable.holo30_ic_doc_image, R.drawable.holo30_ic_doc_video_am,
    R.drawable.holo30_ic_doc_audio_am, R.drawable.holo30_ic_doc_pdf,
    R.drawable.holo30_ic_doc_apk, R.drawable.holo30_ic_doc_compressed, R.drawable.holo30_ic_drawer_glyph,
    R.drawable.holo30_ic_grid_folder, R.drawable.holo30_ic_root_folder_am,
    R.drawable.holo30_ic_root_sdcard, R.drawable.holo30_ic_root_usb,
    R.drawable.holo30_ic_open_am, R.drawable.holo30_ic_menu_delete,
    R.drawable.holo30_ic_menu_view_grid, R.drawable.holo30_ic_menu_view_list,
    R.drawable.holo30_ic_menu_sortby_am, R.drawable.holo30_ic_menu_new_folder_am ->
      ColorFilter.tint(Color(0xffeeeeee))
    else -> null
  }
  val painter = painterResource(id)
  Box(modifier) {
    Image(painter, null, Modifier.matchParentSize().offset(y = 1.dp), colorFilter = ColorFilter.tint(Color.Black.copy(.55f)))
    Image(painter, null, Modifier.matchParentSize(), colorFilter = tone)
  }
}
