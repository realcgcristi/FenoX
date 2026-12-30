package com.local.filemanager.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Filter
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.MainActivity
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup

@Composable
internal fun Upgrade(hasAccess: Boolean): Boolean {
  val activity = LocalContext.current as? MainActivity ?: return false
  if (!hasAccess || activity.shortcut.value != null) return false
  val prefs = remember { activity.getSharedPreferences("fm_updates", Context.MODE_PRIVATE) }
  val info = remember { activity.packageManager.getPackageInfo(activity.packageName, 0) }
  val version = info.versionName.orEmpty()
  var show by rememberSaveable(version) {
    mutableStateOf(info.lastUpdateTime > info.firstInstallTime && prefs.getString("seen", null) != version)
  }
  LaunchedEffect(version) {
    if (prefs.getString("seen", null) != version) prefs.edit().putString("seen", version).apply()
  }
  if (show) WhatsNew(version) { show = false }
  return show
}

@Composable
internal fun WhatsNew(version: String, close: () -> Unit) {
  val notes = remember {
    listOf(
      Icons.AutoMirrored.Rounded.Undo to R.string.new_undo,
      Icons.Rounded.DriveFileMove to R.string.new_smart,
      Icons.Rounded.Filter to R.string.new_similar,
      Icons.Rounded.DocumentScanner to R.string.new_ocr,
      Icons.Rounded.Sell to R.string.new_tags,
      Icons.Rounded.TouchApp to R.string.new_shortcuts,
      Icons.Rounded.Downloading to R.string.new_updates,
    )
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.app_name) + " " + version, style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.whats_new))
      }
    },
    text = {
      Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        for ((icon, note) in notes) {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.padding(top = 2.dp))
            Text(stringResource(note), style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    },
    confirmButton = {
      ActionButton(close) { Text(stringResource(R.string.review_done)) }
    },
  )
}
