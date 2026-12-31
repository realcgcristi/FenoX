package com.local.filemanager.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SystemUpdate
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.LoadingBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.PreferenceLine as SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.FenoXActivity
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.actionColors
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun UpdateNotice(hasAccess: Boolean, snackbar: SnackbarHostState) {
  val context = LocalContext.current
  val updater = remember { Updater.get(context) }
  val state by updater.status.collectAsStateWithLifecycle()
  val automatic by updater.automatic.collectAsStateWithLifecycle()
  var allowed by remember { mutableStateOf(updater.allowed()) }
  val permission = rememberLauncherForActivityResult(RequestPermission()) {
    allowed = it
    if (it) updater.remind()
  }
  LifecycleResumeEffect(Unit) {
    allowed = updater.allowed()
    if (allowed) updater.remind()
    onPauseOrDispose {}
  }
  LaunchedEffect(updater) { updater.start() }
  LaunchedEffect(hasAccess, automatic) {
    if (hasAccess && automatic && Build.VERSION.SDK_INT >= 33 &&
      context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
      updater.prompt()
    ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
  }
  val result = state
  if (hasAccess && automatic && !allowed && result?.release != null && result.progress == null) {
    val label = stringResource(if (result.ready) R.string.update_install else R.string.remote_download)
    val message = stringResource(R.string.updates_new, result.release.tag)
    LaunchedEffect(message, label) {
      if (snackbar.showSnackbar(message, label, withDismissAction = true) != SnackbarResult.ActionPerformed) return@LaunchedEffect
      if (result.ready) context.startActivity(Intent(context, UpdateActivity::class.java).putExtra("install", result.release.hash))
      else updater.download(manual = true)
    }
  }
}

@Composable
internal fun Updates() {
  val context = LocalContext.current
  val updater = remember { Updater.get(context) }
  val automatic by updater.automatic.collectAsStateWithLifecycle()
  val state by updater.status.collectAsStateWithLifecycle()
  var allowed by remember { mutableStateOf(updater.allowed()) }
  var open by rememberSaveable { mutableStateOf(false) }
  LifecycleResumeEffect(Unit) {
    allowed = updater.allowed()
    if (allowed) updater.remind()
    onPauseOrDispose {}
  }

  val needsPermission = automatic && !allowed
  Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    SegmentedListItem(
      modifier = Modifier.crystal(rowShape).semantics { role = Role.Switch },
      checked = automatic,
      onCheckedChange = updater::enable,
      shapes = settingShapes(0, if (needsPermission) 2 else 1),
      colors = settingsColors(),
      leadingContent = { SettingIcon(Icons.Rounded.SystemUpdate) },
      supportingContent = { Text(stringResource(R.string.update_policy)) },
      trailingContent = { SettingSwitch(automatic) },
    ) { Text(stringResource(R.string.update_auto)) }
    if (needsPermission) {
      SegmentedListItem(
        modifier = Modifier.crystal(rowShape),
        onClick = {
          val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
          } else details(context)
          runCatching { context.startActivity(intent) }.onFailure { context.startActivity(details(context)) }
        },
        shapes = settingShapes(1, 2),
        colors = settingsColors(),
        leadingContent = { SettingIcon(Icons.Rounded.Notifications) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
      ) { Text(stringResource(R.string.update_notify)) }
    }
  }
  val result = state
  val label = when {
    result?.ready == true -> stringResource(R.string.update_install) + " " + result.version
    result?.progress != null -> stringResource(R.string.remote_download) + " " + result.progress + "%"
    result?.release != null -> stringResource(R.string.updates_new, result.version.orEmpty())
    else -> stringResource(R.string.check_updates)
  }
  val button = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp)
  if (LocalMetro.current || com.local.filemanager.ui.theme.LocalAero.current || com.local.filemanager.ui.theme.LocalAqua.current) {
    ActionButton({ open = true }, button) { Text(label) }
  } else FilledTonalButton(
    onClick = { open = true },
    shapes = ButtonDefaults.shapes(),
    colors = actionColors(tonal = true),
    modifier = button.crystal(),
  ) { Text(label) }
  if (open) UpdateDialog(updater, state?.takeIf { it.ready }?.release?.hash) { open = false }
}

private fun details(context: Context) =
  Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

class UpdateActivity : FenoXActivity() {
  @Composable
  override fun Content(settings: SettingsStore) {
    UpdateDialog(Updater.get(this), intent.getStringExtra("install")) { finish() }
  }
}

@Composable
private fun UpdateDialog(updater: Updater, install: String?, close: () -> Unit) {
  val context = LocalContext.current
  val state by updater.status.collectAsStateWithLifecycle()
  val result = state
  var attempt by remember { mutableIntStateOf(0) }
  var requested by rememberSaveable { mutableStateOf(install) }
  var verifying by remember { mutableStateOf(false) }
  val permission = rememberLauncherForActivityResult(StartActivityForResult()) {
    if (Build.VERSION.SDK_INT >= 26 && context.packageManager.canRequestPackageInstalls()) {
      requested = updater.status.value?.takeIf { it.ready }?.release?.hash
    }
  }

  LaunchedEffect(attempt) {
    if (updater.status.value?.release == null) updater.refresh(manual = true)
  }
  LaunchedEffect(requested) {
    val apk = result?.release ?: return@LaunchedEffect
    if (requested != apk.hash || !result.ready) return@LaunchedEffect
    try {
      if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
      } else {
        verifying = true
        withContext(Dispatchers.IO) { apk.verify(context) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk.file(context))
        context.startActivity(Intent(Intent.ACTION_VIEW)
          .setDataAndType(uri, "application/vnd.android.package-archive")
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        close()
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: ActivityNotFoundException) {
      Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
      Toast.makeText(context, R.string.app_details_error, Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
      updater.invalid(apk)
    } finally {
      requested = null
      verifying = false
    }
  }

  val checking = result == null || result.message == R.string.updates_checking
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = close,
    title = { Text(stringResource(R.string.check_updates)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val message = if (result?.version == null) stringResource(result?.message ?: R.string.updates_checking)
        else stringResource(result.message, result.version)
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
        when {
          checking || verifying -> LoadingBar(Modifier.fillMaxWidth())
          result.progress != null -> {
            LoadingBar(progress = { result.progress / 100f }, modifier = Modifier.fillMaxWidth())
            Text(result.progress.toString() + "%")
          }
          result.ready == true -> Text(stringResource(R.string.update_ready))
          result.release != null -> Text(android.text.format.Formatter.formatFileSize(context, result.release.size))
        }
        if (result?.retry == true) {
          TextButton(modifier = Modifier.crystal(), onClick = { attempt++ }) { Text(stringResource(R.string.updates_retry)) }
        }
      }
    },
    confirmButton = {
      if (!checking && !verifying && result.progress == null) {
        if (result.release != null) {
          ActionButton(onClick = {
            if (result.ready) requested = result.release.hash else updater.download(manual = true)
          }) {
            Text(stringResource(if (result.ready) R.string.update_install else R.string.remote_download))
          }
        } else if (result.message != R.string.updates_current) {
          ActionButton(onClick = {
            try {
              context.startActivity(Intent(Intent.ACTION_VIEW, releases.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
              close()
            } catch (_: Exception) {
              Toast.makeText(context, R.string.updates_browser_error, Toast.LENGTH_SHORT).show()
            }
          }) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null)
            Text(stringResource(R.string.updates_browse), Modifier.padding(start = 8.dp))
          }
        }
      }
    },
    dismissButton = {
      TextButton(modifier = Modifier.crystal(), onClick = close) {
        Text(stringResource(if (checking) R.string.delete_cancel else R.string.properties_close))
      }
    },
  )
}
