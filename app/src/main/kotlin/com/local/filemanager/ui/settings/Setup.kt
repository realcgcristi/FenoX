package com.local.filemanager.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.home.StorageAccess
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaCheck
import com.local.filemanager.ui.theme.BorderButton
import com.local.filemanager.ui.theme.DialogBars
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val defaults = setOf(Section.Appearance, Section.Toolbar, Section.Options)

@Composable
internal fun Setup(close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var selected by remember { mutableStateOf(defaults) }
  var incoming by remember { mutableStateOf<SetupFile?>(null) }
  var pending by remember { mutableStateOf<ByteArray?>(null) }
  var report by remember { mutableStateOf<ImportSummary?>(null) }
  var drive by remember { mutableStateOf<String?>(null) }
  var diagnostics by remember { mutableStateOf(false) }
  var access by remember { mutableStateOf(false) }
  val file = incoming
  val summary = report
  val portable = Section.Assignments in selected
  var picking by remember(file, portable) { mutableStateOf(false) }
  var review by remember(file, portable) { mutableStateOf<Relink?>(null) }

  fun notify(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
  fun task(failure: Int, block: suspend () -> Unit) {
    if (busy) return
    busy = true
    scope.launch {
      try {
        block()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        notify(failure)
      } finally {
        busy = false
      }
    }
  }
  fun back() {
    if (busy) return
    if (access) access = false
    else if (diagnostics) diagnostics = false
    else if (file != null || summary != null) {
      selected = defaults
      incoming = null
      report = null
    } else close()
  }
  val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    val bytes = pending
    pending = null
    if (uri != null) task(R.string.setup_failed) {
      withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        requireNotNull(bytes)
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
      }
      notify(R.string.setup_saved)
    }
  }
  val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) task(R.string.setup_invalid) {
      try {
        val parsed = withContext(Dispatchers.IO) { SetupFile.read(context, uri) }
        if (parsed.parts.all { parsed.samples[it]?.isEmpty() == true }) notify(R.string.setup_empty)
        else {
          incoming = parsed
          selected = emptySet()
        }
      } catch (_: IOException) {
        notify(R.string.setup_unavailable)
      } catch (_: SecurityException) {
        notify(R.string.setup_unavailable)
      }
    }
  }
  val reconnect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    val name = drive
    drive = null
    if (uri != null && name != null) task(R.string.provider_unavailable) {
      withContext(Dispatchers.IO) { context.reconnect(name, uri) }
      report?.let { report = it.copy(drives = it.drives - name) }
      notify(R.string.bookmark_added)
    }
  }
  if (picking) {
    Destination(review?.folder?.path ?: Environment.getExternalStorageDirectory().path,
      { picking = false }, source = true) { path ->
      picking = false
      review = null
      task(R.string.action_problem) {
        review = withContext(Dispatchers.IO) { context.preview(File(path), file) }
      }
    }
    return
  }
  Dialog(::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    val title = when {
      access -> R.string.access_title
      diagnostics -> R.string.setup_diagnostics
      summary != null -> R.string.setup_restored
      file != null -> R.string.setup_review
      else -> R.string.setup_title
    }
    key(title) {
      SettingsPage(title, ::back, Modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          if (busy) LoadingBar(Modifier.fillMaxWidth())
          when {
            access -> StorageAccess()
            diagnostics -> Diagnostics(context) { notify(R.string.share_failed) }
            summary != null -> {
              if (summary.skipped > 0) Text(stringResource(R.string.setup_skipped, summary.skipped))
              else Text(stringResource(R.string.setup_restored), style = MaterialTheme.typography.titleMedium)
              if (summary.drives.isNotEmpty()) {
                Text(stringResource(R.string.setup_relink), Modifier.semantics { heading() },
                  style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.setup_drives_note), style = MaterialTheme.typography.bodyMedium)
                for (name in summary.drives) BorderButton({
                  drive = name
                  try { reconnect.launch(null) } catch (_: Exception) {
                    drive = null
                    notify(R.string.provider_unavailable)
                  }
                }, Modifier.fillMaxWidth(), enabled = !busy) {
                  Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
              }
              PearlButton(::back, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.setup_title)) }
            }
            else -> {
              if (file == null) {
                BorderButton({
                  try { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                  catch (_: Exception) { notify(R.string.setup_unavailable) }
                }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.setup_open)) }
                Text(stringResource(R.string.setup_export), Modifier.semantics { heading() },
                  style = MaterialTheme.typography.titleMedium)
              }
              Text(stringResource(if (file == null) R.string.setup_intro else R.string.setup_merge),
                style = MaterialTheme.typography.bodyMedium)
              Column {
                for (part in file?.parts ?: Section.entries) {
                  val examples = file?.samples?.get(part)
                  if (examples != null && examples.isEmpty()) continue
                  Group(part, file, part in selected, !busy) { on ->
                    selected = when {
                      on && part == Section.Assignments -> selected + Section.Tags + part
                      on -> selected + part
                      part == Section.Tags -> selected - part - Section.Assignments
                      else -> selected - part
                    }
                  }
                }
              }
              if (portable) {
                BorderButton({ picking = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                  Text(review?.folder?.path ?: stringResource(R.string.tag_root))
                }
                review?.let { preview ->
                  Text(stringResource(R.string.setup_count, stringResource(R.string.verify_passed), preview.rows.size))
                  if (preview.skipped > 0) Text(stringResource(R.string.setup_skipped, preview.skipped))
                  LazyColumn(Modifier.fillMaxWidth().heightIn(max = 192.dp)) {
                    items(preview.rows, key = { it.path }) { row ->
                      Text(row.path + " · " + row.tags.joinToString(), Modifier.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium)
                    }
                  }
                }
              }
              Text(stringResource(R.string.setup_exclusions), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
              ActionButton({
                val parts = selected
                if (file == null) task(R.string.setup_failed) {
                  val bytes = withContext(Dispatchers.IO) { context.export(parts, review) }
                  pending = bytes
                  create.launch("FenoX-setup.json")
                } else task(R.string.setup_incomplete) {
                  report = withContext(Dispatchers.IO) { file.restore(context, parts, review) }
                  incoming = null
                }
              }, Modifier.fillMaxWidth(), enabled = !busy && selected.isNotEmpty() &&
                (!portable || review?.rows?.isNotEmpty() == true)) {
                Text(stringResource(if (file == null) R.string.setup_export else R.string.setup_apply))
              }
              if (file == null) {
                HorizontalDivider()
                PearlButton({ access = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                  Text(stringResource(R.string.access_title))
                }
                PearlButton({ diagnostics = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                  Text(stringResource(R.string.setup_diagnostics))
                }
              } else PearlButton(::back, Modifier.fillMaxWidth(), enabled = !busy) {
                Text(stringResource(R.string.delete_cancel))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Group(part: Section, file: SetupFile?, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
  val names = file?.samples?.get(part)
  val label = stringResource(part.title)
  Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, enabled, Role.Checkbox, onValueChange = change)
    .padding(vertical = 7.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    AquaCheck(checked, null, enabled = enabled)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(if (names == null) label else stringResource(R.string.setup_count, label, names.size),
        style = MaterialTheme.typography.titleSmall)
      if (part.note != 0) Text(stringResource(part.note), style = MaterialTheme.typography.bodySmall)
      if (file != null) {
        val summary = when (part) {
          Section.Appearance -> listOfNotNull(file.style, file.theme?.let { mode ->
            stringResource(themes.first { it.mode == mode }.title)
          }).joinToString(" · ")
          Section.Toolbar -> {
            val titles = (file.actions.orEmpty() + file.picks.orEmpty()).distinct().map { stringResource(it) }
            titles.joinToString(" · ").ifEmpty { stringResource(R.string.setup_defaults) }
          }
          Section.Options -> stringResource(R.string.media_grid_columns, file.grid ?: 3) + " · " +
            stringResource(if (file.syntax == true) R.string.setup_colors else R.string.setup_plain)
          else -> names.orEmpty().joinToString(" · ", limit = 5, truncated = "…")
        }
        Text(summary, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun Diagnostics(context: Context, failed: () -> Unit) {
  val config = LocalConfiguration.current
  val details = remember(config) {
    val settings = SettingsStore.get(context)
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
      .filter { it.isLetterOrDigit() || it in ".-+" }
    val abi = Build.SUPPORTED_ABIS.firstOrNull { it in setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") }
    listOfNotNull(
      "FenoX $version", "Android API " + Build.VERSION.SDK_INT, abi,
      config.screenWidthDp.toString() + " × " + config.screenHeightDp + " dp · " + config.densityDpi + " dpi",
      settings.style.value.title + " · " + settings.themeMode.value.name + " · " + settings.transitionMode.value.name,
    ).joinToString("\n")
  }
  Text(stringResource(R.string.setup_diagnostics_note), style = MaterialTheme.typography.bodyMedium)
  Text(details, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
  ActionButton({
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, details)
    try { context.startActivity(Intent.createChooser(share, null)) } catch (_: Exception) { failed() }
  }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_share)) }
}
