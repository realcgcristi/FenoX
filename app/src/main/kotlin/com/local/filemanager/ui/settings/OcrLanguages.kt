package com.local.filemanager.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.AquaRadio as RadioButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.PreferenceLine as SegmentedListItem
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.OcrPack
import com.local.filemanager.data.OcrPacks
import com.local.filemanager.data.PackStatus
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.ChevronRightGlyph
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.text.Collator
import java.util.Locale

internal fun OcrPack.native(display: Locale = locale): String {
  val label = locale.getDisplayName(display)
  if (label.isBlank() || label == locale.language) return name
  return label.replaceFirstChar { it.titlecase(display) }
}

@Composable
internal fun currentOcr(): OcrPack? {
  val catalog by OcrPacks.get(LocalContext.current).catalog.collectAsStateWithLifecycle()
  return catalog.current(LocalConfiguration.current.locales[0])
}

@Composable
internal fun OcrButton(pack: OcrPack?, modifier: Modifier = Modifier) {
  var open by rememberSaveable { mutableStateOf(false) }
  val label = stringResource(R.string.ocr_packs)
  TextButton(
    onClick = { open = true },
    modifier = modifier.crystal().semantics { contentDescription = label },
  ) {
    Icon(Icons.Rounded.Language, null, Modifier.size(20.dp))
    Text(
      pack?.native() ?: stringResource(R.string.loading),
      Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
      maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    ChevronRightGlyph(Modifier.size(18.dp))
  }
  if (open) OcrLanguages { open = false }
}

private class Label(val pack: OcrPack, display: Locale) {
  val title = pack.native()
  val translated = pack.native(display)
  val detail = listOfNotNull(translated.takeUnless { it == title }, formatSize(pack.bytes)).joinToString(" · ")
  val terms = "$title $translated ${pack.name} ${pack.code} ${pack.locale.toLanguageTag()}".folded()
}

@Composable
internal fun OcrLanguages(close: () -> Unit) {
  val store = OcrPacks.get(LocalContext.current)
  val catalog by store.catalog.collectAsStateWithLifecycle()
  val tasks by store.status.collectAsStateWithLifecycle()
  val display = LocalConfiguration.current.locales[0]
  val active = catalog.current(display)
  val labels = remember(catalog.packs, display) {
    val order = Collator.getInstance(display)
    catalog.packs.map { Label(it, display) }.sortedWith { a, b -> order.compare(a.translated, b.translated) }
  }
  var query by rememberSaveable { mutableStateOf("") }
  val groups = remember(labels, query, catalog.installed) {
    val words = query.trim().folded().split(' ')
    val matches = labels.filter { label -> words.all { it in label.terms } }
    listOf(
      R.string.ocr_builtin to matches.filter { it.pack.bundled },
      R.string.ocr_installed to matches.filter { !it.pack.bundled && it.pack.code in catalog.installed },
      R.string.ocr_available to matches.filterNot { it.pack.code in catalog.installed },
    ).filter { it.second.isNotEmpty() }
  }
  var removing by remember { mutableStateOf<OcrPack?>(null) }
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    LaunchedEffect(query, active) { state.scrollToItem(0) }
    BackHandler(query.isNotEmpty()) { query = ""; focus.clearFocus() }
    SettingsPage(R.string.ocr_packs, close, Modifier, scrollable = false) {
      LanguageSearch(query) { query = it }
      val glass = LocalGlass.current
      val scheme = MaterialTheme.colorScheme
      val colors = settingsColors()
      val radio = settingRadio()
      LazyColumn(
        state = state, modifier = Modifier.fillMaxWidth().imePadding(),
        verticalArrangement = Arrangement.spacedBy(if (glass) 5.dp else ListItemDefaults.SegmentedGap),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        if (query.isBlank()) item {
          Text(stringResource(R.string.ocr_hint), Modifier.padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        if (labels.isEmpty()) item { LoadingBar(Modifier.fillMaxWidth()) }
        else if (groups.isEmpty()) item {
          Text(stringResource(R.string.no_search_results, query), Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        for ((heading, rows) in groups) {
          item(key = heading) {
            Text(stringResource(heading),
              Modifier.padding(top = 16.dp, start = 8.dp, bottom = 8.dp).semantics { heading() },
              style = MaterialTheme.typography.titleMedium)
          }
          itemsIndexed(rows, key = { _, row -> row.pack.code }) { index, row ->
            val pack = row.pack
            val installed = pack.code in catalog.installed
            val chosen = active == pack
            val ink = if (chosen && glass) scheme.onPrimary else Color.Unspecified
            val task = tasks[pack.code]
            val action = when (task) {
              is PackStatus.Download -> R.string.delete_cancel
              PackStatus.DownloadFailed -> R.string.updates_retry
              else -> R.string.remote_download
            }
            SegmentedListItem(
              modifier = Modifier.crystal(rowShape, selected = chosen).semantics {
                if (installed) {
                  role = Role.RadioButton
                  selected = chosen
                }
              },
              selected = chosen, enabled = task != PackStatus.Removing,
              shapes = settingShapes(index, rows.size),
              colors = colors,
              onClick = {
                focus.clearFocus()
                when {
                  installed -> { store.select(pack.code); close() }
                  task is PackStatus.Download -> store.cancel(pack.code)
                  else -> store.download(pack)
                }
              },
              leadingContent = if (installed) ({ RadioButton(chosen, null, colors = radio) }) else null,
              supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text(row.detail, color = ink)
                  when (task) {
                    is PackStatus.Download -> LinearProgressIndicator(
                      progress = { task.percent / 100f }, modifier = Modifier.fillMaxWidth(),
                    )
                    PackStatus.Removing -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    PackStatus.DownloadFailed, PackStatus.RemoveFailed -> Text(
                      stringResource(if (installed) R.string.ocr_remove_error else R.string.ocr_download_error),
                      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                      color = if (chosen && glass) ink else scheme.error,
                    )
                    null -> Unit
                  }
                }
              },
              trailingContent = {
                when {
                  !installed -> {
                    val icon = when (task) {
                      is PackStatus.Download -> Icons.Rounded.Close
                      PackStatus.DownloadFailed -> Icons.Rounded.Refresh
                      else -> Icons.Rounded.Download
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      if (task is PackStatus.Download) Text("${task.percent}%", style = MaterialTheme.typography.labelMedium)
                      Icon(icon, stringResource(action), Modifier.padding(8.dp))
                    }
                  }
                  !pack.bundled -> IconButton(onClick = { removing = pack }, enabled = task != PackStatus.Removing) {
                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.ocr_remove) + " · " + row.title,
                      tint = if (chosen && glass) ink else LocalContentColor.current)
                  }
                }
              },
            ) { Text(row.title, color = ink) }
          }
        }
      }
    }
    removing?.let { pack ->
      AlertDialog(
        modifier = Modifier.popup(AlertDialogDefaults.shape),
        containerColor = AlertDialogDefaults.containerColor.panel(),
        onDismissRequest = { removing = null },
        title = { Text(pack.native() + " · " + formatSize(pack.bytes)) },
        text = { Text(stringResource(R.string.ocr_remove_hint)) },
        confirmButton = {
          TextButton({ removing = null; store.remove(pack) }, modifier = Modifier.crystal()) {
            Text(stringResource(R.string.ocr_remove), color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton({ removing = null }, modifier = Modifier.crystal()) { Text(stringResource(R.string.delete_cancel)) }
        },
      )
    }
  }
}
