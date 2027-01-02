package com.local.filemanager.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.LocalTabs
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.LocalConsole
import com.local.filemanager.ui.theme.LocalMotion
import java.io.File
import java.util.Date
import kotlinx.coroutines.*

internal class DeskItem(
  val label: String,
  val picture: String,
  val note: String = "",
  val shortcut: HomeLink? = null,
  val file: FileEntry? = null,
  val run: () -> Unit,
)

private fun HomeLink.item() = DeskItem(title, art(), detail, this, run = open)

internal class Desk(
  val storage: DeskItem,
  val groups: Map<Int, List<DeskItem>>,
  val search: DeskItem,
  val prefs: DeskItem,
  val customize: DeskItem,
  val refresh: DeskItem,
  val windows: List<DeskItem>,
  val tabs: List<DeskItem>,
  val commands: (DeskItem) -> List<DeskItem>,
) {
  val places = groups.filterKeys { it != R.string.recent_opened }.values.flatten()
  val quick = groups[R.string.luna_folders].orEmpty()
  val pins = groups[R.string.home_pinned].orEmpty()
  val recent = groups[R.string.recent_opened].orEmpty()
  fun find(category: HomeCategory) = places.firstOrNull { it.shortcut?.category == category }
}

@Composable
internal fun desk(
  stats: HomeStats, links: Shortcuts, access: Boolean, refreshing: Boolean, grant: () -> Unit, open: (HomeCategory) -> Unit,
  refresh: () -> Unit, search: () -> Unit, settings: () -> Unit, remove: (String) -> Unit,
  launch: ((FileEntry, List<FileEntry>) -> Unit)?, customize: () -> Unit,
): Desk {
  val resources = LocalResources.current
  val context = LocalContext.current
  val store = SettingsStore.get(context)
  val paused by store.paused.collectAsStateWithLifecycle()
  val tabs = LocalTabs.current
  val record = access && store.recording && !paused
  val disk = stats.storage
  val storage = DeskItem(stringResource(if (access) R.string.cat_internal_storage else R.string.permission_grant),
    "drive", if (access && disk.totalBytes > 0) stringResource(R.string.analysis_free_space, formatSize(disk.freeBytes)) else "") {
    if (access) open(HomeCategory.InternalStorage) else grant()
  }
  val edit = DeskItem(stringResource(R.string.home_customize), "edit", run = customize)
  val actions = mutableListOf<DeskItem>()
  if (tabs != null && access) {
    actions += DeskItem(stringResource(R.string.new_tab), "newtab") { tabs.new() }
    actions += DeskItem(stringResource(R.string.tabs), "tabs") { tabs.visible = true }
    actions += DeskItem(stringResource(R.string.workspaces), "folders") { tabs.workspaces = true }
    actions += DeskItem(stringResource(R.string.tab_private), "newtab") { tabs.new(secret = true) }
    if (record && tabs.canReopen) actions += DeskItem(stringResource(R.string.tab_reopen), "recent") { tabs.reopen() }
  }
  val windows = if (!record || tabs == null) emptyList() else tabs.cards().flatten().map { card ->
    val label = card.path?.let { File(it).name }?.takeUnless { card.path == tabs.root } ?: storage.label
    DeskItem(label, "folder", card.path.orEmpty()) { tabs.switch(card, resume = true) }
  }
  val visible = links.pinned + links.actions
  val paths = if (record && visible.any { it.category == HomeCategory.Opened }) store.opened.take(12) else emptyList()
  val exclusions by store.omissions.collectAsStateWithLifecycle()
  val files by produceState<List<FileEntry>>(emptyList(), paths, refreshing, tabs, exclusions) {
    value = withContext(Dispatchers.IO) {
      paths.mapNotNull { path ->
        val file = File(path)
        if ("/." in path || store.omitted(path) || !file.canRead() || file.isDirectory && tabs == null || !file.isDirectory && launch == null)
          return@mapNotNull null
        FileEntry(file.name, path, file.isDirectory, file.length(), file.lastModified())
      }.take(6)
    }
  }
  val recent = if (!record) emptyList() else files.filter { file -> exclusions.none { file.path == it || file.path.startsWith("$it/") } }.map { file ->
    val art = if (file.isDirectory) "folder" else when (fileKindFor(file.name)) {
      FileKind.Image -> "image"
      FileKind.Video -> "video"
      FileKind.Audio -> "audio"
      FileKind.Archive -> "archive"
      FileKind.Apk -> "apps"
      else -> "file"
    }
    val note = if (file.isDirectory) File(file.path).parent.orEmpty() else formatSize(file.sizeBytes)
    DeskItem(file.name, art, note, file = file) {
      if (file.isDirectory) tabs?.new(file.path) else launch?.invoke(file, files.filterNot { it.isDirectory })
    }
  }
  val groups = linkedMapOf(
    R.string.glass_device to listOf(storage),
    R.string.luna_folders to links.categories.map { it.item() },
    R.string.home_pinned to links.pinned.filter { access || it.category != null }.map { it.item() },
    R.string.recent_opened to recent,
    R.string.bookmarks to if (access) links.sections.getValue(R.string.bookmarks).map { it.item() } else emptyList(),
    R.string.smart_folders to if (access) links.folders.map { it.item() } else emptyList(),
    R.string.home_actions to (links.actions + listOfNotNull(links.analysis)).map { it.item() },
    R.string.cat_network to links.network.map { it.item() },
  ).filterValues { it.isNotEmpty() }
  return Desk(storage, groups, DeskItem(stringResource(R.string.search), "search", run = if (access) search else grant),
    DeskItem(stringResource(R.string.settings), "settings", run = settings), edit,
    DeskItem(stringResource(if (refreshing) R.string.loading else R.string.refresh), "refresh", run = refresh), windows, actions,
  ) { item ->
    val commands = mutableListOf(DeskItem(resources.getString(R.string.quick_open), item.picture, run = item.run))
    val link = item.shortcut
    if (access && link != null) {
      val layout = links.layout
      val pin = link.key !in layout.pins
      commands += DeskItem(resources.getString(if (pin) R.string.home_pin else R.string.home_unpin, link.title),
        if (pin) "pin" else "unpin") {
        links.save(layout.copy(pins = if (pin) layout.pins + link.key else layout.pins - link.key))
      }
      commands += DeskItem(resources.getString(R.string.home_hide, link.title), "preview") {
        links.save(layout.copy(hidden = layout.hidden + link.key))
      }
      if (link.key.startsWith('/')) commands += DeskItem(resources.getString(R.string.action_remove_bookmark), "trash") {
        remove(link.key)
      }
    }
    commands + edit
  }
}

@Composable
internal fun clock(date: Boolean = false): String {
  val context = LocalContext.current
  val now by produceState(Date(), context) {
    while (true) {
      delay(60000 - System.currentTimeMillis() % 60000)
      value = Date()
    }
  }
  val time = DateFormat.getTimeFormat(context).format(now)
  return if (!date) time else time + "\n" + DateFormat.getDateFormat(context).format(now)
}

private object Drop : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
  ): IntOffset {
    val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
    val space = windowSize.height - anchorBounds.bottom
    val y = if (space >= popupContentSize.height || space >= anchorBounds.top) anchorBounds.bottom
      else anchorBounds.top - popupContentSize.height
    return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
      y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
  }
}

@Composable
internal fun DeskMenu(items: List<DeskItem>, modifier: Modifier = Modifier,
  trigger: @Composable (Boolean, () -> Unit) -> Unit) {
  var shown by remember { mutableStateOf(false) }
  val mac = LocalConsole.current == Style.Platinum
  val motion = LocalMotion.current
  Box(modifier) {
    trigger(shown) { shown = !shown }
    if (shown) Popup(Drop, { shown = false }, PopupProperties(focusable = true)) {
      val height = LocalWindowInfo.current.containerSize.height
      if (LocalConsole.current == Style.Next) {
        WorkspaceMenu(items, Modifier.width(232.dp).heightIn(max = with(LocalDensity.current) { (height * .64f).toDp() })) { shown = false }
        return@Popup
      }
      var animate by remember { mutableStateOf(motion && !mac) }
      LaunchedEffect(Unit) { animate = false }
      val amount by animateFloatAsState(if (animate) 0f else 1f, tween(125), label = "menu")
      val shape = if (mac) RectangleShape else RoundedCornerShape(8.dp)
      val colors = MaterialTheme.colorScheme
      val surface = if (mac) colors.surfaceVariant else colors.surface
      Column(Modifier.width(232.dp).heightIn(max = with(LocalDensity.current) { (height * .64f).toDp() })
        .graphicsLayer { alpha = amount; translationY = -8.dp.toPx() * (1f - amount) }.shadow(6.dp, shape)
        .background(surface).border(1.dp, if (mac) Color.Black else colors.outlineVariant, shape)
        .padding(if (mac) 1.dp else 4.dp).verticalScroll(rememberScrollState())) {
        for (command in items) {
          val source = remember { MutableInteractionSource() }
          val down by source.collectIsPressedAsState()
          val hover by source.collectIsHoveredAsState()
          val focus by source.collectIsFocusedAsState()
          val lit = down || hover || focus
          val fill = if (!lit) Color.Transparent else if (mac) Color(0xff333399) else colors.onSurface.copy(.1f)
          Row(Modifier.fillMaxWidth().background(fill, if (mac) RectangleShape else RoundedCornerShape(4.dp))
            .hoverable(source).clickable(source, null, role = Role.Button) { shown = false; command.run() }
            .heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            com.local.filemanager.ui.icons.ConsoleIcon(LocalConsole.current ?: Style.Win11, command.picture, Modifier.size(20.dp))
            Text(command.label, Modifier.weight(1f), color = if (mac && lit) Color.White else colors.onSurface,
              style = if (mac) PlatinumPaint.label else MaterialTheme.typography.bodyMedium,
              maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}
