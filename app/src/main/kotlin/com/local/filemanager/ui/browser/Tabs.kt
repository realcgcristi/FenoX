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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.Browser
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.SettingsStore.Place
import com.local.filemanager.ui.theme.radius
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

internal class Tabs(
  private val settings: SettingsStore,
  private val independent: Boolean = false,
  private val load: (List<Browser>, String?) -> Unit = { _, _ -> },
  private val change: (List<Browser>) -> Unit,
) {
  val root = Environment.getExternalStorageDirectory().path
  val entries = mutableStateListOf<Browser>()
  private val stacks = mutableMapOf<Long, List<Browser>>()
  private var unsaved = mutableSetOf<Browser>()
  private val groups = mutableStateMapOf<Long, Long>()
  private data class Closed(val stack: List<Browser>, val position: Place?, val sibling: Long?)
  private val positions = LinkedHashMap<Pair<Long, String>, Place>()
  private var cleared = settings.cleared
  private val closed = mutableStateListOf<Closed>()
  private var sequence = 0L
  var active by mutableLongStateOf(0L)
    private set
  val folded = mutableStateOf(false)
  var visible by mutableStateOf(false)
  var workspaces by mutableStateOf(false)
  var panes: JSONObject? = null
  var restore by mutableStateOf(settings.restoreTabs)
    private set
  val canReopen get() = closed.isNotEmpty()
  fun isPrivate(id: Long) = id < 0L

  private fun valid(path: String) = (path == root || path.startsWith("$root/")) && "/." !in path && path.length < 4096 && !settings.omitted(path)
  private fun Browser.key() = tab to (path ?: root)
  private fun Browser.folder() = Browser(path, tab)
  fun suggested(tab: Browser) = !isPrivate(tab.tab) && tab.folder() !in unsaved && !settings.omitted(tab.path ?: root)
  private fun history(id: Long) = stacks[id].orEmpty().filterNot(unsaved::contains)

  private fun reset() {
    if (cleared == settings.cleared) return
    cleared = settings.cleared
    positions.clear()
    closed.clear()
  }

  init {
    val saved = if (independent) JSONArray() else runCatching { JSONArray(settings.tabs) }.getOrNull() ?: JSONArray()
    read(saved)
  }

  private fun read(saved: JSONArray) {
    for (index in 0 until minOf(saved.length(), 48)) {
      val fields = saved.optJSONObject(index) ?: continue
      val id = fields.optLong("id")
      val path = fields.optString("path")
      if (id !in 1 until Long.MAX_VALUE / 2 || !valid(path) || id in stacks) continue
      val page = Browser(path.takeUnless { it == root }, id)
      val stack = mutableListOf<Browser>()
      fields.optJSONArray("history")?.let { history ->
        for (i in 0 until minOf(history.length(), 16)) {
          val folder = history.optString(i)
          if (valid(folder) && folder != path) stack.add(Browser(folder.takeUnless { it == root }, id))
        }
      }
      stacks[id] = stack.distinct() + page
      entries.add(page)
      fields.optLong("group").takeIf { it > 0 }?.let { groups[id] = it }
      if (fields.optBoolean("active")) active = id
      val file = fields.optString("anchor").takeIf { valid(it) && File(it).parent == path }
      if (fields.has("index")) positions[page.key()] = Place(fields.optInt("index").coerceIn(0, 10000000), fields.optInt("offset").coerceIn(0, 10000), file)
      sequence = maxOf(sequence, id)
    }
    groups.values.toSet().forEach(::normalize)
    if (active == 0L) active = entries.firstOrNull()?.tab ?: 0L
  }

  fun resume(): List<Browser> = if (restore && !settings.paused.value && settings.workspaceOpen)
    stacks[active].orEmpty() else emptyList()

  fun restore(enabled: Boolean) {
    restore = enabled
    settings.restoreTabs = enabled
    save()
  }

  private fun snapshot(): JSONArray {
    reset()
    val array = JSONArray()
    val keep = entries.filter { it.tab != active }.take(47).mapTo(mutableSetOf(active)) { it.tab }
    entries.filter { it.tab in keep }.forEach { entry ->
      val stack = history(entry.tab)
      val tab = stack.lastOrNull() ?: return@forEach
      val path = tab.path ?: root
      if (isPrivate(tab.tab) || !valid(path)) return@forEach
      val fields = JSONObject().put("id", tab.tab).put("path", path).put("active", active == tab.tab)
      groups[tab.tab]?.let { fields.put("group", it) }
      val paths = stack.dropLast(1).map { it.path ?: root }.filter(::valid).takeLast(16)
      fields.put("history", JSONArray(paths))
      positions[tab.key()]?.let {
        fields.put("index", it.index).put("offset", it.offset).put("anchor", it.file?.takeIf(::valid))
      }
      array.put(fields)
    }
    return array
  }

  private fun save() {
    if (independent || settings.paused.value) return
    val text = snapshot().toString()
    if (text != settings.tabs) settings.tabs = text
  }

  fun capture(): JSONObject? {
    if (!settings.recording) return null
    val rows = snapshot()
    val paths = (0 until rows.length()).map { rows.getJSONObject(it).getString("path") }.toMutableSet()
    if (paths.isEmpty()) return null
    panes?.let { paths.add(it.getString("first")); paths.add(it.getString("second")) }
    val views = JSONArray()
    for (path in paths.filter(::valid)) {
      views.put(JSONObject().put("path", path).put("grid", settings.grid(path))
        .put("sort", settings.order(path)).put("columns", settings.columns(path)))
    }
    return JSONObject().put("tabs", rows).put("views", views).put("panes", panes)
  }

  fun apply(workspace: JSONObject, applied: () -> Unit = {}) {
    if (!settings.recording) return
    val saved = workspace.getJSONArray("tabs")
    val rows = JSONArray()
    val ids = mutableMapOf<Long, Long>()
    for (i in 0 until saved.length()) {
      val row = JSONObject(saved.getJSONObject(i).toString())
      if (!valid(row.optString("path"))) continue
      row.put("id", ids.getOrPut(row.getLong("id")) { ++sequence })
      if (row.has("group")) row.put("group", ids.getOrPut(row.getLong("group")) { ++sequence })
      rows.put(row)
    }
    if (rows.length() == 0) return
    val views = workspace.getJSONArray("views")
    for (i in 0 until views.length()) {
      val view = views.getJSONObject(i)
      val path = view.getString("path")
      if (!valid(path)) continue
      settings.layout(path, view.getBoolean("grid"), view.optString("sort").takeIf { it.isNotBlank() })
      settings.columns(path, view.optInt("columns"))
    }
    applied()
    entries.toList().filterNot { isPrivate(it.tab) }.forEach { remove(it.tab) }
    active = 0L
    read(rows)
    save()
    workspaces = false
    visible = false
    load(stacks.getValue(active), workspace.optJSONObject("panes")?.toString())
  }

  fun target(path: String): Browser {
    entries.firstOrNull { !isPrivate(it.tab) && (it.path ?: root) == path }?.let { return it }
    val id = if (entries.size == 1 && !isPrivate(entries.first().tab)) entries.first().tab else ++sequence
    return Browser(path.takeUnless { it == root }, id)
  }

  fun visit(stack: List<Browser>) {
    val tab = stack.lastOrNull() ?: return
    active = tab.tab
    sequence = maxOf(sequence, kotlin.math.abs(active))
    val pages = stack.filter { it.tab == active }.map { it.folder() }
    if (!isPrivate(active)) {
      if (settings.paused.value) unsaved.addAll(pages - stacks[active].orEmpty().toSet())
      else unsaved.remove(tab.folder())
      unsaved.removeAll { it.tab == active && it !in pages }
    }
    stacks[active] = pages
    val index = entries.indexOfFirst { it.tab == active }
    if (index < 0) entries.add(tab.folder()) else entries[index] = tab.folder()
    save()
  }

  fun hide() {
    fun excluded(tab: Browser) = tab.path?.let { settings.omitted(it) || !settings.hidden.value && "/." in it } == true
    val hidden = entries.filter(::excluded)
    hidden.forEach { remove(it.tab) }
    stacks.replaceAll { _, stack -> stack.filterNot(::excluded) }
    closed.removeAll { item -> item.stack.any(::excluded) }
    if (hidden.isNotEmpty()) save()
  }

  fun remap(move: SettingsStore.Relocation) {
    for (i in entries.indices) entries[i] = entries[i].remap(move)
    stacks.replaceAll { _, stack -> stack.map { it.remap(move) } }
    unsaved = unsaved.mapTo(mutableSetOf()) { it.remap(move) }
    val anchors = positions.map { (key, p) ->
      (key.first to move(key.second, key.first)) to p.copy(file = p.file?.let { move(it, key.first) })
    }
    positions.clear()
    positions.putAll(anchors)
    closed.clear()
    hide()
    save()
  }

  fun new(path: String = root, secret: Boolean = false) {
    visible = false
    val id = ++sequence
    val tab = Browser(path.takeUnless { it == root }, if (secret) -id else id)
    visit(listOf(tab))
    change(listOf(tab))
  }

  fun cards() = entries.filter { it.tab > 0 && valid(it.path ?: root) }
    .groupBy { groups[it.tab] ?: it.tab }.values.toList()

  private fun normalize(group: Long) {
    val members = groups.filterValues { it == group }.keys
    val key = members.minOrNull() ?: return
    if (members.size == 1) groups.remove(key) else members.forEach { groups[it] = key }
  }

  fun group(id: Long, target: Long? = null) {
    val visible = cards().flatten().map { it.tab }
    if (id !in visible || target == id || (target != null && target !in visible)) return
    groups.remove(id)?.let(::normalize)
    if (target != null) {
      val group = groups[target] ?: target
      groups[target] = group
      groups[id] = group
      normalize(group)
    }
    save()
  }

  fun switch(tab: Browser, resume: Boolean = false) {
    visible = false
    if (!resume && tab.tab == active) return
    active = tab.tab
    save()
    change(stacks[active]?.takeIf { it.lastOrNull() == tab } ?: listOf(tab))
  }

  fun step(delta: Int) {
    if (entries.size < 2) return
    switch(entries[(entries.indexOfFirst { it.tab == active } + delta).mod(entries.size)])
  }

  private fun remove(id: Long) {
    entries.removeAll { it.tab == id }
    stacks.remove(id)
    unsaved.removeAll { it.tab == id }
    groups.remove(id)?.let(::normalize)
    positions.keys.removeAll { it.first == id }
    if (isPrivate(id)) com.local.filemanager.data.ThumbnailLoader.clear()
  }

  fun close(id: Long = active, stayHome: Boolean = false) {
    val index = entries.indexOfFirst { it.tab == id }
    if (index < 0) return
    val stack = history(id)
    if (!isPrivate(id) && !settings.paused.value && stack.isNotEmpty()) {
      val sibling = groups[id]?.let { key -> groups.keys.firstOrNull { it != id && groups[it] == key } }
      closed.add(Closed(stack, positions[stack.last().key()], sibling))
      if (closed.size > 12) closed.removeAt(0)
    }
    remove(id)
    if (active == id) {
      if (stayHome) {
        active = entries.getOrNull(index)?.takeUnless { isPrivate(it.tab) }?.tab
          ?: entries.lastOrNull { !isPrivate(it.tab) }?.tab ?: 0L
      } else if (entries.isEmpty()) {
        visible = false
        active = 0L
        change(emptyList())
      } else switch(entries[minOf(index, entries.lastIndex)])
    }
    save()
  }

  fun reopen() {
    reset()
    val item = closed.removeLastOrNull() ?: return
    item.position?.let { positions[item.stack.last().key()] = it }
    visible = false
    visit(item.stack)
    item.sibling?.let { group(active, it) }
    change(item.stack)
  }

  fun position(tab: Browser): Place? {
    reset()
    val key = tab.key()
    if (isPrivate(tab.tab)) return positions[key]
    if (!settings.recording) return null
    return positions[key] ?: settings.position(key.second)
  }

  fun remember(tab: Browser, state: LazyGridState) {
    reset()
    if (tab.tab !in stacks || tab.folder() in unsaved || state.layoutInfo.totalItemsCount == 0) return
    if (!isPrivate(tab.tab) && !settings.recording) return
    val index = state.firstVisibleItemIndex
    val file = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key as? String
    val next = Place(index, state.firstVisibleItemScrollOffset, file?.takeIf { it.startsWith('/') })
    val path = tab.path ?: root
    if (!isPrivate(tab.tab) && valid(path) && (next.file == null || File(next.file).parent == path)) settings.position(path, next)
    if (positions.put(tab.key(), next) == next) return
    if (positions.size > 96) positions.remove(positions.keys.first())
    if (tab.tab == active && !isPrivate(tab.tab)) save()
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
        val shape = RoundedCornerShape(com.local.filemanager.ui.theme.LocalConsole.current?.radius() ?: if (aero || aqua) 3.dp else 18.dp)
        Surface(
          selected = active, onClick = { tabs.switch(tab) }, shape = shape,
          modifier = Modifier.landing(tab.path ?: tabs.root) { if (!active) tabs.switch(tab) }
            .then(if (aqua) Modifier.padding(vertical = 3.dp).bezel(pressed = active)
            else if (aero) Modifier.aeroItem(active) else Modifier.crystal(shape, active)),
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
    val store = SettingsStore.get(androidx.compose.ui.platform.LocalContext.current)
    val paused by store.paused.collectAsStateWithLifecycle()
    Option(R.string.new_tab, Icons.Rounded.Add) { tabs.new() }
    if (!paused && !tabs.isPrivate(tabs.active)) Option(R.string.workspaces, Icons.Rounded.Dashboard) {
      tabs.panes = null
      tabs.workspaces = true
    }
    com.local.filemanager.ui.home.ConnectedButton(tabs.entries.firstOrNull { it.tab == tabs.active }?.path ?: tabs.root, labeled = true)
    Option(R.string.tab_private, Icons.Rounded.Lock) { tabs.new(secret = true) }
    if (tabs.canReopen) Option(R.string.tab_reopen, Icons.Rounded.Restore) { tabs.reopen() }
    com.local.filemanager.ui.player.MediaSetting(R.string.workspace_resume, tabs.restore, tabs::restore)
    com.local.filemanager.ui.player.MediaSetting(R.string.history_pause, paused, store::pause, R.string.history_detail)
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
            if (tabs.isPrivate(tab.tab)) Icon(Icons.Rounded.Lock, stringResource(R.string.tab_private))
            else if (LocalAqua.current && tab.tab != tabs.active) AquaIcon("folder", Modifier.size(24.dp))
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
