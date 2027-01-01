package com.local.filemanager.ui.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ToolButton

@Composable
internal fun Inspect(title: String, subtitle: String, back: () -> Unit, refresh: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  Dialog(back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    BackHandler(onBack = back)
    Surface(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
          ToolButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up)) }
          Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
          }
          ToolButton(refresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh)) }
        }
        content()
      }
    }
  }
}

@Composable
internal fun <T : Any> Inspection(result: Result<T>?, content: @Composable (T) -> Unit) {
  when {
    result == null -> LoadingBar(Modifier.fillMaxWidth())
    result.isFailure -> Text(stringResource(R.string.editor_read), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
    else -> content(result.getOrThrow())
  }
}
