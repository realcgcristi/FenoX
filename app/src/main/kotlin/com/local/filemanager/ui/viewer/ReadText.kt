package com.local.filemanager.ui.viewer

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.LoadingBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.Recognition
import com.local.filemanager.ui.settings.OcrButton
import com.local.filemanager.ui.settings.currentOcr
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import kotlinx.coroutines.CancellationException

@Composable
internal fun ReadText(file: File, page: Int, close: () -> Unit) {
  val context = LocalContext.current
  val pack = currentOcr()
  var result by remember(file, page, pack) { mutableStateOf<String?>(null) }
  var failed by remember(file, page, pack) { mutableStateOf(false) }
  LaunchedEffect(file, page, pack) {
    if (pack == null) return@LaunchedEffect
    try {
      result = Recognition(context.applicationContext, pack.code).scan { read(file, page).text }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      failed = true
    }
  }
  val text = result
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(R.string.ocr_read)) },
    text = {
      Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OcrButton(pack)
        when {
          failed -> Text(stringResource(R.string.ocr_error))
          text == null -> LoadingBar(Modifier.fillMaxWidth())
          text.isBlank() -> Text(stringResource(R.string.ocr_none))
          else -> SelectionContainer { Text(text) }
        }
      }
    },
    confirmButton = {
      if (!text.isNullOrBlank()) ActionButton(onClick = {
        val clip = ClipData.newPlainText(file.name, text)
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        close()
      }) { Text(stringResource(R.string.action_copy)) }
    },
    dismissButton = {
      TextButton(onClick = close, modifier = Modifier.crystal()) { Text(stringResource(R.string.properties_close)) }
    },
  )
}
