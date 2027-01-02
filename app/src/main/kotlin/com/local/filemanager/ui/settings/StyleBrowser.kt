package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.theme.*
import com.local.filemanager.ui.viewer.Album
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

internal val LocalSample = staticCompositionLocalOf<(Int) -> Unit> { {} }

@Composable
internal fun stylesMenu(prefs: SettingsStore): () -> Unit {
  val sample = LocalSample.current
  val panel = LocalPanel.current
  return { panel { close -> StylesBrowser(prefs, sample, close) } }
}

@Composable
internal fun BrowseStyles(prefs: SettingsStore) {
  val open = stylesMenu(prefs)
  BorderButton(open, Modifier.fillMaxWidth()) {
    Icon(Icons.Rounded.Search, null)
    Text(stringResource(R.string.interface_style) + "  ·  " + styles.size, Modifier.padding(start = 8.dp))
  }
  Original(prefs)
}

@Composable
internal fun Original(prefs: SettingsStore) {
  val original by prefs.original.collectAsStateWithLifecycle()
  Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(original, role = Role.Switch, onValueChange = prefs::original),
    verticalAlignment = Alignment.CenterVertically) {
    LauncherSample(null, Modifier.size(43.dp))
    Column(Modifier.weight(1f).padding(8.dp)) {
      Text(stringResource(R.string.launcher_icon), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(stringResource(R.string.images_original), style = MaterialTheme.typography.titleSmall)
    }
    if (LocalMetro.current) MetroToggle(original) else PreferenceSwitch(original, null)
  }
}

@Composable
private fun StylesBrowser(prefs: SettingsStore, sample: (Int) -> Unit, close: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val stars by prefs.stars.collectAsStateWithLifecycle()
  val pinned by prefs.icon.collectAsStateWithLifecycle()
  val original by prefs.original.collectAsStateWithLifecycle()
  val active by prefs.style.collectAsStateWithLifecycle()
  var query by remember { mutableStateOf("") }
  var starred by remember { mutableStateOf(false) }
  val trial = LocalTrial.current
  var comparison by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Style?>(null) }
  comparison?.let { other ->
    CompareStyles(prefs, active, other, { comparison = null }) { style, scale ->
      trial(null)
      comparison = null
      prefs.style(style)
      if (scale != null) prefs.typeScale(scale)
      close()
    }
  }
  val choices = remember(query, stars, starred) {
    val term = query.trim()
    styles.filter { (style, _) ->
      (!starred || style.name in stars) && (style.title.contains(term, true) || style.name.contains(term, true) || style.aliases.contains(term, true))
    }.sortedByDescending { (style, _) -> style.name in stars }
  }
  val list = rememberLazyListState()
  LaunchedEffect(query, starred) { list.scrollToItem(0) }
  BrowserSheet(stringResource(R.string.interface_style), close) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      EntryField(query, { query = it }, Modifier.weight(1f), singleLine = true,
        label = { Text(stringResource(R.string.search)) },
        trailingIcon = if (query.isBlank()) null else ({
          IconButton({ query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_search)) }
        }))
      IconButton({ starred = !starred }, Modifier.semantics { selected = starred }) {
        Icon(if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, stringResource(R.string.home_pinned))
      }
    }
    if (query.isBlank()) Original(prefs)
    if (!original && query.isBlank()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      val icon = pinned ?: active
      LauncherSample(icon, Modifier.size(43.dp))
      Column(Modifier.weight(1f).padding(8.dp)) {
        Text(stringResource(if (pinned == null) R.string.widget_follow else R.string.home_pinned),
          style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Text(icon.title, style = MaterialTheme.typography.titleSmall)
      }
      IconButton({ prefs.icon(if (pinned == null) active else null) }) {
        Icon(if (pinned == null) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
          stringResource(if (pinned == null) R.string.home_pin else R.string.home_unpin, stringResource(R.string.launcher_icon)))
      }
    }
    if (choices.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.padding(12.dp))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), state = list) {
      items(choices, key = { it.first.name }) { (style, art) ->
        val favorite = style.name in stars
        val locked = style == pinned
        val shape = RoundedCornerShape(LocalConsole.current?.radius() ?: 9.dp)
        val current = style == active
        fun preview(page: Int) {
          close()
          trial(prefs.trial(style))
          sample(page)
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.width(80.dp).aspectRatio(.45f).clip(shape).border(if (current) 2.dp else 1.dp,
            if (current) colors.primary else colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.style_preview)) { preview(R.string.home) }
            .padding(4.dp)) {
            Image(painterResource(art), style.title, Modifier.fillMaxSize().clip(shape))
          }
          Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (!original) LauncherSample(style, Modifier.size(30.dp))
              Text(style.title, Modifier.weight(1f).padding(start = 6.dp).semantics { selected = current },
                style = MaterialTheme.typography.titleSmall)
              IconButton({ prefs.star(style) }) {
                Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                  stringResource(if (favorite) R.string.home_unpin else R.string.home_pin, style.title))
              }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
              BorderButton({ trial(null); prefs.style(style); close() }, enabled = !current) {
                if (current) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                Text(stringResource(R.string.select_item))
              }
              IconButton({ comparison = style }) {
                Icon(Icons.Rounded.Compare, stringResource(R.string.styles_compare) + " · " + style.title)
              }
              val label = stringResource(R.string.launcher_icon) + " · " + style.title
              if (!original) IconButton({ prefs.icon(if (locked) null else style) }) {
                Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                  stringResource(if (locked) R.string.home_unpin else R.string.home_pin, label))
              }
            }
            Text(stringResource(R.string.style_preview), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
              AquaToolOrButton(R.string.home, { preview(R.string.home) }) { Icon(Icons.Rounded.Home, null) }
              AquaToolOrButton(R.string.cat_downloads, { preview(R.string.cat_downloads) }) { Icon(Icons.Rounded.Download, null) }
              AquaToolOrButton(R.string.cat_images, { preview(R.string.cat_images) }) { Icon(Icons.Rounded.PhotoLibrary, null) }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AquaToolOrButton(label: Int, click: () -> Unit, content: @Composable () -> Unit) {
  if (LocalAqua.current) AquaTool(label, click, content = content)
  else {
    val description = stringResource(label)
    IconButton(click, Modifier.semantics { contentDescription = description }, content = content)
  }
}

@Composable
internal fun SampleAlbum(close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val samples by produceState<List<FileEntry>?>(null) {
    var owned: File? = null
    try {
      value = withContext(Dispatchers.IO) {
        val folder = File(app.cacheDir, "styles-${UUID.randomUUID()}")
        if (!folder.mkdir()) throw IOException()
        owned = folder
        listOf("Azalea" to R.drawable.palm28_azalea, "Clouds" to R.drawable.luna29_clouds,
          "Dandelion" to R.drawable.touch30_dandelion).map { (title, id) ->
          val file = File(folder, "$title.jpg")
          app.resources.openRawResource(id).use { input -> file.outputStream().use { input.copyTo(it) } }
          FileEntry(file.name, file.path, false, file.length(), file.lastModified())
        }
      }
      awaitCancellation()
    } catch (_: IOException) {
      value = emptyList()
    } finally {
      withContext(NonCancellable + Dispatchers.IO) { owned?.deleteRecursively() }
    }
  }
  val files = samples
  if (files.isNullOrEmpty()) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      if (files == null) Spinner()
      else BorderButton(close) { Text(stringResource(R.string.viewer_failed)) }
    }
  } else Album(files, 0, {}, close) { _, _ -> }
}
