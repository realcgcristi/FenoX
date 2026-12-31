package com.local.filemanager.ui.browser

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.Browser
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.ui.icons.AquaIcon
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.theme.bezel
import com.local.filemanager.ui.theme.aeroItem
import com.local.filemanager.ui.theme.panel
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal val LocalTabs = staticCompositionLocalOf<Tabs?> { null }

internal fun Browser.remap(move: SettingsStore.Relocation) =
  copy(path = path?.let { move(it, tab) }, reveal = reveal?.let { move(it, tab) })

internal class Tabs(private val settings: SettingsStore, private val change: (List<Browser>) -> Unit) {
  val root = Environment.getExternalStorageDirectory().path
  val entries = mutableStateListOf<Browser>()
  private val stacks = mutableMapOf<Long, List<Browser>>()
  private val positions = LinkedHashMap<Browser, Pair<Int, Int>>()
  private var sequence = 0L
  var active by mutableLongStateOf(0L)
    private set
  var visible by mutableStateOf(false)

  init {
    runCatching {
      val saved = JSONArray(settings.tabs)
      for (index in 0 until saved.length()) {
        val fields = saved.getJSONObject(index)
        val id = fields.getLong("id")
        val path = fields.getString("path")
        if (id > 0 && (path == root || path.startsWith("$root/")) && !path.contains("/.")) {
          entries.add(Browser(path.takeUnless { it == root }, id))
          sequence = maxOf(sequence, id)
        }
      }
    }
    active = entries.firstOrNull()?.tab ?: 0L
  }

  private fun save() {
    val array = JSONArray()
    entries.forEach {
      val path = it.path ?: root
      if (!path.contains("/.")) array.put(JSONObject().put("id", it.tab).put("path", path))
    }
    settings.tabs = array.toString()
  }

  fun target(path: String): Browser {
    entries.firstOrNull { (it.path ?: root) == path }?.let { return it }
    val id = if (entries.size == 1) entries.first().tab else ++sequence
    return Browser(path.takeUnless { it == root }, id)
  }

  fun visit(stack: List<Browser>) {
    val tab = stack.lastOrNull() ?: return
    active = tab.tab
    sequence = maxOf(sequence, active)
    stacks[active] = stack
    val index = entries.indexOfFirst { it.tab == active }
    if (index < 0) entries.add(tab)
    else if (entries[index] != tab) entries[index] = tab
    else return
    save()
  }

  fun hide() {
    val hidden = entries.filter { it.path?.contains("/.") == true }
    hidden.forEach { remove(it.tab) }
    stacks.replaceAll { _, stack -> stack.filterNot { it.path?.contains("/.") == true } }
    if (hidden.isNotEmpty()) save()
  }

  fun remap(move: SettingsStore.Relocation) {
    for (i in entries.indices) entries[i] = entries[i].remap(move)
    stacks.replaceAll { _, stack -> stack.map { it.remap(move) } }
    val anchors = positions.mapKeys { it.key.remap(move) }
    positions.clear()
    positions.putAll(anchors)
    if (!settings.hidden.value) hide()
  }

  fun new(path: String = root) {
    visible = false
    val tab = Browser(path.takeUnless { it == root }, ++sequence)
    visit(listOf(tab))
    change(listOf(tab))
  }

  fun switch(tab: Browser) {
    visible = false
    if (tab.tab == active) return
    active = tab.tab
    change(stacks[active]?.takeIf { it.lastOrNull() == tab } ?: listOf(tab))
  }

  fun step(delta: Int) {
    if (entries.size < 2) return
    switch(entries[(entries.indexOfFirst { it.tab == active } + delta).mod(entries.size)])
  }

  private fun remove(id: Long) {
    entries.removeAll { it.tab == id }
    stacks.remove(id)
    positions.keys.removeAll { it.tab == id }
  }

  fun close(id: Long = active) {
    val index = entries.indexOfFirst { it.tab == id }
    if (index < 0) return
    remove(id)
    save()
    if (active == id) {
      if (entries.isEmpty()) {
        visible = false
        active = 0L
        change(emptyList())
      } else switch(entries[minOf(index, entries.lastIndex)])
    }
  }

  fun position(tab: Browser) = positions[tab]

  fun remember(tab: Browser, state: LazyGridState) {
    positions[tab] = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
    if (positions.size > 96) positions.remove(positions.keys.first())
  }
}

@Composable
private fun Browser.title() = path?.let { File(it).name } ?: stringResource(R.string.internal_storage)

@Composable
internal fun TabStrip(tabs: Tabs) {
  val list = rememberLazyListState()
  val animate = LocalMotion.current
  LaunchedEffect(tabs.active, tabs.entries.size) {
    val index = tabs.entries.indexOfFirst { it.tab == tabs.active }
    if (index >= 0) {
      if (animate) list.animateScrollToItem(index) else list.scrollToItem(index)
    }
  }
  val aqua = LocalAqua.current
  Row(
    if (aqua) Modifier.fillMaxWidth().alloy().padding(horizontal = 6.dp)
    else Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.panel())
      .padding(horizontal = 12.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    LazyRow(Modifier.weight(1f), state = list, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      items(tabs.entries, key = { it.tab }) { tab ->
        val active = tab.tab == tabs.active
        val colors = MaterialTheme.colorScheme
        val aero = LocalAero.current
        val shape = RoundedCornerShape(if (aero || aqua) 3.dp else 18.dp)
        Surface(
          selected = active, onClick = { tabs.switch(tab) }, shape = shape,
          modifier = if (aqua) Modifier.padding(vertical = 3.dp).bezel(pressed = active)
            else if (aero) Modifier.aeroItem(active) else Modifier.crystal(shape, active),
          color = if (aero || aqua) androidx.compose.ui.graphics.Color.Transparent
            else (if (active) colors.primary else colors.surfaceContainerHigh).panel(),
          contentColor = if (active && aqua) androidx.compose.ui.graphics.Color.White else if (active && !aero) colors.onPrimary else colors.onSurface,
        ) {
          Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val name = tab.title()
            if (aqua) AquaIcon("folder", Modifier.padding(end = 6.dp).size(20.dp))
            if (aero) Icon(Icons.Rounded.Folder, null, Modifier.padding(end = 6.dp).size(20.dp))
            Text(name, Modifier.widthIn(max = 155.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
              style = MaterialTheme.typography.labelLarge)
            IconButton({ tabs.close(tab.tab) }) {
              Icon(Icons.Rounded.Close, stringResource(R.string.close_tab) + " " + name, Modifier.size(18.dp))
            }
          }
        }
      }
    }
    IconButton({ tabs.new() }, modifier = Modifier.crystal()) {
      Icon(Icons.Rounded.Add, stringResource(R.string.new_tab))
    }
  }
}

@Composable
internal fun TabPicker(tabs: Tabs) {
  BrowserSheet(stringResource(R.string.tabs), { tabs.visible = false }) {
    Option(R.string.new_tab, Icons.Rounded.Add) { tabs.new() }
    tabs.entries.toList().forEach { tab ->
      val name = tab.title()
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
          SheetAction({
            Column {
              Text(name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
              tab.path?.let { Detail(it) }
            }
          }, {
            if (LocalAqua.current && tab.tab != tabs.active) AquaIcon("folder", Modifier.size(24.dp))
            else Icon(if (tab.tab == tabs.active) Icons.Rounded.Check else Icons.Rounded.Folder, null)
          }) { tabs.switch(tab) }
        }
        IconButton({ tabs.close(tab.tab) }) {
          Icon(Icons.Rounded.Close, stringResource(R.string.close_tab) + " " + name)
        }
      }
    }
  }
}
