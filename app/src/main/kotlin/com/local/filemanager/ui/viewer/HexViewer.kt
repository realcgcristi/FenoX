package com.local.filemanager.ui.viewer

import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.alloy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tag
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val block = 1024L
private const val digits = "0123456789ABCDEF"

private class Page(val first: Long, val size: Long, val bytes: ByteArray)

private fun load(file: File, first: Long): Page {
  val item = file.snapshot()
  require(first == 0L || first in 0L until item.bytes)
  val bytes = ByteArray(minOf(block, item.bytes - first).toInt())
  RandomAccessFile(file, "r").use { input ->
    input.seek(first)
    input.readFully(bytes)
    check(input.length() == item.bytes && item.matches())
  }
  return Page(first, item.bytes, bytes)
}

@Composable
fun HexViewer(path: String, onBack: () -> Unit) {
  val file = remember(path) { File(path) }
  var offset by rememberSaveable(path) { mutableLongStateOf(0L) }
  var edit by remember(path) { mutableStateOf(false) }
  if (edit) HexEdit(file, offset) { edit = false }
  var jump by remember(path) { mutableStateOf(false) }
  var revision by remember(path) { mutableIntStateOf(0) }
  val first = offset / block * block
  var result by remember(path, first, revision) { mutableStateOf<Result<Page>?>(null) }
  LaunchedEffect(file, first, revision) {
    result = withContext(Dispatchers.IO) { runCatching { load(file, first) } }
  }
  val page = result?.getOrNull()
  val last = (page?.size ?: 0L) - 1
  val back = first > 0
  val forward = last - first >= block
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  Column(
    Modifier.fillMaxSize().ground().windowInsetsPadding(WindowInsets.safeDrawing)
      .onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown || page == null) return@onPreviewKeyEvent false
        when {
          it.isCtrlPressed && it.key == Key.G && last >= 0 -> jump = true
          it.key == Key.PageUp && back -> offset = first - block
          it.key == Key.PageDown && forward -> offset = first + block
          else -> return@onPreviewKeyEvent false
        }
        true
      }.focusRequester(focus).focusable(),
  ) {
    val aqua = LocalAqua.current
    if (aqua) AquaTitle(file.name)
    Row(Modifier.fillMaxWidth().then(if (aqua) Modifier.alloy() else Modifier.padding(8.dp)), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack, modifier = Modifier.crystal()) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.player_back))
      }
      Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
        if (!aqua) Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        val label = stringResource(R.string.hex_viewer)
        Text(if (page == null) label else "$label  ·  ${formatSize(page.size)}", style = MaterialTheme.typography.bodySmall)
      }
      IconButton(onClick = { edit = true }, enabled = page != null, modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.Edit, stringResource(R.string.hex_insert))
      }
      IconButton(onClick = { jump = true }, enabled = last >= 0, modifier = Modifier.crystal()) {
        Icon(Icons.Rounded.Tag, stringResource(R.string.hex_offset))
      }
    }
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      when {
        result == null -> CircularProgressIndicator()
        page == null -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
          Text(stringResource(R.string.editor_read))
          TextButton(onClick = { offset = 0L; revision++ }) { Text(stringResource(R.string.refresh)) }
        }
        page.size == 0L -> Text(stringResource(R.string.quick_empty))
        else -> Bytes(page, offset)
      }
    }
    if (page != null && page.size > 0) {
      val shape = RoundedCornerShape(if (aqua) 0.dp else 32.dp)
      Surface(
        modifier = if (aqua) Modifier.alloy() else Modifier.padding(12.dp).crystal(shape),
        color = if (aqua) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer.panel(), shape = shape,
      ) {
        Row(
          Modifier.fillMaxWidth().padding(4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = { offset = first - block }, enabled = back) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
          }
          TextButton(onClick = { jump = true }, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.viewer_page, first / block + 1, last / block + 1))
          }
          IconButton(onClick = { offset = first + block }, enabled = forward) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
          }
        }
      }
      if (jump) Jump(last, { jump = false }) {
        offset = it
        revision++
        jump = false
      }
    }
  }
}

@Composable
private fun Jump(last: Long, dismiss: () -> Unit, go: (Long) -> Unit) {
  var text by rememberSaveable { mutableStateOf("") }
  val token = text.trim().lowercase()
  val value = if (token.startsWith("0x") || token.any { it in 'a'..'f' }) {
    token.removePrefix("0x").toLongOrNull(16)
  } else token.toLongOrNull()
  val target = value?.takeIf { it in 0L..last }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(stringResource(R.string.hex_offset)) },
    text = {
      val focus = remember { FocusRequester() }
      LaunchedEffect(Unit) { focus.requestFocus() }
      OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(24) },
        modifier = Modifier.focusRequester(focus),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
        supportingText = { Text("0 … $last   ·   0x0 … 0x${last.toString(16).uppercase()}") },
        isError = text.isNotEmpty() && target == null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { target?.let(go) }),
      )
    },
    confirmButton = {
      TextButton(onClick = { target?.let(go) }, enabled = target != null) { Text(stringResource(R.string.rename_confirm)) }
    },
    dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.rename_cancel)) } },
  )
}

@Composable
private fun Bytes(page: Page, offset: Long) {
  val style = MaterialTheme.typography.bodySmall.copy(
    fontFamily = FontFamily.Monospace, letterSpacing = 0.sp, lineHeight = 24.sp, textDirection = TextDirection.Ltr,
  )
  val colors = MaterialTheme.colorScheme
  val selected = SpanStyle(color = colors.onPrimary, background = colors.primary)
  val muted = SpanStyle(color = colors.onSurfaceVariant)
  val width = maxOf(8, (page.size - 1).toString(16).length)
  val measurer = rememberTextMeasurer()
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
      val available = constraints.maxWidth / measurer.measure("0", style).size.width.coerceAtLeast(1)
      val columns = listOf(32, 16, 8, 4).firstOrNull { width + 3 + it * 4 <= available } ?: 4
      val list = rememberLazyListState()
      val position = (offset - page.first).toInt()
      LaunchedEffect(page, columns) { list.scrollToItem(position / columns) }
      Column(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        val header = (0 until columns).joinToString(" ") { it.toString(16).uppercase().padStart(2, '0') }
        Text("0x".padEnd(width + 2) + header + "  ASCII", style = style, color = colors.onSurfaceVariant)
        HorizontalDivider()
        SelectionContainer {
          LazyColumn(state = list) {
            items((page.bytes.size + columns - 1) / columns) { index ->
              val start = index * columns
              val end = start + columns
              val line = buildAnnotatedString {
                withStyle(muted) { append((page.first + start).toString(16).uppercase().padStart(width, '0') + "  ") }
                for (i in start until end) {
                  if (i < page.bytes.size) {
                    val byte = page.bytes[i].toInt() and 255
                    if (i == position) pushStyle(selected)
                    append(digits[byte shr 4])
                    append(digits[byte and 15])
                    if (i == position) pop()
                  } else append("  ")
                  append(' ')
                }
                append(' ')
                for (i in start until minOf(end, page.bytes.size)) {
                  val byte = page.bytes[i].toInt()
                  withStyle(if (i == position) selected else muted) { append(if (byte in 32..126) byte.toChar() else '.') }
                }
              }
              val stripe = if (index % 2 == 1 && LocalAqua.current) Modifier.background(colors.surfaceContainerLow) else Modifier
              Text(line, stripe, style = style, softWrap = false)
            }
          }
        }
      }
    }
  }
}
