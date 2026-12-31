package com.local.filemanager.ui.editor

import android.system.Os
import android.widget.Toast
import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import com.local.filemanager.ui.theme.ActionMenu
import com.local.filemanager.ui.theme.MenuEntry as DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.IconToggleButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.material3.TopAppBar
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.alloy
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.AeroHeading
import androidx.compose.foundation.layout.RowScope
import com.local.filemanager.ui.theme.AeroStrip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.R
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.actionColors
import com.local.filemanager.ui.theme.panel
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.LocalGlass
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.FileSharing
import dev.snipme.highlights.model.SyntaxLanguage
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val limit = 4 * 1024 * 1024
private val languages = buildMap<String, SyntaxLanguage> {
  fun register(language: SyntaxLanguage, extensions: String) {
    extensions.split(' ').forEach { put(it, language) }
  }
  register(SyntaxLanguage.C, "c h")
  register(SyntaxLanguage.CPP, "cpp cc cxx hpp hh")
  register(SyntaxLanguage.CSHARP, "cs")
  register(SyntaxLanguage.COFFEESCRIPT, "coffee")
  register(SyntaxLanguage.DART, "dart")
  register(SyntaxLanguage.GO, "go")
  register(SyntaxLanguage.JAVA, "java gradle groovy")
  register(SyntaxLanguage.JAVASCRIPT, "js mjs cjs jsx json jsonc")
  register(SyntaxLanguage.KOTLIN, "kt kts")
  register(SyntaxLanguage.PERL, "pl pm")
  register(SyntaxLanguage.PHP, "php")
  register(SyntaxLanguage.PYTHON, "py pyw")
  register(SyntaxLanguage.RUBY, "rb")
  register(SyntaxLanguage.RUST, "rs")
  register(SyntaxLanguage.SHELL, "sh bash zsh fish")
  register(SyntaxLanguage.SWIFT, "swift")
  register(SyntaxLanguage.TYPESCRIPT, "ts tsx")
  register(SyntaxLanguage.DEFAULT, "html htm xml svg css scss sql yaml yml toml ini conf properties")
}

private val markdown = setOf("md", "markdown", "mdown", "mkd")
private val plain = "txt text log csv tsv srt vtt rst env cfg gitignore".split(' ') + markdown

fun code(name: String): Boolean = name.substringAfterLast('.').lowercase() in languages

fun editable(name: String): Boolean {
  val ext = name.substringAfterLast('.').lowercase()
  return ext in languages || ext in plain || ext in listOf("readme", "license", "makefile", "dockerfile")
}

suspend fun typescript(path: String): Boolean = withContext(Dispatchers.IO) {
  val file = File(path)
  runCatching { Document(file, file.bytes()) }.isSuccess
}

private class TooLarge : IOException()
private class Changed : IOException()

private fun String.normalized() = replace("\r\n", "\n").replace('\r', '\n')

private fun File.bytes(): ByteArray {
  val size = length()
  if (size > limit) throw TooLarge()
  val bytes = ByteArray(size.toInt())
  DataInputStream(inputStream()).use {
    it.readFully(bytes)
    if (it.read() != -1) throw Changed()
  }
  return bytes
}

internal fun sourceText(file: File) = Document(file, file.bytes()).text

internal fun excerpt(file: File): Pair<String, Boolean> {
  val bytes = ByteArray(minOf(file.length(), 16 * 1024L).toInt())
  val more = DataInputStream(file.inputStream()).use {
    it.readFully(bytes)
    it.read() != -1
  }
  val text = Document(file, bytes, more).text
  val sample = text.lineSequence().take(320).joinToString("\n")
  return sample to (more || sample.length < text.length)
}

private class Document(val file: File, private val bytes: ByteArray, partial: Boolean = false) {
  private val charset: Charset
  private val prefix: Int
  private val endings: ByteArray
  val text: String
  val format: String

  init {
    fun starts(vararg signature: Int) = signature.indices.all {
      bytes.getOrNull(it) == signature[it].toByte()
    }
    charset = when {
      starts(0xff, 0xfe) -> Charsets.UTF_16LE
      starts(0xfe, 0xff) -> Charsets.UTF_16BE
      else -> Charsets.UTF_8
    }
    prefix = when {
      charset != Charsets.UTF_8 -> 2
      starts(0xef, 0xbb, 0xbf) -> 3
      else -> 0
    }
    val decoder = charset.newDecoder()
    val source = ByteBuffer.wrap(bytes, prefix, bytes.size - prefix)
    val raw = if (partial) {
      val buffer = CharBuffer.allocate(bytes.size)
      val result = decoder.decode(source, buffer, false)
      if (result.isError) result.throwException()
      String(buffer.array(), 0, buffer.position())
    } else decoder.decode(source).toString()
    if ('\u0000' in raw) throw CharacterCodingException()
    if ('\r' !in raw) {
      text = raw
      endings = ByteArray(0)
      format = "${charset.name()} · LF"
    } else {
      text = raw.normalized()
      endings = ByteArray(text.count { it == '\n' })
      var index = 0
      for (i in raw.indices) {
        when (raw[i]) {
          '\r' -> endings[index++] = if (raw.getOrNull(i + 1) == '\n') 1 else 2
          '\n' -> if (raw.getOrNull(i - 1) != '\r') endings[index++] = 0
        }
      }
      val labels = listOf("LF", "CRLF", "CR")
      format = charset.name() + " · " + labels.filterIndexed { i, _ -> i.toByte() in endings }.joinToString("/")
    }
  }

  fun write(value: String, copy: Boolean): Document {
    if (value.length > limit) throw TooLarge()
    val raw = if (endings.isEmpty()) value else buildString(value.length) {
      val lines = value.count { it == '\n' }
      val shift = lines - endings.size
      val suffix = if (shift == 0) 0 else value.commonSuffixWith(text).count { it == '\n' }
      val styles = arrayOf("\n", "\r\n", "\r")
      var index = 0
      for (c in value) {
        if (c != '\n') append(c) else {
          val original = if (index >= lines - suffix) index - shift else index
          append(styles[(endings.getOrNull(original) ?: endings.last()).toInt()])
          index++
        }
      }
    }
    val encoded = charset.newEncoder().encode(CharBuffer.wrap(raw))
    if (prefix + encoded.remaining() > limit) throw TooLarge()
    val updated = bytes.copyOf(prefix + encoded.remaining())
    encoded.get(updated, prefix, encoded.remaining())
    val folder = requireNotNull(file.parentFile)
    val target = if (copy) FileOperations.uniqueDestination(folder, file.name, false) else file
    val next = Document(target, updated)
    val temp = File.createTempFile(".fenox-", ".tmp", folder)
    try {
      temp.outputStream().use {
        it.write(updated)
        it.fd.sync()
      }
      if (copy) {
        if (!target.createNewFile()) throw Changed()
      } else if (file.length() != bytes.size.toLong() || !file.isFile || !file.bytes().contentEquals(bytes)) {
        throw Changed()
      }
      try {
        Os.rename(temp.path, target.path)
      } catch (error: Exception) {
        if (copy) target.delete()
        throw error
      }
      return next
    } finally {
      temp.delete()
    }
  }
}

private class Session(val original: File) : ViewModel() {
  var document by mutableStateOf<Document?>(null)
  var input by mutableStateOf<Draft?>(null)
    private set
  private var started = false
  var failure by mutableIntStateOf(0)
  var busy by mutableStateOf(false)
  var conflict by mutableStateOf(false)
  var saved by mutableStateOf<File?>(null)

  fun load(line: Int) {
    if (started) return
    started = true
    viewModelScope.launch {
      try {
        val (source, buffer) = withContext(Dispatchers.IO) {
          val loaded = Document(original, original.bytes())
          loaded to Buffer(loaded.text)
        }
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
          input = Draft(source.text, line, buffer)
          document = source
        }
      } catch (_: TooLarge) {
        failure = R.string.editor_limit
      } catch (_: CharacterCodingException) {
        failure = R.string.editor_encoding
      } catch (_: Exception) {
        failure = R.string.editor_read
      }
    }
  }

  fun save(copy: Boolean = false) {
    val source = document ?: return
    val input = input ?: return
    if (busy) return
    val value = input.text()
    busy = true
    conflict = false
    viewModelScope.launch {
      try {
        val updated = withContext(Dispatchers.IO) { source.write(value, copy) }
        input.saved(updated.text)
        document = updated
        saved = updated.file
      } catch (_: Changed) {
        conflict = true
      } catch (_: TooLarge) {
        failure = R.string.editor_limit
      } catch (_: Exception) {
        failure = R.string.editor_write
      } finally {
        busy = false
      }
    }
  }
}

@Composable
fun Editor(path: String, onBack: () -> Unit, line: Int = 0) = Editor(path, null, onBack, line)

@Composable
fun Editor(path: String, onSaved: ((File) -> Unit)?, onBack: () -> Unit, line: Int = 0) {
  val session: Session = viewModel(key = path) { Session(File(path)) }
  LaunchedEffect(session) { session.load(line) }
  val resources = LocalResources.current
  val context = LocalContext.current
  val document = session.document
  val file = document?.file ?: session.original
  val input = session.input ?: remember(session) { Draft("") }
  var pending by remember { mutableStateOf(false) }
  val dirty = input.dirty || pending
  var field by remember(input) { mutableStateOf<CodeField?>(null) }
  val prefs = remember { SettingsStore.get(context) }
  var colorful by remember { mutableStateOf(prefs.syntaxColors) }
  var language by rememberSaveable(path) { mutableStateOf(languages[file.extension.lowercase()]) }
  var wrap by rememberSaveable(path) { mutableStateOf(language == null) }
  var preview by rememberSaveable(path) { mutableStateOf(false) }
  val canPreview = file.extension.lowercase() in markdown
  var options by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  var jumping by remember { mutableStateOf(false) }
  var searching by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  var afterSave by remember { mutableStateOf(false) }

  fun back() {
    when {
      session.busy -> return
      searching -> searching = false
      preview -> preview = false
      dirty -> leaving = true
      else -> onBack()
    }
  }

  fun open() {
    val intent = FileSharing.buildOpenIntent(context, file)
    if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
      Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show()
    }
  }

  BackHandler(enabled = session.busy || searching || preview || dirty) { back() }
  LaunchedEffect(session.saved) {
    val saved = session.saved ?: return@LaunchedEffect
    session.saved = null
    if (onSaved != null) {
      afterSave = false
      pending = true
      if (!input.dirty) onSaved(saved)
    } else {
      FileRepository(context).notifyFilesChanged(listOf(saved.path))
      Toast.makeText(context, resources.getString(R.string.editor_saved, saved.name), Toast.LENGTH_SHORT).show()
      if (afterSave && !dirty) onBack()
    }
  }

  val glass = LocalGlass.current
  val aqua = LocalAqua.current
  val window = LocalWindowInfo.current.containerSize
  val density = LocalDensity.current
  val keyboard = WindowInsets.ime
  val threshold = window.height - with(density) { 320.dp.roundToPx() }
  val short by remember(keyboard, density, threshold) { derivedStateOf { keyboard.getBottom(density) > threshold } }
  val wide = window.width >= with(density) { 540.dp.roundToPx() }
  val compact = wide && short

  @Composable
  fun Controls() {
    IconButton(onClick = { field?.replay(false) }, enabled = input.canUndo && !session.busy) {
      Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
    }
    IconButton(onClick = { field?.replay(true) }, enabled = input.canRedo && !session.busy) {
      Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
    }
    if (onSaved == null) {
      IconButton(onClick = ::open, enabled = !dirty && !session.busy) {
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.action_open_with))
      }
    }
  }

  Scaffold(
    modifier = Modifier.imePadding().ground().onPreviewKeyEvent { event ->
      if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed || document == null || session.busy) {
        return@onPreviewKeyEvent false
      }
      when (event.key) {
        Key.S -> if (dirty) session.save()
        Key.F -> searching = !searching
        Key.P -> if (event.isShiftPressed && canPreview) preview = !preview else return@onPreviewKeyEvent false
        Key.G -> {
          searching = false
          jumping = true
        }
        else -> return@onPreviewKeyEvent false
      }
      true
    },
    containerColor = MaterialTheme.colorScheme.background.panel(),
    topBar = {
      val commands: @Composable RowScope.() -> Unit = {
        if (document != null) {
          if (compact && !searching) Controls()
          if (canPreview && aqua) {
            AquaTool(R.string.markdown_preview, { preview = !preview }, enabled = !session.busy, selected = preview) {
              Icon(Icons.Rounded.Preview, null)
            }
          } else if (canPreview) {
            IconToggleButton(
              checked = preview,
              onCheckedChange = { preview = it },
              modifier = Modifier.crystal(selected = preview),
              enabled = !session.busy,
            ) {
              Icon(
                Icons.Rounded.Preview, stringResource(R.string.markdown_preview),
                tint = if (glass && preview) MaterialTheme.colorScheme.onPrimary else androidx.compose.material3.LocalContentColor.current,
              )
            }
          }
          IconButton(modifier = Modifier.crystal(), onClick = { searching = !searching }, enabled = !session.busy) {
            if (searching) Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
            else Icon(Icons.Rounded.Search, stringResource(R.string.search))
          }
          if (aqua) AquaTool(R.string.editor_save, { session.save() }, enabled = dirty && !session.busy) {
            Icon(Icons.Rounded.Save, null)
          } else FilledIconButton(
            onClick = { session.save() }, enabled = dirty && !session.busy,
            modifier = Modifier.crystal(selected = dirty && !session.busy),
            colors = IconButtonDefaults.filledIconButtonColors(
              containerColor = Color.Unspecified.panel(),
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
          ) {
            Icon(Icons.Rounded.Save, stringResource(R.string.editor_save))
          }
          Box {
            IconButton(modifier = Modifier.crystal(), onClick = { options = true }, enabled = !session.busy) {
              Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options))
            }
            ActionMenu(expanded = options, onDismissRequest = { options = false }) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_jump)) },
                onClick = {
                  options = false
                  searching = false
                  jumping = true
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_language)) },
                trailingIcon = { Text(display(language)) },
                onClick = {
                  options = false
                  picking = true
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_colors)) },
                trailingIcon = { Checkbox(colorful, onCheckedChange = null) },
                enabled = language != null,
                onClick = {
                  colorful = !colorful
                  prefs.syntaxColors = colorful
                  options = false
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_wrap)) },
                trailingIcon = { Checkbox(wrap, onCheckedChange = null) },
                onClick = {
                  wrap = !wrap
                  options = false
                },
              )
            }
            ActionMenu(expanded = picking, onDismissRequest = { picking = false }) {
              (listOf(null) + SyntaxLanguage.entries).forEach { mode ->
                DropdownMenuItem(
                  text = { Text(display(mode), fontWeight = if (mode == language) FontWeight.Bold else FontWeight.Normal) },
                  onClick = {
                    picking = false
                    language = mode
                    wrap = mode == null
                  },
                )
              }
            }
          }
        }
      }
      val status: @Composable () -> Unit = {
        if (document != null) {
          val label = when {
            compact -> stringResource(R.string.editor_position, input.row + 1, input.count, input.column + 1)
            dirty -> stringResource(R.string.editor_unsaved)
            else -> display(language) + " · " + document.format
          }
          Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      if (aqua) AquaHeader(file.name, ::back) {
        commands()
        if (compact || searching) androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodySmall, status)
      } else if (LocalAero.current) Column {
        AeroHeading(file.name, { if (!session.busy) back() }, "TextSnippet")
        if (document != null) AeroStrip {
          Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodySmall, status)
          }
          Row(Modifier.horizontalScroll(rememberScrollState()), content = commands)
        }
      } else TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface.panel()),
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        subtitle = status,
        navigationIcon = {
          IconButton(modifier = Modifier.crystal(), onClick = ::back, enabled = !session.busy) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = commands,
      )
    },
    bottomBar = {
      if (document != null && !searching && !compact) {
        Row(
          if (aqua) Modifier.fillMaxWidth().alloy().navigationBarsPadding().padding(start = 12.dp, end = 4.dp)
          else Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              stringResource(R.string.editor_position, input.row + 1, input.count, input.column + 1),
              color = if (aqua) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
              maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (aqua) Text(if (dirty) stringResource(R.string.editor_unsaved) else display(language) + " · " + document.format,
              style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          if (aqua || LocalAero.current) Controls()
          else HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.crystal(),
            colors = if (glass) FloatingToolbarDefaults.standardFloatingToolbarColors(
              toolbarContainerColor = Color.Transparent, toolbarContentColor = MaterialTheme.colorScheme.onSurface,
            ) else FloatingToolbarDefaults.standardFloatingToolbarColors(),
          ) {
            Controls()
          }
        }
      }
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding).clipToBounds(), contentAlignment = Alignment.Center) {
      when {
        document != null -> Column(
          Modifier.fillMaxSize().then(if (glass) Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(20.dp))
            .padding(vertical = 8.dp) else Modifier),
        ) {
          if (session.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
          val match = if (searching && !session.busy) find(input, field, wide) else null
          if (!searching && input.pages > 1) {
            Row(
              Modifier.fillMaxWidth().then(if (aqua) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              IconButton(modifier = Modifier.crystal(), onClick = { field?.turn(-1) }, enabled = input.page > 0 && !session.busy) {
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.player_previous))
              }
              Text(
                stringResource(R.string.viewer_page, input.page + 1, input.pages),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
              )
              IconButton(modifier = Modifier.crystal(), onClick = { field?.turn(1) }, enabled = input.page < input.pages - 1 && !session.busy) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_next))
              }
            }
          }
          BoxWithConstraints(Modifier.fillMaxSize()) {
            val sideBySide = maxWidth >= 540.dp || maxWidth >= 400.dp && maxHeight < 200.dp
            val split = Modifier.fillMaxWidth(if (sideBySide) 0.5f else 1f).fillMaxHeight(if (sideBySide) 1f else 0.5f)
            Box(if (preview) split else Modifier.fillMaxSize()) {
              Source(input, language, match, session.busy, colorful, wrap) { field = it }
            }
            if (preview) key(input.page) {
              Markdown(input, split.align(Alignment.BottomEnd))
            }
          }
        }
        session.failure == 0 -> CircularProgressIndicator()
        else -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Text(stringResource(session.failure))
          if (onSaved == null) ActionButton(onClick = ::open) { Text(stringResource(R.string.action_open_with)) }
        }
      }
    }
  }

  if (jumping) {
    var number by remember { mutableStateOf("") }
    val target = number.toIntOrNull()?.takeIf { it in 1..input.count }
    val focus = remember { FocusRequester() }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = { jumping = false },
      title = { Text(stringResource(R.string.editor_jump)) },
      text = {
        LaunchedEffect(Unit) { focus.requestFocus() }
        OutlinedTextField(
          value = number,
          onValueChange = { number = it.filter(Char::isDigit).take(7) },
          modifier = Modifier.focusRequester(focus),
          singleLine = true,
          isError = number.isNotEmpty() && target == null,
          label = { Text("1…${input.count}") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
      },
      confirmButton = {
        TextButton(
          modifier = Modifier.crystal(),
          enabled = target != null,
          onClick = {
            if (target != null) field?.jump(input.start(target - 1))
            jumping = false
          },
        ) { Text(stringResource(android.R.string.ok)) }
      },
      dismissButton = {
        TextButton(modifier = Modifier.crystal(), onClick = { jumping = false }) { Text(stringResource(R.string.rename_cancel)) }
      },
    )
  }
  if (leaving || session.conflict || (document != null && session.failure != 0)) {
    val failed = session.failure != 0
    val conflict = session.conflict
    fun cancel() {
      session.failure = 0
      session.conflict = false
      leaving = false
      afterSave = false
    }
    AlertDialog(
      modifier = Modifier.popup(AlertDialogDefaults.shape),
      containerColor = AlertDialogDefaults.containerColor.panel(),
      onDismissRequest = ::cancel,
      title = {
        Text(stringResource(when {
          failed -> R.string.editor_failed
          conflict -> R.string.editor_conflict
          else -> R.string.editor_leave
        }))
      },
      text = {
        Text(when {
          failed -> stringResource(session.failure)
          conflict -> stringResource(R.string.editor_changed)
          else -> file.name
        })
      },
      confirmButton = {
        if (failed) {
          TextButton(modifier = Modifier.crystal(), onClick = ::cancel) { Text(stringResource(android.R.string.ok)) }
        } else {
          ActionButton(onClick = {
            if (leaving) afterSave = true
            leaving = false
            session.save(copy = conflict)
          }) {
            Text(stringResource(if (conflict) R.string.editor_copy else R.string.editor_save))
          }
        }
      },
      dismissButton = {
        if (!failed) {
          TextButton(modifier = Modifier.crystal(), onClick = ::cancel) { Text(stringResource(R.string.rename_cancel)) }
          if (leaving) {
            TextButton(modifier = Modifier.crystal(), onClick = onBack) { Text(stringResource(R.string.editor_discard)) }
          }
        }
      },
    )
  }
}

@Composable
private fun display(language: SyntaxLanguage?): String = when (language) {
  null -> stringResource(R.string.editor_plain)
  SyntaxLanguage.DEFAULT -> stringResource(R.string.editor_generic)
  SyntaxLanguage.CPP -> "C++"
  SyntaxLanguage.CSHARP -> "C#"
  SyntaxLanguage.COFFEESCRIPT -> "CoffeeScript"
  SyntaxLanguage.JAVASCRIPT -> "JavaScript"
  SyntaxLanguage.TYPESCRIPT -> "TypeScript"
  SyntaxLanguage.PHP -> "PHP"
  else -> language.name.lowercase().replaceFirstChar { it.uppercase() }
}

@Composable
private fun find(input: Draft, field: CodeField?, wide: Boolean): TextRange? {
  val context = LocalContext.current
  var query by remember { mutableStateOf("") }
  var replacement by remember { mutableStateOf("") }
  var expanded by remember { mutableStateOf(false) }
  var index by remember(query) { mutableIntStateOf(0) }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val scope = rememberCoroutineScope()
  val version = input.revision
  val needle = query
  val hits = key(input, version, needle) {
    produceState(IntArray(0)) {
      if (needle.isEmpty()) return@produceState
      if (input.pages > 1) delay(150)
      val text = input.text()
      value = withContext(Dispatchers.Default) {
        var entries = IntArray(64)
        var size = 0
        var at = text.indexOf(needle, ignoreCase = true)
        while (at >= 0) {
          ensureActive()
          if (size == entries.size) entries = entries.copyOf(size * 2)
          entries[size++] = at
          at = text.indexOf(needle, at + needle.length, ignoreCase = true)
        }
        entries.copyOf(size)
      }
    }.value
  }
  val current = if (hits.isEmpty()) 0 else index % hits.size
  val match = hits.getOrNull(current)?.let { TextRange(it, it + query.length) }

  fun replace(all: Boolean) {
    if (match == null || field == null || input.revision != version) return
    val text = input.text()
    val count = if (all) hits.size else 1
    val substitute = replacement.normalized()
    if (text.length + (substitute.length - needle.length).toLong() * count > limit) {
      Toast.makeText(context, R.string.editor_limit, Toast.LENGTH_LONG).show()
      return
    }
    if (!all) field.replace(match.start, match.length, substitute)
    else scope.launch {
      val updated = withContext(Dispatchers.Default) { text.replace(needle, substitute, ignoreCase = true) }
      if (input.revision == version && field.isEnabled) field.replace(0, text.length, updated)
    }
  }

  @Composable
  fun All() {
    ActionMenu(expanded, { expanded = false }) {
      DropdownMenuItem(text = { Text(stringResource(R.string.editor_all)) },
        onClick = { expanded = false; replace(true) })
    }
  }

  val aqua = LocalAqua.current
  val search = if (aqua) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier
  FlowRow(Modifier.fillMaxWidth().then(search).padding(horizontal = 12.dp, vertical = 4.dp), maxItemsInEachRow = if (wide) 2 else 1) {
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.weight(1f).focusRequester(focus),
        singleLine = true,
        label = { Text(stringResource(R.string.search)) },
        suffix = {
          if (query.isNotEmpty()) {
            Text(if (match == null) "0" else "${current + 1}/${hits.size}", style = MaterialTheme.typography.labelSmall)
          }
        },
      )
      IconButton(modifier = Modifier.crystal(), enabled = match != null, onClick = { index = (current + hits.size - 1) % hits.size }) {
        Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.editor_previous))
      }
      IconButton(modifier = Modifier.crystal(), enabled = match != null, onClick = { index = (current + 1) % hits.size }) {
        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.editor_next))
      }
    }
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(
        value = replacement,
        onValueChange = { replacement = it },
        modifier = Modifier.weight(1f),
        singleLine = true,
        label = { Text(stringResource(R.string.editor_replacement), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      )
      if (aqua) {
        AquaTool(R.string.editor_replace, { replace(false) }, enabled = match != null) {
          Icon(Icons.Rounded.FindReplace, null)
        }
        Box {
          AquaTool(R.string.more_options, { expanded = true }, enabled = match != null) {
            Icon(Icons.Rounded.KeyboardArrowDown, null)
          }
          All()
        }
      } else SplitButtonLayout(
        modifier = Modifier.padding(start = 8.dp).crystal(selected = match != null),
        leadingButton = {
          SplitButtonDefaults.LeadingButton(colors = actionColors(), enabled = match != null, onClick = { replace(false) }) {
            Icon(Icons.Rounded.FindReplace, stringResource(R.string.editor_replace))
          }
        },
        trailingButton = {
          Box {
            SplitButtonDefaults.TrailingButton(colors = actionColors(), enabled = match != null, onClick = { expanded = true }) {
              Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.more_options))
            }
            All()
          }
        },
      )
    }
  }
  return match
}

@Composable
internal fun CodePreview(name: String, text: String) {
  val context = LocalContext.current
  val colorful = remember { SettingsStore.get(context).syntaxColors }
  val input = remember(text) { Draft(text) }
  val language = languages[name.substringAfterLast('.').lowercase()]
  Source(input, language, null, false, colorful, true)
}

@Composable
private fun Source(
  input: Draft,
  language: SyntaxLanguage?,
  match: TextRange?,
  busy: Boolean,
  colorful: Boolean,
  wrap: Boolean,
  attach: ((CodeField?) -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  key(input) {
    AndroidView(
      factory = { context -> CodeField(context, input, preview = attach == null).also { attach?.invoke(it) } },
      modifier = Modifier.fillMaxSize().padding(top = 8.dp, bottom = 8.dp, end = 12.dp).clipToBounds(),
      update = { it.configure(language, colors, colorful, wrap, match, busy, aqua) },
      onRelease = {
        it.release()
        attach?.invoke(null)
      },
    )
  }
}
