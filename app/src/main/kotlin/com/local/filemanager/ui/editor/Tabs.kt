package com.local.filemanager.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.WindowPrompt
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val capacity = 8

internal class Sheet(val path: String, val line: Int = 0) : ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()
  var session by mutableStateOf<Session?>(null)
  var requested by mutableStateOf(false)
  val file get() = session?.document?.file ?: File(path)
}

internal class Notebook(paths: List<String>, line: Int = 0) : ViewModel() {
  val tabs = paths.distinct().mapIndexed { i, path -> Sheet(path, if (i == 0) line else 0) }.toMutableStateList()
  var active by mutableStateOf(tabs.first())
  var left by mutableStateOf(active)
  var right by mutableStateOf<Sheet?>(null)
  var picking by mutableStateOf(false)
  val full get() = tabs.size >= capacity

  fun select(tab: Sheet) {
    if (tab != left && tab != right) {
      if (active == right) right = tab else left = tab
    }
    active = tab
  }

  fun split() {
    left = active
    right = if (right == null) tabs.firstOrNull { it !== active } else null
  }

  fun close(tab: Sheet) {
    tabs.remove(tab)
    tab.viewModelStore.clear()
    active = listOfNotNull(left, right).firstOrNull { it != tab } ?: tabs.first()
    left = active
    right = null
  }

  fun release() = tabs.forEach { it.viewModelStore.clear() }
  override fun onCleared() = release()
}

internal class Pane(val book: Notebook, val sheet: Sheet, val split: Boolean)
internal val LocalPane = staticCompositionLocalOf<Pane?> { null }

@Composable
internal fun Editor(paths: List<String>, onBack: () -> Unit, line: Int = 0) {
  require(paths.size in 1..capacity)
  val book = remember(paths, line) { Notebook(paths, line) }
  DisposableEffect(book) { onDispose { book.release() } }
  Dialog({ book.active.requested = true },
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
    DialogBars()
    Surface(Modifier.fillMaxSize()) { Workspace(book, onBack, true) }
  }
}

@Composable
internal fun Workspace(path: String, line: Int, onBack: () -> Unit) {
  val book = viewModel<Notebook>(key = "tabs:$path") { Notebook(listOf(path), line) }
  Workspace(book, onBack, false)
}

@Composable
private fun Workspace(book: Notebook, onBack: () -> Unit, modal: Boolean) {
  val colors = MaterialTheme.colorScheme
  val holder = rememberSaveableStateHolder()
  val multiple = book.tabs.size > 1
  val split = book.right != null
  BackHandler(modal || multiple) { book.active.requested = true }
  val top = if (multiple) Modifier.statusBarsPadding() else Modifier
  Column(Modifier.fillMaxSize().background(colors.surface).then(top).onPreviewKeyEvent {
    if (it.type != KeyEventType.KeyDown || !it.isCtrlPressed) return@onPreviewKeyEvent false
    when (it.key) {
      Key.Tab -> {
        val step = if (it.isShiftPressed) -1 else 1
        book.select(book.tabs[(book.tabs.indexOf(book.active) + step).mod(book.tabs.size)])
      }
      Key.W -> book.active.requested = true
      Key.O -> if (!book.full) book.picking = true
      else -> return@onPreviewKeyEvent false
    }
    true
  }) {
    if (multiple) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      val state = rememberLazyListState()
      LaunchedEffect(book.active) { state.scrollToItem(book.tabs.indexOf(book.active).coerceAtLeast(0)) }
      LazyRow(Modifier.weight(1f), state = state, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(book.tabs, key = { it.path }) { item ->
          ScopeButton(item == book.active, { book.select(item) }, {
            Text((if (item.session?.dirty == true) "● " else "") + item.file.name, Modifier.widthIn(max = 155.dp),
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          })
        }
      }
      ToolButton({ book.picking = true }, enabled = !book.full) {
        Icon(Icons.Rounded.Add, stringResource(R.string.editor_add))
      }
      ToolButton({ book.split() }) {
        Icon(Icons.Rounded.VerticalSplit, stringResource(R.string.editor_split),
          tint = if (split) colors.primary else colors.onSurfaceVariant)
      }
      ToolButton({ book.active.requested = true }) {
        Icon(Icons.Rounded.Close, stringResource(R.string.close_tab))
      }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().imePadding()) {
      val horizontal = maxWidth >= 610.dp
      val second = book.right
      val both = second != null && (horizontal || maxHeight >= 455.dp)
      val pages = if (both) listOfNotNull(book.left, second) else listOf(book.active)
      for ((index, tab) in pages.withIndex()) key(tab) {
        val side = if (index == 0) Alignment.TopStart else Alignment.BottomEnd
        val size = if (!both) Modifier.fillMaxSize() else if (horizontal)
          Modifier.fillMaxWidth(.5f).fillMaxHeight() else Modifier.fillMaxHeight(.5f).fillMaxWidth()
        val focus = if (both) Modifier.border(1.dp, if (tab == book.active) colors.primary else colors.outlineVariant)
          .padding(1.dp).pointerInput(tab) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              book.active = tab
            }
          } else Modifier
        Box(Modifier.align(side).then(size).then(focus)) {
          holder.SaveableStateProvider(tab.path) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides tab, LocalPane provides Pane(book, tab, both)) {
              Editor(tab.path, null, {
                if (book.tabs.size == 1) onBack() else {
                  holder.removeState(tab.path)
                  book.close(tab)
                }
              }, tab.line)
            }
          }
        }
      }
    }
  }
  if (book.picking) Choose(book)
}

@Composable
private fun Choose(book: Notebook) {
  val active = book.active.file
  val context = LocalContext.current
  val files by produceState<List<File>?>(null, active) {
    value = withContext(Dispatchers.IO) {
      val root = FileRepository(context).root
      val folder = active.parentFile
      if (folder == null || !folder.startsWith(root) || folder.canonicalFile != folder) emptyList()
      else folder.listFiles().orEmpty().filter {
        editable(it.name) && it.isFile && !it.isHidden && !Trash.reserved(it.path) &&
          !FileOperations.staging(it.path) && runCatching { it.canonicalFile == it }.getOrDefault(false)
      }.sortedBy { it.name.lowercase() }
    }
  }
  var query by remember { mutableStateOf("") }
  val choices = files?.filter { file -> file.name.contains(query, true) && book.tabs.none { it.file == file || it.path == file.path } }
  val dismiss = { book.picking = false }
  WindowPrompt(dismiss, confirmButton = {
    PearlButton(dismiss) { Text(stringResource(R.string.rename_cancel)) }
  }, title = { Text(stringResource(R.string.editor_add)) }, text = {
    Column {
      OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint)) })
      if (choices.isNullOrEmpty()) Text(stringResource(if (choices == null) R.string.loading else R.string.search_no_match),
        Modifier.padding(12.dp))
      else LazyColumn(Modifier.heightIn(max = 375.dp)) {
        items(choices, key = { it.path }) { file ->
          Text(file.name, Modifier.fillMaxWidth().clickable(role = Role.Button) {
            val tab = Sheet(file.path)
            book.tabs.add(tab)
            book.select(tab)
            dismiss()
          }.padding(vertical = 14.dp), maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
        }
      }
    }
  })
}
