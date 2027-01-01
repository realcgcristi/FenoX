package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.RectangleShape
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.data.Style
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import androidx.compose.ui.graphics.Color
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.icons.BookmarkGlyph
import com.local.filemanager.ui.icons.DocumentsIcon
import com.local.filemanager.ui.icons.DownloadIcon
import com.local.filemanager.ui.icons.StorageIcon
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.aeroItem
import com.local.filemanager.ui.theme.LocalFold
import java.io.File

@Composable
internal fun Locations(
  modifier: Modifier,
  current: String,
  bookmarks: List<String>,
  navigate: (String) -> Unit,
  content: @Composable () -> Unit,
) {
  BoxWithConstraints(modifier.fillMaxSize()) {
    val hinge = LocalFold.current?.takeIf { it.vertical }
    val rail = hinge?.let { (if (it.rtl) maxWidth - it.end else it.start) - 8.dp }
    val wide = rail != null || maxWidth >= 720.dp || (maxWidth >= 610.dp && maxHeight < 500.dp)
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(hinge?.gap ?: 0.dp)) {
      if (wide && LocalConsole.current != Style.Next) {
        val root = Environment.getExternalStorageDirectory()
        val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
        val documents = File(root, Environment.DIRECTORY_DOCUMENTS)
        val saved = bookmarks.filterNot { it == root.path || it == downloads.path || it == documents.path }
        val closest = (saved + listOf(root.path, downloads.path, documents.path))
          .filter { current == it || current.startsWith("$it/") }.maxByOrNull { it.length }
        val colors = MaterialTheme.colorScheme
        val aqua = LocalAqua.current
        val railColor = if (LocalConsole.current == Style.Newton) colors.surface else if (AquaNight) Color(0xff333c49) else Color(0xffdce4ee)
        Column(
          Modifier.width(rail ?: (this@BoxWithConstraints.maxWidth * 0.27f).coerceIn(184.dp, 320.dp)).fillMaxHeight()
            .then(if (aqua) Modifier.background(railColor) else Modifier.ground())
            .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(if (aqua) 0.dp else 12.dp),
          verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else 4.dp),
        ) {
          @Composable
          fun location(path: String, label: String, icon: @Composable (Modifier) -> Unit) {
            val selected = closest == path
            val metro = LocalMetro.current
            val aero = LocalAero.current
            val xmb = LocalXmb.current
            Surface(
              modifier = if (aqua) Modifier.finderSurface(false, false, selected)
                else if (aero) Modifier.aeroItem(selected) else Modifier.crystal(RoundedCornerShape(18.dp), selected),
              selected = selected,
              onClick = { if (path != current) navigate(path) },
              shape = if (aqua) RectangleShape else if (metro || aero) MaterialTheme.shapes.large else RoundedCornerShape(18.dp),
              color = when {
                !selected || LocalGlass.current || aero || xmb || aqua -> Color.Transparent
                metro -> colors.primaryContainer
                else -> colors.primary
              },
              contentColor = when {
                !selected || aero || xmb -> colors.onSurface
                aqua -> Color.White
                metro -> colors.onPrimaryContainer
                else -> colors.onPrimary
              },
            ) {
              Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (aqua) {
                  val art = when (path) {
                    root.path -> "drive"
                    downloads.path -> "downloads"
                    documents.path -> "documents"
                    else -> "folder"
                  }
                  AquaIcon(art, Modifier.size(26.dp))
                } else if (xmb) {
                  val art = when (path) {
                    root.path -> R.drawable.xmb_storage
                    downloads.path -> R.drawable.xmb_download
                    else -> R.drawable.xmb_item_tex_ps3game_folder
                  }
                  Symbol(art, Modifier.size(39.dp), selected)
                } else icon(Modifier.size(24.dp))
                Text(label, style = if (xmb && selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }
          }
          Text(stringResource(R.string.app_name), Modifier.padding(12.dp),
            style = if (aqua) MaterialTheme.typography.labelLarge else MaterialTheme.typography.headlineSmall)
          location(root.path, stringResource(R.string.internal_storage)) { StorageIcon(it) }
          location(downloads.path, stringResource(R.string.cat_downloads)) { DownloadIcon(it) }
          location(documents.path, stringResource(R.string.cat_documents)) { DocumentsIcon(it) }
          val settings = com.local.filemanager.data.SettingsStore.get(androidx.compose.ui.platform.LocalContext.current)
          for ((group, paths) in saved.groupBy { settings.group(it) }.toSortedMap()) {
            Text(group.ifEmpty { stringResource(R.string.bookmarks) }, Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            paths.forEach { path ->
              location(path, File(path).name) { icon ->
                com.local.filemanager.ui.icons.StyledFolder(path, icon) { BookmarkGlyph(icon, filled = true) }
              }
            }
          }
        }
      }
      content()
    }
  }
}
