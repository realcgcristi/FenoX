package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.RectangleShape
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.Be
import com.local.filemanager.ui.theme.BeTab
import com.local.filemanager.ui.theme.BeArrow
import com.local.filemanager.ui.theme.mobile65Rule
import com.local.filemanager.ui.theme.s60Rule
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.Trash
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.icons.Icon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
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
import com.local.filemanager.ui.theme.surface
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
        val settings = SettingsStore.get(androidx.compose.ui.platform.LocalContext.current)
        val omissions by settings.omissions.collectAsStateWithLifecycle()
        val saved = bookmarks.filterNot { settings.omitted(it) || it == root.path || it == downloads.path || it == documents.path }
        val closest = (saved + listOf(root.path, downloads.path, documents.path))
          .filter { current == it || current.startsWith("$it/") }.maxByOrNull { it.length }
        val colors = MaterialTheme.colorScheme
        val aqua = LocalAqua.current
        val console = LocalConsole.current
        val panel = console?.takeIf { it.custom }?.surface()
        val railColor = panel?.panel ?: when (console) {
          Style.Newton -> colors.surface
          Style.S60, Style.Mobile65 -> colors.surfaceContainer
          Style.Beos -> Be.grey
          else -> if (AquaNight) Color(0xff333c49) else Color(0xffdce4ee)
        }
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
              modifier = Modifier.landing(path).then(if (panel != null) Modifier else if (aqua) Modifier.finderSurface(false, false, selected)
                else if (aero) Modifier.aeroItem(selected) else Modifier.crystal(RoundedCornerShape(18.dp), selected)),
              selected = selected,
              onClick = { if (path != current) navigate(path) },
              shape = if (aqua) RectangleShape else if (metro || aero) MaterialTheme.shapes.large else RoundedCornerShape(18.dp),
              color = when {
                panel != null && selected -> panel.focus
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
          val title = stringResource(R.string.app_name)
          if (panel != null) {
            Text(if (console == Style.Vim) "~/" + title else title,
              Modifier.fillMaxWidth().background(panel.bar).padding(14.dp),
              color = if (console == Style.Silica || console == Style.Vim) panel.accent else panel.heading,
              style = MaterialTheme.typography.titleLarge)
          } else when (console) {
            Style.Beos -> Row(Modifier.fillMaxWidth().background(Be.sky)) { BeTab(null) { Text(title) } }
            Style.Mobile65 -> Text(title, Modifier.fillMaxWidth().mobile65Rule(true).padding(12.dp),
              style = MaterialTheme.typography.titleMedium, color = Color.White)
            Style.S60 -> Text(title, Modifier.fillMaxWidth().s60Rule(true).padding(12.dp),
              style = MaterialTheme.typography.titleMedium, color = Color.White)
            else -> Text(title, Modifier.padding(12.dp),
              style = if (aqua) MaterialTheme.typography.labelLarge else MaterialTheme.typography.headlineSmall)
          }
          location(root.path, stringResource(R.string.internal_storage)) { StorageIcon(it) }
          if (!settings.omitted(downloads.path)) location(downloads.path, stringResource(R.string.cat_downloads)) { DownloadIcon(it) }
          if (!settings.omitted(documents.path)) location(documents.path, stringResource(R.string.cat_documents)) { DocumentsIcon(it) }
          for ((group, paths) in saved.groupBy { settings.group(it) }.toSortedMap()) {
            Text(group.ifEmpty { stringResource(R.string.bookmarks) }, Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            paths.forEach { path ->
              location(path, File(path).name) { icon ->
                com.local.filemanager.ui.icons.StyledFolder(path, icon) { BookmarkGlyph(icon, filled = true) }
              }
            }
          }
          val expanded = remember { mutableStateMapOf<String, Boolean>() }
          val revision by TransferService.revision.collectAsStateWithLifecycle()
          val hidden by settings.hidden.collectAsStateWithLifecycle()
          @Composable fun branch(folder: File, depth: Int) {
            val path = folder.path
            val show = expanded[path] == true
            val title = if (depth == 0) stringResource(R.string.luna_folders) else folder.name
            val label = stringResource(if (show) R.string.preview_collapse else R.string.preview_expand)
            Row(Modifier.fillMaxWidth().padding(start = (depth.coerceAtMost(5) * 9).dp).landing(path)
              .then(if (path == current) Modifier.background(colors.primary.copy(.12f)) else Modifier),
              verticalAlignment = Alignment.CenterVertically) {
              androidx.compose.foundation.layout.Box(Modifier.size(48.dp).semantics { contentDescription = "$label · $title" }
                .clickable { expanded[path] = !show }, contentAlignment = Alignment.Center) {
                if (console == Style.Beos) BeArrow(if (show) 0f else if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) 90f else -90f)
                else Icon(if (show) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
              }
              if (depth > 0 && (console == Style.Beos || console == Style.S60 || console == Style.Mobile65)) {
                AquaIcon("folder", Modifier.padding(end = 6.dp).size(20.dp))
              }
              Text(title, Modifier.weight(1f).clickable { if (depth == 0) expanded[path] = !show else navigate(path) }
                .padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2,
                overflow = TextOverflow.MiddleEllipsis)
            }
            if (!show || depth >= 32) return
            val children by produceState<List<File>?>(null, path, revision, current, omissions, hidden) {
              value = withContext(Dispatchers.IO) {
                folder.listFiles().orEmpty().filter {
                  ensureActive()
                  (hidden || !it.name.startsWith('.')) && !settings.omitted(it.path) &&
                    !Trash.reserved(it.path) && !FileOperations.staging(it.path) && it.isDirectory &&
                    runCatching { it.canonicalFile == it }.getOrDefault(false)
                }.sortedBy { it.name.lowercase() }
              }
            }
            val items = children ?: return
            if (items.isEmpty()) Text(stringResource(R.string.no_subfolders), Modifier.padding(start = 16.dp),
              style = MaterialTheme.typography.bodySmall)
            var count by remember(path) { androidx.compose.runtime.mutableIntStateOf(40) }
            for (file in items.take(count)) androidx.compose.runtime.key(file.path) { branch(file, depth + 1) }
            if (items.size > count) Text(stringResource(R.string.more_options),
              Modifier.fillMaxWidth().clickable { count += 40 }.padding(12.dp))
          }
          branch(root, 0)
        }
      }
      content()
    }
  }
}
