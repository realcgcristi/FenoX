package com.local.filemanager.ui.editor

import android.graphics.Paint
import android.graphics.Typeface
import android.system.Os
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import com.local.filemanager.ui.theme.ActionButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import com.local.filemanager.ui.theme.ActionMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.CodeStructure
import dev.snipme.highlights.model.PhraseLocation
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val limit = 256 * 1024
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

private val plain = "txt text log md markdown csv tsv srt vtt rst env cfg gitignore".split(' ')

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

private val newlines = InputTransformation {
  if ('\r' in asCharSequence()) {
    val cursor = asCharSequence().subSequence(0, selection.end).toString().normalized().length
    replace(0, length, toString().normalized())
    selection = TextRange(cursor)
  }
}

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
  private val endings: List<String>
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
    endings = Regex("\\r\\n?|\\n").findAll(raw).map { it.value }.toList()
    text = raw.normalized()
    val eol = endings.distinct().joinToString("/") {
      when (it) {
        "\r\n" -> "CRLF"
        "\r" -> "CR"
        else -> "LF"
      }
    }.ifEmpty { "LF" }
    format = "${charset.name()} · $eol"
  }

  fun write(value: String, copy: Boolean): Document {
    if (value.length > limit) throw TooLarge()
    val lines = value.split('\n')
    val shift = lines.lastIndex - endings.size
    val suffix = if (shift == 0) 0 else value.commonSuffixWith(text).count { it == '\n' }
    val raw = buildString {
      lines.forEachIndexed { index, line ->
        if (index > 0) {
          val original = if (index > lines.lastIndex - suffix) index - shift else index
          append(endings.getOrNull(original - 1) ?: endings.lastOrNull() ?: "\n")
        }
        append(line)
      }
    }
    val encoded = charset.newEncoder().encode(CharBuffer.wrap(raw))
    val updated = bytes.copyOf(prefix + encoded.remaining())
    encoded.get(updated, prefix, encoded.remaining())
    if (updated.size > limit) throw TooLarge()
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
  var input by mutableStateOf(TextFieldState())
  var failure by mutableIntStateOf(0)
  var busy by mutableStateOf(false)
  var conflict by mutableStateOf(false)
  var saved by mutableStateOf<File?>(null)

  init {
    viewModelScope.launch {
      try {
        val source = withContext(Dispatchers.IO) { Document(original, original.bytes()) }
        input = TextFieldState(source.text, TextRange.Zero)
        document = source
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
    if (busy) return
    val value = input.text.toString()
    busy = true
    conflict = false
    viewModelScope.launch {
      try {
        val updated = withContext(Dispatchers.IO) { source.write(value, copy) }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Editor(path: String, onBack: () -> Unit) {
  val session: Session = viewModel(key = path) { Session(File(path)) }
  val resources = LocalResources.current
  val context = LocalContext.current
  val document = session.document
  val file = document?.file ?: session.original
  val input = session.input
  val text = input.text.toString()
  val dirty = document != null && text != document.text
  val undo = input.undoState
  val prefs = remember { SettingsStore.get(context) }
  var colorful by remember { mutableStateOf(prefs.syntaxColors) }
  var language by rememberSaveable(path) { mutableStateOf(languages[file.extension.lowercase()]) }
  var wrap by rememberSaveable(path) { mutableStateOf(language == null) }
  var options by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  var jumping by remember { mutableStateOf(false) }
  var searching by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  var afterSave by remember { mutableStateOf(false) }
  val starts = remember(text) { text.offsets() }
  val caret = input.selection.end
  val line = starts.binarySearch(caret).let { if (it < 0) -it - 2 else it }

  fun back() {
    when {
      session.busy -> return
      searching -> searching = false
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

  BackHandler { back() }
  LaunchedEffect(session.saved) {
    val saved = session.saved ?: return@LaunchedEffect
    FileRepository(context).notifyFilesChanged(listOf(saved.path))
    Toast.makeText(context, resources.getString(R.string.editor_saved, saved.name), Toast.LENGTH_SHORT).show()
    session.saved = null
    if (afterSave && !dirty) onBack()
  }

  val glass = LocalGlass.current
  Scaffold(
    modifier = Modifier.imePadding().ground(),
    containerColor = MaterialTheme.colorScheme.background.panel(),
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface.panel()),
        title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        subtitle = {
          if (document != null) {
            val label = if (dirty) stringResource(R.string.editor_unsaved) else display(language) + " · " + document.format
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        },
        navigationIcon = {
          IconButton(modifier = Modifier.crystal(), onClick = ::back, enabled = !session.busy) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          if (document != null) {
            IconButton(modifier = Modifier.crystal(), onClick = { searching = !searching }, enabled = !session.busy) {
              if (searching) Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
              else Icon(Icons.Rounded.Search, stringResource(R.string.search))
            }
            FilledIconButton(
              onClick = { session.save() }, enabled = dirty && !session.busy,
              modifier = Modifier.crystal(selected = dirty && !session.busy),
              colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Unspecified.panel()),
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
        },
      )
    },
    bottomBar = {
      if (document != null && !searching) {
        Row(
          Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            stringResource(R.string.editor_position, line + 1, starts.size, caret - starts[line] + 1),
            Modifier.weight(1f).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          )
          HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.crystal(),
            colors = if (glass) FloatingToolbarDefaults.standardFloatingToolbarColors(
              toolbarContainerColor = Color.Transparent, toolbarContentColor = MaterialTheme.colorScheme.onSurface,
            ) else FloatingToolbarDefaults.standardFloatingToolbarColors(),
          ) {
            IconButton(onClick = undo::undo, enabled = undo.canUndo && !session.busy) {
              Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.editor_undo))
            }
            IconButton(onClick = undo::redo, enabled = undo.canRedo && !session.busy) {
              Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.editor_redo))
            }
            IconButton(onClick = ::open, enabled = !dirty && !session.busy) {
              Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.action_open_with))
            }
          }
        }
      }
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
      when {
        document != null -> Column(
          Modifier.fillMaxSize().then(if (glass) Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(20.dp))
            .padding(vertical = 8.dp) else Modifier),
        ) {
          if (session.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
          val match = if (searching && !session.busy) Find(input) else null
          Source(input, language, starts, line, match, session.busy, colorful, wrap)
        }
        session.failure == 0 -> CircularProgressIndicator()
        else -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Text(stringResource(session.failure))
          ActionButton(onClick = ::open) { Text(stringResource(R.string.action_open_with)) }
        }
      }
    }
  }

  if (jumping) {
    var number by remember { mutableStateOf("") }
    val target = number.toIntOrNull()?.takeIf { it in 1..starts.size }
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
          label = { Text("1…${starts.size}") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
      },
      confirmButton = {
        TextButton(
          modifier = Modifier.crystal(),
          enabled = target != null,
          onClick = {
            if (target != null) input.edit { selection = TextRange(starts[target - 1]) }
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
private fun Find(input: TextFieldState): TextRange? {
  val context = LocalContext.current
  var query by remember { mutableStateOf("") }
  var replacement by remember { mutableStateOf("") }
  var expanded by remember { mutableStateOf(false) }
  var index by remember(query) { mutableIntStateOf(0) }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val text = input.text.toString()
  val hits = remember(text, query) {
    buildList {
      if (query.isEmpty()) return@buildList
      var at = text.indexOf(query, ignoreCase = true)
      while (at >= 0) {
        add(at)
        at = text.indexOf(query, at + query.length, ignoreCase = true)
      }
    }
  }
  val current = if (hits.isEmpty()) 0 else index % hits.size
  val match = hits.getOrNull(current)?.let { TextRange(it, it + query.length) }

  fun replace(all: Boolean) {
    if (match == null) return
    val count = if (all) hits.size else 1
    if (text.length + (replacement.length - query.length).toLong() * count > limit) {
      Toast.makeText(context, R.string.editor_limit, Toast.LENGTH_LONG).show()
      return
    }
    input.edit {
      if (all) replace(0, length, text.replace(query, replacement, ignoreCase = true))
      else replace(match.start, match.end, replacement)
    }
  }

  Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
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
    Row(verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(
        value = replacement,
        onValueChange = { replacement = it },
        modifier = Modifier.weight(1f),
        singleLine = true,
        label = { Text(stringResource(R.string.editor_replacement), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      )
      SplitButtonLayout(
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
            ActionMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_all)) },
                onClick = {
                  expanded = false
                  replace(true)
                },
              )
            }
          }
        },
      )
    }
  }
  return match
}

private fun String.offsets(): IntArray {
  var offset = 0
  return IntArray(1 + count { it == '\n' }) { index ->
    if (index > 0) offset = indexOf('\n', offset) + 1
    offset
  }
}

@Composable
internal fun CodePreview(name: String, text: String) {
  val context = LocalContext.current
  val colorful = remember { SettingsStore.get(context).syntaxColors }
  val input = remember(text) { TextFieldState(text, TextRange.Zero) }
  val starts = remember(text) { text.offsets() }
  val language = languages[name.substringAfterLast('.').lowercase()]
  Source(input, language, starts, 0, null, readOnly = true, colorful = colorful, wrap = true)
}

@Composable
private fun Source(
  input: TextFieldState,
  language: SyntaxLanguage?,
  starts: IntArray,
  line: Int,
  match: TextRange?,
  readOnly: Boolean,
  colorful: Boolean,
  wrap: Boolean,
) {
  val colors = MaterialTheme.colorScheme
  val text = input.text.toString()
  val scroll = rememberScrollState()
  val horizontal = rememberScrollState()
  var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
  val page by remember {
    derivedStateOf {
      val result = layout ?: return@derivedStateOf 0
      result.getLineStart(result.getLineForVerticalPosition(scroll.value.toFloat())) / 4096
    }
  }
  val origin = ((page - 1) * 4096).coerceIn(0, text.length)
  val window = remember(text, origin) { text.substring(origin, minOf(origin + 12288, text.length)) }
  val syntax by produceState<Pair<String, CodeStructure>?>(null, window, language) {
    value = null
    if (language != null) {
      delay(80)
      value = withContext(Dispatchers.Default) {
        runCatching { window to Highlights.Builder().code(window).language(language).build().getCodeStructure() }.getOrNull()
      }
    }
  }
  val tokens = syntax?.takeIf { it.first == window }?.second
  val transform = remember(tokens, origin, colors, colorful, match) {
    val dark = colors.surface.luminance() < 0.5f
    fun ink(day: Long, night: Long, mono: Color = colors.onSurface): Color =
      if (!colorful) mono else Color(if (dark) night else day)
    OutputTransformation {
      fun style(ranges: Set<PhraseLocation>, span: SpanStyle) {
        for (range in ranges) {
          val start = origin + range.start
          val end = origin + range.end
          if (start >= 0 && end <= length && end > start) addStyle(span, start, end)
        }
      }
      if (tokens != null) {
        val emphasis = SpanStyle(color = ink(0xFF5530A5, 0xFFCAB4FF), fontWeight = FontWeight.Bold)
        val comment = SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic)
        style(tokens.keywords, emphasis)
        style(tokens.annotations, SpanStyle(color = ink(0xFF075DA6, 0xFF98D3FF), fontWeight = FontWeight.Bold))
        style(tokens.literals, SpanStyle(color = ink(0xFF963C06, 0xFFFFB784, colors.onSurfaceVariant), fontWeight = FontWeight.Bold))
        style(tokens.strings, SpanStyle(
          background = if (colorful) Color.Transparent else colors.surfaceContainerHigh,
          color = ink(0xFF01644D, 0xFF76DAB8, colors.onSurfaceVariant),
        ))
        style(tokens.comments, comment)
        style(tokens.multilineComments, comment)
      }
      if (match != null && match.end <= length) {
        addStyle(SpanStyle(color = colors.inverseOnSurface, background = colors.inverseSurface), match.start, match.end)
      }
    }
  }

  LaunchedEffect(match, input.selection, wrap) {
    val result = layout ?: return@LaunchedEffect
    val position = match?.start ?: input.selection.end
    if (position <= result.layoutInput.text.length) {
      val cursor = result.getCursorRect(position)
      if (match != null || cursor.top < scroll.value || cursor.bottom > scroll.value + scroll.viewportSize) {
        scroll.scrollTo((cursor.top.toInt() - scroll.viewportSize / 3).coerceAtLeast(0))
      }
    }
  }
  LaunchedEffect(match, input.selection, layout) {
    val result = layout ?: return@LaunchedEffect
    if (wrap || horizontal.viewportSize <= 0) return@LaunchedEffect
    val position = match?.start ?: input.selection.end
    if (position > result.layoutInput.text.length) return@LaunchedEffect
    val x = result.getCursorRect(position).left.toInt()
    val margin = horizontal.viewportSize / 8
    if (x < horizontal.value || x > horizontal.value + horizontal.viewportSize - margin) {
      horizontal.scrollTo((x - horizontal.viewportSize / 2).coerceAtLeast(0))
    }
  }
  Row(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 8.dp, end = 12.dp)) {
    Numbers(starts, line, layout, scroll)
    BasicTextField(
      state = input,
      readOnly = readOnly,
      inputTransformation = newlines,
      modifier = Modifier.weight(1f).fillMaxHeight()
        .then(if (wrap) Modifier else Modifier.horizontalScroll(horizontal)),
      textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = colors.onSurface,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
      ),
      keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
      cursorBrush = SolidColor(colors.primary),
      scrollState = scroll,
      onTextLayout = { layout = it() },
      outputTransformation = transform,
    )
  }
}

@Composable
private fun Numbers(starts: IntArray, current: Int, layout: TextLayoutResult?, scroll: ScrollState) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val paint = remember(density) {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = Typeface.MONOSPACE
      textAlign = Paint.Align.RIGHT
      textSize = with(density) { 12.sp.toPx() }
    }
  }
  val width = with(density) { paint.measureText(starts.size.toString()).toDp() + 28.dp }
  Canvas(Modifier.width(width).fillMaxHeight()) {
    if (layout == null) return@Canvas
    val top = scroll.value.toFloat()
    val first = layout.getLineStart(layout.getLineForVerticalPosition(top))
    var index = starts.binarySearch(first).let { if (it < 0) -it - 1 else it }
    while (index < starts.size && starts[index] <= layout.layoutInput.text.length) {
      val row = layout.getLineForOffset(starts[index])
      val y = layout.getLineBaseline(row) - top
      if (y > size.height) break
      paint.color = (if (index == current) colors.onSurface else colors.onSurfaceVariant).toArgb()
      paint.isFakeBoldText = index == current
      drawContext.canvas.nativeCanvas.drawText((index + 1).toString(), size.width - 14.dp.toPx(), y, paint)
      index++
    }
  }
}
