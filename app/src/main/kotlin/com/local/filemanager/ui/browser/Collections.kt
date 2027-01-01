package com.local.filemanager.ui.browser

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.ToolButton

internal class Temporary(val name: String) {
  var files by mutableStateOf(emptyMap<String, String>())
}

private class CollectionSession : ViewModel() {
  val groups = mutableStateListOf<Temporary>()
}

@Composable
internal fun FileActivity(entries: List<FileEntry>, dismiss: () -> Unit) {
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  val tabs = LocalTabs.current
  val id = tabs?.active?.takeIf { tabs.isPrivate(it) } ?: 0L
  if (LocalActivity.current is ViewModelStoreOwner) {
    Option(R.string.collections_add, Icons.Rounded.LibraryAdd) {
      dismiss()
      show { close -> Baskets(entries.map { it.path }, reveal, close, id) }
    }
  }
  val entry = entries.singleOrNull() ?: return
  Option(R.string.storage_timeline, Icons.Rounded.History) {
    dismiss()
    show { close -> Timeline(entry, reveal, close) }
  }
}

@Composable
internal fun Baskets(add: List<String>, reveal: ((String) -> Unit)?, close: () -> Unit, id: Long = 0L) {
  val owner = LocalActivity.current as? ViewModelStoreOwner ?: return
  val session = viewModel<CollectionSession>(viewModelStoreOwner = owner, key = "collections:$id") { CollectionSession() }
  var name by remember(session) { mutableStateOf("") }
  var chosen by remember(session) { mutableStateOf<Temporary?>(null) }
  chosen?.let {
    Shelf(add, reveal, close, temporary = it)
    return
  }
  val title = if (add.isEmpty()) R.string.collections_title else R.string.collections_add
  BrowserSheet(stringResource(title), close) {
    Detail(stringResource(R.string.collections_hint))
    val label = name.trim()
    val available = label.isNotEmpty() && session.groups.none { it.name.equals(label, ignoreCase = true) }
    EntryField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
      label = { Text(stringResource(R.string.batch_name)) })
    Run(R.string.create, available) {
      val group = Temporary(label)
      session.groups.add(0, group)
      chosen = group
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 370.dp)) {
      items(session.groups, key = { it.name }) { group ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) {
            SheetAction({
              Column {
                Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val count = group.files.size
                Text(pluralStringResource(R.plurals.items_count, count, count), style = MaterialTheme.typography.bodySmall)
              }
            }, { Icon(Icons.Rounded.CollectionsBookmark, null) }) { chosen = group }
          }
          ToolButton({ session.groups.remove(group) }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.collections_remove, group.name))
          }
        }
      }
    }
    if (!com.local.filemanager.ui.theme.LocalGlass.current) Option(R.string.properties_close, Icons.Rounded.Close, close)
  }
}
