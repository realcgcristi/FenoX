package com.local.filemanager.ui.editor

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
import androidx.compose.runtime.SideEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.LocalConsole
import dev.snipme.highlights.model.SyntaxLanguage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val limit = 4 * 1024 * 1024
internal val languages = buildMap<String, SyntaxLanguage> {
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
  runCatching { excerpt(file) }.isSuccess
}

@Composable
fun Editor(path: String, onBack: () -> Unit, line: Int = 0) = Workspace(path, line, onBack)

@Composable
fun Editor(path: String, onSaved: ((File) -> Unit)?, onBack: () -> Unit, line: Int = 0) {
  val resources = LocalResources.current
  val context = LocalContext.current
  val session: Session = viewModel(key = path) {
    val local = onSaved == null && !path.startsWith(context.cacheDir.path + "/")
    Session(File(path), if (local) File(context.noBackupFilesDir, "editor") else null)
  }
  val pane = LocalPane.current
  val splitEditor = pane?.split == true
  if (pane != null) SideEffect { pane.sheet.session = session }
  LaunchedEffect(session) { session.load(line) }
  LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { session.flush() }
  val document = session.document
  val file = document?.file ?: session.original
  val input = session.input ?: remember(session) { Draft("") }
  val dirty = session.dirty || session.pending
  var field by remember(input) { mutableStateOf<CodeField?>(null) }
  val prefs = remember { SettingsStore.get(context) }
  var colorful by remember { mutableStateOf(prefs.syntaxColors) }
  var language by rememberSaveable(path) { mutableStateOf(languages[file.extension.lowercase()]) }
  var wrap by rememberSaveable(path) { mutableStateOf(language == null) }
  var preview by rememberSaveable(path) { mutableStateOf(false) }
  var minimap by rememberSaveable(path) { mutableStateOf(false) }
  val canPreview = file.extension.lowercase() in markdown
  var options by remember { mutableStateOf(false) }
  val filer = LocalConsole.current == Style.Risc && session.local
  var drawers by remember { mutableStateOf(false) }
  if (drawers) RiscSave(session, file, pane) { drawers = false }
  var picking by remember { mutableStateOf(false) }
  var formatting by remember { mutableStateOf(false) }
  var reopening by remember { mutableStateOf(false) }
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
      session.staged && session.recovery == null -> session.leave(false, onBack)
      else -> onBack()
    }
  }

  fun open() {
    val intent = FileSharing.buildOpenIntent(context, file)
    if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
      Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show()
    }
  }

  LaunchedEffect(pane?.sheet?.requested) {
    if (pane?.sheet?.requested == true) {
      pane.sheet.requested = false
      back()
    }
  }
  if (session.large) {
    Logs(file, line, onBack, ::open)
    return
  }

  BackHandler(enabled = (pane == null || pane.book.active == pane.sheet) &&
    (session.busy || searching || preview || dirty || session.staged)) { back() }
  LaunchedEffect(session.saved) {
    val saved = session.saved ?: return@LaunchedEffect
    session.saved = null
    if (onSaved != null) {
      afterSave = false
      session.pending = true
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
  val wide = !splitEditor && window.width >= with(density) { 540.dp.roundToPx() }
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
        Key.M -> minimap = !minimap
        Key.L -> field?.fold()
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
              if (pane != null && session.local) DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_add)) },
                enabled = !pane.book.full,
                onClick = {
                  options = false
                  pane.book.picking = true
                },
              )
              if (language != null) DropdownMenuItem(
                text = { Text(stringResource(if (field?.collapsed == true) R.string.editor_unfold else R.string.editor_fold)) },
                enabled = field?.foldable == true || field?.collapsed == true,
                onClick = {
                  options = false
                  field?.fold()
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_minimap)) },
                trailingIcon = { Checkbox(minimap, onCheckedChange = null) },
                onClick = {
                  minimap = !minimap
                  options = false
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_jump)) },
                onClick = {
                  options = false
                  searching = false
                  jumping = true
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_format)) },
                onClick = {
                  options = false
                  formatting = true
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_reopen)) },
                enabled = !dirty,
                onClick = {
                  options = false
                  reopening = true
                },
              )
              if (onSaved == null) DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_copy)) },
                onClick = {
                  options = false
                  if (filer) drawers = true else session.save(copy = true)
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
            else -> display(language) + " · " + document.label(session.output)
          }
          Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      if (splitEditor) Row(Modifier.fillMaxWidth().padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
          maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Row(Modifier.horizontalScroll(rememberScrollState()), content = commands)
      } else if (aqua) AquaHeader(file.name, ::back) {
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
      if (document != null && !searching && !compact && !splitEditor) {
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
            if (aqua) Text(if (dirty) stringResource(R.string.editor_unsaved) else display(language) + " · " + document.label(session.output),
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
          if (session.warning) Text(stringResource(R.string.editor_draft_warning), Modifier.padding(horizontal = 12.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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
            Row(if (preview) split else Modifier.fillMaxSize()) {
              Box(Modifier.weight(1f)) {
                Source(input, language, match, session.busy, colorful, wrap) { field = it }
              }
              if (minimap) Minimap(input, field, Modifier.padding(vertical = 8.dp))
            }
            if (preview) key(input.page) {
              Markdown(input, split.align(Alignment.BottomEnd))
            }
          }
        }
        (session.damaged || session.recovery != null) && !session.busy -> Unit
        session.failure == 0 -> CircularProgressIndicator()
        else -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Text(stringResource(session.failure))
          if (session.failure == R.string.editor_decode) ActionButton(onClick = { reopening = true }) {
            Text(stringResource(R.string.editor_reopen))
          }
          if (onSaved == null) ActionButton(onClick = ::open) { Text(stringResource(R.string.action_open_with)) }
        }
      }
    }
  }

  if (formatting && document != null) FormatPicker(document, session.output, { formatting = false }) {
    session.output = it
    formatting = false
  }
  if (reopening) Reopen({ reopening = false }) {
    reopening = false
    session.reopen(it)
  }
  if (session.failure == 0 && !session.conflict && (session.damaged || session.recovery != null)) {
    Recover(session, onBack)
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
  if (leaving || session.conflict || ((document != null || session.damaged || session.recovery != null) && session.failure != 0)) {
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
          session.failure == R.string.editor_decode -> R.string.editor_reopen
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
            if (session.local) TextButton(modifier = Modifier.crystal(), onClick = {
              leaving = false
              session.leave(true, onBack)
            }) { Text(stringResource(R.string.editor_keep)) }
            TextButton(modifier = Modifier.crystal(), onClick = {
              leaving = false
              session.leave(false, onBack)
            }) { Text(stringResource(R.string.editor_discard)) }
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
  var flags by remember { mutableStateOf(Match()) }
  var index by remember(query, flags) { mutableIntStateOf(0) }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val scope = rememberCoroutineScope()
  val version = input.revision
  val needle = query
  var preview by remember(input, version, needle, replacement, flags) { mutableStateOf<String?>(null) }
  val criteria = flags
  val hits = key(input, version, needle, criteria) {
    produceState(IntArray(0)) {
      if (needle.isEmpty()) return@produceState
      if (input.pages > 1) delay(150)
      val text = input.text()
      value = withContext(Dispatchers.Default) {
        var entries = IntArray(64)
        var size = 0
        var at = criteria.next(text, needle, 0)
        while (at >= 0) {
          ensureActive()
          if (size == entries.size) entries = entries.copyOf(size * 2)
          entries[size++] = at
          at = criteria.next(text, needle, at + needle.length)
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
      val updated = withContext(Dispatchers.Default) {
        buildString {
          var start = 0
          for (hit in hits) {
            append(text, start, hit)
            append(substitute)
            start = hit + needle.length
          }
          append(text, start, text.length)
        }
      }
      if (input.revision == version && field.isEnabled) field.replace(0, text.length, updated)
    }
  }

  preview?.let { text ->
    PreviewChanges(text, hits, needle, replacement.normalized(), { preview = null }) {
      preview = null
      replace(true)
    }
  }

  @Composable
  fun All() {
    ActionMenu(expanded, { expanded = false }) {
      DropdownMenuItem(text = { Text(stringResource(R.string.editor_all)) },
        onClick = {
          expanded = false
          if (input.revision == version) preview = input.text()
        })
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
        trailingIcon = { Precision(flags) { flags = it } },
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
internal fun Source(
  input: Draft,
  language: SyntaxLanguage?,
  match: TextRange?,
  busy: Boolean,
  colorful: Boolean,
  wrap: Boolean,
  lineBase: Long? = 0L,
  attach: ((CodeField?) -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  val aqua = LocalAqua.current
  key(input, lineBase) {
    AndroidView(
      factory = { context -> CodeField(context, input, preview = attach == null, lineBase = lineBase).also { attach?.invoke(it) } },
      modifier = Modifier.fillMaxSize().padding(top = 8.dp, bottom = 8.dp, end = 12.dp).clipToBounds(),
      update = { it.configure(language, colors, colorful, wrap, match, busy, aqua) },
      onRelease = {
        it.release()
        attach?.invoke(null)
      },
    )
  }
}
