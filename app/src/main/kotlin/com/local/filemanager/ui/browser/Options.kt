package com.local.filemanager.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import com.local.filemanager.ui.icons.FolderStyle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Fingerprint
import com.local.filemanager.ui.viewer.Checksums
import androidx.compose.runtime.staticCompositionLocalOf
import com.local.filemanager.ui.viewer.Metadata
import com.local.filemanager.ui.viewer.Redact
import com.local.filemanager.ui.viewer.viewable
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.viewer.ImageOption
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal typealias Panel = @Composable (() -> Unit) -> Unit
internal val LocalReveal = staticCompositionLocalOf<((String) -> Unit)?> { null }
internal val LocalHex = staticCompositionLocalOf<(String) -> Unit> { {} }
internal val LocalPanel = staticCompositionLocalOf<(Panel) -> Unit> { {} }

@Composable
internal fun StyleOption(path: String, dismiss: () -> Unit) {
  val show = LocalPanel.current
  val reveal = LocalReveal.current
  Ordered {
    add(R.string.project_title, Icons.Rounded.Search) {
      dismiss()
      show { close -> ProjectReview(path, false, close) }
    }
    add(R.string.project_links, Icons.Rounded.Link) {
      dismiss()
      show { close -> ProjectReview(path, true, close) }
    }
    add(R.string.templates, Icons.Rounded.FolderOpen) {
      dismiss()
      show { close -> Templates(path, close) }
    }
    add(R.string.folder_twins, Icons.Rounded.Fingerprint) {
      dismiss()
      show { close -> DuplicateFolders(path, close) }
    }
    add(R.string.flatten_here, Icons.Rounded.FolderOpen) {
      dismiss()
      show { close -> Flatten(listOf(path), close) }
    }
    add(R.string.checksums, Icons.Rounded.Fingerprint) {
      dismiss()
      show { close -> Checksums(path, close) }
    }
    add(R.string.automation, Icons.Rounded.Autorenew) {
      dismiss()
      show { close -> Automations(path, close) }
    }
    add(R.string.snapshot_title, Icons.Rounded.Restore) {
      dismiss()
      show { close -> Versions(path, reveal, close) }
    }
    if (com.local.filemanager.ui.viewer.repository(File(path))) add(R.string.git_open, Icons.Rounded.Code) {
      dismiss()
      show { close -> com.local.filemanager.ui.viewer.Repository(File(path), close) }
    }
    add(R.string.folder_style, Icons.Rounded.Palette) {
      dismiss()
      show { close -> FolderStyle(path, close) }
    }
  }
}

@Composable
internal fun Inspect(path: String, dismiss: () -> Unit) {
  val show = LocalPanel.current
  val hex = LocalHex.current
  Option(R.string.hex_viewer, Icons.Rounded.Memory) {
    dismiss()
    hex(path)
  }
  Option(R.string.checksums, Icons.Rounded.Fingerprint) {
    dismiss()
    show { close -> Checksums(path, close) }
  }
  if (viewable(path) && !path.endsWith(".pdf", true)) {
    Option(R.string.redact_copy, Icons.Rounded.VisibilityOff) {
      dismiss()
      show { close -> Redact(path, close) }
    }
    Option(R.string.image_metadata, Icons.Rounded.Image) {
      dismiss()
      show { close -> Metadata(path, onDismiss = close) }
    }
  }
}

@Composable
internal fun Option(@StringRes label: Int, icon: ImageVector, action: () -> Unit) {
  if (label == R.string.properties_close && sheetClose) return
  SheetAction({ Text(stringResource(label)) }, { Icon(icon, null) }, action)
}

@Composable
internal fun Detail(text: String) {
  Text(
    text, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 3, overflow = TextOverflow.MiddleEllipsis,
  )
}

private fun Context.copy(@StringRes label: Int, text: String, @StringRes message: Int) {
  getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(label), text))
  if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun CopyPath(path: String, dismiss: () -> Unit) {
  val context = LocalContext.current
  Option(R.string.copy_path, Icons.Rounded.Link) {
    dismiss()
    rememberCopy(context, listOf(path), true)
    context.copy(R.string.properties_path, path, R.string.copied_path)
  }
}

@Composable
internal fun External(name: String, uri: Uri, mime: String, dismiss: () -> Unit) {
  val context = LocalContext.current
  fun launch(share: Boolean) {
    val intent = Intent(if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
      setDataAndType(if (share) null else uri, mime)
      if (share) putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newRawUri(name, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    dismiss()
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }.onFailure {
      Toast.makeText(context, if (share) R.string.share_failed else R.string.open_with_failed, Toast.LENGTH_SHORT).show()
    }
  }
  Option(R.string.action_share, Icons.Rounded.Share) { launch(true) }
  Option(R.string.action_open_with, Icons.AutoMirrored.Rounded.OpenInNew) { launch(false) }
}

@Composable
internal fun AppOptions(name: String, packageName: String, dismiss: () -> Unit) {
  val context = LocalContext.current
  val show = LocalPanel.current
  val launch = remember(packageName) { context.packageManager.getLaunchIntentForPackage(packageName) }
  fun open(intent: Intent) {
    dismiss()
    runCatching { context.startActivity(intent) }.onFailure {
      Toast.makeText(context, R.string.app_details_error, Toast.LENGTH_SHORT).show()
    }
  }
  BrowserSheet(name, dismiss) {
    Detail(packageName)
    if (launch != null) Option(R.string.quick_open, Icons.AutoMirrored.Rounded.OpenInNew) { open(launch) }
    Option(R.string.app_info, Icons.Rounded.Info) {
      open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
    Option(R.string.package_export, Icons.Rounded.Archive) {
      dismiss()
      show { close -> ExportApk(packageName, close) }
    }
    Option(R.string.copy_package, Icons.Rounded.ContentCopy) {
      dismiss()
      context.copy(R.string.copy_package, packageName, R.string.package_copied)
    }
  }
}

@Composable
internal fun FileOptions(
  item: StorageItem,
  dismiss: () -> Unit,
  browse: (String) -> Unit,
  preview: () -> Unit,
  move: (() -> Unit)?,
  select: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val reveal = LocalReveal.current
  fun send(share: Boolean) {
    scope.launch {
      val intent = withContext(Dispatchers.IO) {
        val file = File(item.path)
        when {
          !item.matches() -> null
          share -> FileSharing.buildShareIntent(context, listOf(file))
          else -> FileSharing.buildOpenIntent(context, file)
        }
      }
      dismiss()
      if (intent == null || runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, if (share) R.string.share_failed else R.string.open_with_failed, Toast.LENGTH_SHORT).show()
      }
    }
  }
  fun clipboard(cut: Boolean) {
    scope.launch {
      val valid = withContext(Dispatchers.IO) { item.matches() }
      dismiss()
      if (!valid) {
        Toast.makeText(context, R.string.storage_failed, Toast.LENGTH_SHORT).show()
        return@launch
      }
      val paths = listOf(item.path)
      rememberCopy(context, paths)
      if (cut) FileClipboard.cut(paths) else FileClipboard.copy(paths)
      val label = if (cut) R.plurals.cut_to_clipboard else R.plurals.copied_to_clipboard
      Toast.makeText(context, resources.getQuantityString(label, 1, 1), Toast.LENGTH_SHORT).show()
    }
  }
  BrowserSheet(item.name, dismiss) {
    Detail("${formatSize(item.bytes)} · ${formatDate(item.modified)}\n${item.parent}")
    TagOption(listOf(item.path), dismiss)
    if (item.folder) StyleOption(item.path, dismiss)
    if (!item.folder) {
      if (select != null) Option(R.string.select_item, Icons.Rounded.CheckCircle) { dismiss(); select() }
      Option(R.string.quick_look, Icons.Rounded.Visibility, preview)
      Tools(listOf(item.entry()), dismiss)
      ImageOption(listOf(item.entry()), dismiss)
      Inspect(item.path, dismiss)
      Option(R.string.action_share, Icons.Rounded.Share) { send(true) }
      Option(R.string.action_open_with, Icons.AutoMirrored.Rounded.OpenInNew) { send(false) }
      if (move != null) Option(R.string.bin_move, Icons.Rounded.DeleteOutline, move)
      HorizontalDivider(Modifier.padding(vertical = 6.dp))
      Option(R.string.action_copy, Icons.Rounded.ContentCopy) { clipboard(false) }
      if (move != null) Option(R.string.action_cut, Icons.Rounded.ContentCut) { clipboard(true) }
    }
    Option(R.string.open_location, Icons.Rounded.FolderOpen) { dismiss(); reveal?.invoke(item.path) ?: browse(item.parent) }
    CopyPath(item.path, dismiss)
  }
}
