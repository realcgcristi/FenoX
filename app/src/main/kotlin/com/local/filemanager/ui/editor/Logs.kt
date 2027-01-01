package com.local.filemanager.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.local.filemanager.R
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.*

private class Reader(private val file: File, private val scope: CoroutineScope) {
  private var job: Job? = null
  private var encoding: Encoding? = null
  var page by mutableStateOf<LogPage?>(null)
    private set
  var busy by mutableStateOf(false)
    private set
  var error by mutableIntStateOf(0)
    private set
  var following by mutableStateOf(false)

  fun cancel() {
    job?.cancel()
    busy = false
    following = false
    error = 0
  }

  private fun request(missing: Int = R.string.editor_read, read: suspend Log.() -> LogPage?) {
    job?.cancel()
    busy = true
    error = 0
    val codec = encoding
    job = scope.launch {
      try {
        val result = withContext(Dispatchers.IO) {
          RandomAccessFile(file, "r").use { read(Log(it, file.lastModified(), codec)) }
        }
        if (result != null) page = result else error = missing
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: CharacterCodingException) {
        error = R.string.editor_decode
      } catch (_: Exception) {
        error = R.string.editor_read
      } finally {
        if (isActive) {
          busy = false
          if (error != 0) following = false
        }
      }
    }
  }

  fun show(number: Long) {
    following = false
    val previous = page
    request { at(number, previous) }
  }

  fun reopen(codec: Encoding) {
    encoding = codec
    show(page?.number ?: 0L)
  }

  fun update(first: Boolean) {
    val old = if (first) null else page
    request { tail(old) }
  }

  fun jump(number: Long) {
    following = false
    request(R.string.editor_missing_line) { line(number) }
  }

  fun find(query: String, flags: Match, reverse: Boolean) {
    val old = page ?: return
    if (query.isEmpty()) return
    following = false
    request(R.string.no_search_results) { search(old, query, flags, reverse) }
  }
}

@Composable
private fun Jump(limit: Long?, cancel: () -> Unit, go: (Long) -> Unit) {
  var number by remember { mutableStateOf("") }
  val target = number.toLongOrNull()?.takeIf { it in 1..(limit ?: Long.MAX_VALUE) }
  val focus = remember { FocusRequester() }
  val title = stringResource(if (limit == null) R.string.editor_jump else R.string.reader_jump)
  WindowPrompt(cancel, { ActionButton({ if (target != null) go(target) }, enabled = target != null) {
    Text(stringResource(android.R.string.ok))
  } }, modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    dismissButton = { PearlButton(cancel) { Text(stringResource(R.string.rename_cancel)) } },
    title = { Text(title) }, text = {
      LaunchedEffect(Unit) { focus.requestFocus() }
      EntryField(number, { number = it.filter(Char::isDigit).take(19) },
        Modifier.focusRequester(focus), singleLine = true, isError = number.isNotEmpty() && target == null,
        label = { Text(if (limit == null) title else "1…" + limit) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (target != null) go(target) }))
    })
}

@Composable
internal fun Logs(file: File, line: Int, back: () -> Unit, open: () -> Unit) {
  val scope = rememberCoroutineScope()
  val reader = remember(file) { Reader(file, scope) }
  val page = reader.page
  var last by rememberSaveable(file.path) { mutableLongStateOf(-1L) }
  var editing by remember(file) { mutableStateOf<LogPage?>(null) }
  val context = androidx.compose.ui.platform.LocalContext.current
  val repo = remember(context) { com.local.filemanager.data.FileRepository(context.applicationContext) }
  editing?.let { current ->
    PageEditor(repo, file, current) { editing = null }
    return
  }
  var searching by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var flags by remember { mutableStateOf(Match()) }
  var wrap by rememberSaveable { mutableStateOf(true) }
  var menu by remember { mutableStateOf(false) }
  var jump by remember { mutableStateOf(false) }
  var byPage by remember { mutableStateOf(false) }
  var reopen by remember { mutableStateOf(false) }
  LaunchedEffect(reader) {
    if (line > 1 && last < 0) reader.jump(line.toLong()) else reader.show(last.coerceAtLeast(0))
  }
  LaunchedEffect(page) { if (page != null) last = page.number }
  if (reader.following) LifecycleStartEffect(reader) {
    val poll = scope.launch {
      reader.update(true)
      while (isActive && reader.following) {
        delay(1200)
        if (!reader.busy) reader.update(false)
      }
    }
    onStopOrDispose { poll.cancel() }
  }

  fun search() {
    reader.cancel()
    searching = !searching
  }
  fun leave() {
    when {
      reader.busy -> reader.cancel()
      searching -> search()
      else -> back()
    }
  }
  fun follow() {
    searching = false
    if (reader.following) reader.cancel() else reader.following = true
  }
  BackHandler(reader.busy || searching) { leave() }
  Scaffold(
    modifier = Modifier.imePadding().ground().onPreviewKeyEvent {
      if (it.type != KeyEventType.KeyDown || !it.isCtrlPressed) return@onPreviewKeyEvent false
      when (it.key) {
        Key.F -> search()
        Key.G -> { byPage = false; jump = true }
        else -> return@onPreviewKeyEvent false
      }
      true
    },
    containerColor = MaterialTheme.colorScheme.background.panel(),
    topBar = {
      CompactBar(
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        navigationIcon = {
          ToolButton(::leave, Modifier.crystal()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          ToolButton(::search, Modifier.crystal(), enabled = page != null) {
            if (searching) Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
            else Icon(Icons.Rounded.Search, stringResource(R.string.search))
          }
          ToolButton(::follow, Modifier.crystal(selected = reader.following)) {
            Icon(Icons.Rounded.VerticalAlignBottom, stringResource(R.string.editor_tail))
          }
          Box {
            ToolButton({ menu = true }, Modifier.crystal()) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options)) }
            ActionMenu(menu, { menu = false }) {
              if (page != null && !reader.busy && file.startsWith(repo.root)) {
                MenuEntry({ Text(stringResource(R.string.studio_sheet)) }, {
                  menu = false
                  reader.cancel()
                  editing = page
                })
              }
              MenuEntry({ Text(stringResource(R.string.editor_jump)) }, { menu = false; byPage = false; jump = true })
              MenuEntry({ Text(stringResource(R.string.editor_tail)) }, { menu = false; follow() },
                trailingIcon = { AquaCheck(reader.following, null) })
              MenuEntry({ Text(stringResource(R.string.editor_wrap)) }, { menu = false; wrap = !wrap },
                trailingIcon = { AquaCheck(wrap, null) })
              MenuEntry({ Text(stringResource(R.string.editor_reopen)) }, { menu = false; reopen = true })
              MenuEntry({ Text(stringResource(R.string.action_open_with)) }, { menu = false; open() })
            }
          }
        })
    },
  ) { padding ->
    Column(Modifier.fillMaxSize().padding(padding)) {
      if (searching) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        EntryField(query, { reader.cancel(); query = it.take(4096) }, Modifier.weight(1f).focusRequester(focus),
          singleLine = true, label = { Text(stringResource(R.string.search)) },
          trailingIcon = { Precision(flags) { reader.cancel(); flags = it } },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { reader.find(query, flags, false) }))
        if (reader.busy) ToolButton(reader::cancel) {
          Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel))
        } else {
          ToolButton({ reader.find(query, flags, true) }, enabled = query.isNotEmpty()) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.editor_previous))
          }
          ToolButton({ reader.find(query, flags, false) }, enabled = query.isNotEmpty()) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.editor_next))
          }
        }
      }
      if (reader.busy && !reader.following) Meter(Modifier.fillMaxWidth())
      if (reader.error != 0) {
        Text(if (reader.error == R.string.no_search_results) stringResource(reader.error, query)
          else stringResource(reader.error), Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (reader.error == R.string.editor_decode) PearlButton({ reopen = true }) {
          Text(stringResource(R.string.editor_reopen))
        }
      }
      if (page == null) {
        if (!reader.busy) PearlButton({ reader.show(0) }) { Text(stringResource(R.string.refresh)) }
      } else {
        Box(Modifier.fillMaxWidth().weight(1f)) {
          val hit = page.hit.takeIf { searching && query == page.query && flags == page.flags }
          Source(page.draft, null, hit, false, false, wrap, page.first)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(stringResource(if (reader.following) R.string.editor_tail else R.string.drive_read_only),
              style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatSize(page.bytes) + " · " + page.codec.label, style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          ToolButton({ reader.show(page.number - 1) }, enabled = page.number > 0) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.player_previous))
          }
          PearlButton({ byPage = true; jump = true }, Modifier.widthIn(max = 146.dp)) {
            Text(stringResource(R.string.viewer_page, page.number + 1, page.pages), maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
          ToolButton({ reader.show(page.number + 1) }, enabled = page.number + 1 < page.pages) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_next))
          }
        }
      }
    }
  }
  if (jump) Jump(if (byPage) page?.pages else null, { jump = false }) {
    jump = false
    if (byPage) reader.show(it - 1) else reader.jump(it)
  }
  if (reopen) Reopen({ reopen = false }) {
    reopen = false
    reader.reopen(it)
  }
}
