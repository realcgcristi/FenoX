package com.local.filemanager.ui.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.theme.crystal
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal suspend fun calculate(file: File, algorithms: List<String> = listOf("SHA-256", "SHA-512", "SHA-1", "MD5"),
  report: (Float) -> Unit): Map<String, String> {
  val job = currentCoroutineContext()
  val original = file.snapshot()
  val hashes = algorithms.associateWith { MessageDigest.getInstance(it) }
  val buffer = ByteArray(128 * 1024)
  var next = 0L
  file.inputStream().use { input ->
    var count = 0L
    while (count < original.bytes) {
      job.ensureActive()
      val read = input.read(buffer, 0, minOf(buffer.size.toLong(), original.bytes - count).toInt())
      check(read > 0)
      hashes.values.forEach { it.update(buffer, 0, read) }
      count += read
      val now = SystemClock.elapsedRealtime()
      if (now >= next) {
        report(count.toFloat() / original.bytes)
        next = now + 100
      }
    }
    check(input.read() == -1 && original.matches())
  }
  return hashes.mapValues { it.value.digest().toHexString() }
}

@Composable
fun Checksums(path: String, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
  val file = remember(path) { File(path) }
  if (remember(file) { file.isDirectory }) {
    FolderChecksums(file, onDismiss)
    return
  }
  var attempt by remember(path) { mutableIntStateOf(0) }
  var progress by remember(path, attempt) { mutableFloatStateOf(0f) }
  var result by remember(path, attempt) { mutableStateOf<Result<Map<String, String>>?>(null) }
  var expected by rememberSaveable(path) { mutableStateOf("") }
  var copied by remember(path) { mutableStateOf<String?>(null) }
  LaunchedEffect(file, attempt) {
    result = withContext(Dispatchers.IO) { runCatching { calculate(file) { progress = it } } }
  }
  LaunchedEffect(copied) {
    if (copied != null) {
      delay(1800)
      copied = null
    }
  }

  BrowserSheet(stringResource(R.string.checksums), onDismiss) {
    Detail(file.name)
    val hashes = result?.getOrNull()
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)
    OutlinedTextField(
      value = expected,
      onValueChange = { expected = it.take(4096) },
      modifier = Modifier.fillMaxWidth(),
      label = { Text(stringResource(R.string.checksum_expected)) },
      textStyle = style,
      maxLines = 4,
      shape = RoundedCornerShape(18.dp),
      trailingIcon = {
        IconButton(onClick = {
          clipboard?.primaryClip?.getItemAt(0)?.text?.let { expected = it.take(4096).toString().trim() }
        }) { Icon(Icons.Rounded.ContentPaste, stringResource(android.R.string.paste)) }
      },
    )
    when {
      result == null -> {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        Detail("${(progress * 100).toInt()}%")
      }
      hashes == null -> Text(stringResource(R.string.editor_read), Modifier.padding(12.dp))
      else -> {
        val token = expected.trim().substringBefore(' ').substringBefore('\t')
        val match = hashes.entries.firstOrNull { it.value.equals(token, ignoreCase = true) }?.key
        if (expected.isNotBlank()) {
          val color = if (match != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
          Row(
            Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(if (match != null) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, tint = color)
            val label = if (match != null) stringResource(R.string.checksum_match) + "  ·  $match"
              else stringResource(R.string.checksum_mismatch)
            Text(label, color = color, style = MaterialTheme.typography.labelLarge)
          }
        }
        hashes.entries.forEachIndexed { index, (name, value) ->
          val stripe = if (LocalAqua.current && index % 2 == 1) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
            else Modifier
          Row(
            Modifier.fillMaxWidth().then(stripe).crystal(RoundedCornerShape(18.dp))
              .padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(name, style = MaterialTheme.typography.titleSmall)
              SelectionContainer { Text(value, style = style) }
            }
            IconButton(onClick = {
              clipboard?.setPrimaryClip(ClipData.newPlainText(name, value))
              copied = name
            }) {
              Icon(if (copied == name) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                stringResource(R.string.action_copy) + " " + name)
            }
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
      if (result != null) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.refresh)) }
      if (!LocalAqua.current) TextButton(onClick = onDismiss) {
        Text(stringResource(if (result == null) R.string.rename_cancel else R.string.properties_close))
      }
    }
  }
}
