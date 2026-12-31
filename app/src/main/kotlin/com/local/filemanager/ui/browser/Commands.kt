package com.local.filemanager.ui.browser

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

internal class Commands(private val text: (Int) -> String) {
  class Item(val name: String, val detail: String, val icon: ImageVector, val run: () -> Unit)
  val rows = mutableListOf<Item>()

  fun add(label: Int, run: () -> Unit) {
    val key = Command.entries.firstOrNull { it.title == label }?.label.orEmpty()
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
  val commands = Commands(resources::getString).apply {
    actions()
    if (tabs != null) {
      for (tab in tabs.entries) {
        if (tabs.isPrivate(tab.tab)) continue
        val path = tab.path ?: tabs.root
        val name = tab.path?.let { File(it).name } ?: resources.getString(R.string.internal_storage)
        place(name, path, Icons.Rounded.Tab) { tabs.switch(tab) }
      }
    }
    bookmarks.filter { hidden || "/." !in it }.forEach { path ->
      place(File(path).name, path, Icons.Rounded.Bookmark) { open(path) }
    }
    folders.forEach { folder ->
      place(folder.title, resources.getString(R.string.smart_folders), Icons.Rounded.FolderSpecial) { smart(folder.id) }
    }
  }
  val terms = query.trim().split(' ').filter(String::isNotEmpty)
  val matches = commands.rows.filter { row ->
    terms.all { row.name.contains(it, true) || row.detail.contains(it, true) }
  }.sortedByDescending { it.name.startsWith(query.trim(), true) }
  fun invoke(row: Commands.Item?) {
    if (row == null) return
    dismiss()
    row.run()
  }
  BrowserSheet(stringResource(R.string.home_actions), dismiss) {
    LaunchedEffect(Unit) { focus.requestFocus() }
    EntryField(query, { query = it }, Modifier.fillMaxWidth().padding(8.dp).focusRequester(focus)
      .onPreviewKeyEvent {
        if (it.key != Key.Enter || it.type != KeyEventType.KeyDown) false
        else { invoke(matches.firstOrNull()); true }
      }, singleLine = true, label = { Text(stringResource(R.string.search)) },
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
      keyboardActions = KeyboardActions(onGo = { invoke(matches.firstOrNull()) }))
    if (matches.isEmpty()) Text(stringResource(R.string.no_search_results, query), Modifier.padding(12.dp))
    matches.take(48).forEach { row ->
      SheetAction({
        Column {
          Text(row.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          if (row.detail.isNotEmpty()) Text(row.detail, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.bodySmall)
        }
      }, { Icon(row.icon, null) }) { invoke(row) }
    }
  }
}
