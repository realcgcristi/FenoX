package com.local.filemanager.ui.browser

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.analysis.LocalSmart
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.EntryField
import java.io.File

internal val LocalPicture = staticCompositionLocalOf<(String) -> Unit> { {} }
internal fun window(context: android.content.Context, path: String, secret: Boolean) {
  val intent = android.content.Intent(context, com.local.filemanager.FolderWindow::class.java)
    .putExtra("folder", path)
    .putExtra("private", secret)
    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
      android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
  context.startActivity(intent)
}

@Composable
internal fun OpenAs(path: String, edit: (String) -> Unit, archive: (String) -> Unit, dismiss: () -> Unit) {
  val show = LocalPanel.current
  val image = LocalPicture.current
  val hex = LocalHex.current
  Option(R.string.file_as, Icons.Rounded.OpenWith) {
    dismiss()
    show { close ->
      BrowserSheet(stringResource(R.string.file_as), close) {
        fun run(action: (String) -> Unit) {
          close()
          action(path)
        }
        Option(R.string.edit_text_file, Icons.Rounded.Edit) { run(edit) }
        Option(R.string.image_as, Icons.Rounded.Image) { run(image) }
        Option(R.string.hex_viewer, Icons.Rounded.Memory) { run(hex) }
        Option(R.string.archive_browse, Icons.Rounded.FolderOpen) { run(archive) }
      }
    }
  }
}

internal class Commands(private val text: (Int) -> String, private val bindings: Bindings) {
  class Item(val name: String, val detail: String, val icon: ImageVector, val run: () -> Unit)
  val rows = mutableListOf<Item>()

  fun add(label: Int, run: () -> Unit) {
    val key = Command.entries.firstOrNull { it.title == label }?.let(bindings::label).orEmpty()
    rows.add(Item(text(label), key, Icons.AutoMirrored.Rounded.ArrowForward, run))
  }

  fun place(name: String, detail: String, icon: ImageVector, run: () -> Unit) {
    rows.add(Item(name, detail, icon, run))
  }
}

@Composable
internal fun Commands(
  tabs: Tabs?, settings: SettingsStore, open: (String) -> Unit,
  dismiss: () -> Unit, actions: Commands.() -> Unit,
) {
  val resources = LocalResources.current
  val bookmarks by settings.bookmarks.collectAsStateWithLifecycle()
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val folders by settings.folders.collectAsStateWithLifecycle()
  val smart = LocalSmart.current
  val focus = remember { FocusRequester() }
  var query by remember { mutableStateOf("") }
  val context = androidx.compose.ui.platform.LocalContext.current
  val reveal = LocalReveal.current
  val lookup = com.local.filemanager.ui.analysis.LocalSearch.current
  val shared = LocalCommands.current
  val bindings = remember(context) { Bindings(context) }
  val needle = query.trim()
  var focusItem by remember(query) { mutableStateOf<Pair<String, String>?>(null) }
  val omissions by settings.omissions.collectAsStateWithLifecycle()
  var results by remember(needle) { mutableStateOf(emptyList<com.local.filemanager.data.FileEntry>()) }
  val paused by settings.paused.collectAsStateWithLifecycle()
  val privateTab = tabs != null && tabs.isPrivate(tabs.active)
  LaunchedEffect(needle, hidden, paused, privateTab, omissions) {
    results = emptyList()
    if (needle.length >= 2 && !privateTab && !paused) {
      kotlinx.coroutines.delay(135)
      results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val index = com.local.filemanager.data.FindIndex
        (index.locations(context, needle) + index.early(context, android.os.Environment.getExternalStorageDirectory(), needle))
          .distinctBy { it.path }.filter { hidden || "/." !in it.path }.take(12)
      }
    }
  }
  val panel = LocalPanel.current
  val appearance = com.local.filemanager.ui.settings.stylesMenu(settings)
  val commands = Commands(resources::getString, bindings).apply {
    actions()
    shared()
    if (needle.isNotEmpty()) {
      val gear = Icons.Rounded.Settings
      val section = resources.getString(R.string.settings)
      val style = settings.style.collectAsStateWithLifecycle().value
      val icon = if (settings.original.collectAsStateWithLifecycle().value) resources.getString(R.string.images_original) else (settings.icon.collectAsStateWithLifecycle().value ?: style).title
      place(resources.getString(R.string.launcher_icon), icon, gear, appearance)
      place(resources.getString(R.string.interface_style), style.title, gear, appearance)
      place(resources.getString(R.string.toolbar), section, gear) { panel { close -> CustomizeToolbar(settings, close) } }
      place(resources.getString(R.string.ocr_packs), section, gear) {
        panel { close -> com.local.filemanager.ui.settings.OcrLanguages(close) }
      }
      for (title in listOf(R.string.show_hidden, R.string.compact_mode, R.string.row_height,
          R.string.settings_transitions, R.string.play_silence)) {
        place(resources.getString(title), section, gear) { panel { close -> QuickSetting(settings, title, close) } }
      }
    }
    for (file in results) {
      if (settings.omitted(file.path)) continue
      place(file.name, File(file.path).parent.orEmpty(), if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description) {
        if (file.isDirectory) open(file.path) else reveal?.invoke(file.path)
      }
    }
    if (tabs != null) {
      for (tab in tabs.entries) {
        if (!tabs.suggested(tab)) continue
        val path = tab.path ?: tabs.root
        val name = tab.path?.let { File(it).name } ?: resources.getString(R.string.internal_storage)
        place(name, path, Icons.Rounded.Tab) { tabs.switch(tab) }
      }
    }
    bookmarks.filter { !settings.omitted(it) && (hidden || "/." !in it) }.forEach { path ->
      place(File(path).name, path, Icons.Rounded.Bookmark) { open(path) }
    }
    folders.forEach { folder ->
      place(folder.title, resources.getString(R.string.smart_folders), Icons.Rounded.FolderSpecial) { smart(folder.id) }
    }
  }
  val terms = query.trim().split(' ').filter(String::isNotEmpty)
  val matches = commands.rows.filter { row ->
    terms.all { row.name.contains(it, true) || row.detail.contains(it, true) ||
      row.name == resources.getString(R.string.launcher_icon) && "app icon".contains(it, true) ||
      row.name == resources.getString(R.string.extract) && ("unzip".contains(it, true) || "extract".contains(it, true)) }
  }.distinctBy { it.name to it.detail }.sortedByDescending { it.name.startsWith(needle, true) }.take(46).toMutableList()
  if (needle.isNotBlank() && lookup != null) {
    matches.add(Commands.Item(stringResource(R.string.all_results, needle), "", Icons.Rounded.Search) { lookup(needle) })
  }
  val cursor = matches.indexOfFirst { (it.name to it.detail) == focusItem }.coerceAtLeast(0)
  fun point(index: Int) {
    val row = matches[index.mod(matches.size)]
    focusItem = row.name to row.detail
  }
  fun invoke(row: Commands.Item?) {
    if (row == null) return
    dismiss()
    row.run()
  }
  BrowserSheet(stringResource(R.string.home_actions), dismiss) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    EntryField(query, { query = it }, Modifier.fillMaxWidth().padding(8.dp).focusRequester(focus)
      .onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown || matches.isEmpty()) false else when (it.key) {
          Key.DirectionDown -> { point(cursor + 1); true }
          Key.DirectionUp -> { point(cursor - 1); true }
          Key.Enter -> { invoke(matches.getOrNull(cursor)); true }
          else -> false
        }
      }, singleLine = true, label = { Text(stringResource(R.string.search)) },
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
      keyboardActions = KeyboardActions(onGo = { invoke(matches.getOrNull(cursor)) }))
    if (matches.isEmpty()) Text(stringResource(R.string.no_search_results, query), Modifier.padding(12.dp))
    matches.forEachIndexed { at, row ->
      val active = cursor == at
      val colors = MaterialTheme.colorScheme
      Box(Modifier.fillMaxWidth().semantics { selected = active }
        .then(if (active) Modifier.background(colors.primaryContainer) else Modifier)) {
      SheetAction({
        val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(active, row.name, row.detail) { if (active && focusItem != null) requester.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(requester)) {
          Text(row.name, color = if (at == cursor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          if (row.detail.isNotEmpty()) Text(row.detail, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.bodySmall)
        }
      }, { Icon(if (active) Icons.Rounded.PlayArrow else row.icon, null) }) { invoke(row) }
      }
    }
  }
}

@Composable
private fun QuickSetting(settings: SettingsStore, title: Int, close: () -> Unit) {
  BrowserSheet(stringResource(R.string.settings), close) {
    when (title) {
      R.string.play_silence -> {
        val mixer = com.local.filemanager.playback.Mixer
        val current by mixer.source.collectAsStateWithLifecycle()
        val speech by mixer.speech.collectAsStateWithLifecycle()
        val uri = current
        if (uri == null) {
          Detail(stringResource(title))
          Text(stringResource(R.string.player_nothing_playing))
        } else Choice(title, speech == uri) { mixer.speech.value = if (it) uri else null }
      }
      R.string.row_height -> com.local.filemanager.ui.settings.FileDisplay(settings)
      R.string.settings_transitions -> {
        val active by settings.transitionMode.collectAsStateWithLifecycle()
        Text(stringResource(title))
        for (mode in com.local.filemanager.data.TransitionMode.entries) {
          val fade = mode == com.local.filemanager.data.TransitionMode.Fade
          com.local.filemanager.ui.theme.ScopeButton(active == mode, { settings.setTransitionMode(mode) }, {
            Text(stringResource(if (fade) R.string.settings_transition_fade else R.string.settings_transition_instant))
          })
        }
      }
      R.string.compact_mode -> Choice(title, settings.compact.collectAsStateWithLifecycle().value, settings::compact)
      R.string.show_hidden -> Choice(title, settings.hidden.collectAsStateWithLifecycle().value) { settings.toggleHidden() }
    }
    SheetDone(close)
  }
}
